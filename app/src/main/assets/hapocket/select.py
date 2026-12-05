"""Was der Bildschirm im Standby zeigt: nur Schwarz oder eine stark gedimmte Uhr mit Infos."""

from __future__ import annotations

from homeassistant.components.assist_pipeline import AssistPipelineSelect, VadSensitivitySelect
from homeassistant.components.select import SelectEntity
from homeassistant.config_entries import ConfigEntry
from homeassistant.const import EntityCategory
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from homeassistant.helpers.device_registry import DeviceInfo

from .const import DOMAIN, SATELLITE_ID
from .entity import PocketEntity


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    async_add_entities([
        PocketStandbyStyle(entry.runtime_data, "standby_style"),
        PocketPipelineSelect(hass),
        PocketVadSelect(hass),
    ])


class PocketPipelineSelect(AssistPipelineSelect):
    """Welcher Sprachassistent antwortet, wenn am Gerät das Weckwort fällt."""

    _attr_has_entity_name = True

    def __init__(self, hass: HomeAssistant) -> None:
        super().__init__(hass, DOMAIN, SATELLITE_ID)
        self._attr_device_info = DeviceInfo(identifiers={(DOMAIN, "app")})


class PocketVadSelect(VadSensitivitySelect):
    """Wie lange nach dem letzten Wort gewartet wird, bis die Frage als beendet gilt."""

    _attr_has_entity_name = True

    def __init__(self, hass: HomeAssistant) -> None:
        super().__init__(hass, SATELLITE_ID)
        self._attr_device_info = DeviceInfo(identifiers={(DOMAIN, "app")})


class PocketStandbyStyle(PocketEntity, SelectEntity):
    _attr_entity_category = EntityCategory.CONFIG
    _attr_icon = "mdi:clock-digital"
    _attr_options = ["black", "clock"]

    @property
    def current_option(self) -> str | None:
        v = self.data.get("standby_style")
        return v if v in self._attr_options else None

    async def async_select_option(self, option: str) -> None:
        await self.coordinator.async_post(f"/standby/config?style={option}")
