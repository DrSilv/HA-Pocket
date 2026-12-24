package de.drsilv.hapocket

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

/**
 * Timer und Wecker.
 *
 * Timer kommen aus Home Assistant („Hey Jarvis, Timer auf 10 Minuten“): Die Erweiterung meldet jede
 * Änderung über `POST /timer`, die App zeigt den Countdown und klingelt, wenn Home Assistant „abgelaufen“
 * meldet. Abbrechen am Gerät geht über den Ton-Strom zurück an Home Assistant (Päckchen-Art 4).
 *
 * Wecker stellt man auf der Seite „HA-Pocket“ → „Wecker“. Die App weckt selbst (AlarmManager) – auch
 * wenn Home Assistant gerade nicht läuft.
 *
 * Klingeln: Weckton des Geräts oder Piepen, auf Wunsch langsam lauter, über den Wecker-Kanal von
 * Android (klingelt also auch, wenn Medien stumm sind). Stopp am Gerät, über die Seite oder aus HA.
 */
object Clock {
    private const val PREFS = "hapocket"
    private const val ACTION_ALARM = "de.drsilv.hapocket.ALARM"
    const val ACTION_STOP = "de.drsilv.hapocket.RING_STOP"
    const val ACTION_SNOOZE = "de.drsilv.hapocket.RING_SNOOZE"
    private const val CHANNEL = "ringing"
    private const val NOTIF_ID = 41
    private const val RING_MAX_MS = 10 * 60_000L          // spätestens dann von selbst aus
    private const val TIMER_RING_MAX_MS = 3 * 60_000L

    // ---- Einstellungen ---------------------------------------------------------------------------------

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    /** "alarm" = Weckton des Geräts, "beep" = Piepen */
    fun sound(ctx: Context): String = prefs(ctx).getString("clock_sound", "alarm") ?: "alarm"
    /** Sekunden bis zur vollen Lautstärke; 0 = sofort laut */
    fun ramp(ctx: Context): Int = prefs(ctx).getInt("clock_ramp", 30)
    /** Lautstärke 10–100 % des Wecker-Kanals */
    fun volume(ctx: Context): Int = prefs(ctx).getInt("clock_volume", 80)
    fun snoozeMin(ctx: Context): Int = prefs(ctx).getInt("clock_snooze", 9)
    /** Timer klingeln (sonst nur Anzeige) */
    fun timerSound(ctx: Context): Boolean = prefs(ctx).getBoolean("clock_timer_sound", true)
    /** Countdown oben auf dem Bildschirm zeigen */
    fun timerShow(ctx: Context): Boolean = prefs(ctx).getBoolean("clock_timer_show", true)

    fun configure(ctx: Context, sound: String?, ramp: Int?, volume: Int?, snooze: Int?, timerSound: Boolean?, timerShow: Boolean?) {
        prefs(ctx).edit().apply {
            sound?.let { if (it == "alarm" || it == "beep") putString("clock_sound", it) }
            ramp?.let { putInt("clock_ramp", it.coerceIn(0, 300)) }
            volume?.let { putInt("clock_volume", it.coerceIn(10, 100)) }
            snooze?.let { putInt("clock_snooze", it.coerceIn(1, 60)) }
            timerSound?.let { putBoolean("clock_timer_sound", it) }
            timerShow?.let { putBoolean("clock_timer_show", it) }
        }.apply()
        Screen.timersChanged()
    }

    // ---- Wecker ----------------------------------------------------------------------------------------

    /** days: Bit 0 = Montag … Bit 6 = Sonntag; 0 = einmalig (schaltet sich danach aus) */
    data class Alarm(val id: Int, val hour: Int, val minute: Int, val days: Int, val label: String, val enabled: Boolean) {
        fun json() = JSONObject().put("id", id).put("hour", hour).put("minute", minute).put("days", days)
            .put("label", label).put("enabled", enabled)
        companion object {
            fun from(o: JSONObject) = Alarm(o.getInt("id"), o.getInt("hour").coerceIn(0, 23), o.getInt("minute").coerceIn(0, 59),
                o.optInt("days") and 0x7f, o.optString("label").take(40), o.optBoolean("enabled", true))
        }
    }

    fun alarms(ctx: Context): List<Alarm> = try {
        val arr = JSONArray(prefs(ctx).getString("clock_alarms", "[]"))
        (0 until arr.length()).map { Alarm.from(arr.getJSONObject(it)) }
    } catch (_: Exception) { emptyList() }

    fun setAlarms(ctx: Context, list: List<Alarm>) {
        val arr = JSONArray()
        list.take(10).forEach { arr.put(it.json()) }
        prefs(ctx).edit().putString("clock_alarms", arr.toString()).apply()
        schedule(ctx)
    }

