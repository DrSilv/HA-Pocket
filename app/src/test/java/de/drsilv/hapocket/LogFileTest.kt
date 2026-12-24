package de.drsilv.hapocket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LogFileTest {
    @get:Rule val tmp = TemporaryFolder()
    private val log get() = File(tmp.root, "a.log")
    private val old get() = File(tmp.root, "a.old.log")

    @Test fun bleibtUnterDerGrenze() {
        val f = LogFile(log, old, max = 1000)
        repeat(500) { f.append("Zeile $it mit Umlaut ä") }
        assertTrue(log.length() <= 1000)
        assertTrue(old.length() <= 1000)
        assertEquals("Zeile 499 mit Umlaut ä", log.readLines().last())
        // Nahtlos: die alte Datei hört genau vor der neuen auf
        val all = old.readLines() + log.readLines()
        assertEquals((500 - all.size until 500).map { "Zeile $it mit Umlaut ä" }, all)
    }

    @Test fun zaehltVorhandeneDateiMit() {
        log.writeText("x".repeat(990) + "\n")
        LogFile(log, old, max = 1000).append("neue Zeile")
        assertEquals(991, old.length())
        assertEquals("neue Zeile\n", log.readText())
    }

    @Test fun letzteZeilenAusBeidenDateien() {
        old.writeText("1\n2\n3\n"); log.writeText("4\n5\n")
        assertEquals("3\n4\n5", Diagnose.tail(log, 3, old))
        assertEquals("5", Diagnose.tail(log, 1, old))
        assertEquals("4\n5", Diagnose.tail(log, 10))
        val before = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY)
            assertEquals("(keine Datei)", Diagnose.tail(File(tmp.root, "fehlt"), 10))
            java.util.Locale.setDefault(java.util.Locale.US)
            assertEquals("(no file)", Diagnose.tail(File(tmp.root, "fehlt"), 10))
        } finally { java.util.Locale.setDefault(before) }
    }

    @Test fun grosseDateiNurAmEndeGelesen() {
        log.bufferedWriter().use { w -> repeat(300_000) { w.write("Zeile Nummer $it\n") } }
        val lines = Diagnose.tail(log, 1500).split('\n')
        assertEquals(1500, lines.size)
        assertEquals("Zeile Nummer 298500", lines.first())
        assertEquals("Zeile Nummer 299999", lines.last())
    }

    @Test fun platzFuerEineSchicht() {
        val mb = 1_000_000L
        assertEquals(800 * mb, ImageInstaller.neededForLayer(300 * mb, 0))
        assertEquals(500 * mb, ImageInstaller.neededForLayer(300 * mb, 300 * mb))   // schon geladen
        assertFalse(ImageInstaller.isDiskFull(java.io.IOException("Permission denied")))
        assertTrue(ImageInstaller.isDiskFull(RuntimeException("x", java.io.IOException("write failed: ENOSPC"))))
    }
}
