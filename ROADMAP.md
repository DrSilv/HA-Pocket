# HA-Pocket – Ausbauplan

Reihenfolge: Home Assistant läuft bereits auf dem moto g05. Als Nächstes kommt **Pocket-Zigbee**
(Punkt 1 + 2). Der Nutzer hat drei ESP32-C6 bestellt (sind da oder kommen gerade) und möchte den
**ersten C6 gleich direkt vom Handy aus flashen** (Punkt 2), nicht erst am Laptop.

## Leitidee: „Anstecken, Flashen drücken, fertig“

ESP32-C6 für ein paar Euro kaufen → per USB-C ans Handy/Tablet → in HA-Pocket „Flashen“ drücken →
abstecken → Zigbee läuft, per Bluetooth automatisch mit genau diesem Gerät verbunden.
Kein Laptop, keine Knöpfe drücken, kein Code eintippen, **kein WLAN-Router nötig**.

**Grundsatzentscheidung des Nutzers: Bluetooth statt WLAN.** Begründung: Mit WLAN hängen drei Geräte
voneinander ab (Tablet, ESP, Router) – fällt eins aus, ist das System platt. Bluetooth ist direkt.
Ein ESP kann außerdem meist nicht gleichzeitig eine direkte WLAN-Verbindung zum Handy und eine zum
Router halten.

---

## Aufgabenliste (Stand 09.12.2026)

🟢 = gut machbar, 🟡 = machbar, aber aufwendig oder mit offenen Fragen.
Die offenen Punkte sind durchnummeriert, damit man sich darauf beziehen kann („Punkt 7“).

### Erledigt seit 29.11.

- [x] Eigene Integration + Seite „HA-Pocket“ in der Seitenleiste (Zustand, Updates, Display, Zigbee & MQTT)
- [x] Home-Assistant-Update aus HA-Pocket heraus (2026.11 → 2026.12 bestätigt)
- [x] Akkuschutz: schaltbare Steckdose am Ladegerät hält den Akku zwischen zwei Grenzen (Reiter „Akku“)
- [x] Wandpanel: Standby (schwarz oder gedimmte Uhr), Kamera als Bewegungsmelder, Helligkeitssensor
- [x] Zigbee: neue Netze gleich auf Kanal 25 statt 11
- [x] MQTT im Netzwerk (Mosquitto im WLAN, nur mit Benutzer + Passwort), Wiederherstellung nach WLAN-Abriss
- [x] Backups auf SD-Karte als Speicherort in Home Assistant
- [x] Weniger Schreiblast (erster Schritt)
- [x] Sprachassistent: Weckwort auf dem Gerät, eigenes Weckwort, KI-Assistent, Timer und Wecker
- [x] Prüfung vor der Einrichtung, verständliche Fehler, Knopf „Diagnose teilen“
- [x] Anleitung/README: Hinweise 64-Bit, Play Protect, Samsung Auto Blocker; Webseite ha-pocket.de

### Offen

### Prioritäten (vom Nutzer, 09.12.2026)

P1 = zuerst, P5 = irgendwann. Nummern siehe Liste darunter.

| Prio | Punkte |
|---|---|
| **P1** | 3 ESPHome Builder (Test am Gerät offen, s. u.) · 8 Fernzugriff als Schalter · 16 Firmware-Version/Verschlüsselungstest · 17 C6-Update per Bluetooth · 23 kleinere HA-Updates · 24 weniger Schreiben · 25 „Backup jetzt“ + Backup vor Update · 26 Cloud-Backup in der Erweiterung · 27 Reparatur-Hinweise · 29 App auf Englisch · 30 echte Screenshots · 33 Play Protect / Entwickler-Registrierung |
| **P2** | 1 Grundgerüst Erweiterungen · 5 Datei-Editor · 14 Zigbee-Kanal vorschlagen · 15 Ausreißer 6–7 s · 19 Add-on-Ersatzliste · 34 Code aufräumen |
| **P2–3** | 2 Terminal & SSH · 6 Matter Server · 36 aktuelles Android (targetSdk) |
| **P3** | 7 E-Paper-Bilder · 13 Thread-Funk · 18 Umzugs-Assistent · 28 Hersteller-Anleitungen · 31 feste Versionen + Obtainium + IzzyOnDroid · 35 zweiter ESP als Bluetooth-Proxy |
| **P4** | 10 USB-Zigbee-Sticks · 20 Z2M-Netz übernehmen (hängt an 10) |
| **P5** | 4 Node-RED · 21 ZHA-Hilfe · 32 F-Droid |
| zurückgestellt | 11 C6 als Bluetooth-Proxy (Nutzer befürchtet Probleme mit Zigbee) |
| gestrichen | 9 Datenbanken/Grafana · 12 Handy-Bluetooth als Proxy |
| erledigt | 22 Leffi-Umzug |

