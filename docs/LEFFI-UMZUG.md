# Leffi-Umzug: Home Assistant vom Pi aufs Lenovo-Tablet (HA-Pocket)

Arbeitsauftrag für Claude Code am Surface. Stand: 01.12.2026.
Der Nutzer ist kein Programmierer: kurz und in Alltagssprache antworten, vor jeder Änderung in
2–3 Zeilen sagen, was passiert, dann loslegen. Terminal-Befehle für den Nutzer in die Zwischenablage.

## Grundregel

Der Pi läuft weiter, bis der Umzugstag kommt. Bis dahin ist das Tablet nur ein **stiller Zwilling**:
Er bekommt alles, schaltet aber nichts. Nichts am Pi ändern.

## Ist-Stand Leffi-HA (Pi 4, 192.168.0.166)

- **Add-ons:** Mosquitto, ESPHome Builder, Tailscale, Dateieditor, Get HACS (gestoppt).
- **Zusatz-Integrationen:** diesel_heater (Vevor), zendure_ha, powercalc, switch_manager,
  ha_mcp_tools (MCP-Server + Datei/YAML-Tools). Marketplace ist in HA 2026.11 eingebaut.
- **Bluetooth:** Pi-Bluetooth ist **aus**. Dieselheizung (Vevor 24E7) und Thermobeacon laufen über
  den ESP **„Leffi Shunt“** als Bluetooth-Proxy im WLAN → für den Umzug unkritisch.
- **ESPHome-Geräte:** Leffi Shunt, Leffi Display Esstisch (CYD), Leffi Display Bett, Tablet (Kiosk Satellite).
- **Zigbee:** ZHA am Pi-Stick. HA-Pocket nutzt Zigbee2MQTT → Geräte werden neu angelernt,
  Entitäten bekommen neue Namen.
- **Zendure:** lokal über MQTT, Broker = Mosquitto-Add-on am Pi (192.168.0.166:1883),
  Benutzer `zendure_local` (legt die Integration am Pi selbst im Add-on an), `mqttlocal: true`.
- **Sonstiges:** MQTT-Integration, Google Generative AI, Anthropic (Claude), Nabu Casa (cloud),
  Shelly Plus Uni, Android-TV-Stick (.210), Template-/Helfer-Sensoren (Akku, HVO, Wasser, SD-Karte).
- **Fernzugriff:** VPS per Tailscale (VPS im Tunnel 100.64.0.1); Backups zusätzlich NFS auf VPS + Nabu Casa.

## Tablet

- Lenovo TB-X606F, Hochformat, feste IP **192.168.0.65**. Läuft heute mit Kiosk Satellite
  (Dashboard „Leffi Pixel“ + „Hey Jarvis“). Verliert gelegentlich das WLAN.
- Android 9/10 → **kein WLAN-Debugging-Menü**. Weg: per USB `adb tcpip 5555`, danach
  `adb connect 192.168.0.65:5555`. Nach jedem Tablet-Neustart einmal Kabel nötig.

## Ablauf

### Schritt 1 – Tablet anbinden (Kabel steckt am Surface)
- [ ] `adb devices` → Nutzer tippt auf dem Tablet „USB-Debugging erlauben“.
- [ ] Android-Version, freier Speicher, RAM notieren (Taugt das Tablet? Ziel ≥ 2 GB frei).
- [ ] `adb tcpip 5555` und `adb connect 192.168.0.65:5555` testen.

### Schritt 2 – HA-Pocket installieren (Kiosk Satellite bleibt vorerst!)
- [ ] Neueste APK installieren, App starten, Grundeinrichtung durchlaufen.
- [ ] Prüfen: HA läuft weiter bei Display aus, Akku-Schonmodus an.
- [ ] Kiosk Satellite **noch nicht** löschen – es macht bis zum Umzug Dashboard und „Hey Jarvis“.

### Schritt 3 – Backup vom Pi einspielen
- [ ] Nutzer erstellt am Pi ein frisches Backup und hält den Backup-Schlüssel bereit.
- [ ] Nur den Home-Assistant-Teil einspielen (Add-ons gibt es in HA-Pocket nicht).
      Das ist der erste echte Test des „Umzugs-Assistenten“ aus der ROADMAP.
