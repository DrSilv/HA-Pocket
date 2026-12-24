package de.drsilv.hapocket

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.Animatable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.VideoView
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Was beim Weckwort auf dem Bildschirm läuft: die eingebaute „Eclipse“ oder eine eigene Datei
 * (GIF, WebP, PNG, JPG, MP4, WebM), die über die Seite „HA-Pocket“ → „Sprache“ hochgeladen wird.
 * Die eigene Datei liegt als /config/hapocket/animation.<endung> (die Erweiterung legt sie dort ab).
 */
object WakeAnimation {
    private val IMAGE = setOf("gif", "webp", "png", "jpg", "jpeg")
    private val VIDEO = setOf("mp4", "webm")

    fun customFile(paths: Paths): File? =
        File(paths.config, "hapocket").listFiles()
            ?.firstOrNull { it.isFile && it.nameWithoutExtension == "animation" && it.extension.lowercase() in IMAGE + VIDEO }

    /** Baut die Ansicht für [style] ("eclipse" | "custom"). Fällt auf die Eclipse zurück, wenn die Datei fehlt oder nicht lesbar ist. */
    fun build(ctx: Context, style: String): View {
        val file = if (style == "custom") customFile(Paths(ctx)) else null
        if (file != null) {
            try {
                val ext = file.extension.lowercase()
                if (ext in VIDEO) {
                    return FrameLayout(ctx).apply {
                        val v = VideoView(ctx)
                        v.setVideoURI(Uri.fromFile(file))
                        v.setOnPreparedListener { mp -> mp.isLooping = true; mp.setVolume(0f, 0f); v.start() }
                        v.setOnErrorListener { _, _, _ -> AppLog.i(tr("Weckwort-Animation: Video lässt sich nicht abspielen", "Wake word animation: video cannot be played")); true }
                        addView(v, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
                    }
                }
                return ImageView(ctx).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    if (Build.VERSION.SDK_INT >= 28) {
                        val d = android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(file))
                        setImageDrawable(d)
                        (d as? Animatable)?.start()
                    } else {
                        setImageBitmap(android.graphics.BitmapFactory.decodeFile(file.path)) // bewegte Bilder erst ab Android 9
                    }
                }
            } catch (e: Exception) {
                AppLog.e(tr("Weckwort-Animation: eigene Datei nicht lesbar – zeige die Eclipse", "Wake word animation: cannot read the custom file – showing Eclipse"), e)
            }
        }
        return EclipseView(ctx)
    }
}

/**
 * Eclipse: schwarze Scheibe vor einem pulsierenden, langsam drehenden Lichtkranz in HA-Pocket-Blau,
 * mit weit reichenden Strahlen, hellem Rand, einem wandernden Lichtpunkt („Diamantring“) und einer
 * Welle zu Beginn. Beim Sprechen schlagen die Strahlen im Takt der Lautstärke aus ([WakeWord.level]).
 *
 * Damit es auch auf schwächeren Tablets flüssig läuft, wird das Leuchten einmal als zwei Bilder in
 * verkleinerter Auflösung vorberechnet (weiches Licht verträgt das) und danach je Bild nur noch
 * gedreht, vergrößert und überblendet: (1) Lichthof + breite Strahlen, (2) viele feine Strahlen, die
 * gegenläufig drehen. Live gezeichnet werden nur der scharfe Rand, der Lichtpunkt und die Scheibe.
 */
class EclipseView(ctx: Context) : View(ctx) {
    private val start = SystemClock.uptimeMillis()
    private val layer = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val bead = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wave = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var builtFor = 0f
    private var coronaBmp: android.graphics.Bitmap? = null
    private var streakBmp: android.graphics.Bitmap? = null
    private var voice = 0f
    private var think = 0f          // 0–1: Assistent denkt nach (Lichtpunkt kreist schnell, Kranz ruhiger)
    private var speak = 0f          // 0–1: Assistent spricht (Farbe wandert ins Violette)
    private var beadAngle = -0.9f
    private var lastT = 0f
    private var tintStep = -1

