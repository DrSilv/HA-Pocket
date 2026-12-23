// HA-Pocket: Bluetooth-LE-Verbindung zum Handy (siehe ble_link.h).
//
// Sicherheit ("nur dieses Handy"):
//   Beim Flashen schreibt die App einen 32-Byte-Schlüssel K in die Partition "hap_key".
//   Ohne Schlüssel bleibt Bluetooth komplett aus.
//   Nach dem Verbinden:
//     ESP   -> Handy : [0x01][nonce_e (16)]
//     Handy -> ESP   : [0x03][nonce_p (16)][HMAC-SHA256(K, "HAP1" | nonce_e | nonce_p) (32)]
//     ESP   -> Handy : [0x04]                       (nur wenn der HMAC stimmt, sonst Trennung)
//   Sitzungsschlüssel ks = HMAC-SHA256(K, "HAPK" | nonce_e | nonce_p).
//   Daten in beide Richtungen, ein BLE-Paket = ein Rahmen:
//     [0x02][zaehler u32 LE][AES-256-GCM-Chiffrat][Tag (16)]
//     Nonce = Richtung ('E' ESP->Handy, 'P' Handy->ESP) | 7 Nullbytes | zaehler, AAD = [0x02][zaehler]
//   Der Zähler muss streng steigen (kein Wiedereinspielen). Der ESP beweist seine Echtheit dadurch,
//   dass er gültige Rahmen erzeugen kann.
//   Steuerbefehle Handy -> ESP: wie ein Datenpaket, aber Typ 0x05; Klartext "RST" = Neustart,
//   "STA" = Messwerte (Antwort 0x06), "VER" = Version (Antwort 0x07, ab HAP_FW_REV 2; ältere
//   Stände ignorieren unbekannte Befehle still – die App muss damit klarkommen).
//   Der ESP bestätigt mit [0x05] (unverschlüsselt) und startet ~0,3 s später neu.
//
// Update über Bluetooth (ab HAP_FW_REV 3, siehe Abschnitt "OTA" unten). Ältere Stände kennen nichts
// davon und verwerfen die Befehle still – die App bietet das Update dort gar nicht erst an.
//   Steuerbefehl "OTB" [größe u32][sha256 (32)]  → Update beginnen (zweiter App-Platz ota_0/ota_1)
//   Datenpaket Typ 0x08, verschlüsselt wie 0x02:  [versatz u32][bytes]  → in den Platz schreiben
//   Steuerbefehl "OTE"                            → prüfen, als Startplatz setzen, neu starten
//   Steuerbefehl "OTX"                            → abbrechen
//   Antwort (unverschlüsselt): [0x09][status u8][nächster erwarteter Versatz u32]
//   Ein neues Image gilt erst als gut, wenn sich das Handy damit einmal angemeldet hat. Startet es
//   vorher neu (Absturz, Strom weg), nimmt der Bootloader wieder das alte (Rollback).
#include "ble_link.h"

#include <esp_system.h>
#include <esp_attr.h>
#include <esp_timer.h>
#include <freertos/FreeRTOS.h>
#include <freertos/task.h>

#if !NCP_BLE
void hap_restart() {
    esp_restart();
}
void hap_stat_begin(uint8_t, uint16_t) {}
void hap_stat_end(uint8_t, uint8_t) {}
#endif

#if NCP_BLE

#include "transport.h"

#include <cstdio>
#include <cstring>
#include <atomic>

#include <esp_log.h>
#include <esp_mac.h>
#include <esp_ota_ops.h>
#include <esp_partition.h>
#include <esp_random.h>
#include <freertos/FreeRTOS.h>
#include <freertos/task.h>
#include <freertos/queue.h>
#include <freertos/semphr.h>
#include <freertos/stream_buffer.h>

#include <mbedtls/gcm.h>
#include <mbedtls/md.h>
#include <mbedtls/sha256.h>

#include "hap_crypto.h"
#include "version.h"

#include "nimble/nimble_port.h"
#include "nimble/nimble_port_freertos.h"
#include "host/ble_hs.h"
#include "host/util/util.h"
#include "services/gap/ble_svc_gap.h"
#include "services/gatt/ble_svc_gatt.h"

#if CONFIG_ESP_COEX_SW_COEXIST_ENABLE
#include "esp_coexist.h"
#include "esp_ieee802154.h"
#endif

// NimBLE bringt min/max als Makros mit – die stören C++
#ifdef min
#undef min
#endif
#ifdef max
#undef max
#endif

static const char* TAG = "BLE";

static constexpr size_t TX_BUF_SIZE = 4096;
static constexpr size_t MAX_PKT = 244;                 // ATT-MTU 247 minus 3 Byte Kopf
static constexpr size_t OVERHEAD = 1 + 4 + 16;         // Typ + Zähler + Tag
static constexpr size_t MAX_PLAIN = MAX_PKT - OVERHEAD;

static constexpr uint8_t T_HELLO = 0x01, T_DATA = 0x02, T_AUTH = 0x03, T_OK = 0x04, T_CTRL = 0x05;
static constexpr uint8_t T_STATS = 0x06, T_VERSION = 0x07;
static constexpr uint8_t T_OTA_DATA = 0x08, T_OTA_ACK = 0x09;   // ab Stand 3

