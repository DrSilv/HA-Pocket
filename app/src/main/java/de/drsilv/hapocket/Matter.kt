package de.drsilv.hapocket

import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Matter-Server im Gerät (Test, standardmäßig aus).
 *
 * Der „Open Home Foundation Matter Server“ (npm-Paket `matter-server`, auf Basis von matter.js) läuft neben Home
 * Assistant im selben Linux; Home Assistant verbindet sich über [URL] (Integration „Matter“).
 * Idee und Grundlage: adrianjost, https://github.com/adrianjost/HA-Pocket (Zweig matter-server, Apache-2.0).
 *
 * - Nur Matter über WLAN/LAN. Angelernt wird mit der Home-Assistant-App auf einem Handy (sie macht das Bluetooth) oder
 *   mit dem Kopplungscode eines Geräts, das schon im Netz ist. Thread braucht einen fremden Border-Router.
 * - Programm in files/matter/<version> (im Linux: [MOUNT]) → übersteht HA-Updates und kommt nicht ins Backup (~210 MB).
 *   Node.js kommt aus Alpine und wird nach einem HA-Update von selbst nachinstalliert.
 * - Daten (Schlüssel des Matter-Netzes, Geräte) in /config/matter-server → im HA-Backup. Ausschalten löscht nichts.
 * - Die Schnittstelle hat kein Passwort: nur 127.0.0.1, und [Remote] sperrt den Anschluss aus dem Tailnet.
 * - Matter braucht IPv6 im Heimnetz (link-local reicht) und den Multicast-Lock, den [HaService] ohnehin hält.
 */
object Matter {
    const val PORT = 5580
    const val URL = "ws://127.0.0.1:$PORT/ws"
    /** Feste Version, passend zu matter-python-client in Home Assistant. Nur zusammen mit dem Test in ci/matter ändern. */
    const val VERSION = "1.6.2"
    const val MOUNT = "/opt/matter"
    private const val MIN_FREE = 700L * 1024 * 1024
    private const val ENTRY = "node_modules/matter-server/dist/esm/bin.js"

    private val isServer = { c: List<String> -> c.firstOrNull()?.endsWith("node") == true && c.any { it.endsWith("/$ENTRY") } }

    @Volatile var state = "off"        // off | installing | starting | running | error
        private set
    @Volatile var detail = ""
        private set
    @Volatile private var worker: Thread? = null
    @Volatile private var proc: Process? = null
    @Volatile private var stopping = false

    private fun marker(p: Paths) = File(p.files, "matter-enabled")
    private fun dir(p: Paths) = File(p.files, "matter")
    fun enabled(p: Paths) = marker(p).exists()
    fun installed(p: Paths) = File(dir(p), "$VERSION/$ENTRY").exists()
    private fun proot(p: Paths) = Proot(p, extraBinds = listOf(dir(p) to MOUNT))

    fun status(p: Paths): JSONObject = JSONObject()
        .put("enabled", enabled(p))
        .put("state", if (!enabled(p)) "off" else state)
        .put("detail", if (enabled(p)) detail else "")
        .put("installed", installed(p))
        .put("version", VERSION)
        .put("url", URL)
        .put("ipv6", primaryInterface() != null)

    private fun set(s: String, d: String = "") {
        if (s != state || d != detail) AppLog.i("Matter: " + when (s) {
            "installing" -> "wird eingerichtet"
            "starting" -> "startet"
            "running" -> "läuft"
            "error" -> "Problem: $d"
            else -> "aus"
        })
        state = s; detail = d
    }

    /**
     * WLAN-/LAN-Schnittstelle mit IPv6-Link-Local-Adresse (meist wlan0). Matter spricht Geräte unter
     * fe80::…%schnittstelle an; ein Handy hat viele Schnittstellen (Mobilfunk, VPN, p2p), daher ausdrücklich angeben.
     */
    fun primaryInterface(): String? = try {
        java.net.NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .filter { nif -> nif.inetAddresses.toList().any { it is java.net.Inet6Address && it.isLinkLocalAddress } }
            .map { it.name }.let { pickInterface(it) }
    } catch (_: Exception) { null }

    /** WLAN vor LAN; alles andere (rmnet, tun, p2p …) nie. */
    internal fun pickInterface(names: List<String>): String? =
        listOf("wlan", "eth").firstNotNullOfOrNull { prefix -> names.filter { it.startsWith(prefix) }.minOrNull() }

