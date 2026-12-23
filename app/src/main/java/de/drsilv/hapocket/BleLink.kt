package de.drsilv.hapocket

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Bluetooth-LE-Verbindung zum ESP32-C6 (serieller Dienst "Nordic UART").
 * Verbindet gezielt mit einer bekannten Adresse (kein Suchen, daher keine Standort-Berechtigung)
 * und verbindet nach jedem Abriss von selbst neu – z. B. wenn der ESP nach einem Reset neu startet.
 *
 * Sicherheit: Anmeldung mit dem gemeinsamen Schlüssel und Verschlüsselung aller Daten
 * (AES-256-GCM). Das Protokoll ist in firmware/main/ble_link.cpp beschrieben.
 */
@SuppressLint("MissingPermission")
class BleLink(
    private val ctx: Context,
    private val mac: String,
    private val key: ByteArray,
    /** Nach jeder Anmeldung: Laufzeit des ESP in Sekunden. Sehr alte Firmware schickt sie nicht – dann kein Aufruf. */
    private val onUptime: (Long) -> Unit = {},
    private val onData: (ByteArray) -> Unit,
) {
    companion object {
        private val SVC = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
        private val RX = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")   // Handy -> ESP
        private val TX = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")   // ESP -> Handy
        private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        /** Für die Anzeige in Home Assistant: steht die angemeldete Verbindung zum ESP? */
        @Volatile var connected = false
            private set

        /**
         * Stand der Firmware auf dem ESP: 0 = noch unbekannt, 1 = alte Firmware (meldet keine Version,
         * kennt "VER" nicht), ab 2 = was der ESP meldet. Alte Firmware läuft ganz normal weiter –
         * fest verbaute ESPs werden nicht neu geflasht.
         */
        @Volatile var fwRev = 0
            private set
        @Volatile var fwVersion: String? = null
            private set
        /** Laufender App-Platz auf dem ESP (0 = ota_0, 1 = ota_1), -1 = unbekannt. Meldet erst Stand 3. */
        @Volatile var fwSlot = -1
            private set

        private const val T_HELLO = 0x01
        private const val T_DATA = 0x02
        private const val T_AUTH = 0x03
        private const val T_OK = 0x04
        private const val T_VERSION = 0x07
        private const val T_OTA_DATA = 0x08   // ab Stand 3
        private const val T_OTA_ACK = 0x09
        private const val VER_WAIT_MS = 6_000L

        // Antworten auf das Update über Bluetooth (siehe firmware/main/ble_link.cpp, Abschnitt OTA)
        private const val OTA_OK = 0
        private const val OTA_GAP = 6
        private fun otaStatusText(st: Int) = when (st) {
            1 -> "kein freier zweiter Platz (Firmware vor Stand 3?)"
            2 -> "Firmware zu groß für den Platz"
            3 -> "Schreibfehler im Flash"
            4 -> "Prüfsumme stimmt nicht"
            5 -> "Image ungültig"
            7 -> "kein Update begonnen"
            else -> "Code $st"
        }
    }

    class OtaFailed(msg: String) : Exception(msg)

    private val otaAcks = LinkedBlockingQueue<ByteArray>()

    private fun le32(v: Int) = byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte(), ((v shr 16) and 0xFF).toByte(), ((v shr 24) and 0xFF).toByte())
    private fun u32(p: ByteArray, o: Int) = (0..3).fold(0) { acc, k -> acc or ((p[o + k].toInt() and 0xFF) shl (8 * k)) }

    private fun sendCtrl(s: LinkCrypto.Session, b: ByteArray): Boolean = rawWrite(s.seal(b, 0, b.size, LinkCrypto.T_CTRL))

    /** Wartet nach der Anmeldung auf die Antwort auf "VER". Gibt den Stand zurück (1 = alte Firmware). */
    fun awaitVersion(timeoutMs: Long): Int {
        val end = System.currentTimeMillis() + timeoutMs
        while (!verAnswered && !closed && System.currentTimeMillis() < end) Thread.sleep(100)
        return if (verAnswered) fwRev else 1
    }

    /**
     * Spielt ein App-Image über Bluetooth auf den ESP (ab Stand 3). Wirft [OtaFailed]. Nach dem
     * Erfolg startet der ESP mit dem neuen Image neu; die Verbindung reißt dabei ab.
     */
    fun otaUpdate(img: ByteArray, progress: (Int) -> Unit) {
        val s = session ?: throw OtaFailed("keine Verbindung zum ESP")
        if (!ready) throw OtaFailed("keine Verbindung zum ESP")
        val sha = MessageDigest.getInstance("SHA-256").digest(img)
        otaAcks.clear()
        if (!sendCtrl(s, "OTB".toByteArray(Charsets.US_ASCII) + le32(img.size) + sha)) throw OtaFailed("Bluetooth-Verbindung weg")
        val b = otaAcks.poll(20, TimeUnit.SECONDS) ?: throw OtaFailed("ESP antwortet nicht auf den Update-Beginn")
        if ((b[1].toInt() and 0xFF) != OTA_OK) throw OtaFailed(otaStatusText(b[1].toInt() and 0xFF))

        // Gleitendes Fenster: höchstens ~10 Pakete unbestätigt (der ESP puffert 20). Verliert er
        // eines, meldet er eine Lücke mit dem Versatz, ab dem es weitergehen muss.
        val chunk = (mtu - 3 - LinkCrypto.OVERHEAD - 4).coerceIn(16, 219)
        val window = 10 * chunk
        var acked = 0
        var sent = 0
        var rewound = -1
        var stalls = 0
        var lastPct = -1
        while (acked < img.size) {
            while (sent < img.size && sent - acked < window) {
                val n = minOf(chunk, img.size - sent)
                val pl = le32(sent) + img.copyOfRange(sent, sent + n)
                if (closed || !ready || !rawWrite(s.seal(pl, 0, pl.size, T_OTA_DATA))) throw OtaFailed("Bluetooth-Verbindung während des Updates abgerissen")
                sent += n
            }
            val a = otaAcks.poll(3, TimeUnit.SECONDS)
            if (a == null) {
                if (++stalls > 10) throw OtaFailed("ESP bestätigt nicht mehr (bei ${acked / 1024} kB)")
                sent = acked   // alles Unbestätigte noch einmal
                continue
            }
            stalls = 0
            if (a.size < 6) continue
            val st = a[1].toInt() and 0xFF
            val next = u32(a, 2)
            when (st) {
                OTA_OK -> if (next > acked) acked = next
                OTA_GAP -> {
                    if (next >= acked) acked = next
                    if (next != rewound) { sent = next; rewound = next }
                }
                else -> throw OtaFailed(otaStatusText(st))
            }
            val pct = acked * 100 / img.size
            if (pct / 10 != lastPct / 10) { lastPct = pct; progress(pct) }
        }

        otaAcks.clear()
        if (!sendCtrl(s, "OTE".toByteArray(Charsets.US_ASCII))) throw OtaFailed("Bluetooth-Verbindung weg")
        val end = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < end) {
            val e = otaAcks.poll(1, TimeUnit.SECONDS) ?: continue
            if (e.size < 6) continue
            val st = e[1].toInt() and 0xFF
            if (st == OTA_GAP) continue                     // Nachzügler von wiederholten Paketen
            if (st == OTA_OK && u32(e, 2) == img.size) return
            throw OtaFailed(otaStatusText(st))
        }
        throw OtaFailed("ESP bestätigt den Abschluss nicht")
    }

    @Volatile private var closed = false
    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var rx: BluetoothGattCharacteristic? = null
    @Volatile private var ready = false           // angemeldet, Daten dürfen fließen
    @Volatile private var mtu = 23
    private var fails = 0
    private val writeDone = Semaphore(0)
    private val lock = Object()
    private val main = Handler(Looper.getMainLooper())

    // Sitzung
    @Volatile private var session: LinkCrypto.Session? = null
    private var helloTimeout: Runnable? = null
    @Volatile private var espUptime: Long? = null   // aus der Begrüßung, gilt erst nach der Anmeldung

    fun start() = connect()

    private fun connect() {
        if (closed) return
        val ad = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        if (ad == null || !ad.isEnabled) {
            AppLog.i("Zigbee: Bluetooth ist aus – bitte am Handy einschalten")
            main.postDelayed({ connect() }, 5000)
            return
        }
        if (fails % 10 == 0) AppLog.i("Zigbee: verbinde per Bluetooth mit $mac …")
        try {
            gatt = ad.getRemoteDevice(mac).connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE)
        } catch (e: Exception) {
            AppLog.e("Zigbee: Bluetooth-Verbindung nicht möglich", e)
            fails++
            main.postDelayed({ connect() }, 5000)
        }
    }

    private fun retry(g: BluetoothGatt) {
        ready = false
        connected = false
        session = null
        rx = null
        helloTimeout?.let { main.removeCallbacks(it) }
        try { g.close() } catch (_: Exception) {}
        gatt = null
        fails++
        if (!closed) main.postDelayed({ connect() }, 300)
    }

    /** Roh-Paket zum ESP (ein BLE-Paket). Wartet, bis Android es angenommen hat. */
    @Synchronized private fun rawWrite(pkt: ByteArray): Boolean {
        var busy = 0
        while (!closed) {
            val g = gatt ?: return false
            val r = rx ?: return false
            @Suppress("DEPRECATION")
            r.value = pkt
            writeDone.drainPermits()
            @Suppress("DEPRECATION")
            val t0 = System.nanoTime()
            if (g.writeCharacteristic(r)) {
                val ok = writeDone.tryAcquire(2, TimeUnit.SECONDS)
                val ms = (System.nanoTime() - t0) / 1_000_000
                wCount++; wSumMs += ms; if (ms > wMaxMs) wMaxMs = ms
                if (!ok) wTimeouts++
                return true
            }
            wBusy++
            if (++busy > 100) return false
            Thread.sleep(20)
        }
        return false
    }

    /** Alle 30 s die Messwerte des ESP abfragen (Dauer der Sendeaufträge je Zielgerät). */
    private val statsTick: Runnable = object : Runnable {
        override fun run() {
            if (closed) return
            val s = session
            if (ready && s != null) {
                Thread({
                    try {
                        val sta = "STA".toByteArray(Charsets.US_ASCII)
                        rawWrite(s.seal(sta, 0, sta.size, LinkCrypto.T_CTRL))
                    } catch (_: Exception) {}
                }, "ble-stats").start()
            }
            main.postDelayed(this, 30_000)
        }
    }

    private fun logStats(p: ByteArray) {
        fun u16(o: Int) = (p[o].toInt() and 0xFF) or ((p[o + 1].toInt() and 0xFF) shl 8)
        if (p.size < 10) return
        val n = p[9].toInt() and 0xFF
        val sb = StringBuilder("Zigbee-Messung: Bluetooth-Takt %.1f ms, Puffer max %d B, verworfen %d, gleichzeitig offen max %d".format(u16(1) * 1.25, u16(3), u16(5), u16(7)))
        for (i in 0 until n) {
            val o = 10 + i * 11
            if (o + 11 > p.size) break
            sb.append(" | Ziel …%04x: %d Aufträge, %d Fehler%s, Mittel %d ms, max %d ms".format(
                u16(o), u16(o + 2), u16(o + 4),
                if (u16(o + 4) > 0) " (Code 0x%02x)".format(p[o + 10].toInt() and 0xFF) else "",
                u16(o + 6), u16(o + 8)))
        }
        if (n > 0) AppLog.i(sb.toString())
        AppLog.i("Zigbee-Messung App: %d Pakete zum ESP, Mittel %d ms, max %d ms, ohne Android-Bestätigung %d, beschäftigt %d | %d Pakete vom ESP".format(
            wCount, if (wCount > 0) wSumMs / wCount else 0, wMaxMs, wTimeouts, wBusy, rCount))
        wCount = 0; wSumMs = 0; wMaxMs = 0; wTimeouts = 0; wBusy = 0; rCount = 0
    }

    /**
     * Nach der Anmeldung einmal nach der Firmware-Version fragen. Alte Firmware antwortet nicht
     * (unbekannte Befehle verwirft sie still) – dann gilt sie nach [VER_WAIT_MS] als Stand 1.
     */
    @Volatile private var verAnswered = false

    private val versionTimeout = Runnable {
        if (!verAnswered && ready) {
            if (fwRev != 1) AppLog.i("Zigbee: ESP meldet keine Version – ältere Firmware (Stand 1), läuft normal weiter")
            fwRev = 1; fwVersion = null
        }
    }

    private fun askVersion() {
        main.removeCallbacks(versionTimeout)
        verAnswered = false
        val s = session ?: return
        Thread({
            try {
                Thread.sleep(500)
                val ver = "VER".toByteArray(Charsets.US_ASCII)
                rawWrite(s.seal(ver, 0, ver.size, LinkCrypto.T_CTRL))
            } catch (_: Exception) {}
        }, "ble-ver").start()
        main.postDelayed(versionTimeout, VER_WAIT_MS)
    }

    /** Antwort auf "VER": [0x07][Stand u8][Länge u8][Version als Text] */
    private fun onVersion(p: ByteArray) {
        if (p.size < 3) return
        val n = (p[2].toInt() and 0xFF).coerceAtMost(p.size - 3)
        val rev = p[1].toInt() and 0xFF
        val text = String(p, 3, n, Charsets.US_ASCII)
        main.removeCallbacks(versionTimeout)
        verAnswered = true
        // ab Stand 3 folgt der laufende App-Platz (0/1, 0xFF = unbekannt)
        val slot = if (p.size > 3 + n) (p[3 + n].toInt() and 0xFF).let { if (it == 0xFF) -1 else it } else -1
        if (rev != fwRev || text != fwVersion) AppLog.i("Zigbee: ESP-Firmware $text (Stand $rev)")
        if (slot >= 0 && slot != fwSlot) AppLog.i("Zigbee: ESP läuft aus Platz ota_$slot")
        fwRev = rev; fwVersion = text; fwSlot = slot
    }

    /** Diagnose aus der Begrüßung: Startzähler, Grund des letzten Starts, Laufzeit. */
    private fun logEspInfo(p: ByteArray) {
        fun u32(o: Int) = (0..3).fold(0L) { acc, k -> acc or ((p[o + k].toLong() and 0xFF) shl (8 * k)) }
        val boots = u32(17)
        val reason = p[21].toInt() and 0xFF
        val up = u32(22)
        espUptime = up
        val why = when (reason) {
            1 -> "Strom an"; 3 -> "Neustart per Software"; 4 -> "ABSTURZ (Panic)"
            5 -> "Wachhund (Interrupt)"; 6 -> "Wachhund (Task)"; 7 -> "Wachhund"
            9 -> "Unterspannung"; 11 -> "USB"; 12 -> "JTAG"; 15 -> "CPU blockiert"
            else -> "Code $reason"
        }
        AppLog.i("Zigbee: ESP-Start Nr. $boots, Grund: $why, läuft seit $up s")
    }

    /** Begrüßung des ESP: mit dem Schlüssel antworten und den Sitzungsschlüssel ableiten. */
    private fun onHello(nonceE: ByteArray) {
        val nonceP = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val proof = LinkCrypto.proof(key, nonceE, nonceP)
        session = LinkCrypto.Session(key, nonceE, nonceP, sendDir = 'P', recvDir = 'E')
        // nicht im Bluetooth-Rückruf blockieren
        Thread({ rawWrite(byteArrayOf(T_AUTH.toByte()) + nonceP + proof) }, "ble-auth").start()
    }

    private fun onPacket(p: ByteArray) {
        if (p.isEmpty()) return
        rCount++
        when (p[0].toInt() and 0xFF) {
            T_HELLO -> if (p.size >= 17 && !ready) {
                espUptime = null
                if (p.size >= 26) logEspInfo(p)
                onHello(p.copyOfRange(1, 17))
            }
            T_OK -> if (session != null && !ready) {
                helloTimeout?.let { main.removeCallbacks(it) }
                fails = 0
                ready = true
                connected = true
                synchronized(lock) { lock.notifyAll() }
                AppLog.i("Zigbee: ESP über Bluetooth verbunden – angemeldet und verschlüsselt (Paketgröße $mtu)")
                main.removeCallbacks(statsTick)
                main.postDelayed(statsTick, 30_000)
                askVersion()
                espUptime?.let(onUptime)
            }
            LinkCrypto.T_CTRL -> if (p.size == 1) resetAck.release()
            0x06 -> logStats(p)
            T_VERSION -> onVersion(p)
            T_OTA_ACK -> otaAcks.offer(p)
            T_DATA -> {
                val s = session ?: return
                if (!ready) return
                onData(s.open(p) ?: return)
            }
        }
    }

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                if (!g.requestMtu(247)) g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                if (ready) AppLog.i("Zigbee: Bluetooth-Verbindung getrennt (Status $status)")
                retry(g)
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, m: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = m
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val s = g.getService(SVC)
            val t = s?.getCharacteristic(TX)
            val r = s?.getCharacteristic(RX)
            val d = t?.getDescriptor(CCCD)
            if (t == null || r == null || d == null) {
                AppLog.e("Zigbee: ESP bietet den Bluetooth-Dienst nicht an (alte Firmware?)")
                g.disconnect()
                return
            }
            r.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            rx = r
            g.setCharacteristicNotification(t, true)
            @Suppress("DEPRECATION")
            d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            if (!g.writeDescriptor(d)) g.disconnect()
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) { g.disconnect(); return }
            // Bluetooth-Takt: Standard "balanced" (30–50 ms, Stand 25.11.). Zum Messen umschaltbar über
            // die Datei files/ble-prio mit Inhalt high (7,5–15 ms), balanced oder low (100–125 ms).
            // Das Handy bestimmt den Takt; der Wunsch der Firmware wird hiermit überschrieben.
            val prio = try { java.io.File(ctx.filesDir, "ble-prio").readText().trim() } catch (_: Exception) { "balanced" }
            val p = when (prio) {
                "high" -> BluetoothGatt.CONNECTION_PRIORITY_HIGH
                "low" -> BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER
                else -> BluetoothGatt.CONNECTION_PRIORITY_BALANCED
            }
            try { g.requestConnectionPriority(p) } catch (_: Exception) {}
            // Jetzt muss der ESP grüßen und unsere Anmeldung bestätigen
            val t = Runnable {
                if (!ready && gatt === g) {
                    AppLog.e("Zigbee: Anmeldung am ESP fehlgeschlagen (falscher Schlüssel oder alte Firmware) – ESP neu flashen")
                    g.disconnect()
                }
            }
            helloTimeout = t
            main.postDelayed(t, 8000)
        }

        // Android 13+
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
            if (ch.uuid == TX) onPacket(value)
        }

        // ältere Android-Versionen
        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val v = ch.value ?: return
            if (ch.uuid == TX) onPacket(v.copyOf())
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            writeDone.release()
        }
    }

    // Messung der Strecke Handy -> ESP (27.11.): Dauer je Paket, Wartezeit-Überläufe, "beschäftigt"
    @Volatile private var wCount = 0
    @Volatile private var wSumMs = 0L
    @Volatile private var wMaxMs = 0L
    @Volatile private var wTimeouts = 0
    @Volatile private var wBusy = 0
    @Volatile private var rCount = 0

    private val resetAck = Semaphore(0)

    /** Wartet, bis die Verbindung steht und angemeldet ist. */
    fun awaitReady(timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (!ready && !closed && System.currentTimeMillis() < end) {
            synchronized(lock) { if (!ready) lock.wait(500) }
        }
        return ready
    }

    /**
     * Startet den ESP neu (Befehl im Bluetooth-Teil der Firmware, wirkt auch, wenn der Zigbee-Teil
     * hängt). true, wenn der ESP den Befehl bestätigt hat. Ältere Firmware kennt ihn nicht → false.
     */
    fun resetEsp(timeoutMs: Long = 15_000): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (!ready && !closed && System.currentTimeMillis() < end) {
            synchronized(lock) { if (!ready) lock.wait(500) }
        }
        val s = session ?: return false
        if (!ready) return false
        resetAck.drainPermits()
        val rst = "RST".toByteArray(Charsets.US_ASCII)
        if (!rawWrite(s.seal(rst, 0, rst.size, LinkCrypto.T_CTRL))) return false
        return resetAck.tryAcquire(3, TimeUnit.SECONDS)
    }

    /** Schickt Bytes zum ESP. Ist gerade keine Verbindung da, wird kurz gewartet und sonst verworfen. */
    fun write(b: ByteArray, len: Int) {
        var off = 0
        while (off < len && !closed) {
            if (!ready) {
                synchronized(lock) { if (!ready) lock.wait(5000) }
                if (!ready) return
            }
            val s = session ?: return
            val n = minOf(len - off, mtu - 3 - LinkCrypto.OVERHEAD)
            if (n <= 0) return
            if (!rawWrite(s.seal(b, off, n))) return
            off += n
        }
    }

    fun close() {
        closed = true
        connected = false
        main.removeCallbacks(statsTick)
        main.removeCallbacks(versionTimeout)
        ready = false
        session = null
        helloTimeout?.let { main.removeCallbacks(it) }
        synchronized(lock) { lock.notifyAll() }
        val g = gatt
        gatt = null
        try { g?.disconnect() } catch (_: Exception) {}
        try { g?.close() } catch (_: Exception) {}
    }
}
