# HA-Pocket – technische Notizen für die Entwicklung (mit Claude)

## ⚠️ PRIO 1+: Abwärtskompatibel zur geflashten C6-Firmware (Nutzer, 10.12.2026)
Im Leffi ist der ESP32-C6 fest verbaut – neu flashen heißt aufwendiger Ausbau. **Jede Änderung an App, Firmware oder
Bluetooth-Protokoll muss mit der Firmware funktionieren, die schon auf den C6 liegt.** Neue Firmware-Funktionen nur
zusätzlich (alte Befehle/Pakete unverändert lassen), die App muss eine alte Firmware erkennen und ohne die neue Funktion
weiterlaufen. Nie etwas bauen, das ein Nachflashen erzwingt.

## Projekt
Home Assistant (der Server, nicht die Companion-App) als eigene Android-App.
Siehe README.md für den Aufbau. Kurz:
- App bringt Termux-proot mit (`scripts/fetch-proot.sh` → `app/src/main/jniLibs/arm64-v8a/lib*.so`).
- Beim ersten Start lädt `ImageInstaller.kt` das offizielle HA-Image (ghcr.io, arm64, zstd-Schichten,
  ca. 660 MB) und entpackt es nach `files/rootfs`.
- `HaService.kt` startet per proot `python3 -m homeassistant --config /config` als Vordergrund-Dienst
  (Wake-/WLAN-/Multicast-Lock, Akku-Ausnahme, Autostart, Neustart bei Absturz).
- Oberfläche: WebView auf http://127.0.0.1:8123.
- `targetSdk 28` ist Absicht (proot braucht Ausführen aus dem App-Speicher).

## Bauen
- GitHub Actions baut bei jedem Push und legt die APK in Release **„aktuell“** (`HA-Pocket.apk`).
- Lokal: `./scripts/fetch-proot.sh` (braucht patchelf, dpkg-deb), dann `gradle assembleDebug`
  (Gradle 8.14, JDK 17+, Android SDK 35). Signiert im CI mit dem Schlüssel aus den GitHub-Secrets, lokal mit dem Debug-Schlüssel.

## Testgerät
- Motorola **moto g05**, Android 15, arm64. WLAN-Debugging ist aktiviert.
- Laptop: **Surface Laptop 7 (Windows on ARM)**. Arbeitsordner:
  der Ordner über dem Repo (dort liegen `platform-tools\adb.exe` von Google,
  `HA-Pocket.apk` und zwei Hilfs-.bat-Dateien aus dem ersten Versuch).
- **Geräte unterscheiden (11.12.2026):** Das **Lenovo im Leffi** ist das Produktivgerät (fest verbauter C6, Entitäten
  `mr_lefferson_*`) – **muss weiterlaufen, nichts daran ändern ohne ausdrückliches OK**. Das **Redmi Pad 2** ist ein
  Testgerät mit eigenem Zigbee-Netz. Vor jedem Test klären, welches Gerät gemeint ist (z. B. Akkustand per adb vs. HA).
- Zweiter Arbeitsplatz: **Mac** (adb aus Googles platform-tools, kein Homebrew/gh).

## Stand (25.11.2026)
- **Läuft auf dem moto g05**: Einrichtung (22 Schichten, 659 MB) ca. 6 Min., HA 2026.11.3 startet,
  Onboarding unter http://<Handy-IP>:8123 erreichbar. Python braucht ca. 390 MB RAM.
- Gekoppelt: `adb pair` lief mit dem Kopplungs-Port; der „protocol fault“ kam, weil 38497 der
  *Verbinden*-Port war. Nach dem Koppeln verbindet adb per mDNS automatisch.
- Harmlos im Log: `/proc/net/psched` und `aiodhcpwatcher` „Permission denied“ (ohne Root normal).
- Behoben: falsche Reparaturmeldung `docker_host_network` – HA prüft `/proc/sys/net/ipv4/ip_forward`,
  jetzt als Ersatzdatei in `Proot.kt`. Auf dem Gerät bestätigt.
- Auf dem Gerät bestätigt: Autostart beim Öffnen der App, sauberes Stoppen (SIGTERM an Python,
  5–8 s), Status „Home Assistant läuft“ (HTTP-Abfrage), Aufräumen übrig gebliebener HA-Instanzen.
- **Offen:** „Neu starten“ aus der HA-Oberfläche (Exit-Code 100) und Backups sind ungetestet.
  Die psched-Ersatzdatei wirkt nicht (`/proc/net` ist ein Symlink auf `/proc/self/net`).
- Lokal: Git ist installiert, Repo liegt in `Claude HA Pocket\repo`. adb-Verbinden-Port wechselt
  nach jedem Neustart des WLAN-Debuggings; `adb mdns services` zeigt den aktuellen.
- Vom moto entfernt (nur Nutzer 0, rückholbar): Liste in `logs\entfernte-apps.txt` im Arbeitsordner.
- Achtung: Andere Claude-Sitzungen pushen parallel (ROADMAP.md, VEROEFFENTLICHEN.md) – vor dem
  Push `git pull --rebase`.

## Stand Abend 25.11.2026
- **ZTE Blade A7 (Android 8.1, Kernel 3.18, 3 GB):** HA läuft. Nötig war `PROOT_NO_SECCOMP=1`
  (setzt `Proot.hostEnv()` automatisch bei Kernel < 4.8). Kein WLAN-Kopplungscode unter Android 8:
  einmal per Kabel `adb tcpip 5555`, dann `adb connect IP:5555` (bis zum Neustart des Handys).
  Das ZTE versorgt am USB keinen ESP (OTG ungeklärt, Gerät war danach aus).
- **ESP-Flasher (`EspFlasher.kt`, Knopf „ESP“):** am moto g05 mit echtem ESP32-C6 getestet,
  Factory-Image tostmann/esp-coordinator v1.5.80 ab 0x0, ca. 12 s, MD5-Prüfung bestanden.
- **Zigbee (`Zigbee.kt`, `EspBridge.kt`):** am moto getestet. `apk add mosquitto zigbee2mqtt`
  (Alpine 3.24: Z2M 2.11.0, Node 24), Konfiguration unter `/config/mosquitto` und
  `/config/zigbee2mqtt`. Brücke USB-CDC ↔ `tcp://127.0.0.1:6638`, Z2M mit `adapter: zboss` erkennt
  den Koordinator. Z2M-Oberfläche auf Port 8080, Mosquitto nur auf 127.0.0.1:1883.
  Eingeschaltet über `files/zigbee-enabled` (setzt der Flasher nach Erfolg).
- **Offen bei Zigbee:** noch kein Zigbee-Gerät angelernt; MQTT-Integration in HA muss der Nutzer
  in der Oberfläche hinzufügen (Broker 127.0.0.1:1883); USB-Zugriff nach Handy-Neustart ungetestet;
  Z2M-Oberfläche hat kein Passwort; Z2M schreibt sehr viel ins Protokoll (log_level senken).
- Prozesse, die per `adb shell run-as` gestartet wurden, kann die App nicht beenden – nach
  Handtests selbst aufräumen.
- Bau-Status/APK per GitHub-API holen (Token aus `git credential fill`), CI braucht ca. 4 Min.

## Bluetooth-Stand (25.11.2026, spät)
- **Funkstrecke steht:** Eigene Firmware in `firmware/` (Kopie von tostmann/esp-coordinator +
  `main/ble_link.cpp`, NimBLE, Nordic UART Service, Koexistenz an). CI baut sie mit
  `espressif/idf:release-v5.5` und legt `zigbee-c6-factory.bin` als Asset in die App.
- App: `BleLink.kt` verbindet direkt mit Grund-MAC + 2 (am moto bestätigt), `EspBridge` nutzt
  Bluetooth, sobald `files/zigbee-ble.txt` existiert (`files/zigbee-usb` erzwingt USB).
- Am moto g05 getestet: Verbindung (MTU 247), Z2M startet über Bluetooth, Koordinator erkannt.
- **Schlüssel + Verschlüsselung stehen** (am moto bestätigt): 32-Byte-Schlüssel in
  `files/zigbee-key.bin`, beim Flashen nach `hap_key` (0x200000) geschrieben; Anmeldung per
  HMAC-SHA256, Daten AES-256-GCM. Protokoll: Kopf von `firmware/main/ble_link.cpp`.
  Ohne Schlüssel schaltet die Firmware Bluetooth nicht ein.
- Einmal brach der Flash mit „Keine Antwort auf Befehl 0x02“ ab (FLASH_BEGIN); nach Ab- und
  Anstecken lief er durch. Ursache offen – bei Wiederholung dort suchen.
- **26.11. behoben – „Zigbee hängt“:** Ab der 2. Bluetooth-Sitzung nach einem ESP-Start schlug das
  Entschlüsseln still fehl (`mbedtls_gcm_setkey` auf alten Kontext). Jetzt `gcm_free/init` je
  Sitzung. Am moto getestet: Z2M-Neustart (SIGTERM und SIGKILL) bei laufendem C6 → startet.
- Neustart-Befehl über Bluetooth (Typ 0x05 „RST“) funktioniert; die App schickt ihn nur nach
  einem gescheiterten Z2M-Start (Mittelweg, mit dem Nutzer abgestimmt). Danach wartet sie, bis
  der C6 wieder erreichbar ist (typisch 1–2 s).
- Diagnose: Bei jeder Verbindung steht im Protokoll „ESP-Start Nr. X, Grund: …, läuft seit … s“
  (Startzähler im RTC-Speicher, setzt sich bei Stromausfall auf 1).
- Bei Neuinstallation der App vorher auch `files/logs` sichern – das Protokoll vom Hänger am
  25.11. ging so verloren.
- **Offen:** Zigbee-Gerät anlernen, Dauertest der geteilten Funkzeit, C6 an eigener Stromquelle
  statt am Handy.
- Android 12+: `BLUETOOTH_CONNECT` ist auch bei targetSdk 28 eine Laufzeit-Erlaubnis.
- Z2M merkt einen Abriss zum ESP nicht selbst → `Zigbee.restartZ2m()`.

## Als Nächstes: Pocket-Zigbee (siehe ROADMAP.md, Punkt 1 + 2)
Punkt 2 (Flasher) und der USB-Weg von Punkt 1 stehen. Offen ist die Bluetooth-Firmware samt Schlüssel.
- Nutzer hat drei **ESP32-C6** (bestellt/angekommen) und will den **ersten gleich vom moto g05 aus
  flashen** – per USB-C, ohne Knöpfe, mit Flasher in der App.
- Grundsatz: **Bluetooth statt WLAN** zwischen C6 und Handy (kein Router als Ausfallgrund).
- Beim Flashen geheimen Schlüssel mitschreiben → C6 verbindet sich danach automatisch per BLE
  nur mit diesem Gerät.
- **Nie eFuses brennen** (Secure Boot, Flash-Verschlüsselung).

## Nächste Schritte
1. adb mit dem Handy koppeln und verbinden (`adb pair IP:PORT CODE`, dann `adb connect IP:PORT` –
   der Verbinden-Port ist ein anderer als der Kopplungs-Port).
