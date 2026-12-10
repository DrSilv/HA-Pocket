"""Update-Anzeige für Home Assistant selbst (wie "Core" bei Home Assistant OS)."""

from __future__ import annotations

from typing import Any

from homeassistant.components.update import UpdateEntity, UpdateEntityFeature
from homeassistant.config_entries import ConfigEntry
from homeassistant.core import HomeAssistant
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from .entity import PocketEntity


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    async_add_entities([
        PocketCoreUpdate(entry.runtime_data, "core_update"),
        PocketAppUpdate(entry.runtime_data, "app_update"),
    ])


class PocketCoreUpdate(PocketEntity, UpdateEntity):
    _attr_supported_features = UpdateEntityFeature.INSTALL
    _attr_title = "Home Assistant Core"
    _attr_release_url = "https://www.home-assistant.io/latest-release-notes/"

    @property
    def installed_version(self) -> str | None:
        return self.data.get("ha_installed") or None

    @property
    def latest_version(self) -> str | None:
        return self.data.get("ha_latest") or self.installed_version

    @property
    def in_progress(self) -> bool:
        return bool(self.data.get("update_running"))

    async def async_install(self, version: str | None, backup: bool, **kwargs: Any) -> None:
        # Die App beendet Home Assistant, tauscht das Programm aus und startet es neu.
        # Einstellungen (/config) bleiben erhalten. Vorher immer ein Backup (Speicherorte wie bei den
        # automatischen Backups); klappt das nicht, wird nicht aktualisiert.
        from .health import async_backup_now
        try:
            await async_backup_now(self.hass, f"HA-Pocket vor Update {self.latest_version or ''}".strip())
        except Exception as err:  # noqa: BLE001
            raise HomeAssistantError(f"Backup vor dem Update fehlgeschlagen, Update abgebrochen: {err}") from err
        await self.coordinator.async_post("/update")


class PocketAppUpdate(PocketEntity, UpdateEntity):
    """Die HA-Pocket-App selbst. Android verlangt zum Installieren ein Antippen am Gerät."""

    _attr_supported_features = UpdateEntityFeature.INSTALL
    _attr_title = "HA-Pocket App"
    _attr_release_url = "https://github.com/DrSilv/HA-Pocket/releases/tag/aktuell"

    @property
    def installed_version(self) -> str | None:
        return self.data.get("app_installed") or None

    @property
    def latest_version(self) -> str | None:
        return self.data.get("app_latest") or self.installed_version

    @property
    def in_progress(self) -> bool:
        return bool(self.data.get("app_update_running"))

    @property
    def release_summary(self) -> str | None:
        err = self.data.get("app_update_error")
        if err:
            return err
        return "Nach dem Start bitte am Gerät auf „Installieren“ tippen."

    async def async_install(self, version: str | None, backup: bool, **kwargs: Any) -> None:
        # Die App lädt die neue Version, prüft Prüfsumme und Signatur und öffnet den
        # Android-Installer. Bestätigen muss man am Gerät.
        await self.coordinator.async_post("/app/update")
