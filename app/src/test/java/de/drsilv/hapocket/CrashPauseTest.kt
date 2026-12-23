package de.drsilv.hapocket

import org.junit.Assert.assertEquals
import org.junit.Test

class CrashPauseTest {
    @Test fun erstSchnellDannSeltener() {
        assertEquals(listOf(0L, 5L, 10L, 15L, 20L, 300L, 600L, 1200L, 1800L), (0..8).map { CrashPause.seconds(it) })
    }

    @Test fun nieAufgeben() {
        assertEquals(1800L, CrashPause.seconds(1000))
    }
}