2. `adb install -r HA-Pocket.apk` (oder neueste aus Release „aktuell“), App starten.
3. Live mitlesen: `adb logcat -s HAPocket` und
   `adb shell run-as de.drsilv.hapocket cat files/logs/hapocket.log`.
4. In die Linux-Umgebung: `adb shell run-as de.drsilv.hapocket files/bin/ha-shell` (existiert erst
   nach der Einrichtung).
5. Fehler beheben, committen, pushen → neue APK → erneut testen.

## Erwartete Stolpersteine
- Entpacken der Schichten (Symlinks, harte Links, Whiteouts) in `ImageInstaller.kt`.
- proot unter Android 15 (Loader-Pfad, `/proc`-Sperren, seccomp).
- HA-Netzwerkfunktionen (`/proc/net` gesperrt, ifaddr/psutil).
- Speicherplatz: ca. 3 GB frei nötig.

## Stand 26.11. abends – Funk-/Laufzeit-Messungen (hier morgen weitermachen)
Aufbau: moto g05, C6 per USB-C am moto nur für Strom, Daten per Bluetooth. Zwei Geräte:
USB-Schalter `0x…d787`, Präsenzmelder `0x…8921` (Tuya ZY-M100-S_2,
~1 Meldung/s). Test: 20× Schalten mit 1 s Pause, Bestätigung über MQTT (Skript stress.py im
Scratchpad, nicht im Repo).

| BLE-Intervall | bestätigt | Antwort Mittel | Bemerkung |
|---|---|---|---|
| 30–50 ms, nur Schalter (25.11.) | 50/50 | ~0,1 s | ohne Präsenzmelder |
| 30–50 ms, mit Melder, Schalter weit weg (LQI 35) | 14/20 | 3,0 s | |
| 30–50 ms, mit Melder, nah (LQI 100–140) | 11/20 | 2,3 s | Entfernung war nicht die Ursache |
| 100–150 ms + Koex-Vorrang Zigbee | – | – | **kein BLE-Verbindungsaufbau mehr** → Vorrang entfernt |
| 100–150 ms | 11/20 | 4,2 s | schlechter → Verdacht: BLE-Laufzeit (Z2M arbeitet Schritt für Schritt) |
| **7,5–15 ms** | ? | ? | **gebaut (c9aa19f), App auf dem moto, C6 noch NICHT geflasht** |

Nächster Schritt: C6 flashen („ESP“ → „Flashen“), Test wiederholen. Schneller → BLE-Strecke ist
der Engpass (Ansatz: mehrere Pakete je Termin, Puffer). Langsamer → geteiltes Funkteil.
Achtung: App fordert gerade CONNECTION_PRIORITY_HIGH an, Firmware auf dem C6 ist noch die mit
100–150 ms.

Offene Fehler aus heute:
- **USB-Betrieb antwortet mit der BLE-Firmware nicht** (`files/zigbee-usb`): Z2M bekommt keine
  einzige Antwort. Mit Original-Firmware lief USB. Ursache unbekannt (zweitrangig laut Nutzer).
- Falsches „ESP wurde abgezogen“ im USB-Betrieb → Neustart-Schleife: behoben (0471244), ungetestet.

## 27.11. – Ursache des trägen Schaltens: WLAN auf dem Zigbee-Kanal
- **Befund:** Zigbee lief auf Kanal 11 (2405 MHz). Am Standort mit Netz A
  senden mindestens zehn WLANs auf Kanal 1 (2401–2423 MHz), eines mit −45 dBm. Am 25.11. (anderes
  Netz) lief derselbe Schalter mit ~100 ms.
- **Abhilfe:** `advanced.channel: 25` in Zigbee2MQTT. Danach, nur Schalter: 20/20 und 50/50
  bestätigt, 90 % unter 150–210 ms (vorher 7–14 von 20, Mittel 2–3 s). Mit Präsenzmelder
  (60 Meldungen/min) genauso: 20/20 und 50/50, 90 % unter 300 ms, keine Abrisse, keine
  Sendeaufträge ohne Rückmeldung. Offen: einzelne Ausreißer von 6–7 s (2 von 20, 2 von 50).
- Kanalwechsel = Netz wird neu angelegt, **alle Geräte neu anlernen** (Sicherung: `*.kanal11`).
  Erster Start danach scheiterte (NCP_RESET options=2, Antwort kam über BLE nicht in 10 s), zweiter
  ging. Direkt danach meldete Z2M kurz Kanal 255/PAN 65535, nach Neustart Kanal 25.
- **Sackgassen (nicht wiederholen):** Entfernung, Umweg über den Melder, Netzteil des Schalters,
  BLE-Intervall, BLE-Schreibdauer der App. Die Messreihe „je länger das BLE-Intervall, desto
  schlechter“ war Zufall bei gestörtem Kanal.
- **Trotzdem richtig und geblieben:** APS-ACK nur auf Wunsch des Hosts (ein nicht quittierendes
  Gerät blockierte sonst alle), GCM-Kontext je Sitzung, RST/STA-Steuerbefehle, Messung im C6
  („Zigbee-Messung“ alle 30 s im Protokoll), Koexistenz txrx MIDDLE / txrx_at HIGH,
  BLE-Takt per `files/ble-prio` (Standard balanced = 40 ms).
- **Lehre:** erst messen, dann drehen. Bei Funkproblemen zuerst `cmd wifi list-scan-results`
  am Handy und den Zigbee-Kanal prüfen.

## 27.11. – HA-Pocket-Erweiterung (erste Stufe steht)
- App: `LocalApi.kt` (127.0.0.1:8765, Token in `/config/.hapocket_token`), `IntegrationInstaller`
  legt `assets/hapocket/` bei jedem Start nach `/config/custom_components/hapocket`.
- **Entdeckung per mDNS funktioniert** am moto g05: App kündigt `_hapocket._tcp` an (NsdManager),
  HA im proot sieht es, Kachel „Entdeckt“ erscheint, Eintrag hat `source: zeroconf`.
- Am Gerät bestätigt: 7 Einträge (Update „Home Assistant“, Akku, Akku-Temperatur, Lädt,
  Zigbee-Funkstick, Knöpfe „Nach Updates suchen“ / „Zigbee2MQTT neu starten“), Schnittstelle
  lehnt ohne Token ab.
- Update-Ablauf mit gleicher Version durchgespielt (36 s, /config und Zigbee-Geräte bleiben).
- **Ungetestet:** Update mit wirklich neuer Version (Download + apk neu), weil gerade
  keine neuere HA-Version vorliegt; Knopf „Zigbee2MQTT neu starten“.
- Offen aus dem Zettel: Backup vor dem Update, Speicherort außerhalb des Handys, Knopf „Backup jetzt“.

## 27.11. – Backups
- HA-eigenes Backup läuft in HA-Pocket (Einstellungen → System → Backups), verschlüsselt,
  ~2,6 MB, liegt in `/config/backups`.
- **Empfehlung für Nutzer: OneDrive als Cloud-Speicherort.** HA bringt die Zugangsdaten mit, nur
  anmelden und erlauben – am moto bestätigt. Google Drive verlangt eigene OAuth-Zugangsdaten aus
  der Google Cloud Console → für normale Nutzer zu umständlich (Nutzer-Urteil), nicht empfehlen.
- **Fehler:** Anmelde-Fenster (OAuth-Popup) in der App-Ansicht (WebView) lässt sich nicht
  schließen. Umgehung: HA im Browser öffnen (`http://<IP>:8123`). Fix: WebView muss
  `onCreateWindow`/`onCloseWindow` behandeln oder Anmeldungen an den Browser abgeben.
- Bluetooth-Schlüssel (`files/zigbee-key.bin`) ist nicht im HA-Backup → nach Umzug C6 neu flashen,
  oder Schlüssel künftig mit sichern.

## 27.11. – Redmi Pad 2 (Android 16, HyperOS 3, MT8781, 4 GB RAM)
- Läuft: Einrichtung 3,5 min, HA nach 33 s oben, Python ~240 MB. App 0.1.47 (targetSdk 28)
  wird von Android 16 noch installiert.
- **Xiaomi-Hürden** (für die Anleitung):
  1. adb-Installation: Entwickleroptionen → „Über USB installieren“ (Xiaomi-Konto nötig), sonst
     `INSTALL_FAILED_USER_RESTRICTED`.
  2. Autostart: `am start -n com.miui.securitycenter/com.miui.permcenter.autostart.AutoStartManagementActivity`
     → HA-Pocket einschalten.
  3. Akku: `am start -n com.miui.securitycenter/com.miui.appmanager.ApplicationsDetailsActivity --es package_name de.drsilv.hapocket`
     → „Ein/Aus“ → „Keine Beschränkungen“. (`com.miui.powerkeeper/.ui.HiddenAppsConfigActivity`
     gibt es unter HyperOS 3 nicht mehr.)
- Die App könnte die beiden Xiaomi-Seiten selbst öffnen (Knopf „Akku“ erweitern), wenn
  `Build.MANUFACTURER == Xiaomi`.
- adb: `adb-<Kennung>._adb-tls-connect._tcp`.

