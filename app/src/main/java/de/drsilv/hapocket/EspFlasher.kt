package de.drsilv.hapocket

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Flasht einen ESP32-C6, der per USB-C am Handy hängt, mit der Zigbee-Koordinator-Firmware.
 *
 * Spricht direkt mit dem fest eingebauten Startprogramm des Chips (ROM-Bootloader, gleiches Protokoll
 * wie esptool). Der C6 hat USB-Serial/JTAG eingebaut; die App schaltet ihn selbst in den Flash-Modus,
 * es müssen keine Knöpfe gedrückt werden.
 *
 * WICHTIG: Hier werden niemals eFuses geschrieben (Secure Boot, Flash-Verschlüsselung). Die eFuses
 * werden nur gelesen (MAC-Adresse).
 */
class EspFlasher(private val ctx: Context, private val custom: Custom? = null) {

    /**
     * Eigene Firmware statt der Zigbee-Firmware, z. B. ein Gerät aus dem ESPHome Builder
     * (firmware.factory.bin, ab 0x0). Dann kein Bluetooth-Schlüssel und Zigbee bleibt, wie es ist.
     */
    class Custom(val file: File, val name: String)

    companion object {
        const val ESP_VID = 0x303A // Espressif

        // Eigene Firmware aus firmware/ (ZBOSS-NCP-Koordinator von busware/tostmann, MIT, plus
        // Bluetooth-Verbindung zum Handy). Komplettes Image ab Adresse 0x0, liegt der App bei.
        val FW_VERSION: String get() = tr("1.5.80 mit Bluetooth", "1.5.80 with Bluetooth")
        /** Stand der mitgelieferten Firmware (HAP_FW_REV in firmware/main/ble_link.cpp). Nur zur Anzeige,
         *  ob ein neuer Stand bereitliegt – die App muss mit jedem älteren Stand weiter funktionieren. */
        const val FW_REV = 2
        private const val FW_ASSET = "zigbee-c6-factory.bin"

        private const val BLOCK = 0x400          // Blockgröße des ROM-Bootloaders beim Schreiben
        private const val KEY_OFFSET = 0x200000L // Partition hap_key (siehe firmware/partitions.csv)
        private const val KEY_SIZE = 0x1000
        private const val MAX_ATTEMPTS = 10
        private const val CHIP_ID_C6 = 13L
        private const val MAGIC_C6 = 0x2CE0806FL

        // Register des ESP32-C6 (nur Wachhunde und MAC, keine eFuse-Schreibzugriffe)
        private const val LP_WDT_BASE = 0x600B1C00L
        private const val WDT_CONFIG0 = LP_WDT_BASE
        private const val WDT_WPROTECT = LP_WDT_BASE + 0x18
        private const val SWD_CONF = LP_WDT_BASE + 0x1C
        private const val SWD_WPROTECT = LP_WDT_BASE + 0x20
        private const val WDT_KEY = 0x50D83AA1L
        private const val SWD_AUTO_FEED = 1L shl 18
        private const val EFUSE_MAC0 = 0x600B0800L + 0x44

        @Volatile var busy = false
            private set

        fun findDevice(ctx: Context): UsbDevice? =
            ctx.getSystemService(UsbManager::class.java).deviceList.values.firstOrNull { it.vendorId == ESP_VID }
    }

    private val usb: UsbManager = ctx.getSystemService(UsbManager::class.java)
    private var conn: UsbDeviceConnection? = null
    private var ctrlIf: UsbInterface? = null
    private var dataIf: UsbInterface? = null
    private var epIn: UsbEndpoint? = null
    private var epOut: UsbEndpoint? = null
    private val asked = HashSet<String>()

    private val inBuf = ByteArray(4096)
    private var inLen = 0
    private var inPos = 0

    /** Falscher oder gesperrter Chip: hier hilft kein neuer Versuch. */
    private class WrongChip(msg: String) : IOException(msg)

    private fun log(s: String) = AppLog.i("ESP: $s")

