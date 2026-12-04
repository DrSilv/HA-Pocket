# Fremde Bestandteile / Third-party components

HA-Pocket selbst steht unter der Apache-Lizenz 2.0 (siehe `LICENSE`). Die folgenden Teile stammen
von anderen und behalten ihre eigene Lizenz.

HA-Pocket itself is licensed under the Apache License 2.0 (see `LICENSE`). The components below
come from others and keep their own licenses.

## In der App enthalten / Shipped inside the APK

| Bestandteil | Lizenz | Quelle |
|---|---|---|
| **proot** (Termux-Variante), als eigenständiges Programm `libproot.so` + `libproot-loader.so` | GPL-2.0-or-later | https://github.com/termux/proot – Bauanleitung: https://github.com/termux/termux-packages/tree/master/packages/proot |
| **talloc** (`libtalloc.so`) | LGPL-3.0-or-later | https://talloc.samba.org – Bauanleitung: https://github.com/termux/termux-packages/tree/master/packages/libtalloc |
| **libandroid-shmem** | BSD-3-Clause | https://github.com/termux/libandroid-shmem |
| **Apache Commons Compress** | Apache-2.0 | https://commons.apache.org/proper/commons-compress/ |
| **zstd-jni** (enthält Zstandard) | BSD-2-Clause | https://github.com/luben/zstd-jni |
| **TensorFlow Lite** (führt die Weckwort-Modelle aus) | Apache-2.0 | https://github.com/tensorflow/tensorflow |
| **Ton-Aufbereitung „micro frontend“** aus TensorFlow Lite Micro, gebündelt von pymicro-features (`libmicrofrontend.so`) | Apache-2.0 | https://github.com/rhasspy/pymicro-features |
| ↳ darin: **KISS FFT** | BSD-3-Clause | https://github.com/mborgerding/kissfft |
| **Weckwort-Modelle** (microWakeWord: „Hey Jarvis“, „Okay Nabu“, „Hey Mycroft“) | Apache-2.0 | https://github.com/esphome/micro-wake-word-models |
| **Zigbee-Firmware für den ESP32-C6** (`zigbee-c6-factory.bin`), Quelltext in `firmware/` | MIT (Grundlage: esp-coordinator) | https://github.com/tostmann/esp-coordinator – siehe `firmware/LICENSE`, `firmware/HERKUNFT.md` |
| ↳ darin: ESP-IDF, NimBLE, Mbed TLS | Apache-2.0 | https://github.com/espressif/esp-idf |
| ↳ darin: esp-zigbee-lib, esp-zboss-lib (nur als Binärbibliothek) | Espressif-Lizenz für ZBOSS/Zigbee-SDK | https://github.com/espressif/esp-zigbee-sdk, https://github.com/espressif/esp-zboss-lib |

### Hinweis zu proot und talloc (GPL / LGPL) – Source code offer

proot, talloc und libandroid-shmem werden **unverändert** als fertige Pakete aus dem Termux-Paketarchiv
(https://packages.termux.dev) übernommen; `scripts/fetch-proot.sh` zeigt genau, welche Pakete geladen
und wie sie eingepackt werden (nur Umbenennen und Anpassen der Bibliotheks-Verweise mit `patchelf`).
Die genauen Paketversionen eines Baus stehen in der App unter `assets/licenses/proot-versions.txt`.
Der vollständige Quelltext samt Bauanleitung liegt unter den oben genannten Adressen. Wer ihn dort
nicht bekommt, kann ihn über ein Issue in https://github.com/DrSilv/HA-Pocket anfordern.

proot is executed as a separate program; HA-Pocket's own code is not linked against it.
proot, talloc and libandroid-shmem are shipped **unmodified** as built by the Termux project. The
exact package versions of a build are recorded in `assets/licenses/proot-versions.txt` inside the
APK. Complete corresponding source code and build recipes are available at the URLs above; if you
cannot obtain them there, open an issue at https://github.com/DrSilv/HA-Pocket and we will provide
them.

Lizenztexte / license texts: https://www.gnu.org/licenses/old-licenses/gpl-2.0.txt ,
https://www.gnu.org/licenses/lgpl-3.0.txt

## Wird erst auf dem Gerät heruntergeladen / Downloaded on the device, not part of the APK

| Bestandteil | Lizenz | Quelle |
|---|---|---|
| **Home Assistant Core** (offizielles Container-Image, enthält Alpine Linux und viele weitere Pakete mit eigenen Lizenzen) | Apache-2.0 | https://github.com/home-assistant/core – Image: `ghcr.io/home-assistant/home-assistant` |
| **Zigbee2MQTT** (Alpine-Paket) | GPL-3.0 | https://github.com/Koenkk/zigbee2mqtt |
| **Eclipse Mosquitto** (Alpine-Paket) | EPL-2.0 / EDL-1.0 | https://github.com/eclipse-mosquitto/mosquitto |

Diese Programme lädt die App direkt von ihren Herausgebern (GitHub Container Registry bzw.
Alpine-Paketquellen) auf das Gerät. HA-Pocket verteilt sie nicht selbst.

## Marken / Trademarks

HA-Pocket ist ein unabhängiges Community-Projekt und steht in keiner Verbindung zu Home Assistant,
Nabu Casa oder der Open Home Foundation und wird von ihnen weder unterstützt noch geprüft.
„Home Assistant“ ist eine Marke ihres jeweiligen Inhabers; der Name wird hier nur verwendet, um zu
beschreiben, womit HA-Pocket zusammenarbeitet.

HA-Pocket is an independent community project, not affiliated with, endorsed by or sponsored by
Home Assistant, Nabu Casa or the Open Home Foundation.