**Zu 31:** IzzyOnDroid nimmt Apps mit eingebautem Selbst-Updater (REQUEST_INSTALL_PACKAGES, `AppUpdater.kt`)
nur, wenn das Update in der App standardmäßig aus ist und erst eingeschaltet werden muss.

**Stand zu 16:** Die App kennt die Firmware-Version (`EspFlasher.FW_VERSION`) und es gibt einen
Verschlüsselungstest auf App-Seite (`LinkCryptoTest.kt`). Es fehlt: Der C6 meldet seine Version
selbst über Bluetooth (damit die App weiß, ob ein Update nötig ist) und ein Test, der den
Firmware-Code gegen die App prüft.

**Zu 26:** OneDrive-Backup geht bereits über HA selbst (Einstellungen → System → Backups). Gewünscht:
dasselbe bequem auf der HA-Pocket-Seite (Reiter „Backup“) samt Warnung ohne Speicherort außer Haus.


**A. Pocket-Erweiterungen statt Add-ons**
1. 🟢 **[P2]** Grundgerüst: Liste in der App mit Installieren / Start / Stopp / Update / Protokoll, je
   Erweiterung ein Schalter und ein Update-Eintrag in HA, Arbeitsspeicher-Anzeige
2. 🟢 **[P2–3]** Terminal & SSH: dropbear auf Port 2222, Anmeldung per Schlüssel
3. 🟢 **[P1 – in Arbeit seit 10.12.; am Gerät: Einrichten, Start und Bauen laufen (0.1.144), OTA + USB-Flashen offen]** ESPHome Device Builder: Oberfläche (Port 6052), OTA-Update, Kompilieren auf dem Handy testen,
   Flashen per USB über die App wie beim C6. Ergebnis 10.12. am Android-15-Handy: Einrichten ~1 min, erster Bau
   ~17 min (inkl. ~2,8 GB Werkzeuge), Neubau mit vorhandenen Werkzeugen ~2 min, ≥ 1,1 GB RAM blieben frei.
   **Test am Gerät [P1, offen]:** Bauen per Klick in der Builder-Oberfläche, „Zurück zu HA“ aus der Builder-Ansicht
   (0.1.145), Reiter „ESPHome“ auf der HA-Pocket-Seite, OTA an ein echtes Gerät, Flashen per USB (C6),
   mDNS-Erkennung der Geräte.
4. 🟢 **[P5]** Node-RED
5. 🟢 **[P2]** Datei-Editor / VS Code (code-server)
6. 🟡 **[P2–3 – in Arbeit seit 23.12.: Zweig `matter-test`, mit virtueller Lampe auf arm64 geprüft; Test am Gerät offen]**
   Matter Server (matter.js, Grundlage von adrianjost), nur WLAN-Geräte. Danach testen, ob Thread-Geräte über
   vorhandene Border-Router erreichbar sind (IPv6-Routen unter Android)
7. 🟡 **[P3]** Dashboard-Bilder für E-Paper (TRMNL, Kindle) über die WebView der App
8. 🟢 **[P1 – in Arbeit seit 10.12.: Schalter + Reiter „Fernzugriff“ gebaut (0.1.147), Anmelde-Link am Gerät ok; echte Verbindung, Port-Sperre und Headscale noch zu testen]** Fernzugriff: Anleitung für Home Assistant Cloud und Tailscale; optional Cloudflare-Tunnel
9. ~~MariaDB / InfluxDB / Grafana (nur für große Geräte)~~ **[gestrichen – HA-eigene Datenbank reicht]**

