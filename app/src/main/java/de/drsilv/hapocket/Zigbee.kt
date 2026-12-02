package de.drsilv.hapocket

import android.content.Context
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Prozesse der App finden (Android zeigt einer App nur ihre eigenen). */
object Procs {
    fun find(match: (List<String>) -> Boolean): List<Int> =
        (File("/proc").listFiles() ?: emptyArray()).mapNotNull { dir ->
            val pid = dir.name.toIntOrNull() ?: return@mapNotNull null
            val cmd = try { File(dir, "cmdline").readText().split('\u0000') } catch (_: Exception) { return@mapNotNull null }
            if (match(cmd)) pid else null
        }

    fun stop(match: (List<String>) -> Boolean, waitMs: Long = 15_000) {
        if (find(match).isEmpty()) return
        find(match).forEach { android.os.Process.sendSignal(it, 15) }
        val end = System.currentTimeMillis() + waitMs
        while (find(match).isNotEmpty() && System.currentTimeMillis() < end) Thread.sleep(300)
        find(match).forEach { android.os.Process.sendSignal(it, 9) }
    }
}

/**
 * Zigbee im Handy: Mosquitto (MQTT-Broker) + Zigbee2MQTT laufen neben Home Assistant im selben Linux.
 * Der ESP32-C6 hängt am USB; die [EspBridge] reicht ihn als tcp://127.0.0.1:6638 durch.
 *
 * Eingeschaltet wird das über die Datei files/zigbee-enabled (legt der Flasher nach Erfolg an).
 */
class Zigbee(private val ctx: Context, private val paths: Paths) {

    companion object {
        const val FRONTEND_PORT = 8080
        private fun marker(p: Paths) = File(p.files, "zigbee-enabled")
        fun enabled(p: Paths) = marker(p).exists()
        fun enable(p: Paths) { marker(p).writeText("1\n") }

        private val isMosquitto = { c: List<String> -> c.firstOrNull()?.endsWith("mosquitto") == true }
        private val isZ2m = { c: List<String> -> c.firstOrNull()?.contains("node") == true && c.any { "zigbee2mqtt" in it } }
    }

    private val proot = Proot(paths)
    private val procs = CopyOnWriteArrayList<Process>()
    private var bridge: EspBridge? = null
    @Volatile private var stopping = false
    @Volatile private var skipPause = false
    @Volatile var running = false
        private set

    fun start() {
        if (running) return
        running = true
        stopping = false
        Thread({
            try {
                Procs.stop(isZ2m); Procs.stop(isMosquitto) // Reste eines früheren Laufs
                if (!ensureInstalled()) { running = false; return@Thread }
                writeConfigs()
                // Wird der ESP am USB abgezogen, merkt Zigbee2MQTT das nicht selbst → neu starten
                bridge = EspBridge(ctx) { restartZ2m() }.also { it.start() }
                Thread({ loop("Mosquitto", 5, listOf("mosquitto", "-c", "/config/mosquitto/mosquitto.conf")) }, "mosquitto").start()
                Thread.sleep(3000)
                AppLog.i("Zigbee: Oberfläche von Zigbee2MQTT in der App über den Knopf „Zigbee“")
                loop(
                    "Zigbee2MQTT", 30,
                    // Ist Zigbee2MQTT gescheitert, den ESP vor dem nächsten Versuch neu starten
                    // (wie Z2M es über USB selbst tut)
                    afterFailure = { bridge?.resetEsp() },
                    inner = listOf(
                        "ZIGBEE2MQTT_DATA=/config/zigbee2mqtt",
                        // Oberfläche nur vom Handy selbst erreichbar (sie hat kein Passwort);
                        // angezeigt wird sie in der App über den Knopf "Zigbee"
                        "ZIGBEE2MQTT_CONFIG_FRONTEND_HOST=127.0.0.1",
                        // Nicht jede einzelne MQTT-Nachricht ins Protokoll schreiben
                        "ZIGBEE2MQTT_CONFIG_ADVANCED_LOG_NAMESPACED_LEVELS={\"z2m:mqtt\":\"warning\"}",
                        "Z2M_ONBOARD_NO_SERVER=1",
                        "Z2M_ONBOARD_NO_FAILURE_PAGE=1",
                        "zigbee2mqtt",
                    ),
                )
            } catch (e: InterruptedException) {
            } catch (e: Throwable) {
                AppLog.e("Zigbee: Fehler im Ablauf", e)
            } finally { running = false }
        }, "zigbee").start()
    }

    /**
     * Zigbee2MQTT neu starten, z. B. nach dem Flashen oder wenn der ESP weg war. Es merkt selbst
     * nicht, wenn die Verbindung zum ESP abreißt, und bliebe sonst ohne Funk einfach stehen.
     */
    fun restartZ2m() {
        if (!running || stopping) return
        AppLog.i("Zigbee: starte Zigbee2MQTT neu")
        skipPause = true
        Thread({ Procs.stop(isZ2m) }, "z2m-restart").start()
    }

