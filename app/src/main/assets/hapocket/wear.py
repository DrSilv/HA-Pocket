"""Speicher schonen (Ausbauplan Punkt 24): seltener in die Datenbank schreiben, harmlose Meldungen ausblenden.

1. Datenbank: Home Assistant schreibt standardmäßig alle 5 s in seine Datenbank (`recorder: commit_interval`).
   Ohne configuration.yaml anzufassen stellt die Erweiterung den Takt im laufenden Betrieb um (5/15/30/60 s).
   Hat jemand `commit_interval` selbst in der configuration.yaml gesetzt (≠ 5), bleibt das unangetastet.
   Bei einem Absturz gehen höchstens die Werte der letzten Takt-Sekunden verloren.
   Greift auf interne Teile des Recorders zu (`_commit_listener`, `_async_commit`) – fehlen sie in einer
   künftigen HA-Version, passiert nichts (Status „nicht möglich“), HA läuft normal weiter.

2. Meldungen: Ohne Root kommen unter Android immer wieder dieselben harmlosen Fehlermeldungen
   (/proc/net/psched, aiodhcpwatcher „Permission denied“, dhcp/aiodiscover „Socket not connected“).
   Ein Filter an den Ausgaben des Haupt-Loggers lässt sie weg – sie landen dann weder im Protokoll von HA
   noch im Protokoll der App. Gezählt wird trotzdem.
"""

from __future__ import annotations

from datetime import timedelta
import logging
import re

from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.event import async_call_later, async_track_time_interval

_LOGGER = logging.getLogger(__name__)

HA_DEFAULT_COMMIT = 5
COMMIT_CHOICES = (5, 15, 30, 60)
DEFAULT_COMMIT = 30
DEFAULT_QUIET = True
DATA_ORIG = "hapocket_commit_orig"

# (Logger-Anfang oder "", Muster im Text) – bewusst eng gefasst
HARMLESS = (
    ("", re.compile(r"/proc/net/psched")),
    ("aiodhcpwatcher", re.compile(r"Permission denied|Operation not permitted", re.I)),
    ("homeassistant.components.dhcp", re.compile(r"Permission denied|Operation not permitted|Socket not connected", re.I)),
    ("aiodiscover", re.compile(r"Socket not connected|Permission denied", re.I)),
)


class HarmlessFilter(logging.Filter):
    """Lässt bekannte, unter Android ohne Root normale Meldungen weg."""

    def __init__(self) -> None:
        super().__init__()
        self.hidden = 0

    def filter(self, record: logging.LogRecord) -> bool:
        try:
            msg = record.getMessage()
        except Exception:  # noqa: BLE001
            return True
        text = msg
        if record.exc_info and record.exc_info[1] is not None:
            text = f"{msg} {record.exc_info[1]}"
        for prefix, pattern in HARMLESS:
            if (not prefix or record.name.startswith(prefix)) and pattern.search(text):
                self.hidden += 1
                return False
        return True


class WearControl:
    """Hält Takt und Filter nach den Optionen des Eintrags."""

    def __init__(self, hass: HomeAssistant) -> None:
        self.hass = hass
        self.filter = HarmlessFilter()
        self._filter_on = False
        self._retry = None
        self._tries = 0
        self.commit_state = "warte"  # warte | aktiv | yaml | nicht_moeglich
        self.commit_now: int | None = None
        self.wanted = DEFAULT_COMMIT

    # ---------------------------------------------------------------- Meldungen
    @callback
    def set_quiet(self, on: bool) -> None:
        handlers = logging.getLogger().handlers
        if on and not self._filter_on:
            for h in handlers:
                h.addFilter(self.filter)
            self._filter_on = True
        elif not on and self._filter_on:
            for h in handlers:
                h.removeFilter(self.filter)
            self._filter_on = False

    # ---------------------------------------------------------------- Datenbank
    @callback
    def set_commit(self, seconds: int) -> None:
        self.wanted = seconds if seconds in COMMIT_CHOICES else DEFAULT_COMMIT
        self._tries = 0
        self._apply()

    @callback
    def _apply(self, _now=None) -> None:
        self._retry = None
        try:
            from homeassistant.components.recorder import get_instance
            inst = get_instance(self.hass)
        except Exception:  # noqa: BLE001 – kein Recorder (abgeschaltet)
            self.commit_state = "nicht_moeglich"
            return
        current = getattr(inst, "commit_interval", None)
        listener = getattr(inst, "_commit_listener", None)
        if not isinstance(current, int) or not hasattr(inst, "_async_commit"):
            self.commit_state = "nicht_moeglich"
            return
        orig = self.hass.data.setdefault(DATA_ORIG, current)
        self.commit_now = current
        if orig != HA_DEFAULT_COMMIT:
            self.commit_state = "yaml"  # selbst in configuration.yaml festgelegt → nicht anfassen
            return
        if listener is None:
            # Recorder noch nicht fertig gestartet – später noch einmal
            self._tries += 1
            if self._tries <= 20:
                self.commit_state = "warte"
                self._retry = async_call_later(self.hass, 30, self._apply)
            else:
                self.commit_state = "nicht_moeglich"
            return
        if current == self.wanted:
            self.commit_state = "aktiv"
            return
        try:
            listener()
            inst.commit_interval = self.wanted
            inst._commit_listener = async_track_time_interval(  # noqa: SLF001
                self.hass, inst._async_commit, timedelta(seconds=self.wanted), name="Recorder commit"  # noqa: SLF001
            )
        except Exception:  # noqa: BLE001
            _LOGGER.exception("Datenbank-Takt ließ sich nicht umstellen")
            self.commit_state = "nicht_moeglich"
            return
        self.commit_now = self.wanted
        self.commit_state = "aktiv"
        _LOGGER.info("Datenbank schreibt jetzt alle %s s (vorher %s s)", self.wanted, current)

    @callback
    def stop(self) -> None:
        """Beim Entladen: Filter weg, Takt zurück auf den HA-Standard."""
        if self._retry:
            self._retry()
            self._retry = None
        self.set_quiet(False)
        if self.hass.data.get(DATA_ORIG) == HA_DEFAULT_COMMIT and self.commit_state == "aktiv":
            self.wanted = HA_DEFAULT_COMMIT
            self._apply()

    def info(self) -> dict:
        return {
            "commit": self.wanted,
            "commit_now": self.commit_now,
            "commit_state": self.commit_state,
            "commit_choices": list(COMMIT_CHOICES),
            "quiet": self._filter_on,
            "hidden": self.filter.hidden,
        }
