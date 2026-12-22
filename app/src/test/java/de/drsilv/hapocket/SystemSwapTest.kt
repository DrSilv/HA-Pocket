package de.drsilv.hapocket

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class SystemSwapTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir get() = tmp.root
    private val names = listOf("image-env.txt", "install-state.json", "installed.txt")

    private fun f(name: String) = File(dir, name)
    private fun system(folder: String, suffix: String, v: String) {
        f(folder).mkdirs(); File(f(folder), "version").writeText(v)
        names.forEach { f(it + suffix).writeText(v) }
    }
    private fun assertRunning(v: String) {
        assertEquals(v, File(f("rootfs"), "version").readText())
        names.forEach { assertEquals(it, v, f(it).readText()) }
        assertFalse(f("system-swap").exists())
    }
    private fun prepared(): SystemSwap { system("rootfs", "", "alt"); system("rootfs-new", ".new", "neu"); return SystemSwap(dir) }

    @Test fun tauschenUndBestaetigen() {
        val s = prepared()
        s.activate(); assertRunning("neu"); assertTrue(s.hasOld())
        s.confirm(); assertRunning("neu"); assertFalse(s.hasOld())
        assertEquals(setOf("rootfs") + names, dir.list()!!.toSet())
    }

    @Test fun zurueck() {
        val s = prepared()
        s.activate(); s.rollback()
        assertRunning("alt"); assertFalse(s.hasOld())
        assertEquals(setOf("rootfs") + names, dir.list()!!.toSet())
    }

    @Test fun unvollstaendigWirdNichtEingesetzt() {
        val s = prepared(); f("installed.txt.new").delete()
        assertTrue(runCatching { s.activate() }.isFailure)
        s.recover(); assertRunning("alt")
    }

    /** Strom weg an jeder Stelle des Tauschens: danach läuft immer die neue Version, die alte liegt bereit. */
    @Test fun unterbrochenerTausch() {
        val steps = listOf<() -> Unit>(
            { names.forEach { f(it).copyTo(f("$it.old"), true) } },
            { f("rootfs").renameTo(f("rootfs-old")) },
            { f("rootfs-new").renameTo(f("rootfs")) },
            { f(names[0] + ".new").renameTo(f(names[0])) },
            { f(names[1] + ".new").renameTo(f(names[1])) },
            { f(names[2] + ".new").renameTo(f(names[2])) },
        )
        for (n in 0..steps.size) {
            dir.listFiles()!!.forEach { it.deleteRecursively() }
            prepared(); f("system-swap").writeText("new")
            steps.take(n).forEach { it() }
            val s = SystemSwap(dir)
            s.recover(); assertRunning("neu"); assertTrue("Schritt $n", s.hasOld())
            s.rollback(); assertRunning("alt")
        }
    }

    @Test fun unterbrochenerRueckweg() {
        val steps = listOf<() -> Unit>(
            { f("rootfs").renameTo(f("rootfs-trash")) },
            { f("rootfs-old").renameTo(f("rootfs")) },
            { f(names[0] + ".old").renameTo(f(names[0])) },
            { f(names[1] + ".old").renameTo(f(names[1])) },
            { f(names[2] + ".old").renameTo(f(names[2])) },
        )
        for (n in 0..steps.size) {
            dir.listFiles()!!.forEach { it.deleteRecursively() }
            prepared().activate(); f("system-swap").writeText("old")
            steps.take(n).forEach { it() }
            SystemSwap(dir).recover(); assertRunning("alt")
        }
    }

    @Test fun loeschenFolgtKeinenVerknuepfungen() {
        val keep = f("config").apply { mkdirs() }; File(keep, "wichtig").writeText("x")
        val tree = f("rootfs-new").apply { mkdirs() }
        Files.createSymbolicLink(File(tree, "link").toPath(), keep.toPath())
        SystemSwap(dir).dropNew()
        assertFalse(tree.exists()); assertTrue(File(keep, "wichtig").exists())
    }

    @Test fun platzbedarf() {
        val gb = 1024L * 1024 * 1024
        assertFalse(SystemSwap(dir).fits(2 * gb)); assertTrue(SystemSwap(dir).fits(4 * gb))
        f("install-state.json.new").writeText("{}"); assertTrue(SystemSwap(dir).fits(2 * gb))
    }
}
