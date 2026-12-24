package de.drsilv.hapocket

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Sprachassistent: nach dem Weckwort die Frage aufnehmen, an Home Assistant geben, die Antwort abspielen.
 *
 * Die App erkennt nur das Weckwort und reicht danach den Ton vom Mikrofon weiter. Verstehen, Antworten
 * und Sprechen macht der in Home Assistant gewählte Assistent; die Erweiterung „hapocket“ holt sich den
 * Ton über `GET /voice/stream` (LocalApi) und sagt der App, was sie abspielen soll.
 *
 * Der Strom besteht aus Päckchen: 1 Byte Art, 2 Byte Länge, Inhalt.
 *   0 = Lebenszeichen, 1 = Frage beginnt (Inhalt: gesprochenes Weckwort oder leer),
 *   2 = Ton (16 kHz, 16 Bit, mono), 3 = Frage zu Ende.
 */
object Voice {
    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    private const val PREFS = "hapocket"
    private const val MAX_LISTEN_MS = 20_000L
    private const val MAX_THINK_MS = 60_000L
    private const val MAX_SPEAK_MS = 300_000L
    private const val SKIP_AFTER_START_MS = 300L   // den eigenen Piepton nicht mitschicken
    private const val ERROR_SHOW_MS = 3500L

    @Volatile var state = State.IDLE; private set
    /** true, solange die Erweiterung in Home Assistant am Strom hängt. */
    @Volatile var connected = false; private set
    /** Was verstanden wurde und was geantwortet wird – steht unter der Animation. */
    @Volatile var heard = ""; private set
    @Volatile var answer = ""; private set
    @Volatile private var since = 0L
    @Volatile private var audioFrom = 0L
    @Volatile private var injecting = false
    @Volatile private var skipPlay = false
    @Volatile private var canceled = false
    /** Zählt die Fragen: Was zu einer älteren Frage gehört, darf die neue nicht mehr beenden. */
    @Volatile private var turn = 0
    @Volatile private var sent = 0
    @Volatile private var appCtx: Context? = null

