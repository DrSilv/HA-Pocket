package de.drsilv.hapocket

import android.app.ActivityManager
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * ESPHome Builder (früher „ESPHome Dashboard“) im Gerät.
 *
 * Läuft in einem eigenen kleinen Linux (offizielles ESPHome-Image von ghcr.io, Debian, arm64) neben
 * Home Assistant – das HA-Image ist Alpine (musl), die Bau-Werkzeuge von ESPHome brauchen aber glibc.
 * Beim ersten Einschalten lädt die App das Image (~260 MB), beim ersten Bauen eines Geräts holt ESPHome
 * selbst noch seine Werkzeuge (~300–500 MB, je Chip-Familie einmal).
 *
 * Die Oberfläche lauscht nur auf 127.0.0.1:[PORT] (sie hat kein Passwort) und wird in der App angezeigt
 * (Knopf „ESP“ → „ESPHome öffnen“ oder Reiter „ESPHome“ auf der HA-Pocket-Seite).
 *
 * Eingeschaltet über files/esphome-enabled. Standardmäßig aus: Bauen braucht viel Arbeitsspeicher.
 */
class EspHome(private val ctx: Context, private val paths: Paths) {

    companion object {
        const val PORT = 6052
        const val URL = "http://127.0.0.1:$PORT"

        // proot-Prozess (enthält den Pfad des ESPHome-Linux) oder der Builder selbst. Beendet man proot,
        // nimmt es alles darin mit (--kill-on-exit), auch einen laufenden Bau.
        private val isBuilder = { c: List<String> ->
            c.any { "esphome-rootfs" in it } || c.any { it.endsWith("esphome-device-builder") }
        }

        fun enabled(p: Paths) = p.esphomeEnabled.exists()

        @Volatile private var instance: EspHome? = null
        @Volatile var state = "off"          // off | installing | starting | running | error
            private set
        @Volatile var detail = ""
            private set

        private fun set(s: String, d: String = "") { state = s; detail = d }

        /** Gesamter Arbeitsspeicher des Geräts in MB. */
        fun totalRamMb(ctx: Context): Long = try {
            val mi = ActivityManager.MemoryInfo()
            ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
            mi.totalMem / 1_048_576
        } catch (_: Exception) { 0 }

        /**
         * Fertige Firmware-Dateien aus /build: je Gerät die neueste firmware.factory.bin (ESP32, ab 0x0
         * zu flashen) bzw. firmware.bin (ESP8266). Für „Per USB flashen“ auf der HA-Pocket-Seite.
         */
        fun builds(p: Paths): List<Build> {
            val root = File(p.esphomeData, "build")
            val out = mutableListOf<Build>()
            root.listFiles()?.filter { it.isDirectory }?.forEach { dev ->
                val bin = dev.walkTopDown().maxDepth(4)
                    .filter { it.isFile && it.name == "firmware.factory.bin" }
                    .maxByOrNull { it.lastModified() } ?: return@forEach
                out += Build(dev.name, bin, bin.length(), bin.lastModified())
            }
            return out.sortedByDescending { it.time }
        }

        fun status(ctx: Context, p: Paths): JSONObject = JSONObject()
            .put("enabled", enabled(p))
            .put("installed", p.esphomeInstalled.exists())
            .put("state", if (!enabled(p) && state != "installing") "off" else state)
            .put("detail", detail)
            .put("port", PORT)
            .put("ram_mb", totalRamMb(ctx))
            .put("version", try { p.esphomeInstalled.readLines().getOrNull(1).orEmpty() } catch (_: Exception) { "" })
            .put("builds", JSONArray().apply {
                builds(p).forEach { b ->
                    put(JSONObject().put("name", b.name).put("size", b.size).put("time", b.time / 1000))
                }
            })

        /** Ein- oder ausschalten (aus Home Assistant oder der App). */
        fun setEnabled(ctx: Context, p: Paths, on: Boolean) {
            if (on) {
                p.esphomeEnabled.writeText("1\n")
                AppLog.i(tr("ESPHome: eingeschaltet", "ESPHome: turned on"))
                (instance ?: EspHome(ctx.applicationContext, p).also { instance = it }).start()
            } else {
                p.esphomeEnabled.delete()
                AppLog.i(tr("ESPHome: ausgeschaltet", "ESPHome: turned off"))
                instance?.stop()
                set("off")
            }
        }

        /** Beim Start des Dienstes: läuft, wenn eingeschaltet. */
        fun startIfEnabled(ctx: Context, p: Paths) {
            if (enabled(p)) (instance ?: EspHome(ctx.applicationContext, p).also { instance = it }).start()
        }

        fun stopAll() { instance?.stop() }
    }

