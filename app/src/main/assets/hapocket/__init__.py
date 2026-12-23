"""HA-Pocket: Brücke zwischen Home Assistant und der Android-App, in der es läuft.

Die App bietet auf 127.0.0.1:8765 eine kleine Schnittstelle an. Darüber kommen der Zustand des
Handys (Akku, Laden), der Zigbee-Verbindung und die Update-Anzeige für Home Assistant selbst.
Dazu eine eigene Seite in der Seitenleiste (frontend/panel.js) für den Panel-Betrieb: Standby,
Infos unter der Uhr, Helligkeit.
"""

from __future__ import annotations

from datetime import timedelta
import json
import logging
from pathlib import Path
import re

import aiohttp
from aiohttp import web
import voluptuous as vol

from homeassistant.components import frontend, panel_custom, websocket_api
from homeassistant.components.http import KEY_HASS, HomeAssistantView, StaticPathConfig
from homeassistant.config_entries import ConfigEntry, ConfigEntryState
from homeassistant.const import Platform
from homeassistant.core import Event, HomeAssistant, callback
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers.event import async_track_state_change_event
from homeassistant.helpers.update_coordinator import DataUpdateCoordinator, UpdateFailed

from . import ai_setup
from .battery import ALLOWED_DOMAINS, BatteryGuard
from .health import HealthCheck, async_backup_now, async_last_backup, backup_info
from .link import async_local_session
from .matter_link import async_connect_matter
from .wear import COMMIT_CHOICES, DEFAULT_COMMIT, DEFAULT_QUIET, WearControl
from .const import (
    API_URL, CONF_BATTERY_GUARD, CONF_STANDBY_DATE, CONF_STANDBY_INFO, CONF_STANDBY_ITEMS, DOMAIN, TOKEN_FILE,
)

_LOGGER = logging.getLogger(__name__)

PLATFORMS = [
    Platform.UPDATE, Platform.SENSOR, Platform.BINARY_SENSOR, Platform.BUTTON, Platform.LIGHT,
    Platform.SWITCH, Platform.NUMBER, Platform.SELECT, Platform.ASSIST_SATELLITE,
]
PANEL_VERSION = "0.21.0"  # ändert die Adresse von panel.js, damit der Browser eine neue Fassung lädt


def standby_options(entry: ConfigEntry) -> dict:
    """Was im Standby unter der Uhr steht: bis zu drei Einträge mit freier Beschriftung, Datum an/aus."""
    items = entry.options.get(CONF_STANDBY_ITEMS)
    if items is None:  # Fassung 0.5.0 kannte nur eine Liste von Einträgen
        items = [{"entity": e, "label": ""} for e in entry.options.get(CONF_STANDBY_INFO, [])]
    return {"items": list(items)[:3], "date": entry.options.get(CONF_STANDBY_DATE, True)}


class PocketCoordinator(DataUpdateCoordinator[dict]):
    """Fragt die App regelmäßig nach ihrem Zustand."""

    def __init__(self, hass: HomeAssistant, entry: ConfigEntry) -> None:
        super().__init__(
            hass,
            _LOGGER,
            name=DOMAIN,
            update_interval=timedelta(seconds=30),
        )
        self.entry = entry
        self._token: str | None = None
        self._info_sent: str | None = None
        self._unsub_info = None
        self.battery_guard = BatteryGuard(hass, self)
        self.health = HealthCheck(hass, self)
        self.wear = WearControl(hass)

    def _read_token(self) -> str:
        with open(self.hass.config.path(TOKEN_FILE), encoding="utf-8") as f:
            return f.read().strip()

    async def async_headers(self) -> dict:
        if self._token is None:
            self._token = await self.hass.async_add_executor_job(self._read_token)
        return {"Authorization": f"Bearer {self._token}"}

    async def async_call(self, method: str, path: str, params: dict | None = None, timeout: float = 10) -> dict:
        """Aufruf der App mit eigener Wartezeit (Sprachassistent: Abspielen dauert so lange wie die Antwort)."""
        return await self._request(method, path, params, timeout)

    async def _request(self, method: str, path: str, params: dict | None = None, timeout: float = 10) -> dict:
        if self._token is None:
            self._token = await self.hass.async_add_executor_job(self._read_token)
        session = async_local_session(self.hass)
        async with session.request(
            method,
            f"{API_URL}{path}",
            params=params,
            headers={"Authorization": f"Bearer {self._token}"},
            timeout=aiohttp.ClientTimeout(total=timeout),
        ) as resp:
            if resp.status == 401:
                self._token = None
            resp.raise_for_status()
            return await resp.json(content_type=None)

    async def _async_update_data(self) -> dict:
        try:
            return await self._request("GET", "/status")
        except Exception as err:  # noqa: BLE001
            raise UpdateFailed(f"HA-Pocket-App nicht erreichbar: {err}") from err

    async def async_post(self, path: str) -> None:
        try:
            await self._request("POST", path)
        except aiohttp.ClientResponseError as err:
            if err.status == 409 and path.startswith("/z2m/"):
                raise HomeAssistantError(
                    "Zigbee2MQTT-Update gerade nicht möglich: läuft schon, Home Assistant wird aktualisiert oder Zigbee ist aus."
                ) from err
            if err.status == 409 and path.startswith("/app/"):
                raise HomeAssistantError(
                    "App-Update nicht möglich: Update-Server nicht erreichbar oder keine neue Version."
                ) from err
            if err.status == 409:
                raise HomeAssistantError(
                    "Ausschalten nicht erlaubt: In HA-Pocket einmal \"Panel\" öffnen und die Freigabe erteilen."
                ) from err
            raise HomeAssistantError(f"HA-Pocket: {err}") from err
        await self.async_request_refresh()

    @callback
    def async_watch_standby_info(self) -> None:
        """Auf Änderungen der gewählten Einträge hören und die Zeilen dann neu an die App geben."""
        if self._unsub_info is not None:
            self._unsub_info()
            self._unsub_info = None
        ids = [i["entity"] for i in standby_options(self.entry)["items"] if i.get("entity")]

        @callback
        def _changed(event: Event) -> None:
            self.hass.async_create_task(self.async_push_standby_info())

        if ids:
            self._unsub_info = async_track_state_change_event(self.hass, ids, _changed)
        self.hass.async_create_task(self.async_push_standby_info())

    @callback
    def async_stop(self) -> None:
        if self._unsub_info is not None:
            self._unsub_info()
            self._unsub_info = None

    async def async_push_standby_info(self) -> None:
        """Die gewählten Einträge als fertige Textzeilen an die App geben (stehen im Standby unter der Uhr)."""
        opts = standby_options(self.entry)
        lines: list[str] = []
        for item in opts["items"]:
            state = self.hass.states.get(item.get("entity", ""))
            if state is None:
                continue
            value = state.state
            if value in ("unknown", "unavailable"):
                value = "–"
            elif "." in value:
                try:
                    value = f"{round(float(value), 1):g}"
                except ValueError:
                    pass
            unit = state.attributes.get("unit_of_measurement")
            text = f"{value} {unit}" if unit else value
            label = (item.get("label") or "").strip()
            lines.append(f"{label}: {text}" if label else text)
        key = f"{int(opts['date'])}|" + "\n".join(lines)
        if key == self._info_sent:
            return
        try:
            await self._request("POST", "/standby/config", {"date": int(opts["date"])})
            await self._request("POST", "/standby/info", {f"l{i + 1}": line for i, line in enumerate(lines)})
            self._info_sent = key
        except Exception as err:  # noqa: BLE001
            _LOGGER.debug("Standby-Infos nicht übertragen: %s", err)


