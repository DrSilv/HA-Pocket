package de.drsilv.hapocket

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import org.json.JSONObject
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Ton-Aufbereitung für das Weckwort (native Bibliothek, siehe app/src/main/cpp). */
object MicroFrontend {
    init { System.loadLibrary("microfrontend") }
    @JvmStatic external fun nativeCreate(): Long
    @JvmStatic external fun nativeProcess(handle: Long, samples: ShortArray, count: Int, out: FloatArray): Int
    @JvmStatic external fun nativeDestroy(handle: Long)
}

/**
 * Weckwort („Hey Jarvis“ …) direkt auf dem Gerät, ohne Internet.
 *
 * Mikrofon (16 kHz) → Ton-Aufbereitung (40 Merkmale alle 10 ms) → microWakeWord-Modell von ESPHome
 * (TensorFlow Lite). Das Modell liefert alle 30 ms eine Wahrscheinlichkeit; liegt der Mittelwert
 * der letzten Fenster über der Schwelle aus der Modell-Beschreibung, gilt das Weckwort als erkannt.
 *
 * Standardmäßig aus. Läuft im Vordergrund-Dienst der App (HaService), also auch bei dunklem Bildschirm.
 */
object WakeWord {
    private const val PREFS = "hapocket"
    private const val RATE = 16000
    private const val STEP = 160           // 10 ms
    private const val FEATURES = 40
    private const val WARMUP = 100         // erste Durchläufe (~3 s) nicht werten: Modell schwingt ein
    private const val COOLDOWN_MS = 2500L

    @Volatile var running = false; private set
    @Volatile var lastDetected = 0L; private set
    @Volatile var lastError: String? = null; private set
    /** Lautstärke am Mikrofon, 0–1, schnell folgend – für die Animation (pulsiert beim Sprechen). */
    @Volatile var level = 0f; private set
    @Volatile private var stopping = false
    private var thread: Thread? = null
    /** Wird bei jeder Erkennung aufgerufen (Hintergrund-Thread). */
    @Volatile var onDetected: ((String) -> Unit)? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(ctx: Context): Boolean = prefs(ctx).getBoolean("wakeword", false)
    /** Gewähltes Weckwort; ist es nicht mehr da (eigenes entfernt), gilt wieder „Hey Jarvis“. */
    fun model(ctx: Context): String {
        val m = prefs(ctx).getString("wakeword_model", DEFAULT) ?: DEFAULT
        return if (m == DEFAULT || m in models(ctx)) m else DEFAULT
    }
    private const val DEFAULT = "hey_jarvis"

    /** Eigene Weckwörter (microWakeWord): /config/hapocket/wakeword/<name>.tflite (+ <name>.json), legt die Erweiterung ab. */
    fun customDir(ctx: Context): File = File(Paths(ctx).config, "hapocket/wakeword")
    fun customModels(ctx: Context): List<String> =
        (customDir(ctx).listFiles() ?: emptyArray())
            .filter { it.isFile && it.extension == "tflite" && it.nameWithoutExtension.matches(Regex("[a-z0-9_]{1,40}")) }
            .map { it.nameWithoutExtension }.sorted()

