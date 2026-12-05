"""Konstanten für HA-Pocket."""

DOMAIN = "hapocket"
API_URL = "http://127.0.0.1:8765"
TOKEN_FILE = ".hapocket_token"
CONF_STANDBY_INFO = "standby_info"    # bis 0.5.0: Liste von Einträgen
CONF_STANDBY_ITEMS = "standby_items"  # [{"entity": …, "label": …}], höchstens 3
CONF_STANDBY_DATE = "standby_date"
CONF_BATTERY_GUARD = "battery_guard"  # {"enabled", "entity", "low", "high"}
SATELLITE_ID = "hapocket_assistant"  # Sprachassistent: Kennung für die Auswahl-Einträge
