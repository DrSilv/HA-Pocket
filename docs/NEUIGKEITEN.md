## Neu / What's new

**Deutsch**

- **Neu: Knopf „Seite neu laden“** in Home Assistant (Gerät „HA-Pocket“): lädt das Dashboard am Gerät frisch, z. B. nach einer Änderung daran. Geht auch im Panel-Modus und aus der Ferne.
- **App durchgehend zweisprachig:** Auch das Protokoll, die Meldungen beim Flashen und alle Fehlermeldungen sind jetzt englisch, wenn das Gerät nicht auf Deutsch steht. In Home Assistant richtet sich HA-Pocket nach der dort eingestellten Sprache.
- **Home Assistant kommt von selbst wieder:** Stürzt es mehrmals hintereinander ab, bleibt es nicht mehr aus. Die App versucht es weiter, in Abständen von 5 bis 30 Minuten, und meldet das am Gerät. „Start“ versucht es sofort.
- **Akkuschutz:** Ist die Steckdose am Ladegerät länger als 5 Minuten nicht erreichbar, kommt eine Benachrichtigung in Home Assistant.
- **Wecker und Timer immer abstellbar:** Klingelt es, während eine andere App offen oder der Bildschirm gesperrt ist, kommt eine Benachrichtigung mit „Stopp“ und „Schlummern“.
- Behoben: Baute Android die Ansicht im Standby neu auf (z. B. beim Wechsel in den Dunkelmodus), blieb das Bild fast schwarz und ließ sich nicht wecken.
- Behoben: Ein voller Speicher bei der Einrichtung wird jetzt zuverlässig erkannt und gemeldet, schon vor dem Laden. Das Protokoll der App bleibt auch im Dauerbetrieb klein.
- **Sicherere App-Updates:** Vor der Installation wird Home Assistant jetzt sauber heruntergefahren, damit keine Daten verloren gehen. Wird nicht installiert, startet es von selbst wieder. Der Installations-Dialog öffnet sich nur noch, wenn die App zu sehen ist, sonst kommt eine Benachrichtigung.
- Behoben: Startete die App während eines Zigbee2MQTT-Updates neu, blieb eine nicht startende neue Version eingetragen. Der automatische Rückweg zur alten Version geht jetzt danach weiter.
- Seite „HA-Pocket“: meldet oben, wenn der Zigbee-Funkstick getrennt ist, und zeigt im Hochformat alle Reiter.
- Knopf „Zigbee“: verständlicher Hinweis statt einer Browser-Fehlerseite, wenn Zigbee2MQTT nicht läuft. Der Schalter „Standby“ in Home Assistant zieht sofort nach.
- Während ein Update läuft, zeigt Home Assistant das jetzt auch an, beim Home-Assistant-Update mit Fortschritt in Prozent.
- Behoben: Startete Home Assistant ganz ohne Netz, fehlten die Einträge und Schalter von HA-Pocket („Einrichtungsfehler … No such device“). Die Erweiterung braucht jetzt kein WLAN mehr.
- **Sicherere Updates von Home Assistant:** Die neue Version wird jetzt im Hintergrund geladen, Home Assistant läuft solange weiter. Bricht der Download ab, passiert nichts. Startet die neue Version nicht, läuft automatisch wieder die alte. (Braucht etwa 3 GB freien Speicher, sonst wird wie bisher direkt ersetzt.)
- Behoben: Fehlte nach einem Update kurz das Internet, blieb Zigbee aus. Die Installation wird jetzt so lange wiederholt, bis sie klappt.
- Behoben: Stürzte die Anzeige ab oder war der Arbeitsspeicher knapp, wurde Home Assistant mit beendet. Jetzt lädt nur die Anzeige neu.
- Behoben: Startete der ESP32-C6 von selbst neu (z. B. kurzer Stromausfall), blieb Zigbee stehen. Die App erkennt das jetzt und startet Zigbee2MQTT neu. Neu flashen ist nicht nötig.
- **Neu: Zigbee2MQTT-Updates** – eigener Update-Eintrag „Zigbee2MQTT“ in Home Assistant. Die neue Version kommt direkt vom Zigbee2MQTT-Projekt und kennt damit die neuesten Geräte. Vorher Backup und Sicherung der Zigbee2MQTT-Daten; startet die neue Version nicht, läuft automatisch wieder die alte. ESP32-C6 und Zigbee-Netz bleiben unverändert.
- Hinweis: Chromebooks werden nicht unterstützt (meist Intel/AMD-Prozessor).
- **SD-Karte im Reiter „Backup“:** zeigt jetzt, ob die App eine Karte findet, ob Home Assistant darauf schreiben kann und ob sie als Speicherort angeboten wird – mit Hinweis, was fehlt. Die Schreibprüfung läuft jetzt mit einer echten Probedatei.
- **Neu: Firmware des Zigbee-Funksticks sichtbar** (Eintrag „Funkstick-Firmware“ in Home Assistant). Ältere ESP32-C6 laufen unverändert weiter – neu flashen ist nicht nötig.
- **Neu: Speicher schonen** (Seite „HA-Pocket“ → Übersicht): Home Assistant schreibt seine Datenbank jetzt standardmäßig alle 30 statt alle 5 Sekunden (einstellbar 5–60 s), und harmlose Android-Meldungen landen nicht mehr im Protokoll. Das verlängert die Lebensdauer des Speichers bei Geräten im Dauerbetrieb.
- **Neu: App auf Englisch** – Knöpfe, Meldungen und Hinweise der App sind auf Geräten, die nicht auf Deutsch eingestellt sind, jetzt englisch.
- **Neu: Backup vor jedem Update** – bevor Home Assistant aktualisiert wird, macht HA-Pocket automatisch ein Backup. Klappt das nicht, wird nicht aktualisiert.
- **Neu: Reiter „Backup“** auf der Seite „HA-Pocket“: „Backup jetzt“, letztes Backup, Speicherorte und eine Warnung, wenn kein Backup das Gerät verlässt. OneDrive lässt sich mit einem Tipp einrichten. Dazu der Knopf „Backup jetzt“ als Eintrag in Home Assistant.
- **Neu: Reparatur-Hinweise** in Home Assistant (Einstellungen → System → Reparaturen): wenn Android die App per Akku-Optimierung bremst, wenn das WLAN auf dem Zigbee-Kanal funkt, wenn der ESP32-C6 länger getrennt ist und wenn kein Backup außer Haus geht.
- **Neu (Beta, standardmäßig aus): ESPHome Builder im Gerät** – eigene ESP32-Geräte bauen ohne PC. Einschalten unter „HA-Pocket“ → „ESPHome“; beim ersten Mal lädt die App ESPHome (etwa 260 MB). Geöffnet wird die Oberfläche in der App über „ESP“ → „ESPHome“. Die erste Firmware kommt per USB-C aus der App auf einen ESP32-C6, danach drahtlos.
- **Neu: eigene Webseite** – alles zu HA-Pocket zum Ausprobieren, in 17 Sprachen: https://ha-pocket.de
- **Neu: Backups auf SD-Karte:** Steckt eine microSD-Karte im Gerät, erscheint in Home Assistant unter Einstellungen → System → Backups der Speicherort „SD-Karte“. Achtung: Beim Deinstallieren der App löscht Android den Ordner auf der Karte mit.
- Behoben: Im Panel-Modus sprang die Anzeige manchmal auf die Startseite zurück. Eine einzelne langsame Antwort von Home Assistant lädt jetzt nicht mehr neu; nach einer echten Unterbrechung kommt die zuletzt offene Seite wieder.
- **Neu: Timer per Sprache:** „Stell einen Timer auf 5 Minuten“ – der Timer läuft sichtbar oben im Bild mit, ✕ bricht ihn ab, beim Ablauf klingelt es.
- **Neu: Wecker:** Weckzeiten mit Wochentagen auf der Seite „HA-Pocket“ → „Wecker“. Der Weckton beginnt leise und wird langsam lauter, mit Schlummern. Klingelt auf dem Gerät selbst – auch ohne Internet.
- **Neu: Kamera als Bewegungsmelder (standardmäßig aus):** Die Frontkamera meldet Bewegung an Home Assistant und weckt auf Wunsch das Display aus dem Standby. Es werden keine Bilder gespeichert oder gesendet. Ein-/Ausschalten unter „Display“.
- **Neu: Helligkeitssensor:** Der Lichtsensor des Geräts erscheint als Sensor in Home Assistant (z. B. für Licht-Automationen).
- Weniger Schreiblast auf den Speicher (Zähler und Statistik schreiben nur noch alle 15 Minuten).
- **Seite „HA-Pocket“ in Home Assistant:** eigener Eintrag in der Seitenleiste – Übersicht (Akku, Speicher, Zigbee-Funkstick, Updates), Display, Akku, Zigbee & MQTT.
- **Standby fürs Wandpanel:** Bildschirm wird schwarz und ganz dunkel, ein Antippen weckt ihn. Wahlweise mit stark gedimmter Uhr, Datum und bis zu drei eigenen Infos.
- **Akkuschutz:** Mit einer schaltbaren Steckdose am Ladegerät lädt das Gerät nur noch zwischen zwei Grenzen (z. B. 30–80 %) – ohne eigene Automation.
- **Neu: KI-Assistent mit einem Klick:** Auf der Seite „Sprache“ Anbieter wählen (Google Gemini, OpenAI, Claude, OpenRouter oder Mistral), API-Schlüssel einfügen, Modell aussuchen, „Einrichten“ – HA-Pocket richtet den Rest in Home Assistant ein. Wer antwortet, hört und spricht, ist frei kombinierbar (z. B. Claude antwortet, Gemini hört und spricht).
- **Neu: eigenes Weckwort:** ein microWakeWord-Modell (.tflite + .json) hochladen, zum Beispiel ein selbst trainiertes.
- **Sprachassistent mit Weckwort (Beta, standardmäßig aus):** Das Gerät hört auf „Hey Jarvis“, „Okay Nabu“ oder „Hey Mycroft“ – das Weckwort wird direkt auf dem Gerät erkannt, ohne Internet. Danach nimmt es deine Frage auf, gibt sie an deinen Sprachassistenten in Home Assistant und spricht die Antwort. Dazu eine Animation auf dem Bildschirm (eingebaut oder eine eigene Datei). Auch Durchsagen aus Home Assistant kommen am Gerät an. Einstellen unter „HA-Pocket“ → „Sprache“.
- **MQTT im Netzwerk:** Der eingebaute MQTT-Server lässt sich für andere Geräte im WLAN öffnen, nur mit Benutzer und Passwort.
- Neue Zigbee-Netze starten auf Kanal 25 (weniger WLAN-Störungen); App-Update läuft jetzt auch auf Android 12 und älter.