    /** Nächster Zeitpunkt eines Weckers nach [from] (ms), oder null. */
    private fun nextTime(a: Alarm, from: Long): Long? {
        if (!a.enabled) return null
        val c = Calendar.getInstance().apply {
            timeInMillis = from
            set(Calendar.HOUR_OF_DAY, a.hour); set(Calendar.MINUTE, a.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        for (i in 0..7) {
            if (c.timeInMillis > from) {
                val dow = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7   // Montag = 0
                if (a.days == 0 || (a.days shr dow) and 1 == 1) return c.timeInMillis
            }
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        return null
    }

    /** Nächster Wecker (inkl. Schlummern): Zeitpunkt und Wecker-Nummer (-1 = Schlummern). */
    fun next(ctx: Context): Pair<Long, Int>? {
        val now = System.currentTimeMillis()
        val snooze = prefs(ctx).getLong("clock_snooze_at", 0).takeIf { it > now }?.let { it to -1 }
        val alarm = alarms(ctx).mapNotNull { a -> nextTime(a, now)?.let { it to a.id } }.minByOrNull { it.first }
        return listOfNotNull(snooze, alarm).minByOrNull { it.first }
    }

    /** Beim Android-Wecker anmelden (weckt auch aus dem Tiefschlaf, zeigt das Wecker-Symbol). */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(ctx, 7, Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_ALARM),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = next(ctx)
        if (n == null) { am.cancel(pi); return }
        val show = PendingIntent.getActivity(ctx, 8, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        am.setAlarmClock(AlarmManager.AlarmClockInfo(n.first, show), pi)
        prefs(ctx).edit().putLong("clock_planned", n.first).apply()
    }

    /** Der Android-Wecker hat ausgelöst: passenden Wecker klingeln lassen, nächsten planen. */
    fun fire(ctx: Context) {
        val now = System.currentTimeMillis()
        val planned = prefs(ctx).getLong("clock_planned", 0)
        if (planned == 0L || now < planned - 60_000) { schedule(ctx); return }   // zu früh / veraltet
        val snoozeAt = prefs(ctx).getLong("clock_snooze_at", 0)
        val title: String
        if (snoozeAt in 1..now + 60_000) {
            prefs(ctx).edit().remove("clock_snooze_at").apply()
            title = prefs(ctx).getString("clock_snooze_label", null) ?: tr("Wecker", "Alarm")
        } else {
            val due = alarms(ctx).filter { it.enabled && nextTime(it, planned - 61_000)?.let { t -> kotlin.math.abs(t - planned) < 61_000 } == true }
            val a = due.firstOrNull()
            title = a?.let { "%02d:%02d".format(it.hour, it.minute) + if (it.label.isNotBlank()) " · ${it.label}" else "" } ?: tr("Wecker", "Alarm")
            // einmalige Wecker ausschalten
            if (due.any { it.days == 0 }) setAlarms(ctx, alarms(ctx).map { if (it in due && it.days == 0) it.copy(enabled = false) else it })
        }
        prefs(ctx).edit().remove("clock_planned").apply()
        schedule(ctx)
        ring(ctx, "alarm", title)
    }

    // ---- Timer aus Home Assistant ------------------------------------------------------------------------

    data class Timer(val id: String, val name: String, val total: Int, val endsAt: Long, val active: Boolean, val left: Int)
    val timers = ConcurrentHashMap<String, Timer>()

    fun timerEvent(ctx: Context, event: String, id: String, name: String, total: Int, left: Int, active: Boolean) {
        when (event) {
            "started", "updated" -> timers[id] = Timer(id, name, total, System.currentTimeMillis() + left * 1000L, active, left)
            "cancelled" -> timers.remove(id)
            "finished" -> {
                timers.remove(id)
                val title = if (name.isNotBlank()) tr("Timer „$name“", "Timer “$name”") else "Timer"
                AppLog.i(tr("$title abgelaufen", "$title finished"))
                ring(ctx, "timer", title)
            }
        }
        if (event == "started") AppLog.i(tr("Timer gestartet: ${if (name.isNotBlank()) "„$name“, " else ""}${fmt(left)}", "Timer started: ${if (name.isNotBlank()) "“$name”, " else ""}${fmt(left)}"))
        Screen.timersChanged()
    }

    /** Alle Timer neu (nach Verbindung zu Home Assistant). */
    fun timerSync(list: List<Timer>) {
        timers.clear()
        list.forEach { timers[it.id] = it }
        Screen.timersChanged()
    }

    fun timerLeft(t: Timer): Int = if (t.active) ((t.endsAt - System.currentTimeMillis() + 999) / 1000).toInt().coerceAtLeast(0) else t.left

    /** Abbrechen am Gerät: Home Assistant Bescheid geben (das meldet dann „cancelled“). */
    fun cancelTimer(id: String) {
        timers.remove(id)
        Voice.control(JSONObject().put("timer_cancel", id))
        Screen.timersChanged()
    }

    fun fmt(sec: Int): String {
        val h = sec / 3600; val m = sec % 3600 / 60; val s = sec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    // ---- Klingeln ----------------------------------------------------------------------------------------

    @Volatile var ringing: String? = null; private set      // Titel, solange es klingelt
    @Volatile var ringKind: String? = null; private set     // "timer" | "alarm"
    @Volatile var ringSince = 0L; private set
    @Volatile private var ringUntil = 0L                    // spätestens dann verschwindet auch die Benachrichtigung
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var player: MediaPlayer? = null
    private var savedVolume = -1
    private var wake: PowerManager.WakeLock? = null

    @Synchronized
    fun ring(ctx: Context, kind: String, title: String, test: Boolean = false) {
        val app = ctx.applicationContext
        stopSound(app)
        ringing = title; ringKind = kind; ringSince = System.currentTimeMillis()
        val maxMs = if (test) 8000L else if (kind == "timer") TIMER_RING_MAX_MS else RING_MAX_MS
        ringUntil = ringSince + maxMs
        if (!test) AppLog.i(tr("Klingeln: $title", "Ringing: $title"))
        // Vor dem Aufwecken: nur bei dunklem Bildschirm öffnet Android das Klingel-Bild von selbst
        if (Screen.visible) hideNotification(app) else showNotification(app)
        Screen.turnOn(app)
        if (!test && !Screen.inForeground()) try {   // App nach vorne holen, damit „Stopp“ zu sehen ist (geht nicht überall)
            app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        } catch (_: Exception) {}
        Screen.timersChanged()
        if (kind == "timer" && !timerSound(app)) return
        wake = app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HAPocket::ring").apply { acquire(RING_MAX_MS + 5000) }
        val am = app.getSystemService(AudioManager::class.java)
        try {
            if (savedVolume < 0) savedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, Math.round(max * volume(app) / 100f)), 0)
        } catch (_: Exception) {}
        val t = HandlerThread("clock-ring").apply { start() }
        thread = t
        val h = Handler(t.looper); handler = h
        val rampMs = ramp(app) * 1000L
        val start = System.currentTimeMillis()
        fun level(): Float = if (rampMs <= 0) 1f else (0.06f + 0.94f * ((System.currentTimeMillis() - start).toFloat() / rampMs)).coerceAtMost(1f)
        if (sound(app) == "alarm") {
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val mp = MediaPlayer()
                mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                mp.setDataSource(app, uri)
                mp.isLooping = true
                mp.setVolume(level(), level())
                mp.prepare(); mp.start()
                player = mp
            } catch (e: Exception) {
                AppLog.e(tr("Klingeln: Weckton lässt sich nicht abspielen – piepe stattdessen", "Ringing: alarm sound cannot be played – beeping instead"), e)
            }
        }
        val tick = object : Runnable {
            override fun run() {
                if (ringing == null) return
                if (System.currentTimeMillis() - start > maxMs) { stop(app, auto = true); return }
                val v = level()
                val mp = player
                if (mp != null) {
                    try { mp.setVolume(v, v) } catch (_: Exception) {}
                    h.postDelayed(this, 400)
                } else {   // Piepen: drei kurze Töne, dann Pause; Lautstärke steigt mit
                    try {
                        val tg = ToneGenerator(AudioManager.STREAM_ALARM, Math.round(100 * v))
                        tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600)
                        h.postDelayed({ tg.release() }, 900)
                    } catch (_: Exception) {}
                    h.postDelayed(this, 1500)
                }
            }
        }
        h.post(tick)
    }

