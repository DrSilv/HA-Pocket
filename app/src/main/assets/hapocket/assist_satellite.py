"""Sprachassistent: Das Gerät, auf dem HA-Pocket läuft, als Sprach-Satellit von Home Assistant.

Die App erkennt das Weckwort selbst und reicht danach den Ton vom Mikrofon weiter (`GET /voice/stream`,
bleibt offen). Hier wird daraus eine Anfrage an den gewählten Assistenten; die gesprochene Antwort
spielt die App ab (`POST /voice/play`, antwortet erst, wenn sie zu Ende gespielt ist).

Der Strom besteht aus Päckchen: 1 Byte Art, 2 Byte Länge, Inhalt.
  0 = Lebenszeichen, 1 = Frage beginnt (Inhalt: gesprochenes Weckwort oder leer), 2 = Ton, 3 = Frage zu Ende.
"""

from __future__ import annotations

import asyncio
import json
import logging
from urllib.parse import urlparse

import aiohttp

from homeassistant.components import intent
from homeassistant.components.intent.const import TIMER_DATA
from homeassistant.components.assist_pipeline import PipelineEvent, PipelineEventType, PipelineStage
from homeassistant.components.assist_satellite import (
    AssistSatelliteAnnouncement,
    AssistSatelliteConfiguration,
    AssistSatelliteEntity,
    AssistSatelliteEntityFeature,
    AssistSatelliteWakeWord,
)
from homeassistant.config_entries import ConfigEntry
from homeassistant.const import Platform
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import entity_registry as er
from homeassistant.helpers.entity_platform import AddEntitiesCallback

from .const import API_URL, DOMAIN, SATELLITE_ID
from .entity import PocketEntity
from .link import async_local_session

_LOGGER = logging.getLogger(__name__)

_LOCAL_PATHS = ("/api/tts_proxy/", "/api/assist_satellite/")


async def async_setup_entry(hass: HomeAssistant, entry: ConfigEntry, async_add_entities: AddEntitiesCallback) -> None:
    async_add_entities([PocketSatellite(entry.runtime_data)])


def _local(url: str) -> str:
    """Adressen, die auf dieses Home Assistant zeigen, als Pfad weitergeben – die App holt sie über 127.0.0.1."""
    parsed = urlparse(url)
    if parsed.scheme and parsed.path.startswith(_LOCAL_PATHS):
        return parsed.path + (f"?{parsed.query}" if parsed.query else "")
    return url