**B. Funk und Hardware**
10. 🟢 **[P4]** USB-Zigbee-Sticks per OTG (ZBT-1/SkyConnect, Sonoff ZBDongle-E/-P), inkl. Übernahme
    bestehender Netze per Koordinator-Backup
11. 🟡 **[zurückgestellt (Nutzer befürchtet Probleme)]** ESP32-C6 als Bluetooth-Proxy neben Zigbee
12. ~~Handy-Bluetooth als Bluetooth-Proxy (ESPHome Native API), z. B. für die Dieselheizung im Camper~~ **[gestrichen – stattdessen Punkt 35]**
13. 🟡 **[P3]** Zweiter C6 als Thread-Funk (OpenThread-Border-Router), wenn Matter läuft
14. 🟢 **[P2]** Zigbee-Kanal anhand der WLANs der Umgebung vorschlagen + Warnung bei starkem WLAN auf dem
    Zigbee-Kanal (aktuell fest Kanal 25)
15. 🟡 **[P2]** Einzelne Ausreißer von 6–7 s beim Schalten untersuchen; Funk-Abstimmung BLE/Zigbee
16. ✅ **[P1 – am Gerät geprüft 11.12.: Lenovo/Leffi mit alter Firmware → „älter (Stand 1)“, Zigbee läuft weiter; frisch geflashter C6 am Redmi Pad → „1.5.80 (Stand 2)“]** Firmware: eigene Versionskennung, gemeinsamer Verschlüsselungs-Test Firmware ↔ App
17. 🟡 **[P1]** C6-Firmware-Update über Bluetooth statt Kabel
35. 🟢 **[P3]** Zweiten ESP32 aus der App als Bluetooth-Proxy flashen (BLE-Sensoren für HA,
    getrennt vom Zigbee-C6)

**C. Umzug eines bestehenden Home Assistant**
18. 🟢 **[P3]** Umzugs-Assistent: HA-Backup von Green/Pi einspielen, vorher Speicher und RAM prüfen
19. 🟢 **[P2]** Liste „Diese Add-ons hattest du – das ist der Ersatz in HA-Pocket“
20. 🟡 **[P4 (mit 10)]** Zigbee2MQTT-Netz übernehmen (nur mit gleichem Funkchip-Typ, siehe 10)
21. 🟢 **[P5]** Hilfe für ZHA-Nutzer: Automationen mit `zha_event` auflisten und auf Zigbee2MQTT umschreiben
    (ZHA kennt ZBOSS/ESP32-C6 nicht)
22. ~~Leffi-Umzug: Pi → Lenovo-Tablet (Arbeitsauftrag vom 01.12.)~~ **[erledigt]**

**D. App und Betrieb**
23. 🟢 **[P1]** HA-Updates: nur geänderte Schichten laden statt jedes Mal ~660 MB
24. 🟢 **[P1 – am Pad geprüft 11.12.: 30 s „aktiv“, 2 Meldungen ausgeblendet; Schreib-Vergleich (vorher Ø 180 MB/Tag) nach 1–2 Tagen offen]** Weniger Schreiben, Teil 2: Recorder `commit_interval` anbieten, harmlose Meldungen ausblenden
25. ✅ **[P1 – am Pad geprüft 11.12.: „Backup jetzt“ (~3 s, 4 MB) und Backup vor Core-Update 2026.11.3 → 2026.12.2]** Knopf „Backup jetzt“ und automatisch Backup vor jedem Update
26. ✅ **[P1 – am Pad geprüft 11.12.: Reiter, Warnung, OneDrive-Knopf öffnet die Einrichtung in der App-Ansicht]** Cloud-Backup mit wenigen Fingertipps (OneDrive), Warnung wenn kein Speicherort außerhalb
    des Handys, Anmelde-Popups in der App reparieren
