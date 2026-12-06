"""Laden und Verbindung zum Zigbee-ESP."""

from __future__ import annotations

from homeassistant.components.binary_sensor import BinarySensorDeviceClass, BinarySensorEntity
from homeassistant.config_entries import ConfigEntry
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from .entity import PocketEntity


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    c = entry.runtime_data
    entities: list[BinarySensorEntity] = [PocketCharging(c, "charging")]
    if (c.data or {}).get("zigbee_enabled"):
        entities.append(PocketEspLink(c, "esp_connected"))
    if ((c.data or {}).get("motion") or {}).get("available"):
        entities.append(PocketMotion(c, "motion"))
    async_add_entities(entities)


class PocketCharging(PocketEntity, BinarySensorEntity):
    _attr_device_class = BinarySensorDeviceClass.BATTERY_CHARGING

    @property
    def is_on(self) -> bool | None:
        v = self.data.get("charging")
        return None if v is None else bool(v)


class PocketEspLink(PocketEntity, BinarySensorEntity):
    _attr_device_class = BinarySensorDeviceClass.CONNECTIVITY

    @property
    def is_on(self) -> bool | None:
        v = self.data.get("esp_connected")
        return None if v is None else bool(v)


class PocketMotion(PocketEntity, BinarySensorEntity):
    """Bewegung vor der Kamera (Bewegungsmelder auf der HA-Pocket-Seite unter „Display“ einschalten)."""

    _attr_device_class = BinarySensorDeviceClass.MOTION

    @property
    def available(self) -> bool:
        m = self.data.get("motion") or {}
        return super().available and bool(m.get("running"))

    @property
    def is_on(self) -> bool | None:
        return bool((self.data.get("motion") or {}).get("motion"))
