package de.drsilv.hapocket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Z2mProbationTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun ueberstehtNeustartDerApp() {
        Z2mProbation(tmp.root).begin("2.14.4", "alpine")
        assertEquals("2.14.4" to "alpine", Z2mProbation(tmp.root).pending("2.14.4"))
    }

    @Test fun bestandenHeisstKeinRueckfall() {
        val m = Z2mProbation(tmp.root)
        m.begin("2.14.4", "2.13.0"); m.end()
        assertNull(m.pending("2.14.4"))
    }

    @Test fun nieUmgeschaltet() {
        // App ging zwischen Vermerk und Umschalten aus: es läuft noch die vorige Version
        val m = Z2mProbation(tmp.root)
        m.begin("2.14.4", "alpine")
        assertNull(m.pending(null))
        assertFalse(File(tmp.root, "probation").exists())
    }

    @Test fun unvollstaendigerVermerk() {
        File(tmp.root, "probation").writeText("2.14.4")
        assertNull(Z2mProbation(tmp.root).pending("2.14.4"))
    }
}
