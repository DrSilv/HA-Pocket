package de.drsilv.hapocket

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EspRebootTest {
    @Test fun stromaussetzerWaehrendZ2mLaeuft() = assertTrue(EspReboot.missedByZ2m(600_000, 5, 100_000))

    @Test fun nurBluetoothAbriss() = assertFalse(EspReboot.missedByZ2m(600_000, 520, 100_000))

    @Test fun neustartBeimStartVonZ2m() = assertFalse(EspReboot.missedByZ2m(101_000, 12, 100_000))

    @Test fun z2mNochNichtGestartet() = assertFalse(EspReboot.missedByZ2m(600_000, 5, 0))

    @Test fun rundungDerLaufzeit() = assertFalse(EspReboot.missedByZ2m(130_900, 30, 100_000))
}