    fun stop() {
        if (!running && procs.isEmpty()) return
        stopping = true
        // Erst Zigbee2MQTT sauber herunterfahren (es spricht dabei noch mit dem ESP), dann die Brücke
        Procs.stop(isZ2m)
        bridge?.stop()
        Procs.stop(isMosquitto)
        procs.forEach { try { it.destroy() } catch (_: Exception) {} }
        AppLog.i("Zigbee: gestoppt")
    }

    private fun ensureInstalled(): Boolean {
        val have = File(paths.rootfs, "usr/lib/zigbee2mqtt/index.js").exists() && File(paths.rootfs, "usr/sbin/mosquitto").exists()
        if (have) return true
        AppLog.i("Zigbee: installiere Mosquitto und Zigbee2MQTT (einmalig, etwa 100 MB) …")
        val code = run("apk", listOf("apk", "add", "--no-cache", "mosquitto", "zigbee2mqtt"))
        if (code != 0) { AppLog.e("Zigbee: Installation fehlgeschlagen (Code $code)"); return false }
        AppLog.i("Zigbee: Installation fertig")
        return true
    }

    private fun writeConfigs() {
        val mq = File(paths.config, "mosquitto").apply { mkdirs() }
        File(mq, "mosquitto.conf").let {
            if (!it.exists()) it.writeText(
                "# Von HA-Pocket angelegt. Nur vom Handy selbst erreichbar.\n" +
                    "listener 1883 127.0.0.1\n" +
                    "allow_anonymous true\n" +
                    "persistence true\n" +
                    "persistence_location /config/mosquitto/\n"
            )
        }
        val z = File(paths.config, "zigbee2mqtt").apply { mkdirs() }
        File(z, "configuration.yaml").let {
            if (!it.exists()) it.writeText(
                "# Von HA-Pocket angelegt.\n" +
                    "version: 4\n" +
                    "homeassistant:\n  enabled: true\n" +
                    "mqtt:\n  base_topic: zigbee2mqtt\n  server: mqtt://127.0.0.1:1883\n" +
                    "serial:\n  port: tcp://127.0.0.1:${EspBridge.PORT}\n  adapter: zboss\n" +
                    "frontend:\n  enabled: true\n  port: $FRONTEND_PORT\n" +
                    // Kanal 25 statt Standard 11: 11 liegt auf WLAN-Kanal 1, dort war Schalten am
                    // 27.11. träge (2–3 s, Aussetzer); auf 25 stört kaum ein WLAN. Gilt nur für neue
                    // Netze – ein Wechsel später heißt alle Geräte neu anlernen.
                    "advanced:\n  channel: 25\n  log_output:\n    - console\n" +
                    "  network_key: GENERATE\n  pan_id: GENERATE\n  ext_pan_id: GENERATE\n"
            )
        }
    }

    /** Startet ein Programm im Linux immer wieder neu, bis gestoppt wird. */
    private fun loop(name: String, pauseSec: Long, inner: List<String>, afterFailure: () -> Unit = {}) {
        var failed = false
        var failsInRow = 0
        while (!stopping) {
            // Nur nach einem gescheiterten Start: ein frischer ESP läuft ungestört (Mittelweg, 26.11.)
            if (failed) {
                try { afterFailure() } catch (e: Exception) { AppLog.e("Zigbee: Vorbereitung für $name fehlgeschlagen", e) }
            }
            if (stopping) break
            AppLog.i("Zigbee: starte $name")
            val started = System.currentTimeMillis()
            val code = run(name, inner)
            if (stopping) break
            // Code 0 = gewollt beendet (z. B. Neustart nach dem Flashen) – kein Fehlschlag
            failed = code != 0
            // Lief es eine Weile, war es kein Startfehler → wieder von vorn zählen
            failsInRow = if (!failed || System.currentTimeMillis() - started > 120_000) 0 else failsInRow + 1
            // Scheitert der Start immer wieder (z. B. ESP ohne Strom), länger warten: 30 s, 1, 2, 4 … höchstens 5 min
            val backoff = (pauseSec shl minOf(failsInRow - 1, 4).coerceAtLeast(0)).coerceAtMost(300)
            val pause = if (skipPause) 2L else if (failsInRow > 1) backoff else pauseSec
            skipPause = false
            AppLog.i("Zigbee: $name beendet (Code $code), Neustart in ${pause}s" +
                if (failsInRow >= 3) " – der ESP antwortet nicht (Strom? Reichweite?)" else "")
            // In Sekundenschritten warten, damit „Zigbee2MQTT neu starten“ (skipPause) sofort wirkt
            var waited = 0L
            while (waited < pause && !stopping && !skipPause) { Thread.sleep(1000); waited++ }
            if (skipPause) failsInRow = 0
        }
    }

    private fun run(name: String, inner: List<String>): Int {
        val pb = ProcessBuilder(proot.command(inner)).redirectErrorStream(true).directory(paths.files)
        pb.environment().putAll(proot.hostEnv())
        val p = pb.start()
        procs.add(p)
        try {
            p.inputStream.bufferedReader().useLines { lines -> for (l in lines) AppLog.raw("[$name] $l") }
            return p.waitFor()
        } finally { procs.remove(p) }
    }
}
