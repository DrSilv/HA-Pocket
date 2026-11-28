"""Schalter "Bildschirm bleibt an" für den Wandpanel-Betrieb."""

from __future__ import annotations

from typing import Any

from homeassistant.components.switch import SwitchEntity
from homeassistant.config_entries import ConfigEntry
from homeassistant.const import EntityCategory
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from .entity import PocketEntity


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    async_add_entities([PocketKeepOn(entry.runtime_data, "screen_keep_on")])


class PocketKeepOn(PocketEntity, SwitchEntity):
    _attr_entity_category = EntityCategory.CONFIG
    _attr_icon = "mdi:monitor-lock"

    @property
    def is_on(self) -> bool | None:
        v = self.data.get("screen_keep_on")
        return None if v is None else bool(v)

    async def async_turn_on(self, **kwargs: Any) -> None:
        await self.coordinator.async_post("/screen/keep_on?value=1")

    async def async_turn_off(self, **kwargs: Any) -> None:
        await self.coordinator.async_post("/screen/keep_on?value=0")
