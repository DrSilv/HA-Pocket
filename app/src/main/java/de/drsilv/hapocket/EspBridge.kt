package de.drsilv.hapocket

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/** Serielle Verbindung zum ESP über den USB-Anschluss des Handys (CDC-ACM). */
class UsbCdc private constructor(
    private val mgr: UsbManager,
    private val dev: UsbDevice,
    private val conn: UsbDeviceConnection,
    private val ctrl: UsbInterface?,
    private val data: UsbInterface,
    private val epIn: UsbEndpoint,
    private val epOut: UsbEndpoint,
) {
    @Volatile var isOpen = true
        private set

    fun write(b: ByteArray, len: Int) {
        var off = 0
        while (off < len) {
            val n = conn.bulkTransfer(epOut, b, off, len - off, 3000)
            if (n <= 0) throw IOException(tr("USB-Schreiben fehlgeschlagen", "Writing to USB failed"))
            off += n
        }
    }

    /** Anzahl gelesener Bytes, 0 = gerade nichts da, -1 = Gerät ist weg. */
    fun read(b: ByteArray, timeoutMs: Int): Int {
        val n = conn.bulkTransfer(epIn, b, b.size, timeoutMs)
        if (n > 0) return n
        // -1 nur, wenn das Gerät wirklich weg ist. Hat die App selbst geschlossen (Zigbee2MQTT hat
        // die Verbindung beendet), ist das kein Abziehen – sonst Neustart-Schleife (26.11.).
        if (!isOpen) return 0
        return if (mgr.deviceList.containsKey(dev.deviceName)) 0 else -1
    }

    @Synchronized fun close() {
        if (!isOpen) return
        isOpen = false
        try { conn.releaseInterface(data) } catch (_: Exception) {}
        try { ctrl?.let { conn.releaseInterface(it) } } catch (_: Exception) {}
        try { conn.close() } catch (_: Exception) {}
    }

    companion object {
        /** Öffnet den angesteckten ESP. null, wenn keiner da ist oder der Zugriff (noch) nicht erlaubt wurde. */
        fun open(ctx: Context): UsbCdc? {
            val mgr = ctx.getSystemService(UsbManager::class.java)
            val dev = EspFlasher.findDevice(ctx) ?: return null
            if (!mgr.hasPermission(dev)) return null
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
            if (data == null || i == null || o == null) return null
            val c = mgr.openDevice(dev) ?: return null
            if (ctrl != null) c.claimInterface(ctrl, true)
            if (!c.claimInterface(data, true)) { c.close(); return null }
            // DTR/RTS bewusst nicht anfassen: eine falsche Folge würde den ESP neu starten
            return UsbCdc(mgr, dev, c, ctrl, data, i, o)
        }
    }
}

/**
 * Brücke: macht den ESP am USB als Netzwerk-Port 127.0.0.1:6638 erreichbar.
 * Zigbee2MQTT im Linux kann nicht direkt auf den USB-Anschluss zugreifen (Android erlaubt das nur
 * Apps), spricht aber problemlos mit einem TCP-Port. Später kann hier Bluetooth statt USB dahinter.
 */
