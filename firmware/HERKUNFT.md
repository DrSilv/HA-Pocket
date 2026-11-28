# Firmware für den ESP32-C6 (Zigbee-Koordinator)

Grundlage: https://github.com/tostmann/esp-coordinator (MIT-Lizenz, siehe LICENSE),
Stand `7843c5d` vom 22.11.2026, Version 1.5.80. Übernommen wurden `main/`, `CMakeLists.txt`,
`partitions.csv`, `sdkconfig.defaults`, `version.txt`, `build_number.txt`.

Eigene Änderungen (HA-Pocket): Bluetooth-Verbindung zum Handy als zusätzlicher Weg neben USB
(`main/ble_link.cpp`), siehe ROADMAP.md Punkt 1.

Gebaut wird in GitHub Actions mit ESP-IDF (Docker-Image `espressif/idf`), Ziel `esp32c6`.
Das fertige Gesamt-Image (`zigbee-c6-factory.bin`, ab Adresse 0x0) wird der App beigelegt.

Regel: Niemals eFuses brennen.