def _entry(hass: HomeAssistant) -> ConfigEntry | None:
    entries = hass.config_entries.async_entries(DOMAIN)
    return entries[0] if entries else None


@websocket_api.websocket_command({vol.Required("type"): "hapocket/standby/get"})
@websocket_api.require_admin
@callback
def _ws_standby_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    entry = _entry(hass)
    if entry is None:
        connection.send_error(msg["id"], "not_found", "HA-Pocket ist nicht eingerichtet")
        return
    connection.send_result(msg["id"], standby_options(entry))


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/standby/set",
    vol.Required("items"): vol.All(
        [vol.Schema({vol.Required("entity"): str, vol.Optional("label", default=""): vol.All(str, vol.Length(max=24))})],
        vol.Length(max=3),
    ),
    vol.Optional("date", default=True): bool,
})
@websocket_api.require_admin
@callback
def _ws_standby_set(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    entry = _entry(hass)
    if entry is None:
        connection.send_error(msg["id"], "not_found", "HA-Pocket ist nicht eingerichtet")
        return
    hass.config_entries.async_update_entry(
        entry, options={**entry.options, CONF_STANDBY_ITEMS: msg["items"], CONF_STANDBY_DATE: msg["date"]}
    )
    connection.send_result(msg["id"], {"ok": True})


def _mqtt_view(status: dict) -> dict:
    return {
        "available": bool(status.get("mqtt_available")),
        "lan": bool(status.get("mqtt_lan")),
        "users": list(status.get("mqtt_users") or []),
        "addresses": list(status.get("mqtt_addresses") or []),
    }


ANIMATION_TYPES = ("gif", "webp", "png", "jpg", "jpeg", "mp4", "webm")
ANIMATION_MAX_BYTES = 15 * 1024 * 1024


def _animation_dir(hass: HomeAssistant) -> Path:
    return Path(hass.config.path("hapocket"))


def _animation_info(hass: HomeAssistant) -> dict | None:
    """Eigene Animation zum Weckwort: liegt als /config/hapocket/animation.<endung>, die App liest sie dort."""
    folder = _animation_dir(hass)
    for ext in ANIMATION_TYPES:
        file = folder / f"animation.{ext}"
        if file.is_file():
            name = file.name
            try:
                name = (folder / "animation.name").read_text(encoding="utf-8").strip() or name
            except OSError:
                pass
            return {"name": name, "size": file.stat().st_size}
    return None


def _animation_remove(hass: HomeAssistant) -> None:
    folder = _animation_dir(hass)
    for ext in (*ANIMATION_TYPES, "name"):
        (folder / f"animation.{ext}").unlink(missing_ok=True)


def _animation_save(hass: HomeAssistant, ext: str, name: str, data: bytes) -> None:
    folder = _animation_dir(hass)
    folder.mkdir(parents=True, exist_ok=True)
    _animation_remove(hass)
    (folder / f"animation.{ext}").write_bytes(data)
    (folder / "animation.name").write_text(name[:120], encoding="utf-8")


class AnimationView(HomeAssistantView):
    """Hochladen/Entfernen der eigenen Animation (Seite „HA-Pocket“ → „Sprache“). Nur für Administratoren."""

    url = "/api/hapocket/animation"
    name = "api:hapocket:animation"

    async def post(self, request: web.Request) -> web.Response:
        if not request["hass_user"].is_admin:
            return self.json_message("Nur für Administratoren", 403)
        hass = request.app[KEY_HASS]
        reader = await request.multipart()
        field = await reader.next()
        while field is not None and field.name != "file":
            field = await reader.next()
        if field is None:
            return self.json_message("Keine Datei erhalten", 400)
        name = (field.filename or "animation").replace("\\", "/").rsplit("/", 1)[-1]
        ext = name.rsplit(".", 1)[-1].lower() if "." in name else ""
        if ext not in ANIMATION_TYPES:
            return self.json_message("Dieser Dateityp geht nicht. Möglich sind GIF, WebP, PNG, JPG, MP4 und WebM.", 400)
        data = bytearray()
        while chunk := await field.read_chunk(65536):
            data.extend(chunk)
            if len(data) > ANIMATION_MAX_BYTES:
                return self.json_message("Die Datei ist zu groß (höchstens 15 MB).", 413)
        if not data:
            return self.json_message("Die Datei ist leer", 400)
        await hass.async_add_executor_job(_animation_save, hass, ext, name, bytes(data))
        return self.json({"name": name, "size": len(data)})

    async def delete(self, request: web.Request) -> web.Response:
        if not request["hass_user"].is_admin:
            return self.json_message("Nur für Administratoren", 403)
        hass = request.app[KEY_HASS]
        await hass.async_add_executor_job(_animation_remove, hass)
        return self.json({"ok": True})


WAKEWORD_MAX_BYTES = 5 * 1024 * 1024  # microWakeWord-Modelle sind meist unter 100 KB


def _wakeword_id(filename: str) -> str:
    """Dateiname → Kennung des Weckworts (klein, nur a–z, 0–9, _)."""
    stem = filename.replace("\\", "/").rsplit("/", 1)[-1].rsplit(".", 1)[0].lower()
    return re.sub(r"_+", "_", re.sub(r"[^a-z0-9_]", "_", stem)).strip("_")[:40] or "eigenes_weckwort"


def _wakeword_save(hass: HomeAssistant, wid: str, model: bytes | None, meta: dict | None) -> None:
    folder = Path(hass.config.path("hapocket", "wakeword"))
    folder.mkdir(parents=True, exist_ok=True)
    if model is not None:
        (folder / f"{wid}.json").unlink(missing_ok=True)  # alte Beschreibung gehört nicht zum neuen Modell
        (folder / f"{wid}.tflite").write_bytes(model)
    if meta is not None:
        (folder / f"{wid}.json").write_text(json.dumps(meta, ensure_ascii=False), encoding="utf-8")


def _wakeword_remove(hass: HomeAssistant, wid: str) -> None:
    folder = Path(hass.config.path("hapocket", "wakeword"))
    for ext in ("tflite", "json"):
        (folder / f"{wid}.{ext}").unlink(missing_ok=True)


class WakeWordView(HomeAssistantView):
    """Eigenes Weckwort hochladen/entfernen (microWakeWord: .tflite + .json). Nur für Administratoren."""

    url = "/api/hapocket/wakeword"
    name = "api:hapocket:wakeword"

    async def post(self, request: web.Request) -> web.Response:
        if not request["hass_user"].is_admin:
            return self.json_message("Nur für Administratoren", 403)
        hass = request.app[KEY_HASS]
        model: tuple[str, bytes] | None = None
        meta: tuple[str, dict] | None = None
        reader = await request.multipart()
        while (field := await reader.next()) is not None:
            if field.name != "file":
                continue
            fname = field.filename or ""
            ext = fname.rsplit(".", 1)[-1].lower() if "." in fname else ""
            if ext not in ("tflite", "json"):
                return self.json_message(f"„{fname}“ passt nicht – gebraucht wird die .tflite-Datei (und die .json dazu).", 400)
            data = bytearray()
            while chunk := await field.read_chunk(65536):
                data.extend(chunk)
                if len(data) > WAKEWORD_MAX_BYTES:
                    return self.json_message("Die Datei ist zu groß (höchstens 5 MB).", 413)
            if ext == "tflite":
                if len(data) < 16 or data[4:8] != b"TFL3":
                    return self.json_message(f"„{fname}“ ist keine TensorFlow-Lite-Datei.", 400)
                model = (fname, bytes(data))
            else:
                try:
                    parsed = json.loads(bytes(data).decode("utf-8"))
                except ValueError:
                    return self.json_message(f"„{fname}“ lässt sich nicht lesen (kein gültiges JSON).", 400)
                if not isinstance(parsed, dict) or not isinstance(parsed.get("micro"), dict):
                    return self.json_message(
                        f"„{fname}“ ist keine microWakeWord-Beschreibung. openWakeWord-Modelle gehen hier nicht.", 400)
                meta = (fname, parsed)
        if model is None and meta is None:
            return self.json_message("Keine Datei erhalten", 400)
        # Kennung: aus der Beschreibung (sonst aus dem Modell) – beide Dateien landen unter demselben Namen
        wid = _wakeword_id(meta[0] if meta else model[0])
        folder = Path(hass.config.path("hapocket", "wakeword"))
        if model is None and not await hass.async_add_executor_job((folder / f"{wid}.tflite").is_file):
            return self.json_message("Die .tflite-Datei fehlt – bitte beide Dateien zusammen auswählen.", 400)
        await hass.async_add_executor_job(
            _wakeword_save, hass, wid, model[1] if model else None, meta[1] if meta else None)
        label = str((meta[1] if meta else {}).get("wake_word") or wid)
        return self.json({"id": wid, "name": label})

    async def delete(self, request: web.Request) -> web.Response:
        if not request["hass_user"].is_admin:
            return self.json_message("Nur für Administratoren", 403)
        wid = request.query.get("id", "")
        if not re.fullmatch(r"[a-z0-9_]{1,40}", wid):
            return self.json_message("Unbekanntes Weckwort", 400)
        await request.app[KEY_HASS].async_add_executor_job(_wakeword_remove, request.app[KEY_HASS], wid)
        return self.json({"ok": True})


def _wake_view(status: dict) -> dict:
    return {
        "enabled": bool(status.get("wakeword")),
        "running": bool(status.get("wakeword_running")),
        "model": status.get("wakeword_model"),
        "models": dict(status.get("wakeword_labels") or {}),
        "custom": list(status.get("wakeword_custom") or []),
        "mic": bool(status.get("wakeword_mic")),
        "error": status.get("wakeword_error"),
        "last": status.get("wakeword_last"),
        "cutoff": status.get("wakeword_cutoff") or 0,
        "beep": bool(status.get("wakeword_beep", True)),
        "wake": bool(status.get("wakeword_wake", True)),
        "anim": status.get("wakeword_anim") or "eclipse",
        "voice": bool(status.get("voice", False)),
        "voice_supported": "voice" in status,
        "voice_connected": bool(status.get("voice_connected")),
        "voice_state": status.get("voice_state") or "idle",
        "voice_volume": status.get("voice_volume", -1),
    }


async def _mqtt_call(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict,
                     method: str, path: str, params: dict | None = None, view=_mqtt_view) -> None:
    """Gibt eine Einstellung an die App weiter und antwortet mit dem neuen Stand (MQTT, Weckwort)."""
    entry = _entry(hass)
    if entry is None or getattr(entry, "runtime_data", None) is None:
        connection.send_error(msg["id"], "not_found", "HA-Pocket ist nicht eingerichtet")
        return
    coordinator: PocketCoordinator = entry.runtime_data
    try:
        if coordinator._token is None:  # noqa: SLF001
            coordinator._token = await hass.async_add_executor_job(coordinator._read_token)  # noqa: SLF001
        session = async_local_session(hass)
        async with session.request(
            method, f"{API_URL}{path}", params=params,
            headers={"Authorization": f"Bearer {coordinator._token}"},  # noqa: SLF001
            timeout=aiohttp.ClientTimeout(total=30),
        ) as resp:
            body = await resp.json(content_type=None)
            if resp.status != 200:
                connection.send_error(msg["id"], "app_error", str(body.get("error") or f"HTTP {resp.status}"))
                return
    except Exception as err:  # noqa: BLE001
        connection.send_error(msg["id"], "app_unreachable", f"HA-Pocket-App nicht erreichbar: {err}")
        return
    connection.send_result(msg["id"], view(body))
    await coordinator.async_request_refresh()


@websocket_api.websocket_command({vol.Required("type"): "hapocket/mqtt/get"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_mqtt_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "GET", "/status")


# --- Wecker und Timer (Reiter „Wecker“) ------------------------------------------------------------------

def _clock_view(body: dict) -> dict:
    return body.get("clock", body) if isinstance(body, dict) else {}


@websocket_api.websocket_command({vol.Required("type"): "hapocket/clock/get"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_clock_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "GET", "/clock", view=_clock_view)


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/clock/set",
    vol.Optional("sound"): vol.In(["alarm", "beep"]),
    vol.Optional("ramp"): vol.All(int, vol.Range(min=0, max=300)),
    vol.Optional("volume"): vol.All(int, vol.Range(min=10, max=100)),
    vol.Optional("snooze"): vol.All(int, vol.Range(min=1, max=60)),
    vol.Optional("timer_sound"): bool,
    vol.Optional("timer_show"): bool,
    vol.Optional("alarms"): [{
        vol.Required("id"): int,
        vol.Required("hour"): vol.All(int, vol.Range(min=0, max=23)),
        vol.Required("minute"): vol.All(int, vol.Range(min=0, max=59)),
        vol.Optional("days", default=0): vol.All(int, vol.Range(min=0, max=127)),
        vol.Optional("label", default=""): vol.All(str, vol.Length(max=40)),
        vol.Optional("enabled", default=True): bool,
    }],
})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_clock_set(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    if "alarms" in msg:
        await _mqtt_call(hass, connection, msg, "POST", "/clock/alarms",
                         {"list": json.dumps(msg["alarms"][:10])}, view=_clock_view)
        return
    params = {k: (int(v) if isinstance(v, bool) else v) for k, v in msg.items()
              if k in ("sound", "ramp", "volume", "snooze", "timer_sound", "timer_show")}
    await _mqtt_call(hass, connection, msg, "POST", "/clock", params, view=_clock_view)


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/clock/action",
    vol.Required("action"): vol.In(["stop", "snooze", "test_alarm", "test_timer", "cancel_timer"]),
    vol.Optional("timer_id"): str,
})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_clock_action(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    action = msg["action"]
    if action in ("stop", "snooze"):
        await _mqtt_call(hass, connection, msg, "POST", "/clock/stop", {"snooze": int(action == "snooze")}, view=_clock_view)
    elif action == "cancel_timer":
        manager = hass.data.get("intent.timer")
        tid = msg.get("timer_id", "")
        if manager is not None and tid in manager.timers:
            await manager.async_cancel_timer(tid)
        await _mqtt_call(hass, connection, msg, "GET", "/clock", view=_clock_view)
    else:
        await _mqtt_call(hass, connection, msg, "POST", "/clock/test",
                         {"kind": "alarm" if action == "test_alarm" else "timer"}, view=_clock_view)


# --- Bewegungsmelder (Kamera) ----------------------------------------------------------------------------

def _motion_view(body: dict) -> dict:
    return body.get("motion", body) if isinstance(body, dict) else {}


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/motion/set",
    vol.Optional("enabled"): bool,
    vol.Optional("sensitivity"): vol.All(int, vol.Range(min=1, max=5)),
    vol.Optional("wake"): bool,
})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_motion_set(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    params = {}
    if "enabled" in msg:
        params["on"] = int(msg["enabled"])
    if "sensitivity" in msg:
        params["sens"] = msg["sensitivity"]
    if "wake" in msg:
        params["wake"] = int(msg["wake"])
    await _mqtt_call(hass, connection, msg, "POST", "/motion", params, view=_motion_view)


@websocket_api.websocket_command({vol.Required("type"): "hapocket/motion/get"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_motion_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "GET", "/status", view=_motion_view)


@websocket_api.websocket_command({vol.Required("type"): "hapocket/mqtt/set", vol.Required("lan"): bool})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_mqtt_set(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "POST", "/mqtt/lan", {"on": int(msg["lan"])})


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/mqtt/user",
    vol.Required("name"): vol.All(str, vol.Length(min=1, max=64)),
    vol.Optional("password"): vol.All(str, vol.Length(min=8, max=128)),
    vol.Optional("delete", default=False): bool,
})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_mqtt_user(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    if msg["delete"]:
        params = {"name": msg["name"], "delete": 1}
    elif "password" in msg:
        params = {"name": msg["name"], "password": msg["password"]}
    else:
        connection.send_error(msg["id"], "invalid_format", "Passwort fehlt")
        return
    await _mqtt_call(hass, connection, msg, "POST", "/mqtt/user", params)


# --- ESPHome Builder (Reiter „ESPHome“) -----------------------------------------------------------------

def _esphome_view(body: dict) -> dict:
    return body.get("esphome", body) if isinstance(body, dict) else {}


@websocket_api.websocket_command({vol.Required("type"): "hapocket/esphome/get"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_esphome_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "GET", "/status", view=_esphome_view)


@websocket_api.websocket_command({vol.Required("type"): "hapocket/esphome/set", vol.Required("on"): bool})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_esphome_set(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "POST", "/esphome", {"on": int(msg["on"])}, view=_esphome_view)


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/esphome/flash",
    vol.Required("name"): vol.All(str, vol.Length(min=1, max=128)),
})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_esphome_flash(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "POST", "/esphome/flash", {"name": msg["name"]}, view=_esphome_view)


