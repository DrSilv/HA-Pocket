package de.drsilv.hapocket

import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Anmeldung und Verschlüsselung der Bluetooth-Strecke zum ESP32-C6.
 * Reines Rechnen ohne Android – dadurch automatisch testbar (siehe LinkCryptoTest).
 * Das Gegenstück steht in firmware/main/ble_link.cpp; beide müssen exakt gleich rechnen.
 *
 *   Nachweis        = HMAC-SHA256(K, "HAP1" | nonce_e | nonce_p)
 *   Sitzungsschlüssel = HMAC-SHA256(K, "HAPK" | nonce_e | nonce_p)
 *   Datenpaket      = [0x02][zähler u32 LE][AES-256-GCM-Chiffrat][Tag (16)]
 *   Nonce           = Richtung ('E' ESP->Handy, 'P' Handy->ESP) | 7 Nullbytes | zähler
 *   AAD             = die ersten 5 Bytes des Pakets
 */
object LinkCrypto {
    const val T_DATA = 0x02
    const val T_CTRL = 0x05   // Steuerbefehl Handy -> ESP, z. B. "RST" = Neustart
    const val OVERHEAD = 1 + 4 + 16   // Typ + Zähler + Tag

    private fun hmac(key: ByteArray, label: String, nonceE: ByteArray, nonceP: ByteArray): ByteArray {
        val m = Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec(key, "HmacSHA256"))
        m.update(label.toByteArray(Charsets.US_ASCII))
        m.update(nonceE)
        m.update(nonceP)
        return m.doFinal()
    }

    /** Damit weist das Handy dem ESP nach, dass es den Schlüssel kennt. */
    fun proof(key: ByteArray, nonceE: ByteArray, nonceP: ByteArray): ByteArray = hmac(key, "HAP1", nonceE, nonceP)

    private fun iv(dir: Char, ctr: Long): ByteArray {
        val b = ByteArray(12)
        b[0] = dir.code.toByte()
        for (k in 0..3) b[8 + k] = ((ctr shr (8 * k)) and 0xFF).toByte()
        return b
    }

    /**
     * Eine Verbindungssitzung. [sendDir]/[recvDir]: das Handy sendet mit 'P' und empfängt 'E',
     * der ESP umgekehrt.
     */
    class Session(key: ByteArray, nonceE: ByteArray, nonceP: ByteArray, private val sendDir: Char, private val recvDir: Char) {
        private val ks = SecretKeySpec(hmac(key, "HAPK", nonceE, nonceP), "AES")
        private var tx = 0L
        private var rx = 0L

        /** Verpackt Klartext in ein Datenpaket (oder mit [type] = [T_CTRL] in einen Steuerbefehl). */
        @Synchronized fun seal(b: ByteArray, off: Int, len: Int, type: Int = T_DATA): ByteArray {
            val ctr = ++tx
            val head = ByteArray(5)
            head[0] = type.toByte()
            for (k in 0..3) head[1 + k] = ((ctr shr (8 * k)) and 0xFF).toByte()
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, ks, GCMParameterSpec(128, iv(sendDir, ctr)))
            c.updateAAD(head)
            return head + c.doFinal(b, off, len)
        }

        /** Öffnet ein Datenpaket. null bei Fälschung, falschem Schlüssel oder wiederholtem Zähler. */
        @Synchronized fun open(p: ByteArray): ByteArray? {
            if (p.size <= OVERHEAD || (p[0].toInt() and 0xFF) != T_DATA) return null
            var ctr = 0L
            for (k in 0..3) ctr = ctr or ((p[1 + k].toLong() and 0xFF) shl (8 * k))
            if (ctr <= rx) return null
            return try {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, ks, GCMParameterSpec(128, iv(recvDir, ctr)))
                c.updateAAD(p, 0, 5)
                c.doFinal(p, 5, p.size - 5).also { rx = ctr }
            } catch (e: Exception) {
                null
            }
        }
    }
}
