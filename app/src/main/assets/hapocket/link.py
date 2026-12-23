"""Eigene Verbindung zur App auf demselben Gerät.

Die gemeinsame HTTP-Verbindung von Home Assistant hängt an dessen Namensauflösung (zeroconf). Ganz ohne
Netz lässt die sich nicht aufbauen („[Errno 19] No such device“), und damit startete auch diese Erweiterung
nicht – obwohl sie nur mit 127.0.0.1 spricht. Deshalb hier eine eigene, die nichts davon braucht.
"""

from __future__ import annotations

import aiohttp

from homeassistant.const import EVENT_HOMEASSISTANT_CLOSE
from homeassistant.core import Event, HomeAssistant, callback

DATA_SESSION = "hapocket_local_session"


@callback
def async_local_session(hass: HomeAssistant) -> aiohttp.ClientSession:
    """Verbindung nur für 127.0.0.1; eine für die ganze Laufzeit, geschlossen beim Beenden von HA."""
    session = hass.data.get(DATA_SESSION)
    if session is None or session.closed:
        session = aiohttp.ClientSession(
            connector=aiohttp.TCPConnector(resolver=aiohttp.ThreadedResolver())
        )
        hass.data[DATA_SESSION] = session

        async def _close(_event: Event) -> None:
            await session.close()

        hass.bus.async_listen_once(EVENT_HOMEASSISTANT_CLOSE, _close)
    return session
