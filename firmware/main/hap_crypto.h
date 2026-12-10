// HA-Pocket: reines Rechnen der Bluetooth-Anmeldung (ohne ESP-Teile), damit es auch auf dem PC
// getestet werden kann (firmware/test/crypto_test.cpp, gleiche Prüfwerte wie LinkCryptoTest in der App).
// Darf sich nicht ändern: die App und alle schon geflashten ESPs rechnen genauso.
#pragma once

#include <cstdint>
#include <cstring>

#include <mbedtls/md.h>

// HMAC-SHA256(key, label(4) | nonce_e(16) | nonce_p(16))
inline bool hap_hmac(const uint8_t key[32], const char* label, const uint8_t nonce_e[16],
                     const uint8_t nonce_p[16], uint8_t out[32]) {
    uint8_t in[4 + 16 + 16];
    memcpy(in, label, 4);
    memcpy(in + 4, nonce_e, 16);
    memcpy(in + 20, nonce_p, 16);
    return mbedtls_md_hmac(mbedtls_md_info_from_type(MBEDTLS_MD_SHA256), key, 32, in, sizeof(in), out) == 0;
}

// Nonce = Richtung ('E' ESP->Handy, 'P' Handy->ESP) | 7 Nullbytes | Zähler (u32, niedrigstes Byte zuerst)
inline void hap_make_iv(uint8_t iv[12], char dir, uint32_t ctr) {
    memset(iv, 0, 12);
    iv[0] = (uint8_t)dir;
    iv[8] = ctr & 0xFF; iv[9] = (ctr >> 8) & 0xFF; iv[10] = (ctr >> 16) & 0xFF; iv[11] = (ctr >> 24) & 0xFF;
}
