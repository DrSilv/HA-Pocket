package de.drsilv.hapocket

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Prüft die Verschlüsselung der Bluetooth-Strecke: Handy-Seite gegen eine nachgestellte ESP-Seite. */
class LinkCryptoTest {

    private val key = ByteArray(32) { (it * 7 + 1).toByte() }
    private val nonceE = ByteArray(16) { (0xA0 + it).toByte() }
    private val nonceP = ByteArray(16) { (0x50 + it).toByte() }

    private fun phone(k: ByteArray = key) = LinkCrypto.Session(k, nonceE, nonceP, 'P', 'E')
    private fun esp(k: ByteArray = key) = LinkCrypto.Session(k, nonceE, nonceP, 'E', 'P')

    @Test fun hinUndZurueck() {
        val p = phone(); val e = esp()
        val msg = "DE AD Zigbee".toByteArray()
        assertArrayEquals(msg, e.open(p.seal(msg, 0, msg.size)))
        assertArrayEquals(msg, p.open(e.seal(msg, 0, msg.size)))
    }

    @Test fun paketAufbau() {
        val msg = ByteArray(40) { it.toByte() }
        val pkt = phone().seal(msg, 0, msg.size)
        assertEquals(msg.size + LinkCrypto.OVERHEAD, pkt.size)
        assertEquals(0x02, pkt[0].toInt())
        // erster Zähler ist 1, niedrigstes Byte zuerst
        assertArrayEquals(byteArrayOf(1, 0, 0, 0), pkt.copyOfRange(1, 5))
        // der Inhalt steht nicht im Klartext drin
        assertFalse(pkt.copyOfRange(5, 5 + msg.size).contentEquals(msg))
    }

    @Test fun teilbereichWirdVerschluesselt() {
        val buf = "xxHALLOyy".toByteArray()
        assertArrayEquals("HALLO".toByteArray(), esp().open(phone().seal(buf, 2, 5)))
    }

    @Test fun veraendertesPaketWirdAbgelehnt() {
        val p = phone()
        val msg = "schalte an".toByteArray()
        for (pos in listOf(0, 1, 6, msg.size + 10)) {
            val pkt = p.seal(msg, 0, msg.size)
            pkt[pos] = (pkt[pos].toInt() xor 0x01).toByte()
            assertNull("Byte $pos verändert", esp().open(pkt))
        }
    }

    @Test fun wiederholtesPaketWirdAbgelehnt() {
        val p = phone(); val e = esp()
        val msg = "einmal".toByteArray()
        val first = p.seal(msg, 0, msg.size)
        val second = p.seal(msg, 0, msg.size)
        assertNotNull(e.open(first))
        assertNull("gleiches Paket noch einmal", e.open(first))
        assertNotNull(e.open(second))
        assertNull("älteres Paket nach neuerem", e.open(first))
    }

    @Test fun falscherSchluesselWirdAbgelehnt() {
        val other = ByteArray(32) { 9 }
        val msg = "geheim".toByteArray()
        assertNull(esp(other).open(phone().seal(msg, 0, msg.size)))
    }

    @Test fun eigenesPaketKommtNichtZurueck() {
        // Ein Paket Handy->ESP darf nicht als Paket ESP->Handy durchgehen (Richtung steckt in der Nonce)
        val p = phone()
        val msg = "richtung".toByteArray()
        assertNull(p.open(p.seal(msg, 0, msg.size)))
    }

    @Test fun nachweisHaengtAnSchluesselUndZufallszahlen() {
        val a = LinkCrypto.proof(key, nonceE, nonceP)
        assertEquals(32, a.size)
        assertArrayEquals(a, LinkCrypto.proof(key, nonceE, nonceP))
        assertFalse(a.contentEquals(LinkCrypto.proof(ByteArray(32) { 9 }, nonceE, nonceP)))
        assertFalse(a.contentEquals(LinkCrypto.proof(key, nonceP, nonceE)))
    }

    @Test fun steuerbefehlHatEigenenTypUndZaehltMit() {
        val p = phone()
        val rst = "RST".toByteArray()
        val ctrl = p.seal(rst, 0, rst.size, LinkCrypto.T_CTRL)
        assertEquals(0x05, ctrl[0].toInt())
        assertEquals(rst.size + LinkCrypto.OVERHEAD, ctrl.size)
        // Steuerbefehle sind keine Daten: open() (nur Typ 0x02) nimmt sie nicht an
        assertNull(esp().open(ctrl))
        // und sie verbrauchen einen Zählerstand – das nächste Datenpaket hat Zähler 2
        val data = p.seal(rst, 0, rst.size)
        assertArrayEquals(byteArrayOf(2, 0, 0, 0), data.copyOfRange(1, 5))
    }

    @Test fun neueSitzungNeuerSchluessel() {
        val msg = "sitzung".toByteArray()
        val pkt = phone().seal(msg, 0, msg.size)
        val otherSession = LinkCrypto.Session(key, ByteArray(16) { 1 }, nonceP, 'E', 'P')
        assertNull(otherSession.open(pkt))
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /**
     * Feste Prüfwerte – dieselben prüft die Firmware in firmware/test/crypto_test.cpp (läuft im CI).
     * Stimmen beide, rechnen App und ESP gleich. Diese Werte nie ändern: fest verbaute ESPs
     * werden nicht neu geflasht, die App muss mit ihnen weiter sprechen können.
     */
    @Test fun festeWerteWieFirmware() {
        assertEquals("315ea8fbe74e9c06d07b2469be0acff036a8bf2aa3d69cae63e9391093a04013", hex(LinkCrypto.proof(key, nonceE, nonceP)))
        val p = phone()
        val hallo = "HALLO ESP".toByteArray()
        assertEquals("020100000065b15095db6df83bd30b58d7c6a12eb646a8f7751a8df47837", hex(p.seal(hallo, 0, hallo.size)))
        val ver = "VER".toByteArray()
        assertEquals("05020000003dcf5d500da2334fe1effb8a58fd95501ada97", hex(p.seal(ver, 0, ver.size, LinkCrypto.T_CTRL)))
        val e = esp()
        val antwort = "HALLO HANDY".toByteArray()
        assertEquals("0201000000e952561cf54e00b1611d6138ca0198b7ab8c071e7f076cc8a36acd", hex(e.seal(antwort, 0, antwort.size)))
    }
}
