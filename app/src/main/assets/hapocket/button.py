"""Knöpfe: nach Updates suchen, Zigbee2MQTT neu starten."""

from __future__ import annotations

from homeassistant.components.button import ButtonDeviceClass, ButtonEntity
from homeassistant.config_entries import ConfigEntry
from homeassistant.const import EntityCategory
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from .entity import PocketEntity


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    c = entry.runtime_data
    entities: list[ButtonEntity] = [PocketButton(c, "check_update", "/check")]
    if (c.data or {}).get("zigbee_enabled"):
        entities.append(PocketButton(c, "restart_zigbee", "/zigbee/restart", ButtonDeviceClass.RESTART))
    async_add_entities(entities)


class PocketButton(PocketEntity, ButtonEntity):
    _attr_entity_category = EntityCategory.CONFIG

    def __init__(self, coordinator, key: str, path: str, device_class: ButtonDeviceClass | None = None) -> None:
        super().__init__(coordinator, key)
        self._path = path
        self._attr_device_class = device_class

    async def async_press(self) -> None:
        await self.coordinator.async_post(self._path)