    /** Klingeln beenden. snooze: Wecker in X Minuten noch einmal. */
    @Synchronized
    fun stop(ctx: Context, snooze: Boolean = false, auto: Boolean = false) {
        val app = ctx.applicationContext
        hideNotification(app)
        val title = ringing ?: return
        val kind = ringKind
        ringing = null; ringKind = null
        stopSound(app)
        if (snooze && kind == "alarm") {
            val at = System.currentTimeMillis() + snoozeMin(app) * 60_000L
            prefs(app).edit().putLong("clock_snooze_at", at).putString("clock_snooze_label", title).apply()
            schedule(app)
            AppLog.i(tr("Klingeln: Schlummern bis ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(at)}", "Ringing: snoozing until ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(at)}"))
        } else {
            AppLog.i(if (auto) tr("Klingeln: nach längerer Zeit von selbst beendet", "Ringing: stopped by itself after a while") else tr("Klingeln: gestoppt", "Ringing: stopped"))
        }
        Screen.timersChanged()
    }

    /** Die App ist nicht mehr zu sehen: Klingelt es noch, gibt es „Stopp“ jetzt in der Benachrichtigung. */
    fun activityHidden(ctx: Context) {
        if (ringing == null) return
        // Bildschirm von Hand ausgeschaltet: nicht gleich wieder aufwecken
        val on = ctx.getSystemService(PowerManager::class.java).isInteractive
        showNotification(ctx.applicationContext, fullScreen = on)
    }

