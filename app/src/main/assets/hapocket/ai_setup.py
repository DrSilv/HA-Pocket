"""KI-Assistent einrichten: Anbieter + API-Schlüssel + Modell → fertige Einbindung in Home Assistant.

Die Seite „HA-Pocket“ → „Sprache“ ruft das über Websocket auf. Eingerichtet wird mit den Einbindungen,
die Home Assistant selbst mitbringt (deren eigene Einrichtungs-Schritte, nichts Nachgebautes):

  gemini     → google_generative_ai_conversation  (antwortet, hört, spricht)
  openai     → openai_conversation                (antwortet, hört, spricht)
  claude     → anthropic                          (antwortet)
  openrouter → open_router                        (antwortet, viele Modelle)
  mistral    → litellm mit https://api.mistral.ai/v1 (antwortet; Mistral spricht die OpenAI-Sprache)

Die Modell-Liste kommt direkt vom Anbieter. Der Schlüssel bleibt in Home Assistant (wie bei der
Einrichtung von Hand) und geht nie zurück an den Browser.
"""

from __future__ import annotations

import asyncio
import logging
import re
from typing import Any

import aiohttp

from homeassistant.config_entries import SOURCE_USER, ConfigEntry, ConfigEntryState
from homeassistant.core import HomeAssistant
from homeassistant.data_entry_flow import FlowResultType
from homeassistant.helpers import entity_registry as er, llm
from homeassistant.helpers.aiohttp_client import async_get_clientsession

from .lang import tr

_LOGGER = logging.getLogger(__name__)

MISTRAL_URL = "https://api.mistral.ai/v1"

PROVIDERS: dict[str, dict[str, Any]] = {
    "gemini": {"domain": "google_generative_ai_conversation", "name": "Google Gemini", "speech": True},
    "openai": {"domain": "openai_conversation", "name": "OpenAI", "speech": True},
    "claude": {"domain": "anthropic", "name": "Claude", "speech": False},
    "openrouter": {"domain": "open_router", "name": "OpenRouter", "speech": False, "flow": True},
    "mistral": {"domain": "litellm", "name": "Mistral", "speech": False, "flow": True, "url": MISTRAL_URL},
}


class AiError(Exception):
    """Fehler mit einem Satz für die Seite, deutsch und englisch."""

    def __init__(self, de: str, en: str) -> None:
        super().__init__(de)
        self._en = en

    def text(self, hass: HomeAssistant) -> str:
        return tr(hass, str(self), self._en)


def _entry(hass: HomeAssistant, provider: str) -> ConfigEntry | None:
    p = PROVIDERS[provider]
    for entry in hass.config_entries.async_entries(p["domain"]):
        if p.get("url") and (entry.data.get("url") or "").rstrip("/") != p["url"]:
            continue
        return entry
    return None


def _conversation_sub(entry: ConfigEntry):
    return next((s for s in entry.subentries.values() if s.subentry_type == "conversation"), None)


def _model_of(provider: str, entry: ConfigEntry) -> str | None:
    sub = _conversation_sub(entry)
    if sub is None:
        return None
    if PROVIDERS[provider].get("flow"):
        return sub.data.get("model")
    if sub.data.get("recommended", True) or not sub.data.get("chat_model"):
        return _recommended(provider)
    return sub.data.get("chat_model")


def _recommended(provider: str) -> str | None:
    try:
        if provider == "gemini":
            from homeassistant.components.google_generative_ai_conversation.const import RECOMMENDED_CHAT_MODEL
            return RECOMMENDED_CHAT_MODEL
        if provider == "openai":
            from homeassistant.components.openai_conversation.const import RECOMMENDED_CHAT_MODEL
            return RECOMMENDED_CHAT_MODEL
        if provider == "claude":
            from homeassistant.components.anthropic.const import DEFAULT
            return DEFAULT["chat_model"]
    except Exception:  # noqa: BLE001 – andere HA-Fassung: dann eben ohne Vorschlag
        return None
    return None


def _key(hass: HomeAssistant, provider: str, api_key: str | None) -> str:
    if api_key:
        return api_key.strip()
    entry = _entry(hass, provider)
    if entry and entry.data.get("api_key"):
        return entry.data["api_key"]
    raise AiError("Bitte den API-Schlüssel eintragen.", "Please enter the API key.")


# --- Modell-Liste direkt vom Anbieter ---------------------------------------------------------------

_SKIP = re.compile(r"audio|realtime|tts|transcribe|image|embedding|moderation|search|instruct|dall-e|whisper|"
                   r"codex|computer|live|robotics|aqa|vision|ocr|guard", re.I)


