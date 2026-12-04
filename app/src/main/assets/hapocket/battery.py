"""Akkuschutz: hält den Akku des Geräts zwischen zwei Grenzen, indem er das Ladegerät schaltet.

Ein Gerät, das dauerhaft am Ladegerät hängt, steht ständig bei 100 % – das lässt den Akku schnell
altern und kann ihn aufblähen. Mit einer schaltbaren Steckdose (oder einem USB-Relais) am Ladegerät
lädt HA-Pocket nur noch zwischen einer unteren und einer oberen Grenze.

Regeln:
- Akku <= untere Grenze  → Steckdose an
- Akku >= obere Grenze   → Steckdose aus
- dazwischen             → bleibt, wie es ist
- Akkustand unbekannt oder App nicht erreichbar → Steckdose an (lieber laden als leer)
- Ausgeschaltet wird der Akkuschutz mit eingeschalteter Steckdose verlassen.

Passt das Laden nicht zur Steckdose (an, aber es lädt nicht – oder aus, aber es lädt weiter), steht
nach einigen Minuten eine Warnung auf der Seite und als Benachrichtigung in Home Assistant.
"""

from __future__ import annotations

import logging
import time

from homeassistant.components import persistent_notification
from homeassistant.core import HomeAssistant, callback

from .const import CONF_BATTERY_GUARD, DOMAIN

_LOGGER = logging.getLogger(__name__)

DEFAULTS = {"enabled": False, "entity": "", "low": 30, "high": 80}
ALLOWED_DOMAINS = ("switch", "light", "input_boolean")
MISMATCH_AFTER = 300  # s: so lange darf das Laden der Steckdose hinterherhinken
MIN_SWITCH_GAP = 60   # s: nicht öfter schalten
NOTIFICATION_ID = f"{DOMAIN}_battery_guard"


def guard_options(entry) -> dict:
    return {**DEFAULTS, **(entry.options.get(CONF_BATTERY_GUARD) or {})}


class BatteryGuard:
    def __init__(self, hass: HomeAssistant, coordinator) -> None:
        self.hass = hass
        self.coordinator = coordinator
        self._last_switch = 0.0
        self._want: bool | None = None       # zuletzt gewünschter Zustand der Steckdose
        self._want_since = 0.0
        self._was_enabled = False
        self._notified = False
        self.problem: str | None = None      # Kurzschlüssel für die Seite
        self.phase = "off"                   # off | charging | discharging | holding | failsafe

    @property
    def options(self) -> dict:
        return guard_options(self.coordinator.entry)

    def status(self) -> dict:
        opts = self.options
        target = self.hass.states.get(opts["entity"]) if opts["entity"] else None
        data = self.coordinator.data or {}
        return {
            **opts,
            "phase": self.phase,
            "problem": self.problem,
            "switch_state": target.state if target else None,
            "level": data.get("battery_level") if self.coordinator.last_update_success else None,
            "charging": data.get("charging") if self.coordinator.last_update_success else None,
        }

    @callback
    def async_evaluate(self) -> None:
        """Nach jedem Abruf des Gerätezustands (alle 30 s) und nach geänderten Einstellungen."""
        opts = self.options
        if not opts["enabled"] or not opts["entity"]:
            if self._was_enabled and opts["entity"]:
                self._set(opts["entity"], True, force=True)  # beim Abschalten nicht ohne Strom dastehen
            self._was_enabled = False
            self.phase, self.problem, self._want = "off", None, None
            self._clear_notification()
            return
        self._was_enabled = True

        entity_id = opts["entity"]
        target = self.hass.states.get(entity_id)
        if target is None or target.state in ("unavailable", "unknown"):
            self.phase, self.problem = "holding", "switch_unavailable"
            return

        data = self.coordinator.data or {}
        level = data.get("battery_level") if self.coordinator.last_update_success else None
        charging = data.get("charging") if self.coordinator.last_update_success else None
        is_on = target.state == "on"

        if level is None:
            want, self.phase = True, "failsafe"
        elif level <= opts["low"]:
            want, self.phase = True, "charging"
        elif level >= opts["high"]:
            want, self.phase = False, "discharging"
        else:
            want = is_on
            self.phase = "charging" if is_on else "discharging"

        if want != self._want:
            self._want, self._want_since = want, time.monotonic()
        if want != is_on:
            self._set(entity_id, want)

        # Passt das Laden zur Steckdose?
        self.problem = None
        settled = time.monotonic() - self._want_since > MISMATCH_AFTER
        if charging is not None and settled and want == is_on:
            if is_on and not charging and level is not None and level < 100:
                self.problem = "on_not_charging"
            elif not is_on and charging:
                self.problem = "off_still_charging"
        if self.problem and not self._notified:
            self._notified = True
            text = (
                "Die Steckdose ist an, aber das Gerät lädt nicht. Ist es die richtige Steckdose, steckt das Ladegerät?"
                if self.problem == "on_not_charging"
                else "Die Steckdose ist aus, aber das Gerät lädt weiter. Hängt das Ladegerät an einer anderen Steckdose?"
            )
            persistent_notification.async_create(self.hass, text, title="HA-Pocket Akkuschutz", notification_id=NOTIFICATION_ID)
        elif not self.problem:
            self._clear_notification()

    def _clear_notification(self) -> None:
        if self._notified:
            self._notified = False
            persistent_notification.async_dismiss(self.hass, NOTIFICATION_ID)

    def _set(self, entity_id: str, on: bool, force: bool = False) -> None:
        now = time.monotonic()
        if not force and now - self._last_switch < MIN_SWITCH_GAP:
            return
        self._last_switch = now
        _LOGGER.info("Akkuschutz: %s wird %s", entity_id, "eingeschaltet" if on else "ausgeschaltet")
        self.hass.async_create_task(
            self.hass.services.async_call(
                "homeassistant", "turn_on" if on else "turn_off", {"entity_id": entity_id}, blocking=False
            )
        )
