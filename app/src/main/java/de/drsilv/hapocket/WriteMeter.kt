package de.drsilv.hapocket

import android.content.Context
import android.os.StatFs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zählt, wie viel HA-Pocket auf den Speicher schreibt (Flash nutzt sich durch Schreiben ab).
 *
 * Android verrät für jedes eigene Programm in /proc/<pid>/io die bisher geschriebenen Bytes
 * (Home Assistant, Zigbee2MQTT, Mosquitto, proot und die App selbst). Jede Minute werden die
 * Zuwächse aufaddiert und dauerhaft gespeichert. Endet ein Programm zwischen zwei Messungen,
 * fehlt höchstens sein Anteil aus dieser einen Minute.
 */
object WriteMeter {
    private const val PREFS = "write_meter"
    private const val MB = 1024.0 * 1024.0
    private const val SAVE_EVERY_MS = 15 * 60_000L
    private val last = HashMap<Int, Long>()
    @Volatile private var pending = 0L      // gezählt, aber noch nicht gespeichert
    @Volatile private var savedAt = 0L
    private val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.ROOT)

    /** Einmal je Minute aufrufen (blockiert kurz, nicht im UI-Thread). */
    @Synchronized
    fun sample(ctx: Context) {
        val now = HashMap<Int, Long>()
        File("/proc").listFiles()?.forEach { d ->
            val pid = d.name.toIntOrNull() ?: return@forEach
            val bytes = try {
                File(d, "io").readLines().firstOrNull { it.startsWith("write_bytes:") }
                    ?.substringAfter(':')?.trim()?.toLongOrNull()
            } catch (_: Exception) { null } ?: return@forEach
            now[pid] = bytes
        }
        var delta = 0L
        for ((pid, b) in now) {
            val before = last[pid]
            // Neues Programm: beim allerersten Durchlauf nicht mitzählen (sonst stünde die ganze
            // bisherige Laufzeit auf einen Schlag drin), danach ab 0.
            delta += when {
                before == null && last.isEmpty() -> 0
                before == null -> b
                b >= before -> b - before
                else -> b // PID neu vergeben
            }
        }
        last.clear(); last.putAll(now)
        pending += delta
        // Der Zähler soll selbst kaum schreiben: nur alle 15 Minuten und beim Tageswechsel speichern
        val today = dayFmt.format(Date())
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val newDay = p.getString("day", today) != today
        if (!newDay && System.currentTimeMillis() - savedAt < SAVE_EVERY_MS) return
        save(ctx, today)
    }

    /** Ungespeicherte Zuwächse sichern (alle 15 min, beim Tageswechsel und wenn der Dienst endet). */
    @Synchronized
    fun save(ctx: Context, today: String = dayFmt.format(Date())) {
        savedAt = System.currentTimeMillis()
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val e = p.edit()
        if (!p.contains("since")) e.putLong("since", System.currentTimeMillis())
        val day = p.getString("day", today) ?: today
        var todayBytes = p.getLong("today", 0)
        if (day != today) {
            // „today“ gehört noch zum letzten gezählten Tag – das muss nicht gestern gewesen sein
            val label = try { SimpleDateFormat("dd.MM.", Locale.ROOT).format(dayFmt.parse(day)!!) } catch (_: Exception) { day }
            AppLog.i(tr("Speicher: am $label %.0f MB geschrieben", "Storage: %.0f MB written on $label").format(todayBytes / MB))
            e.putLong("yesterday", todayBytes)
            todayBytes = 0
        }
        e.putString("day", today)
            .putLong("today", todayBytes + pending)
            .putLong("total", p.getLong("total", 0) + pending)
            .apply()
        pending = 0
    }

    fun todayMb(ctx: Context): Double {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = if (p.getString("day", "") == dayFmt.format(Date())) p.getLong("today", 0) else 0L
        return (saved + pending) / MB
    }

    fun totalMb(ctx: Context) = (ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("total", 0) + pending) / MB

    /** Durchschnitt je Tag seit Beginn der Zählung (erst nach 6 h aussagekräftig, vorher null). */
    fun perDayMb(ctx: Context): Double? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val since = p.getLong("since", 0).takeIf { it > 0 } ?: return null
        val days = (System.currentTimeMillis() - since) / 86_400_000.0
        return if (days < 0.25) null else totalMb(ctx) / days
    }

    /** Freier Speicher im App-Bereich (dort liegen Home Assistant und alle Daten). */
    fun freeGb(ctx: Context): Double = StatFs(ctx.filesDir.path).availableBytes / (MB * 1024.0)
    fun totalGb(ctx: Context): Double = StatFs(ctx.filesDir.path).totalBytes / (MB * 1024.0)
}