async def _get(hass: HomeAssistant, url: str, headers: dict) -> Any:
    session = async_get_clientsession(hass)
    try:
        async with session.get(url, headers=headers, timeout=aiohttp.ClientTimeout(total=20)) as resp:
            if resp.status in (400, 401, 403):
                raise AiError("Der Anbieter nimmt diesen Schlüssel nicht an.", "The provider does not accept this key.")
            if resp.status != 200:
                raise AiError(f"Der Anbieter antwortet gerade nicht (Fehler {resp.status}).", f"The provider is not responding right now (error {resp.status}).")
            return await resp.json(content_type=None)
    except AiError:
        raise
    except (aiohttp.ClientError, asyncio.TimeoutError) as err:
        raise AiError(f"Der Anbieter ist nicht erreichbar: {err}", f"The provider cannot be reached: {err}") from err


async def async_models(hass: HomeAssistant, provider: str, api_key: str | None) -> dict:
    key = _key(hass, provider, api_key)
    models: list[dict] = []
    if provider == "gemini":
        data = await _get(hass, "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000",
                          {"x-goog-api-key": key})
        for m in data.get("models", []):
            name = m.get("name", "")
            if "generateContent" in m.get("supportedGenerationMethods", []) and "gemini" in name and not _SKIP.search(name):
                models.append({"id": name, "name": m.get("displayName") or name.split("/")[-1]})
    elif provider == "openai":
        data = await _get(hass, "https://api.openai.com/v1/models", {"Authorization": f"Bearer {key}"})
        rows = sorted(data.get("data", []), key=lambda m: m.get("created", 0), reverse=True)
        for m in rows:
            mid = m.get("id", "")
            if re.match(r"^(gpt-|o\d|chatgpt)", mid) and not _SKIP.search(mid):
                models.append({"id": mid, "name": mid})
    elif provider == "claude":
        data = await _get(hass, "https://api.anthropic.com/v1/models?limit=100",
                          {"x-api-key": key, "anthropic-version": "2023-06-01"})
        for m in data.get("data", []):
            models.append({"id": m["id"], "name": m.get("display_name") or m["id"]})
    elif provider == "openrouter":
        await _get(hass, "https://openrouter.ai/api/v1/key", {"Authorization": f"Bearer {key}"})  # prüft den Schlüssel
        data = await _get(hass, "https://openrouter.ai/api/v1/models", {"Authorization": f"Bearer {key}"})
        for m in data.get("data", []):
            if "tools" in (m.get("supported_parameters") or []):  # ohne Werkzeuge kann er nichts schalten
                models.append({"id": m["id"], "name": m.get("name") or m["id"]})
        models.sort(key=lambda m: m["name"].lower())
    elif provider == "mistral":
        data = await _get(hass, f"{MISTRAL_URL}/models", {"Authorization": f"Bearer {key}"})
        seen = set()
        for m in data.get("data", []):
            caps = m.get("capabilities") or {}
            mid = m.get("id", "")
            if caps.get("completion_chat", True) and caps.get("function_calling", True) and mid not in seen \
                    and not _SKIP.search(mid):
                seen.add(mid)
                models.append({"id": mid, "name": mid})
        models.sort(key=lambda m: (not m["id"].endswith("-latest"), m["id"]))
    else:
        raise AiError("Unbekannter Anbieter", "Unknown provider")
    if not models:
        raise AiError("Der Anbieter liefert keine passenden Modelle.", "The provider offers no suitable models.")
    recommended = _recommended(provider)
    if provider == "mistral":
        recommended = next((m["id"] for m in models if m["id"] in ("mistral-medium-latest", "mistral-large-latest")), None)
    entry = _entry(hass, provider)
    current = _model_of(provider, entry) if entry else None
    return {"models": models, "recommended": recommended, "current": current}


# --- Einrichten -----------------------------------------------------------------------------------


def _flow_error(result: dict) -> tuple[str, str]:
    if result.get("type") == FlowResultType.ABORT:
        reason = result.get("reason")
        return {"already_configured": ("Dieser Anbieter ist schon eingerichtet.", "This provider is already set up."),
                "entry_not_loaded": ("Die Einbindung ist noch nicht geladen – bitte gleich noch einmal.", "The integration is not loaded yet – please try again in a moment.")}.get(
            reason, (f"Home Assistant hat abgebrochen ({reason}).", f"Home Assistant cancelled ({reason})."))
    errors = result.get("errors") or {}
    code = next(iter(errors.values()), "unknown")
    return {"invalid_auth": ("Der Anbieter nimmt diesen Schlüssel nicht an.", "The provider does not accept this key."),
            "cannot_connect": ("Der Anbieter ist nicht erreichbar.", "The provider cannot be reached."),
            "model_not_supported": ("Dieses Modell geht mit Home Assistant nicht.", "This model does not work with Home Assistant.")}.get(
        code, (f"Home Assistant meldet: {code}", f"Home Assistant reports: {code}"))