    internal fun serverCommand(iface: String?): List<String> = listOf(
        "node", "$MOUNT/$VERSION/$ENTRY",
        "--storage-path", "/config/matter-server",
        "--port", "$PORT",
        "--listen-address", "127.0.0.1",
        "--log-level", "notice",
    ) + (iface?.let { listOf("--primary-interface", it) } ?: emptyList())

    /** Bekannte Startfehler in einen verständlichen Satz übersetzen (null = keiner davon). */
    internal fun explain(line: String): String? = when {
        "EAFNOSUPPORT" in line -> tr("Dieses Gerät kann kein IPv6 – ohne läuft Matter nicht", "This device has no IPv6 – Matter does not work without it")
        "EADDRINUSE" in line && ":$PORT" in line -> tr("Anschluss $PORT ist schon belegt", "Port $PORT is already in use")
        else -> null
    }

    // ---- Steuerung ------------------------------------------------------------------------------------

    /** Aus HA über die LocalApi. Rückgabe: Fehlertext oder null. */
    fun setEnabled(p: Paths, on: Boolean): String? {
        if (on && !installed(p) && android.os.StatFs(p.files.path).availableBytes < MIN_FREE)
            return tr("Zu wenig freier Speicher – Matter braucht etwa 700 MB", "Not enough free storage – Matter needs about 700 MB")
        if (on) marker(p).writeText("1\n") else marker(p).delete()
        // Der Schalter kann schnell hin und her gehen: es zählt, was beim Ausführen eingestellt ist
        Thread({ if (enabled(p)) start(p) else { stop(); set("off") } }, "matter-set").start()
        return null
    }

    /** Beim Start des Dienstes und nach einem HA-Update. */
    fun startIfEnabled(p: Paths) { if (enabled(p)) start(p) }

    @Synchronized private fun start(p: Paths) {
        if (worker?.isAlive == true && !stopping) return
        worker?.join(20_000)   // gerade ausgeschaltet: erst zu Ende stoppen lassen
        stopping = false
        worker = Thread({ run(p) }, "matter").apply { isDaemon = true; start() }
    }

    @Synchronized fun stop() {
        stopping = true
        worker?.interrupt()
        Procs.stop(isServer)   // SIGTERM: speichert und schließt seine Daten
        proc?.let { d ->
            try { d.destroy(); if (!d.waitFor(5, TimeUnit.SECONDS)) d.destroyForcibly() } catch (_: Exception) {}
        }
        proc = null
    }

    // ---- Ablauf ---------------------------------------------------------------------------------------

    private fun run(p: Paths) {
        var fails = 0
        var withInterface = true
        try {
            Procs.stop(isServer)   // Rest eines früheren Laufs
            while (!stopping) {
                val problem = install(p)
                if (problem != null) {
                    val pause = pauseSec(fails++)
                    set("error", problem + tr(" – neuer Versuch in $pause s", " – retrying in $pause s"))
                    Thread.sleep(pause * 1000); continue
                }
                set("starting")
                File(p.config, "matter-server").mkdirs()
                val iface = if (withInterface) primaryInterface() else null
                val started = System.currentTimeMillis()
                var unknownInterface = false
                var why: String? = null
                val code = exec(p, serverCommand(iface), "Matter", onStart = { watchReady(it) }) { line ->
                    if ("Unknown interface" in line) unknownInterface = true
                    explain(line)?.let { why = it }
                }
                if (stopping) break
                if (unknownInterface && iface != null) {
                    AppLog.i("Matter: Node kennt die Schnittstelle $iface nicht – Start ohne feste Schnittstelle")
                    withInterface = false; continue
                }
                fails = if (System.currentTimeMillis() - started > 300_000) 0 else fails + 1
                val pause = pauseSec(fails)
                set("error", (why ?: tr("Matter-Server beendet (Code $code)", "Matter server stopped (code $code)")) +
                    tr(" – neuer Versuch in $pause s", " – retrying in $pause s"))
                Thread.sleep(pause * 1000)
            }
        } catch (_: InterruptedException) {
        } catch (_: java.io.InterruptedIOException) {
        } catch (e: Throwable) {
            if (!stopping) { AppLog.e("Matter: Fehler im Ablauf", e); set("error", e.message ?: "?") }
        }
    }

