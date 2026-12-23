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
nach einigen Minuten eine Warnung auf der Seite und als Benachrichtigung in Home Assistant. Dasselbe gilt,
wenn die Steckdose nicht erreichbar ist: Ist sie dabei aus, läuft der Akku sonst unbemerkt leer.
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
UNAVAILABLE_AFTER = 300  # s: kurze Aussetzer und der Start von Home Assistant sind kein Grund zur Warnung
NOTIFICATION_ID = f"{DOMAIN}_battery_guard"

# Text der Benachrichtigung je Problem: deutsch, englisch
MESSAGES = {
    "on_not_charging": (
        "Die Steckdose ist an, aber das Gerät lädt nicht. Ist es die richtige Steckdose, steckt das Ladegerät?",
        "The plug is on, but the device is not charging. Is it the right plug, is the charger plugged in?",
    ),
    "off_still_charging": (
        "Die Steckdose ist aus, aber das Gerät lädt weiter. Hängt das Ladegerät an einer anderen Steckdose?",
        "The plug is off, but the device is still charging. Is the charger connected to another plug?",
    ),
    "switch_unavailable": (
        "Die Steckdose am Ladegerät ist nicht erreichbar, der Akkuschutz kann nicht schalten. "
        "Ist sie gerade aus, läuft der Akku leer. Bitte die Steckdose prüfen oder das Gerät direkt laden.",
        "The plug on the charger cannot be reached, so battery protection cannot switch it. "
        "If it is off right now, the battery will run empty. Please check the plug or charge the device directly.",
    ),
}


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
        self._notified: str | None = None    # Problem, zu dem gerade eine Benachrichtigung steht
        self._gone_since: float | None = None  # seit wann die Steckdose nicht erreichbar ist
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
            self._gone_since = None
            self._clear_notification()
            return
        self._was_enabled = True

        entity_id = opts["entity"]
        target = self.hass.states.get(entity_id)
        if target is None or target.state in ("unavailable", "unknown"):
            now = time.monotonic()
            if self._gone_since is None:
                self._gone_since = now
            self.phase, self.problem = "holding", "switch_unavailable"
            self._want = None  # danach zählt die Wartezeit bis zur Lade-Warnung von vorn
            if now - self._gone_since >= UNAVAILABLE_AFTER:
                self._notify(self.problem)
            return
        self._gone_since = None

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
        if self.problem:
            self._notify(self.problem)
        else:
            self._clear_notification()

    def _notify(self, problem: str) -> None:
        if self._notified == problem:
            return
        self._notified = problem
        german = (self.hass.config.language or "").startswith("de")
        persistent_notification.async_create(
            self.hass,
            MESSAGES[problem][0 if german else 1],
            title="HA-Pocket Akkuschutz" if german else "HA-Pocket battery protection",
            notification_id=NOTIFICATION_ID,
        )

    def _clear_notification(self) -> None:
        if self._notified:
            self._notified = None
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
