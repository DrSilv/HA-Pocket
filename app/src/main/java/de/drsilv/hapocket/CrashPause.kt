package de.drsilv.hapocket

/**
 * Pausen zwischen den Neustarts, wenn Home Assistant kurz nach dem Start abstürzt. Erst schnell hintereinander,
 * dann in immer größeren Abständen – aufgegeben wird nie: Oft ist niemand am Gerät, der es wieder starten könnte.
 */
object CrashPause {
    /** Läuft Home Assistant so lange, zählen frühere Abstürze nicht mehr. */
    const val STABLE_S = 300L
    /** Ab so vielen Abstürzen in Folge wird gewarnt und länger gewartet. */
    const val MANY = 5

    /** Sekunden bis zum nächsten Versuch nach [crashes] Abstürzen in Folge (0 = lief vorher stabil). */
    fun seconds(crashes: Int): Long = when {
        crashes < MANY -> 5L * crashes
        crashes == 5 -> 300
        crashes == 6 -> 600
        crashes == 7 -> 1200
        else -> 1800
    }
}
