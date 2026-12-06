## Neu / What's new

**Deutsch**

- **Seite „HA-Pocket“ in Home Assistant:** eigener Eintrag in der Seitenleiste – Übersicht (Akku, Speicher, Zigbee-Funkstick, Updates), Display, Akku, Zigbee & MQTT.
- **Standby fürs Wandpanel:** Bildschirm wird schwarz und ganz dunkel, ein Antippen weckt ihn. Wahlweise mit stark gedimmter Uhr, Datum und bis zu drei eigenen Infos.
- **Akkuschutz:** Mit einer schaltbaren Steckdose am Ladegerät lädt das Gerät nur noch zwischen zwei Grenzen (z. B. 30–80 %) – ohne eigene Automation.
- **Neu: KI-Assistent mit einem Klick:** Auf der Seite „Sprache“ Anbieter wählen (Google Gemini, OpenAI, Claude, OpenRouter oder Mistral), API-Schlüssel einfügen, Modell aussuchen, „Einrichten“ – HA-Pocket richtet den Rest in Home Assistant ein. Wer antwortet, hört und spricht, ist frei kombinierbar (z. B. Claude antwortet, Gemini hört und spricht).
- **Neu: eigenes Weckwort:** ein microWakeWord-Modell (.tflite + .json) hochladen, zum Beispiel ein selbst trainiertes.
- **Sprachassistent mit Weckwort (Beta, standardmäßig aus):** Das Gerät hört auf „Hey Jarvis“, „Okay Nabu“ oder „Hey Mycroft“ – das Weckwort wird direkt auf dem Gerät erkannt, ohne Internet. Danach nimmt es deine Frage auf, gibt sie an deinen Sprachassistenten in Home Assistant und spricht die Antwort. Dazu eine Animation auf dem Bildschirm (eingebaut oder eine eigene Datei). Auch Durchsagen aus Home Assistant kommen am Gerät an. Einstellen unter „HA-Pocket“ → „Sprache“.- **MQTT im Netzwerk:** Der eingebaute MQTT-Server lässt sich für andere Geräte im WLAN öffnen, nur mit Benutzer und Passwort.
- Neue Zigbee-Netze starten auf Kanal 25 (weniger WLAN-Störungen); App-Update läuft jetzt auch auf Android 12 und älter.

![Übersicht](https://raw.githubusercontent.com/DrSilv/HA-Pocket/main/docs/img/seite-uebersicht.jpg)

**English**

- **“HA-Pocket” page in Home Assistant:** its own sidebar entry – overview (battery, storage, Zigbee radio, updates), display, battery, Zigbee & MQTT.
- **Standby for the wall panel:** the screen turns black and very dim, a tap wakes it. Optionally with a heavily dimmed clock, date and up to three values of your choice.
- **Battery protection:** with a switchable plug on the charger the device only charges between two limits (e.g. 30–80 %) – no automation needed.
- **New: AI assistant in one click:** on the “Voice” page pick a provider (Google Gemini, OpenAI, Claude, OpenRouter or Mistral), paste your API key, choose a model, “Set up” – HA-Pocket sets up the rest in Home Assistant. Who answers, listens and speaks can be mixed freely (e.g. Claude answers, Gemini listens and speaks).
- **New: your own wake word:** upload a microWakeWord model (.tflite + .json), for example one you trained yourself.
- **Voice assistant with wake word (beta, off by default):** the device listens for “Hey Jarvis”, “Okay Nabu” or “Hey Mycroft” – the wake word is detected on the device itself, without internet. It then records your question, hands it to your voice assistant in Home Assistant and speaks the answer, with an animation on screen (built in, or a file of your own). Announcements from Home Assistant play on the device too. Settings under “HA-Pocket” → “Voice”.
- **MQTT on the network:** the built-in MQTT server can be opened to other devices on your Wi-Fi, with user and password only.
- New Zigbee networks start on channel 25 (less Wi-Fi interference); the app update now also works on Android 12 and older.

Anleitung / guide: [deutsch](https://github.com/DrSilv/HA-Pocket/blob/main/docs/ANLEITUNG.md) · [English](https://github.com/DrSilv/HA-Pocket/blob/main/docs/GUIDE.en.md)
