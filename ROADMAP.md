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

## Aufgabenliste (Stand 29.11.2026)

Alles, was nach heutigem Stand **machbar** ist. 🟢 = gut machbar, 🟡 = machbar, aber aufwendig oder
mit offenen Fragen. Nicht machbar (ohne Root): siehe Ende der Liste.

### A. „Pocket-Erweiterungen“ statt Add-ons

Add-ons sind Docker-Container – die gibt es auf Android ohne Root nicht. Viele sind aber nur ein
Programm, das wir direkt im Linux starten können (so laufen Zigbee2MQTT und Mosquitto schon).

- [ ] 🟢 **Grundgerüst:** Liste in der App mit Installieren / Start / Stopp / Update / Protokoll, je
      Erweiterung ein Schalter und ein Update-Eintrag in HA, Arbeitsspeicher-Anzeige
- [ ] 🟢 **Terminal & SSH:** dropbear auf Port 2222, Anmeldung per Schlüssel
- [ ] 🟢 **ESPHome Device Builder:** Oberfläche (Port 6052) und OTA-Update; Kompilieren auf dem Handy
      testen (dauert, braucht RAM); Flashen per USB über die App wie beim C6
- [ ] 🟢 **Node-RED**
- [ ] 🟢 **Datei-Editor / VS Code** (code-server, braucht etwas RAM)
- [ ] 🟡 **Matter Server:** python-matter-server direkt starten. Offene Frage: Erreicht das Handy
      Thread-Geräte über vorhandene Border-Router (Apple TV/HomePod, Nest Hub)? Hängt an IPv6-Routen
      unter Android – zuerst testen
- [ ] 🟡 **Dashboard-Bilder für E-Paper** (TRMNL, Kindle): statt Chromium die Android-WebView der App
      Bildschirmfotos rendern lassen
- [ ] 🟢 **Fernzugriff:** Anleitung für Home Assistant Cloud und die Tailscale-App neben HA-Pocket;
      optional Cloudflare-Tunnel (cloudflared) als Erweiterung
- [ ] 🟡 MariaDB / InfluxDB / Grafana (schwer für ein Handy, nur für große Geräte)

### B. Funk und Hardware

- [ ] 🟢 **USB-Zigbee-Sticks per OTG** (Home Assistant Connect ZBT-1/SkyConnect, Sonoff ZBDongle-E/-P):
      Brücke für CP210x/CH34x-Chips. Vorteil: bestehende Zigbee-Netze lassen sich mit Koordinator-
      Backup übernehmen, ohne alle Geräte neu anzulernen
- [ ] 🟡 **ESP32-C6 als Bluetooth-Proxy** (BLE-Sensoren für HA) neben Zigbee, siehe Punkt 3
- [ ] 🟡 **Zweiter C6 als Thread-Funk** (OpenThread-Border-Router), wenn Matter Server läuft
- [ ] 🟢 Zigbee-Kanal schon beim Einrichten vorschlagen (WLAN-Kanäle prüfen)
- [ ] 🟡 Einzelne Ausreißer von 6–7 s beim Schalten untersuchen; USB-Betrieb mit BLE-Firmware

### C. Umzug eines bestehenden Home Assistant

- [ ] 🟢 **Umzugs-Assistent:** HA-Backup von Green/Pi einspielen, vorher prüfen, ob Speicher und RAM
      reichen (große Installationen brauchen > 1 GB RAM allein für HA – Tablet mit 6–8 GB empfehlen)
- [ ] 🟢 Liste „Diese Add-ons hattest du – das ist der Ersatz in HA-Pocket“
- [ ] 🟡 Zigbee2MQTT-Netz übernehmen (geht nur mit gleichem Funkchip-Typ, siehe B)
- [ ] 🟢 **ZHA-Nutzer:** ZHA (HA 2026.11, zha 2.4.3) kennt nur ezsp, znp, deconz, ziggurat, zigate, xbee –
      **nicht ZBOSS** (ESP32-C6). Umstieg auf Zigbee2MQTT mit Hilfe: Automationen mit `zha_event` und
      Geräte-Verweisen automatisch auflisten und umschreiben; alternativ ein Netzwerk-Koordinator
      (ZNP/EZSP über TCP), dann bleibt ZHA samt Netz

### D. App und Betrieb

- [ ] 🟢 HA-Updates: nur geänderte Schichten laden statt jedes Mal ~660 MB
- [ ] 🟢 Weniger Schreiben: Recorder `commit_interval` anbieten, harmlose Meldungen (DHCP,
      `/proc/net/psched`) ausblenden, Protokoll nicht doppelt schreiben
- [ ] 🟢 Knopf „Backup jetzt“ und Backup vor jedem Update; Reparatur-Hinweise in HA (kein Backup
      außer Haus, WLAN auf dem Zigbee-Kanal, Akku-Optimierung aktiv, ESP getrennt)
- [ ] 🟢 Akku-Schutz-Vorlage (siehe Punkt 4) und Anleitungen je Hersteller (Samsung, Huawei, …)
- [ ] 🟡 Bildschirm per Kamera-Bewegung wecken (Wandpanel)
- [ ] 🟢 App-Knöpfe auf Englisch (Protokoll bleibt je nach Gerätesprache)
- [ ] 🟢 Echte Screenshots für die GitHub-Seite (mit leerer Installation)
- [ ] 🟢 Feste Versionen mit Änderungsliste, Anleitung für Obtainium, IzzyOnDroid einreichen
- [ ] 🟡 proot aus dem Quelltext bauen (für F-Droid)
- [ ] 🟡 Play-Protect-Scan bei jedem Update: Entwickler-Registrierung bei Google prüfen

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