## 27.11. abends – Logo, Willkommensbildschirm, Pad im Dauerbetrieb
- **Logo:** Entwurf „M“ (Tablet schräg an der Wand, HA-Blau #18BCF2), `design/logo.svg`; Entwürfe
  der Runden 1–5 in `design/`. App-Symbol adaptiv + einfarbig, Statusleisten-Symbol eigen.
  HA-Erweiterung: CI rendert `brand/icon.png` (256) und `icon@2x.png` (512) mit rsvg-convert
  (lokale Brand-Bilder gehen ab HA 2026.3). Auf dem Pad liegen die Dateien; ob HA sie anzeigt,
  hat der Nutzer noch nicht bestätigt.
- **Willkommensbildschirm:** `assets/onboarding/index.html` + `OnboardingActivity` (JS-Brücke
  `Pocket`): drei Comic-Seiten, DE/EN, „Nicht mehr anzeigen“, Knopf „Hilfe“. Vom Nutzer auf dem
  Pad abgenommen („sexy“).
- **Xiaomi:** „Über USB installieren“ schaltet sich wieder aus → adb install scheitert mit
  USER_RESTRICTED. Umgehung: APK nach `/sdcard/Download` schieben, Medien-Scan auslösen,
  Installer per `am start -a VIEW -d content://media/external/file/<id>` öffnen.
- **Pad, Display aus, 30 min auf Akku:** HA 15/15 erreichbar, Tiefschlaf (Doze IDLE), Akku 71→71 %.
  Anlernen eines Zigbee-Geräts im Tiefschlaf klappt. Pad-Zigbee auf Kanal 25, USB-Schalter jetzt
  im Pad-Netz (fehlt im moto-Netz). Nachttest am Netzteil steht aus.
- **Nächste Schritte (vom Nutzer gewünscht, „alles machen“):** Wandpanel (Vollbild ohne
  Statusleiste mit Eckknopf, Display an/aus + Helligkeit aus HA), Erweiterung (WLAN/Speicher/
  Laufzeit-Sensoren, „Backup jetzt“, Reparatur-Hinweise), Kamera-Bewegung als Versuch,
  Akku-Schutz-Vorlage, Anmelde-Popups in der App-Ansicht.

## 27.11. spät – App-Update, Panel, Sensor
- **App-Selbstupdate** (`AppUpdater.kt`): CI legt `version.json` (Nummer, SHA-256) ins Release
  „aktuell“; App prüft Prüfsumme + Signatur, Installation per PackageInstaller (Antippen nötig).
  HA-Eintrag „HA-Pocket App“ (`POST /app/update`). Solange das Repo privat ist: „Update-Server
  nicht erreichbar“ – am Pad bestätigt.
- **Play Protect** will bei jeder Installation/jedem Update einmal scannen (29.11., Nutzer); früher einmal
  „schädliche App“ gemeldet (ließ sich trotzdem
  installieren). Verdacht: neue Erlaubnis REQUEST_INSTALL_PACKAGES + targetSdk 28 + nachgeladene
  Programme. Vor Veröffentlichung klären (Testbau ohne Erlaubnis, Einspruch, Entwickler-Anmeldung).
- **Panel:** Knopf zum Verlassen rechts unten. HA-Seitenleiste/Kopfzeile per eingeschleustem CSS
  weg (`PANEL_JS` in MainActivity). HA 2026.11: Startseite ist `ha-panel-home` → `hui-root`;
  Seitenleiste `.sidebar-shell`, Platz über `.app-content{padding-inline-start}` im ha-drawer.
  Diagnose: `adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>`, dann CDP.
- **HOBEIAN ZG-204ZV** (Batterie-Präsenzmelder): 3 Meldungen/min (Tuya ZY-M100: 60) – unkritisch.
- ESP 5 m entfernt hinter Ziegelmauer: Bluetooth stabil, keine Abrisse.
- **Nachttest Pad am Netzteil (27.11. 23:50 – 28.11. 07:28) bestanden:** keine Neustarts, keine
  Lücke in den 30-s-Zigbee-Messungen, kein BLE-Abriss, 0 verworfene Pakete, Paketlaufzeit max 179 ms.
  Akku 64→80 % (lädt bei Xiaomi offenbar nur bis 80 %, gut für Dauerbetrieb), Temperatur 19–25 °C.
  Einziger Fehler: stündlich `dhcp`/aiodiscover „Socket not connected“ (netlink ohne Root, harmlos).
- **Schreibzähler** (`WriteMeter.kt`, 28.11.): summiert jede Minute `write_bytes` aus `/proc/<pid>/io`
  aller App-Prozesse, HA-Sensoren „Heute geschrieben“, „Geschrieben pro Tag“ (ab 6 h), „Insgesamt
  geschrieben“, „Freier Speicher“ (Diagnose). Am Pad bestätigt (0.1.62). Grobwert aus der Nacht:
  ~70 MB in 8 h. Nach einem vollen Tag auswerten.
- **Neustart aus der HA-Oberfläche** (Exit-Code 100) am Pad bestätigt: HA nach ~20 s wieder oben.
- **HACS gibt es nicht mehr extra:** HA 2026.11 hat den „Marketplace“ eingebaut (Seite
  `/marketplace`, ~7500 Repositorys, ohne GitHub-Anmeldung), läuft in HA-Pocket. Ein von Hand
  gelegtes `custom_components/hacs` löscht HA beim Start absichtlich (`marketplace/migration.py`)
  und übernimmt dessen Einstellungen – kein Fehler von uns. Nutzern also nicht HACS empfehlen.
- **Marketplace am Pad getestet (Alarmo 1.10.20):** Installieren → sofort eingerichtet, ohne
  Neustart; übersteht danach den Neustart aus der Oberfläche. Zustimmung zu den Risiken setzt der
  Nutzer einmalig selbst.
- **GitHub-Auftritt (28.11.):** `README.md` (deutsch) + `README.en.md`, Anleitung `docs/ANLEITUNG.md` /
  `docs/GUIDE.en.md`, `docs/ENTWICKLUNG.md`, Texte für About/Topics/Release/Forum in
  `docs/GITHUB-TEXTE.md`. Bilder im Comic-Stil der Hilfe-Seiten in `docs/img/` (SVG, von Hand).
  Nutzerwunsch: **ESP32-C6 + Flashen aus der App groß bewerben** (eines der zwei Haupt-Features).
- **Anmeldefenster (OAuth-Popup):** `MainActivity.openPopup()` – zweites WebView-Fenster mit
  „Schließen“, schließt sich bei `window.close`. Vom Nutzer am Pad bestätigt (0.1.72): Fenster geht zu.

## 28.11.2026 – öffentlich
- Repo ist **öffentlich** (github.com/DrSilv/HA-Pocket), neu angelegt mit frischem Verlauf. Der alte
  Verlauf liegt in einem privaten Archiv. **Hier nie private Angaben eintragen** (IPs, WLAN-Namen,
  Gerätekennungen, Namen) – auch nicht in Commit-Texten.
- Versionszählung: Bau-Nummer + 100 (`app/build.gradle.kts` und `version.json` im Workflow),
  erste öffentliche Version 0.1.103. Früher verteilte Versionen gingen bis 0.1.72.
- App-Update gegen das öffentliche Release bestätigt: App 0.1.72 meldet „Update verfügbar → 0.1.103“.
  Offen: Installation über den Dialog in der App am Gerät durchspielen.
- Offen vor der großen Vorstellung: Play-Protect-Warnung, echte Screenshots, Issue-Vorlagen,
  Social-Preview-Bild, Rückmeldungen von Testern (Aufruf steht im README).
- **GitHub-Speicher (29.11.):** Bau-Dateien (Artefakte) privater Repos zählen gegen 500 MB freien
  Speicher, stundenweise abgerechnet – das hat das Guthaben aufgebraucht. Deshalb: keine
  `upload-artifact`-Ablage mehr (APK liegt im Release), Aufbewahrung in den Repo-Einstellungen auf
  3 Tage. Gebaut wird nur noch bei Code-Änderungen (`paths-ignore` für Texte/Bilder), das Release
  „aktuell“ nur vom Zweig `main`.

## 02.12.2026 – App-Update auf Android 10, Zigbee-Kanal
- **App-Update scheiterte auf Android 10** mit „Signatur passt nicht“: `getPackageArchiveInfo` liest
  vor Android 13 bei reinen v2/v3-signierten APKs keine Signatur aus. Jetzt: unlesbar → Android
  prüft beim Installieren (0.1.112). Geräte mit älterer Version brauchen einmal ein Update von Hand.
- version.json wird mit wechselnder Zahl + no-cache abgeholt (GitHub lieferte minutenlang die alte).
- Neue Zigbee-Netze starten auf Kanal 25 (0.1.110). Nach der Netzbildung scheitert der 1. Z2M-Start,
  danach meldet Z2M kurz Kanal 255 – nach einem weiteren Neustart stimmt es.
- `UV_LINK_MODE=copy` (0.1.109): uv legte sonst harte Links an, die unter proot zu toten Links wurden.

## 03.12.2026 – MQTT im Netzwerk, stilles Update
- **MQTT im Netzwerk** (`Zigbee.kt`, langer Druck auf „Zigbee“): Marker `files/mqtt-lan` →
  `/config/mosquitto/hapocket-lan.conf` (wird erzeugt, nicht von Hand ändern): 127.0.0.1 ohne
  Passwort, je WLAN-Adresse ein Listener mit `listener_allow_anonymous false`, Benutzer in
  `/config/mosquitto/passwd` (mosquitto_passwd, Rechte 600). Ein Wächter gleicht alle 30 s ab
  (WLAN kommt später / neue Adresse) und startet Mosquitto dann neu. Wildcard 0.0.0.0 geht nicht
  neben 127.0.0.1 auf demselben Port; `per_listener_settings` ist in Mosquitto 2.1 veraltet.
  Auf Android 10 getestet: lokal anonym ok, WLAN-Adresse nur mit Passwort.
- **Core-Update mit wirklich neuer Version bestätigt** (2026.11.3 → 2026.12.0, Android 10, ~14 min):
  Image neu geladen, Mosquitto/Zigbee2MQTT neu installiert, Zusatz-Integrationen holten ihre Pakete
  von selbst nach (ohne tote Links), Einstellungen und Zigbee-Netz blieben.
- App-Update 0.1.112 → 0.1.113 → 0.1.114 auf Android 10 bestätigt (angestoßen über `POST /app/update`,
  Nutzer tippt „Installieren“), HA startete danach von selbst. Antippen bleibt überall nötig.

## 04.12.2026 – MQTT im Netzwerk: Listener nach WLAN-Abriss
- **Fehler:** Nach einem kurzen WLAN-Abriss (13 s) lauschte Mosquitto nur noch auf 127.0.0.1 –
  Android schließt Sockets, deren Adresse verschwindet, auch lauschende; Mosquitto merkt es nicht.
  Die Einstellungsdatei war unverändert, der Abgleich schlug also nicht an.
- **Abhilfe (0.1.115):** Der Wächter verbindet sich alle 2 min probeweise mit jeder WLAN-Adresse auf
  Port 1883 und startet Mosquitto neu, wenn das scheitert. Nachgestellt mit `svc wifi disable/enable`:
  Zugang nach knapp 1 min wieder da. Von einem zweiten Gerät im WLAN getestet: ohne Passwort und mit
  falschem Passwort abgelehnt (CONNACK 5), mit Benutzer angenommen.
- ZTE (Android 8.1) hatte noch 0.1.14 mit altem Schlüssel → nur Deinstallieren + Neuinstallation.
  Beim Sperren des Displays trennt das ZTE kurz USB – adb über WLAN nehmen.
- **Zweitgerät als Reserve getestet (04.12.):** Schlüssel (`files/zigbee-key.bin`), `files/zigbee-ble.txt`
  und `/config/zigbee2mqtt` auf ein zweites Gerät kopiert (Android 8.1). Erstes Gerät gestoppt → das
  zweite verbindet sich mit demselben C6, Z2M meldet „started (resumed)“, das Netz bleibt. Zurück
  genauso. Nie beide gleichzeitig laufen lassen (der C6 nimmt eine Verbindung).

## 04.12.2026 abends – Standby im Panel-Modus (0.1.117)
- **Standby** (`Screen.kt`, `MainActivity`): schwarze Fläche über dem Panel bei Fensterhelligkeit 0.01,
  wahlweise stark gedimmte Uhr + Datum + bis zu 3 Infozeilen (wandert jede Minute gegen Einbrennen).
  Antippen weckt. Der Bildschirm bleibt dabei technisch an (`FLAG_KEEP_SCREEN_ON`), sonst käme keine
  Berührung an. Automatisch nach X Minuten ohne Berührung (`onUserInteraction`), nur im Panel-Modus.
- LocalApi: `POST /standby?on=`, `/standby/config?auto=&after=&style=clock|black`,
  `/standby/info?l1=&l2=&l3=`; Status: `standby`, `standby_auto`, `standby_after`, `standby_style`.
- Erweiterung 0.5.0: Schalter „Standby“ und „Standby automatisch“, Zahl „Standby nach“, Auswahl
  „Standby-Anzeige“; unter „Konfigurieren“ bis zu 3 Einträge für die Infozeilen (die Erweiterung
  schickt bei jeder Zustandsänderung „Name: Wert Einheit“ an die App). „Bildschirm an“ weckt auch.
- Geprüft: Einträge in HA da, Einstellungen und Infozeilen kommen in der App an.
  **Noch nicht am Gerät gesehen:** Standby-Bild, Aufwecken per Antippen, Helligkeit.
- Geplant danach: Weckwort (microWakeWord in der App, Sprach-Satellit über die Erweiterung).
- **Seite „HA-Pocket“ in der Seitenleiste (0.1.119, Erweiterung 0.6.0):** `assets/hapocket/frontend/panel.js`
  (ein Web-Baustein ohne nachzuladende HA-Bausteine), angemeldet über `panel_custom` + statischen Pfad
  `/hapocket_static`; nur für Administratoren. Darauf: Vorschau, Standby-Einstellungen (schalten die
  vorhandenen Einträge der Erweiterung), Datum an/aus und bis zu 3 Infos mit freier Beschriftung
  (ohne Beschriftung steht nur der Wert da). Gespeichert wird über die WebSocket-Befehle
  `hapocket/standby/get|set` in den Optionen des Eintrags (`standby_items`, `standby_date`); die
  Erweiterung lädt dabei nicht neu, sie hört nur neu hin und schickt die Zeilen an die App.
  Der Optionen-Dialog aus 0.5.0 ist wieder weg. Am Lenovo geprüft: Seite erscheint, lädt und speichert.
  Direkt nach dem Start von HA ist die Seite erst da, wenn die Erweiterung fertig geladen ist (~1 min).
- **Seite „HA-Pocket“ ausgebaut (0.1.120, Erweiterung 0.7.0):** drei Bereiche – Übersicht (Kacheln aus
  den Einträgen der Erweiterung, Updates mit „Installieren“, „Nach Updates suchen“), Display (Standby,
  Vorschau im Tablet-Rahmen, Infos, Bildschirm an/aus, Helligkeit), Zigbee & MQTT (Funkstick,
  Zigbee2MQTT neu starten, „MQTT im Netzwerk“ mit Adresse und Benutzern). MQTT läuft über neue
  LocalApi-Wege `/mqtt/lan?on=`, `/mqtt/user?name=&password=` bzw. `&delete=1` (Status: `mqtt_available`,
  `mqtt_lan`, `mqtt_users`, `mqtt_addresses`) und die WebSocket-Befehle `hapocket/mqtt/get|set|user`.
  Fehlertexte der App (409) kommen bis in die Seite. Löschen geht auch für alte Namen mit Leerzeichen.
  Vorab-Test ohne Bau: panel.js nach `/config/www` legen, im Browser per `import()` unter anderem
  Element-Namen laden und mit dem echten `hass` einhängen.
- **Akkuschutz (0.1.121, Erweiterung 0.8.0, `battery.py`):** Reiter „Akku“ auf der HA-Pocket-Seite. Gewählt
  wird ein Schalter (switch/light/input_boolean) am Ladegerät plus „Laden ab“/„Laden bis“. Die
  Erweiterung prüft nach jedem Statusabruf (30 s): Akku ≤ unten → an, ≥ oben → aus, dazwischen
  unverändert; Akkustand unbekannt oder App weg → an. Höchstens ein Schaltvorgang je 60 s. Passt das
  Laden 5 min lang nicht zur Steckdose, gibt es eine Warnung (Seite + Benachrichtigung in HA).
  Einstellungen in den Optionen des Eintrags (`battery_guard`), Befehle `hapocket/battery/get|set`.
  Am Lenovo mit einem Probe-Schalter geprüft: an bei „Laden ab“ über dem Akkustand, aus bei „Laden bis“
  darunter, zu enge Grenzen werden abgelehnt. **Nicht geprüft:** echte Steckdose am Ladegerät, die
  Warnung nach 5 min, Verhalten bei nicht erreichbarer Steckdose über längere Zeit.
- **Release-Text:** kommt bei jedem Bau aus `docs/NEUIGKEITEN.md` (`gh release create … --notes-file`).
  Bei neuen Funktionen dort nachtragen. Bilder im README (`docs/img/seite-*.jpg`, `page-*.jpg`) zeigen
  Beispieldaten: panel.js im Browser unter anderem Element-Namen laden und mit einem erfundenen
  `hass`-Objekt einhängen – keine echten Installationen fotografieren. `[skip ci]` im Commit-Text
  verhindert einen Bau, wenn nur Workflow/Doku geändert wurden.

## 05.12.2026 nachts – Weckwort, Schritt 1 (0.1.124)
- **Erkennung auf dem Gerät läuft** (`WakeWord.kt`): Mikrofon 16 kHz → `libmicrofrontend.so` (TensorFlow
  Lite Micro „micro frontend“ aus rhasspy/pymicro-features, per NDK/CMake gebaut, `app/src/main/cpp`) →
  microWakeWord-Modell von ESPHome (v2, TensorFlow Lite 2.16.1). Je 3 Merkmal-Rahmen ein Durchlauf,
  Schwelle und Fenster aus der Modell-JSON. `scripts/fetch-wakeword.sh` holt Quellen und Modelle
  (feste Stände). Am Lenovo (Android 10) bestätigt: „Weckwort erkannt: Hey Jarvis (100 %)“.
- Standardmäßig **aus**. Einschalten vorerst über LocalApi `POST /wakeword?on=1&model=…&source=…&gain=…`;
  Mikrofon-Erlaubnis fragt die App beim Öffnen (wenn eingeschaltet). Bei Erkennung: Protokoll,
  Bildschirm an, kurzer Ton. Jede Minute steht der Pegel und die höchste Übereinstimmung im Protokoll.
- **Wichtig – `jniLibs.keepDebugSymbols += "**/*.so"`:** Seit es einen nativen Baustein gibt, „strippt“
  der Bau sonst alle lib*.so, auch proot und seinen Lader → alles im Linux stürzt mit Code 139 ab
  (0.1.122 war so ~10 min online). Nie entfernen.
- **Offen (Schritt 2):** Sprach-Satellit über die Erweiterung (Ton an HA, Antwort abspielen), Reiter
  „Sprache“ auf der HA-Pocket-Seite, eigenes Weckwort.

## 05.12.2026 – Sprachassistent (0.1.129, Erweiterung 0.11.0)
- **Reiter „Sprache“ + Animation (0.1.127/128):** Einstellungen fürs Weckwort auf der HA-Pocket-Seite, Animation
  beim Weckwort (`WakeAnimation.kt`: eingebaute „Eclipse“ aus vorgerechneten Bildern, pulsiert mit
  `WakeWord.level`; oder eigene Datei, hochgeladen über `/api/hapocket/animation` nach `/config/hapocket/`).
- **Sprach-Satellit:** `Voice.kt` (App) + `assist_satellite.py` (Erweiterung). Nach dem Weckwort reicht die
  Weckwort-Schleife den Mikrofon-Ton weiter; die Erweiterung hängt dauerhaft an `GET /voice/stream`
  (Päckchen: 1 Byte Art, 2 Byte Länge; 0 Lebenszeichen alle 15 s, 1 Frage beginnt, 2 Ton 16 kHz/16 Bit/mono,
  3 Frage zu Ende) und ruft `async_accept_pipeline_from_satellite` ab Stufe STT auf. Steuerung zurück:
  `POST /voice/state?s=thinking|idle`, `/voice/play?url=…&then=wait|listen|idle` (antwortet erst nach dem
  Abspielen; relative Adressen holt die App über 127.0.0.1:8123), `/voice/listen` (ohne Weckwort).
  Antwort wird bei `TTS_END` gespielt, oder schon bei `INTENT_PROGRESS` mit `tts_start_streaming`.
  Rückfragen (`continue_conversation`), Durchsagen und `start_conversation` gehen. Während Frage und
  Antwort wird nicht aufs Weckwort gehört. Antippen der Animation bricht ab.
- Assistent und „Ende der Frage“ sind die üblichen Auswahl-Einträge (`AssistPipelineSelect`,
  `VadSensitivitySelect`, Kennung `hapocket_assistant`); die Seite schaltet sie nur.
- **Leise prüfen ohne Sprechen:** rohe Tondatei (16 kHz, 16 Bit, mono) nach `/config` legen,
  `POST /voice/test?file=<name>` – läuft statt des Mikrofons durch die ganze Kette. Zustand in `/status`
  (`voice_state`). Am Android-10-Tablet so geprüft: ~4 s zuhören, ~1 s nachdenken, Antwort gespielt.
  Direkt nach einem HA-Start dauerte die erste Anfrage 53 s (HA noch beschäftigt).
- **Nicht geprüft:** echte Stimme am Mikrofon, Lautstärke/Verständlichkeit, Rückfrage, Durchsage,
  Abbrechen per Antippen, Verhalten im Standby/bei dunklem Bildschirm.
- **0.1.130 (Erweiterung 0.12.0):** Unter der Animation stehen die verstandene Frage und die Antwort
  (`POST /voice/text?heard=…&answer=…`, aus `STT_END` / `INTENT_END`). Eclipse zeigt Nachdenken (Lichtpunkt
  kreist schnell, Kranz ruhiger) und Sprechen (violett getönt). Pipeline-Fehler → `POST /voice/error`:
  kurzer Satz + Fehlerton, nach 3,5 s Schluss. Ton am Ende des Zuhörens. Lautstärke für Töne/Antworten
  wählbar (`/wakeword?volume=-1|0–100`; wird für die Dauer der Frage gesetzt und danach zurückgestellt).
  **Unterbrechen:** Beim Nachdenken/Sprechen läuft die Weckwort-Erkennung weiter; ein neues Weckwort stoppt
  die Wiedergabe und beginnt eine neue Frage (`Voice.turn` zählt die Fragen, `/voice/play` antwortet dann
  mit `superseded`, damit die alte Antwort die neue Frage nicht beendet). Das Protokoll nennt jeden Schritt
  („höre zu“, „Frage zu Ende nach … s“, „verstanden (n Zeichen)“, „spreche“, Fehlercode).
  Stumm geprüft (Testdatei): 3 s zuhören, verstanden, Antwort gespielt. Der Rest wie oben ungeprüft,
  dazu neu ungeprüft: Text-Anzeige am Gerät, Fehlerfall, Unterbrechen per Stimme, Lautstärke-Wahl.
- **Eigenes Weckwort (Erweiterung 0.13.0):** Seite „Sprache“ → „Eigenes Weckwort“ → `.tflite` + `.json`
  (microWakeWord v2) zusammen hochladen → `POST /api/hapocket/wakeword` (prüft TFL3-Kennung und `micro`-Block,
  Name aus der .json, max. 5 MB) legt sie als `/config/hapocket/wakeword/<id>.*` ab und wählt sie gleich aus.
  `WakeWord.models()` = eingebaute + eigene (eigene gewinnen bei gleichem Namen), `/status` → `wakeword_custom`.
  `feature_step_size` ≠ 10 (alte v1-Modelle) → Fehler auf der Seite. Entfernen per `DELETE …?id=`; war es das
  gewählte, gilt wieder hey_jarvis. Offen: deutsches Weckwort („Mr Lefferson“) selbst trainieren.
- **KI-Assistent einrichten (0.1.132, Erweiterung 0.14.0):** Seite „Sprache“ → „KI-Assistent“. `ai_setup.py`:
  Anbieter gemini/openai/claude/openrouter/mistral → HA-Einbindungen google_generative_ai_conversation /
  openai_conversation / anthropic / open_router / litellm (URL `https://api.mistral.ai/v1`). Modell-Liste direkt
  vom Anbieter (`hapocket/ai/models`, Schlüssel bleibt in HA). `hapocket/ai/setup` startet den Einrichtungs-
  Ablauf der Einbindung mit dem Schlüssel; Modell: bei gemini/openai/claude Unter-Eintrag „conversation“ auf
  `recommended: False, chat_model` setzen, bei open_router/litellm Unter-Eintrag per Ablauf anlegen (model,
  prompt, llm_hass_api assist). Die Seite legt dann die Pipeline „HA-Pocket“ an (Antwortet/Hört/Spricht wählbar,
  prefer_local_intents) und wählt sie in der Satelliten-Auswahl. Claude/OpenRouter/Mistral können nicht hören/
  sprechen → dafür Gemini oder OpenAI zusätzlich. Getestet: Gemini mit echtem Schlüssel (erster Start dauerte am ZTE >45 s → Wartezeit 240 s), Antwort in 3 s; falscher Schlüssel wird bei claude/openrouter/
  mistral/gemini abgelehnt, Listen füllen sich. **Ungetestet: OpenAI, Claude, OpenRouter, Mistral mit echtem Schlüssel.**
  Hinweis: Nach einem HA-Start ist die Seite /hapocket erst da, wenn die Erweiterung geladen ist (~30 s später).


## 06.12.2026 – Timer, Wecker, Bewegungsmelder, Helligkeit (0.1.134/135, Erweiterung 0.15/0.16)
- **Timer:** `assist_satellite.py` meldet sich per `intent.async_register_timer_handler(hass, device_id, …)` an;
  jedes Ereignis (started/updated/cancelled/finished) → `POST /timer`. Beim Verbinden des Ton-Stroms schickt die
  Erweiterung alle Timer des Geräts (`/timer/sync`, aus `hass.data[TIMER_DATA].timers`). ✕ in der App →
  Ton-Strom Art 4 (JSON `{"timer_cancel": id}`) → `async_cancel_timer`. App: `Clock.kt` (Zählen nur zur Anzeige),
  Leiste oben in `MainActivity.updateClock()`, beim Ablauf `Clock.ring()`.
- **Wecker:** in der App (`Clock.kt`), `AlarmManager.setAlarmClock` (braucht keine Exakt-Erlaubnis, weckt aus dem
  Tiefschlaf) → `AlarmReceiver` → `Clock.fire()`. Ton auf STREAM_ALARM (Lautstärke wird gesetzt und danach
  zurückgestellt), MediaPlayer mit Standard-Weckton, Lautstärke steigt in `clock_ramp` s von 6 % auf 100 %;
  sonst ToneGenerator-Piepen. Endet von selbst nach 10 min (Timer 3 min). Ganzer Bildschirm mit „Stopp“/„Schlummern“.
  Planung bei jedem Dienst-Start neu. LocalApi: `GET/POST /clock`, `/clock/alarms?list=<json>`, `/clock/stop`,
  `/clock/test?kind=`; WS `hapocket/clock/get|set|action`. HA-Sensor „Nächster Wecker“.
- **Bewegungsmelder** (`Motion.kt`, standardmäßig aus): Frontkamera, kleinstes YUV-Format ≥160×120, 2 Bilder/s,
  32×24-Raster aus Helligkeitsmitteln; gleichmäßige Helligkeitsänderung wird abgezogen, > halbes Bild = Licht an/aus
  → keine Bewegung; zwei Treffer hintereinander nötig; „Bewegung“ bleibt 30 s an. Meldet sofort per Ton-Strom
  (`{"refresh": true}` → Koordinator holt Status). Erlaubnis CAMERA (Laufzeit), Abfrage nach der Mikrofon-Abfrage.
  Bei Kamera-Fehler neuer Versuch nach 60 s. LocalApi `POST /motion?on=&sens=1..5&wake=`, Status `motion{…}`.
- **Helligkeit** (`LightSensor.kt`): TYPE_LIGHT, gerundet (≤10 lx genau, dann 5er/10er/2 Stellen) gegen DB-Last.
- **Schreiblast ZTE (06.12., 10 min, alte App):** App 1,3 MB + HA 1,2 MB ≈ 360 MB/Tag. Die App-Hälfte kam von
  Protokollzeile + Zähler jede Minute → jetzt alle 15 min. HA-Recorder (commit_interval) nicht angefasst.
- **Am ZTE geprüft (0.1.136):** Timer per Text-Befehl mit Geräte-ID → Leiste oben zählt, Ablauf → Klingel-Bild,
  Stopp aus HA beendet es. Einträge Helligkeit/Bewegung/Nächster Wecker erscheinen. 0.1.135 stürzte beim ersten
  Timer ab (Leiste und Text hatten dieselbe Kennung) – `updateClock()` fängt Fehler jetzt ab.
  **Noch ungetestet:** Weckton/Lautwerden, Wecker per AlarmManager, Schlummern, ✕ am Gerät, Bewegungsmelder.


## 10.12.2026 – ESPHome Builder, erste Stufe (ungetestet am Gerät)
- **Warum ein zweites Linux:** Das HA-Image ist Alpine (musl), die Bau-Werkzeuge von ESPHome/PlatformIO
  für arm64 sind glibc. Deshalb lädt `ImageInstaller.forEsphome()` das offizielle Image `ghcr.io/esphome/esphome`
  (Debian, arm64, 16 Schichten, ~257 MB gzip) nach `files/esphome-rootfs`. `ImageInstaller` und `Proot`
  nehmen dafür jetzt Repo/Zielordner als Parameter (Standard bleibt Home Assistant).
- **Ordner:** `/config` im ESPHome-Linux = `config/esphome` (die .yaml-Dateien, kommen mit ins HA-Backup).
  `/cache` und `/build` = `files/esphome-data/{cache,build}` – Werkzeuge und Bau-Ergebnisse bleiben aus dem
  Backup. `entrypoint.sh` des Images erkennt `/cache` und `/build` von selbst.
- **Start:** `EspHome.kt` – `/bin/bash /entrypoint.sh dashboard /config --host 127.0.0.1 --port 6052 --log-level warning`
  (entrypoint leitet „dashboard“ an `esphome-device-builder` weiter). Nur 127.0.0.1, weil ohne Passwort; angezeigt
  in der App: Knopf „ESP“ → „ESPHome“. Eingeschaltet über `files/esphome-enabled`, standardmäßig aus.
  Neustart-Schleife mit wachsender Pause. Diagnose: `files/bin/esphome-shell`.
- **LocalApi:** `POST /esphome?on=1|0` (braucht ≥ 1,5 GB frei), `POST /esphome/flash?name=<gerät>`,
  Status unter `esphome` (state off|installing|starting|running|error, detail, builds, ram_mb, version).
  Erweiterung 0.18.0: WS `hapocket/esphome/get|set|flash`, Reiter „ESPHome“ auf der HA-Pocket-Seite.
- **Flashen per USB:** `EspFlasher(ctx, Custom(file, name))` schreibt `firmware.factory.bin` ab 0x0 – ohne
  Bluetooth-Schlüssel, Zigbee bleibt unberührt. Schutz: Bootloader-Kopf muss Chip-Kennung 13 (C6) haben, und
  ein ESP mit der gespeicherten Zigbee-Bluetooth-Adresse wird nie überschrieben (bei Zigbee über USB: gar nicht).
  Nur ESP32-C6 (USB-Serial/JTAG, VID 0x303A). Download-Knöpfe im ESPHome-Builder gehen in der WebView nicht –
  dafür die Liste „Per USB flashen“ (sucht `firmware.factory.bin` in `/build/<gerät>/…`).
- **Zu prüfen am Gerät:** Laden + Entpacken des Debian-Images (Symlinks/harte Links), Start unter proot,
  erster Bau (Werkzeug-Download, Dauer, Arbeitsspeicher; ggf. `-j` begrenzen), OTA aus dem Builder,
  Flashen per USB, mDNS-Erkennung der Geräte (vermutlich nicht → feste IP / `use_address`).
- **Später/Idee:** Der Builder kann Bauen an einen „Remote-Build“-Server abgeben (`--remote-build-only`,
  Kopplung per Schlüssel) – z. B. ein PC oder Server im Netz, wenn Bauen am Handy zu langsam ist.

## 10.12.2026 – ESPHome Builder am Gerät geprüft (moto g05, Android 15, 0.1.143/0.1.144)
- **Einrichten:** `POST /esphome?on=1` → Image (16 Schichten) geladen und entpackt in ~70 s, `files/esphome-rootfs`
  ~890 MB. Builder (ESPHome 2026.11.2) läuft unter proot, `http://127.0.0.1:6052` antwortet 200. Startet nach
  einem App-Update von selbst wieder (vor HA). Status `esphome.state` = running, `builds` findet die Firmware.
- **Bauen** (Testgerät ESP32-C3, nur WLAN + API + OTA, esp-idf): erster Bau ~17 min inkl. Download der Werkzeuge
  (ESP-IDF 5.5.6 nach `/cache/idf`, zusammen ~2,8 GB in `files/esphome-data/cache`), Ergebnis in `/build/<gerät>`
  (~270 MB). Neubau ohne Änderung 10 s, kompletter Neubau mit vorhandenen Werkzeugen ~2 min. Freier RAM fiel
  nie unter ~1,15 GB (Gerät 3,7 GB). `-j` musste nicht begrenzt werden. `/config/esphome` bleibt klein (~1,6 MB:
  .yaml, `.esphome/storage`, `.git` und `.device-builder*` des Builders).
- **Fehler behoben (0.1.144):** `files/bin/esphome-shell` setzte die Ordner aus `/entrypoint.sh` nicht → ein
  `esphome compile` aus der Shell baute nach `/config/.esphome` (im HA-Backup!) und lud die Werkzeuge nach
  `/root/.cache`. Jetzt setzt die Shell dieselben Variablen (PLATFORMIO_*, ESPHOME_*_PREFIX, ESPHOME_BUILD_PATH).
  Zum Bauen in der Shell auch `/entrypoint.sh compile <datei>` möglich.
- **Noch offen:** Bau über die Oberfläche angeklickt (gleiche Ordner, aber nicht durchgespielt), Reiter „ESPHome“
  auf der HA-Pocket-Seite, OTA an ein echtes Gerät, Flashen per USB (nur C6), mDNS-Erkennung der Geräte.

## 10.12.2026 – Fernzugriff per Tailscale (0.1.147, Erweiterung 0.19.0)
- **`Remote.kt`:** `apk add tailscale` (Alpine 3.24: 1.98.10) ins HA-Linux, `tailscaled --tun=userspace-networking
  --statedir=/var/lib/tailscale --no-logs-no-support` – kein Root, kein VPN in Android, keine Tailscale-App nötig.
  Zustand in `files/remote/state` (= /var/lib/tailscale, bewusst NICHT im HA-Backup: sonst nach Umzug zwei Geräte
  mit derselben Kennung), Server/Gerätename in `files/remote/settings.json`, an/aus `files/remote-enabled`.
  Zustand per `tailscale status --json` alle 5 s (verbunden: 30 s). Vor einem HA-Update gestoppt, danach neu
  (installiert sich neu, das Linux wird ersetzt). Zeilen von tailscaled nur im Speicher (`Remote.recentLog()`).
- **Eigenheit userspace:** Eingehend wird JEDER Anschluss an 127.0.0.1 weitergereicht (netstack `forwardTCP`,
  keine Einstellung dafür). Deshalb biegt `tailscale serve --bg --tcp <port> tcp://127.0.0.1:9` die Anschlüsse
  ohne Passwort um (1883, 8080, 6052, 6638, 8765) – Serve-Regeln greifen vor der Weiterleitung.
- **Anmelden:** `tailscale up --reset --hostname --accept-dns=false --accept-routes=false [--login-server]
  [--auth-key=file:…] --timeout=25s` im Hintergrund; Link (`AuthURL`) bzw. Fehler stehen im Status. Anderer Server
  als bisher → vorher `logout`.
- LocalApi: `POST /remote?on=`, `/remote/config?server=&hostname=`, `/remote/login?key=`, `/remote/logout`;
  Status `remote{state, auth_url, ip, url, dns_name, …}`. Erweiterung: WS `hapocket/remote/get|set|login|logout`,
  Reiter „Fernzugriff“.
- **Am moto geprüft:** Installation, Start unter proot, Zustand „Anmeldung nötig“, Anmelde-Link von Tailscale kommt
  (~25 s). Seite mit Beispieldaten gerendert (beide Zustände). **Noch nicht geprüft:** echte Anmeldung, Zugriff aus
  dem Tailnet auf :8123, Sperre der anderen Anschlüsse per serve, Headscale, Auth-Key, Verhalten nach HA-Update,
  Akkuverbrauch.

## 10.12.2026 abends – Backup, Reparatur-Hinweise, Englisch (im Chat gebaut, ungetestet am Gerät)
- **Backup (`health.py`):** `async_backup_now()` nimmt die Speicherorte/Passwort der automatischen Backups
  (`manager.config.data.create_backup`); ist dort nichts eingerichtet → lokal (`backup.local`). Wartet bis fertig
  (`async_create_backup` wartet auf `_backup_finish_task`). Aufgerufen von: Knopf „Backup jetzt“ (`button.py`),
  `PocketCoreUpdate.async_install` (immer vor dem Update; scheitert das Backup, kein Update), WS `hapocket/backup/now`.
  WS `hapocket/backup/get`: Speicherorte, `offsite` (Speicherort außer `backup.*`/`hapocket.*`), Zeitplan, neuestes Backup.
  Reiter „Backup“ in panel.js (PANEL_VERSION 0.17.0) mit Knöpfen „OneDrive einrichten“
  (`/config/integrations/dashboard/add?domain=onedrive`) und „Backup-Einstellungen“.
- **Reparatur-Hinweise (`HealthCheck`, nach jedem Statusabruf):** `battery_optimization` (neues Statusfeld
  `battery_optimized`), `wifi_on_zigbee_channel` (neues Feld `wifi_mhz` = verbundenes WLAN; Zigbee-Kanal aus
  `/config/zigbee2mqtt/configuration.yaml`, alle 10 min gelesen; Überlappung wenn |MHz-Abstand| < 11),
  `esp_disconnected` (BLE-Zigbee, > 5 min getrennt), `no_offsite_backup`. Texte in translations/*.json unter `issues`.
  Nur das *verbundene* WLAN wird geprüft (Nachbar-WLANs bräuchten Standort-Erlaubnis).
- **Englisch:** `I18n.kt` – `tr(de, en)` (Deutsch nur bei Gerätesprache de). Status-Vergleiche über `St.RUNNING` /
  `St.STOPPED`, nie über den Text. Protokollzeilen bleiben deutsch.
- **Zu prüfen am Gerät:** Knopf „Backup jetzt“, Backup vor Core-Update, Reiter „Backup“ (inkl. OneDrive-Knopf in der
  App-Ansicht), die vier Reparatur-Hinweise erscheinen/verschwinden, App mit Gerätesprache Englisch.
- **Android-Entwickler-Bestätigung (10.12.2026):** Paketname `de.drsilv.hapocket` in der Play Console (Konto DrSilv, „Identitätsbestätigung
  für Android-Entwickler“) registriert, Status „Registriert“, Signierschlüssel SHA-256 `95:07:86:DF:…:20:61:68` bestätigt. Nachweis über
  `assets/adi-registration.properties` (ab 0.1.149, Datei nicht entfernen). Die Play-Protect-Meldung „für ältere Android-Version“ bleibt
  (targetSdk 28 ist Absicht) – Nutzer schicken die App einmal zur Prüfung; ein Einspruch hilft dagegen nicht.
- **Speicher schonen (`wear.py`, Erweiterung 0.21.0, Punkt 24):** Datenbank-Takt ohne configuration.yaml: `get_instance(hass)` →
  `_commit_listener` abmelden, `commit_interval` setzen, neuen `async_track_time_interval(…, inst._async_commit, …)` anlegen. Standard 30 s
  (Auswahl 5/15/30/60), Optionen `commit_interval`/`quiet_logs` im Eintrag, WS `hapocket/wear/get|set`, Abschnitt in der Übersicht.
  War der Takt beim ersten Blick ≠ 5 (selbst in YAML gesetzt) → nicht anfassen. Recorder noch nicht bereit → bis 20× alle 30 s neu.
  Beim Entladen zurück auf 5 s. `HarmlessFilter` an allen Handlern des Haupt-Loggers (psched, aiodhcpwatcher/dhcp/aiodiscover
  „Permission denied“/„Socket not connected“), zählt Ausgeblendetes. Mit Platzhalter-Modulen getestet, **nicht am Gerät**:
  ob die Meldungen wirklich so heißen/von diesen Loggern kommen, und ob die Schreiblast messbar sinkt (Sensor „Geschrieben pro Tag“).
- **Firmware-Version (Punkt 16, 10.12.2026 abends):** Steuerbefehl `"VER"` (Typ 0x05, verschlüsselt wie STA/RST) → Antwort unverschlüsselt
  `[0x07][HAP_FW_REV u8][Länge u8][FW_VERSION_STRING]`. `HAP_FW_REV` in `ble_link.cpp` = 2; **alte Firmware (Stand 1) kennt VER nicht und
  verwirft es still** → `BleLink` fragt 0,5 s nach der Anmeldung, wartet 6 s, sonst `fwRev = 1`, alles läuft normal weiter. Status `esp_fw_rev`,
  `esp_fw_version`, `esp_fw_bundled_rev` (= `EspFlasher.FW_REV`), HA-Sensor „Funkstick-Firmware“ (Diagnose, Attribut `neuer_stand_verfuegbar`).
  Krypto-Rechnung der Firmware jetzt in `firmware/main/hap_crypto.h` (HMAC, IV), Host-Test `firmware/test/crypto_test.cpp` (CI-Schritt
  „Firmware-Verschlüsselung prüfen“, libmbedtls) und `LinkCryptoTest.festeWerteWieFirmware` prüfen **dieselben festen Prüfwerte** – nie ändern.
  Am Gerät zu prüfen: Leffi-ESP (alte Firmware) → „älter (Stand 1)“, Zigbee unverändert; frisch geflashter C6 → „1.5.80 (Stand 2)“.

## Übergabe 10.12.2026 nachts – als Nächstes (Gerätetest mit Claude Code am Surface)
Im Chat gebaut, alles **nur per CI geprüft**, nichts am Gerät: 0.1.148 (Backup vor Update, „Backup jetzt“, Reiter „Backup“,
Reparatur-Hinweise, App auf Englisch), 0.1.149 (Besitznachweis Google), 0.1.150 (Speicher schonen), 0.1.151 (Firmware-Version).
Reihenfolge für den Test:
1. Leffi-Tablet auf 0.1.151 bringen → Zigbee läuft wie vorher? Sensor „Funkstick-Firmware“ = „älter (Stand 1)“? (**wichtigster Test**, PRIO 1+)
2. Seite „HA-Pocket“: Übersicht → „Speicher schonen“ zeigt „aktiv“ bei 30 s; nach 1–2 Tagen „Geschrieben pro Tag“ vergleichen.
3. Reiter „Backup“: „Backup jetzt“, OneDrive-Knopf in der App-Ansicht; Reparaturen unter Einstellungen → System → Reparaturen.
4. Gerätesprache Englisch: Knöpfe/Dialoge englisch, Status „Home Assistant is running“ öffnet die Oberfläche.
Danach P1-Punkt 23 (nur geänderte Schichten laden) – nur zusammen mit Test am Handy.

## 11.12.2026 – Gerätetest (Claude Code am Mac)
- **PRIO 1+ bestanden (Lenovo im Leffi, 0.1.151):** Sensor „Funkstick-Firmware“ = „älter (Stand 1)“ (seit 16:54), Zigbee mit
  dem fest verbauten C6 und alter Firmware läuft unverändert (Funkstick verbunden, Z2M-Bridge an, Messwerte kommen).
  Am Lenovo wurde nur gelesen, nichts geändert.
- **Redmi Pad 2:** 0.1.107 → 0.1.151 (Xiaomi blockt `adb install` mit USER_RESTRICTED → Umweg über `/sdcard/Download` +
  Installer per `content://media/external/file/<id>`, wie unten vom 27.11. beschrieben). Der alte Pad-ESP `10:BD:A3:93:00:8E`
  war schon seit 09.12. nicht erreichbar (BLE-Verbindung kommt nie zustande, `status -1`) – unabhängig vom Update.
- **Frisch geflashter C6 am Pad (über die App, USB-OTG):** Flash in ~13 s, „1.5.80 (Stand 2)“ im Protokoll, BLE angemeldet
  und verschlüsselt, Z2M startet (`Form network`, Kanal 25, PAN 4121). Neue Adresse `10:BD:A3:92:7D:B6`.
  Der Schlüssel bleibt beim Neuflashen derselbe (`loadOrCreateKey`); alte Adresse gesichert in `files/zigbee-ble.txt.alt-leffi-esp`
  (Name irreführend: ist der alte **Pad**-ESP).
- **Folge am Pad:** neuer Koordinator → Z2M-Datenbank leer (`started (reset)`). Vorher 2 Geräte (TS0001 USB-Schalter,
  ZG-204ZV Präsenzmelder) – neu anlernen. Sicherung: `/config/zigbee2mqtt.backup-2026-12-11`.
  **Merke:** ZBOSS hat kein Koordinator-Backup – ESP tauschen heißt Geräte neu anlernen. Gehört in die Anleitung.
- **Gut gemacht:** Chip-Prüfung im Flasher hat einen versehentlich angesteckten **ESP32-C3** (Chip-ID 5) erkannt und nichts geschrieben.
- **Auffällig (offen):** HA-Sensor „Funkstick-Firmware“ am Pad noch nicht gegengeprüft (nur App-Protokoll).
- Offen aus der Übergabe: Punkte 2–4 (Speicher schonen, Backup/Reparaturen, Englisch) – besser am Pad testen, nicht am Lenovo.

## 11.12.2026 spät – Gerätetests am Redmi Pad (0.1.151, per adb über WLAN + Screenshots)
- **Speicher schonen (24):** Übersicht zeigt „Datenbank schreiben alle 30 s – aktiv“, „Harmlose Meldungen ausblenden“ an,
  2 ausgeblendet seit Start. Vergleichswert vorher: Ø 180 MB/Tag (gestern 200 MB) → in 1–2 Tagen „Geschrieben pro Tag“ ansehen.
- **Backup (25/26):** „Backup jetzt“ → Toast „Backup fertig“ nach ~3 s, `config/backups/HA-Pocket_Backup_2026-12-11_22.29_….tar` (4 MB),
  „Letztes Backup“ aktualisiert. Rote Warnung ohne Speicherort außer Haus da. „OneDrive einrichten“ öffnet in der App-Ansicht
  „Möchtest du OneDrive einrichten?“ (abgebrochen, keine Anmeldung). **Backup vor Core-Update geprüft:** Knopf „Installieren“ (2026.11.3 → 2026.12.2) → zuerst
  `HA-Pocket_vor_Update_2026.12.2_….tar` (22:39), dann „HA wird beendet“; HA 2026.12.2 lief nach ~4½ min (inkl. apk-Neuinstallation
  von Zigbee2MQTT/Mosquitto), ESP wieder verbunden, keine Fehler im HA-Protokoll.
- **Reparaturen (27):** „Kein Backup außerhalb des Geräts“ erscheint. WLAN auf 5640 MHz, Akku-Ausnahme gesetzt → zu Recht keine
  Hinweise. ESP-getrennt nicht provoziert.
- **Englisch (29):** per `cmd locale set-app-locales de.drsilv.hapocket --locales en-US` getestet (danach zurückgesetzt).
  Knöpfe englisch, nach HA-Neustart Status „Home Assistant is running“, Oberfläche öffnet sich automatisch, HA-Frontend ebenfalls englisch.
  **Randfall:** Sprachwechsel bei laufendem HA → Status bleibt als alter Text stehen („Home Assistant läuft“), und
  `s == St.RUNNING` in `MainActivity` passt dann nicht mehr (Oberfläche öffnet sich nicht automatisch), bis HA neu startet.
  Abhilfe wäre, den Status als Schlüssel statt als Text zu speichern. Klein, nicht dringend.
- Bedienung per adb: Start/Stopp sind Halte-Knöpfe (`holdToTrigger`) → `input swipe x y x y 4500`. Pad hat PIN – Nutzer entsperrt;
  für Tests `svc power stayon true`, danach wieder `false` (Ausgangswert 0).

## 11.12.2026 nachts – Update über Bluetooth (Punkt 17), Zweig `ble-ota`, ungetestet
- **Firmware-Stand 3** (1.5.81, `HAP_FW_REV = 3`): zweiter App-Platz `ota_1` bei 0x210000 (1900K) in `partitions.csv` –
  **hinter** allen alten Einträgen, nvs/ota_0/zb_storage/hap_key bleiben an ihren Adressen. `CONFIG_BOOTLOADER_APP_ROLLBACK_ENABLE=y`.
- Protokoll (nur zusätzlich, alte Befehle unverändert): Steuerbefehl `"OTB"[größe u32][sha256]` → Beginn; Datenpaket Typ **0x08**
  (verschlüsselt wie 0x02) `[versatz u32][bytes]`; `"OTE"` → SHA-256 prüfen, `esp_ota_end`, Startplatz setzen, Neustart; `"OTX"` → Abbruch.
  Antwort unverschlüsselt `[0x09][status][nächster Versatz u32]` (0 ok, 1 kein Platz, 2 zu groß, 3 Flash, 4 Hash, 5 ungültig, 6 Lücke, 7 nichts begonnen).
  Schreiben in eigener Aufgabe `ble_ota` (Warteschlange 20), NimBLE-Host entschlüsselt nur. App: gleitendes Fenster 10 Pakete à ≤219 B.
- **Rollback:** neues Image läuft „auf Probe“, `esp_ota_mark_app_valid_cancel_rollback()` erst nach der ersten Bluetooth-Anmeldung.
  `EspOta` meldet sich nach dem Update deshalb einmal an, **bevor** Zigbee2MQTT (und damit „RST“) wieder startet.
- `VER`-Antwort hat ab Stand 3 ein Byte mehr: laufender Platz (0/1). Alte Apps lesen nur bis zum Text.
- App: `EspOta.kt` (Zigbee anhalten → anmelden → Stand ≥ 3? → übertragen → neu anmelden → Zigbee starten), `BleLink.otaUpdate`,
  Auswahl im „ESP“-Dialog nur bei Stand ≥ 3 (Leffi-Lenovo mit Stand 1 sieht nichts davon). Asset `zigbee-c6-app.bin` aus dem CI.
- CI: Zweige außer `main` legen ihre APK im Vorab-Release **„test“** ab (die App der Nutzer schaut nur auf „aktuell“).
- **Testplan am Redmi Pad:** Test-APK installieren → C6 per USB auf Stand 3 flashen (Zigbee-Netz bleibt, liegt in zb_storage) →
  „ESP“ → „Über Bluetooth“ (gleiche Firmware, Platz ota_0 → ota_1) → danach Strom kurz weg: bleibt ota_1 (bestätigt)?
  Gegenprobe Rollback nur, wenn einfach machbar. Erst danach nach `main`.

## 15.12.2026 – SD-Karte als Backup-Ort: Diagnose (im Chat gebaut, ungetestet am Gerät)
- Befund am Lenovo (0.1.151): Karte als tragbarer Speicher eingelegt, HA neu gestartet – `backup/agents/info` zeigt trotzdem nur
  `backup.local` und `cloud.cloud`, kein `hapocket.sdcard`. Ursache unbekannt (App-Protokoll von außen nicht lesbar).
- Neu: Status `sd_card` (`Paths.sdInfo()`: alle `getExternalFilesDirs` mit removable/state/writable, `found`), `backup.sd_state()`
  prüft mit Probedatei statt `os.access` (ok | missing | readonly: …), WS `hapocket/backup/get` liefert `sd{app, ha, agent}`,
  Reiter „Backup“ zeigt Abschnitt „SD-Karte“ mit Hinweis. Erweiterung 0.23.0, PANEL_VERSION 0.19.0.
- Am Gerät prüfen: Abschnitt „SD-Karte“ lesen. App „nein“ → Android meldet die Karte nicht als removable/mounted (Werte in `sd_card.volumes`).
  App „ja“, HA „nein“ → Einblenden per proot klappt nicht. HA „ja“, Speicherort „nein“ → Backup-Plattform der Erweiterung.

## 20.12.2026 – Zigbee2MQTT-Updates von npm (im Chat gebaut, ungetestet am Gerät)
- Anlass Issue #3: Alpine 3.24 hat Z2M 2.11.0, aktuell ist 2.14.x – neue Geräte fehlen.
- `Z2mUpdate.kt`: Versionen in `files/z2m/<version>` (im Linux `/opt/z2m`, Bind in `Zigbee.proot`), gewählt über
  `files/z2m/current`; ohne Datei läuft weiter das Alpine-Paket (bestehende Geräte ändern sich erst nach „Installieren“).
  Prüfung `registry.npmjs.org/zigbee2mqtt/latest` alle 6 h (mit HA-Prüfung), nur gleiche Hauptversion und passende
  Node-Version (`engines`, `Semver.satisfies`).
- Installation: `apk add npm` (falls fehlt), `npm install --prefix /opt/z2m/<v>.tmp --omit=dev --ignore-scripts --engine-strict`
  – nichts wird gebaut, `@serialport/bindings-cpp` bringt `linux-arm64 …armv8.musl.node` mit (lokal geprüft, Z2M 2.14.4
  lädt bis zum ZBOSS-Adapter). Probe: Bindings per `node -e` laden. Dann `Zigbee.restartZ2m { … }`: Z2M angehalten,
  `/config/zigbee2mqtt` (ohne log/) nach `files/z2m/daten-vor-<v>` kopiert, `current` umgestellt. Kommt binnen 300 s kein
  „Zigbee2MQTT started“ (Mitlesen in `Zigbee.run`), zurück zur vorigen Version samt Daten. Behalten: aktuelle + vorige.
- LocalApi `POST /z2m/update`, Status `z2m_installed|latest|source|update_running|update_error|note`. Erweiterung 0.24.0:
  Update-Eintrag `z2m_update` (nur wenn Zigbee an), Backup vorher; Zeile in der Übersicht (PANEL_VERSION 0.20.0).
- Nach einem HA-Core-Update bleibt `/opt/z2m` und die gewählte Version, Node kommt aus dem neuen Alpine.
- **Am Gerät prüfen (zuerst Redmi Pad, NICHT Lenovo):** Eintrag erscheint, Update läuft durch (Dauer, Speicher), Z2M startet
  mit ZBOSS über BLE, Geräte bleiben, Rückfall (z. B. `current` auf kaputte Version) funktioniert, HA-Update danach.

## 22.12.2026 – Vier Ausfälle behoben (im Chat gebaut, ungetestet am Gerät)
- **HA-Update (`SystemSwap.kt`):** `requestUpdate()` lädt nach `files/rootfs-new` (Dateien `*.new`), HA läuft weiter. Dann HA
  beenden, umbenennen (`rootfs` → `rootfs-old`, `rootfs-new` → `rootfs`; Merkdatei `system-swap`, `recover()` beim Start).
  `rootfs-old` bleibt bis zur ersten Antwort der neuen Version (`confirm()` in `watchReady`); 3 Abstürze vorher → `rollback()`.
  Unter 3 GB frei: alter Weg (ersetzen), jetzt mit Wiederholung (`installWithRetry`, nur wenn `/config/.HA_VERSION` existiert).
  **Nie proot/apk im `rootfs-new` ausführen** (link2symlink legt Links mit vollem Pfad an, die nach dem Umbenennen brechen) und
  Linux-Ordner nur mit `SystemSwap.deleteTree` löschen (`deleteRecursively` folgt Verknüpfungen). Status `update_error`.
- **Zigbee:** `installWithRetry()` wiederholt `apk add` (30 s bis 5 min) statt nach einem Fehler aufzugeben.
- **Anzeige:** `onRenderProcessGone` in allen drei WebViews; `MainActivity.rebuildWeb()` ersetzt die Ansicht.
- **ESP-Neustart (`EspReboot.kt`):** Laufzeit aus der BLE-Begrüßung (schickt auch Firmware-Stand 1) gegen „Zigbee2MQTT started“.
  Jünger → `restartZ2m()`. Nur App-Seite, keine Firmware-Änderung.
- **Am Redmi Pad prüfen (NICHT zuerst Lenovo):** (1) HA-Update: HA bleibt beim Laden erreichbar, WLAN mittendrin aus → HA läuft
  weiter, erneut „Installieren“ setzt fort; danach `rootfs-old` weg. (2) Update, dann ohne Internet starten → Zigbee kommt nach,
  sobald Netz da ist. (3) Renderer beenden (`chrome://crash` per CDP) → nur die Anzeige lädt neu. (4) C6 kurz stromlos → Protokoll
  „ESP ist von selbst neu gestartet“, Geräte schalten wieder; bloßer BLE-Abriss startet Z2M **nicht** neu.

## 23.12.2026 – Test 0.1.156 am Redmi Pad, Erweiterung ohne Netz
- **Bestanden:** App-Update 0.1.151 → 0.1.156 (Daten bleiben), HA nach ~18 s oben, Renderer-Absturz: App und HA laufen weiter,
  Anzeige nach wenigen Sekunden wieder da. **Offen:** ESP-Neustart und Zigbee nach HA-Update (kein ESP dabei).
- **Fehler:** Startet HA ganz ohne Netz, scheitert alles, was `async_get_clientsession` nutzt (gemeinsamer Resolver → zeroconf →
  „[Errno 19] No such device“), auch unsere Erweiterung. Abhilfe (0.24.1): `link.py` mit eigener `aiohttp.ClientSession` +
  `ThreadedResolver`. Aufrufe an die App **nur** darüber, nie über `async_get_clientsession`/`async_create_clientsession`.
  Andere Integrationen (z. B. Alarmo) betrifft das weiterhin. Am Gerät zu prüfen: WLAN aus, HA neu starten → Einträge da.
- **Update-Anzeige (0.24.1):** HA beachtet `in_progress` nur mit `UpdateEntityFeature.PROGRESS` – ohne das stand im Dialog weiter
  „Update verfügbar“. Jetzt gemeinsame Basis `PocketUpdate` (auch während des Backups davor), beim Core-Update mit Prozent
  (`update_percent` aus `ImageInstaller.percent`). Neue Update-Einträge davon ableiten.
- **HA-Update mit `SystemSwap` bestanden (0.1.156, 2026.12.2 → 2026.12.3):** gut 7 min gesamt, HA beim Laden durchgehend erreichbar, nur
  ~48 s weg, `rootfs-old`/`-new` danach aufgeräumt, Mosquitto + Zigbee2MQTT von selbst neu installiert, WLAN-Wechsel beim Laden
  überstanden. **Ungeprüft:** Fortsetzen nach echtem Abbruch, Rückfall auf die alte Version.

## 23.12.2026 – Test 0.1.160 am Redmi Pad und sechs Korrekturen (Korrekturen ungetestet am Gerät)
- **Bestanden:** Start ganz ohne Netz (Einträge da, HA nach 18 s). Fehlersuche: keine Abstürze, 9 Reiter ohne JavaScript-Fehler.
- **App-Update:** Android beendet mit der Bestätigung die ganze App → HA-Datenbank nicht sauber geschlossen. `AppUpdater.confirm()` ruft jetzt
  vorher `HaService.pauseForInstall()` (SIGTERM, bis 60 s) und öffnet dann den Dialog; bei Abbruch oder nach 3 min `resumeAfterInstall()`. Nur wenn
  `Screen.visible`, sonst Benachrichtigung → `MainActivity` (`app_update`) → `confirm()`. Wird die APK von Hand installiert, greift das nicht.
- **Zigbee2MQTT-Probezeit** steht in `files/z2m/probation` (`Z2mProbation`), `Z2mUpdate.resumeProbation()` setzt sie nach einem App-Neustart fort.
- `esp_connected` ist ohne Bluetooth-Funkstick (ESP am USB) jetzt unbekannt statt „getrennt“; die Kopfzeile der Seite warnt bei „getrennt“.
- Zigbee-/ESPHome-Ansicht: `siteDown()` zeigt den Warte-Hinweis und fragt alle 5 s nach. Standby: `Voice.refreshHa()` stößt den Abruf an.
- **Am Redmi Pad prüfen:** nächstes App-Update → im HA-Protokoll keine Meldung „shutdown cleanly“; „Abbrechen“ im Dialog → HA kommt wieder;
  Z2M-Update ohne ESP und App-Neustart binnen 5 min → danach wieder alte Version; Knopf „Zigbee“ ohne ESP; Reiter im Hochformat.
- **Geprüft mit 0.1.162 am Redmi Pad:** Z2M-Rückfall nach App-Neustart (mit nachgestelltem Vermerk, nach 5 min zurück auf 2.11.0, Daten
  unverändert), Kopfzeile, Reiter, Knopf „Zigbee“. Standby-Schalter brauchte 8–9 s: `async_request_refresh` hat 10 s Sperrzeit → 0.24.3 nimmt
  bei Meldungen der App `async_refresh`. **Offen:** sauberes Beenden beim nächsten App-Update, Standby-Zeit mit 0.24.3, alles mit echtem ESP.

## 23.12.2026 – Fehler 5 bis 8 behoben (ungetestet am Gerät)
- **Standby:** `MainActivity.onCreate` stellt den Standby nach einem Neuaufbau wieder her (`Screen.standby` überlebt die Ansicht, die schwarze
  Fläche nicht). `configChanges` um uiMode, screenLayout, smallestScreenSize, keyboard, navigation erweitert: dafür kein Neuaufbau mehr.
- **Klingeln:** Benachrichtigung (Kanal `ringing`, ohne Ton) mit „Stopp“/„Schlummern“ → `AlarmReceiver`, wenn die App nicht zu sehen ist oder während
  des Klingelns verschwindet; `setFullScreenIntent` holt bei dunklem Bildschirm das Klingel-Bild. Sind Benachrichtigungen aus, steht das im Protokoll.
- **Protokoll:** `LogFile` wechselt im Betrieb bei 5 MB nach `hapocket.old.log`. `Diagnose.tail` liest nur das letzte 1 MB.
- **Voller Speicher:** Platzprüfung vor jeder Schicht (`neededForLayer`); beim Entpacken gilt unter 30 MB frei jeder Fehler als „voll“.
- **Am Redmi Pad prüfen:** Standby an, dann `settings put system font_scale 1.15` → Standby bleibt, Antippen weckt (danach zurück auf den alten Wert);
  Dunkelmodus umschalten → kein Neuaufbau. App in den Hintergrund, `POST /clock/test?kind=alarm` (8 s) → Benachrichtigung, „Stopp“ und „Schlummern“
  wirken; dasselbe bei gesperrtem Bildschirm und mit einem echten Wecker. Nach „Schlummern“ den geplanten Wecker wieder abbrechen.
- **0.1.164 am Redmi Pad geprüft:** App-Update beendet HA sauber (Code 0, keine Datenbank-Meldung, HA ~38 s weg), Standby-Schalter zieht nach
  0,1 s nach. Z2M-Rückfall griff auch im echten Fall (App-Update mitten in der Probezeit von 2.14.4). Hinweis „getrennt“ war noch rot auf
  dunkelrot (allgemeine Regel `.bad`) → 0.24.4 setzt die Schriftfarbe selbst. Ohne ESP nimmt sich jedes Z2M-Update zurück.
- **0.1.167 am Redmi Pad geprüft:** Standby (Schriftgröße, Dunkelmodus), Klingeln im Hintergrund/gesperrt/echter Wecker/Schlummern, Ton vom Nutzer
  gehört. Zum Hören Lautstärke ≥ 60 und Lauterwerden 0 nehmen (mit 10 % und 30 s ist der 8-s-Test unhörbar, −57 dB). **Das langsame Lauterwerden
  gefällt dem Nutzer, so lassen.** Ungeprüft: Protokollwechsel bei 5 MB, voller Speicher. Nach einem Neuaufbau öffnet HA die Startseite statt der letzten Seite.

## 23.12.2026 – Abstürze und Akkuschutz (ungetestet am Gerät)
- **Abstürze:** `CrashPause` – nach 5 Abstürzen in Folge nicht mehr aufgeben, sondern nach 5/10/20/30 min neu versuchen; Benachrichtigung (Kanal `crash`)
  bis HA 5 min stabil läuft. „Start“ beendet die Pause. Scheitert schon der Prozess-Start (IOException), zählt das als Absturz.
- **Akkuschutz (0.24.5):** Steckdose 5 min nicht erreichbar → Benachrichtigung in HA (`switch_unavailable`), Texte deutsch/englisch.
- **Am Redmi Pad prüfen:** python-Prozess von HA 5× kurz nach dem Start hart beenden (nur dort!) → Status „neuer Versuch in 5 min“, Benachrichtigung,
  „Start“ startet sofort, Hinweis nach 5 min weg. Akkuschutz mit einem Probe-Schalter, der auf „nicht verfügbar“ geht → Hinweis nach 5 min, danach weg.

## 23.12.2026 – ESP im Leffi auf Stand 3 bringen (vorbereitet, noch nichts geflasht)
- Zweig `ble-ota` mit main zusammengeführt, eigenes Test-Release `esp-test`. `EspOta` wartet jetzt, bis Zigbee wirklich steht (vorher blieb es im
  ungünstigen Fall nach dem Update aus).
- **Zigbee-Netz:** liegt in `zb_storage` (0x1FB000), das Factory-Image endet bei ~0x10F000 → beim Flashen **desselben** ESP bleibt es laut
  Speicheraufteilung erhalten; Neu-Anlernen war am Pad nur nötig, weil es ein **anderer** ESP war. Am Gerät noch zu bestätigen. Nie „erase flash“.
- **Erster Umstieg nur per USB** (Partitionstabelle und Bootloader ändern sich, Stand 1/2 kennt kein OTA).
- **Nie mit einem anderen Tablet flashen:** Der Flasher schreibt den Schlüssel *seines* Tablets → das Leffi-Tablet käme nicht mehr hinein. Am besten vom
  Rechner mit esptool: nur ab 0x0 schreiben, Schlüssel (0x200000) bleibt.
- **Rückweg:** vorher den ganzen Speicher zweimal lesen (4 MB), mit `scripts/esp_sicherung_pruefen.py` prüfen; Zurückschreiben stellt alte Firmware, Netz und
  Schlüssel genau wieder her. Zigbee2MQTT währenddessen aus: findet es kein passendes Netz, legt es sofort ein neues an und leert seine Geräteliste.