    private val cyan = Color.rgb(0x18, 0xbc, 0xf2)
    private val white = Color.rgb(0xf2, 0xfb, 0xff)
    private val deep = Color.rgb(0x1b, 0x4d, 0xd8)
    private val violet = Color.rgb(0x7a, 0x5c, 0xff)

    private companion object {
        const val Q = 0.4f          // Auflösung der vorberechneten Bilder
        const val GLOW = 3.0f       // Reichweiten in Vielfachen des Scheibenradius
        const val RAYS = 3.4f
        const val RAYS2 = 2.6f
        const val STREAKS = 4.2f
    }

    private fun a(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    /** Ein Bild backen: mehrere Kreise (Reichweite·r, Farbverlauf, Drehung) übereinander. */
    private fun bake(r: Float, reach: Float, vararg parts: Triple<Float, Shader, Float>): android.graphics.Bitmap {
        val side = (2f * reach * r * Q).toInt().coerceAtLeast(2)
        val bmp = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.translate(side / 2f, side / 2f)
        c.scale(Q, Q)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((partReach, shader, deg) in parts) {
            c.save(); c.rotate(deg)
            p.shader = shader
            c.drawCircle(0f, 0f, partReach * r, p)
            c.restore()
        }
        return bmp
    }

    private fun build(r: Float) {
        release()
        builtFor = r
        val glow = RadialGradient(
            0f, 0f, r * GLOW,
            intArrayOf(Color.TRANSPARENT, a(white, 245), a(cyan, 175), a(deep, 80), Color.TRANSPARENT),
            floatArrayOf(0.31f, 0.34f, 0.44f, 0.66f, 1f), Shader.TileMode.CLAMP,
        )
        // Strahlen: ein Kranz aus hellen und dunklen Abschnitten, nach außen ausgeblendet
        fun rays(colors: IntArray, reach: Float, mid: Int): Shader {
            val sweep = SweepGradient(0f, 0f, colors, null)
            val fade = RadialGradient(
                0f, 0f, r * reach,
                intArrayOf(Color.TRANSPARENT, Color.WHITE, a(Color.WHITE, mid), Color.TRANSPARENT),
                floatArrayOf(0.96f / reach, 1.02f / reach, 0.42f + 0.58f / reach, 1f), Shader.TileMode.CLAMP,
            )
            return try { ComposeShader(sweep, fade, PorterDuff.Mode.MULTIPLY) } catch (_: Exception) { fade }
        }
        val t = Color.TRANSPARENT
        val wide = rays(intArrayOf(a(cyan, 255), t, a(white, 230), t, a(cyan, 170), a(violet, 210), t, a(white, 245), t, a(cyan, 255)), RAYS, 150)
        val wide2 = rays(intArrayOf(t, a(deep, 220), t, a(cyan, 200), t, t, a(white, 180), t, a(violet, 160), t), RAYS2, 140)
        coronaBmp = bake(r, RAYS, Triple(GLOW, glow, 0f), Triple(RAYS, wide, 0f), Triple(RAYS2, wide2, 40f))

        // Viele feine Strahlen unterschiedlicher Helligkeit (fester Zufall, damit es immer gleich aussieht)
        val rnd = java.util.Random(11)
        val n = 96
        val fine = IntArray(n + 1) {
            if (rnd.nextFloat() < 0.5f) t
            else a(if (rnd.nextFloat() < 0.35f) white else cyan, 110 + rnd.nextInt(146))
        }
        fine[n] = fine[0]   // nahtlos schließen
        streakBmp = bake(r, STREAKS, Triple(STREAKS, rays(fine, STREAKS, 120), 0f))

        rim.strokeWidth = r * 0.045f
        rim.shader = SweepGradient(0f, 0f, intArrayOf(white, a(cyan, 255), white, a(cyan, 220), white), null)
        bead.shader = RadialGradient(
            0f, 0f, r * 0.34f,
            intArrayOf(Color.WHITE, a(white, 200), a(cyan, 90), Color.TRANSPARENT),
            floatArrayOf(0f, 0.18f, 0.45f, 1f), Shader.TileMode.CLAMP,
        )
    }

    private fun release() {
        coronaBmp?.recycle(); streakBmp?.recycle()
        coronaBmp = null; streakBmp = null
        builtFor = 0f
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); release() }