    /** Kompletter Ablauf. Läuft in einem eigenen Thread. */
    fun run() {
        if (busy) return
        busy = true
        var ok = false
        try {
            Thread.sleep(600) // die Zigbee-Brücke gibt den USB-Anschluss frei, sobald busy gesetzt ist
            val fw = if (custom != null) loadCustom(custom) else loadFirmware()
            log(tr("Suche ESP am USB-Anschluss …", "Looking for an ESP on the USB port …"))
            // Die USB-Strecke hat gelegentlich Aussetzer (ESP antwortet auf einen Befehl nicht).
            // Dann von vorn: neu in den Flash-Modus schalten und alles noch einmal schreiben.
            var attempt = 1
            while (true) {
                try {
                    connect()
                    checkChip()
                    disableWatchdogs()
                    val mac = readMac()
                    val ble = bleMacOf(mac)
                    log(tr("MAC-Adresse: $mac (Bluetooth: $ble)", "MAC address: $mac (Bluetooth: $ble)"))
                    if (custom != null) {
                        guardZigbeeEsp(ble)
                        flash(fw, withKey = false)
                        break
                    }
                    flash(fw)
                    EspBridge.saveBleMac(ctx, ble) // ab jetzt spricht Zigbee per Bluetooth mit genau diesem ESP
                    break
                } catch (e: WrongChip) {
                    throw e
                } catch (e: IOException) {
                    if (attempt >= MAX_ATTEMPTS) throw IOException(tr("${e.message} (nach $attempt Versuchen)", "${e.message} (after $attempt attempts)"))
                    log(tr("Versuch $attempt fehlgeschlagen (${e.message}) – neuer Versuch ${attempt + 1} von $MAX_ATTEMPTS", "Attempt $attempt failed (${e.message}) – trying again, ${attempt + 1} of $MAX_ATTEMPTS"))
                    attempt++
                    close()
                    Thread.sleep(1500)
                }
            }
            log(tr("Starte ESP neu …", "Restarting the ESP …"))
            hardReset()
            if (custom != null) {
                log(tr("FERTIG – „${custom.name}“ ist auf dem ESP32-C6. Er startet jetzt mit der neuen Firmware.", "DONE – “${custom.name}” is on the ESP32-C6. It now starts with the new firmware."))
                return
            }
            log(tr("FERTIG – Zigbee-Firmware $FW_VERSION ist auf dem ESP32-C6.", "DONE – Zigbee firmware $FW_VERSION is on the ESP32-C6."))
            ok = true
        } catch (e: Throwable) {
            AppLog.e(tr("ESP: Flashen fehlgeschlagen", "ESP: flashing failed"), e)
        } finally {
            close()
            busy = false
        }
        if (ok) {
            // Zigbee-Teil einschalten: Mosquitto + Zigbee2MQTT starten und sprechen dann mit dem ESP
            Zigbee.enable(Paths(ctx))
            try { HaService.zigbee(ctx) } catch (e: Exception) { AppLog.e(tr("Zigbee konnte nicht gestartet werden", "Could not start Zigbee"), e) }
        }
    }

    // ---------------------------------------------------------------- Firmware

    /** Die Firmware wird beim Bau der App aus firmware/ erzeugt und liegt der App bei. */
    private fun loadFirmware(): ByteArray {
        val data = try {
            ctx.assets.open(FW_ASSET).use { it.readBytes() }
        } catch (e: IOException) {
            throw IOException(tr("Dieser App-Version liegt keine Firmware bei", "This app version does not include any firmware"))
        }
        // ESP-Images beginnen mit 0xE9; alles andere wäre eine kaputte Datei
        if (data.size < 100_000 || (data[0].toInt() and 0xFF) != 0xE9) throw IOException(tr("Beigelegte Firmware ist ungültig", "Included firmware is invalid"))
        log(tr("Firmware bereit (${data.size / 1024} kB, Kennung ${sha256(data).take(12)})", "Firmware ready (${data.size / 1024} kB, ID ${sha256(data).take(12)})"))
        return data
    }

