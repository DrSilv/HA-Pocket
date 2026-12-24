package de.drsilv.hapocket

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * „Diagnose teilen“: Geräte-Infos und das Protokoll als Textdatei, zum Anhängen an einen
 * Fehlerbericht. Private Angaben (IP- und MAC-Adressen, Zigbee-Kennungen, E-Mail-Adressen)
 * werden vorher unkenntlich gemacht. Es wird nichts automatisch verschickt – der Nutzer
 * entscheidet im Teilen-Menü selbst, wohin.
 */
object Diagnose {
    private const val APP_LINES = 1500
    private const val HA_LINES = 300

    fun share(ctx: Context) {
        val text = build(ctx)
        val dir = File(ctx.cacheDir, "diagnose").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val name = "HA-Pocket-Diagnose-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.ROOT).format(Date()) + ".txt"
        File(dir, name).writeText(text)
        // Zusätzlich in die Zwischenablage, damit man es direkt in ein GitHub-Formular einfügen kann
        try {
            ctx.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("HA-Pocket-Diagnose", text))
        } catch (_: Exception) {}
        val uri = Uri.parse("content://${ctx.packageName}.diagnose/$name")
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, tr("HA-Pocket Diagnose", "HA-Pocket diagnostics"))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, tr("Diagnose teilen", "Share diagnostics")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        AppLog.i(tr("Diagnose erstellt (${text.length / 1024} KB) und in die Zwischenablage gelegt", "Diagnostics created (${text.length / 1024} KB) and copied to the clipboard"))
    }

    fun build(ctx: Context): String {
        val paths = Paths(ctx)
        val mi = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val ha = try { paths.installedMarker.readLines().getOrNull(1)?.trim() } catch (_: Exception) { null }
        val sb = StringBuilder()
        sb.appendLine(tr("HA-Pocket Diagnose – ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date())}", "HA-Pocket diagnostics – ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date())}"))
        sb.appendLine("App: ${AppUpdater.installedName(ctx)}")
        sb.appendLine(tr("Gerät: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})", "Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})"))
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), Kernel ${System.getProperty("os.version")}")
        sb.appendLine(tr("Arbeitsspeicher: %.1f GB, frei %.1f GB", "Memory: %.1f GB, free %.1f GB").format(mi.totalMem / 1e9, mi.availMem / 1e9))
        sb.appendLine(tr("Speicher frei: %.1f von %.1f GB", "Storage free: %.1f of %.1f GB").format(WriteMeter.freeGb(ctx), WriteMeter.totalGb(ctx)))
        sb.appendLine(tr("Home Assistant: ${ha ?: "noch nicht eingerichtet"} – Status: ${AppLog.status}", "Home Assistant: ${ha ?: "not set up yet"} – status: ${AppLog.status}"))
        sb.appendLine(tr("Zigbee: ${if (Zigbee.enabled(paths)) "an" else "aus"}, ESP verbunden: ${BleLink.connected}", "Zigbee: ${if (Zigbee.enabled(paths)) "on" else "off"}, ESP connected: ${BleLink.connected}"))
        sb.appendLine(tr("Geschrieben pro Tag: ${WriteMeter.perDayMb(ctx)?.let { "%.0f MB".format(it) } ?: "noch unbekannt"}", "Written per day: ${WriteMeter.perDayMb(ctx)?.let { "%.0f MB".format(it) } ?: "not known yet"}"))
        sb.appendLine()
        sb.appendLine(tr("===== Protokoll der App (letzte $APP_LINES Zeilen) =====", "===== App log (last $APP_LINES lines) ====="))
        sb.appendLine(tail(File(paths.files, "logs/hapocket.log"), APP_LINES, File(paths.files, "logs/hapocket.old.log")))
        sb.appendLine(tr("===== home-assistant.log (letzte $HA_LINES Zeilen) =====", "===== home-assistant.log (last $HA_LINES lines) ====="))
        sb.appendLine(tail(File(paths.config, "home-assistant.log"), HA_LINES))
        return redact(sb.toString())
    }

    /**
     * Die letzten [n] Zeilen. Liest nur das Ende der Datei, damit eine sehr große Datei nicht den
     * Arbeitsspeicher füllt. Reicht [f] nicht (gerade erst neu begonnen), kommt das Ende von [before] davor.
     */
    fun tail(f: File, n: Int, before: File? = null): String = try {
        var lines = lastLines(f, n)
        if (lines.size < n && before != null) lines = lastLines(before, n - lines.size) + lines
        if (lines.isEmpty() && !f.exists()) tr("(keine Datei)", "(no file)") else lines.joinToString("\n")
    } catch (e: Exception) { tr("(nicht lesbar: ${e.message})", "(not readable: ${e.message})") }

    private const val TAIL_BYTES = 1_000_000L

    private fun lastLines(f: File, n: Int): List<String> {
        if (!f.exists()) return emptyList()
        java.io.RandomAccessFile(f, "r").use { r ->
            val from = (r.length() - TAIL_BYTES).coerceAtLeast(0)
            r.seek(from)
            val buf = ByteArray((r.length() - from).toInt())
            r.readFully(buf)
            val lines = String(buf, Charsets.UTF_8).removeSuffix("\n").split('\n')
            // Mitten in der Datei begonnen: die erste Zeile ist angeschnitten
            return (if (from > 0) lines.drop(1) else lines).takeLast(n)
        }
    }

    private val IPV4 = Regex("""\b(?!127\.0\.0\.1\b)(?!0\.0\.0\.0\b)(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})\b""")
    private val IPV6 = Regex("""\b(?:[0-9a-fA-F]{1,4}:){3,7}[0-9a-fA-F]{1,4}\b""")
    private val MAC = Regex("""\b(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\b""")
    private val IEEE = Regex("""\b0x([0-9a-fA-F]{12})([0-9a-fA-F]{4})\b""")
    // Endung aus Buchstaben nötig – sonst würden Paketangaben wie "herdsman@10.1.0" geschwärzt
    private val MAIL = Regex("""[\w.+-]+@[\w-]+(?:\.[\w-]+)*\.[A-Za-z]{2,}\b""")

    /** Private Angaben unkenntlich machen; die letzten Stellen einer Zigbee-Kennung bleiben zum Zuordnen. */
    fun redact(s: String): String = s
        .replace(MAIL, "<E-Mail>")
        .replace(MAC, "<MAC>")
        .replace(IEEE) { "0x…" + it.groupValues[2] }
        .replace(IPV6, "<IPv6>")
        // Erste Zahl < 10: eher eine Versionsnummer (z. B. Firmware "1.5.0.80") als eine Heim-Adresse
        .replace(IPV4) { m ->
            val n = m.groupValues.drop(1).map { it.toIntOrNull() ?: 999 }
            if (n.all { it <= 255 } && n[0] >= 10) "<IP>" else m.value
        }
}

/** Gibt nur die Diagnose-Datei an die App weiter, die der Nutzer im Teilen-Menü wählt. */
class DiagnoseProvider : ContentProvider() {
    private fun file(uri: Uri): File? {
        val name = uri.lastPathSegment ?: return null
        if (!name.matches(Regex("HA-Pocket-Diagnose-[0-9-]+\\.txt"))) return null
        return File(File(context!!.cacheDir, "diagnose"), name).takeIf { it.exists() }
    }
    override fun onCreate() = true
    override fun getType(uri: Uri) = "text/plain"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? =
        file(uri)?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun query(uri: Uri, projection: Array<out String>?, sel: String?, args: Array<out String>?, sort: String?): Cursor? {
        val f = file(uri) ?: return null
        return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any>(f.name, f.length())) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, sel: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, sel: String?, args: Array<out String>?) = 0
}
