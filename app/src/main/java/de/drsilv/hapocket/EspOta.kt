package de.drsilv.hapocket

import android.content.Context

/**
 * Update der Zigbee-Firmware auf dem ESP32-C6 über Bluetooth statt Kabel (ab Firmware-Stand 3).
 *
 * Ablauf: Zigbee2MQTT anhalten (der ESP nimmt nur eine Bluetooth-Verbindung an) → anmelden →
 * Stand prüfen → App-Image übertragen ([BleLink.otaUpdate]) → ESP startet neu → wieder anmelden.
 * Mit dieser Anmeldung behält der ESP das neue Image; käme sie nicht zustande und startete der ESP
 * neu, nimmt sein Bootloader von selbst wieder das alte (Rollback). Danach Zigbee wieder starten.
 *
 * Ältere Stände (1 und 2, z. B. fest verbaute ESPs) haben keinen zweiten Platz und keinen
 * Update-Befehl. Für sie wird das Update gar nicht erst angeboten; sie laufen unverändert weiter.
 */
object EspOta {
    const val MIN_REV = 3

    @Volatile var busy = false
        private set

    private fun log(s: String) = AppLog.i("ESP: $s")

    fun image(ctx: Context): ByteArray? = try {
        ctx.assets.open(EspFlasher.APP_ASSET).use { it.readBytes() }
    } catch (_: Exception) { null }

    /** Kann der verbundene ESP über Bluetooth aktualisiert werden? (Stand bekannt aus der letzten Anmeldung) */
    fun possible(ctx: Context): Boolean =
        BleLink.fwRev >= MIN_REV && EspBridge.bleMac(ctx) != null && !EspFlasher.busy

    /** Kompletter Ablauf. Läuft in einem eigenen Thread. */
    fun run(ctx: Context) {
        if (busy || EspFlasher.busy) { log("Update läuft bereits"); return }
        // Während der Probezeit einer neuen Zigbee2MQTT-Version würde die Pause als Fehlstart zählen
        if (Z2mUpdate.busy) { log("Zigbee2MQTT wird gerade aktualisiert – bitte danach noch einmal"); return }
        busy = true
        val z = Zigbee.current
        val wasRunning = z?.running == true
        try {
            val mac = EspBridge.bleMac(ctx) ?: throw BleLink.OtaFailed("kein ESP per Bluetooth eingerichtet")
            val img = image(ctx) ?: throw BleLink.OtaFailed("Firmware fehlt in der App")
            if (img.size < 1024 || img[0] != 0xE9.toByte()) throw BleLink.OtaFailed("Firmware in der App ist kein gültiges Image")
            log("Update über Bluetooth: Firmware ${EspFlasher.FW_VERSION} (${img.size / 1024} kB)")

            if (wasRunning && z != null) {
                log("Zigbee wird für das Update kurz angehalten")
                z.stop()
                val end = System.currentTimeMillis() + 90_000
                while (z.running && System.currentTimeMillis() < end) Thread.sleep(300)
                // Solange noch jemand mit dem ESP spricht, nicht anfangen (er nimmt nur eine Verbindung an)
                if (z.running) throw BleLink.OtaFailed("Zigbee ließ sich nicht anhalten")
                Thread.sleep(1000)
            }

            val key = EspBridge.loadOrCreateKey(ctx)
            val link = BleLink(ctx, mac, key) {}
            try {
                link.start()
                if (!link.awaitReady(45_000)) throw BleLink.OtaFailed("ESP per Bluetooth nicht erreichbar")
                val rev = link.awaitVersion(8_000)
                if (rev < MIN_REV) throw BleLink.OtaFailed(
                    "Firmware-Stand $rev auf dem ESP kann kein Update über Bluetooth – dafür einmal per USB flashen " +
                        "(nicht nötig: ältere Stände laufen normal weiter)")
                log("Übertrage … (dauert etwa 1–3 Minuten, Zigbee ist so lange aus)")
                val t0 = System.currentTimeMillis()
                link.otaUpdate(img) { pct -> log("  … $pct %") }
                log("Übertragen und vom ESP geprüft (${(System.currentTimeMillis() - t0) / 1000} s) – ESP startet mit der neuen Firmware")
            } finally {
                link.close()
            }

            // Wieder anmelden: damit bestätigt der ESP das neue Image (sonst Rollback beim nächsten Neustart)
            Thread.sleep(2000)
            val probe = BleLink(ctx, mac, key) {}
            try {
                probe.start()
                if (probe.awaitReady(60_000)) {
                    val rev = probe.awaitVersion(8_000)
                    val slot = if (BleLink.fwSlot >= 0) ", Platz ota_${BleLink.fwSlot}" else ""
                    log("FERTIG – ESP läuft mit ${BleLink.fwVersion ?: "?"} (Stand $rev$slot) und hat das neue Image übernommen.")
                } else {
                    AppLog.e("ESP: nach dem Update per Bluetooth nicht erreichbar. Beim nächsten Neustart (z. B. Strom kurz weg) " +
                        "nimmt er von selbst wieder die alte Firmware.")
                }
            } finally {
                probe.close()
            }
        } catch (e: BleLink.OtaFailed) {
            AppLog.e("ESP: Update über Bluetooth fehlgeschlagen – ${e.message}. Die bisherige Firmware bleibt.")
        } catch (e: Exception) {
            AppLog.e("ESP: Update über Bluetooth fehlgeschlagen", e)
        } finally {
            busy = false
            if (wasRunning && z != null) {
                // start() tut nichts, solange der alte Lauf noch ausläuft – sonst bliebe Zigbee danach aus
                val end = System.currentTimeMillis() + 120_000
                while (z.running && System.currentTimeMillis() < end) Thread.sleep(300)
                log("Zigbee startet wieder")
                z.start()
            }
        }
    }
}