    /** Firmware aus dem ESPHome Builder (oder einer anderen Quelle) prüfen und laden. */
    private fun loadCustom(c: Custom): ByteArray {
        val data = try { c.file.readBytes() } catch (e: IOException) { throw IOException(tr("Firmware-Datei nicht lesbar: ${e.message}", "Cannot read the firmware file: ${e.message}")) }
        if (data.size < 50_000 || (data[0].toInt() and 0xFF) != 0xE9) throw WrongChip(tr("„${c.name}“: keine gültige Firmware-Datei", "“${c.name}”: not a valid firmware file"))
        // Im Kopf des Bootloaders steht, für welchen Chip gebaut wurde (Byte 12–13, 13 = ESP32-C6).
        // Firmware für einen anderen Chip würde den ESP nicht starten lassen.
        val chip = (data[12].toInt() and 0xFF) or ((data[13].toInt() and 0xFF) shl 8)
        if (chip.toLong() != CHIP_ID_C6) throw WrongChip(tr("„${c.name}“ ist nicht für den ESP32-C6 gebaut (Chip-Kennung $chip). ", "“${c.name}” was not built for the ESP32-C6 (chip ID $chip). ") +
            tr("Flashen per USB aus der App geht bisher nur mit dem ESP32-C6.", "Flashing via USB from the app only works with the ESP32-C6 so far."))
        log(tr("Firmware „${c.name}“ bereit (${data.size / 1024} kB, Kennung ${sha256(data).take(12)})", "Firmware “${c.name}” ready (${data.size / 1024} kB, ID ${sha256(data).take(12)})"))
        return data
    }

    /**
     * Nie aus Versehen den Zigbee-ESP überschreiben (er hängt oft zum Laden am selben USB-Anschluss).
     * Erkannt wird er an seiner Bluetooth-Adresse, die beim Zigbee-Flashen gespeichert wurde.
     */
    private fun guardZigbeeEsp(ble: String) {
        if (!Zigbee.enabled(Paths(ctx))) return
        val zig = EspBridge.bleMac(ctx)
        if (zig == null) throw WrongChip(tr("Zigbee läuft über USB – zur Sicherheit wird hier nichts überschrieben. ", "Zigbee runs via USB – to be safe, nothing is overwritten here. ") +
            tr("Bitte den Zigbee-ESP abstecken und nur den neuen ESP anschließen.", "Please unplug the Zigbee ESP and connect only the new ESP."))
        if (zig.equals(ble, ignoreCase = true)) throw WrongChip(tr("Das ist dein Zigbee-ESP – Abbruch, nichts geschrieben. ", "This is your Zigbee ESP – cancelled, nothing was written. ") +
            tr("Bitte den ESP anstecken, der „${custom?.name}“ bekommen soll.", "Please plug in the ESP that should get “${custom?.name}”."))
    }

    /** Bluetooth-Adresse des ESP32-C6 = Grund-MAC + 2. */
    private fun bleMacOf(baseMac: String): String {
        var v = baseMac.replace(":", "").toLong(16) + 2
        v = v and 0xFFFFFFFFFFFFL
        return (5 downTo 0).joinToString(":") { "%02X".format((v shr (8 * it)) and 0xFF) }
    }

    private fun sha256(b: ByteArray) = hex(MessageDigest.getInstance("SHA-256").digest(b))
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    // ---------------------------------------------------------------- USB (CDC-ACM)

    private fun open(timeoutMs: Long) {
        val end = System.currentTimeMillis() + timeoutMs
        var told = false
        while (true) {
            val dev = findDevice(ctx)
            if (dev != null) {
                if (usb.hasPermission(dev)) {
                    if (tryOpen(dev)) return
                } else if (asked.add(dev.deviceName)) {
                    log(tr("Bitte am Handy den USB-Zugriff erlauben", "Please allow USB access on the phone"))
                    val flags = if (Build.VERSION.SDK_INT >= 31) 0x02000000 /* FLAG_MUTABLE */ else 0
                    val pi = PendingIntent.getBroadcast(
                        ctx, 0, Intent("de.drsilv.hapocket.USB_PERMISSION").setPackage(ctx.packageName), flags
                    )
                    usb.requestPermission(dev, pi)
                }
            } else if (!told) { told = true; log(tr("Warte auf den ESP (USB-C anstecken) …", "Waiting for the ESP (plug in via USB-C) …")) }
            if (System.currentTimeMillis() > end) throw WrongChip(tr("Kein ESP am USB gefunden oder Zugriff nicht erlaubt", "No ESP found on USB or access not allowed"))
            Thread.sleep(250)
        }
    }

