"""Akku des Handys, auf dem Home Assistant läuft."""

from __future__ import annotations

from homeassistant.components.sensor import SensorDeviceClass, SensorEntity, SensorStateClass
from homeassistant.config_entries import ConfigEntry
from homeassistant.const import PERCENTAGE, EntityCategory, UnitOfInformation, UnitOfTemperature
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from .entity import PocketEntity


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    c = entry.runtime_data
    async_add_entities([
        PocketBattery(c, "battery_level"),
        PocketBatteryTemp(c, "battery_temperature"),
        PocketWritten(c, "written_today"),
        PocketWritten(c, "written_per_day"),
        PocketWritten(c, "written_total"),
        PocketStorageFree(c, "storage_free"),
    ])


class PocketBattery(PocketEntity, SensorEntity):
    _attr_device_class = SensorDeviceClass.BATTERY
    _attr_native_unit_of_measurement = PERCENTAGE
    _attr_state_class = SensorStateClass.MEASUREMENT

    @property
    def native_value(self):
        return self.data.get("battery_level")


class PocketBatteryTemp(PocketEntity, SensorEntity):
    _attr_device_class = SensorDeviceClass.TEMPERATURE
    _attr_native_unit_of_measurement = UnitOfTemperature.CELSIUS
    _attr_state_class = SensorStateClass.MEASUREMENT

    @property
    def native_value(self):
        return self.data.get("battery_temperature")


class PocketWritten(PocketEntity, SensorEntity):
    """Wie viel HA-Pocket auf den Speicher schreibt (Flash-Speicher nutzt sich durch Schreiben ab)."""

    _attr_device_class = SensorDeviceClass.DATA_SIZE
    _attr_native_unit_of_measurement = UnitOfInformation.MEGABYTES
    _attr_entity_category = EntityCategory.DIAGNOSTIC
    _attr_suggested_display_precision = 0

    def __init__(self, coordinator, key: str) -> None:
        super().__init__(coordinator, key)
        self._field = f"{key}_mb"
        # heute: setzt sich um Mitternacht zurück; gesamt: wächst nur; je Tag: Durchschnitt
        self._attr_state_class = (
            SensorStateClass.MEASUREMENT if key == "written_per_day" else SensorStateClass.TOTAL_INCREASING
        )

    @property
    def native_value(self):
        # ganze MB: jede Änderung ist ein Eintrag in der Datenbank – und der wäre selbst wieder Schreiblast
        value = self.data.get(self._field)
        return round(value) if isinstance(value, (int, float)) else value


class PocketStorageFree(PocketEntity, SensorEntity):
    _attr_device_class = SensorDeviceClass.DATA_SIZE
    _attr_native_unit_of_measurement = UnitOfInformation.GIGABYTES
    _attr_state_class = SensorStateClass.MEASUREMENT
    _attr_entity_category = EntityCategory.DIAGNOSTIC
    _attr_suggested_display_precision = 1

    @property
    def native_value(self):
        return self.data.get("storage_free_gb")

    @property
    def extra_state_attributes(self):
        return {"gesamt_gb": self.data.get("storage_total_gb")}