async def _wait_loaded(hass: HomeAssistant, entry_id: str, seconds: int = 240) -> ConfigEntry:
    # Beim ersten Mal lädt Home Assistant die Bibliothek des Anbieters – auf einem Handy dauert das Minuten
    for _ in range(seconds * 2):
        entry = hass.config_entries.async_get_entry(entry_id)
        if entry is None:
            raise AiError("Die Einbindung ist verschwunden.", "The integration has disappeared.")
        if entry.state is ConfigEntryState.LOADED:
            return entry
        if entry.state in (ConfigEntryState.SETUP_ERROR, ConfigEntryState.MIGRATION_ERROR):
            raise AiError(f"Die Einbindung „{entry.title}“ startet nicht ({entry.reason or 'Fehler'}).", f"The integration “{entry.title}” does not start ({entry.reason or 'error'}).")
        await asyncio.sleep(0.5)
    raise AiError("Die Einbindung braucht zu lange zum Starten.", "The integration takes too long to start.")


def _engines(hass: HomeAssistant, entry: ConfigEntry) -> dict:
    reg = er.async_get(hass)
    ents = er.async_entries_for_config_entry(reg, entry.entry_id)
    sub = _conversation_sub(entry)

    def first(domain: str, subentry_id: str | None = None) -> str | None:
        for e in ents:
            if e.domain == domain and not e.disabled_by and (subentry_id is None or e.config_subentry_id == subentry_id):
                return e.entity_id
        return None

    return {
        "conversation": first("conversation", sub.subentry_id if sub else None) or first("conversation"),
        "stt": first("stt"),
        "tts": first("tts"),
    }


async def async_setup(hass: HomeAssistant, provider: str, api_key: str | None, model: str) -> dict:
    p = PROVIDERS[provider]
    domain = p["domain"]
    entry = _entry(hass, provider)
    if entry is None:
        key = _key(hass, provider, api_key)
        user_input: dict[str, Any] = {"api_key": key}
        if p.get("url"):
            user_input["url"] = p["url"]
        result = await hass.config_entries.flow.async_init(domain, context={"source": SOURCE_USER})
        if result["type"] == FlowResultType.FORM:
            result = await hass.config_entries.flow.async_configure(result["flow_id"], user_input)
        if result["type"] != FlowResultType.CREATE_ENTRY:
            if result["type"] == FlowResultType.FORM:
                hass.config_entries.flow.async_abort(result["flow_id"])
            raise AiError(*_flow_error(result))
        entry = result["result"]
        _LOGGER.info("KI-Assistent: %s eingerichtet", p["name"])
    elif api_key and entry.data.get("api_key") != api_key.strip():
        hass.config_entries.async_update_entry(entry, data={**entry.data, "api_key": api_key.strip()})
        hass.config_entries.async_schedule_reload(entry.entry_id)
        await asyncio.sleep(1)
    entry = await _wait_loaded(hass, entry.entry_id)

    sub = _conversation_sub(entry)
    if p.get("flow"):
        if sub is None:
            result = await hass.config_entries.subentries.async_init(
                (entry.entry_id, "conversation"), context={"source": SOURCE_USER})
            if result["type"] == FlowResultType.FORM:
                result = await hass.config_entries.subentries.async_configure(result["flow_id"], {
                    "model": model,
                    "prompt": llm.DEFAULT_INSTRUCTIONS_PROMPT,
                    "llm_hass_api": [llm.LLM_API_ASSIST],
                })
            if result["type"] != FlowResultType.CREATE_ENTRY:
                if result["type"] == FlowResultType.FORM:
                    hass.config_entries.subentries.async_abort(result["flow_id"])
                raise AiError(*_flow_error(result))
        elif sub.data.get("model") != model:
            hass.config_entries.async_update_subentry(entry, sub, title=model, data={**sub.data, "model": model})
            hass.config_entries.async_schedule_reload(entry.entry_id)
    else:
        if sub is None:
            raise AiError("Die Einbindung hat keinen Gesprächs-Eintrag – bitte in Home Assistant prüfen.", "The integration has no conversation entry – please check in Home Assistant.")
        if sub.data.get("chat_model") != model or sub.data.get("recommended", True):
            hass.config_entries.async_update_subentry(
                entry, sub, data={**sub.data, "recommended": False, "chat_model": model})
            hass.config_entries.async_schedule_reload(entry.entry_id)

    # warten, bis die Gesprächs-Einheit da ist (entsteht beim Neuladen)
    for _ in range(240):
        await asyncio.sleep(0.5)
        entry = hass.config_entries.async_get_entry(entry.entry_id)
        if entry and entry.state is ConfigEntryState.LOADED and (engines := _engines(hass, entry))["conversation"]:
            return {"provider": provider, "model": model, **engines}
    raise AiError("Eingerichtet, aber der Assistent taucht nicht auf – bitte unter Einstellungen → Geräte & Dienste nachsehen.", "Set up, but the assistant does not show up – please check under Settings → Devices & services.")


def async_list(hass: HomeAssistant) -> list[dict]:
    out = []
    for provider, p in PROVIDERS.items():
        entry = _entry(hass, provider)
        if entry is None:
            continue
        out.append({
            "provider": provider, "name": p["name"], "title": entry.title,
            "loaded": entry.state is ConfigEntryState.LOADED,
            "model": _model_of(provider, entry), **_engines(hass, entry),
        })
    return out