- [ ] **Sofort danach:** alle Automationen auf dem Tablet ausschalten (sonst schalten Pi und
      Tablet doppelt, z. B. Dieselheizung/Therme).
- [ ] **Nicht** bei Nabu Casa anmelden (ein Konto = ein HA). Cloud-Integration aus lassen.
- [ ] ZHA-Eintrag deaktivieren (läuft hier nicht). ESPHome-Geräte: vorerst deaktiviert lassen,
      damit sie nicht zwischen Pi und Tablet hin- und herspringen.
- [ ] Prüfen, welche Integrationen rot sind; Zusatz-Integrationen (s. o.) zum Laufen bringen.

### Schritt 4 – MCP und Fernzugriff
- [ ] ha_mcp_tools prüfen/einrichten (kommt mit dem Backup mit).
- [ ] Tailscale-App aufs Tablet, Nutzer meldet sich einmal an.
- [ ] Neue Leffi-MCP-Adresse über Tailscale testen → danach geht es auch ohne Kabel weiter.

### Schritt 5 – Mosquitto fürs Netzwerk öffnen (Code-Änderung in HA-Pocket)
- [ ] `Zigbee.kt`: heute `listener 1883 127.0.0.1` + `allow_anonymous true`.
      Neu: Einstellung „MQTT im Netzwerk erlauben“ → `listener 1883 0.0.0.0`,
      `allow_anonymous false`, Passwortdatei. Z2M bekommt eigenen Benutzer.
- [ ] Benutzer `zendure_local` anlegen (am Pi macht das die Integration selbst im Add-on –
      hier von Hand).
- [ ] Test vom Surface: Verbindung zu 192.168.0.65:1883 mit Benutzer/Passwort.

### Schritt 6 – Umzugstag (Nutzer ist dabei)
1. Frisches Backup vom Pi, Pi danach herunterfahren (aber eingebaut lassen = Rückweg).
2. Zendure-Integration: MQTT-Server 192.168.0.166 → 192.168.0.65. Prüfen, ob der Akku die
   neue Adresse übernimmt (sonst einmal neu koppeln).
3. ESPHome-Geräte auf dem Tablet aktivieren.
4. Zigbee-ESP (eigener ESP32-C6, **getrennt vom Shunt**) per Bluetooth koppeln, Geräte in Z2M
   neu anlernen – zuerst Therme-Thermometer und COB Licht Esstisch (Pi-/Tablet-Wächter).
   Nutzer muss dafür die Geräte resetten.
5. Automationen, Skripte, Dashboards auf die neuen Zigbee-Namen umstellen
   (alles mit `zha_event`/Geräte-Triggern suchen), dann Automationen wieder einschalten.
6. Abschalt-Wächter („3 Geräte offline → runterfahren“) aufs Tablet anpassen.
7. Kiosk Satellite runter, HA-Pocket-Kiosk mit „Leffi Pixel“ als Start.
   „Hey Jarvis“ muss dann aus HA-Pocket oder vom CYD am Esstisch kommen – vorher klären.
8. Nabu Casa auf dem Tablet anmelden (solange das Abo noch läuft), Backups: VPS (NFS) + Nabu Casa.
9. Leffi-CLAUDE.md aktualisieren.

### Schritt 7 – Parallelbetrieb und Abschluss
- [ ] 1–2 Wochen: Pi aus, aber eingebaut als Rückweg.
- [ ] Danach Pi raus.

## Notfall-Handy für den Urlaub
- Billiges ZTE-Handy mit HA-Pocket als Ersatz mitnehmen.
- Regelmäßig das aktuelle Tablet-Backup darauf einspielen (am besten automatisch über den VPS).
- Im Notfall: Tablet aus, Handy übernimmt; Zigbee-ESP per Bluetooth ans Handy koppeln.
- Vorher einmal durchspielen, bevor es in den Urlaub geht.

## Offene Fragen
- Reicht das Lenovo (RAM/Speicher) für HA + Z2M + Mosquitto?
- Klappt das Einspielen eines HA-OS-Backups in HA-Pocket?
- Übernimmt der Zendure-Akku die neue Broker-Adresse ohne neu koppeln?
- Wo läuft künftig der ESPHome Builder (VPS oder Zuhause-HA)?
- WLAN-Abbrüche am Tablet: Ursache finden, bevor HA dort läuft.
