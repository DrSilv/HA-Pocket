package de.drsilv.hapocket

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ein gemeinsames Protokoll für alles: Einrichtung, proot, Home Assistant.
 * Landet in files/logs/hapocket.log (per adb lesbar mit `run-as`) und im Logcat (Tag HAPocket).
 */
object AppLog {
    private const val TAG = "HAPocket"
    private const val MAX_LINES = 400
    private val lines = ArrayDeque<String>()
    private val listeners = mutableListOf<(String) -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private var file: LogFile? = null
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.GERMANY)

    @Volatile var status: String = tr("Bereit", "Ready")
        private set
    private val statusListeners = mutableListOf<(String) -> Unit>()

    fun init(ctx: Context) {
        if (file != null) return
        val dir = File(ctx.filesDir, "logs").apply { mkdirs() }
        file = LogFile(File(dir, "hapocket.log"), File(dir, "hapocket.old.log"))
    }

    fun i(msg: String) = add("${fmt.format(Date())} $msg")

    /** Rohausgabe von Home Assistant / proot, ohne zusätzlichen Zeitstempel. */
    fun raw(msg: String) = add(msg.replace(ANSI, ""))

    /** Farbcodes der Programme (z. B. "\u001B[32m") – im Protokoll nur störende Zeichen. */
    private val ANSI = Regex("\u001B\\[[0-9;]*m")

    fun e(msg: String, t: Throwable? = null) {
        add(tr("${fmt.format(Date())} FEHLER: $msg", "${fmt.format(Date())} ERROR: $msg") + (t?.let { " – ${it.javaClass.simpleName}: ${it.message}" } ?: ""))
        if (t != null) Log.e(TAG, msg, t)
    }

    fun setStatus(s: String) {
        status = s
        i("== $s")
        main.post { statusListeners.toList().forEach { it(s) } }
    }

    @Synchronized private fun add(line: String) {
        Log.i(TAG, line)
        lines.addLast(line)
        while (lines.size > MAX_LINES) lines.removeFirst()
        try { file?.append(line) } catch (_: Exception) {}
        main.post { listeners.toList().forEach { it(line) } }
    }

    @Synchronized fun snapshot(): List<String> = lines.toList()

    fun listen(l: (String) -> Unit) { listeners.add(l) }
    fun unlisten(l: (String) -> Unit) { listeners.remove(l) }
    fun listenStatus(l: (String) -> Unit) { statusListeners.add(l) }
    fun unlistenStatus(l: (String) -> Unit) { statusListeners.remove(l) }
}

/**
 * Protokolldatei mit fester Obergrenze: Ist sie voll, wird sie zur „alten“ Datei (die vorige alte entfällt)
 * und eine neue beginnt. Zusammen belegen beide also höchstens etwa das Doppelte von [max].
 */
class LogFile(private val file: File, private val old: File, private val max: Long = 5_000_000) {
    private var size = file.length()

    fun append(line: String) {
        val bytes = (line + "\n").toByteArray()
        if (size > 0 && size + bytes.size > max) {
            // Lässt sie sich nicht umbenennen, lieber leeren als weiter wachsen
            if (!file.renameTo(old)) file.delete()
            size = file.length()
        }
        file.appendBytes(bytes)
        size += bytes.size
    }
}
