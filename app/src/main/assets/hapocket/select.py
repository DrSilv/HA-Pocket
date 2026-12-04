"""Was der Bildschirm im Standby zeigt: nur Schwarz oder eine stark gedimmte Uhr mit Infos."""

from __future__ import annotations

from homeassistant.components.select import SelectEntity
from homeassistant.config_entries import ConfigEntry
from homeassistant.const import EntityCategory
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from .entity import PocketEntity


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    async_add_entities([PocketStandbyStyle(entry.runtime_data, "standby_style")])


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
