"""HA-Pocket: Brücke zwischen Home Assistant und der Android-App, in der es läuft.

Die App bietet auf 127.0.0.1:8765 eine kleine Schnittstelle an. Darüber kommen der Zustand des
Handys (Akku, Laden), der Zigbee-Verbindung und die Update-Anzeige für Home Assistant selbst.
"""

from __future__ import annotations

from datetime import timedelta
import logging

import aiohttp

from homeassistant.config_entries import ConfigEntry
from homeassistant.const import Platform
from homeassistant.core import Event, HomeAssistant, callback
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers.aiohttp_client import async_get_clientsession
from homeassistant.helpers.event import async_track_state_change_event
from homeassistant.helpers.update_coordinator import DataUpdateCoordinator, UpdateFailed

from .const import API_URL, CONF_STANDBY_INFO, DOMAIN, TOKEN_FILE

_LOGGER = logging.getLogger(__name__)

PLATFORMS = [
    Platform.UPDATE, Platform.SENSOR, Platform.BINARY_SENSOR, Platform.BUTTON, Platform.LIGHT,
    Platform.SWITCH, Platform.NUMBER, Platform.SELECT,
]


class PocketCoordinator(DataUpdateCoordinator[dict]):
    """Fragt die App regelmäßig nach ihrem Zustand."""

    def __init__(self, hass: HomeAssistant, entry: ConfigEntry) -> None:
        super().__init__(
            hass,
            _LOGGER,
            name=DOMAIN,
            update_interval=timedelta(seconds=30),
        )
        self.entry = entry
        self._token: str | None = None
        self._info_sent: str | None = None

    def _read_token(self) -> str:
        with open(self.hass.config.path(TOKEN_FILE), encoding="utf-8") as f:
            return f.read().strip()

    async def _request(self, method: str, path: str, params: dict | None = None) -> dict:
        if self._token is None:
            self._token = await self.hass.async_add_executor_job(self._read_token)
        session = async_get_clientsession(self.hass)
        async with session.request(
            method,
            f"{API_URL}{path}",
            params=params,
            headers={"Authorization": f"Bearer {self._token}"},
            timeout=aiohttp.ClientTimeout(total=10),
        ) as resp:
            if resp.status == 401:
                self._token = None
            resp.raise_for_status()
            return await resp.json(content_type=None)

    async def _async_update_data(self) -> dict:
        try:
            return await self._request("GET", "/status")
        except Exception as err:  # noqa: BLE001
            raise UpdateFailed(f"HA-Pocket-App nicht erreichbar: {err}") from err

    async def async_post(self, path: str) -> None:
        try:
            await self._request("POST", path)
        except aiohttp.ClientResponseError as err:
            if err.status == 409 and path.startswith("/app/"):
                raise HomeAssistantError(
                    "App-Update nicht möglich: Update-Server nicht erreichbar oder keine neue Version."
                ) from err
            if err.status == 409:
                raise HomeAssistantError(
                    "Ausschalten nicht erlaubt: In HA-Pocket einmal \"Panel\" öffnen und die Freigabe erteilen."
                ) from err
            raise HomeAssistantError(f"HA-Pocket: {err}") from err
        await self.async_request_refresh()

    async def async_push_standby_info(self) -> None:
        """Bis zu drei gewählte Einträge als Textzeilen an die App geben (stehen im Standby unter der Uhr)."""
        lines: list[str] = []
        for entity_id in list(self.entry.options.get(CONF_STANDBY_INFO, []))[:3]:
            state = self.hass.states.get(entity_id)
            if state is None:
                continue
            value = state.state
            if value in ("unknown", "unavailable"):
                value = "–"
            else:
                try:
                    number = float(value)
                    value = f"{number:.1f}".rstrip("0").rstrip(".") if "." in value else value
                except ValueError:
                    pass
            unit = state.attributes.get("unit_of_measurement")
            name = state.attributes.get("friendly_name", entity_id)
            lines.append(f"{name}: {value}{' ' + unit if unit else ''}")
        key = "\n".join(lines)
        if key == self._info_sent:
            return
        try:
            await self._request("POST", "/standby/info", {f"l{i + 1}": line for i, line in enumerate(lines)})
            self._info_sent = key
        except Exception as err:  # noqa: BLE001
            _LOGGER.debug("Standby-Infos nicht übertragen: %s", err)


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry) -> bool:
    coordinator = PocketCoordinator(hass, entry)
    await coordinator.async_config_entry_first_refresh()
    entry.runtime_data = coordinator
    await hass.config_entries.async_forward_entry_setups(entry, PLATFORMS)

    @callback
    def _info_changed(event: Event) -> None:
        hass.async_create_task(coordinator.async_push_standby_info())

    info_ids = list(entry.options.get(CONF_STANDBY_INFO, []))[:3]
    if info_ids:
        entry.async_on_unload(async_track_state_change_event(hass, info_ids, _info_changed))
    entry.async_on_unload(entry.add_update_listener(_async_options_updated))
    hass.async_create_task(coordinator.async_push_standby_info())
    return True


async def _async_options_updated(hass: HomeAssistant, entry: ConfigEntry) -> None:
    await hass.config_entries.async_reload(entry.entry_id)


async def async_unload_entry(hass: HomeAssistant, entry: ConfigEntry) -> bool:
    return await hass.config_entries.async_unload_platforms(entry, PLATFORMS)