![Übersicht](https://raw.githubusercontent.com/DrSilv/HA-Pocket/main/docs/img/seite-uebersicht.jpg)

**English**

- **New: “Reload page” button** in Home Assistant (device “HA-Pocket”): reloads the dashboard shown on the device, e.g. after changing it. Also works in panel mode and remotely.
- **App fully available in English:** the log, the messages while flashing and all error messages are now in English too, unless the device is set to German. In Home Assistant, HA-Pocket follows the language set there.
- **Home Assistant comes back by itself:** after several crashes in a row it no longer stays off. The app keeps trying every 5 to 30 minutes and tells you on the device. “Start” tries right away.
- **Battery protection:** if the plug on the charger cannot be reached for more than 5 minutes, Home Assistant shows a notification.
- **Alarms and timers can always be stopped:** if one rings while another app is open or the screen is locked, a notification with “Stop” and “Snooze” appears.
- Fixed: when Android rebuilt the view during standby (e.g. when switching to dark mode), the screen stayed almost black and could not be woken.
- Fixed: full storage during setup is now reliably detected and reported, even before downloading. The app log stays small in continuous operation.
- Home Assistant now shows when an update is running, for the Home Assistant update with progress in percent.
- Fixed: when Home Assistant started without any network, the HA-Pocket entities and switches were missing (“No such device”). The integration no longer needs Wi-Fi.
- **Safer Home Assistant updates:** the new version is now downloaded in the background while Home Assistant keeps running. If the download is interrupted, nothing changes. If the new version does not start, the old one runs again automatically. (Needs about 3 GB of free storage, otherwise it is replaced directly as before.)
- Fixed: if the internet was briefly gone after an update, Zigbee stayed off. The installation is now repeated until it works.
- Fixed: when the display crashed or memory ran low, Home Assistant was closed too. Now only the display reloads.
- Fixed: when the ESP32-C6 restarted on its own (e.g. a short power cut), Zigbee stood still. The app now notices and restarts Zigbee2MQTT. No need to re-flash.
- **New: Zigbee2MQTT updates** – its own update entry “Zigbee2MQTT” in Home Assistant. The new version comes straight from the Zigbee2MQTT project, so it knows the newest devices. Backup and a copy of the Zigbee2MQTT data first; if the new version does not start, the old one runs again automatically. The ESP32-C6 and the Zigbee network stay as they are.
- Note: Chromebooks are not supported (mostly Intel/AMD processors).
- **SD card in the “Backup” tab:** now shows whether the app finds a card, whether Home Assistant can write to it and whether it is offered as a location – with a hint about what is missing. The write check now uses a real test file.
- **New: Zigbee radio firmware shown** (entity “Zigbee radio firmware” in Home Assistant). Older ESP32-C6 keep working unchanged – no need to re-flash.
- **New: save storage** (page “HA-Pocket” → Overview): Home Assistant now writes its database every 30 instead of every 5 seconds by default (adjustable 5–60 s), and harmless Android messages no longer end up in the log. This makes storage last longer on devices that run all the time.
- **New: app in English** – buttons, messages and hints in the app are now English on devices not set to German.
- **New: backup before every update** – before Home Assistant is updated, HA-Pocket makes a backup automatically. If that fails, the update doesn't run.
- **New: “Backup” tab** on the “HA-Pocket” page: “Back up now”, last backup, locations and a warning when no backup leaves the device. OneDrive can be set up with one tap. Plus a “Back up now” button entity in Home Assistant.
- **New: repair hints** in Home Assistant (Settings → System → Repairs): when Android throttles the app through battery optimization, when the Wi-Fi transmits on the Zigbee channel, when the ESP32-C6 has been disconnected for a while and when no backup leaves the house.
- **New (beta, off by default): ESPHome Builder on the device** – build your own ESP32 devices without a PC. Switch it on under “HA-Pocket” → “ESPHome”; the first time, the app downloads ESPHome (about 260 MB). Open the interface in the app via “ESP” → “ESPHome”. The first firmware goes onto an ESP32-C6 via USB-C from the app, after that wirelessly.
- **New: project website** – everything about HA-Pocket, try it in your browser, in 17 languages: https://ha-pocket.de/en/
- **New: backups to SD card:** with a microSD card in the device, Home Assistant offers the backup location “SD-Karte” (Settings → System → Backups). Note: Android deletes that folder on the card when the app is uninstalled.
- Fixed: in panel mode the view sometimes jumped back to the start page. A single slow reply from Home Assistant no longer reloads; after a real interruption the last open page comes back.
- **New: timers by voice:** “Set a timer for 5 minutes” – the timer counts down at the top of the screen, ✕ cancels it, and it rings when done.
- **New: alarm clock:** alarm times with weekdays on the “HA-Pocket” → “Alarm & timer” page. The tone starts quietly and slowly gets louder, with snooze. Rings on the device itself – even without internet.
- **New: camera as motion sensor (off by default):** the front camera reports motion to Home Assistant and can wake the display from standby. No pictures are stored or sent. Switch it on under “Display”.
- **New: illuminance sensor:** the device's light sensor shows up as a sensor in Home Assistant (e.g. for lighting automations).
- Less writing to storage (counters and statistics are saved every 15 minutes only).
- **“HA-Pocket” page in Home Assistant:** its own sidebar entry – overview (battery, storage, Zigbee radio, updates), display, battery, Zigbee & MQTT.
- **Standby for the wall panel:** the screen turns black and very dim, a tap wakes it. Optionally with a heavily dimmed clock, date and up to three values of your choice.
- **Battery protection:** with a switchable plug on the charger the device only charges between two limits (e.g. 30–80 %) – no automation needed.
- **New: AI assistant in one click:** on the “Voice” page pick a provider (Google Gemini, OpenAI, Claude, OpenRouter or Mistral), paste your API key, choose a model, “Set up” – HA-Pocket sets up the rest in Home Assistant. Who answers, listens and speaks can be mixed freely (e.g. Claude answers, Gemini listens and speaks).
- **New: your own wake word:** upload a microWakeWord model (.tflite + .json), for example one you trained yourself.
- **Voice assistant with wake word (beta, off by default):** the device listens for “Hey Jarvis”, “Okay Nabu” or “Hey Mycroft” – the wake word is detected on the device itself, without internet. It then records your question, hands it to your voice assistant in Home Assistant and speaks the answer, with an animation on screen (built in, or a file of your own). Announcements from Home Assistant play on the device too. Settings under “HA-Pocket” → “Voice”.
- **MQTT on the network:** the built-in MQTT server can be opened to other devices on your Wi-Fi, with user and password only.
- New Zigbee networks start on channel 25 (less Wi-Fi interference); the app update now also works on Android 12 and older.

Anleitung / guide: [deutsch](https://github.com/DrSilv/HA-Pocket/blob/main/docs/ANLEITUNG.md) · [English](https://github.com/DrSilv/HA-Pocket/blob/main/docs/GUIDE.en.md)
