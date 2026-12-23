"""Integration „Matter“ mit dem Matter-Server in diesem Gerät verbinden."""

from __future__ import annotations

from homeassistant.config_entries import SOURCE_USER
from homeassistant.core import HomeAssistant
from homeassistant.data_entry_flow import FlowResultType
from homeassistant.exceptions import HomeAssistantError

MATTER_URL = "ws://127.0.0.1:5580/ws"


async def async_connect_matter(hass: HomeAssistant, url: str = MATTER_URL) -> None:
    """Einrichten, falls es „Matter“ in Home Assistant noch nicht gibt.

    Eine vorhandene Einrichtung bleibt unangetastet: Der Ablauf von Home Assistant würde sie auf den neuen Server
    umstellen, und die Geräte am bisherigen Server wären weg.
    """
    entries = hass.config_entries.async_entries("matter")
    if entries:
        if any(e.data.get("url") == url for e in entries):
            return
        raise HomeAssistantError("Matter ist schon mit einem anderen Server eingerichtet – das bleibt so.")
    result = await hass.config_entries.flow.async_init("matter", context={"source": SOURCE_USER})
    if result["type"] is FlowResultType.FORM and result.get("step_id") == "manual":
        result = await hass.config_entries.flow.async_configure(result["flow_id"], {"url": url})
    if result["type"] is FlowResultType.CREATE_ENTRY:
        return
    reason = result.get("reason") or (result.get("errors") or {}).get("base") or "unknown"
    if result["type"] is FlowResultType.FORM:
        hass.config_entries.flow.async_abort(result["flow_id"])
    raise HomeAssistantError(f"Matter ließ sich nicht einrichten ({reason})")