// Stand der HA-Pocket-Bluetooth-Firmware. 1 = alles bis 12/2026 (kennt "VER" noch nicht, antwortet nicht),
// 2 = meldet die Version, 3 = Update über Bluetooth (zweiter App-Platz, Rollback). Bei Änderungen am
// Verhalten hochzählen – nie etwas wegnehmen, was die App von älteren Ständen erwartet (fest verbaute
// ESPs werden nicht neu geflasht).
static constexpr uint8_t HAP_FW_REV = 3;

// Nordic UART Service: 6E40000x-B5A3-F393-E0A9-E50E24DCCA9E (x = 1 Dienst, 2 RX, 3 TX)
static ble_uuid128_t s_uuid_svc, s_uuid_rx, s_uuid_tx;
static struct ble_gatt_chr_def s_chrs[3];
static struct ble_gatt_svc_def s_svcs[2];

static uint16_t s_tx_handle = 0;
static uint8_t s_addr_type = 0;
static char s_name[24] = "HA-Pocket-Zigbee";

static std::atomic<uint16_t> s_conn{BLE_HS_CONN_HANDLE_NONE};
static std::atomic<bool> s_subscribed{false};
static std::atomic<uint16_t> s_mtu{23};

static StreamBufferHandle_t s_txbuf = nullptr;

// --- Diagnose: Startzähler (überlebt Neustarts, nicht Stromausfall) und Startgrund ------------
RTC_NOINIT_ATTR static uint32_t s_boot_magic;
RTC_NOINIT_ATTR static uint32_t s_boot_count;
static uint8_t s_reset_reason = 0;

// --- Schlüssel und Sitzung -------------------------------------------------------------------
static uint8_t s_key[32];
static uint8_t s_nonce_e[16];
static std::atomic<bool> s_hello_sent{false};
static std::atomic<bool> s_authed{false};
static TickType_t s_hello_tick = 0;
static SemaphoreHandle_t s_lock = nullptr;             // schützt GCM-Kontexte und Zähler
static mbedtls_gcm_context s_enc, s_dec;
static uint32_t s_tx_ctr = 0, s_rx_ctr = 0;

static bool load_key() {
    const esp_partition_t* p = esp_partition_find_first(
        ESP_PARTITION_TYPE_DATA, (esp_partition_subtype_t)0x40, "hap_key");
    if (!p) return false;
    uint8_t b[5 + 32];
    if (esp_partition_read(p, 0, b, sizeof(b)) != ESP_OK) return false;
    if (memcmp(b, "HAPK", 4) != 0 || b[4] != 0x01) return false;
    memcpy(s_key, b + 5, 32);
    return true;
}

static bool hmac(const char* label, const uint8_t* nonce_p, uint8_t out[32]) {
    return hap_hmac(s_key, label, s_nonce_e, nonce_p, out);
}

// Vergleich in gleichbleibender Zeit (verrät nicht, an welcher Stelle es abweicht)
static bool same(const uint8_t* a, const uint8_t* b, size_t n) {
    volatile uint8_t diff = 0;
    for (size_t i = 0; i < n; ++i) diff = diff | (a[i] ^ b[i]);
    return diff == 0;
}

static void make_iv(uint8_t iv[12], char dir, uint32_t ctr) {
    hap_make_iv(iv, dir, ctr);
}

static void end_session() {
    s_authed = false;
    s_hello_sent = false;
}

static void make_uuid(ble_uuid128_t& u, uint8_t which) {
    static const uint8_t base[16] = {0x9E, 0xCA, 0xDC, 0x24, 0x0E, 0xE5, 0xA9, 0xE0,
                                     0x93, 0xF3, 0xA3, 0xB5, 0x00, 0x00, 0x40, 0x6E};
    u.u.type = BLE_UUID_TYPE_128;
    memcpy(u.value, base, sizeof(base));
    u.value[12] = which;
}

static int notify(uint16_t conn, const uint8_t* data, size_t len) {
    struct os_mbuf* om = ble_hs_mbuf_from_flat(data, len);
    return om ? ble_gatts_notify_custom(conn, s_tx_handle, om) : BLE_HS_ENOMEM;
}

static int gap_event(struct ble_gap_event* ev, void* arg);
static void ota_confirm_running();

static void advertise() {
    struct ble_hs_adv_fields f = {};
    f.flags = BLE_HS_ADV_F_DISC_GEN | BLE_HS_ADV_F_BREDR_UNSUP;
    f.uuids128 = &s_uuid_svc;
    f.num_uuids128 = 1;
    f.uuids128_is_complete = 1;
    ble_gap_adv_set_fields(&f);

    struct ble_hs_adv_fields r = {};
    r.name = (const uint8_t*)s_name;
    r.name_len = strlen(s_name);
    r.name_is_complete = 1;
    ble_gap_adv_rsp_set_fields(&r);

    struct ble_gap_adv_params ap = {};
    ap.conn_mode = BLE_GAP_CONN_MODE_UND;
    ap.disc_mode = BLE_GAP_DISC_MODE_GEN;
    ap.itvl_min = 0x40;   // 40 ms
    ap.itvl_max = 0x60;   // 60 ms
    int rc = ble_gap_adv_start(s_addr_type, NULL, BLE_HS_FOREVER, &ap, gap_event, NULL);
    if (rc != 0 && rc != BLE_HS_EALREADY) {
        ESP_LOGE(TAG, "adv start rc=%d", rc);
    }
}

