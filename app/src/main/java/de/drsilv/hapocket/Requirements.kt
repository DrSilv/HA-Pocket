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
            out += tr("Dieses Gerät ist kein 64-Bit-ARM-Gerät. Home Assistant gibt es dafür nicht – die Einrichtung wird scheitern.", "This is not a 64-bit ARM device. Home Assistant isn't available for it – setup will fail.")
        }
        val free = try { StatFs(paths.files.path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }
        if (free < NEED_FREE) {
            out += tr("Nur %.1f GB Speicher frei. Für Home Assistant braucht es etwa 3 GB – bitte vorher Platz schaffen.", "Only %.1f GB of storage free. Home Assistant needs about 3 GB – please free up space first.").format(free.toDouble() / GB)
        }
        val mi = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
        if (mi.totalMem in 1 until NEED_RAM) {
            out += tr("Das Gerät hat nur %.1f GB Arbeitsspeicher. Home Assistant läuft dann vermutlich sehr langsam oder wird von Android beendet.", "The device has only %.1f GB of RAM. Home Assistant will probably be very slow or get stopped by Android.").format(mi.totalMem.toDouble() / GB)
        }
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        if (cm.activeNetwork == null) {
            out += tr("Keine Internetverbindung. Für die Einrichtung lädt die App etwa 660 MB herunter.", "No internet connection. Setup downloads about 660 MB.")
        } else if (cm.isActiveNetworkMetered) {
            out += tr("Du bist nicht im WLAN (oder die Verbindung ist getaktet). Die Einrichtung lädt etwa 660 MB herunter – im Mobilfunk kann das teuer werden.", "You are not on Wi-Fi (or the connection is metered). Setup downloads about 660 MB – that can be expensive on mobile data.")
        }
        return out
    }

    /** Macht aus technischen Fehlern einen Satz, mit dem man etwas anfangen kann. */
    fun explain(e: Throwable): String {
        var t: Throwable? = e
        while (t != null) {
            val msg = t.message.orEmpty()
            when {
                t is UnknownHostException -> return tr("Keine Internetverbindung (Server nicht gefunden). Bitte WLAN prüfen und neu starten.", "No internet connection (server not found). Please check Wi-Fi and start again.")
                t is SocketTimeoutException -> return tr("Die Verbindung ist zu langsam oder abgebrochen. Beim nächsten Start geht es dort weiter, wo es aufgehört hat.", "The connection is too slow or dropped. The next start continues where it stopped.")
                msg.contains("ENOSPC") || msg.contains("No space left", true) ->
                    return tr("Der Speicher ist voll. Bitte Platz schaffen – danach geht die Einrichtung dort weiter, wo sie aufgehört hat.", "Storage is full. Please free up space – setup then continues where it stopped.")
                msg.contains("HTTP 429") -> return tr("Der Download-Server bittet um eine Pause. Bitte in einer Stunde noch einmal starten.", "The download server asks for a break. Please start again in an hour.")
                msg.contains("HTTP 5") -> return tr("Der Download-Server hat gerade Probleme. Bitte später noch einmal starten.", "The download server has problems right now. Please start again later.")
                t is IOException && msg.contains("reset", true) ->
                    return tr("Die Verbindung wurde unterbrochen. Beim nächsten Start geht es dort weiter, wo es aufgehört hat.", "The connection was interrupted. The next start continues where it stopped.")
            }
            t = t.cause
        }
        return tr("Unerwarteter Fehler: ${e.message ?: e.javaClass.simpleName}. Details stehen im Protokoll.", "Unexpected error: ${e.message ?: e.javaClass.simpleName}. Details are in the log.")
    }
}
