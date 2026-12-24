package de.drsilv.hapocket

import android.system.Os
import com.github.luben.zstd.ZstdInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * Holt das offizielle Home-Assistant-Image (ghcr.io, arm64) und entpackt es Schicht für Schicht
 * in einen Ordner. Das ist danach ein komplettes kleines Linux mit Home Assistant drin.
 *
 * Fortschritt wird in state.json gemerkt: bricht es ab, geht es bei der nächsten Schicht weiter.
 */
class ImageInstaller(
    private val paths: Paths,
    // Standard: Home Assistant. Für den ESPHome Builder dasselbe mit dem ESPHome-Image (siehe [forEsphome]).
    private val repo: String = REPO,
    private val rootfs: File = paths.rootfs,
    private val stateFile: File = paths.stateFile,
    private val envFile: File = paths.envFile,
    private val marker: File = paths.installedMarker,
    private val label: String = "Home Assistant",
    /** Im Hintergrund laden (Home Assistant läuft weiter): Fortschritt nur ins Protokoll, nicht in den Status. */
    private val quiet: Boolean = false,
) {

    companion object {
        const val REGISTRY = "https://ghcr.io"
        const val REPO = "home-assistant/home-assistant"
        const val DEFAULT_TAG = "stable"
        const val ESPHOME_REPO = "esphome/esphome"

        /** Offizielles ESPHome-Image (Debian, arm64, ~260 MB) als zweites Linux für den ESPHome Builder. */
        fun forEsphome(p: Paths) = ImageInstaller(
            p, ESPHOME_REPO, p.esphomeRootfs, p.esphomeState, p.esphomeEnv, p.esphomeInstalled, "ESPHome",
        )

        /** Neue Home-Assistant-Version neben die laufende laden, siehe [SystemSwap]. */
        fun forUpdate(p: Paths, s: SystemSwap) = ImageInstaller(
            p, REPO, s.newRootfs, s.newState, s.newEnv, s.newMarker, quiet = true,
        )

        /** Ist der Speicher voll? (steckt oft in einer Ursache weiter innen) */
        fun isDiskFull(e: Throwable): Boolean = generateSequence(e) { it.cause }.any {
            (it as? android.system.ErrnoException)?.errno == android.system.OsConstants.ENOSPC ||
                it.message.orEmpty().let { m -> "ENOSPC" in m || "No space left" in m }
        }

        /** Darunter gilt der Speicher als voll, auch wenn der Fehler anders heißt (z. B. „Datei nicht gefunden“). */
        private const val FULL_BYTES = 30_000_000L
        private const val RESERVE_BYTES = 200_000_000L

        /**
         * So viel muss für eine Schicht mindestens frei sein: der Rest des Downloads und die entpackten Dateien,
         * die nie kleiner sind als der Download. Bewusst knapp gerechnet, damit niemand zu Unrecht gestoppt wird.
         */
        fun neededForLayer(size: Long, loaded: Long): Long = (size - loaded).coerceAtLeast(0) + size + RESERVE_BYTES
        private const val ACCEPT_INDEX = "application/vnd.oci.image.index.v1+json, " +
            "application/vnd.docker.distribution.manifest.list.v2+json"
        private const val ACCEPT_MANIFEST = "application/vnd.oci.image.manifest.v1+json, " +
            "application/vnd.docker.distribution.manifest.v2+json"
    }

    @Volatile var cancelled = false

    /** Letzter Fortschritt (z. B. „Schicht 3/16 herunterladen“), für die Anzeige in Home Assistant. */
    @Volatile var progress = ""
        private set
    /** Geladener Anteil in Prozent (nach Größe der Schichten), null solange unbekannt. */
    @Volatile var percent: Int? = null
        private set
    private var bytesBefore = 0L   // Größe aller Schichten vor der aktuellen
    private var bytesTotal = 0L

    /** Home Assistant zeigt den Fortschritt oben in der App; andere Images (ESPHome) nur im Protokoll. */
    private fun status(s: String) {
        progress = s
        if (repo == REPO && !quiet) AppLog.setStatus(s) else AppLog.i(s)
    }

    private var token: String? = null

    fun isInstalled(): Boolean = marker.exists()

    /** Neueste Home-Assistant-Version auf dem Server (nur drei kleine Abfragen, kein Download). */
    fun latestVersion(tag: String = DEFAULT_TAG): String {
        token = fetchToken()
        val index = JSONObject(httpGetString("$REGISTRY/v2/$repo/manifests/$tag", ACCEPT_INDEX + ", " + ACCEPT_MANIFEST))
        val manifest = JSONObject(httpGetString("$REGISTRY/v2/$repo/manifests/${pickArm64(index)}", ACCEPT_MANIFEST))
        val cfgDigest = manifest.getJSONObject("config").getString("digest")
        val cfg = JSONObject(httpGetString("$REGISTRY/v2/$repo/blobs/$cfgDigest", "*/*"))
        return cfg.optJSONObject("config")?.optJSONObject("Labels")?.optString("org.opencontainers.image.version").orEmpty()
    }

    fun install(tag: String = DEFAULT_TAG) {
        rootfs.mkdirs()
        paths.downloads.mkdirs()
        val state = loadState()

        status(tr("Lade Bauplan von $label ($tag)…", "Loading manifest of $label ($tag)…"))
        token = fetchToken()
        val index = JSONObject(httpGetString("$REGISTRY/v2/$repo/manifests/$tag", ACCEPT_INDEX + ", " + ACCEPT_MANIFEST))
        val manifestDigest = pickArm64(index)
        val manifest = JSONObject(httpGetString("$REGISTRY/v2/$repo/manifests/$manifestDigest", ACCEPT_MANIFEST))

        // Wenn sich das Image geändert hat (neue HA-Version), von vorn anfangen
        if (state.optString("manifest") != manifestDigest) {
            if (state.has("manifest")) {
                AppLog.i(tr("Neue Image-Version – alter Ordner wird gelöscht", "New image version – deleting the old folder"))
                SystemSwap.deleteTree(rootfs); rootfs.mkdirs()
            }
            marker.delete()
            state.put("manifest", manifestDigest).put("done", 0)
            saveState(state)
        }

        // Umgebungsvariablen (PATH usw.) aus der Image-Konfiguration merken
        val cfgDigest = manifest.getJSONObject("config").getString("digest")
        val cfg = JSONObject(httpGetString("$REGISTRY/v2/$repo/blobs/$cfgDigest", "*/*"))
        val env = cfg.optJSONObject("config")?.optJSONArray("Env")
        envFile.writeText(buildString {
            if (env != null) for (i in 0 until env.length()) {
                val e = env.getString(i)
                if (!e.startsWith("S6_")) append(e).append('\n')
            }
        })
        val version = cfg.optJSONObject("config")?.optJSONObject("Labels")
            ?.optString("org.opencontainers.image.version").orEmpty()
        if (version.isNotEmpty()) AppLog.i(tr("$label: Version im Image: $version", "$label: version in the image: $version"))

        val layers = manifest.getJSONArray("layers")
        val total = layers.length()
        var totalMb = 0L
        for (i in 0 until total) totalMb += layers.getJSONObject(i).getLong("size")
        bytesTotal = totalMb
        AppLog.i(tr("Image hat $total Schichten, zusammen ${totalMb / 1_000_000} MB zum Herunterladen", "Image has $total layers, ${totalMb / 1_000_000} MB to download in total"))

        bytesBefore = (0 until state.optInt("done", 0)).sumOf { layers.getJSONObject(it).getLong("size") }
        for (i in state.optInt("done", 0) until total) {
            if (cancelled) throw InterruptedException("abgebrochen")
            val layer = layers.getJSONObject(i)
            val digest = layer.getString("digest")
            val size = layer.getLong("size")
            val type = layer.getString("mediaType")
            val blob = File(paths.downloads, digest.replace(':', '_'))

            val free = freeBytes()
            val need = neededForLayer(size, blob.length())
            if (free < need) throw java.io.IOException(tr("No space left: ${free / 1_000_000} MB frei, für Schicht ${i + 1}/$total mindestens ${need / 1_000_000} MB nötig", "No space left: ${free / 1_000_000} MB free, layer ${i + 1}/$total needs at least ${need / 1_000_000} MB"))

            status(tr("$label: Schicht ${i + 1}/$total herunterladen (${size / 1_000_000} MB)", "$label: downloading layer ${i + 1}/$total (${size / 1_000_000} MB)"))
            download("$REGISTRY/v2/$repo/blobs/$digest", blob, size, digest)

            status(tr("$label: Schicht ${i + 1}/$total entpacken", "$label: unpacking layer ${i + 1}/$total"))
            extractLayer(blob, type)
            blob.delete()
            bytesBefore += size

            state.put("done", i + 1); saveState(state)
        }

        postInstallFixes()
        marker.writeText(manifestDigest + "\n" + version + "\n")
        status(tr("$label: Einrichtung fertig", "$label: setup finished"))
    }

    // ---------- Registry ----------

    private fun fetchToken(): String {
        token = null   // die Anfrage selbst geht ohne Anmeldung; über open() gelten die Zeitlimits
        val txt = httpGetString("$REGISTRY/token?scope=repository:$repo:pull&service=ghcr.io", "application/json")
        return JSONObject(txt).getString("token")
    }

    private fun pickArm64(index: JSONObject): String {
        val list = index.optJSONArray("manifests") ?: error(tr("Kein Multi-Arch-Index gefunden", "No multi-arch index found"))
        for (i in 0 until list.length()) {
            val m = list.getJSONObject(i)
            val p = m.optJSONObject("platform") ?: continue
            if (p.optString("architecture") == "arm64" && p.optString("os") == "linux") return m.getString("digest")
        }
        error(tr("Keine arm64-Version im Image gefunden", "No arm64 version found in the image"))
    }

    /** Öffnet eine Verbindung; Weiterleitungen (zum Speicher-Server) werden ohne Token verfolgt. */
    private fun open(url: String, accept: String, rangeFrom: Long = 0): HttpURLConnection {
        var u = url
        var withAuth = true
        repeat(6) {
            val c = (URL(u).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 30_000
                readTimeout = 60_000
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "HA-Pocket")
                if (withAuth) token?.let { setRequestProperty("Authorization", "Bearer $it") }
                if (rangeFrom > 0) setRequestProperty("Range", "bytes=$rangeFrom-")
            }
            val code = c.responseCode
            if (code in 300..399) {
                u = URL(URL(u), c.getHeaderField("Location")).toString()
                withAuth = false
                c.disconnect()
            } else if (code >= 400) {
                val body = try { c.errorStream?.bufferedReader()?.readText()?.take(300) } catch (_: Exception) { null }
                c.disconnect()
                error(tr("HTTP $code bei $u ${body.orEmpty()}", "HTTP $code at $u ${body.orEmpty()}"))
            } else return c
        }
        error(tr("Zu viele Weiterleitungen: $url", "Too many redirects: $url"))
    }

    private fun httpGetString(url: String, accept: String): String =
        open(url, accept).let { c -> c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }.also { c.disconnect() } }

    private fun download(url: String, target: File, size: Long, digest: String) {
        var attempt = 0
        while (true) {
            try {
                val have = if (target.exists()) target.length() else 0L
                if (have == size && sha256(target) == digest.substringAfter(':')) return
                if (have >= size) target.delete()
                val from = if (target.exists()) target.length() else 0L
                val c = open(url, "*/*", from)
                val append = from > 0 && c.responseCode == 206
                FileOutputStream(target, append).use { out ->
                    c.inputStream.use { input ->
                        val buf = ByteArray(256 * 1024)
                        var done = if (append) from else 0L
                        var lastLog = 0L
                        while (true) {
                            if (cancelled) throw InterruptedException("abgebrochen")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (bytesTotal > 0) percent = ((bytesBefore + done) * 100 / bytesTotal).toInt().coerceAtMost(99)
                            if (done - lastLog > 20_000_000) {
                                lastLog = done
                                AppLog.i("  … ${done / 1_000_000} / ${size / 1_000_000} MB")
                            }
                        }
                    }
                }
                c.disconnect()
                if (sha256(target) != digest.substringAfter(':')) {
                    target.delete(); error(tr("Prüfsumme stimmt nicht – Datei beschädigt", "Checksum does not match – file is damaged"))
                }
                return
            } catch (e: InterruptedException) {
                throw e
            } catch (e: Exception) {
                attempt++
                AppLog.e(tr("Download-Problem (Versuch $attempt)", "Download problem (attempt $attempt)"), e)
                if (attempt >= 5) throw e
                if (e.message?.contains("HTTP 401") == true || e.message?.contains("HTTP 403") == true) token = fetchToken()
                Thread.sleep(3000L * attempt)
            }
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(f).use { s ->
            val buf = ByteArray(1 shl 20)
            while (true) { val n = s.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ---------- Entpacken ----------

    private fun extractLayer(blob: File, mediaType: String) {
        val raw: InputStream = BufferedInputStream(FileInputStream(blob), 1 shl 20)
        val stream = when {
            mediaType.endsWith("zstd") -> ZstdInputStream(raw)
            mediaType.endsWith("gzip") || mediaType.endsWith("tar.gzip") -> GZIPInputStream(raw, 1 shl 16)
            else -> GZIPInputStream(raw, 1 shl 16)
        }
        val root = rootfs.canonicalFile
        var count = 0
        TarArchiveInputStream(BufferedInputStream(stream, 1 shl 20)).use { tar ->
            while (true) {
                if (cancelled) throw InterruptedException("abgebrochen")
                val entry = tar.nextEntry ?: break
                try {
                    handleEntry(root, entry, tar)
                } catch (e: Exception) {
                    // Speicher voll: abbrechen, sonst gälte die Schicht als fertig, obwohl Dateien fehlen
                    if (isDiskFull(e)) throw e
                    if (freeBytes() < FULL_BYTES) throw java.io.IOException("No space left: ${entry.name}", e)
                    AppLog.e(tr("Konnte ${entry.name} nicht entpacken", "Could not unpack ${entry.name}"), e)
                }
                count++
            }
        }
        AppLog.i(tr("  $count Einträge entpackt", "  $count entries unpacked"))
    }

    private fun safePath(root: File, name: String): File? {
        val clean = name.trimStart('.', '/').removePrefix("./")
        if (clean.isEmpty()) return null
        if (clean.split('/').any { it == ".." }) return null
        return resolveInRoot(root, clean)
    }

    /**
     * Löst Ordner-Verweise (Symlinks) im Pfad so auf, wie es das Linux im Ordner später täte:
     * Ein absolutes Ziel wie "/run" zählt ab dem Linux-Ordner, nicht ab dem Android-Dateisystem.
     * Ohne das würde z. B. "var/run/x" (mit var/run -> /run) außerhalb landen und verloren gehen.
     * Der letzte Pfadteil selbst wird nicht aufgelöst – er ist das, was gerade angelegt wird.
     */
    private fun resolveInRoot(root: File, rel: String): File {
        val parts = rel.split('/').filter { it.isNotEmpty() && it != "." }
        val todo = ArrayDeque(parts.dropLast(1))
        var cur = root
        var hops = 0
        while (todo.isNotEmpty()) {
            val p = todo.removeFirst()
            if (p == "..") {
                if (cur != root) cur = cur.parentFile ?: root
                continue
            }
            val next = File(cur, p)
            if (hops < 40 && isSymlink(next)) {
                hops++
                val link = try { Os.readlink(next.path) } catch (_: Exception) { null }
                if (link != null) {
                    if (link.startsWith("/")) cur = root
                    link.split('/').filter { it.isNotEmpty() && it != "." }.reversed().forEach { todo.addFirst(it) }
                    continue
                }
            }
            cur = next
        }
        return File(cur, parts.last())
    }

    private fun handleEntry(root: File, e: TarArchiveEntry, tar: TarArchiveInputStream) {
        val target = safePath(root, e.name) ?: return
        val base = target.name

        // Docker-"Whiteouts": Dateien, die eine höhere Schicht löscht
        if (base == ".wh..wh..opq") {
            target.parentFile?.listFiles()?.forEach { it.deleteRecursively() }
            return
        }
        if (base.startsWith(".wh.")) {
            val victim = File(target.parentFile, base.removePrefix(".wh."))
            deleteAny(victim)
            return
        }

        target.parentFile?.let { ensureDir(it) }
        val mode = e.mode and 0x1ff // nur rwx-Bits

        when {
            e.isDirectory -> {
                if (isSymlink(target) || (target.exists() && !target.isDirectory)) deleteAny(target)
                ensureDir(target)
                chmod(target, mode or 0x1c0) // Besitzer immer rwx, sonst können spätere Schichten nicht schreiben
            }
            e.isSymbolicLink -> {
                deleteAny(target)
                Os.symlink(e.linkName, target.path)
            }
            e.isLink -> {
                // Harte Links mag Android nicht immer – dann kopieren
                val src = safePath(root, e.linkName) ?: return
                deleteAny(target)
                try {
                    Os.link(src.path, target.path)
                } catch (_: Exception) {
                    src.copyTo(target, overwrite = true)
                    chmod(target, (Os.stat(src.path).st_mode and 0x1ff) or 0x180)
                }
            }
            e.isFile -> {
                if (isLinkOrExists(target) && (target.isDirectory || isSymlink(target))) deleteAny(target)
                FileOutputStream(target).use { out -> tar.copyTo(out, 1 shl 16) }
                chmod(target, mode or 0x180)
            }
            else -> { /* Geräte, FIFOs: braucht man in proot nicht */ }
        }
    }

    private fun ensureDir(d: File) {
        if (d.isDirectory) return
        if (isSymlink(d)) return // Ordner-Symlink (z. B. /lib -> usr/lib) – nicht anfassen
        if (!d.mkdirs() && !d.isDirectory) throw java.io.IOException(tr("Ordner ${d.name} lässt sich nicht anlegen", "Cannot create folder ${d.name}"))
    }

    private fun freeBytes(): Long = try { android.os.StatFs(rootfs.path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }

    private fun isSymlink(f: File): Boolean = try {
        android.system.OsConstants.S_ISLNK(Os.lstat(f.path).st_mode)
    } catch (_: Exception) { false }

    private fun isLinkOrExists(f: File) = f.exists() || isSymlink(f)

    private fun deleteAny(f: File) {
        if (isSymlink(f)) { f.delete(); return }
        if (f.isDirectory) f.deleteRecursively() else if (f.exists()) f.delete()
    }

    private fun chmod(f: File, mode: Int) {
        try { Os.chmod(f.path, mode) } catch (_: Exception) {}
    }

    // ---------- Nacharbeiten ----------

    private fun postInstallFixes() {
        val etc = File(rootfs, "etc").apply { mkdirs() }
        // Namensauflösung: Android hat kein /etc/resolv.conf, also feste DNS-Server
        File(etc, "resolv.conf").apply { delete() }.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        File(etc, "hosts").apply { delete() }.writeText("127.0.0.1 localhost\n::1 localhost ip6-localhost\n")
        File(rootfs, "tmp").mkdirs()
        File(rootfs, "config").mkdirs()
    }

    // ---------- Zustand ----------

    private fun loadState(): JSONObject =
        try { JSONObject(stateFile.readText()) } catch (_: Exception) { JSONObject() }

    private fun saveState(s: JSONObject) { stateFile.writeText(s.toString()) }
}