    /** Datei eines Weckworts: eigenes zuerst, sonst das eingebaute. null, wenn es sie nicht gibt. */
    private fun modelFile(ctx: Context, name: String, ext: String): ByteArray? {
        val own = File(customDir(ctx), "$name.$ext")
        if (own.isFile) return own.readBytes()
        if (own.parentFile?.let { File(it, "$name.tflite").isFile } == true) return null  // eigenes ohne Beschreibung
        return try { ctx.assets.open("wakeword/$name.$ext").use { it.readBytes() } } catch (_: Exception) { null }
    }
    private fun meta(ctx: Context, name: String): JSONObject =
        modelFile(ctx, name, "json")?.let { try { JSONObject(it.toString(Charsets.UTF_8)) } catch (_: Exception) { null } }
            ?: JSONObject()
    /** Aufnahme-Art von Android (MediaRecorder.AudioSource): 6 = Spracherkennung, 1 = Mikrofon, 5 = Camcorder, 9 = unbearbeitet. */
    fun source(ctx: Context): Int = prefs(ctx).getInt("wakeword_source", MediaRecorder.AudioSource.VOICE_RECOGNITION)
    /** Verstärkung des Tons vor der Erkennung (1 = unverändert). */
    fun gain(ctx: Context): Float = prefs(ctx).getFloat("wakeword_gain", 1f)
    /** Eigene Schwelle 0,5–0,99; 0 = Vorgabe des Modells. Niedriger = empfindlicher. */
    fun cutoff(ctx: Context): Float = prefs(ctx).getFloat("wakeword_cutoff", 0f)
    fun beepOn(ctx: Context): Boolean = prefs(ctx).getBoolean("wakeword_beep", true)
    fun wakeScreen(ctx: Context): Boolean = prefs(ctx).getBoolean("wakeword_wake", true)
    /** Animation beim Weckwort: "none", "eclipse" (eingebaut) oder "custom" (eigene Datei). */
    fun animation(ctx: Context): String = prefs(ctx).getString("wakeword_anim", "eclipse") ?: "eclipse"