class EspBridge(
    private val ctx: Context,
    /** Bluetooth: nach jeder Verbindung mit der Laufzeit des ESP in Sekunden. */
    private val onEspUptime: (Long) -> Unit = {},
    private val onUsbLost: () -> Unit = {},
) {

    companion object {
        const val PORT = 6638

        private fun macFile(ctx: Context) = java.io.File(ctx.filesDir, "zigbee-ble.txt")
        private fun usbOnly(ctx: Context) = java.io.File(ctx.filesDir, "zigbee-usb").exists()

        /** Bluetooth-Adresse des geflashten ESP, oder null (dann läuft Zigbee über USB). */
        fun bleMac(ctx: Context): String? {
            if (usbOnly(ctx)) return null
            val f = macFile(ctx)
            if (!f.exists()) return null
            val m = f.readText().trim().uppercase()
            return if (android.bluetooth.BluetoothAdapter.checkBluetoothAddress(m)) m else null
        }

        fun saveBleMac(ctx: Context, mac: String) { macFile(ctx).writeText(mac + "\n") }

        /**
         * Geheimer Schlüssel dieses Handys (32 zufällige Bytes), liegt nur im privaten App-Speicher.
         * Er wird beim Flashen auf den ESP geschrieben; nur wer ihn kennt, darf per Bluetooth mit
         * dem ESP sprechen.
         */
        @Synchronized fun loadOrCreateKey(ctx: Context): ByteArray {
            val f = java.io.File(ctx.filesDir, "zigbee-key.bin")
            if (f.exists()) f.readBytes().let { if (it.size == 32) return it }
            val k = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
            f.writeBytes(k)
            f.setReadable(false, false); f.setReadable(true, true)
            return k
        }
    }

    private var server: ServerSocket? = null
    @Volatile private var stopping = false
    @Volatile private var client: Socket? = null

    fun start() { Thread({ serve() }, "esp-bridge").start() }

    /**
     * Vor jedem Start von Zigbee2MQTT: ESP per Bluetooth neu starten. Über USB macht Zigbee2MQTT das
     * selbst (Reset über die Steuerleitungen); über Bluetooth fehlte das, und ein ESP, der von der
     * vorigen Sitzung noch "mitten drin" war oder hing, antwortete nicht mehr.
     */
    fun resetEsp() {
        val mac = bleMac(ctx) ?: return
        val key = loadOrCreateKey(ctx)
        val link = BleLink(ctx, mac, key) {}
        val ok = try {
            link.start()
            link.resetEsp()
        } finally {
            link.close()
        }
        if (!ok) {
            AppLog.i(tr("Zigbee: ESP konnte nicht neu gestartet werden (ältere Firmware oder nicht erreichbar)", "Zigbee: could not restart the ESP (older firmware or not reachable)"))
            return
        }
        AppLog.i(tr("Zigbee: ESP wird neu gestartet", "Zigbee: restarting the ESP"))
        // Nach dem Neustart braucht der ESP gut 15 s, bis er wieder per Bluetooth erreichbar ist.
        // Zigbee2MQTT wartet beim Start nur 10 s auf Antwort – also erst starten, wenn er wieder da ist.
        Thread.sleep(1500)
        val t0 = System.currentTimeMillis()
        val probe = BleLink(ctx, mac, key) {}
        try {
            probe.start()
            if (probe.awaitReady(45_000)) {
                AppLog.i(tr("Zigbee: ESP nach ${(System.currentTimeMillis() - t0) / 1000} s wieder erreichbar", "Zigbee: ESP reachable again after ${(System.currentTimeMillis() - t0) / 1000} s"))
            } else {
                AppLog.i(tr("Zigbee: ESP nach dem Neustart nicht erreichbar – Zigbee2MQTT startet trotzdem", "Zigbee: ESP not reachable after the restart – starting Zigbee2MQTT anyway"))
            }
        } finally {
            probe.close()
        }
        Thread.sleep(500)
    }

    fun stop() {
        stopping = true
        try { server?.close() } catch (_: Exception) {}
        try { client?.close() } catch (_: Exception) {}
    }

    private fun serve() {
        val s = try {
            ServerSocket(PORT, 1, InetAddress.getByName("127.0.0.1")).also { it.reuseAddress = true }
        } catch (e: IOException) {
            AppLog.e(tr("Zigbee: Port $PORT ist belegt", "Zigbee: port $PORT is in use"), e); return
        }
        server = s
        while (!stopping) {
            val c = try { s.accept() } catch (e: IOException) { break }
            client = c
            try { pump(c) } catch (e: Exception) {
                AppLog.i(tr("Zigbee: Verbindung zum ESP beendet (${e.message})", "Zigbee: connection to the ESP closed (${e.message})"))
            } finally {
                try { c.close() } catch (_: Exception) {}
                client = null
            }
        }
    }

    private fun pump(c: Socket) {
        val mac = bleMac(ctx)
        if (mac != null) pumpBle(c, mac) else pumpUsb(c)
    }

    /**
     * Bluetooth: Die Verbindung zu Zigbee2MQTT bleibt bestehen, auch wenn der ESP kurz weg ist
     * (er startet z. B. bei jedem Zigbee2MQTT-Start einmal neu). [BleLink] verbindet selbst neu.
     */
    private fun pumpBle(c: Socket, mac: String) {
        c.tcpNoDelay = true
        val out = c.getOutputStream()
        val inp = c.getInputStream()
        val link = BleLink(ctx, mac, loadOrCreateKey(ctx), onEspUptime) { data ->
            try { synchronized(out) { out.write(data); out.flush() } } catch (_: Exception) {}
        }
        link.start()
        try {
            val b = ByteArray(2048)
            while (!stopping) {
                val n = inp.read(b)
                if (n < 0) break
                if (n > 0) link.write(b, n)
            }
        } finally {
            link.close()
        }
    }

    private fun pumpUsb(c: Socket) {
        if (EspFlasher.busy) throw IOException(tr("ESP wird gerade geflasht", "ESP is being flashed"))
        val usb = UsbCdc.open(ctx) ?: throw IOException(tr("kein ESP am USB oder USB-Zugriff nicht erlaubt", "no ESP on USB or USB access not allowed"))
        AppLog.i(tr("Zigbee: ESP über USB verbunden", "Zigbee: ESP connected via USB"))
        c.tcpNoDelay = true
        val out = c.getOutputStream()
        val inp = c.getInputStream()
        Thread({
            try {
                val b = ByteArray(4096)
                while (true) {
                    val n = inp.read(b)
                    if (n < 0) break
                    if (n > 0) usb.write(b, n)
                }
            } catch (_: Exception) {
            } finally { usb.close() }
        }, "esp-bridge-tx").start()
        try {
            val b = ByteArray(4096)
            while (!stopping && !EspFlasher.busy && usb.isOpen) {
                val n = usb.read(b, 200)
                if (n > 0) { out.write(b, 0, n); out.flush() } else if (n < 0) {
                    if (!stopping && !EspFlasher.busy) onUsbLost()
                    throw IOException(tr("ESP wurde abgezogen", "ESP was unplugged"))
                }
            }
        } finally {
            usb.close()
        }
    }
}