static int gap_event(struct ble_gap_event* ev, void* arg) {
    switch (ev->type) {
        case BLE_GAP_EVENT_CONNECT:
            if (ev->connect.status == 0) {
                s_mtu = 23;
                s_subscribed = false;
                end_session();
                s_conn = ev->connect.conn_handle;
                // Gemäßigtes Verbindungsintervall: BLE und Zigbee teilen sich ein Funkteil.
                // Längere Pausen lassen dem Zigbee-Empfänger mehr Zeit.
                struct ble_gap_upd_params p = {};
                p.itvl_min = 6;               // 7,5 ms  (Einheit 1,25 ms) – Test 26.11.: kurze Wege für Z2M
                p.itvl_max = 12;              // 15 ms
                p.latency = 0;
                p.supervision_timeout = 600;  // 6 s     (Einheit 10 ms)
                ble_gap_update_params(ev->connect.conn_handle, &p);
            } else {
                advertise();
            }
            break;
        case BLE_GAP_EVENT_DISCONNECT:
            s_conn = BLE_HS_CONN_HANDLE_NONE;
            s_subscribed = false;
            end_session();
            advertise();
            break;
        case BLE_GAP_EVENT_ADV_COMPLETE:
            advertise();
            break;
        case BLE_GAP_EVENT_SUBSCRIBE:
            if (ev->subscribe.attr_handle == s_tx_handle) {
                s_subscribed = ev->subscribe.cur_notify != 0;
            }
            break;
        case BLE_GAP_EVENT_MTU:
            s_mtu = ev->mtu.value;
            break;
        default:
            break;
    }
    return 0;
}

// Handy meldet sich an: [nonce_p (16)][hmac (32)]
static void handle_auth(uint16_t conn, const uint8_t* p) {
    if (!s_hello_sent.load() || s_authed.load()) return;
    uint8_t expect[32];
    if (!hmac("HAP1", p, expect) || !same(expect, p + 16, 32)) {
        ESP_LOGE(TAG, "auth failed");
        ble_gap_terminate(conn, BLE_ERR_AUTH_FAIL);
        return;
    }
    uint8_t ks[32];
    if (!hmac("HAPK", p, ks)) return;
    xSemaphoreTake(s_lock, portMAX_DELAY);
    // Für jede Sitzung frisch anlegen. Nur neu verschlüsseln (setkey auf den alten Kontext) ging
    // ab der zweiten Sitzung nach einem Start schief: Entschlüsseln schlug still fehl, der ESP
    // verwarf alle Daten und Befehle vom Handy (Fehlerbild 25./26.11., "Zigbee hängt").
    mbedtls_gcm_free(&s_enc);
    mbedtls_gcm_free(&s_dec);
    mbedtls_gcm_init(&s_enc);
    mbedtls_gcm_init(&s_dec);
    mbedtls_gcm_setkey(&s_enc, MBEDTLS_CIPHER_ID_AES, ks, 256);
    mbedtls_gcm_setkey(&s_dec, MBEDTLS_CIPHER_ID_AES, ks, 256);
    s_tx_ctr = 0;
    s_rx_ctr = 0;
    s_authed = true;
    xSemaphoreGive(s_lock);
    memset(ks, 0, sizeof(ks));
    const uint8_t ok = T_OK;
    notify(conn, &ok, 1);
    ota_confirm_running();
}

// Verschlüsseltes Paket vom Handy öffnen: buf = [typ][ctr][chiffrat][tag]. Gibt die Klartextlänge
// zurück oder -1 (gefälscht, falscher Schlüssel, alter Zähler).
static int open_frame(const uint8_t* buf, size_t len, uint8_t* plain, size_t cap) {
    if (!s_authed.load() || len < OVERHEAD + 1) return -1;
    const uint32_t ctr = (uint32_t)buf[1] | ((uint32_t)buf[2] << 8) | ((uint32_t)buf[3] << 16) | ((uint32_t)buf[4] << 24);
    const size_t n = len - OVERHEAD;
    if (n > cap) return -1;
    uint8_t iv[12];
    make_iv(iv, 'P', ctr);
    int res = -1;
    xSemaphoreTake(s_lock, portMAX_DELAY);
    if (s_authed.load() && ctr > s_rx_ctr &&
        mbedtls_gcm_auth_decrypt(&s_dec, n, iv, sizeof(iv), buf, 5, buf + 5 + n, 16, buf + 5, plain) == 0) {
        s_rx_ctr = ctr;
        res = (int)n;
    }
    xSemaphoreGive(s_lock);
    return res;
}

