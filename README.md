<p align="center"><img src="docs/img/banner.svg" alt="HA-Pocket – Home Assistant, Zigbee, ESP32-C6, Android" width="100%"></p>

<p align="center"><b>Deutsch</b> · <a href="README.en.md">English</a> · 🌐 <a href="https://ha-pocket.de">ha-pocket.de</a></p>

# HA-Pocket

**Dein altes Handy oder Tablet wird zur Smart-Home-Zentrale.**
HA-Pocket lässt den echten Home-Assistant-Server als normale Android-App laufen – ohne Root, ohne
Bastelrechner, ohne Kommandozeile. Und mit einem ESP32-C6 für ein paar Euro kommt Zigbee gleich mit.

> **Inoffizielles Community-Projekt.** HA-Pocket steht in keiner Verbindung zu Home Assistant,
> Nabu Casa oder der Open Home Foundation und wird von ihnen weder unterstützt noch geprüft.

> **Stand: Beta.** Läuft bei uns im Dauerbetrieb, ist aber noch jung. Bitte Backups einrichten.
>
> **🙋 Tester gesucht!** Probier es aus und sag uns, wie es auf deinem Gerät läuft – mehr dazu [weiter unten](#tester-gesucht--sag-uns-wie-es-bei-dir-läuft).

---

## Die zwei großen Sachen

### 1. Home Assistant direkt auf Android

- **App installieren, „Start“ halten, fertig.** Die App lädt das offizielle Home-Assistant-Image
  (das gleiche wie für Docker) und richtet alles selbst ein – etwa 4–6 Minuten.
- **Kein Root, kein Termux, kein Raspberry Pi.**
- **Bleibt an:** läuft als Dauer-Dienst weiter, auch bei ausgeschaltetem Bildschirm, startet nach
  einem Geräte-Neustart und nach Abstürzen von selbst wieder.
- **Updates wie gewohnt:** In Home Assistant erscheint ein Update-Eintrag – antippen, fertig.
  Deine Einstellungen bleiben erhalten.

### 2. Zigbee mit einem ESP32-C6 – flashen direkt aus der App ⚡

<p align="center"><img src="docs/img/esp32-flash.svg" alt="1: ESP32-C6 per USB-C anstecken. 2: In der App flashen. 3: Abziehen – Zigbee läuft über Bluetooth." width="100%"></p>

**Das ist der Teil, auf den wir stolz sind:** Ein ESP32-C6 kostet wenige Euro – und HA-Pocket
macht daraus in etwa 12 Sekunden einen Zigbee-Funkstick. Ohne PC, ohne Flash-Programm, ohne Knöpfe
am Board zu drücken.

1. **Anstecken:** ESP32-C6 per USB-C ans Handy oder Tablet.
2. **Flashen:** In der App auf **„ESP“** tippen, dann auf **„Flashen“**. Die Firmware steckt schon
   in der App.
3. **Abziehen:** Den ESP an irgendein USB-Netzteil hängen – irgendwo in der Wohnung, wo der
   Zigbee-Empfang gut ist. Er verbindet sich **per Bluetooth** von selbst mit deinem Gerät.

Was dabei im Hintergrund passiert:

- **Verschlüsselt und nur für dein Gerät:** Beim Flashen schreibt die App einen geheimen Schlüssel
  auf den ESP. Die Bluetooth-Strecke ist damit angemeldet (HMAC-SHA256) und verschlüsselt
  (AES-256-GCM). Ein fremdes Handy kann sich nicht verbinden.
- **Kein Kabel im Betrieb:** Der ESP muss nicht am Handy hängen. Im Test lief er 5 Meter entfernt
  hinter einer Ziegelwand ohne einen Abriss.
- **Alles dabei:** Zigbee2MQTT und der MQTT-Server Mosquitto werden automatisch mit eingerichtet.
- **Schnell:** Schalten dauert typischerweise 0,1–0,2 Sekunden.
- **Nichts wird verbaut:** Der ESP lässt sich jederzeit wieder mit anderer Firmware bespielen.

<p align="center"><img src="docs/img/aufbau.svg" alt="Aufbau: Handy mit Home Assistant, Zigbee2MQTT und Mosquitto – per Bluetooth zum ESP32-C6 – per Zigbee zu den Geräten." width="100%"></p>

---

## Neu: die HA-Pocket-Seite in Home Assistant

HA-Pocket bekommt einen eigenen Platz in der Seitenleiste von Home Assistant. Dort siehst du auf
einen Blick, wie es dem Gerät geht, und stellst alles ein, was das Tablet an der Wand betrifft.

<table>
<tr>
<td width="50%"><img src="docs/img/seite-uebersicht.jpg" alt="Übersicht: Akku, Akku-Temperatur, freier Speicher, Zigbee-Funkstick, Bildschirm und Updates." width="100%"><br><b>Übersicht</b> – Akku, Speicher, Zigbee-Funkstick und Updates auf einen Blick.</td>
<td width="50%"><img src="docs/img/seite-display.jpg" alt="Display: Standby mit gedimmter Uhr, Datum und drei eigenen Infos in der Vorschau." width="100%"><br><b>Standby fürs Wandpanel</b> – schwarz und ganz dunkel, Antippen weckt. Wahlweise mit gedimmter Uhr und bis zu drei Infos deiner Wahl.</td>
</tr>
<tr>
<td><img src="docs/img/seite-akku.jpg" alt="Akkuschutz: Steckdose am Ladegerät wählen, Laden ab 30 Prozent, Laden bis 80 Prozent." width="100%"><br><b>Akkuschutz</b> – eine schaltbare Steckdose am Ladegerät hält den Akku zwischen zwei Grenzen. Ohne eigene Automation.</td>
<td><img src="docs/img/seite-zigbee-mqtt.jpg" alt="Zigbee und MQTT: Funkstick verbunden, MQTT im Netzwerk mit Adresse und Benutzern." width="100%"><br><b>Zigbee &amp; MQTT</b> – Funkstick-Status und der eingebaute MQTT-Server für andere Geräte im WLAN, nur mit Benutzer und Passwort.</td>
</tr>
</table>

*Die Bilder zeigen Beispieldaten.*

---

## Was noch drin ist

- **Sprachassistent mit Weckwort (Beta):** „Hey Jarvis, …“ – das Weckwort erkennt das Gerät selbst, ohne
  Internet; auch ein eigenes lässt sich hochladen. Die Antwort kommt von der KI deiner Wahl: Google Gemini,
  OpenAI, Claude, OpenRouter oder Mistral – Schlüssel einfügen, Modell wählen, fertig.
- **Wandpanel-Modus:** Vollbild ohne Leisten – das Tablet an der Wand zeigt nur dein Dashboard.
  Bildschirm an/aus, Helligkeit und Standby lassen sich aus Home Assistant steuern.
- **Eigene Erweiterung in Home Assistant:** wird automatisch entdeckt („Entdeckt: HA-Pocket“) und
  zeigt Akku, Akku-Temperatur, Laden, Zigbee-Verbindung, freien Speicher und Updates.
- **Backups:** über Home Assistant selbst, zum Beispiel nach OneDrive (nur anmelden).
- **Erweiterungen aus der Community:** über den in Home Assistant eingebauten Marketplace.
- **Keine Datensammlung:** HA-Pocket sendet nichts an uns.

## Was du brauchst

| | |
|---|---|
| **Gerät** | Android 8 oder neuer, 64-Bit (arm64), ab 3 GB Arbeitsspeicher |
| **Speicher** | etwa 3 GB frei |
| **Für Zigbee** | ein ESP32-C6-Board mit USB-C und ein USB-Netzteil dafür |
| **Am besten** | das Gerät dauerhaft am Ladegerät |

> **Wichtig: Nur 64-Bit-Geräte.** Ältere 32-Bit-Handys (z. B. Samsung Galaxy J5 und viele Geräte bis etwa 2016) werden nicht unterstützt – Android meldet dann nur „App wurde nicht installiert“. Ob dein Gerät passt, siehst du z. B. in der App „CPU-Z“: Unter „Kernel-Architektur“ bzw. „ABI“ muss „arm64-v8a“ stehen.

> **„App wurde nicht installiert“ auf einem 64-Bit-Gerät?** Meist blockiert Play Protect oder bei Samsung der **Auto Blocker** (Einstellungen → Sicherheit und Datenschutz → Auto Blocker) die Installation. Kurz ausschalten, App installieren, danach wieder einschalten. Details in der [Anleitung](docs/ANLEITUNG.md).

Getestet auf: Motorola moto g05 (Android 15), Redmi Pad 2 (Android 16), ZTE Blade A7 (Android 8.1).

## Tester gesucht – sag uns, wie es bei dir läuft

HA-Pocket ist eine **offene Beta**. Bei uns läuft es stabil, aber bisher nur auf drei Geräten –
jede Rückmeldung von einem weiteren Handy oder Tablet hilft enorm.

**Besonders spannend:** Samsung, Google Pixel, Xiaomi, Motorola, Huawei/Honor, Oppo/OnePlus –
mit Android 11 bis 16. Wer einen **ESP32-C6** herumliegen hat: bitte gleich Zigbee mittesten!

**So gibst du Feedback:** ein [Issue aufmachen](../../issues/new) – auch wenn alles geklappt hat.
Schreib kurz dazu:

- Gerät und Android-Version
- Was hat geklappt, was nicht? (Einrichtung, Dauerbetrieb über Nacht, Zigbee, Updates)
- Bei Problemen: die letzten Zeilen aus dem Protokoll der App

## Loslegen

1. **[HA-Pocket.apk herunterladen](../../releases/tag/aktuell)** und installieren.
2. App öffnen, **„Start“ 3 Sekunden halten**.
3. Der Willkommens-Bildschirm führt dich durch den Rest.

Die ausführliche Anleitung mit allen Schritten und Stolpersteinen: **[docs/ANLEITUNG.md](docs/ANLEITUNG.md)**

## Bekannte Grenzen

- **Keine Add-ons, kein Supervisor.** HA-Pocket entspricht „Home Assistant Container“. Was man
  sonst als Add-on hätte (Zigbee2MQTT, Mosquitto), bringt die App selbst mit.
- **Nicht im Play Store.** Die Technik dahinter (ein Linux im App-Ordner) erlaubt Google dort
  nicht. Beim Installieren warnt Android deshalb vor einer „unbekannten App“.
- **USB-Zigbee-Sticks** werden nicht unterstützt – dafür ist der ESP32-C6 da.
- **Bluetooth-Geräte in Home Assistant** (Bluetooth-Integration) gehen noch nicht.
- **Ein Handy ist kein Server:** Akku, Hitze und Hersteller-Stromsparfunktionen brauchen etwas
  Aufmerksamkeit – die Anleitung zeigt, worauf es ankommt.

## Mitmachen & Hilfe

- Fehler und Wünsche: **[Issues](../../issues)** – bitte Gerät, Android-Version und das Protokoll
  aus der App dazuschreiben.
- Für Entwickler: **[docs/ENTWICKLUNG.md](docs/ENTWICKLUNG.md)**, Pläne in [ROADMAP.md](ROADMAP.md).

## Lizenz

- Eigener Code: **Apache-Lizenz 2.0** (`LICENSE`, `NOTICE`)
- Firmware in `firmware/`: MIT (Grundlage [esp-coordinator](https://github.com/tostmann/esp-coordinator))
- Fremde Bestandteile wie proot (GPL-2.0) und talloc (LGPL-3.0) samt Quellcode-Hinweis:
  [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md) – auch in der App unter Hilfe → „Über HA-Pocket & Lizenzen“.

„Home Assistant“ ist eine Marke ihres jeweiligen Inhabers.

## Danke an

[Home Assistant](https://www.home-assistant.io) · [Zigbee2MQTT](https://www.zigbee2mqtt.io) ·
[Mosquitto](https://mosquitto.org) · [proot / Termux](https://github.com/termux/proot) ·
[esp-coordinator](https://github.com/tostmann/esp-coordinator) · und die Vorbilder
[proot-distro](https://github.com/termux/proot-distro),
[HomeAssistant-Termux](https://github.com/huytungst/HomeAssistant-Termux),
[Home-Assistant-For-Android](https://github.com/clutchthrower/Home-Assistant-For-Android)

---

<p align="center"><a href="https://github.com/DrSilv"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/img/drsilv-dunkel.svg"><img src="docs/img/drsilv-hell.svg" alt="DrSilv" height="36"></picture></a><br><sub>Ein Projekt von DrSilv</sub></p>
