"""Der Bildschirm des Geräts als dimmbare Lampe – für Automationen wie "Präsenz → Bildschirm an"."""

from __future__ import annotations

from typing import Any

from homeassistant.components.light import ATTR_BRIGHTNESS, ColorMode, LightEntity
from homeassistant.config_entries import ConfigEntry
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from .entity import PocketEntity


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    async_add_entities([PocketScreen(entry.runtime_data, "screen")])


class PocketScreen(PocketEntity, LightEntity):
    _attr_color_mode = ColorMode.BRIGHTNESS
    _attr_supported_color_modes = {ColorMode.BRIGHTNESS}
    _attr_icon = "mdi:tablet-dashboard"

    @property
    def is_on(self) -> bool | None:
        v = self.data.get("screen_on")
        return None if v is None else bool(v)

    @property
    def brightness(self) -> int | None:
        return self.data.get("screen_brightness")

    async def async_turn_on(self, **kwargs: Any) -> None:
        path = "/screen?on=1"
        if ATTR_BRIGHTNESS in kwargs:
            path += f"&brightness={int(kwargs[ATTR_BRIGHTNESS])}"
        await self.coordinator.async_post(path)

    async def async_turn_off(self, **kwargs: Any) -> None:
        await self.coordinator.async_post("/screen?on=0")
