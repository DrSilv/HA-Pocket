package de.drsilv.hapocket

/**
 * Erkennt, ob der ESP neu gestartet ist, während Zigbee2MQTT schon lief (Stromaussetzer, Absturz).
 * Zigbee2MQTT merkt das über Bluetooth nicht und stünde sonst still, obwohl die Verbindung wieder steht.
 *
 * Grundlage ist die Laufzeit, die der ESP bei jeder Verbindung mitschickt. Neustarts, die Zigbee2MQTT beim
 * Starten selbst auslöst, liegen vor seinem „started“ und zählen deshalb nicht.
 */
object EspReboot {
    private const val TOLERANCE_MS = 3_000L   // die Laufzeit kommt nur in ganzen Sekunden

    /**
     * Alle Zeiten in ms seit dem Gerätestart (SystemClock.elapsedRealtime – springt nicht mit der Uhrzeit).
     * [z2mStartedAt] = 0: Zigbee2MQTT ist gerade nicht fertig gestartet.
     */
    fun missedByZ2m(now: Long, espUptimeSec: Long, z2mStartedAt: Long): Boolean =
        z2mStartedAt > 0 && now - espUptimeSec * 1000 > z2mStartedAt + TOLERANCE_MS
}