static void handle_data(const uint8_t* buf, size_t len) {
    static uint8_t plain[600];
    int n = open_frame(buf, len, plain, sizeof(plain));
    if (n > 0) transport::ble_rx(plain, n);
}

void hap_restart() {
    uint16_t c = s_conn.load();
    if (c != BLE_HS_CONN_HANDLE_NONE) {
        ble_gap_terminate(c, BLE_ERR_REM_USER_CONN_TERM);
        vTaskDelay(pdMS_TO_TICKS(150));
    }
    esp_restart();
}

// --- Messung der Sendeaufträge (siehe ble_link.h) ---------------------------------------------
struct hap_dst_stat_t { uint16_t key, cnt, fail, max_ms; uint32_t sum_ms; uint8_t last_status; };
static hap_dst_stat_t s_stat[4];
static uint32_t s_stat_t0[256];
static uint16_t s_stat_key[256];
static uint16_t s_stat_open = 0, s_stat_open_max = 0;
static uint16_t s_txbuf_max = 0, s_txbuf_drop = 0;

void hap_stat_begin(uint8_t buf, uint16_t key) {
    s_stat_t0[buf] = (uint32_t)(esp_timer_get_time() / 1000) | 1;
    s_stat_key[buf] = key;
    if (++s_stat_open > s_stat_open_max) s_stat_open_max = s_stat_open;
}

void hap_stat_end(uint8_t buf, uint8_t status) {
    if (!s_stat_t0[buf]) return;
    const uint32_t ms = (uint32_t)(esp_timer_get_time() / 1000) - s_stat_t0[buf];
    s_stat_t0[buf] = 0;
    if (s_stat_open) s_stat_open--;
    hap_dst_stat_t* e = nullptr;
    for (auto& s : s_stat) if (s.cnt && s.key == s_stat_key[buf]) { e = &s; break; }
    if (!e) for (auto& s : s_stat) if (!s.cnt) { e = &s; e->key = s_stat_key[buf]; break; }
    if (!e) return;
    e->cnt++;
    e->sum_ms += ms;
    if (ms > e->max_ms) e->max_ms = ms > 65535 ? 65535 : (uint16_t)ms;
    if (status) { e->fail++; e->last_status = status; }
}

// Antwort auf "VER": [0x07][HAP_FW_REV u8][Länge u8][Version als Text, z. B. "1.5.80"]
// Ab Stand 3 dahinter: [laufender App-Platz u8] (0 = ota_0, 1 = ota_1, 0xFF = unbekannt).
// Ältere Apps lesen nur bis zum Text und übersehen das Byte.
static void send_version(uint16_t conn) {
    const char* v = FW_VERSION_STRING;
    size_t n = strlen(v);
    if (n > 40) n = 40;
    uint8_t p[3 + 40 + 1];
    p[0] = T_VERSION;
    p[1] = HAP_FW_REV;
    p[2] = (uint8_t)n;
    memcpy(p + 3, v, n);
    const esp_partition_t* run = esp_ota_get_running_partition();
    p[3 + n] = (run && run->subtype >= ESP_PARTITION_SUBTYPE_APP_OTA_MIN && run->subtype <= ESP_PARTITION_SUBTYPE_APP_OTA_MAX)
        ? (uint8_t)(run->subtype - ESP_PARTITION_SUBTYPE_APP_OTA_MIN) : 0xFF;
    notify(conn, p, 3 + n + 1);
}

// Antwort auf "STA": [0x06][takt u16 (1,25 ms)][puffer_max u16][verworfen u16][offen_max u16][n u8]
//                    n × { key u16, anzahl u16, fehler u16, mittel_ms u16, max_ms u16, letzter_status u8 }
static void send_stats(uint16_t conn) {
    uint8_t p[1 + 8 + 1 + 4 * 11];
    size_t o = 0;
    auto put16 = [&](uint32_t v) { p[o++] = v & 0xFF; p[o++] = (v >> 8) & 0xFF; };
    struct ble_gap_conn_desc d = {};
    ble_gap_conn_find(conn, &d);
    p[o++] = T_STATS;
    put16(d.conn_itvl); put16(s_txbuf_max); put16(s_txbuf_drop); put16(s_stat_open_max);
    const size_t npos = o++;
    uint8_t n = 0;
    for (auto& s : s_stat) {
        if (!s.cnt) continue;
        put16(s.key); put16(s.cnt); put16(s.fail); put16(s.sum_ms / s.cnt); put16(s.max_ms);
        p[o++] = s.last_status;
        n++;
    }
    p[npos] = n;
    notify(conn, p, o);
    memset(s_stat, 0, sizeof(s_stat));
    s_txbuf_max = 0; s_txbuf_drop = 0; s_stat_open_max = s_stat_open;
}


// --- OTA: Update über Bluetooth (ab Stand 3) --------------------------------------------------
// Der Bluetooth-Teil (NimBLE-Host) entschlüsselt nur und reicht weiter; Löschen und Schreiben des
// Flash macht eine eigene Aufgabe – sonst stünde Bluetooth während des Löschens still und die
// Verbindung risse ab (Überwachungszeit 6 s).
enum : uint8_t { OTA_OK = 0, OTA_NO_SLOT = 1, OTA_TOO_BIG = 2, OTA_ERROR = 3, OTA_HASH = 4,
                 OTA_INVALID = 5, OTA_GAP = 6, OTA_IDLE = 7 };