27. 🟢 **[P1 – am Pad 11.12.: „Kein Backup außerhalb“ erscheint; WLAN 5 GHz und Akku-Ausnahme gesetzt → zu Recht keine Hinweise; Auslösen der anderen drei nicht provoziert]** Reparatur-Hinweise in HA (WLAN auf dem Zigbee-Kanal, Akku-Optimierung aktiv, ESP getrennt)
28. 🟢 **[P3]** Anleitungen je Hersteller gegen Stromsparfunktionen (Samsung, Huawei, Xiaomi, …)
29. ✅ **[P1 – am Pad geprüft 11.12. (App-Sprache en-US): Knöpfe, Status, Oberfläche öffnet sich; Randfall Sprachwechsel im Betrieb s. CLAUDE.md]** App-Knöpfe auf Englisch
30. 🟢 **[P1]** Echte Screenshots für GitHub und Webseite
31. 🟢 **[P3 – Ziel: IzzyOnDroid; Selbst-Updater dafür standardmäßig aus]** Feste Versionen mit Änderungsliste, Anleitung für Obtainium, IzzyOnDroid einreichen
32. 🟡 **[P5]** proot aus dem Quelltext bauen (für F-Droid)
33. 🟢 **[erledigt 10.12.: Paketname de.drsilv.hapocket in der Play Console registriert und bestätigt (Schlüssel 95:07:86:DF…); Hinweis „ältere Android-Version“ bleibt wegen targetSdk 28 – Nutzer tippen einmal „App prüfen lassen“]** Play-Protect-Scan bei jedem Update: Entwickler-Registrierung bei Google prüfen
34. 🟢 **[P2]** Aufräumen im Code: doppelter USB-Code, doppelte Prozess-Suche, psched-Ersatzdatei,
    BLUETOOTH_ADMIN, Zustände als Text
36. 🟡 **[P2–3]** Aktuelles Android als Ziel (targetSdk ≥ 35) statt 28: Programme im Linux über den Android-Lader
    starten (`/system/bin/linker64 <programm>`, wie termux-exec „system_linker_exec“), proot entsprechend umbauen.
    Bringt: keine Play-Protect-Meldung „ältere Android-Version“, Zukunftssicherheit (Android hebt die Mindestgrenze
    für installierbare Apps an). Bringt nicht: Play Store (Nachladen von Programmcode bleibt verboten). Erst ein
    Versuch am Gerät: Startet Python/HA, Mosquitto, Zigbee2MQTT (Node), ESPHome-Werkzeuge?