    /** 30 s, 1, 2, 4, 8, dann alle 10 min. */
    internal fun pauseSec(n: Int): Long = (30L shl n.coerceIn(0, 5)).coerceAtMost(600)

    /** „läuft“ erst melden, wenn der Anschluss antwortet – vorher kann HA sich nicht verbinden. */
    private fun watchReady(pr: Process) {
        Thread({
            try {
                while (pr.isAlive && !stopping) {
                    try {
                        java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", PORT), 2000) }
                        if (pr.isAlive && !stopping) set("running")
                        return@Thread
                    } catch (_: java.io.IOException) {}
                    Thread.sleep(2000)
                }
            } catch (_: InterruptedException) {}
        }, "matter-ready").apply { isDaemon = true; start() }
    }

    /** Fehlendes nachinstallieren. Rückgabe: Fehlertext oder null. */
    private fun install(p: Paths): String? {
        val node = File(p.rootfs, "usr/bin/node").exists()
        if (node && installed(p)) return null
        set("installing")
        val packages = listOf("nodejs") + if (installed(p)) emptyList() else listOf("npm")
        // --wait: Zigbee oder der Fernzugriff installieren nach einem HA-Update zur gleichen Zeit
        if (exec(p, listOf("apk", "add", "--no-cache", "--wait", "300") + packages, "matter-setup") != 0)
            return tr("Node.js konnte nicht installiert werden (Internet?)", "Could not install Node.js (internet?)")
        if (installed(p)) return null

        AppLog.i("Matter: lade Matter-Server $VERSION (einmalig, auf dem Handy einige Minuten) …")
        // --ignore-scripts: nichts wird gebaut. Wenige Verbindungen, IPv4 zuerst und feste Zeitgrenze, weil npm auf einem
        // Handy mit halbem IPv6 sonst endlos hängen kann (Beobachtung von adrianjost, 06.12.2026).
        val tmp = "$MOUNT/$VERSION.tmp"
        File(dir(p), "$VERSION.tmp").deleteRecursively()
        val npm = listOf("NODE_OPTIONS=--dns-result-order=ipv4first", "timeout", "2400",
            "npm", "install", "--prefix", tmp, "--omit=dev", "--ignore-scripts", "--no-audit", "--no-fund",
            "--engine-strict", "--loglevel=http", "--progress=false", "--fetch-timeout=60000", "--maxsockets=4",
            "--cache", "$MOUNT/.npm-cache", "matter-server@$VERSION")
        if (exec(p, npm, "matter-setup") != 0)   // der Zwischenspeicher bleibt: der nächste Versuch macht dort weiter
            return tr("Download des Matter-Servers fehlgeschlagen (Internet?)", "Download of the Matter server failed (internet?)")
        // Probe: läuft das Programm mit dem Node.js in diesem Gerät?
        if (exec(p, listOf("node", "$tmp/$ENTRY", "--version"), "matter-setup") != 0)
            return tr("Der Matter-Server läuft auf diesem Gerät nicht", "The Matter server does not run on this device")
        // Alte Versionen und Zwischenspeicher weg, dann erst die neue unter ihrem Namen einsetzen
        dir(p).listFiles()?.filter { it.name != "$VERSION.tmp" }?.forEach { it.deleteRecursively() }
        if (!File(dir(p), "$VERSION.tmp").renameTo(File(dir(p), VERSION))) return "Umbenennen fehlgeschlagen"
        AppLog.i("Matter: Installation fertig")
        return null
    }

    private fun exec(p: Paths, inner: List<String>, name: String, onStart: (Process) -> Unit = {}, onLine: (String) -> Unit = {}): Int {
        if (stopping) throw InterruptedException()
        val pr = proot(p)
        val pb = ProcessBuilder(pr.command(inner)).redirectErrorStream(true).directory(p.files)
        pb.environment().putAll(pr.hostEnv())
        val process = pb.start()
        proc = process
        if (stopping) process.destroy()
        onStart(process)
        process.inputStream.bufferedReader().useLines { ls -> for (l in ls) { AppLog.raw("[$name] $l"); onLine(l) } }
        return process.waitFor()
    }
}
