"""Zweisprachige Texte der Erweiterung: deutsch, wenn Home Assistant auf Deutsch steht, sonst englisch.

Gegenstück zu I18n.kt in der App. Zeilen im Protokoll von Home Assistant (_LOGGER) bleiben deutsch.
"""

from __future__ import annotations

from homeassistant.core import HomeAssistant


def tr(hass: HomeAssistant, de: str, en: str) -> str:
    return de if (hass.config.language or "").startswith("de") else en
