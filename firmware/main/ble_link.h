#pragma once
// HA-Pocket: Bluetooth-LE-Verbindung zum Handy als zusätzlicher NCP-Weg neben USB/UART.
//
// Der ESP ist "Peripheral" und bietet einen seriellen Dienst an (Nordic UART Service):
//   RX-Merkmal (Handy schreibt)  -> Bytes gehen in den gemeinsamen NCP-Empfangsstrom
//   TX-Merkmal (ESP benachrichtigt) -> NCP-Antworten an das Handy
//
// Ausgehende Bytes werden gepuffert, auch wenn gerade kein Handy verbunden ist. Dadurch gehen die
// Start-Meldungen nach einem Neustart (NCP_RESET) nicht verloren, bis das Handy wieder da ist.
#include <cstddef>
#include <cstdint>
#include <esp_err.h>
#include "sdkconfig.h"

#if CONFIG_NCP_BLE_TRANSPORT && CONFIG_BT_NIMBLE_ENABLED
#define NCP_BLE 1
#else
#define NCP_BLE 0
#endif

// Neustart des ESP für alle Stellen der Firmware: erst die Bluetooth-Verbindung sauber trennen
// (das Handy verbindet dann sofort neu), dann esp_restart(). Das Zigbee-Netz im Flash und die
// RTC-Merker (boot_guard, geplantes Löschen) bleiben erhalten.
// (Ein Umweg über den ROM-Reset am 26.11. beruhte auf einer falschen Vermutung – die Ursache
// war die Verschlüsselung, siehe handle_auth.)
[[noreturn]] void hap_restart();

// --- Messung (27.11.): Wie lange braucht der Zigbee-Teil für einen Sendeauftrag? ---------------
// begin: Auftrag an ZBOSS übergeben (buf = ZBOSS-Puffer, key = untere 2 Byte der Zieladresse).
// end:   ZBOSS meldet das Ergebnis (status 0 = zugestellt und vom Ziel quittiert).
// Die App fragt die Werte per Steuerbefehl "STA" ab; danach beginnt die Zählung neu.
void hap_stat_begin(uint8_t buf, uint16_t key);
void hap_stat_end(uint8_t buf, uint8_t status);

#if NCP_BLE
esp_err_t ble_link_init();

// Legt Bytes in den Sendepuffer. true = komplett angenommen. Blockiert nie.
bool ble_link_write(const void* data, size_t size);

// Vor esp_restart(): Verbindung sauber trennen, damit das Handy sofort neu verbindet.
void ble_link_prepare_restart();
#endif
