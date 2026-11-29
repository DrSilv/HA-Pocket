package de.drsilv.hapocket

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.StatFs
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Prüfungen vor der ersten Einrichtung und verständliche Fehlermeldungen.
 * Alles hier ist nur ein Hinweis – der Nutzer kann trotzdem weitermachen.
 */
object Requirements {
    private const val GB = 1024L * 1024 * 1024
    /** Download (~660 MB) + entpacktes Home Assistant + Luft für Daten und Updates */
    private const val NEED_FREE = 3 * GB
    /** Geräte mit „3 GB“ melden meist 2,7–2,9 GB; darunter wird es eng */
    private const val NEED_RAM = 2_600L * 1024 * 1024

    /** Liste verständlicher Probleme; leer = alles gut. */
    fun problems(ctx: Context, paths: Paths): List<String> {
        val out = mutableListOf<String>()
        if (!Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")) {
            out += "Dieses Gerät ist kein 64-Bit-ARM-Gerät. Home Assistant gibt es dafür nicht – die Einrichtung wird scheitern."
        }
        val free = try { StatFs(paths.files.path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }
        if (free < NEED_FREE) {
            out += "Nur %.1f GB Speicher frei. Für Home Assistant braucht es etwa 3 GB – bitte vorher Platz schaffen.".format(free.toDouble() / GB)
        }
        val mi = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
        if (mi.totalMem in 1 until NEED_RAM) {
            out += "Das Gerät hat nur %.1f GB Arbeitsspeicher. Home Assistant läuft dann vermutlich sehr langsam oder wird von Android beendet.".format(mi.totalMem.toDouble() / GB)
        }
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        if (cm.activeNetwork == null) {
            out += "Keine Internetverbindung. Für die Einrichtung lädt die App etwa 660 MB herunter."
        } else if (cm.isActiveNetworkMetered) {
            out += "Du bist nicht im WLAN (oder die Verbindung ist getaktet). Die Einrichtung lädt etwa 660 MB herunter – im Mobilfunk kann das teuer werden."
        }
        return out
    }

    /** Macht aus technischen Fehlern einen Satz, mit dem man etwas anfangen kann. */
    fun explain(e: Throwable): String {
        var t: Throwable? = e
        while (t != null) {
            val msg = t.message.orEmpty()
            when {
                t is UnknownHostException -> return "Keine Internetverbindung (Server nicht gefunden). Bitte WLAN prüfen und neu starten."
                t is SocketTimeoutException -> return "Die Verbindung ist zu langsam oder abgebrochen. Beim nächsten Start geht es dort weiter, wo es aufgehört hat."
                msg.contains("ENOSPC") || msg.contains("No space left", true) ->
                    return "Der Speicher ist voll. Bitte Platz schaffen – danach geht die Einrichtung dort weiter, wo sie aufgehört hat."
                msg.contains("HTTP 429") -> return "Der Download-Server bittet um eine Pause. Bitte in einer Stunde noch einmal starten."
                msg.contains("HTTP 5") -> return "Der Download-Server hat gerade Probleme. Bitte später noch einmal starten."
                t is IOException && msg.contains("reset", true) ->
                    return "Die Verbindung wurde unterbrochen. Beim nächsten Start geht es dort weiter, wo es aufgehört hat."
            }
            t = t.cause
        }
        return "Unerwarteter Fehler: ${e.message ?: e.javaClass.simpleName}. Details stehen im Protokoll."
    }
}