class PocketSatellite(PocketEntity, AssistSatelliteEntity):
    _attr_supported_features = AssistSatelliteEntityFeature.ANNOUNCE | AssistSatelliteEntityFeature.START_CONVERSATION

    def __init__(self, coordinator) -> None:
        super().__init__(coordinator, "assistant")
        self._stream_task: asyncio.Task | None = None
        self._queue: asyncio.Queue[bytes | None] | None = None
        self._question_no = 0
        self._run_url: str | None = None
        self._continue = False
        self._play_task: asyncio.Task | None = None
        self._failed = False

    # --- Auswahl des Assistenten: eigene Einträge (select.py) -----------------------------------------

    @property
    def pipeline_entity_id(self) -> str | None:
        return er.async_get(self.hass).async_get_entity_id(Platform.SELECT, DOMAIN, f"{SATELLITE_ID}-pipeline")

    @property
    def vad_sensitivity_entity_id(self) -> str | None:
        return er.async_get(self.hass).async_get_entity_id(Platform.SELECT, DOMAIN, f"{SATELLITE_ID}-vad_sensitivity")

    @callback
    def async_get_configuration(self) -> AssistSatelliteConfiguration:
        labels = self.data.get("wakeword_labels") or {}
        active = self.data.get("wakeword_model")
        return AssistSatelliteConfiguration(
            available_wake_words=[
                AssistSatelliteWakeWord(id=key, wake_word=name, trained_languages=["en"])
                for key, name in sorted(labels.items())
            ],
            active_wake_words=[active] if active in labels else [],
            max_active_wake_words=1,
        )

    async def async_set_configuration(self, config: AssistSatelliteConfiguration) -> None:
        if config.active_wake_words:
            await self.coordinator.async_post(f"/wakeword?model={config.active_wake_words[0]}")

    # --- Verbindung zur App ---------------------------------------------------------------------------

    async def async_added_to_hass(self) -> None:
        await super().async_added_to_hass()
        assert self.platform.config_entry is not None
        self._stream_task = self.platform.config_entry.async_create_background_task(
            self.hass, self._listen(), "hapocket_voice_stream"
        )
        # Timer per Sprache („Stell einen Timer auf 5 Minuten“): HA zählt, die App zeigt an und klingelt
        if self.device_entry is not None:
            try:
                self.async_on_remove(
                    intent.async_register_timer_handler(self.hass, self.device_entry.id, self._timer_event)
                )
            except Exception as err:  # noqa: BLE001
                _LOGGER.warning("Timer: Anmeldung nicht möglich: %s", err)

    # --- Timer ---------------------------------------------------------------------------------------

    @callback
    def _timer_event(self, event_type: intent.TimerEventType, timer: intent.TimerInfo) -> None:
        self._fire("/timer", {
            "event": event_type.value, "id": timer.id, "name": timer.name or "",
            "total": int(timer.seconds), "left": int(timer.seconds_left), "active": "1" if timer.is_active else "0",
        })

    def _timers(self) -> list[intent.TimerInfo]:
        manager = self.hass.data.get(TIMER_DATA)
        if manager is None or self.device_entry is None:
            return []
        return [t for t in manager.timers.values() if t.device_id == self.device_entry.id]

    async def _sync_timers(self) -> None:
        items = [
            {"id": t.id, "name": t.name or "", "total": int(t.seconds), "left": int(t.seconds_left), "active": t.is_active}
            for t in self._timers()
        ]
        await self._post("/timer/sync", {"list": json.dumps(items)})

    async def _control(self, msg: dict) -> None:
        """Nachricht der App über den Ton-Strom (Art 4)."""
        if msg.get("refresh"):  # z. B. Bewegung erkannt: Zustand sofort holen statt beim nächsten Abruf
            # nicht async_request_refresh: das wartet bis zu 10 s, wenn gerade erst abgefragt wurde
            await self.coordinator.async_refresh()
        timer_id = msg.get("timer_cancel")
        manager = self.hass.data.get(TIMER_DATA)
        if timer_id and manager is not None:
            try:
                await manager.async_cancel_timer(timer_id)
            except Exception as err:  # noqa: BLE001
                _LOGGER.debug("Timer %s: Abbrechen nicht möglich: %s", timer_id, err)

    async def async_will_remove_from_hass(self) -> None:
        if self._stream_task is not None:
            self._stream_task.cancel()
            self._stream_task = None
        self._end_question()
        await super().async_will_remove_from_hass()

    async def _post(self, path: str, params: dict | None = None, timeout: float = 10) -> dict:
        try:
            return await self.coordinator.async_call("POST", path, params, timeout)
        except Exception as err:  # noqa: BLE001
            _LOGGER.debug("Sprachassistent: %s nicht möglich: %s", path, err)
            return {}

    @callback
    def _fire(self, path: str, params: dict | None = None) -> None:
        self.hass.async_create_background_task(self._post(path, params), f"hapocket_voice{path}")

    @callback
    def _end_question(self) -> None:
        if self._queue is not None:
            self._queue.put_nowait(None)
            self._queue = None

    async def _listen(self) -> None:
        """Hängt dauerhaft am Ton-Strom der App und startet bei jeder Frage den Assistenten."""
        session = async_local_session(self.hass)
        while True:
            wait = 5
            try:
                headers = await self.coordinator.async_headers()
                async with session.get(
                    f"{API_URL}/voice/stream", headers=headers,
                    timeout=aiohttp.ClientTimeout(total=None, sock_connect=10, sock_read=60),
                ) as resp:
                    if resp.status == 404:  # ältere App ohne Sprachassistent
                        wait = 300
                    resp.raise_for_status()
                    self.hass.async_create_background_task(self._sync_timers(), "hapocket_timer_sync")
                    while True:
                        head = await resp.content.readexactly(3)
                        size = int.from_bytes(head[1:], "big")
                        payload = await resp.content.readexactly(size) if size else b""
                        kind = head[0]
                        if kind == 1:
                            self._end_question()
                            queue: asyncio.Queue[bytes | None] = asyncio.Queue()
                            self._queue = queue
                            self._question_no += 1
                            self.hass.async_create_background_task(
                                self._question(payload.decode("utf-8", "replace"), queue, self._question_no),
                                "hapocket_voice_question",
                            )
                        elif kind == 2 and self._queue is not None:
                            self._queue.put_nowait(payload)
                        elif kind == 3:
                            self._end_question()
                        elif kind == 4:
                            try:
                                msg = json.loads(payload.decode("utf-8"))
                            except ValueError:
                                msg = {}
                            self.hass.async_create_background_task(self._control(msg), "hapocket_voice_control")
            except asyncio.CancelledError:
                raise
            except Exception as err:  # noqa: BLE001
                _LOGGER.debug("Sprachassistent: Verbindung zur App unterbrochen: %s", err)
            finally:
                self._end_question()
            await asyncio.sleep(wait)

    # --- eine Frage -----------------------------------------------------------------------------------

    async def _question(self, phrase: str, queue: asyncio.Queue[bytes | None], number: int) -> None:
        async def audio():
            while (chunk := await queue.get()) is not None:
                yield chunk

        self._run_url = None
        self._continue = False
        self._play_task = None
        self._failed = False
        try:
            await self.async_accept_pipeline_from_satellite(
                audio(), start_stage=PipelineStage.STT, wake_word_phrase=phrase or None
            )
        except asyncio.CancelledError:
            return  # eine neue Frage hat diese abgelöst
        except Exception:  # noqa: BLE001
            _LOGGER.exception("Sprachassistent: Anfrage fehlgeschlagen")
        if number == self._question_no and self._play_task is None and not self._failed:
            await self._post("/voice/state", {"s": "idle"})

    @callback
    def on_pipeline_event(self, event: PipelineEvent) -> None:
        data = event.data or {}
        kind = event.type
        if kind is PipelineEventType.RUN_START:
            self._run_url = (data.get("tts_output") or {}).get("url")
        elif kind in (PipelineEventType.STT_VAD_END, PipelineEventType.STT_END):
            if self._queue is not None:  # genug gehört
                self._end_question()
                self._fire("/voice/state", {"s": "thinking"})
            if kind is PipelineEventType.STT_END and (text := (data.get("stt_output") or {}).get("text")):
                self._fire("/voice/text", {"heard": text[:300]})
        elif kind is PipelineEventType.INTENT_PROGRESS:
            # Die Antwort wird schon gesprochen, während der Assistent noch schreibt
            if data.get("tts_start_streaming") and self._run_url:
                self._start_play(self._run_url)
        elif kind is PipelineEventType.INTENT_END:
            output = data.get("intent_output") or {}
            self._continue = bool(output.get("continue_conversation"))
            speech = ((output.get("response") or {}).get("speech") or {}).get("plain", {}).get("speech")
            if speech:
                self._fire("/voice/text", {"answer": speech[:600]})
        elif kind is PipelineEventType.TTS_END:
            if url := (data.get("tts_output") or {}).get("url"):
                self._start_play(url)
        elif kind is PipelineEventType.ERROR:
            code = str(data.get("code") or "error")
            _LOGGER.warning("Sprachassistent: %s (%s)", data.get("message"), code)
            if self._play_task is None:  # sonst spricht der Assistent die Fehlermeldung schon selbst
                self._failed = True
                german = self.hass.config.language.startswith("de")
                if code in ("stt-no-text-recognized", "stt-stream-failed"):
                    text = "Das habe ich nicht verstanden." if german else "I didn't catch that."
                else:
                    text = "Das hat gerade nicht geklappt." if german else "That didn't work just now."
                self._fire("/voice/error", {"text": text, "code": f"{code}: {str(data.get('message') or '')[:120]}"})

    @callback
    def _start_play(self, url: str) -> None:
        if self._play_task is None:
            self._play_task = self.hass.async_create_background_task(
                self._play_answer(url, self._question_no), "hapocket_voice_answer"
            )

    async def _play_answer(self, url: str, number: int) -> None:
        result: dict = {}
        try:
            result = await self._post("/voice/play", {"url": _local(url), "then": "wait"}, 330)
        finally:
            self.tts_response_finished()
        played = bool(result.get("played"))
        if number != self._question_no or result.get("superseded"):
            return  # unterbrochen: am Gerät läuft schon die nächste Frage
        if played and self._continue:  # der Assistent hat zurückgefragt: gleich wieder zuhören
            await self._post("/voice/listen")
        else:
            await self._post("/voice/state", {"s": "idle"})

    # --- Durchsagen und Gespräche, die Home Assistant beginnt -----------------------------------------

    async def _say(self, announcement: AssistSatelliteAnnouncement, then: str) -> None:
        if announcement.preannounce_media_id:
            await self._post("/voice/play", {"url": _local(announcement.preannounce_media_id), "then": "wait"}, 60)
        await self._post("/voice/play", {"url": _local(announcement.media_id), "then": then}, 330)

    async def async_announce(self, announcement: AssistSatelliteAnnouncement) -> None:
        await self._say(announcement, "idle")

    async def async_start_conversation(self, start_announcement: AssistSatelliteAnnouncement) -> None:
        await self._say(start_announcement, "listen")