enum : uint8_t { OTA_MSG_BEGIN = 1, OTA_MSG_DATA = 2, OTA_MSG_END = 3, OTA_MSG_ABORT = 4 };

static constexpr size_t OTA_CHUNK = 232;
struct ota_msg_t {
    uint8_t kind;
    uint16_t conn;
    uint16_t len;
    uint32_t off;            // DATA: Versatz; BEGIN: Gesamtgröße
    uint8_t data[OTA_CHUNK]; // DATA: Bytes; BEGIN: sha256 (32)
};

static QueueHandle_t s_ota_q = nullptr;
static esp_ota_handle_t s_ota_h = 0;
static const esp_partition_t* s_ota_part = nullptr;
static uint32_t s_ota_size = 0, s_ota_next = 0;
static uint8_t s_ota_sha[32];
static mbedtls_sha256_context s_ota_sha_ctx;
static bool s_ota_active = false;

static void ota_ack(uint16_t conn, uint8_t status, uint32_t next) {
    const uint8_t p[6] = { T_OTA_ACK, status, (uint8_t)(next & 0xFF), (uint8_t)((next >> 8) & 0xFF),
                           (uint8_t)((next >> 16) & 0xFF), (uint8_t)((next >> 24) & 0xFF) };
    notify(conn, p, sizeof(p));
}

static void ota_abort() {
    if (s_ota_active) esp_ota_abort(s_ota_h);
    if (s_ota_active) mbedtls_sha256_free(&s_ota_sha_ctx);
    s_ota_active = false;
    s_ota_h = 0;
    s_ota_part = nullptr;
    s_ota_size = s_ota_next = 0;
}

static void ota_task(void*) {
    static ota_msg_t m;
    while (true) {
        if (xQueueReceive(s_ota_q, &m, portMAX_DELAY) != pdTRUE) continue;
        switch (m.kind) {
            case OTA_MSG_BEGIN: {
                ota_abort();
                const esp_partition_t* part = esp_ota_get_next_update_partition(nullptr);
                if (!part || part == esp_ota_get_running_partition()) { ota_ack(m.conn, OTA_NO_SLOT, 0); break; }
                if (m.off == 0 || m.off > part->size) { ota_ack(m.conn, OTA_TOO_BIG, 0); break; }
                if (esp_ota_begin(part, OTA_WITH_SEQUENTIAL_WRITES, &s_ota_h) != ESP_OK) { ota_ack(m.conn, OTA_ERROR, 0); break; }
                s_ota_part = part;
                s_ota_size = m.off;
                s_ota_next = 0;
                memcpy(s_ota_sha, m.data, 32);
                mbedtls_sha256_init(&s_ota_sha_ctx);
                mbedtls_sha256_starts(&s_ota_sha_ctx, 0);
                s_ota_active = true;
                ota_ack(m.conn, OTA_OK, 0);
                break;
            }
            case OTA_MSG_DATA: {
                if (!s_ota_active) { ota_ack(m.conn, OTA_IDLE, 0); break; }
                // Nur lückenlos weiterschreiben; alles andere verwerfen und sagen, wo es weitergeht
                if (m.off != s_ota_next || m.len == 0 || s_ota_next + m.len > s_ota_size) { ota_ack(m.conn, OTA_GAP, s_ota_next); break; }
                if (esp_ota_write(s_ota_h, m.data, m.len) != ESP_OK) { ota_abort(); ota_ack(m.conn, OTA_ERROR, 0); break; }
                mbedtls_sha256_update(&s_ota_sha_ctx, m.data, m.len);
                s_ota_next += m.len;
                ota_ack(m.conn, OTA_OK, s_ota_next);
                break;
            }
            case OTA_MSG_END: {
                if (!s_ota_active) { ota_ack(m.conn, OTA_IDLE, 0); break; }
                if (s_ota_next != s_ota_size) { ota_ack(m.conn, OTA_GAP, s_ota_next); break; }
                uint8_t got[32];
                mbedtls_sha256_finish(&s_ota_sha_ctx, got);
                mbedtls_sha256_free(&s_ota_sha_ctx);
                if (!same(got, s_ota_sha, 32)) {
                    esp_ota_abort(s_ota_h);
                    s_ota_active = false;
                    ota_ack(m.conn, OTA_HASH, 0);
                    break;
                }
                s_ota_active = false;
                // esp_ota_end prüft das Image selbst (Kopf, Chip, eigene Prüfsumme)
                if (esp_ota_end(s_ota_h) != ESP_OK) { ota_ack(m.conn, OTA_INVALID, 0); break; }
                if (esp_ota_set_boot_partition(s_ota_part) != ESP_OK) { ota_ack(m.conn, OTA_ERROR, 0); break; }
                ota_ack(m.conn, OTA_OK, s_ota_size);
                vTaskDelay(pdMS_TO_TICKS(300));   // Bestätigung rausgehen lassen
                hap_restart();
                break;
            }
            case OTA_MSG_ABORT:
                ota_abort();
                ota_ack(m.conn, OTA_OK, 0);
                break;
        }
    }
}