    data class Build(val name: String, val file: File, val size: Long, val time: Long)

    private val proot = Proot.forEsphome(paths)
    @Volatile private var running = false
    @Volatile private var stopping = false
    @Volatile private var proc: Process? = null
    @Volatile private var installer: ImageInstaller? = null

    @Synchronized fun start() {
        if (running) return
        running = true
        stopping = false
        Thread({
            try {
                Procs.stop(isBuilder) // Reste eines früheren Laufs
                if (!ensureInstalled()) return@Thread
                writeHelperScript()
                loop()
            } catch (_: InterruptedException) {
            } catch (e: Throwable) {
                AppLog.e(tr("ESPHome: Fehler im Ablauf", "ESPHome: unexpected error"), e)
                set("error", e.message ?: tr("Fehler", "Error"))
            } finally {
                running = false
                if (stopping || !enabled(paths)) set("off")
            }
        }, "esphome").start()
    }

    fun stop() {
        stopping = true
        installer?.cancelled = true
        Procs.stop(isBuilder)
        try { proc?.destroy() } catch (_: Exception) {}
    }

    private fun ensureInstalled(): Boolean {
        val inst = ImageInstaller.forEsphome(paths)
        if (inst.isInstalled()) return true
        val ram = totalRamMb(ctx)
        AppLog.i(tr("ESPHome: einmalige Einrichtung – lade das ESPHome-Image (etwa 260 MB) …", "ESPHome: one-time setup – downloading the ESPHome image (about 260 MB) …"))
        if (ram in 1L until 2800L) AppLog.i(tr("ESPHome: Hinweis – das Gerät hat nur $ram MB Arbeitsspeicher. ", "ESPHome: note – this device only has $ram MB of memory. ") +
            tr("Bauen kann knapp werden; am besten Home Assistant dabei wenig zu tun geben.", "Building may be tight; best keep Home Assistant idle meanwhile."))
        installer = inst
        val watcher = Thread({
            try { while (true) { set("installing", inst.progress); Thread.sleep(2000) } } catch (_: InterruptedException) {}
        }, "esphome-progress").apply { isDaemon = true; start() }
        try {
            inst.install()
        } catch (e: InterruptedException) {
            AppLog.i(tr("ESPHome: Einrichtung abgebrochen", "ESPHome: setup cancelled"))
            return false
        } catch (e: Exception) {
            AppLog.e(tr("ESPHome: Einrichtung fehlgeschlagen", "ESPHome: setup failed"), e)
            set("error", tr("Einrichtung fehlgeschlagen: ${Requirements.explain(e)}", "Setup failed: ${Requirements.explain(e)}"))
            return false
        } finally {
            watcher.interrupt()
            installer = null
        }
        // Ordner für entrypoint.sh: gibt es /cache und /build, landen Werkzeuge und Bau-Ergebnisse dort
        listOf("cache", "build").forEach { File(paths.esphomeRootfs, it).mkdirs(); File(paths.esphomeData, it).mkdirs() }
        AppLog.i(tr("ESPHome: Einrichtung fertig", "ESPHome: setup finished"))
        return true
    }

