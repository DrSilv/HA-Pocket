package de.drsilv.hapocket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnoseRedactTest {
    @Test fun versteckt_private_angaben() {
        val s = Diagnose.redact(
            "HA unter http://192.168.1.50:8123, ESP 02:11:22:33:44:55, Gerät 0x00124b0001abcdef, " +
                "Mail max@example.org, IPv6 fe80:0:0:0:1c2d:3e4f:5a6b:7c8d"
        )
        assertFalse(s.contains("192.168.1.50"))
        assertFalse(s.contains("02:11:22"))
        assertFalse(s.contains("00124b0001ab"))
        assertFalse(s.contains("max@example.org"))
        assertFalse(s.contains("1c2d:3e4f"))
        assertTrue(s.contains("0x…cdef")) // Ende der Zigbee-Kennung bleibt zum Zuordnen
    }

    @Test fun laesst_technisches_stehen() {
        val text = "Firmware 1.5.0.80, Stack 3.15.0.0, http://127.0.0.1:8123, HA 2026.11.3, " +
            "/node_modules/.pnpm/zigbee-herdsman@10.1.0/node_modules"
        assertEquals(text, Diagnose.redact(text))
    }
}
