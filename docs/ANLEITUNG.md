<p align="center"><img src="img/banner.svg" alt="HA-Pocket" width="100%"></p>

# Anleitung

[English version](GUIDE.en.md) · [Zurück zur Übersicht](../README.md) · 🌐 [ha-pocket.de](https://ha-pocket.de)

Von der Installation bis zum ersten Zigbee-Gerät. Plane für alles zusammen etwa **20 Minuten** ein.

**Inhalt:** [1. Installieren](#1-installieren) · [2. Erster Start](#2-erster-start) ·
[3. Gerät wach halten](#3-gerät-wach-halten) · [4. Home Assistant einrichten](#4-home-assistant-einrichten) ·
[5. Zigbee mit dem ESP32-C6](#5-zigbee-mit-dem-esp32-c6) · [6. Backups](#6-backups) ·
[7. Wandpanel](#7-wandpanel) · [8. Updates](#8-updates) · [9. Wenn etwas hakt](#9-wenn-etwas-hakt)

---

## Was du brauchst

- Handy oder Tablet mit **Android 8 oder neuer**, 64-Bit-**ARM**-Prozessor (das haben fast alle
  Handys und Tablets), ab **3 GB Arbeitsspeicher**
- etwa **3 GB freien Speicher** und WLAN
- für Zigbee: ein **ESP32-C6-Board mit USB-C**, ein passendes Kabel und ein USB-Netzteil

**Chromebooks werden nicht unterstützt.** Die meisten Chromebooks haben einen Intel- oder
AMD-Prozessor. Die App lässt sich dort zwar installieren, Home Assistant startet aber nicht. Wer ein
Chromebook nutzen will, kann Home Assistant dort in der eingebauten Linux-Umgebung betreiben
(„Home Assistant Container“).

## 1. Installieren

1. Auf dem Gerät **[HA-Pocket.apk](../../../releases/tag/aktuell)** herunterladen und antippen.
2. Android fragt, ob dein Browser Apps installieren darf → **erlauben**.
3. **Installieren** antippen.

> **Play Protect möchte die App scannen?** Das ist normal: HA-Pocket ist nicht im Play Store,
> deshalb kennt Google die App noch nicht und prüft sie beim Installieren – auch bei jedem Update
> einmal. Einfach **„App scannen“** antippen und kurz warten, danach geht die Installation weiter.
> Sollte Play Protect stattdessen blockieren: „Weitere Details“ → „Trotzdem installieren“.
> Der Quelltext der App liegt offen in diesem Repository.

> **Samsung: Installation bricht ab oder „App wurde nicht installiert“?** Dann blockiert meist der
> **Auto Blocker** Apps aus fremden Quellen: Einstellungen → Sicherheit und Datenschutz →
> Auto Blocker → ausschalten, App installieren, danach kannst du ihn wieder einschalten.
> Hilft das nicht, Play Protect kurz pausieren (Play Store → Profilbild → Play Protect → Zahnrad).

## 2. Erster Start

1. App öffnen. Der Willkommens-Bildschirm zeigt die wichtigsten Schritte – du findest ihn später
   jederzeit über **„Hilfe“** wieder.
2. **„Start“ 3 Sekunden gedrückt halten.** (Start und Stopp brauchen absichtlich einen langen
   Druck, damit nichts aus Versehen passiert.)
3. Die App lädt jetzt Home Assistant (etwa 660 MB) und richtet es ein. Das dauert **4–6 Minuten**;
   im Protokoll siehst du den Fortschritt. Bricht der Download ab, macht die App beim nächsten
   Start dort weiter.
4. Sobald oben **„Home Assistant läuft“** steht, auf **„Oberfläche“** tippen.

## 3. Gerät wach halten

Android schickt Apps gern schlafen. Für einen Server ist das Gift – diese Einstellungen sind
deshalb wichtig:

- **Akku:** Knopf **„Akku“** in der App → „Nicht optimieren“ bzw. „Keine Beschränkungen“.
- **Benachrichtigung** von HA-Pocket erlauben – sie hält den Dienst am Leben.
- **Autostart** erlauben, falls dein Hersteller das anbietet (Xiaomi, Huawei, Oppo …). Der
  Willkommens-Bildschirm hat dafür auf Xiaomi-Geräten einen eigenen Knopf.
- Das Gerät am besten **dauerhaft am Ladegerät** lassen.

<details>
<summary><b>Xiaomi / Redmi / POCO (HyperOS, MIUI)</b></summary>

1. Einstellungen → Apps → HA-Pocket → **Autostart** einschalten.
2. Dort unter **„Akkuverbrauch“ / „Ein/Aus“** → **„Keine Beschränkungen“**.

Ohne diese zwei Schalter beendet das System die App nach einiger Zeit.
</details>

## 4. Home Assistant einrichten

1. In der Oberfläche führt dich Home Assistant durch die Einrichtung. **Lege das Benutzerkonto
   gleich an** – Home Assistant ist im ganzen WLAN erreichbar, solange noch kein Konto existiert,
   könnte es jeder im Netz anlegen.
2. **Erweiterung hinzufügen:** Einstellungen → Geräte & Dienste. Oben steht
   **„Entdeckt: HA-Pocket“** → **Hinzufügen**. Danach gibt es das Gerät „HA-Pocket“ mit Akku,
   Updates, Zigbee-Verbindung und mehr.
3. **Von anderen Geräten:** Im Browser `http://<IP-des-Geräts>:8123` öffnen. Die Adresse steht
   auf der dritten Seite der Hilfe.

## 5. Zigbee mit dem ESP32-C6

<p align="center"><img src="img/esp32-flash.svg" alt="Anstecken, flashen, abziehen" width="100%"></p>

### Flashen (einmalig, etwa 1 Minute)

1. Den **ESP32-C6 per USB-C** an das Handy oder Tablet stecken. Android fragt, ob HA-Pocket auf
   das USB-Gerät zugreifen darf → **erlauben**.
2. In der App auf **„ESP“** tippen → **„Flashen“**.
3. Nach etwa **12 Sekunden** steht im Protokoll, dass der Flash geprüft und erfolgreich ist.
4. ESP **abziehen** und an ein beliebiges **USB-Netzteil** stecken. Stell ihn dorthin, wo deine
   Zigbee-Geräte gut erreichbar sind – er muss nur in Bluetooth-Reichweite des Handys bleiben.

Das war es. Die App richtet Zigbee2MQTT und den MQTT-Server jetzt selbst ein (beim ersten Mal
1–2 Minuten) und verbindet sich per Bluetooth mit dem ESP. Im Protokoll erscheint
„ESP über Bluetooth verbunden – angemeldet und verschlüsselt“.

> **Gut zu wissen**
> - Beim Flashen bekommt der ESP einen **geheimen Schlüssel**, der nur zu dieser Installation
>   passt. Ziehst du auf ein anderes Handy um oder installierst die App neu, musst du den ESP
>   einfach **noch einmal flashen**.
> - Manche Handys geben am USB-Anschluss keinen Strom ab (kein „OTG“). Dann erkennt die App den
>   ESP nicht – zum Flashen ein anderes Gerät nehmen oder einen USB-Hub mit eigener Stromversorgung.
> - Bricht der Flash ab: ESP ab- und wieder anstecken, noch einmal versuchen.

### In Home Assistant verbinden

1. Einstellungen → Geräte & Dienste → **Integration hinzufügen** → **MQTT**.
2. Server **`127.0.0.1`**, Port **`1883`**, Benutzer und Passwort leer lassen.

### Geräte anlernen

1. In der App auf **„Zigbee“** tippen – das öffnet die Oberfläche von Zigbee2MQTT.
2. Oben **„Anlernen erlauben“ (Permit join)** einschalten.
3. Dein Zigbee-Gerät in den Anlern-Modus bringen (meist: Knopf 5 Sekunden halten, bis es blinkt).
4. Das Gerät erscheint in Zigbee2MQTT und kurz darauf automatisch in Home Assistant.

### Wenn Zigbee träge reagiert: Kanal prüfen

WLAN und Zigbee funken im selben Bereich. Sendet dein WLAN auf **Kanal 1**, stört es den
Zigbee-Standardkanal 11 – Schalten dauert dann Sekunden statt Zehntelsekunden. Ab Version 0.1.110
richtet HA-Pocket neue Zigbee-Netze deshalb gleich auf **Kanal 25** ein. Wer Zigbee mit einer
älteren Version eingerichtet hat, stellt den Kanal in Zigbee2MQTT unter Einstellungen → Erweitert
auf 25. Achtung: Danach müssen alle Zigbee-Geräte neu angelernt werden.

### MQTT für andere Geräte im WLAN (ab 0.1.113)

Der mitgelieferte MQTT-Server (Mosquitto) ist normalerweise nur für das Gerät selbst da. Braucht
ein anderes Gerät im WLAN einen MQTT-Server (zum Beispiel ein Akku-Speicher), dann öffne in Home
Assistant die Seite **„HA-Pocket“ → „Zigbee & MQTT“** (oder drücke in der App lange auf „Zigbee“):
„MQTT im Netzwerk erlauben“ einschalten und einen Benutzer mit Passwort anlegen.
Der Server ist danach unter der WLAN-Adresse des Geräts auf Port 1883 erreichbar – von außen nur
mit Benutzer und Passwort. Home Assistant und Zigbee2MQTT im Gerät laufen unverändert weiter.

## 6. Backups

Ein Handy kann herunterfallen oder kaputtgehen. Richte deshalb ein Backup **außerhalb des Geräts** ein:

1. In Home Assistant: Einstellungen → System → **Backups** → automatische Backups einschalten.
2. Als Speicherort empfehlen wir **OneDrive**: Integration „OneDrive“ hinzufügen, anmelden, fertig.
3. Den **Verschlüsselungs-Schlüssel** für die Backups, den Home Assistant anzeigt, sicher aufbewahren.

Nach einem Umzug auf ein neues Gerät: HA-Pocket installieren, Backup in Home Assistant
wiederherstellen, ESP neu flashen.

## 7. Wandpanel

Hängt das Tablet an der Wand, tippe auf **„Panel“**: Home Assistant füllt dann den ganzen
Bildschirm, ohne Leisten. Der runde Knopf **unten rechts** beendet den Modus.

Beim ersten Mal fragt die App nach der Freigabe „Geräteadministrator“. Sie wird nur gebraucht,
damit Home Assistant den **Bildschirm ausschalten** kann (zum Beispiel nachts oder wenn niemand
im Raum ist). Einschalten und Helligkeit gehen auch ohne. In Home Assistant findest du dafür beim
Gerät „HA-Pocket“ das Licht **„Bildschirm“** und den Schalter **„Bildschirm bleibt an“**.

### Die Seite „HA-Pocket“ in Home Assistant

In der Seitenleiste von Home Assistant gibt es den Eintrag **„HA-Pocket“** (für Administratoren).
Dort stellst du alles ein, was das Gerät betrifft. Im Panel-Modus ist die Seitenleiste ausgeblendet –
öffne die Seite dann vom PC oder Handy aus, oder verlasse den Panel-Modus kurz.

<p align="center"><img src="img/seite-display.jpg" alt="Seite HA-Pocket, Bereich Display: Standby mit Vorschau." width="80%"></p>

### Standby

Im Bereich **Display** schaltest du den **Standby** ein: Nach der eingestellten Zeit ohne Berührung
wird der Bildschirm schwarz und ganz dunkel. Er bleibt dabei wach für Berührungen – **ein Antippen
weckt ihn sofort**. Statt nur Schwarz kannst du eine **stark gedimmte Uhr** wählen, mit Datum und bis
zu **drei Infos deiner Wahl** (zum Beispiel Temperatur innen und außen). Die Beschriftung ist frei.

Für Automationen gibt es beim Gerät „HA-Pocket“ den Schalter **„Standby“**: So legt zum Beispiel ein
Präsenzmelder das Tablet schlafen und weckt es wieder.

### Akkuschutz

Ein Gerät, das dauerhaft am Ladegerät hängt, steht ständig bei 100 % – das lässt den Akku schnell
altern und kann ihn aufblähen. Im Bereich **Akku** wählst du eine **schaltbare Steckdose** (oder ein
USB-Relais) am Ladegerät und zwei Grenzen, zum Beispiel 30 % und 80 %. HA-Pocket schaltet das
Ladegerät dann selbst – eine eigene Automation brauchst du nicht.

- Ist der Akkustand unbekannt, wird zur Sicherheit geladen.
- Lädt das Gerät trotz eingeschalteter Steckdose nicht, erscheint eine Warnung (falsche Steckdose?).
- Hat dein Gerät einen eigenen Ladeschutz (etwa „nur bis 60 %“), lege die obere Grenze darunter.

### Sprachassistent mit Weckwort (Beta)

Das Gerät kann auf ein Weckwort hören und dann deine Frage beantworten – wie ein smarter Lautsprecher.
Alles stellst du auf der Seite „HA-Pocket“ im Bereich **Sprache** ein:

1. **Weckwort:** „Auf das Weckwort hören“ einschalten und ein Weckwort wählen („Hey Jarvis“, „Okay Nabu“,
   „Hey Mycroft“). Das Weckwort wird direkt auf dem Gerät erkannt, ohne Internet. Beim ersten Mal fragt
   Android am Gerät nach dem Mikrofon.
2. **Eigenes Weckwort (optional):** Unter „Eigenes Weckwort“ → **„Hochladen …“** wählst du die `.tflite`-Datei
   und die `.json` dazu zusammen aus (ein microWakeWord-Modell, wie es auch ESPHome nutzt). Es wird gleich
   ausgewählt und lässt sich wieder entfernen.
3. **KI-Assistent:** Anbieter wählen (**Google Gemini, OpenAI, Claude, OpenRouter oder Mistral**),
   API-Schlüssel einfügen, **„Modelle laden“**, Modell wählen, **„Einrichten“**. HA-Pocket richtet die passende
   Einbindung in Home Assistant ein und legt den Assistenten **„HA-Pocket“** an. Beim ersten Mal kann das ein
   paar Minuten dauern. Der Schlüssel bleibt in deinem Home Assistant.
4. Darunter wählst du, wer **antwortet**, wer **hört** (Sprache → Text) und wer **spricht** (Text → Sprache).
   Gemini und OpenAI können alles drei; Claude, OpenRouter und Mistral nur antworten – richte für Hören und
   Sprechen dann zusätzlich Gemini oder OpenAI ein.
5. **„Nach dem Weckwort zuhören und antworten“** einschalten. Mit **„Jetzt zuhören“** kannst du ohne Weckwort
   ausprobieren.

Einfache Befehle wie „Schalte das Licht an“ erledigt Home Assistant selbst, ohne die KI zu fragen – das geht
schneller. Mit dem Weckwort lässt sich eine laufende Antwort unterbrechen, Antippen bricht ab.

### Timer und Wecker (ab 0.1.134)

- **Timer per Sprache** (braucht den Sprachassistenten): „Stell einen Timer auf 10 Minuten“, „Wie lange noch?“,
  „Brich den Timer ab“. Laufende Timer stehen oben im Bild, ✕ bricht ab. Beim Ablauf klingelt es, „Stopp“ beendet.
- **Wecker:** „HA-Pocket“ → „Wecker“ → „Wecker hinzufügen“, Uhrzeit und Wochentage wählen (ohne Wochentage
  klingelt er einmal). Unter „Klingeln“: Weckton oder Piepen, wie schnell er lauter wird, Lautstärke, Schlummern.
  Der Wecker klingelt auf dem Gerät selbst, auch wenn Home Assistant gerade neu startet oder das Internet fehlt.
- In Home Assistant gibt es dazu den Sensor „Nächster Wecker“.

### Bewegungsmelder und Helligkeit (ab 0.1.135)

- **Kamera als Bewegungsmelder** (standardmäßig aus): „HA-Pocket“ → „Display“ → „Bewegungsmelder“. Beim
  Einschalten fragt die App einmal nach der Kamera-Erlaubnis (dazu HA-Pocket am Gerät öffnen). In Home Assistant
  erscheint „Bewegung“; auf Wunsch weckt Bewegung das Display aus dem Standby. Es werden keine Bilder
  gespeichert oder gesendet. Andere Apps können die Kamera in der Zeit nicht nutzen.
- **Helligkeit:** Hat das Gerät einen Lichtsensor, erscheint „Helligkeit“ (lx) in Home Assistant.

## 8. Updates

- **Home Assistant:** Beim Gerät „HA-Pocket“ gibt es den Update-Eintrag **„Home Assistant“**.
  „Installieren“ antippen – die App lädt die neue Version und startet neu. Das dauert einige
  Minuten; Einstellungen, Geräte und Verlauf bleiben erhalten. Mosquitto wird dabei mit aktualisiert.
- **Zigbee2MQTT:** eigener Update-Eintrag **„Zigbee2MQTT“**, sobald Zigbee eingerichtet ist.
  Die neue Version kommt direkt vom Zigbee2MQTT-Projekt – damit kennt Zigbee2MQTT auch die neuesten
  Geräte. Vorher macht HA-Pocket ein Backup und sichert die Zigbee2MQTT-Daten. Startet die neue Version
  nicht, läuft automatisch wieder die alte. Das Zigbee-Netz und der ESP32-C6 bleiben unverändert,
  nichts muss neu angelernt werden. Das Update dauert je nach Gerät einige Minuten.
- **HA-Pocket selbst:** Die App meldet eine neue Version beim Öffnen und als Update-Eintrag
  **„HA-Pocket App“** in Home Assistant. Android verlangt zum Installieren immer einen Tipp am Gerät.
- **Erweiterungen aus dem Marketplace** aktualisierst du wie gewohnt in Home Assistant.

## 9. Wenn etwas hakt

| Problem | Das hilft |
|---|---|
| „Oberfläche“ ist grau | Home Assistant startet noch. Der Knopf wird frei, sobald es bereit ist. |
| App läuft nach einiger Zeit nicht mehr | Akku-Einstellung und Autostart prüfen (Schritt 3). |
| ESP wird am USB nicht erkannt | Anderes Kabel (manche laden nur), USB-Zugriff erlauben, Handy ohne OTG? |
| „ESP über Bluetooth verbunden“ erscheint nicht | Bluetooth eingeschaltet? Erlaubnis „Geräte in der Nähe“ erteilt? ESP hat Strom? |
| Zigbee reagiert langsam | Kanal prüfen (siehe oben), ESP näher an die Geräte stellen. |
| App-Update meldet „Signatur passt nicht zur installierten App“ | Betrifft Android 12 und älter mit einer Version vor 0.1.112. Einmal die neue APK von Hand installieren (wie in Schritt 1, [Download](../../../releases/tag/aktuell)) – Einstellungen und Home Assistant bleiben erhalten. Danach klappen Updates wieder aus der App. |
| Zigbee hängt | In Home Assistant beim Gerät „HA-Pocket“ den Knopf **„Zigbee2MQTT neu starten“** drücken. |
| Ich will einen Fehler melden | In der App über dem Protokoll **„Diagnose teilen“** antippen und den Text in den [Fehlerbericht](../../../issues/new/choose) einfügen. |
| Im Protokoll steht `Permission denied … /proc/net` | Harmlos – Android erlaubt das ohne Root nicht. |

**Fehler melden:** Bitte ein [Issue](../../../issues) aufmachen und Gerät, Android-Version und die
letzten Zeilen aus dem Protokoll der App dazuschreiben (Knopf „Protokoll“, Text lässt sich markieren).