    /** Modell → gesprochenes Weckwort, z. B. hey_jarvis → „Hey Jarvis“. */
    fun labels(ctx: Context): Map<String, String> = models(ctx).associateWith { m ->
        meta(ctx, m).optString("wake_word", "").ifBlank { m }
    }
    fun hasMic(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun models(ctx: Context): List<String> = (try {
        (ctx.assets.list("wakeword") ?: emptyArray()).filter { it.endsWith(".tflite") }.map { it.removeSuffix(".tflite") }
    } catch (_: Exception) { emptyList() } + customModels(ctx)).distinct().sorted()

    fun configure(ctx: Context, on: Boolean?, model: String?, source: Int? = null, gain: Float? = null,
                  cutoff: Float? = null, beep: Boolean? = null, wake: Boolean? = null, anim: String? = null) {
        prefs(ctx).edit().apply {
            on?.let { putBoolean("wakeword", it) }
            model?.let { if (it in models(ctx)) putString("wakeword_model", it) }
            source?.let { if (it in 0..10) putInt("wakeword_source", it) }
            gain?.let { putFloat("wakeword_gain", it.coerceIn(0.5f, 32f)) }
            cutoff?.let { putFloat("wakeword_cutoff", if (it <= 0f) 0f else it.coerceIn(0.5f, 0.99f)) }
            beep?.let { putBoolean("wakeword_beep", it) }
            wake?.let { putBoolean("wakeword_wake", it) }
            anim?.let { if (it in setOf("none", "eclipse", "custom")) putString("wakeword_anim", it) }
        }.apply()
        // Piepton und Bildschirm wirken sofort; alles andere braucht einen Neustart des Zuhörens
        if (on == null && model == null && source == null && gain == null && cutoff == null) return
        stop()
        if (enabled(ctx) && !hasMic(ctx)) Screen.askMic()   // Abfrage erscheint, wenn die App offen ist
        if (enabled(ctx)) start(ctx)
    }

    @Synchronized fun start(ctx: Context) {
        val app = ctx.applicationContext
        if (running || !enabled(app)) return
        if (!hasMic(app)) {
            lastError = tr("Mikrofon nicht erlaubt", "Microphone not allowed")
            AppLog.i(tr("Weckwort: Mikrofon ist nicht erlaubt – in der App einmal freigeben", "Wake word: microphone is not allowed – grant it once in the app"))
            return
        }
        stopping = false
        running = true
        thread = Thread({
            try { listen(app) } catch (e: Throwable) {
                lastError = e.message ?: e.javaClass.simpleName
                AppLog.e(tr("Weckwort: Fehler", "Wake word: error"), e)
            } finally { running = false }
        }, "wakeword").apply { isDaemon = true; start() }
    }

    @Synchronized fun stop() {
        if (!running) return
        stopping = true
        try { thread?.join(3000) } catch (_: InterruptedException) {}
        thread = null
    }

    private fun listen(ctx: Context) {
        val name = model(ctx)
        val meta = meta(ctx, name)
        val label = meta.optString("wake_word", "").ifBlank { name }
        val micro = meta.optJSONObject("micro") ?: JSONObject()
        val cutoff = cutoff(ctx).takeIf { it > 0f } ?: micro.optDouble("probability_cutoff", 0.97).toFloat()
        val window = micro.optInt("sliding_window_size", micro.optInt("sliding_window_average_size", 5)).coerceAtLeast(1)
        val step = micro.optInt("feature_step_size", 10)
        if (step != 10) throw IllegalStateException(tr("„$label“ ist für $step ms Schrittweite gebaut – hier geht nur 10 ms (microWakeWord 2)", "“$label” is built for a step size of $step ms – only 10 ms works here (microWakeWord 2)"))

        val bytes = modelFile(ctx, name, "tflite") ?: throw IllegalStateException(tr("Weckwort „$label“ nicht gefunden", "Wake word “$label” not found"))
        val modelBuf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply { put(bytes); rewind() }
        val interp = Interpreter(modelBuf, Interpreter.Options().setNumThreads(1))
        val frontend = MicroFrontend.nativeCreate()
        if (frontend == 0L) throw IllegalStateException(tr("Ton-Aufbereitung ließ sich nicht starten", "Could not start audio processing"))

        val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(
            source(ctx), RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, RATE), // 0,5 s Puffer
        )
        try {
            if (rec.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException(tr("Mikrofon ließ sich nicht öffnen", "Could not open the microphone"))
            interp.allocateTensors()
            val inT = interp.getInputTensor(0)
            val outT = interp.getOutputTensor(0)
            val shape = inT.shape()                               // [1, Schritte, 40]
            val frames = if (shape.size == 3) shape[1] else 1
            if (shape.last() != FEATURES) throw IllegalStateException(tr("Modell erwartet ${shape.last()} Merkmale statt $FEATURES", "Model expects ${shape.last()} features instead of $FEATURES"))
            val inQ = inT.quantizationParams()
            val outQ = outT.quantizationParams()
            val inFloat = inT.dataType() == DataType.FLOAT32
            val input = ByteBuffer.allocateDirect(inT.numBytes()).order(ByteOrder.nativeOrder())
            val output = ByteBuffer.allocateDirect(outT.numBytes()).order(ByteOrder.nativeOrder())

            rec.startRecording()
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException(tr("Mikrofon ist belegt", "Microphone is in use"))
            lastError = null
            val gain = gain(ctx)
            AppLog.i(tr("Weckwort: höre auf „$label“ (Schwelle ${(cutoff * 100).roundToInt()} %, Aufnahme-Art ${source(ctx)}, Verstärkung $gain)", "Wake word: listening for “$label” (threshold ${(cutoff * 100).roundToInt()} %, audio source ${source(ctx)}, gain $gain)"))

            val pcm = ShortArray(STEP)
            val feat = FloatArray(FEATURES)
            val recent = FloatArray(window)
            var recentN = 0; var recentPos = 0
            var have = 0; var runs = 0
            var quietUntil = 0L
            var peak = 0; var best = 0f; var sum = 0L; var count = 0L
            var statsAt = System.currentTimeMillis() + 15_000   // erster Bericht früh, danach jede Minute
            var busy = false                                    // Sprachassistent nimmt gerade auf oder antwortet

            while (!stopping) {
                var got = 0
                while (got < STEP && !stopping) {
                    val n = rec.read(pcm, got, STEP - got)
                    if (n < 0) throw IllegalStateException(tr("Mikrofon liefert nichts mehr (Code $n)", "Microphone stopped delivering audio (code $n)"))
                    got += n
                }
                if (stopping) break
                var chunkPeak = 0
                for (i in pcm.indices) {
                    var v = pcm[i].toInt()
                    if (gain != 1f) { v = (v * gain).toInt().coerceIn(-32768, 32767); pcm[i] = v.toShort() }
                    val a = if (v < 0) -v else v
                    if (a > peak) peak = a
                    if (a > chunkPeak) chunkPeak = a
                    sum += a; count++
                }
                // Pegel für die Animation: leise Töne anheben, Grundrauschen abziehen
                val env = ((kotlin.math.sqrt(chunkPeak / 32768f) - 0.1f) / 0.55f).coerceIn(0f, 1f)
                level = if (env > level) env else level * 0.9f + env * 0.1f

                // Sprachassistent: während der Frage geht der Ton an Home Assistant. Beim Nachdenken und
                // Sprechen wird weiter aufs Weckwort gehört – so lässt sich eine Antwort per Stimme unterbrechen.
                val vs = Voice.state
                if (vs != Voice.State.IDLE) {
                    Voice.tick()
                    if (vs == Voice.State.LISTENING) {
                        Voice.audio(pcm, STEP)
                        busy = true
                        continue
                    }
                }
                if (busy) {
                    busy = false
                    have = 0; input.rewind(); recentN = 0
                    runs = minOf(runs, WARMUP - 25)              // kurz neu einschwingen
                    quietUntil = System.currentTimeMillis() + 800
                }

                if (MicroFrontend.nativeProcess(frontend, pcm, STEP, feat) != FEATURES) continue
                for (f in feat) {
                    if (inFloat) input.putFloat(f)
                    else input.put((f / inQ.scale + inQ.zeroPoint).roundToInt().coerceIn(-128, 127).toByte())
                }
                if (++have < frames) continue
                have = 0
                input.rewind(); output.rewind()
                interp.run(input, output)
                input.rewind(); output.rewind()
                val p = when (outT.dataType()) {
                    DataType.FLOAT32 -> output.float
                    DataType.UINT8 -> ((output.get().toInt() and 0xFF) - outQ.zeroPoint) * outQ.scale
                    else -> (output.get().toInt() - outQ.zeroPoint) * outQ.scale
                }
                if (++runs <= WARMUP) continue
                if (p > best) best = p
                recent[recentPos] = p; recentPos = (recentPos + 1) % window; if (recentN < window) recentN++

                val now = System.currentTimeMillis()
                if (recentN == window && now >= quietUntil && recent.average() > cutoff) {
                    quietUntil = now + COOLDOWN_MS
                    recentN = 0
                    lastDetected = now
                    AppLog.i(tr("Weckwort erkannt: „$label“ (${(p * 100).roundToInt()} %)", "Wake word detected: “$label” (${(p * 100).roundToInt()} %)"))
                    try { onDetected?.invoke(label) } catch (e: Exception) { AppLog.e(tr("Weckwort: Reaktion fehlgeschlagen", "Wake word: reaction failed"), e) }
                }
                if (now >= statsAt) {
                    statsAt = now + 15 * 60_000                 // selten: jede Zeile im Protokoll ist ein Schreibvorgang
                    AppLog.i(tr("Weckwort: höre zu – lautester Ton $peak von 32768, im Mittel ${if (count > 0) sum / count else 0}, ", "Wake word: listening – loudest sound $peak of 32768, average ${if (count > 0) sum / count else 0}, ") +
                        tr("höchste Übereinstimmung ${(best * 100).roundToInt()} %", "best match ${(best * 100).roundToInt()} %"))
                    peak = 0; best = 0f; sum = 0; count = 0
                }
            }
        } finally {
            try { rec.stop() } catch (_: Exception) {}
            rec.release()
            MicroFrontend.nativeDestroy(frontend)
            level = 0f
            interp.close()
            AppLog.i(tr("Weckwort: hört nicht mehr zu", "Wake word: no longer listening"))
        }
    }

    /** Kurzer Ton als Rückmeldung „ich höre“. */
    fun beep() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            tg.startTone(ToneGenerator.TONE_PROP_ACK, 180)
            Thread({ Thread.sleep(400); tg.release() }, "wakeword-beep").start()
        } catch (_: Exception) {}
    }
}