    /**
     * „Stopp“ und „Schlummern“ als Benachrichtigung. Ab Android 10 darf die App ihr Klingel-Bild nicht mehr
     * über eine andere App legen – ohne die Benachrichtigung ließe sich das Klingeln dort nicht beenden.
     * Ohne eigenen Ton: es klingelt ja schon.
     */
    private fun showNotification(app: Context, fullScreen: Boolean = true) {
        val title = ringing ?: return
        val left = ringUntil - System.currentTimeMillis()
        if (left <= 0) return
        try {
            val nm = app.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Wecker und Timer", "Alarms and timers"), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            })
            if (!nm.areNotificationsEnabled()) AppLog.i(tr("Klingeln: Benachrichtigungen sind für HA-Pocket ausgeschaltet – „Stopp“ gibt es nur in der App und in Home Assistant", "Ringing: notifications are turned off for HA-Pocket – “Stop” is only available in the app and in Home Assistant"))
            val open = PendingIntent.getActivity(app, 9, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            fun action(text: String, what: String) = Notification.Action.Builder(null as android.graphics.drawable.Icon?, text,
                PendingIntent.getBroadcast(app, 10, Intent(app, AlarmReceiver::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE)).build()
            nm.notify(NOTIF_ID, Notification.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_hapocket)
                .setContentTitle(title)
                .setContentText(if (ringKind == "timer") tr("Timer abgelaufen", "Timer finished") else tr("Wecker klingelt", "Alarm ringing"))
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(open)
                .setOngoing(true)
                .setTimeoutAfter(left + 2000)
                .addAction(action(tr("Stopp", "Stop"), ACTION_STOP))
                .apply { if (fullScreen) setFullScreenIntent(open, true) }
                .apply { if (ringKind == "alarm") addAction(action(tr("Schlummern", "Snooze"), ACTION_SNOOZE)) }
                .build())
        } catch (e: Exception) { AppLog.e(tr("Klingeln: Benachrichtigung nicht möglich", "Ringing: notification not possible"), e) }
    }

    private fun hideNotification(app: Context) {
        try { app.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID) } catch (_: Exception) {}
    }

    /** Schlummern abbrechen (Wecker für heute erledigt). */
    fun cancelSnooze(ctx: Context) {
        prefs(ctx).edit().remove("clock_snooze_at").apply()
        schedule(ctx)
    }

    private fun stopSound(app: Context) {
        player?.let { try { it.stop() } catch (_: Exception) {}; try { it.release() } catch (_: Exception) {} }
        player = null
        handler?.removeCallbacksAndMessages(null); handler = null
        thread?.quitSafely(); thread = null
        if (savedVolume >= 0) {
            try { app.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, savedVolume, 0) } catch (_: Exception) {}
            savedVolume = -1
        }
        wake?.let { if (it.isHeld) it.release() }; wake = null
    }

    // ---- Zustand für Home Assistant / die Seite -----------------------------------------------------------

    fun status(ctx: Context): JSONObject {
        val arr = JSONArray()
        for (t in timers.values.sortedBy { timerLeft(it) }) {
            arr.put(JSONObject().put("id", t.id).put("name", t.name).put("total", t.total).put("left", timerLeft(t)).put("active", t.active))
        }
        val n = next(ctx)
        return JSONObject()
            .put("ringing", ringing ?: JSONObject.NULL)
            .put("ring_kind", ringKind ?: JSONObject.NULL)
            .put("timers", arr)
            .put("alarms", JSONArray().also { a -> alarms(ctx).forEach { a.put(it.json()) } })
            .put("next_alarm", n?.let { it.first / 1000 } ?: JSONObject.NULL)
            .put("snooze_until", prefs(ctx).getLong("clock_snooze_at", 0).takeIf { it > System.currentTimeMillis() }?.let { it / 1000 } ?: JSONObject.NULL)
            .put("sound", sound(ctx)).put("ramp", ramp(ctx)).put("volume", volume(ctx)).put("snooze", snoozeMin(ctx))
            .put("timer_sound", timerSound(ctx)).put("timer_show", timerShow(ctx))
    }
}

/** Android-Wecker hat ausgelöst, oder „Stopp“/„Schlummern“ in der Benachrichtigung wurde angetippt. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread({
            try {
                when (intent.action) {
                    Clock.ACTION_STOP -> Clock.stop(context)
                    Clock.ACTION_SNOOZE -> Clock.stop(context, snooze = true)
                    else -> Clock.fire(context.applicationContext)
                }
            } finally { pending.finish() }
        }, "alarm-fire").start()
    }
}