37. 🟢 **[P1 – im Chat gebaut 20.12., am Gerät ungetestet; aus Issue #3]** Zigbee2MQTT-Updates direkt vom Projekt (npm) statt
    nur Alpine-Stand: eigener Update-Eintrag, Backup + Datensicherung vorher, automatisch zurück, wenn die neue Version
    nicht startet. Zuerst am Redmi Pad testen, erst danach im Leffi.

### Nicht unterstützt

Chromebooks (meist Intel/AMD; App lässt sich installieren, HA startet nicht). Entscheidung des Nutzers 20.12.2026: kein Bedarf,
kein Testgerät → nur Hinweis in der Anleitung.

### Nicht machbar ohne Root

Supervisor und Docker-Add-ons · Dienste auf Ports unter 1024 (AdGuard/Pi-hole als DNS, Samba,
Webserver auf 80/443) · Frigate · Festplatten-SMART · Bluetooth-Funk des Handys direkt für HA ·
stilles App-Update ohne Antippen (bräuchte targetSdk ≥ 29)

---

## Nach dem Code-Durchgang vom 25.11.2026 (Reihenfolge mit dem Nutzer abgestimmt)

**Erledigt:** Android-Backup aus (Schlüssel), Zigbee2MQTT-Oberfläche nur am Handy + Knopf „Zigbee“,
Flasher mit bis zu 10 Versuchen, Z2M-Neustart bei abgezogenem USB-ESP, Entpacken löst absolute
Symlinks richtig auf, Z2M-Protokoll leiser + ohne Farbcodes, Tests für die Verschlüsselung
(App-Seite), Signierschlüssel über GitHub-Secrets.

**ZETTEL FÜR DIE NÄCHSTE SITZUNG (vom Nutzer am 25.11. abends so bestellt)**

*Eigene Home-Assistant-Integration „HA-Pocket“ als Brücke zwischen HA und der App* – eigener
Baustein, auf dem Update, Backup und Akku-Schutz aufbauen.
- Die App legt die Integration bei jedem Start nach `/config/custom_components/hapocket/` und hält
  sie passend zur App-Version aktuell (kein Store, kein Download durch den Nutzer).
- Einschalten: **Wunsch des Nutzers: als „Entdeckt“-Kachel erscheinen**, wie neue Geräte, die auf
  Einbindung warten – nicht suchen müssen. Weg 1: App kündigt sich per mDNS/Zeroconf an
  (Android NsdManager), `manifest.json` der Integration nennt den Diensttyp → HA zeigt „HA-Pocket
  entdeckt“. **Zuerst am Handy prüfen**, ob HA im proot die Ankündigung der eigenen App überhaupt
  empfängt (gleiches Gerät). Ersatz 1: MQTT-Discovery (geht nur mit eingerichtetem Zigbee/MQTT).
  Ersatz 2: einmal „Integration hinzufügen“. Keine Zeile in `configuration.yaml` schreiben.
- Verbindung HA ↔ App: lokale Schnittstelle der App auf 127.0.0.1 mit Zugriffs-Token.
- Update-Anzeige in HA wie im Camper: installierte/neueste Version, Knopf „Installieren“ →
  App macht Backup, stoppt, tauscht das Image, installiert Mosquitto/Zigbee2MQTT neu, startet.
  Nur auf Knopfdruck, nie automatisch. `/config` bleibt erhalten.
- Erste Ausbaustufe = volle Aktion (ca. 660 MB, 6–8 Min. am moto). Später messen, ob sich die
  403-MB-Schicht bei kleinen Updates ändert; wenn nicht, nur geänderte Schichten laden
  (kostet ca. 660 MB Speicher für aufbewahrte Schichten).
- Gleich mit anlegen: Sensoren für Akkustand/Ladezustand des Handys (Grundlage Akku-Schutz,
  Punkt 4) und Zustand der Bluetooth-Verbindung zum C6; Knöpfe „Zigbee2MQTT neu starten“,
  „Backup jetzt“.
- Dazu gehört: HA-eigene Backups testen und einen Speicherort außerhalb des Handys einrichten.
  Ohne das ist ein Handyverlust ein Totalverlust (Android-Backup ist bewusst aus). Vor jedem
  Update automatisch ein Backup.

**Backups (Stand 27.11.)**
- In der App und der Doku **OneDrive** als Cloud-Speicherort empfehlen (geht mit Anmelden + Erlauben).
- Anforderung des Nutzers: Cloud-Backup muss mit ein paar Fingertipps gehen.
- Offen: Knopf „Backup jetzt“ in der Erweiterung, automatisch vor Updates, Warnung wenn kein
  Speicherort außerhalb des Handys eingerichtet ist, Anmelde-Popups in der App reparieren,
  später „Backups speichern in …“ über die Android-Ordnerauswahl (Google Drive wohl nicht möglich).

**Kanalwahl bei der Ersteinrichtung (Idee vom 27.11., Prio 2)**
- Zigbee wechselt den Kanal nicht selbst. Die App soll beim Anlegen des Netzes die WLANs der
  Umgebung auswerten (oder der C6 misst die Kanäle) und einen freien Zigbee-Kanal vorschlagen
  (15, 20, 25 liegen zwischen/über den WLAN-Kanälen 1/6/11). Später: Warnung, wenn ein starkes
  WLAN auf dem Zigbee-Kanal auftaucht (z. B. nach Umzug des Handys in ein anderes Netz).

**Sobald ein größeres Zigbee-Netz da ist** (braucht neue Firmware + neu flashen)
- Funk-Abstimmung BLE/Zigbee messen und einstellen (Stresstest: 50/50 bestätigt, aber 4 Ausreißer
  über 1 s, einer 7 s).
- Eigene Versionskennung der Firmware.
- Verschlüsselung: gemeinsamer Test, der den Firmware-Code selbst gegen die App prüft.

**Prio 3**
- Firmware-Update über Bluetooth statt Kabel.

**Aufräumen / Aussehen** (noch nicht begonnen): doppelter USB-Code (Flasher/Brücke), doppelte
Prozess-Suche, psched-Ersatzdatei, BLUETOOTH_ADMIN, Zustände als Text; Startseite mit Karten,
Fortschrittsbalken, geführtes Flashen, eigenes Symbol, Deutsch/Englisch.

## 1. Zigbee über ESP32-C6 per Bluetooth („Pocket-Zigbee“)

**Aufbau**
- **C6-Firmware:** vorhandene ZBOSS-NCP-Coordinator-Firmware als Basis
  (https://busware.de/projects/esp-coordinator/, github.com/tostmann/esp-coordinator; offiziell nur
  USB/UART, bis 200 direkte Kinder). Statt USB/UART einen **BLE-Serial-Transport** einbauen
  (z. B. Nordic UART Service).
- **Automatisches Koppeln per Schlüssel:** Beim Flashen schreibt die App einen zufälligen geheimen
  Schlüssel mit in den ESP (eigene NVS-Partition o. Ä.), den nur dieses Handy kennt. Nach dem Start
  sucht der ESP per BLE genau dieses Gerät, beide prüfen den Schlüssel (Challenge-Response).
  Kein Android-Pairing-Dialog, kein PIN, fremde Geräte kommen nicht rein.
- **App:** BLE-Brücke (Android BLE ↔ lokaler TCP-Port, z. B. 127.0.0.1:6638), robustes
  Wiederverbinden, läuft im Vordergrund-Dienst mit.
- **Zigbee-Host:** Zigbee2MQTT (`adapter: zboss`, `port: tcp://127.0.0.1:6638`) plus Mosquitto im
  proot-Linux mitstarten (Z2M ist laut Firmware-Entwickler der empfohlene Weg). Alternativ ZHA mit
  `tostmann/zha-zboss-esp` (experimentell).

**Funk-Abstimmung (geteiltes Funkteil)**
Der C6 hat **ein** Funkteil für BLE und 802.15.4 (Zeitmultiplex). Eine externe Antenne
(z. B. Seeed XIAO ESP32-C6 mit Antennenanschluss) verbessert nur die Reichweite – sinnvoll in
Camper (Blechhülle) –, nicht das Teilen. Stellschrauben in der Firmware:
- BLE-Verbindungsintervall lang wählen, BLE nur in kurzen, geplanten Häppchen funken
- Zigbee hat bei Konflikten Vorrang (Espressif-Coexistence-Einstellungen, 802.15.4 priorisieren)
- Puffer auf beiden Seiten, damit bei kurzer Wartezeit nichts verloren geht
- Erst Prototyp, dann **mehrtägiger Dauertest** (Paketverluste, Neuverbindungen, Latenz)

**Ausweichlösungen**
1. Zwei Chips: C6 nur Zigbee + billiger ESP32-C3 nur BLE zum Handy, per UART (3 Drähte) verbunden.
   Empfohlen für große Netze (z. B. Zuhause).
2. C6 mit der experimentellen WLAN-Version der Firmware (NCP über TCP) – nur als letzte Option,
   weil der Nutzer WLAN-Abhängigkeit vermeiden will.

**Einsatzorte**
- Zuerst Camper-Größe (kleines Netz). Zuhause bleibt vorerst beim bestehenden Zigbee-Stick am
  Home Assistant Green – erst nach monatelanger Bewährung neu bewerten.
- Strom: C6 als Koordinator mit BLE grob ~0,5 W, eher etwas mehr als ein reiner Zigbee-Stick –
  egal im Vergleich zum Pi, der wegfallen würde.

## 2. ESP-Flasher in der App (USB-OTG)

**Machbarkeit: hoch.** Android kann per USB-Host-API mit dem ESP reden. Es gibt bereits eine freie
Android-App auf GitHub, die per USB-OTG alles macht, was esptool kann (Chip erkennen, flashen,
löschen, prüfen, serielle Konsole) – C6 ausdrücklich unterstützt. Als Vorlage nutzen
(Lizenz prüfen). Bausteine: `usb-serial-for-android` + esptool-Protokoll (ROM-Bootloader).

**Anforderungen**
- **Keine Knöpfe:** Der C6 hat eingebautes USB-Serial/JTAG; die App schaltet ihn selbst in den
  Bootloader (DTR/RTS bzw. USB-JTAG-Reset-Sequenz wie esptool). BOOT/RESET nicht nötig.
- Ablauf: ESP anstecken → App erkennt Chip (Typ, MAC) → kurze Abfrage (z. B. Name/Verbindungsart,
  zunächst nur Bluetooth) → Firmware + Bootloader + Partitionstabelle + geheimer Schlüssel flashen →
  prüfen → ESP neu starten → App wartet auf die BLE-Verbindung → „Zigbee bereit“.
- Firmware-Dateien werden mit der App ausgeliefert oder aus unseren GitHub-Releases geladen
  (mit Prüfsumme).
- **Strom:** USB-C am Handy liefert genug (ESP braucht ein paar hundert mA), auch für Dauerbetrieb.
- **Anschluss:** USB-C direkt; Geräte mit Micro-USB brauchen nur ein OTG-Adapterkabel.
- **Sicherheit beim Flashen:** Kaputtflashen ist praktisch unmöglich (ROM-Bootloader ist fest).
  **Niemals eFuses brennen** (Secure Boot, Flash-Verschlüsselung, JTAG-Sperre) – die sind
  einmalig und nicht rückgängig zu machen.
- Später: Updates der C6-Firmware über BLE (OTA) statt Kabel.

**Erster Test:** Der Nutzer will den ersten C6 direkt vom moto g05 aus flashen. Er hat drei Stück –
Fehlversuche sind kein Problem.

## 3. Handy-Bluetooth als Bluetooth-Proxy

Die App hört BLE-Geräte (Thermometer, SwitchBot usw.) über das Handy-Bluetooth ab und meldet sich
bei Home Assistant als ESPHome-Bluetooth-Proxy (ESPHome Native API). Nötig z. B. für die
Dieselheizung im Camper. Kann sich die Bluetooth-Verbindung mit Punkt 1 teilen.

## 4. Akku-Schutz (Ladegrenze)

Viele Geräte (z. B. Lenovo-Tablet im Camper) haben keine Ladegrenze, und ohne Root lässt sich das
Laden nicht zuverlässig per Software abschalten (USB-Debugging reicht nicht).
- Lösung für alle Geräte: Ladegerät über schaltbaren Zigbee-USB-Adapter/Steckdose.
- **Besser: Steuerung auf einem ESP** (unabhängig von HA): bekommt den Akkustand von HA, schaltet
  bei ~80 % aus und ~30 % an. **Sicherung:** Hört er länger nichts von HA, schaltet er das Laden
  wieder ein – der Akku kann so nie leerlaufen. Passt zum geplanten Wächter-ESP im Camper.
- App meldet Akkustand und Ladezustand an HA (eigener Sensor).

## 5. Umzug eines bestehenden Home Assistant (später, z. B. Camper-Pi → Tablet)

- HA-Backup einspielen beim ersten Start (Assistent in der App)
- Add-ons gibt es nicht → Ersatz dokumentieren
- Neue IP: ESPs/Geräte umstellen oder Tablet übernimmt die IP des alten Servers
- Zigbee-Umzug auf anderen Koordinator-Typ (Stick → C6) erfordert evtl. Neuanlernen – vorher testen
  (fest verbautes Therme-Thermometer im Camper!)
- Vorher: mehrere Wochen Parallelbetrieb
