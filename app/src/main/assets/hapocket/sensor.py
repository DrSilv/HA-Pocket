"""Akku des Handys, auf dem Home Assistant läuft."""

from __future__ import annotations

from homeassistant.components.sensor import SensorDeviceClass, SensorEntity, SensorStateClass
from homeassistant.config_entries import ConfigEntry
from datetime import datetime, timezone

from homeassistant.const import LIGHT_LUX, PERCENTAGE, EntityCategory, UnitOfInformation, UnitOfTemperature
from homeassistant.core import HomeAssistant
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from .entity import PocketEntity
from .lang import tr


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    c = entry.runtime_data
    async_add_entities([
        PocketBattery(c, "battery_level"),
        PocketBatteryTemp(c, "battery_temperature"),
        PocketWritten(c, "written_today"),
        PocketWritten(c, "written_per_day"),
        PocketWritten(c, "written_total"),
        PocketStorageFree(c, "storage_free"),
        PocketNextAlarm(c, "next_alarm"),
    ])
    if (c.data or {}).get("light_available"):
        async_add_entities([PocketLight(c, "illuminance")])
    if (c.data or {}).get("zigbee_bluetooth"):
        async_add_entities([PocketEspFirmware(c, "esp_firmware")])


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


class PocketLight(PocketEntity, SensorEntity):
    """Helligkeitssensor des Geräts (gerundet, damit die Datenbank nicht volläuft)."""

    _attr_device_class = SensorDeviceClass.ILLUMINANCE
    _attr_native_unit_of_measurement = LIGHT_LUX
    _attr_state_class = SensorStateClass.MEASUREMENT

    @property
    def native_value(self):
        return self.data.get("light_lux")


class PocketNextAlarm(PocketEntity, SensorEntity):
    """Nächster Wecker auf dem Gerät (Reiter „Wecker“ der HA-Pocket-Seite)."""

    _attr_device_class = SensorDeviceClass.TIMESTAMP

    @property
    def native_value(self):
        ts = (self.data.get("clock") or {}).get("next_alarm")
        return datetime.fromtimestamp(ts, timezone.utc) if ts else None


class PocketEspFirmware(PocketEntity, SensorEntity):
    """Firmware auf dem Zigbee-Funkstick (ESP32-C6). Nur zur Info – ältere Stände laufen weiter,
    neu flashen ist nie Pflicht (fest verbaute ESPs)."""

    _attr_entity_category = EntityCategory.DIAGNOSTIC
    _attr_icon = "mdi:chip"

    @property
    def native_value(self):
        rev = self.data.get("esp_fw_rev") or 0
        if rev == 0:
            return None
        if rev == 1:
            return tr(self.hass, "älter (Stand 1)", "older (revision 1)")
        return f"{self.data.get('esp_fw_version') or '?'} ({tr(self.hass, 'Stand', 'revision')} {rev})"

    @property
    def extra_state_attributes(self):
        rev = self.data.get("esp_fw_rev") or 0
        bundled = self.data.get("esp_fw_bundled_rev")
        return {
            "stand": rev or None,
            "stand_in_der_app": bundled,
            "neuer_stand_verfuegbar": bool(rev and bundled and rev < bundled),
        }