    private fun tryOpen(dev: UsbDevice): Boolean {
        var ctrl: UsbInterface? = null
        var data: UsbInterface? = null
        var i: UsbEndpoint? = null
        var o: UsbEndpoint? = null
        for (n in 0 until dev.interfaceCount) {
            val itf = dev.getInterface(n)
            if (itf.interfaceClass == UsbConstants.USB_CLASS_COMM && ctrl == null) ctrl = itf
            if (itf.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA && data == null) {
                for (e in 0 until itf.endpointCount) {
                    val ep = itf.getEndpoint(e)
                    if (ep.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                    if (ep.direction == UsbConstants.USB_DIR_IN) i = ep else o = ep
                }
                if (i != null && o != null) data = itf
            }
        }
        if (data == null || i == null || o == null) {
            log(tr("USB-Gerät ${"%04x:%04x".format(dev.vendorId, dev.productId)} hat keine serielle Schnittstelle", "USB device ${"%04x:%04x".format(dev.vendorId, dev.productId)} has no serial interface"))
            return false
        }
        val c = usb.openDevice(dev) ?: return false
        if (ctrl != null) c.claimInterface(ctrl, true)
        if (!c.claimInterface(data, true)) { c.close(); return false }
        conn = c; ctrlIf = ctrl; dataIf = data; epIn = i; epOut = o
        inLen = 0; inPos = 0
        // 115200 8N1 (für USB-Serial/JTAG egal, schadet aber nicht)
        val coding = byteArrayOf(0x00, 0xC2.toByte(), 0x01, 0x00, 0, 0, 8)
        c.controlTransfer(0x21, 0x20, 0, ctrl?.id ?: 0, coding, coding.size, 1000)
        log(tr("USB verbunden: ${dev.productName ?: "ESP"} (${"%04x:%04x".format(dev.vendorId, dev.productId)})", "USB connected: ${dev.productName ?: "ESP"} (${"%04x:%04x".format(dev.vendorId, dev.productId)})"))
        return true
    }

    private fun close() {
        val c = conn ?: return
        try { dataIf?.let { c.releaseInterface(it) } } catch (_: Exception) {}
        try { ctrlIf?.let { c.releaseInterface(it) } } catch (_: Exception) {}
        try { c.close() } catch (_: Exception) {}
        conn = null
    }

    private fun setLines(dtr: Boolean, rts: Boolean) {
        val c = conn ?: throw IOException(tr("USB nicht verbunden", "USB not connected"))
        val v = (if (dtr) 1 else 0) or (if (rts) 2 else 0)
        if (c.controlTransfer(0x21, 0x22, v, ctrlIf?.id ?: 0, null, 0, 1000) < 0) throw IOException(tr("USB-Steuerbefehl fehlgeschlagen", "USB control command failed"))
    }

    private fun write(b: ByteArray) {
        val c = conn ?: throw IOException(tr("USB nicht verbunden", "USB not connected"))
        var off = 0
        while (off < b.size) {
            val n = c.bulkTransfer(epOut, b, off, b.size - off, 3000)
            if (n <= 0) throw IOException(tr("USB-Schreiben fehlgeschlagen", "Writing to USB failed"))
            off += n
        }
    }

    private fun readByte(deadline: Long): Int {
        val c = conn ?: throw IOException(tr("USB nicht verbunden", "USB not connected"))
        while (inPos >= inLen) {
            val remain = deadline - System.currentTimeMillis()
            if (remain <= 0) return -1
            val n = c.bulkTransfer(epIn, inBuf, inBuf.size, minOf(remain, 200L).toInt().coerceAtLeast(1))
            if (n > 0) { inLen = n; inPos = 0 }
        }
        return inBuf[inPos++].toInt() and 0xFF
    }

    // ---------------------------------------------------------------- Protokoll (SLIP + Befehle)

    private fun readFrame(timeoutMs: Long): ByteArray? {
        val deadline = System.currentTimeMillis() + timeoutMs
        val out = ByteArrayOutputStream()
        var inFrame = false
        while (true) {
            val b = readByte(deadline)
            if (b < 0) return null
            if (!inFrame) { if (b == 0xC0) inFrame = true; continue }
            when (b) {
                0xC0 -> { if (out.size() == 0) continue; return out.toByteArray() }
                0xDB -> {
                    val x = readByte(deadline)
                    if (x < 0) return null
                    out.write(if (x == 0xDC) 0xC0 else 0xDB)
                }
                else -> out.write(b)
            }
        }
    }

    private fun slip(p: ByteArray): ByteArray {
        val o = ByteArrayOutputStream(p.size + 16)
        o.write(0xC0)
        for (x in p) when (x.toInt() and 0xFF) {
            0xC0 -> { o.write(0xDB); o.write(0xDC) }
            0xDB -> { o.write(0xDB); o.write(0xDD) }
            else -> o.write(x.toInt())
        }
        o.write(0xC0)
        return o.toByteArray()
    }

    private fun words(vararg v: Long): ByteArray {
        val b = ByteArray(v.size * 4)
        for ((n, x) in v.withIndex()) for (k in 0..3) b[n * 4 + k] = ((x shr (8 * k)) and 0xFF).toByte()
        return b
    }

    private fun le32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFF) or ((b[off + 1].toLong() and 0xFF) shl 8) or
            ((b[off + 2].toLong() and 0xFF) shl 16) or ((b[off + 3].toLong() and 0xFF) shl 24)