    private val lock = Any()
    private val frames = LinkedBlockingQueue<ByteArray>(800)
    private var owner: Any? = null
    private var player: MediaPlayer? = null
    private var playDone: CountDownLatch? = null
    private var savedVolume = -1

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(ctx: Context): Boolean = prefs(ctx).getBoolean("voice", true)
    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("voice", on).apply()
        if (!on) cancel()
    }
    /** Lautstärke für Töne und Antworten in Prozent; -1 = so, wie das Gerät gerade eingestellt ist. */
    fun volume(ctx: Context): Int = prefs(ctx).getInt("voice_volume", -1)
    fun setVolume(ctx: Context, percent: Int) {
        prefs(ctx).edit().putInt("voice_volume", if (percent < 0) -1 else percent.coerceIn(0, 100)).apply()
    }

    private fun frame(kind: Int, data: ByteArray = ByteArray(0), len: Int = data.size): ByteArray {
        val f = ByteArray(3 + len)
        f[0] = kind.toByte(); f[1] = (len shr 8).toByte(); f[2] = len.toByte()
        System.arraycopy(data, 0, f, 3, len)
        return f
    }

    private fun set(s: State) { state = s; since = System.currentTimeMillis() }

    // ---- Lautstärke: für die Dauer von Frage und Antwort auf den gewählten Wert, danach zurück ----------

    private fun raiseVolume(ctx: Context) {
        val want = volume(ctx)
        if (want < 0) return
        try {
            val am = ctx.getSystemService(AudioManager::class.java)
            synchronized(lock) { if (savedVolume < 0) savedVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC) }
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(max * want / 100f), 0)
        } catch (_: Exception) {}
    }

    private fun restoreVolume() {
        val ctx = appCtx ?: return
        val old = synchronized(lock) { savedVolume.also { savedVolume = -1 } }
        if (old < 0) return
        try { ctx.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_MUSIC, old, 0) } catch (_: Exception) {}
    }

    private fun tone(kind: Int, ms: Int) {
        val ctx = appCtx ?: return
        if (!WakeWord.beepOn(ctx)) return
        try {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            tg.startTone(kind, ms)
            Thread({ Thread.sleep(ms + 250L); tg.release() }, "voice-tone").apply { isDaemon = true }.start()
        } catch (_: Exception) {}
    }

    // ---- Ablauf einer Frage ----------------------------------------------------------------------------

    /** Frage aufnehmen (nach dem Weckwort oder als Rückfrage). false: Sprachassistent aus oder Home Assistant hört nicht zu. */
    fun begin(ctx: Context, label: String): Boolean {
        if (!enabled(ctx) || !connected) return false
        appCtx = ctx.applicationContext
        val interrupted = state != State.IDLE
        synchronized(lock) {
            turn++
            stopPlayer()
            frames.clear()
            frames.offer(frame(1, label.toByteArray(Charsets.UTF_8)))
            skipPlay = false; canceled = false; sent = 0
            heard = ""; answer = ""
            audioFrom = System.currentTimeMillis() + SKIP_AFTER_START_MS
            set(State.LISTENING)
        }
        raiseVolume(ctx)
        AppLog.i(if (interrupted) tr("Sprachassistent: unterbrochen – höre neu zu", "Voice assistant: interrupted – listening again") else tr("Sprachassistent: höre zu", "Voice assistant: listening"))
        Screen.wakeAnimation(MAX_LISTEN_MS + MAX_THINK_MS)
        Screen.voiceText()
        return true
    }

    /** Ton vom Mikrofon (aus der Weckwort-Schleife), nur während einer Frage. */
    fun audio(pcm: ShortArray, n: Int) {
        if (state != State.LISTENING || injecting || System.currentTimeMillis() < audioFrom) return
        val f = ByteArray(3 + n * 2)
        f[0] = 2; f[1] = ((n * 2) shr 8).toByte(); f[2] = (n * 2).toByte()
        for (i in 0 until n) { val v = pcm[i].toInt(); f[3 + i * 2] = v.toByte(); f[4 + i * 2] = (v shr 8).toByte() }
        if (frames.offer(f)) sent++   // voll = Home Assistant kommt nicht nach → verwerfen
    }

    /** Regelmäßig aus der Weckwort-Schleife: nichts darf ewig hängen. */
    fun tick() {
        val age = System.currentTimeMillis() - since
        when (state) {
            State.LISTENING -> if (age > MAX_LISTEN_MS) { AppLog.i(tr("Sprachassistent: kein Ende der Frage erkannt – höre nicht mehr zu", "Voice assistant: end of the question not detected – no longer listening")); thinking() }
            State.THINKING -> if (age > MAX_THINK_MS) { AppLog.i(tr("Sprachassistent: keine Antwort von Home Assistant", "Voice assistant: no answer from Home Assistant")); idle() }
            State.SPEAKING -> if (age > MAX_SPEAK_MS) cancel()
            State.IDLE -> {}
        }
    }

    /** Home Assistant hat genug gehört und denkt nach. */
    fun thinking() {
        synchronized(lock) {
            if (state != State.LISTENING) return
            frames.offer(frame(3))
            AppLog.i(tr("Sprachassistent: Frage zu Ende nach ${(System.currentTimeMillis() - since) / 100 / 10.0} s – warte auf die Antwort", "Voice assistant: question ended after ${(System.currentTimeMillis() - since) / 100 / 10.0} s – waiting for the answer"))
            set(State.THINKING)
        }
        tone(ToneGenerator.TONE_PROP_BEEP, 60)
    }

    fun idle() {
        synchronized(lock) {
            if (state == State.LISTENING) frames.offer(frame(3))
            stopPlayer()
            set(State.IDLE)
        }
        restoreVolume()
        Screen.hideWakeAnimation()
    }

    /** Was verstanden bzw. geantwortet wurde (von der Erweiterung) – erscheint unter der Animation. */
    fun text(heardText: String?, answerText: String?) {
        heardText?.let { heard = it.trim(); AppLog.i(tr("Sprachassistent: verstanden (${it.trim().length} Zeichen)", "Voice assistant: understood (${it.trim().length} characters)")) }
        answerText?.let { answer = it.trim() }
        Screen.voiceText()
    }

    /** Etwas ging schief (nichts verstanden, Assistent nicht erreichbar): kurz zeigen, Fehlerton, dann Schluss. */
    fun error(message: String, code: String) {
        AppLog.i(tr("Sprachassistent: $code", "Voice assistant: $code"))
        val mine = turn
        synchronized(lock) {
            if (state == State.LISTENING) frames.offer(frame(3))
            stopPlayer()
            answer = message
            set(State.THINKING)
            since = System.currentTimeMillis() - MAX_THINK_MS + ERROR_SHOW_MS + 2000   // Sicherung, falls unten etwas hängt
        }
        Screen.voiceText()
        tone(ToneGenerator.TONE_PROP_NACK, 300)
        Thread({
            Thread.sleep(ERROR_SHOW_MS)
            if (turn == mine && state == State.THINKING) idle()
        }, "voice-error").apply { isDaemon = true }.start()
    }

    /** Abbrechen (Antippen der Animation, Ausschalten): Aufnahme und Wiedergabe sofort beenden. */
    fun cancel() {
        if (state == State.IDLE) return
        AppLog.i(tr("Sprachassistent: abgebrochen (${state.name.lowercase()}, ${(System.currentTimeMillis() - since) / 1000} s, $sent Ton-Päckchen)", "Voice assistant: cancelled (${state.name.lowercase()}, ${(System.currentTimeMillis() - since) / 1000} s, $sent audio packets)"))
        canceled = true
        if (state != State.SPEAKING) skipPlay = true
        idle()
    }

    private fun stopPlayer() {
        player?.let { try { it.stop() } catch (_: Exception) {}; try { it.release() } catch (_: Exception) {} }
        player = null
        playDone?.countDown()
    }

    /**
     * Spielt die Antwort (oder eine Durchsage) ab und kehrt erst zurück, wenn sie zu Ende ist.
     * [then]: "listen" = danach gleich wieder zuhören, "wait" = die Erweiterung sagt, wie es weitergeht.
     * Rückgabe: "played", "failed" oder "superseded" (inzwischen läuft eine neue Frage – nichts mehr tun).
     */
    fun play(ctx: Context, url: String, then: String?): String {
        appCtx = ctx.applicationContext
        if (skipPlay) { skipPlay = false; return "superseded" }   // die Frage wurde inzwischen abgebrochen
        val full = if (url.startsWith("/")) "http://127.0.0.1:8123$url" else url
        val done = CountDownLatch(1)
        var ok = false
        val mp = MediaPlayer()
        val mine: Int
        synchronized(lock) {
            stopPlayer()
            if (state == State.LISTENING) frames.offer(frame(3))
            canceled = false
            mine = turn
            player = mp; playDone = done
            set(State.SPEAKING)
        }
        raiseVolume(ctx)
        AppLog.i(tr("Sprachassistent: spreche", "Voice assistant: speaking"))
        Screen.wakeAnimation(MAX_SPEAK_MS)
        try {
            mp.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            mp.setDataSource(full)
            mp.setOnPreparedListener { try { it.start() } catch (_: Exception) { done.countDown() } }
            mp.setOnCompletionListener { ok = true; done.countDown() }
            mp.setOnErrorListener { _, what, extra -> AppLog.i(tr("Sprachassistent: Wiedergabe fehlgeschlagen ($what/$extra)", "Voice assistant: playback failed ($what/$extra)")); done.countDown(); true }
            mp.prepareAsync()
            done.await(MAX_SPEAK_MS, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            AppLog.e(tr("Sprachassistent: Wiedergabe nicht möglich", "Voice assistant: playback not possible"), e)
        }
        synchronized(lock) {
            if (player === mp) { try { mp.release() } catch (_: Exception) {}; player = null; playDone = null }
        }
        if (canceled || turn != mine) return "superseded"
        when (then) {
            "wait" -> synchronized(lock) {   // gleich kommt /voice/listen oder /voice/state?s=idle
                if (state == State.SPEAKING) { state = State.THINKING; since = System.currentTimeMillis() - MAX_THINK_MS + 5000 }
            }
            "listen" -> if (WakeWord.running && begin(ctx, "")) WakeWord.beep() else idle()
            else -> idle()
        }
        return if (ok) "played" else "failed"
    }

    /** Die Erweiterung holt hier den Ton ab; läuft, bis die Verbindung endet. */
    fun stream(out: OutputStream) {
        val me = Any()
        synchronized(lock) { owner = me; frames.clear(); connected = true }
        AppLog.i(tr("Sprachassistent: Home Assistant hört mit", "Voice assistant: Home Assistant is listening"))
        val alive = frame(0)
        try {
            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
            while (owner === me) {
                val f = frames.poll(15, TimeUnit.SECONDS) ?: alive
                out.write(f)
                if (frames.isEmpty()) out.flush()
            }
        } catch (_: IOException) {
        } catch (_: InterruptedException) {
        } finally {
            var mine = false
            synchronized(lock) { if (owner === me) { owner = null; connected = false; mine = true } }
            if (mine) {
                AppLog.i(tr("Sprachassistent: Verbindung zu Home Assistant beendet", "Voice assistant: connection to Home Assistant closed"))
                if (state == State.LISTENING || state == State.THINKING) idle()
            }
        }
    }

    fun detach() { synchronized(lock) { owner = null; connected = false } }

    /** Home Assistant holt den Zustand der App sofort statt beim nächsten Abruf (alle 30 s). */
    fun refreshHa() { if (connected) control(JSONObject().put("refresh", true)) }

    /** Nachricht an die Erweiterung (Päckchen-Art 4, JSON), z. B. {"timer_cancel": id}. */
    fun control(msg: JSONObject) {
        if (!connected) { AppLog.i(tr("Sprachassistent: Home Assistant hört gerade nicht mit – Nachricht verworfen", "Voice assistant: Home Assistant is not listening right now – message dropped")); return }
        frames.offer(frame(4, msg.toString().toByteArray(Charsets.UTF_8)))
    }

    /** Nur zum Prüfen ohne Sprechen: eine Tondatei (16 kHz, 16 Bit, mono, ohne Kopf) statt des Mikrofons schicken. */
    fun inject(ctx: Context, file: File): Boolean {
        if (!file.isFile || !begin(ctx, "Test")) return false
        injecting = true
        Thread({
            try {
                val buf = ByteArray(3200)   // 100 ms
                file.inputStream().use { ins ->
                    while (state == State.LISTENING) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        frames.offer(frame(2, buf, n))
                        Thread.sleep(100)
                    }
                }
                val quiet = ByteArray(3200)
                var i = 0
                while (state == State.LISTENING && i++ < 60) { frames.offer(frame(2, quiet)); Thread.sleep(100) }
            } catch (_: Exception) {
            } finally {
                injecting = false
                thinking()
            }
        }, "voice-inject").apply { isDaemon = true }.start()
        return true
    }
}