    /** Startet den ESPHome Builder immer wieder neu, bis ausgeschaltet wird. */
    private fun loop() {
        var failsInRow = 0
        while (!stopping && enabled(paths)) {
            set("starting")
            AppLog.i(tr("ESPHome: starte ESPHome Builder", "ESPHome: starting ESPHome Builder"))
            val started = System.currentTimeMillis()
            val code = run(listOf(
                "/bin/bash", "/entrypoint.sh", "dashboard", "/config",
                "--host", "127.0.0.1", "--port", PORT.toString(),
                // Jede Anfrage im Protokoll wäre zu viel Schreiblast; Fehler kommen trotzdem
                "--log-level", "warning",
            ))
            if (stopping || !enabled(paths)) break
            failsInRow = if (System.currentTimeMillis() - started > 120_000) 0 else failsInRow + 1
            val pause = (10L shl minOf(failsInRow, 5)).coerceAtMost(300)
            set("error", tr("ESPHome Builder beendet (Code $code) – Neustart in ${pause}s", "ESPHome Builder exited (code $code) – restarting in ${pause}s"))
            AppLog.i(tr("ESPHome: Builder beendet (Code $code), Neustart in ${pause}s", "ESPHome: Builder exited (code $code), restarting in ${pause}s"))
            var waited = 0L
            while (waited < pause && !stopping && enabled(paths)) { Thread.sleep(1000); waited++ }
        }
    }

    private fun run(inner: List<String>): Int {
        val pb = ProcessBuilder(proot.command(inner)).redirectErrorStream(true).directory(paths.files)
        pb.environment().putAll(proot.hostEnv())
        val p = pb.start()
        proc = p
        // „läuft“ erst, wenn die Oberfläche wirklich antwortet
        Thread({
            val end = System.currentTimeMillis() + 300_000
            while (p.isAlive && System.currentTimeMillis() < end) {
                if (answers()) { set("running"); AppLog.i(tr("ESPHome: Oberfläche bereit ($URL)", "ESPHome: interface ready ($URL)")); return@Thread }
                Thread.sleep(2000)
            }
        }, "esphome-ready").apply { isDaemon = true; start() }
        try {
            p.inputStream.bufferedReader().useLines { lines -> for (l in lines) AppLog.raw("[ESPHome] $l") }
            return p.waitFor()
        } finally { proc = null }
    }

    private fun answers(): Boolean = try {
        (java.net.URL(URL).openConnection() as java.net.HttpURLConnection).run {
            connectTimeout = 2000; readTimeout = 3000
            val ok = responseCode in 200..499
            disconnect(); ok
        }
    } catch (_: Exception) { false }

    /** files/bin/esphome-shell: per `adb shell run-as` ins ESPHome-Linux (Diagnose). */
    private fun writeHelperScript() {
        val q = { s: String -> "'" + s.replace("'", "'\\''") + "'" }
        val env = proot.hostEnv().entries.joinToString("") { "export ${it.key}=${q(it.value)}\n" }
        val base = proot.command(emptyList()).joinToString(" ") { q(it) }
        // Dieselben Ordner, die /entrypoint.sh des Images für den Builder setzt. Ohne sie baut ein
        // `esphome compile` aus dieser Shell nach /config/.esphome (landet im HA-Backup) und lädt die
        // Werkzeuge (~3 GB) nach /root/.cache statt nach /cache.
        val guestEnv = listOf(
            "PLATFORMIO_PLATFORMS_DIR=/cache/platformio/platforms",
            "PLATFORMIO_PACKAGES_DIR=/cache/platformio/packages",
            "PLATFORMIO_CACHE_DIR=/cache/platformio/cache",
            "ESPHOME_ESP_IDF_PREFIX=/cache/idf",
            "ESPHOME_SDK_NRF_PREFIX=/cache/sdk-nrf",
            "ESPHOME_ARDUINO8266_PREFIX=/cache/arduino8266",
            "ESPHOME_HOST_PREFIX=/cache/host",
            "ESPHOME_PLATFORMIO_CCACHE_DIR=/cache/platformio-ccache",
            "ESPHOME_BUILD_PATH=/build",
        ).joinToString(" ")
        File(paths.bin, "esphome-shell").apply {
            writeText(
                "#!/system/bin/sh\n# Startet einen Befehl im ESPHome-Linux. Ohne Argumente: Shell.\n" +
                    "if [ \$# -eq 0 ]; then set -- /bin/bash -l; fi\n" + env +
                    "exec $base /usr/bin/env $guestEnv \"\$@\"\n"
            )
            setExecutable(true, false)
        }
    }
}
