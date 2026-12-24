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

        // ---- MQTT im Netzwerk -------------------------------------------------------------------
        // Normal lauscht Mosquitto nur auf 127.0.0.1 (ohne Passwort). Mit files/mqtt-lan zusätzlich
        // auf den WLAN-Adressen des Geräts, dort nur mit Benutzer + Passwort. Gedacht für Geräte, die
        // selbst einen MQTT-Server brauchen (z. B. ein Akku-Speicher). Die Programme im Gerät
        // (Home Assistant, Zigbee2MQTT) bleiben ohne Passwort auf 127.0.0.1.
        private fun lanMarker(p: Paths) = File(p.files, "mqtt-lan")
        private fun lanConf(p: Paths) = File(p.config, "mosquitto/hapocket-lan.conf")
        private fun passwd(p: Paths) = File(p.config, "mosquitto/passwd")
        /** Mosquitto verlangt, dass nur der Besitzer die Passwortdatei lesen darf. */
        private fun lockPasswd(p: Paths) { try { android.system.Os.chmod(passwd(p).path, 0x180) } catch (_: Exception) {} }
        fun mqttLan(p: Paths) = lanMarker(p).exists()

        /** Adressen, unter denen das Gerät im WLAN/LAN erreichbar ist (kein Mobilfunk, kein VPN). */
        fun lanAddresses(): List<String> = try {
            java.net.NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && listOf("wlan", "eth", "ap", "swlan").any { n -> it.name.startsWith(n) } }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<java.net.Inet4Address>().map { it.hostAddress ?: "" }.filter { it.isNotEmpty() }.sorted()
        } catch (_: Exception) { emptyList() }

        private fun portOpen(ip: String): Boolean = try {
            java.net.Socket().use { it.connect(java.net.InetSocketAddress(ip, 1883), 3000) }; true
        } catch (_: Exception) { false }

        fun mqttUsers(p: Paths): List<String> = try {
            passwd(p).readLines().mapNotNull { it.substringBefore(':', "").ifEmpty { null } }
        } catch (_: Exception) { emptyList() }

        /** Welche Datei Mosquitto beim nächsten Start nimmt. */
        private fun mosquittoConf(p: Paths) =
            if (lanConf(p).exists()) "/config/mosquitto/hapocket-lan.conf" else "/config/mosquitto/mosquitto.conf"

        /** Bringt hapocket-lan.conf auf den gewünschten Stand. true = hat sich geändert (Mosquitto neu starten). */
        @Synchronized private fun syncLanConf(p: Paths): Boolean {
            val f = lanConf(p)
            if (!mqttLan(p)) return f.exists() && f.delete()
            f.parentFile?.mkdirs()
            if (!passwd(p).exists()) passwd(p).writeText("")
            lockPasswd(p)
            val ips = lanAddresses()
            val text = "# Von HA-Pocket geschrieben (MQTT im Netzwerk) – wird bei jeder Änderung ersetzt.\n" +
                "persistence true\npersistence_location /config/mosquitto/\n" +
                "password_file /config/mosquitto/passwd\n" +
                "listener 1883 127.0.0.1\nlistener_allow_anonymous true\n" +
                ips.joinToString("") { "listener 1883 $it\nlistener_allow_anonymous false\n" }
            if (f.exists() && f.readText() == text) return false
            f.writeText(text)
            AppLog.i(if (ips.isEmpty()) tr("MQTT im Netzwerk: noch kein WLAN – wird nachgeholt, sobald es da ist", "MQTT on the network: no Wi-Fi yet – will follow as soon as it is available")
                else tr("MQTT im Netzwerk: erreichbar unter ${ips.joinToString { "$it:1883" }} (${mqttUsers(p).size} Benutzer, nur mit Passwort)", "MQTT on the network: reachable at ${ips.joinToString { "$it:1883" }} (${mqttUsers(p).size} users, password required)"))
            return true
        }

        /** Nach einer Änderung (Schalter, Benutzer): Einstellung schreiben, Mosquitto startet von selbst neu. */
        fun applyMqtt(p: Paths) { syncLanConf(p); Procs.stop(isMosquitto) }

        fun setMqttLan(p: Paths, on: Boolean) {
            if (on) lanMarker(p).writeText("1\n") else lanMarker(p).delete()
            AppLog.i(tr("MQTT im Netzwerk: ${if (on) "eingeschaltet" else "ausgeschaltet"}", "MQTT on the network: ${if (on) "turned on" else "turned off"}"))
            applyMqtt(p)
        }

        /** Benutzer anlegen/ändern (password != null) oder löschen. Rückgabe: Fehlertext oder null. */
        fun mqttUser(p: Paths, name: String, password: String?): String? {
            if (name.isEmpty()) return tr("Benutzername fehlt", "User name is missing")
            // Beim Löschen jeden vorhandenen Namen zulassen (ältere Einträge können Leerzeichen enthalten)
            if (password != null && !Regex("[A-Za-z0-9._-]{1,64}").matches(name)) return tr("Benutzername: nur Buchstaben, Ziffern, Punkt, Strich", "User name: only letters, digits, dot, hyphen")
            if (password != null && password.length < 8) return tr("Passwort: mindestens 8 Zeichen", "Password: at least 8 characters")
            if (!File(p.rootfs, "usr/bin/mosquitto_passwd").exists()) return tr("Mosquitto ist noch nicht installiert (zuerst Zigbee einrichten)", "Mosquitto is not installed yet (set up Zigbee first)")
            if (!passwd(p).exists()) { passwd(p).parentFile?.mkdirs(); passwd(p).writeText("") }
            val cmd = if (password != null) listOf("mosquitto_passwd", "-b", "/config/mosquitto/passwd", name, password)
                else listOf("mosquitto_passwd", "-D", "/config/mosquitto/passwd", name)
            return try {
                val proot = Proot(p)
                val pb = ProcessBuilder(proot.command(cmd)).redirectErrorStream(true).directory(p.files)
                pb.environment().putAll(proot.hostEnv())
                val pr = pb.start()
                val out = pr.inputStream.bufferedReader().readText().trim()
                if (pr.waitFor() != 0) tr("Fehlgeschlagen: ${out.lines().lastOrNull() ?: ""}", "Failed: ${out.lines().lastOrNull() ?: ""}") else {
                    lockPasswd(p)
                    AppLog.i(tr("MQTT: Benutzer „$name“ ${if (password != null) "gespeichert" else "gelöscht"}", "MQTT: user “$name” ${if (password != null) "saved" else "deleted"}"))
                    applyMqtt(p); null
                }
            } catch (e: Exception) { tr("Fehlgeschlagen: ${e.message}", "Failed: ${e.message}") }
        }
    }

    // /opt/z2m: Zigbee2MQTT von npm (siehe [Z2mUpdate]), außerhalb des Linux, übersteht HA-Updates
    private val proot = Proot(paths, extraBinds = listOf(Z2mUpdate.dir(paths) to Z2mUpdate.MOUNT))
    private val procs = CopyOnWriteArrayList<Process>()
    private var bridge: EspBridge? = null
    private var lanWatch: Thread? = null
    @Volatile private var stopping = false
    @Volatile private var skipPause = false
    /** Solange true, startet die Schleife Zigbee2MQTT nicht neu (Umschalten der Version). */
    @Volatile private var hold = false
    @Volatile var running = false
        private set
    /** Läuft und wird nicht gerade gestoppt. */
    val active get() = running && !stopping
    /** Seit wann Zigbee2MQTT fertig gestartet ist (elapsedRealtime), 0 = gerade nicht. Siehe [EspReboot]. */
    @Volatile private var z2mStartedAt = 0L

    fun start() {
        if (running) return
        running = true
        stopping = false
        Thread({
            try {
                Procs.stop(isZ2m); Procs.stop(isMosquitto) // Reste eines früheren Laufs
                installWithRetry()
                if (stopping) return@Thread
                writeConfigs()
                // Wird der ESP am USB abgezogen, merkt Zigbee2MQTT das nicht selbst → neu starten
                bridge = EspBridge(ctx, onEspUptime = { onEspUptime(it) }) { restartZ2m() }.also { it.start() }
                syncLanConf(paths)
                Thread({ loop("Mosquitto", 5, { listOf("mosquitto", "-c", mosquittoConf(paths)) }) }, "mosquitto").start()
                // MQTT im Netzwerk: WLAN kommt nach dem Hochfahren oft erst später oder bekommt eine
                // andere Adresse → regelmäßig abgleichen und Mosquitto bei Änderung neu starten
                lanWatch = Thread({
                    try {
                        var round = 0
                        while (!stopping) {
                            Thread.sleep(30_000)
                            if (stopping) break
                            if (syncLanConf(paths)) { Procs.stop(isMosquitto); continue }
                            // Android schließt lauschende Verbindungen, sobald ihre Adresse kurz weg ist
                            // (WLAN neu verbunden) – Mosquitto merkt das nicht. Also nachsehen, ob der
                            // Zugang im WLAN wirklich noch antwortet (04.12. am Lenovo gefunden).
                            // Nur alle 2 min: jede Probe steht als Verbindung im Mosquitto-Protokoll.
                            if (++round % 4 != 0) continue
                            val dead = if (mqttLan(paths)) lanAddresses().filter { !portOpen(it) } else emptyList()
                            if (dead.isNotEmpty() && Procs.find(isMosquitto).isNotEmpty()) {
                                AppLog.i(tr("MQTT im Netzwerk: Zugang unter ${dead.joinToString()} war weg (WLAN neu verbunden?) – Mosquitto wird neu gestartet", "MQTT on the network: access at ${dead.joinToString()} was lost (Wi-Fi reconnected?) – restarting Mosquitto"))
                                Procs.stop(isMosquitto)
                            }
                        }
                    } catch (_: InterruptedException) {}
                }, "mqtt-lan").apply { isDaemon = true; start() }
                Thread.sleep(3000)
                AppLog.i(tr("Zigbee: Oberfläche von Zigbee2MQTT in der App über den Knopf „Zigbee“", "Zigbee: open the Zigbee2MQTT interface in the app with the “Zigbee” button"))
                Z2mUpdate.resumeProbation(paths, this)
                loop(
                    "Zigbee2MQTT", 30,
                    // Ist Zigbee2MQTT gescheitert, den ESP vor dem nächsten Versuch neu starten
                    // (wie Z2M es über USB selbst tut)
                    afterFailure = { bridge?.resetEsp() },
                    inner = { listOf(
                        "ZIGBEE2MQTT_DATA=/config/zigbee2mqtt",
                        // Oberfläche nur vom Handy selbst erreichbar (sie hat kein Passwort);
                        // angezeigt wird sie in der App über den Knopf "Zigbee"
                        "ZIGBEE2MQTT_CONFIG_FRONTEND_HOST=127.0.0.1",
                        // Nicht jede einzelne MQTT-Nachricht ins Protokoll schreiben
                        "ZIGBEE2MQTT_CONFIG_ADVANCED_LOG_NAMESPACED_LEVELS={\"z2m:mqtt\":\"warning\"}",
                        "Z2M_ONBOARD_NO_SERVER=1",
                        "Z2M_ONBOARD_NO_FAILURE_PAGE=1",
                    ) + Z2mUpdate.command(paths) },
                )
            } catch (e: InterruptedException) {
            } catch (e: Throwable) {
                AppLog.e(tr("Zigbee: Fehler im Ablauf", "Zigbee: unexpected error"), e)
            } finally { running = false }
        }, "zigbee").start()
    }

    /**
     * Zigbee2MQTT neu starten, z. B. nach dem Flashen oder wenn der ESP weg war. Es merkt selbst
     * nicht, wenn die Verbindung zum ESP abreißt, und bliebe sonst ohne Funk einfach stehen.
     */
    fun restartZ2m() {
        if (!running || stopping) return
        AppLog.i(tr("Zigbee: starte Zigbee2MQTT neu", "Zigbee: restarting Zigbee2MQTT"))
        skipPause = true
        z2mStartedAt = 0L   // der ESP startet beim Beenden von Zigbee2MQTT neu – das ist gewollt
        Thread({ Procs.stop(isZ2m) }, "z2m-restart").start()
    }

    /**
     * Zigbee2MQTT anhalten, [whileStopped] ausführen (z. B. Version umschalten, Daten sichern) und
     * danach wieder starten. Läuft im aufrufenden Thread. Ist Zigbee aus, wird nur [whileStopped] ausgeführt.
     */
    fun restartZ2m(whileStopped: () -> Unit) {
        hold = true
        z2mStartedAt = 0L
        try {
            Procs.stop(isZ2m)
            whileStopped()
        } finally {
            skipPause = true
            hold = false
        }
    }

    fun stop() {
        if (!running && procs.isEmpty()) return
        stopping = true
        z2mStartedAt = 0L
        lanWatch?.interrupt()
        // Erst Zigbee2MQTT sauber herunterfahren (es spricht dabei noch mit dem ESP), dann die Brücke
        Procs.stop(isZ2m)
        bridge?.stop()
        Procs.stop(isMosquitto)
        procs.forEach { try { it.destroy() } catch (_: Exception) {} }
        AppLog.i(tr("Zigbee: gestoppt", "Zigbee: stopped"))
    }

    /** Der ESP ist (wieder) verbunden und läuft seit [upSec] Sekunden. Kürzer als Zigbee2MQTT? Dann war er zwischendurch weg. */
    private fun onEspUptime(upSec: Long) {
        if (!EspReboot.missedByZ2m(android.os.SystemClock.elapsedRealtime(), upSec, z2mStartedAt)) return
        AppLog.i(tr("Zigbee: der ESP ist von selbst neu gestartet (läuft seit $upSec s)", "Zigbee: the ESP restarted by itself (running for $upSec s)"))
        restartZ2m()
    }

    /**
     * Installieren, bei einem Fehler (z. B. gerade kein Netz nach einem Home-Assistant-Update) immer wieder
     * versuchen: nach 30 s, 1, 2, 4, dann alle 5 min. „Zigbee2MQTT neu starten“ versucht es sofort.
     */
    private fun installWithRetry() {
        var n = 0
        while (!stopping && !ensureInstalled()) {
            val pause = (30L shl minOf(n++, 4)).coerceAtMost(300)
            AppLog.i(tr("Zigbee: neuer Versuch in ${pause}s", "Zigbee: retrying in ${pause}s"))
            skipPause = false
            var waited = 0L
            while (waited < pause && !stopping && !skipPause) { Thread.sleep(1000); waited++ }
        }
        skipPause = false
    }

    private fun ensureInstalled(): Boolean {
        val have = File(paths.rootfs, "usr/lib/zigbee2mqtt/index.js").exists() && File(paths.rootfs, "usr/sbin/mosquitto").exists()
        if (have) return true
        AppLog.i(tr("Zigbee: installiere Mosquitto und Zigbee2MQTT (einmalig, etwa 100 MB) …", "Zigbee: installing Mosquitto and Zigbee2MQTT (once, about 100 MB) …"))
        val code = run("apk", listOf("apk", "add", "--no-cache", "mosquitto", "zigbee2mqtt"))
        if (code != 0) { AppLog.e(tr("Zigbee: Installation fehlgeschlagen (Code $code)", "Zigbee: installation failed (code $code)")); return false }
        AppLog.i(tr("Zigbee: Installation fertig", "Zigbee: installation finished"))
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
    private fun loop(name: String, pauseSec: Long, inner: () -> List<String>, afterFailure: () -> Unit = {}) {
        var failed = false
        var failsInRow = 0
        while (!stopping) {
            // Nur nach einem gescheiterten Start: ein frischer ESP läuft ungestört (Mittelweg, 26.11.)
            if (failed) {
                try { afterFailure() } catch (e: Exception) { AppLog.e(tr("Zigbee: Vorbereitung für $name fehlgeschlagen", "Zigbee: preparing $name failed"), e) }
            }
            while (hold && !stopping) Thread.sleep(200)
            if (stopping) break
            AppLog.i(tr("Zigbee: starte $name", "Zigbee: starting $name"))
            val started = System.currentTimeMillis()
            val code = run(name, inner())
            if (stopping) break
            // Code 0 = gewollt beendet (z. B. Neustart nach dem Flashen) – kein Fehlschlag
            failed = code != 0
            // Lief es eine Weile, war es kein Startfehler → wieder von vorn zählen
            failsInRow = if (!failed || System.currentTimeMillis() - started > 120_000) 0 else failsInRow + 1
            // Scheitert der Start immer wieder (z. B. ESP ohne Strom), länger warten: 30 s, 1, 2, 4 … höchstens 5 min
            val backoff = (pauseSec shl minOf(failsInRow - 1, 4).coerceAtLeast(0)).coerceAtMost(300)
            val pause = if (skipPause) 2L else if (failsInRow > 1) backoff else pauseSec
            skipPause = false
            AppLog.i(tr("Zigbee: $name beendet (Code $code), Neustart in ${pause}s", "Zigbee: $name exited (code $code), restarting in ${pause}s") +
                if (failsInRow >= 3) tr(" – der ESP antwortet nicht (Strom? Reichweite?)", " – the ESP does not respond (power? range?)") else "")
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
            p.inputStream.bufferedReader().useLines { lines ->
                for (l in lines) {
                    AppLog.raw("[$name] $l")
                    if (name == "Zigbee2MQTT" && "Zigbee2MQTT started" in l) {
                        Z2mUpdate.startedAt = System.currentTimeMillis()
                        z2mStartedAt = android.os.SystemClock.elapsedRealtime()
                    }
                }
            }
            return p.waitFor()
        } finally {
            procs.remove(p)
            if (name == "Zigbee2MQTT") z2mStartedAt = 0L
        }
    }
}