// Ein frisch per Bluetooth aufgespieltes Image läuft "auf Probe". Sobald sich das Handy damit
// angemeldet hat, ist bewiesen, dass der Weg für das nächste Update funktioniert → behalten.
static void ota_confirm_running() {
    static bool done = false;
    if (done) return;
    done = true;
    esp_ota_img_states_t st;
    const esp_partition_t* run = esp_ota_get_running_partition();
    if (run && esp_ota_get_state_partition(run, &st) == ESP_OK && st == ESP_OTA_IMG_PENDING_VERIFY) {
        esp_ota_mark_app_valid_cancel_rollback();
    }
}

static void ota_post(const ota_msg_t& m, uint16_t conn) {
    if (!s_ota_q || xQueueSend(s_ota_q, &m, 0) != pdTRUE) {
        // Warteschlange voll: verwerfen, das Handy schickt ab dem gemeldeten Versatz neu
        if (m.kind != OTA_MSG_DATA) ota_ack(conn, OTA_ERROR, 0);
    }
}

// Datenpaket Typ 0x08: [versatz u32][bytes]
static void handle_ota_data(uint16_t conn, const uint8_t* buf, size_t len) {
    static uint8_t plain[4 + OTA_CHUNK];
    static ota_msg_t m;
    int n = open_frame(buf, len, plain, sizeof(plain));
    if (n <= 4) return;
    m.kind = OTA_MSG_DATA;
    m.conn = conn;
    m.off = (uint32_t)plain[0] | ((uint32_t)plain[1] << 8) | ((uint32_t)plain[2] << 16) | ((uint32_t)plain[3] << 24);
    m.len = (uint16_t)(n - 4);
    memcpy(m.data, plain + 4, m.len);
    ota_post(m, conn);
}

static void restart_task(void*) {
    vTaskDelay(pdMS_TO_TICKS(150));   // Bestätigung an das Handy rausgehen lassen
    hap_restart();                    // nur Neustart – das Zigbee-Netz im Flash bleibt erhalten
}
// restart_task läuft mit höchster Priorität, damit der Neustart nicht hinter anderen Aufgaben wartet.

// Steuerbefehl vom Handy (verschlüsselt wie Daten). "RST" = ESP neu starten.
// Läuft im Bluetooth-Teil, funktioniert also auch dann, wenn der Zigbee-Teil hängt. Das Handy
// schickt ihn vor jedem Start von Zigbee2MQTT – wie der Reset über die USB-Leitungen.
static void handle_ctrl(uint16_t conn, const uint8_t* buf, size_t len) {
    uint8_t plain[3 + 4 + 32];   // längster Befehl: "OTB" [größe][sha256]
    int n = open_frame(buf, len, plain, sizeof(plain));
    if (n == 3 + 4 + 32 && memcmp(plain, "OTB", 3) == 0) {
        static ota_msg_t m;
        m.kind = OTA_MSG_BEGIN;
        m.conn = conn;
        m.off = (uint32_t)plain[3] | ((uint32_t)plain[4] << 8) | ((uint32_t)plain[5] << 16) | ((uint32_t)plain[6] << 24);
        m.len = 32;
        memcpy(m.data, plain + 7, 32);
        ota_post(m, conn);
        return;
    }
    if (n == 3 && (memcmp(plain, "OTE", 3) == 0 || memcmp(plain, "OTX", 3) == 0)) {
        static ota_msg_t m;
        m.kind = plain[2] == 'E' ? OTA_MSG_END : OTA_MSG_ABORT;
        m.conn = conn;
        m.len = 0;
        ota_post(m, conn);
        return;
    }
    if (n == 3 && memcmp(plain, "STA", 3) == 0) {
        send_stats(conn);
        return;
    }
    if (n == 3 && memcmp(plain, "VER", 3) == 0) {
        send_version(conn);
        return;
    }
    if (n == 3 && memcmp(plain, "RST", 3) == 0) {
        static std::atomic<bool> pending{false};
        if (pending.exchange(true)) return;
        const uint8_t ok = T_CTRL;
        notify(conn, &ok, 1);
        if (xTaskCreate(restart_task, "ble_rst", 4096, NULL, configMAX_PRIORITIES - 1, NULL) != pdTRUE) hap_restart();
    }
}

static int on_access(uint16_t conn_handle, uint16_t attr_handle,
                     struct ble_gatt_access_ctxt* ctxt, void* arg) {
    if (ctxt->op == BLE_GATT_ACCESS_OP_WRITE_CHR) {
        static uint8_t buf[600];   // nur der NimBLE-Host-Task ruft das auf
        uint16_t len = OS_MBUF_PKTLEN(ctxt->om);
        if (len == 0) return 0;
        if (len > sizeof(buf)) return BLE_ATT_ERR_INVALID_ATTR_VALUE_LEN;
        uint16_t out = 0;
        if (ble_hs_mbuf_to_flat(ctxt->om, buf, len, &out) != 0) return BLE_ATT_ERR_UNLIKELY;
        if (out == 1 + 16 + 32 && buf[0] == T_AUTH) {
            handle_auth(conn_handle, buf + 1);
        } else if (out > 0 && buf[0] == T_DATA) {
            handle_data(buf, out);
        } else if (out > 0 && buf[0] == T_CTRL) {
            handle_ctrl(conn_handle, buf, out);
        } else if (out > 0 && buf[0] == T_OTA_DATA) {
            handle_ota_data(conn_handle, buf, out);
        }
        return 0;
    }
    return BLE_ATT_ERR_UNLIKELY;
}

