// Prüft die Rechnung der Bluetooth-Anmeldung der Firmware (main/hap_crypto.h + AES-GCM wie in ble_link.cpp)
// gegen feste Prüfwerte. Dieselben Werte prüft app/src/test/.../LinkCryptoTest.kt (festeWerteWieFirmware).
// Bauen: g++ -std=c++17 -Imain test/crypto_test.cpp -lmbedcrypto -o crypto_test && ./crypto_test
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include <mbedtls/gcm.h>

#include "hap_crypto.h"

static std::string hex(const uint8_t* b, size_t n) {
    static const char* d = "0123456789abcdef";
    std::string s;
    for (size_t i = 0; i < n; ++i) { s += d[b[i] >> 4]; s += d[b[i] & 15]; }
    return s;
}
static std::vector<uint8_t> unhex(const char* h) {
    std::vector<uint8_t> v;
    for (size_t i = 0; h[i] && h[i + 1]; i += 2) v.push_back((uint8_t)std::stoi(std::string(h + i, 2), nullptr, 16));
    return v;
}

static int fails = 0;
static void check(const char* what, const std::string& got, const char* want) {
    if (got == want) { printf("ok    %s\n", what); return; }
    printf("FALSCH %s\n  ist:  %s\n  soll: %s\n", what, got.c_str(), want);
    fails++;
}

// Rahmen bauen wie tx_task (ESP -> Handy) bzw. wie die App (Handy -> ESP): [typ][ctr][chiffrat][tag]
static std::string seal(const uint8_t ks[32], char dir, uint32_t ctr, uint8_t type, const char* msg) {
    const size_t n = strlen(msg);
    std::vector<uint8_t> f(5 + n + 16);
    f[0] = type;
    f[1] = ctr & 0xFF; f[2] = (ctr >> 8) & 0xFF; f[3] = (ctr >> 16) & 0xFF; f[4] = (ctr >> 24) & 0xFF;
    uint8_t iv[12];
    hap_make_iv(iv, dir, ctr);
    mbedtls_gcm_context g;
    mbedtls_gcm_init(&g);
    mbedtls_gcm_setkey(&g, MBEDTLS_CIPHER_ID_AES, ks, 256);
    mbedtls_gcm_crypt_and_tag(&g, MBEDTLS_GCM_ENCRYPT, n, iv, sizeof(iv), f.data(), 5,
                              (const uint8_t*)msg, f.data() + 5, 16, f.data() + 5 + n);
    mbedtls_gcm_free(&g);
    return hex(f.data(), f.size());
}

// Rahmen öffnen wie open_frame (Handy -> ESP)
static std::string open(const uint8_t ks[32], const char* frame_hex) {
    auto f = unhex(frame_hex);
    const uint32_t ctr = f[1] | (f[2] << 8) | (f[3] << 16) | ((uint32_t)f[4] << 24);
    const size_t n = f.size() - 21;
    std::vector<uint8_t> plain(n);
    uint8_t iv[12];
    hap_make_iv(iv, 'P', ctr);
    mbedtls_gcm_context g;
    mbedtls_gcm_init(&g);
    mbedtls_gcm_setkey(&g, MBEDTLS_CIPHER_ID_AES, ks, 256);
    int r = mbedtls_gcm_auth_decrypt(&g, n, iv, sizeof(iv), f.data(), 5, f.data() + 5 + n, 16, f.data() + 5, plain.data());
    mbedtls_gcm_free(&g);
    return r == 0 ? std::string(plain.begin(), plain.end()) : std::string("<abgelehnt>");
}

int main() {
    uint8_t key[32], ne[16], np[16];
    for (int i = 0; i < 32; ++i) key[i] = (uint8_t)(i * 7 + 1);
    for (int i = 0; i < 16; ++i) { ne[i] = (uint8_t)(0xA0 + i); np[i] = (uint8_t)(0x50 + i); }

    uint8_t proof[32], ks[32];
    hap_hmac(key, "HAP1", ne, np, proof);
    hap_hmac(key, "HAPK", ne, np, ks);
    check("Nachweis (HAP1)", hex(proof, 32), "315ea8fbe74e9c06d07b2469be0acff036a8bf2aa3d69cae63e9391093a04013");
    check("Sitzungsschlüssel (HAPK)", hex(ks, 32), "c2b5c51966562130ef4d22f19797184973a9ec6e34e584e098088646137a0cc9");
    check("ESP -> Handy, Zähler 1", seal(ks, 'E', 1, 0x02, "HALLO HANDY"),
          "0201000000e952561cf54e00b1611d6138ca0198b7ab8c071e7f076cc8a36acd");
    check("Handy -> ESP öffnen", open(ks, "020100000065b15095db6df83bd30b58d7c6a12eb646a8f7751a8df47837"), "HALLO ESP");
    check("Steuerbefehl VER öffnen", open(ks, "05020000003dcf5d500da2334fe1effb8a58fd95501ada97"), "VER");
    // verändertes Paket muss abgelehnt werden
    check("verändertes Paket", open(ks, "020100000065b15095db6df83bd30b58d7c6a12eb646a8f7751a8df47838"), "<abgelehnt>");

    printf(fails ? "\n%d Fehler\n" : "\nalles gleich\n", fails);
    return fails ? 1 : 0;
}
