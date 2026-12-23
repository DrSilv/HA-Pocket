package de.drsilv.hapocket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MatterTest {
    @Test fun wlanVorLanUndNieMobilfunk() {
        assertEquals("wlan0", Matter.pickInterface(listOf("rmnet_data0", "eth0", "wlan1", "wlan0")))
        assertEquals("eth0", Matter.pickInterface(listOf("tun0", "eth0", "p2p0")))
        assertNull(Matter.pickInterface(listOf("rmnet_data0", "tun0", "p2p0")))
    }

    /** Die Schnittstelle hat kein Passwort – sie darf nie im WLAN lauschen. */
    @Test fun lauschtNurAufDemGeraet() {
        for (iface in listOf(null, "wlan0")) {
            val c = Matter.serverCommand(iface)
            assertEquals("127.0.0.1", c[c.indexOf("--listen-address") + 1])
            assertEquals(1, c.count { it == "--listen-address" })
        }
        assertFalse("--primary-interface" in Matter.serverCommand(null))
    }

    @Test fun startfehlerVerstaendlich() {
        assertNotNull(Matter.explain("  Caused by: [bind] Cannot bind to {::}:5353 (code EAFNOSUPPORT)"))
        assertNotNull(Matter.explain("Error: listen EADDRINUSE: address already in use 127.0.0.1:5580"))
        assertNull(Matter.explain("NOTICE Runtime Shutting down"))
    }

    @Test fun pausenWachsenBisZehnMinuten() {
        assertEquals(listOf(30L, 60L, 120L, 240L, 480L, 600L, 600L), (0..6).map { Matter.pauseSec(it) })
    }
}