static void tx_task(void*) {
    static uint8_t plain[MAX_PLAIN];
    static uint8_t frame[MAX_PKT];
    while (true) {
        const uint16_t c = s_conn.load();
        if (c == BLE_HS_CONN_HANDLE_NONE || !s_subscribed.load()) {
            vTaskDelay(pdMS_TO_TICKS(20));
            continue;
        }
        if (!s_hello_sent.load()) {
            // Begrüßung mit frischer Zufallszahl – darauf muss das Handy mit dem Schlüssel antworten.
            // Dahinter zur Diagnose: Startzähler (u32), Startgrund (u8), Laufzeit in s (u32).
            esp_fill_random(s_nonce_e, sizeof(s_nonce_e));
            uint8_t hello[1 + 16 + 4 + 1 + 4];
            hello[0] = T_HELLO;
            memcpy(hello + 1, s_nonce_e, 16);
            const uint32_t up = (uint32_t)(esp_timer_get_time() / 1000000);
            memcpy(hello + 17, &s_boot_count, 4);
            hello[21] = s_reset_reason;
            memcpy(hello + 22, &up, 4);
            if (notify(c, hello, sizeof(hello)) == 0) {
                s_hello_tick = xTaskGetTickCount();
                s_hello_sent = true;
            } else {
                vTaskDelay(pdMS_TO_TICKS(20));
            }
            continue;
        }
        if (!s_authed.load()) {
            // Wer sich nicht innerhalb von 6 s ausweist, fliegt raus
            if (xTaskGetTickCount() - s_hello_tick > pdMS_TO_TICKS(6000)) {
                ble_gap_terminate(c, BLE_ERR_REM_USER_CONN_TERM);
                vTaskDelay(pdMS_TO_TICKS(300));
            } else {
                vTaskDelay(pdMS_TO_TICKS(20));
            }
            continue;
        }

        size_t room = s_mtu.load() > 3 + OVERHEAD ? (size_t)(s_mtu.load() - 3 - OVERHEAD) : 0;
        if (room > MAX_PLAIN) room = MAX_PLAIN;
        if (room == 0) { vTaskDelay(pdMS_TO_TICKS(20)); continue; }
        size_t n = xStreamBufferReceive(s_txbuf, plain, room, pdMS_TO_TICKS(100));
        if (n == 0) continue;

        bool ok = false;
        xSemaphoreTake(s_lock, portMAX_DELAY);
        if (s_authed.load()) {
            const uint32_t ctr = ++s_tx_ctr;
            frame[0] = T_DATA;
            frame[1] = ctr & 0xFF; frame[2] = (ctr >> 8) & 0xFF; frame[3] = (ctr >> 16) & 0xFF; frame[4] = (ctr >> 24) & 0xFF;
            uint8_t iv[12];
            make_iv(iv, 'E', ctr);
            ok = mbedtls_gcm_crypt_and_tag(&s_enc, MBEDTLS_GCM_ENCRYPT, n, iv, sizeof(iv),
                                           frame, 5, plain, frame + 5, 16, frame + 5 + n) == 0;
        }
        xSemaphoreGive(s_lock);
        if (!ok) continue;   // Sitzung ist inzwischen weg – Bytes verworfen

        int tries = 300;
        while (tries-- > 0) {
            if (s_conn.load() != c || !s_authed.load()) break;
            if (notify(c, frame, n + OVERHEAD) == 0) break;
            vTaskDelay(pdMS_TO_TICKS(10));   // Puffer voll – kurz warten
        }
    }
}

static void on_sync() {
    ble_hs_util_ensure_addr(0);
    if (ble_hs_id_infer_auto(0, &s_addr_type) != 0) {
        ESP_LOGE(TAG, "no address");
        return;
    }
    advertise();
}

static void on_reset(int reason) {
    ESP_LOGE(TAG, "host reset %d", reason);
}

static void host_task(void*) {
    nimble_port_run();
    nimble_port_freertos_deinit();
}

bool ble_link_write(const void* data, size_t size) {
    if (!s_txbuf) return false;
    const size_t used = TX_BUF_SIZE - xStreamBufferSpacesAvailable(s_txbuf);
    if (used > s_txbuf_max) s_txbuf_max = (uint16_t)used;
    if (xStreamBufferSpacesAvailable(s_txbuf) < size) { s_txbuf_drop++; return false; }
    return xStreamBufferSend(s_txbuf, data, size, 0) == size;
}

