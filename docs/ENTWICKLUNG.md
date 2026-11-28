# Für Entwickler

[Zurück zur Übersicht](../README.md)

## So funktioniert es

1. Die App bringt **proot** mit. Das ist ein kleines Werkzeug, mit dem ein normales Linux in einem
   Ordner der App laufen kann – ohne Root.
2. Beim ersten Start lädt die App das **offizielle Home-Assistant-Image** (das gleiche wie für
   Docker, ca. 660 MB, arm64) von ghcr.io und entpackt es in ihren Ordner.
3. Danach startet sie darin Home Assistant als **Vordergrund-Dienst** und zeigt die Oberfläche
   (`http://127.0.0.1:8123`) in der App.
4. Für Zigbee installiert sie im selben Linux **Zigbee2MQTT** und **Mosquitto** (Alpine-Pakete).
   Eine Brücke in der App verbindet Zigbee2MQTT (`tcp://127.0.0.1:6638`) über Bluetooth mit dem
   ESP32-C6 (Firmware in `firmware/`, Protokoll im Kopf von `firmware/main/ble_link.cpp`).

`targetSdk 28` ist Absicht: Ab 29 verbietet Android, Programme aus dem App-Speicher auszuführen.

## Aufbau

| Datei | Aufgabe |
| --- | --- |
| `ImageInstaller.kt` | Lädt das HA-Image und entpackt die Schichten |
| `Proot.kt` | Baut den Startbefehl für das Linux, Ersatzdateien für gesperrte `/proc`-Einträge |
| `HaService.kt` | Dauer-Dienst: einrichten, starten, überwachen, Updates |
| `MainActivity.kt` | Status, Knöpfe, Protokoll, Oberfläche, Wandpanel |
| `Zigbee.kt`, `EspBridge.kt`, `BleLink.kt` | Zigbee2MQTT/Mosquitto, Brücke, verschlüsselte Bluetooth-Strecke |
| `EspFlasher.kt` | Flasht den ESP32-C6 über USB und schreibt den Schlüssel |
| `LocalApi.kt` | Lokale Schnittstelle (127.0.0.1:8765) für die Home-Assistant-Erweiterung |
| `AppUpdater.kt`, `WriteMeter.kt`, `Screen.kt` | App-Update, Schreibzähler, Bildschirmsteuerung |
| `assets/hapocket/` | Die Home-Assistant-Erweiterung (wird nach `/config/custom_components` gelegt) |
| `firmware/` | Firmware für den ESP32-C6 (ESP-IDF) |
| `scripts/fetch-proot.sh` | Holt proot (Termux-Pakete) und legt die Lizenzhinweise in die App |

## Bauen

- **GitHub Actions** baut bei jedem Push Firmware und App und legt die APK in das Release „aktuell“.
- **Lokal:** `./scripts/fetch-proot.sh` (braucht `patchelf`, `dpkg-deb`), dann `gradle assembleDebug`
  (Gradle 8.14, JDK 17+, Android SDK 35). Ohne den Signierschlüssel aus den GitHub-Secrets wird mit
  dem Debug-Schlüssel des Rechners signiert – so ein Bau lässt sich nicht über eine offizielle
  Version installieren.
- Die Firmware wird im CI mit `espressif/idf:release-v5.5` gebaut. **Niemals eFuses brennen.**

## Diagnose per adb

```
adb logcat -s HAPocket                                              # Live-Protokoll
adb shell run-as de.drsilv.hapocket cat files/logs/hapocket.log     # Protokoll der App
adb shell run-as de.drsilv.hapocket files/bin/ha-shell              # Shell im Linux
adb shell run-as de.drsilv.hapocket files/bin/ha-shell python3 -V
```
