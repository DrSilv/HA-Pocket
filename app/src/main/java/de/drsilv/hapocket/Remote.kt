package de.drsilv.hapocket

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Fernzugriff über Tailscale (oder einen eigenen Headscale-Server).
 *
 * tailscaled läuft im Home-Assistant-Linux im „userspace-networking“-Modus: ohne Root, ohne VPN-Symbol in
 * Android, ohne die Tailscale-App. Andere Geräte im Tailnet erreichen Home Assistant dann unter der
 * Tailnet-Adresse des Geräts (http://100.x.y.z:8123). Der Rest des Handys läuft nicht durch den Tunnel.
 *
 * Achtung, Eigenheit des userspace-Modus: Eingehende Verbindungen auf JEDEN Anschluss werden an 127.0.0.1
 * desselben Anschlusses weitergereicht (tailscale wgengine/netstack, forwardTCP). Damit wären auch Dienste
 * aus dem Tailnet erreichbar, die bewusst nur auf 127.0.0.1 und ohne Passwort lauschen (Mosquitto,
 * Zigbee2MQTT-Oberfläche, ESPHome, Zigbee-Brücke). Diese Anschlüsse werden per `tailscale serve` auf einen
 * geschlossenen Anschluss umgebogen – Serve-Regeln greifen vor der Weiterleitung.
 *
 * Eingeschaltet über files/remote-enabled, Anmeldedaten in files/remote/state (= /var/lib/tailscale im
 * Linux, nicht im HA-Backup – sonst gäbe es nach einem Umzug zwei Geräte mit derselben Kennung).
 */
object Remote {
    /** Nur auf 127.0.0.1 und ohne Passwort – aus dem Tailnet sperren. */
    private val BLOCKED_PORTS = listOf(1883, Zigbee.FRONTEND_PORT, EspHome.PORT, EspBridge.PORT, LocalApi.PORT)
    private const val SOCK = "/var/lib/tailscale/tailscaled.sock"

    private val isTailscaled = { c: List<String> -> c.any { it.endsWith("tailscaled") } && c.any { "userspace-networking" in it } }

    @Volatile var state = "off"        // off | installing | starting | needs_login | running | error
        private set
    @Volatile var detail = ""
        private set
    @Volatile private var authUrl = ""
    @Volatile private var ip = ""
    @Volatile private var dnsName = ""
    @Volatile private var tailnet = ""
    @Volatile private var version = ""
    @Volatile private var worker: Thread? = null
    @Volatile private var daemon: Process? = null
    @Volatile private var stopping = false
    @Volatile private var paths: Paths? = null
    @Volatile private var blockedApplied = false
    /** Letzte Zeilen von tailscaled (für die Diagnose, nicht ins Protokoll – es ist sehr gesprächig). */
    private val tail = ArrayDeque<String>()

    private fun marker(p: Paths) = File(p.files, "remote-enabled")
    private fun stateDir(p: Paths) = File(p.files, "remote/state")
    private fun settingsFile(p: Paths) = File(p.files, "remote/settings.json")
    fun enabled(p: Paths) = marker(p).exists()

    private fun settings(p: Paths): JSONObject =
        try { JSONObject(settingsFile(p).readText()) } catch (_: Exception) { JSONObject() }
    private fun server(p: Paths) = settings(p).optString("server")
    private fun hostname(p: Paths) = settings(p).optString("hostname").ifEmpty { defaultHostname() }
    private fun defaultHostname() =
        ("hapocket-" + android.os.Build.MODEL).lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-').take(40)

    private fun proot(p: Paths) = Proot(p, extraBinds = listOf(stateDir(p) to "/var/lib/tailscale"))

    fun status(p: Paths): JSONObject = JSONObject()
        .put("enabled", enabled(p))
        .put("state", if (!enabled(p)) "off" else state)
        .put("detail", detail)
        .put("auth_url", authUrl)
        .put("ip", ip)
        .put("dns_name", dnsName)
        .put("tailnet", tailnet)
        .put("version", version)
        .put("server", server(p))
        .put("hostname", hostname(p))
        .put("logging_in", loggingIn)
        .put("login_error", loginError)
        .put("url", if (ip.isNotEmpty()) "http://$ip:8123" else "")

    private fun set(s: String, d: String = "") {
        if (s != state || d != detail) AppLog.i(tr("Fernzugriff: ", "Remote access: ") + when (s) {
            "installing" -> tr("wird eingerichtet", "being set up")
            "starting" -> tr("startet", "starting")
            "needs_login" -> tr("Anmeldung nötig", "sign-in required") + if (authUrl.isNotEmpty()) tr(" (Link auf der HA-Pocket-Seite)", " (link on the HA-Pocket page)") else ""
            "running" -> tr("verbunden", "connected") + if (ip.isNotEmpty()) tr(" – Home Assistant unter http://$ip:8123", " – Home Assistant at http://$ip:8123") else ""
            "error" -> "Problem: $d"
            else -> tr("aus", "off")
        })
        state = s; detail = d
    }

    // ---- Steuerung (aus HA über die LocalApi) ---------------------------------------------------------

    fun setEnabled(ctx: Context, p: Paths, on: Boolean) {
        if (on) {
            marker(p).writeText("1\n")
            start(p)
        } else {
            marker(p).delete()
            stop()
            set("off")
        }
    }

    /** Server (leer = Tailscale) und Gerätename merken. Wirkt bei der nächsten Anmeldung. */
    fun configure(p: Paths, server: String?, hostname: String?) {
        val s = settings(p)
        server?.let { s.put("server", it.trim().trimEnd('/')) }
        hostname?.let { s.put("hostname", it.trim()) }
        settingsFile(p).parentFile?.mkdirs()
        settingsFile(p).writeText(s.toString())
    }

    @Volatile private var loginError = ""
    @Volatile private var loggingIn = false

    /**
     * Anmelden (oder neu anmelden). Mit Schlüssel (Auth-Key) geht es ohne Rückfrage, sonst liefert
     * tailscaled einen Link, den man im Browser bestätigt. Prüft nur die Eingaben und läuft dann im
     * Hintergrund weiter (dauert bis zu ~40 s); das Ergebnis steht im Status. Rückgabe: Fehlertext oder null.
     */
    fun login(p: Paths, authKey: String?): String? {
        if (loggingIn) return tr("Anmeldung läuft bereits", "Sign-in is already in progress")
        if (!enabled(p)) return tr("Fernzugriff ist aus", "Remote access is off")
        if (daemon?.isAlive != true) return tr("Tailscale läuft noch nicht – bitte kurz warten", "Tailscale is not running yet – please wait a moment")
        val srv = server(p)
        if (srv.isNotEmpty() && !Regex("https?://[^\\s/]+(:\\d+)?(/.*)?").matches(srv)) return tr("Server-Adresse ungültig (z. B. https://hs.example.org)", "Invalid server address (e.g. https://hs.example.org)")
        val host = hostname(p)
        if (!Regex("[A-Za-z0-9][A-Za-z0-9-]{0,62}").matches(host)) return tr("Gerätename: nur Buchstaben, Ziffern und Striche", "Device name: only letters, digits and hyphens")
        loggingIn = true; loginError = ""; authUrl = ""
        Thread({ try { doLogin(p, srv, host, authKey) } finally { loggingIn = false } }, "remote-login").start()
        return null
    }

    private fun doLogin(p: Paths, srv: String, host: String, authKey: String?) {
        // Anderer Server als bisher → erst abmelden, sonst lehnt `tailscale up` ab
        val current = cli(p, listOf("debug", "prefs"), 15).ok()?.let { try { JSONObject(it.substring(it.indexOf('{'))).optString("ControlURL") } catch (_: Exception) { "" } }.orEmpty()
        val wanted = srv.ifEmpty { "https://controlplane.tailscale.com" }
        if (current.isNotEmpty() && current != wanted && !(srv.isEmpty() && current.contains("tailscale.com"))) cli(p, listOf("logout"), 20)
        val args = mutableListOf("up", "--reset", "--hostname=$host", "--accept-dns=false", "--accept-routes=false", "--timeout=25s")
        if (srv.isNotEmpty()) args += "--login-server=$srv"
        val keyFile = File(stateDir(p), ".authkey")
        if (!authKey.isNullOrBlank()) {
            keyFile.writeText(authKey.trim())
            try { android.system.Os.chmod(keyFile.path, 0x180) } catch (_: Exception) {}
            args += "--auth-key=file:/var/lib/tailscale/.authkey"
        }
        AppLog.i(tr("Fernzugriff: Anmeldung gestartet", "Remote access: sign-in started") + if (srv.isNotEmpty()) tr(" (eigener Server)", " (own server)") else " (Tailscale)")
        val res = try { cli(p, args, 40) } finally { keyFile.delete() }
        refresh(p)
        if (state == "running" || authUrl.isNotEmpty()) return
        val why = res.text.lines().map { it.trim() }.lastOrNull { it.isNotEmpty() && !it.startsWith("To authenticate") && !it.startsWith("http") }
        loginError = tr("Anmeldung fehlgeschlagen", "Sign-in failed") + if (why != null) ": $why" else ""
        AppLog.i(tr("Fernzugriff: $loginError", "Remote access: $loginError"))
    }

    fun logout(p: Paths): String? {
        if (daemon?.isAlive != true) return tr("Tailscale läuft nicht", "Tailscale is not running")
        cli(p, listOf("logout"), 20)
        loginError = ""
        blockedApplied = false
        AppLog.i(tr("Fernzugriff: abgemeldet", "Remote access: signed out"))
        refresh(p)
        return null
    }

    // ---- Ablauf ------------------------------------------------------------------------------------------

    /** Beim Start des Dienstes und nach einem HA-Update. */
    fun startIfEnabled(p: Paths) { if (enabled(p)) start(p) }

    @Synchronized private fun start(p: Paths) {
        if (worker?.isAlive == true) return
        paths = p
        stopping = false
        worker = Thread({ run(p) }, "remote").apply { isDaemon = true; start() }
    }

    fun stop() {
        stopping = true
        worker?.interrupt()
        daemon?.let { d ->
            try { d.destroy(); if (!d.waitFor(8, TimeUnit.SECONDS)) d.destroyForcibly() } catch (_: Exception) {}
        }
        Procs.stop(isTailscaled, 8000)
        daemon = null
        ip = ""; authUrl = ""; blockedApplied = false
    }

    private fun run(p: Paths) {
        var fails = 0
        try {
            Procs.stop(isTailscaled) // Reste eines früheren Laufs
            while (!stopping) {
                if (!ensureInstalled(p)) {
                    set("error", tr("Tailscale konnte nicht installiert werden (Internet?)", "Could not install Tailscale (internet?)"))
                    sleep(60_000L shl minOf(fails++, 3)); continue
                }
                set("starting")
                stateDir(p).mkdirs()
                File(stateDir(p), "tailscaled.sock").delete()
                val pr = proot(p)
                val pb = ProcessBuilder(pr.command(listOf(
                    "tailscaled", "--tun=userspace-networking", "--statedir=/var/lib/tailscale",
                    "--socket=$SOCK", "--port=0", "--no-logs-no-support",
                ))).redirectErrorStream(true).directory(p.files)
                pb.environment().putAll(pr.hostEnv())
                val proc = pb.start()
                daemon = proc
                Thread({
                    try { proc.inputStream.bufferedReader().useLines { ls -> ls.forEach { keep(it) } } } catch (_: Exception) {}
                }, "remote-log").apply { isDaemon = true; start() }
                val started = System.currentTimeMillis()
                // Zustand regelmäßig abfragen, solange tailscaled läuft
                sleep(3000)
                while (!stopping && proc.isAlive) {
                    refresh(p)
                    if (state == "running" && !blockedApplied) blockLocalPorts(p)
                    sleep(if (state == "running") 30_000 else 5_000)
                }
                if (stopping) break
                val code = try { proc.exitValue() } catch (_: Exception) { -1 }
                daemon = null; ip = ""; blockedApplied = false
                fails = if (System.currentTimeMillis() - started > 300_000) 0 else fails + 1
                val pause = (10L shl minOf(fails, 5)).coerceAtMost(300)
                set("error", tr("Tailscale beendet (Code $code), neuer Versuch in $pause s", "Tailscale exited (code $code), retrying in $pause s"))
                AppLog.raw(tr("[tailscaled] letzte Zeilen:\n", "[tailscaled] last lines:\n") + synchronized(tail) { tail.takeLast(15).joinToString("\n") })
                sleep(pause * 1000)
            }
        } catch (_: InterruptedException) {
        } catch (e: Throwable) {
            AppLog.e(tr("Fernzugriff: Fehler im Ablauf", "Remote access: unexpected error"), e)
            set("error", e.message ?: tr("Fehler", "Error"))
        }
    }

    private fun sleep(ms: Long) = Thread.sleep(ms)

    private fun keep(line: String) {
        synchronized(tail) { tail.addLast(line); while (tail.size > 200) tail.removeFirst() }
    }

    /** Zeilen von tailscaled für „Diagnose teilen“. */
    fun recentLog(): String = synchronized(tail) { tail.joinToString("\n") }

    private fun ensureInstalled(p: Paths): Boolean {
        if (File(p.rootfs, "usr/sbin/tailscaled").exists()) return true
        set("installing")
        AppLog.i(tr("Fernzugriff: installiere Tailscale (einmalig, etwa 15 MB) …", "Remote access: installing Tailscale (once, about 15 MB) …"))
        val res = cli(p, listOf("apk", "add", "--no-cache", "tailscale"), 300, raw = true)
        val ok = File(p.rootfs, "usr/sbin/tailscaled").exists()
        if (!ok) AppLog.e(tr("Fernzugriff: Installation fehlgeschlagen: ${res.text.lines().lastOrNull { it.isNotBlank() } ?: "?"}", "Remote access: installation failed: ${res.text.lines().lastOrNull { it.isNotBlank() } ?: "?"}"))
        return ok
    }

    /** `tailscale status --json` lesen und Zustand übernehmen. */
    private fun refresh(p: Paths) {
        val out = cli(p, listOf("status", "--json"), 20).text.takeIf { '{' in it } ?: return
        val js = try { JSONObject(out.substring(out.indexOf('{'))) } catch (_: Exception) { return }
        version = js.optString("Version").substringBefore('-')
        val self = js.optJSONObject("Self")
        ip = self?.optJSONArray("TailscaleIPs")?.let { a -> (0 until a.length()).map { a.getString(it) }.firstOrNull { '.' in it } }.orEmpty()
        dnsName = self?.optString("DNSName")?.trimEnd('.').orEmpty()
        tailnet = js.optJSONObject("CurrentTailnet")?.optString("Name").orEmpty()
        authUrl = js.optString("AuthURL")
        when (val bs = js.optString("BackendState")) {
            "Running" -> set("running")
            "NeedsLogin", "NoState" -> { ip = ""; set("needs_login") }
            "NeedsMachineAuth" -> set("needs_login", tr("Gerät muss im Tailnet noch freigegeben werden", "Device still has to be approved in the tailnet"))
            "Stopped" -> set("needs_login", "angehalten")
            "Starting" -> set("starting")
            else -> set("starting", bs)
        }
    }

    /** Dienste ohne Passwort aus dem Tailnet sperren (siehe Kopf der Datei). */
    private fun blockLocalPorts(p: Paths) {
        var ok = true
        for (port in BLOCKED_PORTS) {
            val res = cli(p, listOf("serve", "--bg", "--tcp", "$port", "tcp://127.0.0.1:9"), 20)
            if (res.code != 0) { ok = false; AppLog.i(tr("Fernzugriff: Anschluss $port ließ sich nicht sperren: ${res.text.trim().lines().lastOrNull().orEmpty()}", "Remote access: could not block port $port: ${res.text.trim().lines().lastOrNull().orEmpty()}")) }
        }
        blockedApplied = ok
        if (ok) AppLog.i(tr("Fernzugriff: Dienste ohne Passwort (MQTT, Zigbee2MQTT, ESPHome) sind aus dem Tailnet gesperrt", "Remote access: services without a password (MQTT, Zigbee2MQTT, ESPHome) are blocked from the tailnet"))
    }

    private class Res(val code: Int, val text: String) { fun ok() = if (code == 0) text else null }

    /** CLI-Aufruf im Linux (Ausgabe + Fehlerausgabe). raw = ganzer Befehl, sonst `tailscale --socket=… <args>`. */
    private fun cli(p: Paths, args: List<String>, timeoutSec: Long, raw: Boolean = false): Res = try {
        val pr = proot(p)
        val cmd = if (raw) args else listOf("tailscale", "--socket=$SOCK") + args
        val pb = ProcessBuilder(pr.command(cmd)).redirectErrorStream(true).directory(p.files)
        pb.environment().putAll(pr.hostEnv())
        val proc = pb.start()
        val text = StringBuffer()
        val reader = Thread({ try { text.append(proc.inputStream.bufferedReader().readText()) } catch (_: Exception) {} }).apply { start() }
        if (!proc.waitFor(timeoutSec, TimeUnit.SECONDS)) { proc.destroyForcibly(); reader.join(1000); Res(-1, text.toString()) }
        else { reader.join(2000); Res(proc.exitValue(), text.toString()) }
    } catch (e: Exception) { Res(-1, e.message ?: "") }
}