# --- Matter-Server (Reiter „Matter“, Test) ---------------------------------------------------------------

def _matter_view(hass: HomeAssistant):
    """Zustand aus der App plus: Ist die Integration „Matter“ schon mit diesem Server verbunden?"""
    def view(body: dict) -> dict:
        data = dict(body.get("matter") or {}) if isinstance(body, dict) else {}
        entries = hass.config_entries.async_entries("matter")
        data["ha"] = "none" if not entries else (
            "ours" if any(e.data.get("url") == data.get("url") for e in entries) else "other")
        data["ha_loaded"] = any(e.state is ConfigEntryState.LOADED for e in entries)
        return data
    return view


@websocket_api.websocket_command({vol.Required("type"): "hapocket/matter/get"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_matter_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "GET", "/status", view=_matter_view(hass))


@websocket_api.websocket_command({vol.Required("type"): "hapocket/matter/set", vol.Required("on"): bool})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_matter_set(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "POST", "/matter", {"on": int(msg["on"])}, view=_matter_view(hass))


@websocket_api.websocket_command({vol.Required("type"): "hapocket/matter/connect"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_matter_connect(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    """Integration „Matter“ mit dem Server in diesem Gerät einrichten (sonst müsste man die Adresse eintippen)."""
    try:
        await async_connect_matter(hass)
    except HomeAssistantError as err:
        connection.send_error(msg["id"], "failed", str(err))
        return
    await _mqtt_call(hass, connection, msg, "GET", "/status", view=_matter_view(hass))


# --- Speicher schonen (Übersicht → „Speicher schonen“) --------------------------------------------------

CONF_COMMIT = "commit_interval"
CONF_QUIET = "quiet_logs"


@callback
def _apply_wear(entry: ConfigEntry) -> None:
    wear = entry.runtime_data.wear
    wear.set_quiet(bool(entry.options.get(CONF_QUIET, DEFAULT_QUIET)))
    wear.set_commit(int(entry.options.get(CONF_COMMIT, DEFAULT_COMMIT)))


@websocket_api.websocket_command({vol.Required("type"): "hapocket/wear/get"})
@websocket_api.require_admin
@callback
def _ws_wear_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    entry = _entry(hass)
    if entry is None:
        connection.send_error(msg["id"], "not_found", "HA-Pocket ist nicht eingerichtet")
        return
    connection.send_result(msg["id"], entry.runtime_data.wear.info())


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/wear/set",
    vol.Optional("commit"): vol.In(COMMIT_CHOICES),
    vol.Optional("quiet"): bool,
})
@websocket_api.require_admin
@callback
def _ws_wear_set(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    entry = _entry(hass)
    if entry is None:
        connection.send_error(msg["id"], "not_found", "HA-Pocket ist nicht eingerichtet")
        return
    opts = dict(entry.options)
    if "commit" in msg:
        opts[CONF_COMMIT] = msg["commit"]
    if "quiet" in msg:
        opts[CONF_QUIET] = msg["quiet"]
    hass.config_entries.async_update_entry(entry, options=opts)
    _apply_wear(entry)
    connection.send_result(msg["id"], entry.runtime_data.wear.info())


# --- Backup (Reiter „Backup“) -------------------------------------------------------------------------------

@websocket_api.websocket_command({vol.Required("type"): "hapocket/backup/get"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_backup_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    info = backup_info(hass)
    if info.get("available"):
        info["last_backup"] = await async_last_backup(hass)
    info["sd"] = await _sd_diag(hass)
    connection.send_result(msg["id"], info)


async def _sd_diag(hass: HomeAssistant) -> dict:
    """SD-Karte: was die App sieht (app) und ob Home Assistant darauf schreiben kann (ha)."""
    from .backup import sd_state

    entry = _entry(hass)
    data = getattr(getattr(entry, "runtime_data", None), "data", None) or {}
    ha = await hass.async_add_executor_job(sd_state)
    agent = False
    try:
        from homeassistant.components.backup import async_get_manager
        agent = f"{DOMAIN}.sdcard" in async_get_manager(hass).backup_agents
    except Exception:  # noqa: BLE001
        pass
    return {"app": data.get("sd_card"), "ha": ha, "agent": agent}


@websocket_api.websocket_command({vol.Required("type"): "hapocket/backup/now"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_backup_now(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    try:
        await async_backup_now(hass, "HA-Pocket Backup")
    except Exception as err:  # noqa: BLE001
        connection.send_error(msg["id"], "backup_failed", str(err))
        return
    info = backup_info(hass)
    info["last_backup"] = await async_last_backup(hass)
    connection.send_result(msg["id"], info)


# --- Fernzugriff (Tailscale, Reiter „Fernzugriff“) ---------------------------------------------------------

def _remote_view(body: dict) -> dict:
    return body.get("remote", body) if isinstance(body, dict) else {}


@websocket_api.websocket_command({vol.Required("type"): "hapocket/remote/get"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_remote_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "GET", "/status", view=_remote_view)


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/remote/set",
    vol.Optional("on"): bool,
    vol.Optional("server"): vol.All(str, vol.Length(max=200)),
    vol.Optional("hostname"): vol.All(str, vol.Length(max=63)),
})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_remote_set(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    if "on" not in msg:  # nur Einstellungen merken (Server, Gerätename)
        params = {k: msg[k] for k in ("server", "hostname") if k in msg}
        await _mqtt_call(hass, connection, msg, "POST", "/remote/config", params, view=_remote_view)
        return
    await _mqtt_call(hass, connection, msg, "POST", "/remote", {"on": int(msg["on"])}, view=_remote_view)


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/remote/login",
    vol.Optional("key"): vol.All(str, vol.Length(max=200)),
})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_remote_login(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    params = {"key": msg["key"].strip()} if msg.get("key", "").strip() else None
    await _mqtt_call(hass, connection, msg, "POST", "/remote/login", params, view=_remote_view)


@websocket_api.websocket_command({vol.Required("type"): "hapocket/remote/logout"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_remote_logout(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "POST", "/remote/logout", view=_remote_view)


@websocket_api.websocket_command({vol.Required("type"): "hapocket/battery/get"})
@websocket_api.require_admin
@callback
def _ws_battery_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    entry = _entry(hass)
    if entry is None or getattr(entry, "runtime_data", None) is None:
        connection.send_error(msg["id"], "not_found", "HA-Pocket ist nicht eingerichtet")
        return
    connection.send_result(msg["id"], entry.runtime_data.battery_guard.status())


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/battery/set",
    vol.Required("enabled"): bool,
    vol.Optional("entity", default=""): str,
    vol.Required("low"): vol.All(vol.Coerce(int), vol.Range(min=5, max=80)),
    vol.Required("high"): vol.All(vol.Coerce(int), vol.Range(min=20, max=100)),
})
@websocket_api.require_admin
@callback
def _ws_battery_set(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    entry = _entry(hass)
    if entry is None or getattr(entry, "runtime_data", None) is None:
        connection.send_error(msg["id"], "not_found", "HA-Pocket ist nicht eingerichtet")
        return
    entity = msg["entity"].strip()
    if msg["high"] - msg["low"] < 10:
        connection.send_error(msg["id"], "invalid_format", "Die obere Grenze muss mindestens 10 % über der unteren liegen.")
        return
    if msg["enabled"] and (entity.split(".")[0] not in ALLOWED_DOMAINS or hass.states.get(entity) is None):
        connection.send_error(msg["id"], "invalid_format", "Bitte eine vorhandene schaltbare Steckdose wählen (Schalter).")
        return
    hass.config_entries.async_update_entry(entry, options={
        **entry.options,
        CONF_BATTERY_GUARD: {"enabled": msg["enabled"], "entity": entity, "low": msg["low"], "high": msg["high"]},
    })
    guard = entry.runtime_data.battery_guard
    guard.async_evaluate()
    connection.send_result(msg["id"], guard.status())


@websocket_api.websocket_command({vol.Required("type"): "hapocket/wakeword/get"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_wake_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    await _mqtt_call(hass, connection, msg, "GET", "/status", view=_wake_view)


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/wakeword/set",
    vol.Optional("enabled"): bool,
    vol.Optional("model"): vol.All(str, vol.Match(r"^[a-z0-9_]{1,40}$")),
    vol.Optional("cutoff"): vol.All(vol.Coerce(float), vol.Range(min=0, max=0.99)),
    vol.Optional("beep"): bool,
    vol.Optional("wake"): bool,
    vol.Optional("anim"): vol.In(["none", "eclipse", "custom"]),
    vol.Optional("voice"): bool,
    vol.Optional("volume"): vol.All(int, vol.Range(min=-1, max=100)),
})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_wake_set(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    params: dict = {}
    if "enabled" in msg:
        params["on"] = int(msg["enabled"])
    if "model" in msg:
        params["model"] = msg["model"]
    if "cutoff" in msg:
        params["cutoff"] = msg["cutoff"]
    if "beep" in msg:
        params["beep"] = int(msg["beep"])
    if "wake" in msg:
        params["wake"] = int(msg["wake"])
    if "anim" in msg:
        params["anim"] = msg["anim"]
    if "voice" in msg:
        params["voice"] = int(msg["voice"])
    if "volume" in msg:
        params["volume"] = msg["volume"]
    await _mqtt_call(hass, connection, msg, "POST", "/wakeword", params, view=_wake_view)


@websocket_api.websocket_command({vol.Required("type"): "hapocket/wakeword/test"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_wake_test(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    """Zeigt die Animation am Gerät, ohne Ton (zum Ausprobieren)."""
    await _mqtt_call(hass, connection, msg, "POST", "/wakeword/test", view=lambda body: {"visible": bool(body.get("visible"))})


@websocket_api.websocket_command({vol.Required("type"): "hapocket/voice/listen"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_voice_listen(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    """Zuhören ohne Weckwort (Knopf „Jetzt zuhören“)."""
    await _mqtt_call(hass, connection, msg, "POST", "/voice/listen", view=lambda body: {"ok": True})


@websocket_api.websocket_command({vol.Required("type"): "hapocket/ai/list"})
@websocket_api.require_admin
@callback
def _ws_ai_list(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    connection.send_result(msg["id"], {"providers": ai_setup.async_list(hass)})


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/ai/models",
    vol.Required("provider"): vol.In(list(ai_setup.PROVIDERS)),
    vol.Optional("api_key", default=""): vol.All(str, vol.Length(max=400)),
})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_ai_models(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    try:
        connection.send_result(msg["id"], await ai_setup.async_models(hass, msg["provider"], msg["api_key"]))
    except ai_setup.AiError as err:
        connection.send_error(msg["id"], "ai_error", str(err))


@websocket_api.websocket_command({
    vol.Required("type"): "hapocket/ai/setup",
    vol.Required("provider"): vol.In(list(ai_setup.PROVIDERS)),
    vol.Optional("api_key", default=""): vol.All(str, vol.Length(max=400)),
    vol.Required("model"): vol.All(str, vol.Length(min=1, max=200)),
})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_ai_setup(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    try:
        connection.send_result(msg["id"], await ai_setup.async_setup(hass, msg["provider"], msg["api_key"], msg["model"]))
    except ai_setup.AiError as err:
        connection.send_error(msg["id"], "ai_error", str(err))
    except Exception as err:  # noqa: BLE001
        _LOGGER.exception("KI-Assistent: Einrichtung fehlgeschlagen")
        connection.send_error(msg["id"], "ai_error", f"Das hat nicht geklappt: {err}")


@websocket_api.websocket_command({vol.Required("type"): "hapocket/animation/get"})
@websocket_api.require_admin
@websocket_api.async_response
async def _ws_animation_get(hass: HomeAssistant, connection: websocket_api.ActiveConnection, msg: dict) -> None:
    connection.send_result(msg["id"], {"custom": await hass.async_add_executor_job(_animation_info, hass)})


async def _async_register_panel(hass: HomeAssistant) -> None:
    """Seite „HA-Pocket“ in der Seitenleiste (nur für Administratoren)."""
    if not hass.data.get(f"{DOMAIN}_static"):
        hass.data[f"{DOMAIN}_static"] = True
        await hass.http.async_register_static_paths(
            [StaticPathConfig(f"/{DOMAIN}_static", str(Path(__file__).parent / "frontend"), False)]
        )
        websocket_api.async_register_command(hass, _ws_standby_get)
        websocket_api.async_register_command(hass, _ws_standby_set)
        websocket_api.async_register_command(hass, _ws_mqtt_get)
        websocket_api.async_register_command(hass, _ws_mqtt_set)
        websocket_api.async_register_command(hass, _ws_mqtt_user)
        websocket_api.async_register_command(hass, _ws_esphome_get)
        websocket_api.async_register_command(hass, _ws_esphome_set)
        websocket_api.async_register_command(hass, _ws_esphome_flash)
        websocket_api.async_register_command(hass, _ws_matter_get)
        websocket_api.async_register_command(hass, _ws_matter_set)
        websocket_api.async_register_command(hass, _ws_matter_connect)
        websocket_api.async_register_command(hass, _ws_backup_get)
        websocket_api.async_register_command(hass, _ws_wear_get)
        websocket_api.async_register_command(hass, _ws_wear_set)
        websocket_api.async_register_command(hass, _ws_backup_now)
        websocket_api.async_register_command(hass, _ws_remote_get)
        websocket_api.async_register_command(hass, _ws_remote_set)
        websocket_api.async_register_command(hass, _ws_remote_login)
        websocket_api.async_register_command(hass, _ws_remote_logout)
        websocket_api.async_register_command(hass, _ws_battery_get)
        websocket_api.async_register_command(hass, _ws_battery_set)
        websocket_api.async_register_command(hass, _ws_wake_get)
        websocket_api.async_register_command(hass, _ws_wake_set)
        websocket_api.async_register_command(hass, _ws_wake_test)
        websocket_api.async_register_command(hass, _ws_voice_listen)
        websocket_api.async_register_command(hass, _ws_animation_get)
        websocket_api.async_register_command(hass, _ws_ai_list)
        websocket_api.async_register_command(hass, _ws_ai_models)
        websocket_api.async_register_command(hass, _ws_ai_setup)
        websocket_api.async_register_command(hass, _ws_clock_get)
        websocket_api.async_register_command(hass, _ws_clock_set)
        websocket_api.async_register_command(hass, _ws_clock_action)
        websocket_api.async_register_command(hass, _ws_motion_get)
        websocket_api.async_register_command(hass, _ws_motion_set)
        hass.http.register_view(AnimationView())
        hass.http.register_view(WakeWordView())
    if DOMAIN not in hass.data.get(frontend.DATA_PANELS, {}):
        await panel_custom.async_register_panel(
            hass,
            frontend_url_path=DOMAIN,
            webcomponent_name="hapocket-panel",
            sidebar_title="HA-Pocket",
            sidebar_icon="mdi:tablet-dashboard",
            module_url=f"/{DOMAIN}_static/panel.js?v={PANEL_VERSION}",
            require_admin=True,
            config={},
        )


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry) -> bool:
    coordinator = PocketCoordinator(hass, entry)
    await coordinator.async_config_entry_first_refresh()
    entry.runtime_data = coordinator
    await hass.config_entries.async_forward_entry_setups(entry, PLATFORMS)
    try:
        await _async_register_panel(hass)
    except Exception as err:  # noqa: BLE001 – die Seite ist ein Extra, der Rest soll trotzdem laufen
        _LOGGER.warning("Seite in der Seitenleiste konnte nicht angelegt werden: %s", err)
    coordinator.async_watch_standby_info()
    entry.async_on_unload(coordinator.async_add_listener(coordinator.battery_guard.async_evaluate))
    coordinator.battery_guard.async_evaluate()
    entry.async_on_unload(coordinator.async_add_listener(coordinator.health.async_evaluate))
    coordinator.health.async_evaluate()
    _apply_wear(entry)
    entry.async_on_unload(coordinator.wear.stop)
    entry.async_on_unload(coordinator.async_stop)
    entry.async_on_unload(entry.add_update_listener(_async_options_updated))
    # Speicherort „SD-Karte“ für Backups (backup.py) an- bzw. abmelden
    from .backup import async_notify_backup_listeners
    async_notify_backup_listeners(hass)
    entry.async_on_unload(lambda: async_notify_backup_listeners(hass))
    return True


async def _async_options_updated(hass: HomeAssistant, entry: ConfigEntry) -> None:
    # Kein Neuladen: nur neu hinhören und die Zeilen frisch übertragen
    entry.runtime_data.async_watch_standby_info()
    entry.runtime_data.battery_guard.async_evaluate()
    _apply_wear(entry)


async def async_unload_entry(hass: HomeAssistant, entry: ConfigEntry) -> bool:
    frontend.async_remove_panel(hass, DOMAIN, warn_if_unknown=False)
    return await hass.config_entries.async_unload_platforms(entry, PLATFORMS)
