"""Update-Anzeige für Home Assistant selbst (wie "Core" bei Home Assistant OS)."""

from __future__ import annotations

from typing import Any

from homeassistant.components.update import UpdateEntity, UpdateEntityFeature
from homeassistant.config_entries import ConfigEntry
from homeassistant.core import HomeAssistant
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from .entity import PocketEntity
from .lang import tr


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    entities = [
        PocketCoreUpdate(entry.runtime_data, "core_update"),
        PocketAppUpdate(entry.runtime_data, "app_update"),
    ]
    # Zigbee2MQTT nur, wenn Zigbee in der App eingerichtet ist
    if (entry.runtime_data.data or {}).get("zigbee_enabled"):
        entities.append(PocketZ2mUpdate(entry.runtime_data, "z2m_update"))
    async_add_entities(entities)


class PocketUpdate(PocketEntity, UpdateEntity):
    """Gemeinsamer Teil: zeigt, dass ein Update läuft – auch schon während des Backups davor.

    Ohne UpdateEntityFeature.PROGRESS beachtet Home Assistant in_progress nicht und zeigt weiter „Update verfügbar“.
    """

    _running_key = ""
    _starting = False

    @property
    def in_progress(self) -> bool:
        return self._starting or bool(self.data.get(self._running_key))

    async def async_install(self, version: str | None, backup: bool, **kwargs: Any) -> None:
        self._starting = True
        self.async_write_ha_state()
        try:
            await self._async_start_update()
        finally:
            self._starting = False

    async def _async_start_update(self) -> None:
        raise NotImplementedError


class PocketCoreUpdate(PocketUpdate):
    _running_key = "update_running"
    _attr_supported_features = UpdateEntityFeature.INSTALL | UpdateEntityFeature.PROGRESS
    _attr_title = "Home Assistant Core"
    _attr_release_url = "https://www.home-assistant.io/latest-release-notes/"

    @property
    def installed_version(self) -> str | None:
        return self.data.get("ha_installed") or None

    @property
    def latest_version(self) -> str | None:
        return self.data.get("ha_latest") or self.installed_version

    @property
    def update_percentage(self) -> int | None:
        return self.data.get("update_percent")

    @property
    def release_summary(self) -> str | None:
        return self.data.get("update_error") or None

    async def _async_start_update(self) -> None:
        # Die App lädt die neue Version im Hintergrund, beendet dann Home Assistant, schaltet um und startet neu.
        # Einstellungen (/config) bleiben erhalten. Vorher immer ein Backup (Speicherorte wie bei den
        # automatischen Backups); klappt das nicht, wird nicht aktualisiert.
        from .health import async_backup_now
        try:
            await async_backup_now(self.hass, f"{tr(self.hass, 'HA-Pocket vor Update', 'HA-Pocket before update')} {self.latest_version or ''}".strip())
        except Exception as err:  # noqa: BLE001
            raise HomeAssistantError(tr(
                self.hass, f"Backup vor dem Update fehlgeschlagen, Update abgebrochen: {err}",
                f"Backup before the update failed, update cancelled: {err}")) from err
        await self.coordinator.async_post("/update")


class PocketAppUpdate(PocketUpdate):
    """Die HA-Pocket-App selbst. Android verlangt zum Installieren ein Antippen am Gerät."""

    _running_key = "app_update_running"
    _attr_supported_features = UpdateEntityFeature.INSTALL | UpdateEntityFeature.PROGRESS
    _attr_title = "HA-Pocket App"
    _attr_release_url = "https://github.com/DrSilv/HA-Pocket/releases/tag/aktuell"

    @property
    def installed_version(self) -> str | None:
        return self.data.get("app_installed") or None

    @property
    def latest_version(self) -> str | None:
        return self.data.get("app_latest") or self.installed_version

    @property
    def release_summary(self) -> str | None:
        err = self.data.get("app_update_error")
        if err:
            return err
        return tr(self.hass, "Nach dem Start bitte am Gerät auf „Installieren“ tippen.",
                  "After starting, please tap “Install” on the device.")

    async def _async_start_update(self) -> None:
        # Die App lädt die neue Version, prüft Prüfsumme und Signatur und öffnet den
        # Android-Installer. Bestätigen muss man am Gerät.
        await self.coordinator.async_post("/app/update")


class PocketZ2mUpdate(PocketUpdate):
    """Zigbee2MQTT in der App. Neue Versionen kommen direkt vom Zigbee2MQTT-Projekt (npm)."""

    _running_key = "z2m_update_running"
    _attr_supported_features = UpdateEntityFeature.INSTALL | UpdateEntityFeature.PROGRESS | UpdateEntityFeature.RELEASE_NOTES
    _attr_title = "Zigbee2MQTT"

    @property
    def installed_version(self) -> str | None:
        return self.data.get("z2m_installed") or None

    @property
    def latest_version(self) -> str | None:
        return self.data.get("z2m_latest") or self.installed_version

    @property
    def release_url(self) -> str | None:
        v = self.latest_version
        return f"https://github.com/Koenkk/zigbee2mqtt/releases/tag/{v}" if v else None

    @property
    def release_summary(self) -> str | None:
        return self.data.get("z2m_update_error") or self.data.get("z2m_note") or None

    async def async_release_notes(self) -> str | None:
        return tr(
            self.hass,
            "Vor dem Update macht HA-Pocket ein Backup und sichert die Zigbee2MQTT-Daten. "
            "Startet die neue Version nicht, läuft automatisch wieder die alte. "
            "Das Zigbee-Netz und der Funkstick bleiben unverändert – nichts muss neu angelernt werden.",
            "Before the update HA-Pocket makes a backup and saves the Zigbee2MQTT data. "
            "If the new version does not start, the old one runs again automatically. "
            "The Zigbee network and the radio stay as they are – nothing needs to be paired again.",
        )

    async def _async_start_update(self) -> None:
        from .health import async_backup_now
        try:
            await async_backup_now(self.hass, f"{tr(self.hass, 'HA-Pocket vor Zigbee2MQTT', 'HA-Pocket before Zigbee2MQTT')} {self.latest_version or ''}".strip())
        except Exception as err:  # noqa: BLE001
            raise HomeAssistantError(tr(
                self.hass, f"Backup vor dem Update fehlgeschlagen, Update abgebrochen: {err}",
                f"Backup before the update failed, update cancelled: {err}")) from err
        await self.coordinator.async_post("/z2m/update")