    private fun packet(op: Int, data: ByteArray, chk: Long): ByteArray {
        val p = ByteArray(8 + data.size)
        p[0] = 0; p[1] = op.toByte()
        p[2] = (data.size and 0xFF).toByte(); p[3] = ((data.size shr 8) and 0xFF).toByte()
        for (k in 0..3) p[4 + k] = ((chk shr (8 * k)) and 0xFF).toByte()
        System.arraycopy(data, 0, p, 8, data.size)
        return slip(p)
    }

    private class Reply(val value: Long, val data: ByteArray)

    /** Schickt einen Befehl und wartet auf die passende Antwort. Wirft bei Fehlermeldung des Chips. */
    private fun command(op: Int, data: ByteArray, chk: Long = 0, timeoutMs: Long = 3000): Reply {
        write(packet(op, data, chk))
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val remain = deadline - System.currentTimeMillis()
            if (remain <= 0) throw IOException(tr("Keine Antwort auf Befehl 0x%02x", "No reply to command 0x%02x").format(op))
            val f = readFrame(remain) ?: continue
            if (f.size < 8 || f[0].toInt() != 1 || (f[1].toInt() and 0xFF) != op) continue
            val size = (f[2].toInt() and 0xFF) or ((f[3].toInt() and 0xFF) shl 8)
            val value = le32(f, 4)
            val body = f.copyOfRange(8, minOf(f.size, 8 + size))
            // Der ROM-Bootloader hängt 4 Statusbytes an: [Status, Fehlercode, 0, 0]
            if (body.size < 4) throw IOException(tr("Antwort auf Befehl 0x%02x ist zu kurz", "Reply to command 0x%02x is too short").format(op))
            val st = body[body.size - 4].toInt() and 0xFF
            val err = body[body.size - 3].toInt() and 0xFF
            if (st != 0) throw IOException(tr("ESP meldet Fehler 0x%02x bei Befehl 0x%02x", "ESP reports error 0x%02x for command 0x%02x").format(err, op))
            return Reply(value, body.copyOfRange(0, body.size - 4))
        }
    }

    private fun readReg(addr: Long): Long = command(0x0A, words(addr)).value
    private fun writeReg(addr: Long, value: Long) { command(0x09, words(addr, value, 0xFFFFFFFFL, 0)) }

    // ---------------------------------------------------------------- Verbinden

    /** Reset-Folge für das eingebaute USB-Serial/JTAG (wie esptool): Chip startet im Flash-Modus. */
    private fun resetToBootloader() {
        setLines(dtr = false, rts = false); Thread.sleep(100)
        setLines(dtr = true, rts = false); Thread.sleep(100)
        setLines(dtr = true, rts = true)
        setLines(dtr = false, rts = true); Thread.sleep(100)
        setLines(dtr = false, rts = false)
    }

    private fun hardReset() {
        try {
            setLines(dtr = false, rts = true); Thread.sleep(200)
            setLines(dtr = false, rts = false)
        } catch (e: IOException) {
            log(tr("Neustart-Befehl nicht bestätigt (USB hat sich abgemeldet) – bei Bedarf einmal ab- und anstecken", "Restart command not confirmed (USB disconnected) – unplug and plug in again if needed"))
        }
    }

    private fun trySync(): Boolean {
        val sync = ByteArray(36) { 0x55 }
        sync[0] = 0x07; sync[1] = 0x07; sync[2] = 0x12; sync[3] = 0x20
        repeat(8) {
            write(packet(0x08, sync, 0))
            val f = readFrame(200)
            if (f != null && f.size >= 8 && f[0].toInt() == 1 && f[1].toInt() == 0x08) {
                // der Chip antwortet mehrfach – Rest wegwerfen
                val end = System.currentTimeMillis() + 300
                while (System.currentTimeMillis() < end) readFrame(100)
                return true
            }
        }
        return false
    }

    private fun connect() {
        open(60_000)
        repeat(4) { attempt ->
            log(tr("Schalte ESP in den Flash-Modus (Versuch ${attempt + 1}) …", "Switching the ESP to flash mode (attempt ${attempt + 1}) …"))
            try { resetToBootloader() } catch (_: IOException) {}
            Thread.sleep(500)
            repeat(2) {
                try { if (trySync()) { log(tr("ESP antwortet im Flash-Modus", "ESP responds in flash mode")); return } } catch (_: IOException) {}
                // nach dem Reset meldet sich der ESP unter Umständen neu am USB an
                close()
                open(20_000)
            }
        }
        throw IOException(tr("ESP antwortet nicht im Flash-Modus", "ESP does not respond in flash mode"))
    }

    private fun checkChip() {
        var chipId = -1L
        var flags = 0L
        try {
            val r = command(0x14, ByteArray(0)) // GET_SECURITY_INFO
            if (r.data.size >= 16) { flags = le32(r.data, 0); chipId = le32(r.data, 12) }
        } catch (e: IOException) { log(tr("Sicherheits-Info nicht lesbar (${e.message})", "Cannot read security info (${e.message})")) }
        val magic = try { readReg(0x40001000L) } catch (e: IOException) { -1L }
        log(tr("Chip-ID $chipId, Kennung 0x%08x, Sicherheits-Flags 0x%x", "Chip ID $chipId, magic 0x%08x, security flags 0x%x").format(magic, flags))
        if (chipId != CHIP_ID_C6 && magic != MAGIC_C6) throw WrongChip(tr("Das ist kein ESP32-C6 – Abbruch, nichts geschrieben", "This is not an ESP32-C6 – cancelled, nothing was written"))
        if ((flags and 0x1L) != 0L) throw WrongChip(tr("Secure Boot ist auf diesem Chip aktiv – Abbruch, nichts geschrieben", "Secure Boot is active on this chip – cancelled, nothing was written"))
        log(tr("ESP32-C6 erkannt", "ESP32-C6 detected"))
    }

    /** Ohne das würde der Chip während des langen Löschens von seinem Wachhund neu gestartet. */
    private fun disableWatchdogs() {
        writeReg(WDT_WPROTECT, WDT_KEY)
        writeReg(WDT_CONFIG0, 0)
        writeReg(WDT_WPROTECT, 0)
        writeReg(SWD_WPROTECT, WDT_KEY)
        writeReg(SWD_CONF, readReg(SWD_CONF) or SWD_AUTO_FEED)
        writeReg(SWD_WPROTECT, 0)
    }

    private fun readMac(): String {
        val lo = readReg(EFUSE_MAC0)
        val hi = readReg(EFUSE_MAC0 + 4) and 0xFFFF
        val v = (hi shl 32) or lo
        return (5 downTo 0).joinToString(":") { "%02X".format((v shr (8 * it)) and 0xFF) }
    }

    // ---------------------------------------------------------------- Flashen

    private fun flash(fw: ByteArray, withKey: Boolean = true) {
        command(0x0D, ByteArray(8))                                             // SPI_ATTACH
        command(0x0B, words(0, 4L * 1024 * 1024, 64L * 1024, 4L * 1024, 256, 0xFFFF)) // SPI_SET_PARAMS (4 MB)

        log(tr("Lösche Speicher (kann bis zu einer Minute dauern) …", "Erasing flash (can take up to a minute) …"))
        writeRegion(fw, 0L, "Firmware", showProgress = true)
        if (!withKey) return

        // Geheimer Schlüssel für die Bluetooth-Verbindung, in eine eigene Partition (hap_key)
        val key = EspBridge.loadOrCreateKey(ctx)
        val block = ByteArray(KEY_SIZE) { 0xFF.toByte() }
        "HAPK".toByteArray(Charsets.US_ASCII).copyInto(block, 0)
        block[4] = 0x01
        key.copyInto(block, 5)
        writeRegion(block, KEY_OFFSET, tr("Schlüssel", "key"), showProgress = false)
        log(tr("Schlüssel für die Bluetooth-Verbindung geschrieben", "Key for the Bluetooth connection written"))
    }

    /** Schreibt Daten ab einer Flash-Adresse und liest zur Kontrolle die Prüfsumme zurück. */
    private fun writeRegion(data: ByteArray, offset: Long, what: String, showProgress: Boolean) {
        val size = data.size.toLong()
        val blocks = (data.size + BLOCK - 1) / BLOCK
        command(0x02, words(size, blocks.toLong(), BLOCK.toLong(), offset, 0), timeoutMs = 30_000) // FLASH_BEGIN

        if (showProgress) log(tr("Schreibe $what …", "Writing $what …"))
        var lastPct = -1
        for (seq in 0 until blocks) {
            val block = ByteArray(BLOCK) { 0xFF.toByte() }
            val off = seq * BLOCK
            System.arraycopy(data, off, block, 0, minOf(BLOCK, data.size - off))
            var chk = 0xEF
            for (x in block) chk = chk xor (x.toInt() and 0xFF)
            command(0x03, words(BLOCK.toLong(), seq.toLong(), 0, 0) + block, chk.toLong(), 10_000) // FLASH_DATA
            val pct = (seq + 1) * 100 / blocks
            if (showProgress && (pct / 10 != lastPct / 10 || seq == 0)) { lastPct = pct; log("  … $pct %") }
        }

        if (showProgress) log(tr("Prüfe, ob alles richtig angekommen ist …", "Checking that everything arrived correctly …"))
        val r = command(0x13, words(offset, size, 0, 0), timeoutMs = 60_000)       // SPI_FLASH_MD5
        val got = when {
            r.data.size >= 32 -> String(r.data, 0, 32, Charsets.US_ASCII).lowercase()
            r.data.size >= 16 -> hex(r.data.copyOfRange(0, 16))
            else -> "?"
        }
        val want = hex(MessageDigest.getInstance("MD5").digest(data))
        // Bei der Schlüssel-Region die Prüfsummen nicht ins Protokoll schreiben
        if (got != want) throw IOException(
            if (showProgress) tr("Prüfung von $what fehlgeschlagen (erwartet $want, gelesen $got)", "Verifying $what failed (expected $want, read $got)") else tr("Prüfung von $what fehlgeschlagen", "Verifying $what failed")
        )
        if (showProgress) log(tr("Prüfung bestanden", "Verification passed"))
    }
}
