package de.drsilv.hapocket

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SemverTest {
    @Test fun vergleich() {
        assertTrue(Semver.compare("2.14.4", "2.11.0") > 0)
        assertTrue(Semver.compare("2.9.0", "2.10.0") < 0)
        assertTrue(Semver.compare("2.14.4", "2.14.4") == 0)
    }

    @Test fun nodeBereichVonZigbee2mqtt() {
        val r = "^22.2.0 || ^24 || <=26.2"
        assertTrue(Semver.satisfies("24.11.1", r))
        assertTrue(Semver.satisfies("22.2.0", r))
        assertTrue(Semver.satisfies("26.2.5", r))
        assertTrue(Semver.satisfies("25.0.0", r))   // <=26.2 deckt auch 25 ab
        assertFalse(Semver.satisfies("26.3.0", r))
        assertTrue(Semver.satisfies("20.5.0", ">=20.0.0 <25"))
        assertFalse(Semver.satisfies("25.0.0", ">=20.0.0 <25"))
    }
}
