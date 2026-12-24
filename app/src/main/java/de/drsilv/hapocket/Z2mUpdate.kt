package de.drsilv.hapocket

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Zigbee2MQTT aktuell halten (Issue #3, 20.12.2026).
 *
 * Bisher kam Zigbee2MQTT nur aus den Alpine-Paketen (`apk add zigbee2mqtt`) und blieb auf dem Stand,
 * den das Alpine im Home-Assistant-Image hat (z. B. 2.11 statt 2.14). Neue Geräte kennt aber nur das
 * aktuelle Zigbee2MQTT. Deshalb: auf Wunsch die offizielle Version von npm holen.
 *
 * - Liegt außerhalb des Linux in files/z2m/<version> (im Linux: /opt/z2m) → übersteht HA-Updates,
 *   kommt nicht ins HA-Backup (~85 MB). Node.js kommt weiter aus Alpine.
 * - Die Alpine-Version bleibt installiert und gilt, solange nichts anderes gewählt ist
 *   (bestehende Installationen ändern sich also erst, wenn jemand „Installieren“ drückt).
 * - Vor dem Umschalten werden die Zigbee2MQTT-Daten gesichert. Meldet die neue Version nicht innerhalb
 *   von [START_TIMEOUT_S] Sekunden „Zigbee2MQTT started“, geht es zur alten Version und den alten Daten zurück.
 *   Diese Probezeit steht in einer Datei ([Z2mProbation]) und läuft nach einem Neustart der App weiter.
 * - Am ESP32-C6 ändert sich nichts (PRIO 1+: Firmware bleibt, wie sie ist).
 */
object Z2mUpdate {
    const val MOUNT = "/opt/z2m"
    private const val START_TIMEOUT_S = 300
    private const val ALPINE = "alpine"

    fun dir(p: Paths) = File(p.files, "z2m")
    private fun currentFile(p: Paths) = File(dir(p), "current")
    private fun previousFile(p: Paths) = File(dir(p), "previous")
    private fun main(p: Paths, v: String) = File(dir(p), "$v/node_modules/zigbee2mqtt/index.js")

    @Volatile var latest: String? = null
        private set
    @Volatile var busy = false
        private set
    @Volatile var lastError: String? = null
        private set
    @Volatile var note: String? = null
        private set
    /** Zeitpunkt der letzten Meldung „Zigbee2MQTT started“ (setzt [Zigbee] beim Mitlesen). */
    @Volatile var startedAt = 0L

    /** Gewählte npm-Version, falls vorhanden; sonst null (= Alpine-Paket). */
    fun current(p: Paths): String? {
        val v = try { currentFile(p).readText().trim() } catch (_: Exception) { "" }
        return v.takeIf { it.isNotEmpty() && main(p, it).exists() }
    }

    fun alpineVersion(p: Paths): String? = try {
        JSONObject(File(p.rootfs, "usr/lib/zigbee2mqtt/package.json").readText()).optString("version").ifEmpty { null }
    } catch (_: Exception) { null }

    fun installed(p: Paths): String? = current(p) ?: alpineVersion(p)
    fun source(p: Paths) = if (current(p) != null) "npm" else ALPINE

    /** Befehl im Linux, mit dem Zigbee2MQTT gestartet wird. */
    fun command(p: Paths): List<String> =
        current(p)?.let { listOf("node", "$MOUNT/$it/node_modules/zigbee2mqtt/index.js") } ?: listOf("zigbee2mqtt")

    /** Node-Version im Linux (aus der apk-Datenbank), z. B. "24.11.1". */
    private fun nodeVersion(p: Paths): String? = try {
        val lines = File(p.rootfs, "lib/apk/db/installed").readLines()
        val i = lines.indexOf("P:nodejs")
        if (i < 0) null else lines.drop(i + 1).takeWhile { it.isNotEmpty() }
            .firstOrNull { it.startsWith("V:") }?.substring(2)?.substringBefore('-')
    } catch (_: Exception) { null }

    /** Neueste Version bei npm nachsehen (kleine Abfrage, nur der Eintrag „latest“). */
    fun check(p: Paths) {
        if (!Zigbee.enabled(p)) return
        try {
            val c = (URL("https://registry.npmjs.org/zigbee2mqtt/latest").openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000; readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
            }
            val j = c.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            val v = j.getString("version")
            val have = installed(p)
            val node = nodeVersion(p)
            val engines = j.optJSONObject("engines")?.optString("node").orEmpty()
            note = when {
                have != null && major(v) != major(have) ->
                    tr("Neue Hauptversion $v – kommt erst mit einem App-Update", "New major version $v – will come with an app update")
                node != null && engines.isNotEmpty() && !Semver.satisfies(node, engines) ->
                    tr("Zigbee2MQTT $v braucht Node.js $engines, im Gerät ist $node", "Zigbee2MQTT $v needs Node.js $engines, the device has $node")
                else -> null
            }
            latest = if (note == null) v else have
            if (note != null) AppLog.i("Zigbee2MQTT: $note")
            else if (have != null && Semver.compare(v, have) > 0) AppLog.i(tr("Update verfügbar: Zigbee2MQTT $have → $v", "Update available: Zigbee2MQTT $have → $v"))
        } catch (e: Exception) {
            AppLog.i(tr("Zigbee2MQTT: Update-Prüfung nicht möglich (${e.message})", "Zigbee2MQTT: could not check for updates (${e.message})"))
        }
    }

    private fun major(v: String) = v.substringBefore('.')

    fun updateAvailable(p: Paths): Boolean {
        val l = latest ?: return false
        val h = installed(p) ?: return false
        return Semver.compare(l, h) > 0
    }

    /**
     * Installiert [latest] und schaltet um. Läuft lange (Download ~30 MB, auf dem Handy 2–10 min) →
     * im eigenen Thread aufrufen. [zigbee] wird zum Umschalten gebraucht.
     */
    @Synchronized fun install(p: Paths, zigbee: Zigbee) {
        if (busy) return
        busy = true; lastError = null
        try {
            if (latest == null) check(p)
            val v = latest ?: error(tr("Neueste Version unbekannt (keine Internetverbindung?)", "Latest version unknown (no internet?)"))
            if (!updateAvailable(p)) error(note ?: tr("Zigbee2MQTT ist schon aktuell ($v)", "Zigbee2MQTT is already up to date ($v)"))
            val before = current(p) ?: ALPINE
            AppLog.i(tr("Zigbee2MQTT: Update ${installed(p)} → $v beginnt", "Zigbee2MQTT: update ${installed(p)} → $v is starting"))
            val proot = Proot(p, extraBinds = listOf(dir(p) to MOUNT))

            // 1. npm bereitstellen (kleines Alpine-Paket, gehört zum Node.js aus dem Image)
            if (!File(p.rootfs, "usr/bin/npm").exists()) {
                if (run(p, proot, listOf("apk", "add", "--no-cache", "npm")) != 0) error(tr("npm konnte nicht installiert werden", "Could not install npm"))
            }
            // 2. Neue Version in einen Zwischenordner holen. --ignore-scripts: nichts wird gebaut, die
            //    serialport-Bausteine bringen fertige Dateien für arm64/musl mit.
            val tmp = File(dir(p), "$v.tmp")
            tmp.deleteRecursively(); tmp.mkdirs()
            val npm = listOf("npm", "install", "--prefix", "$MOUNT/$v.tmp", "--omit=dev", "--ignore-scripts",
                "--no-audit", "--no-fund", "--engine-strict", "--cache", "$MOUNT/.npm-cache", "zigbee2mqtt@$v")
            if (run(p, proot, npm) != 0) { tmp.deleteRecursively(); error(tr("Download von Zigbee2MQTT $v fehlgeschlagen", "Download of Zigbee2MQTT $v failed")) }
            // 3. Probe: lassen sich die nativen Bausteine im Gerät laden?
            val probe = "const r=require('module').createRequire('$MOUNT/$v.tmp/node_modules/zigbee-herdsman/package.json');" +
                "r('@serialport/bindings-cpp').autoDetect();console.log('ok')"
            if (run(p, proot, listOf("node", "-e", probe)) != 0) { tmp.deleteRecursively(); error(tr("Zigbee2MQTT $v läuft auf diesem Gerät nicht", "Zigbee2MQTT $v does not run on this device")) }
            File(dir(p), ".npm-cache").deleteRecursively()
            val target = File(dir(p), v)
            target.deleteRecursively()
            if (!tmp.renameTo(target)) error(tr("Umbenennen fehlgeschlagen", "Renaming failed"))

            // 4. Umschalten: Zigbee2MQTT anhalten, Daten sichern, neue Version eintragen, wieder starten
            val backup = File(dir(p), "daten-vor-$v")
            startedAt = 0L
            val switchedAt = System.currentTimeMillis()
            zigbee.restartZ2m {
                copyData(File(p.config, "zigbee2mqtt"), backup)
                previousFile(p).writeText("$before\n")
                Z2mProbation(dir(p)).begin(v, before)
                currentFile(p).writeText("$v\n")
            }
            AppLog.i(tr("Zigbee2MQTT: auf $v umgeschaltet, warte auf den Start …", "Zigbee2MQTT: switched to $v, waiting for the start …"))

            // 5. Startet sie? Sonst zurück.
            probation(p, zigbee, v, before, switchedAt)
        } catch (e: Exception) {
            lastError = e.message ?: e.toString()
            AppLog.e(tr("Zigbee2MQTT-Update: $lastError", "Zigbee2MQTT update: $lastError"))
        } finally { busy = false }
    }

    /** Wartet auf den Start von [v] und geht sonst zu [before] zurück. Wird Zigbee vorher gestoppt, geht es beim nächsten Start weiter. */
    private fun probation(p: Paths, zigbee: Zigbee, v: String, before: String, since: Long) {
        val end = since + START_TIMEOUT_S * 1000L
        while (startedAt < since && System.currentTimeMillis() < end) {
            if (!zigbee.active) { AppLog.i(tr("Zigbee2MQTT $v: Zigbee wurde gestoppt, der Start wird beim nächsten Mal geprüft", "Zigbee2MQTT $v: Zigbee was stopped, the start will be checked next time")); return }
            Thread.sleep(2000)
        }
        val mark = Z2mProbation(dir(p))
        if (startedAt < since) {
            AppLog.e(tr("Zigbee2MQTT $v ist nicht gestartet – zurück zur vorigen Version ($before)", "Zigbee2MQTT $v did not start – going back to the previous version ($before)"))
            zigbee.restartZ2m {
                restoreData(File(dir(p), "daten-vor-$v"), File(p.config, "zigbee2mqtt"))
                if (before == ALPINE) currentFile(p).delete() else currentFile(p).writeText("$before\n")
                mark.end()
            }
            error(tr("Zigbee2MQTT $v ist nicht gestartet, die vorige Version ist wieder eingesetzt", "Zigbee2MQTT $v did not start, the previous version is back in place"))
        }
        mark.end()
        AppLog.i(tr("Zigbee2MQTT $v läuft", "Zigbee2MQTT $v is running"))
        cleanup(p, keep = setOf(v, before))
    }

    /**
     * Wurde die App während der Probezeit neu gestartet (z. B. durch ihr eigenes Update), die Prüfung
     * fortsetzen – sonst bliebe eine Version, die nicht startet, für immer eingetragen (23.12.2026).
     * Ruft [Zigbee] auf, kurz bevor es Zigbee2MQTT startet.
     */
    fun resumeProbation(p: Paths, zigbee: Zigbee) {
        if (busy) return
        val (v, before) = Z2mProbation(dir(p)).pending(current(p)) ?: return
        busy = true; lastError = null
        val since = System.currentTimeMillis()
        AppLog.i(tr("Zigbee2MQTT: Probezeit von $v läuft noch, warte auf den Start …", "Zigbee2MQTT: still testing $v, waiting for the start …"))
        Thread({
            try { probation(p, zigbee, v, before, since) } catch (e: Exception) {
                lastError = e.message ?: e.toString()
                AppLog.e(tr("Zigbee2MQTT-Update: $lastError", "Zigbee2MQTT update: $lastError"))
            } finally { busy = false }
        }, "z2m-probation").start()
    }

    /** Alte Versionen und Datensicherungen löschen; behalten werden die aktuelle und die vorige. */
    private fun cleanup(p: Paths, keep: Set<String>) {
        (dir(p).listFiles() ?: return).forEach { f ->
            val name = f.name.removePrefix("daten-vor-")
            val isVersion = Regex("\\d+\\.\\d+\\.\\d+.*").matches(name)
            if (f.isDirectory && isVersion && name !in keep) f.deleteRecursively()
        }
    }

    /** Daten kopieren ohne die Protokolle (können groß sein und werden nicht gebraucht). */
    private fun copyData(src: File, dst: File) {
        dst.deleteRecursively()
        src.walkTopDown().onEnter { it.name != "log" || it.parentFile != src }.forEach { f ->
            val t = File(dst, f.relativeTo(src).path)
            if (f.isDirectory) t.mkdirs() else f.copyTo(t, overwrite = true)
        }
    }

    private fun restoreData(backup: File, dst: File) {
        if (!backup.isDirectory) return
        backup.walkTopDown().forEach { f ->
            val t = File(dst, f.relativeTo(backup).path)
            if (f.isDirectory) t.mkdirs() else f.copyTo(t, overwrite = true)
        }
    }

    private fun run(p: Paths, proot: Proot, inner: List<String>): Int {
        val pb = ProcessBuilder(proot.command(inner)).redirectErrorStream(true).directory(p.files)
        pb.environment().putAll(proot.hostEnv())
        val pr = pb.start()
        pr.inputStream.bufferedReader().useLines { lines -> lines.forEach { AppLog.raw("[z2m-update] $it") } }
        return pr.waitFor()
    }
}

/** Merkt sich in [dir], dass eine neue Version noch nicht bewiesen hat, dass sie startet. */
class Z2mProbation(dir: File) {
    private val file = File(dir, "probation")

    fun begin(version: String, before: String) = file.writeText("$version\n$before\n")
    fun end() { file.delete() }

    /** (neue Version, vorige Version), oder null. Ist inzwischen etwas anderes als [current] eingetragen, gilt der Vermerk nicht mehr. */
    fun pending(current: String?): Pair<String, String>? {
        val l = try { file.readLines().map { it.trim() } } catch (_: Exception) { return null }
        if (l.size < 2 || l[0].isEmpty() || l[1].isEmpty() || l[0] != current) { end(); return null }
        return l[0] to l[1]
    }
}

/** Kleiner Versionsvergleich, reicht für Zigbee2MQTT- und Node-Versionen. */
object Semver {
    private fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-').split('.')
        .map { it.toIntOrNull() ?: 0 }.let { it + List(maxOf(0, 3 - it.size)) { 0 } }

    fun compare(a: String, b: String): Int {
        val x = parts(a); val y = parts(b)
        for (i in 0 until 3) if (x[i] != y[i]) return x[i].compareTo(y[i])
        return 0
    }

    /** Versteht Bereiche wie "^22.2.0 || ^24 || <=26.2" oder ">=20.0.0 <25". */
    fun satisfies(v: String, range: String): Boolean = range.split("||").any { alt ->
        alt.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.all { one(v, it) }
    }

    private fun one(v: String, c: String): Boolean {
        val op = Regex("^(\\^|~|>=|<=|>|<|=)?(.*)$").find(c)!!.groupValues
        val ref = op[2]
        val cmp = compare(v, ref)
        return when (op[1]) {
            "^" -> cmp >= 0 && parts(v)[0] == parts(ref)[0]
            "~" -> cmp >= 0 && parts(v)[0] == parts(ref)[0] && parts(v)[1] == parts(ref)[1]
            ">=" -> cmp >= 0
            "<=" -> if (ref.count { it == '.' } < 2) compare(v, ref) <= 0 || sameTo(v, ref) else cmp <= 0
            ">" -> cmp > 0
            "<" -> cmp < 0
            else -> if (ref.count { it == '.' } < 2) sameTo(v, ref) else cmp == 0
        }
    }

    /** "26.2" deckt alle 26.2.x ab, "24" alle 24.x.x. */
    private fun sameTo(v: String, ref: String): Boolean {
        val n = ref.split('.').size
        return parts(v).take(n) == parts(ref).take(n)
    }
}