    /** Zeichnet ein gebackenes Bild um den Nullpunkt: gedreht um [deg], vergrößert um [grow], Deckkraft [alpha] (0–1). */
    private fun drawLayer(canvas: Canvas, bmp: android.graphics.Bitmap?, deg: Float, alpha: Float, grow: Float = 1f) {
        bmp ?: return
        canvas.save()
        canvas.rotate(deg)
        canvas.scale(grow / Q, grow / Q)
        layer.alpha = (255 * alpha).toInt().coerceIn(0, 255)
        canvas.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, layer)
        canvas.restore()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        val t = (SystemClock.uptimeMillis() - start) / 1000f
        val base = min(width, height) * 0.2f
        if (base <= 0f) return
        if (builtFor != base) build(base)

        val intro = (t / 0.45f).coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) * (1f - it) }   // weich einblenden
        val pulse = 0.5f + 0.5f * sin(t * 2f * PI.toFloat() / 2.6f)                                // langsames Atmen
        // Stimme: schnell ansteigen, weich abklingen
        val state = Voice.state
        val dt = (t - lastT).coerceIn(0f, 0.1f); lastT = t
        think += ((if (state == Voice.State.THINKING) 1f else 0f) - think) * 0.08f
        speak += ((if (state == Voice.State.SPEAKING) 1f else 0f) - speak) * 0.08f
        val target = if (state == Voice.State.THINKING) 0f else WakeWord.level
        voice += (target - voice) * (if (target > voice) 0.5f else 0.12f)
        // Beim Sprechen die Lichtbilder leicht ins Violette färben (nur neu anlegen, wenn sich die Stufe ändert)
        val step = (speak * 12f).toInt()
        if (step != tintStep) {
            tintStep = step
            val k = step / 12f
            layer.colorFilter = if (step == 0) null else android.graphics.LightingColorFilter(
                Color.rgb(255, (255 - 105 * k).toInt(), 255), Color.rgb((70 * k).toInt(), 0, (30 * k).toInt()))
        }
        val scale = (0.72f + 0.28f * intro) * (1f + 0.035f * pulse + 0.07f * voice)

        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        canvas.scale(scale, scale)

        // Welle zu Beginn
        if (t < 1.4f) {
            val k = t / 1.4f
            wave.strokeWidth = base * 0.03f * (1f - k)
            wave.color = a(cyan, (170 * (1f - k) * (1f - k)).toInt())
            canvas.drawCircle(0f, 0f, base * (1f + 2.4f * k), wave)
        }

        drawLayer(canvas, streakBmp, -t * 6f, intro * (0.4f + 0.2f * pulse + 0.6f * voice) * (1f - 0.55f * think), 0.86f + 0.05f * pulse + 0.22f * voice)
        drawLayer(canvas, coronaBmp, t * 9f, intro * (0.78f + 0.22f * pulse), 1f + 0.06f * voice)

        canvas.save(); canvas.rotate(t * 30f)
        rim.alpha = (255 * intro).toInt()
        canvas.drawCircle(0f, 0f, base, rim)
        canvas.restore()

        // Diamantring: heller Punkt, der langsam am Rand entlangwandert
        beadAngle += dt * (0.35f + 5.5f * think)
        val ang = beadAngle
        canvas.save()
        canvas.translate(cos(ang) * base, sin(ang) * base)
        val s = 0.8f + 0.5f * pulse + 0.4f * voice
        canvas.scale(s, s)
        bead.alpha = (255 * intro).toInt()
        canvas.drawCircle(0f, 0f, base * 0.34f, bead)
        canvas.restore()

        canvas.drawCircle(0f, 0f, base * 0.985f, disc)
        canvas.restore()

        if (isShown) postInvalidateOnAnimation()
    }
}