void ble_link_prepare_restart() {
    uint16_t c = s_conn.load();
    if (c == BLE_HS_CONN_HANDLE_NONE) return;
    // noch ausstehende Antwort (z. B. auf NCP_RESET) rausgehen lassen, dann sauber trennen
    for (int i = 0; i < 30 && s_txbuf && xStreamBufferBytesAvailable(s_txbuf) > 0; ++i) {
        vTaskDelay(pdMS_TO_TICKS(10));
    }
    vTaskDelay(pdMS_TO_TICKS(80));
    ble_gap_terminate(c, BLE_ERR_REM_USER_CONN_TERM);
    vTaskDelay(pdMS_TO_TICKS(120));
}

esp_err_t ble_link_init() {
    if (s_boot_magic != 0x48415042) {   // "HAPB": erster Start nach Stromausfall
        s_boot_magic = 0x48415042;
        s_boot_count = 0;
    }
    s_boot_count++;
    s_reset_reason = (uint8_t)esp_reset_reason();

    if (!load_key()) {
        // Kein Schlüssel hinterlegt (nicht über HA-Pocket geflasht): Bluetooth bleibt aus.
        ESP_LOGW(TAG, "no key provisioned -- BLE disabled");
        return ESP_OK;
    }

    s_lock = xSemaphoreCreateMutex();
    if (!s_lock) return ESP_ERR_NO_MEM;
    mbedtls_gcm_init(&s_enc);
    mbedtls_gcm_init(&s_dec);

    s_txbuf = xStreamBufferCreate(TX_BUF_SIZE, 1);
    if (!s_txbuf) return ESP_ERR_NO_MEM;

    esp_err_t err = nimble_port_init();
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "nimble_port_init: %d", err);
        return err;
    }

    uint8_t mac[6] = {0};
    if (esp_read_mac(mac, ESP_MAC_BT) == ESP_OK) {
        snprintf(s_name, sizeof(s_name), "HA-Pocket-%02X%02X", mac[4], mac[5]);
    }

    make_uuid(s_uuid_svc, 0x01);
    make_uuid(s_uuid_rx, 0x02);
    make_uuid(s_uuid_tx, 0x03);

    memset(s_chrs, 0, sizeof(s_chrs));
    s_chrs[0].uuid = &s_uuid_rx.u;
    s_chrs[0].access_cb = on_access;
    s_chrs[0].flags = BLE_GATT_CHR_F_WRITE | BLE_GATT_CHR_F_WRITE_NO_RSP;
    s_chrs[1].uuid = &s_uuid_tx.u;
    s_chrs[1].access_cb = on_access;
    s_chrs[1].flags = BLE_GATT_CHR_F_NOTIFY;
    s_chrs[1].val_handle = &s_tx_handle;

    memset(s_svcs, 0, sizeof(s_svcs));
    s_svcs[0].type = BLE_GATT_SVC_TYPE_PRIMARY;
    s_svcs[0].uuid = &s_uuid_svc.u;
    s_svcs[0].characteristics = s_chrs;

    ble_hs_cfg.sync_cb = on_sync;
    ble_hs_cfg.reset_cb = on_reset;

    ble_svc_gap_init();
    ble_svc_gatt_init();
    int rc = ble_gatts_count_cfg(s_svcs);
    if (rc == 0) rc = ble_gatts_add_svcs(s_svcs);
    if (rc != 0) {
        ESP_LOGE(TAG, "gatt register rc=%d", rc);
        return ESP_FAIL;
    }
    ble_svc_gap_device_name_set(s_name);

    if (xTaskCreate(tx_task, "ble_tx", 6144, NULL, 17, NULL) != pdTRUE) return ESP_FAIL;
    // Update über Bluetooth: Warteschlange für ~5 KB, Schreiben mit niedrigerer Priorität als Funk
    s_ota_q = xQueueCreate(20, sizeof(ota_msg_t));
    if (!s_ota_q || xTaskCreate(ota_task, "ble_ota", 6144, NULL, 5, NULL) != pdTRUE) return ESP_FAIL;
    nimble_port_freertos_init(host_task);

#if CONFIG_ESP_COEX_SW_COEXIST_ENABLE
    // Software-Koexistenz: BLE und 802.15.4 (Zigbee) teilen sich das Funkteil im Zeitmultiplex.
    esp_coex_wifi_i154_enable();
    // Vorrang für Zigbee beim Senden/Empfangen (27.11.): In der Standardeinstellung (txrx LOW)
    // fielen Empfangsbestätigungen des C6 aus, wenn Bluetooth das Funkteil hatte – die Geräte
    // wiederholten jede Meldung 5–7-mal, Antworten kamen Sekunden zu spät. Der Leerlauf bleibt
    // auf Standard: idle MIDDLE (Versuch 26.11.) ließ keine Bluetooth-Verbindung mehr zu.
    {
        esp_ieee802154_coex_config_t cc = esp_ieee802154_get_coex_config();
        cc.txrx = IEEE802154_MIDDLE;
        cc.txrx_at = IEEE802154_HIGH;
        esp_ieee802154_set_coex_config(cc);
    }
#endif
    return ESP_OK;
}

#endif // NCP_BLE
