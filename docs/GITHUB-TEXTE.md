# Texte für die GitHub-Seite

Zum Kopieren beim Öffentlich-Schalten. Nichts davon ist schon eingetragen.

## „About“ (rechts oben auf der Repo-Seite)

**Beschreibung (max. 350 Zeichen), englisch – wird in der Suche angezeigt:**

> Home Assistant server as an Android app – no root. Turns an old phone or tablet into a smart home hub. Zigbee via a low-cost ESP32-C6, flashed straight from the app and linked over encrypted Bluetooth.

**Deutsch (falls gewünscht):**

> Home Assistant als Android-App – ohne Root. Macht aus einem alten Handy oder Tablet eine Smart-Home-Zentrale. Zigbee über einen ESP32-C6, direkt aus der App geflasht und per verschlüsseltem Bluetooth verbunden.

**Website:** leer lassen oder Link auf `docs/ANLEITUNG.md`.

**Topics (Schlagwörter):**

```
home-assistant  android  zigbee  esp32-c6  esp32  zigbee2mqtt  mqtt  smart-home
home-automation  proot  bluetooth-low-energy  wall-panel  no-root  self-hosted
```

## Vorschaubild für Links (Settings → Social preview)

`docs/img/banner.svg` als PNG mit 1280×640 hochladen (GitHub nimmt dort kein SVG).
Das Bild lässt sich im Browser öffnen und als Bildschirmfoto speichern.

## Text für das erste Release (v0.1.0, als „Pre-release“ markieren)

**Titel:** `HA-Pocket 0.1 – erste öffentliche Beta`

```markdown
Die erste öffentliche Beta von HA-Pocket: Home Assistant als Android-App, ohne Root.

## Was drin ist
- **Home Assistant direkt auf Android** – installieren, „Start“ halten, fertig.
- **Zigbee mit einem ESP32-C6** – in etwa 12 Sekunden direkt aus der App geflasht, danach per
  verschlüsseltem Bluetooth verbunden. Zigbee2MQTT und Mosquitto sind dabei.
- Wandpanel-Modus, eigene Home-Assistant-Erweiterung (Akku, Updates, Zigbee-Status), Updates aus
  Home Assistant heraus.

## Installieren
`HA-Pocket.apk` unten herunterladen und antippen. Anleitung: docs/ANLEITUNG.md (English: docs/GUIDE.en.md)

## Gut zu wissen
- Beta: bitte Backups einrichten (Anleitung, Schritt 6).
- Android 8+, 64-Bit, ab 3 GB RAM, etwa 3 GB freier Speicher.
- Nicht im Play Store – Android warnt beim Installieren vor einer unbekannten App.
- Getestet auf moto g05, Redmi Pad 2 und ZTE Blade A7. Rückmeldungen zu anderen Geräten sind
  sehr willkommen (Issues).

Inoffizielles Community-Projekt, nicht verbunden mit Home Assistant, Nabu Casa oder der Open Home Foundation.
```

## Kurztext zum Vorstellen (Forum, Reddit) – englisch

**Titel:** `HA-Pocket: Home Assistant server as an Android app, with Zigbee via a cheap ESP32-C6 (no root)`

```markdown
I had old phones and tablets lying around and wanted them to *be* the smart home hub, not just a
remote for it. HA-Pocket runs the real Home Assistant server as a normal Android app – no root,
no Termux setup, no command line.

The part I like most: Zigbee. Plug an ESP32-C6 into the phone's USB-C port, tap "ESP" in the app,
and about 12 seconds later it is a Zigbee coordinator. Unplug it, power it from any charger, and
it talks to the phone over encrypted Bluetooth. Zigbee2MQTT and Mosquitto are set up automatically.

Also included: a wall panel mode, an integration that shows battery/updates/Zigbee status in Home
Assistant, and updates from within Home Assistant.

It is a beta, it is not on the Play Store, and there are no add-ons (it is the "Container" flavour).
Tested on a moto g05, a Redmi Pad 2 and an old ZTE with Android 8.1 – I would love to hear how it
does on other devices.

Unofficial community project, not affiliated with Home Assistant / Nabu Casa / Open Home Foundation.
```

## Vorlage für Fehlermeldungen (später als `.github/ISSUE_TEMPLATE/fehler.md`)

```markdown
**Gerät und Android-Version:**
**HA-Pocket-Version** (Hilfe → Über HA-Pocket):
**Was ist passiert?**
**Was hast du erwartet?**
**Protokoll** (letzte Zeilen aus der App, Knopf „Protokoll“):
```
