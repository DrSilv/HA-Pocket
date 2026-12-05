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
                        v.setOnErrorListener { _, _, _ -> AppLog.i("Weckwort-Animation: Video lässt sich nicht abspielen"); true }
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
                AppLog.e("Weckwort-Animation: eigene Datei nicht lesbar – zeige die Eclipse", e)
            }
        }
        return EclipseView(ctx)
    }
}

/**
 * Eclipse: schwarze Scheibe vor einem pulsierenden, langsam drehenden Lichtkranz in HA-Pocket-Blau,
 * mit hellem Rand, einem wandernden Lichtpunkt („Diamantring“) und einer Welle zu Beginn.
 *
 * Damit es auch auf schwächeren Tablets flüssig läuft, werden die drei leuchtenden Schichten einmal
 * als Bilder in halber Auflösung vorberechnet (weiches Leuchten verträgt das) und danach je Bild nur
 * noch gedreht und überblendet. Live gezeichnet werden nur der scharfe Rand, der Lichtpunkt und die Scheibe.
 */
class EclipseView(ctx: Context) : View(ctx) {
    private val start = SystemClock.uptimeMillis()
    private val layer = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val bead = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wave = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var builtFor = 0f
    private var glowBmp: android.graphics.Bitmap? = null
    private var coronaBmp: android.graphics.Bitmap? = null
    private var corona2Bmp: android.graphics.Bitmap? = null

    private val cyan = Color.rgb(0x18, 0xbc, 0xf2)
    private val white = Color.rgb(0xf2, 0xfb, 0xff)
    private val deep = Color.rgb(0x1b, 0x4d, 0xd8)
    private val violet = Color.rgb(0x7a, 0x5c, 0xff)

    private companion object {
        const val Q = 0.5f          // Auflösung der vorberechneten Schichten
        const val GLOW = 2.7f       // Reichweiten in Vielfachen des Scheibenradius
        const val RAYS = 2.3f
        const val RAYS2 = 1.9f
    }

    private fun a(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    /** Eine Schicht als Bild backen: Kreis mit Radius [reach]·r und dem Farbverlauf [shader]. */
    private fun bake(r: Float, reach: Float, shader: Shader): android.graphics.Bitmap {
        val side = (2f * reach * r * Q).toInt().coerceAtLeast(2)
        val bmp = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.translate(side / 2f, side / 2f)
        c.scale(Q, Q)
        c.drawCircle(0f, 0f, reach * r, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
        return bmp
    }

    private fun build(r: Float) {
        release()
        builtFor = r
        val glow = RadialGradient(
            0f, 0f, r * GLOW,
            intArrayOf(Color.TRANSPARENT, a(white, 235), a(cyan, 150), a(deep, 60), Color.TRANSPARENT),
            floatArrayOf(0.34f, 0.375f, 0.47f, 0.68f, 1f), Shader.TileMode.CLAMP,
        )
        // Strahlen: ein Kranz aus hellen und dunklen Abschnitten, nach außen ausgeblendet
        fun rays(colors: IntArray, reach: Float): Shader {
            val sweep = SweepGradient(0f, 0f, colors, null)
            val fade = RadialGradient(
                0f, 0f, r * reach,
                intArrayOf(Color.TRANSPARENT, Color.WHITE, a(Color.WHITE, 90), Color.TRANSPARENT),
                floatArrayOf(0.96f / reach, 1.02f / reach, 0.5f + 0.5f / reach, 1f), Shader.TileMode.CLAMP,
            )
            return try { ComposeShader(sweep, fade, PorterDuff.Mode.MULTIPLY) } catch (_: Exception) { fade }
        }
        val t = Color.TRANSPARENT
        glowBmp = bake(r, GLOW, glow)
        coronaBmp = bake(r, RAYS, rays(intArrayOf(a(cyan, 200), t, a(white, 170), t, a(cyan, 120), a(violet, 150), t, a(white, 190), t, a(cyan, 200)), RAYS))
        corona2Bmp = bake(r, RAYS2, rays(intArrayOf(t, a(deep, 170), t, a(cyan, 150), t, t, a(white, 130), t, a(violet, 110), t), RAYS2))
        rim.strokeWidth = r * 0.045f
        rim.shader = SweepGradient(0f, 0f, intArrayOf(white, a(cyan, 255), white, a(cyan, 220), white), null)
        bead.shader = RadialGradient(
            0f, 0f, r * 0.34f,
            intArrayOf(Color.WHITE, a(white, 200), a(cyan, 90), Color.TRANSPARENT),
            floatArrayOf(0f, 0.18f, 0.45f, 1f), Shader.TileMode.CLAMP,
        )
    }

    private fun release() {
        glowBmp?.recycle(); coronaBmp?.recycle(); corona2Bmp?.recycle()
        glowBmp = null; coronaBmp = null; corona2Bmp = null
        builtFor = 0f
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); release() }

    /** Zeichnet eine gebackene Schicht um den Nullpunkt, gedreht um [deg] und mit Deckkraft [alpha] (0–1). */
    private fun drawLayer(canvas: Canvas, bmp: android.graphics.Bitmap?, deg: Float, alpha: Float) {
        bmp ?: return
        canvas.save()
        canvas.rotate(deg)
        canvas.scale(1f / Q, 1f / Q)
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
        val scale = (0.72f + 0.28f * intro) * (1f + 0.035f * pulse)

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

        drawLayer(canvas, glowBmp, 0f, intro * (0.72f + 0.28f * pulse))
        drawLayer(canvas, coronaBmp, t * 9f, intro * (0.6f + 0.4f * pulse))
        drawLayer(canvas, corona2Bmp, -t * 14f + 40f, intro * (0.85f - 0.35f * pulse))

        canvas.save(); canvas.rotate(t * 30f)
        rim.alpha = (255 * intro).toInt()
        canvas.drawCircle(0f, 0f, base, rim)
        canvas.restore()

        // Diamantring: heller Punkt, der langsam am Rand entlangwandert
        val ang = -0.9f + t * 0.35f
        canvas.save()
        canvas.translate(cos(ang) * base, sin(ang) * base)
        val s = 0.8f + 0.5f * pulse
        canvas.scale(s, s)
        bead.alpha = (255 * intro).toInt()
        canvas.drawCircle(0f, 0f, base * 0.34f, bead)
        canvas.restore()

        canvas.drawCircle(0f, 0f, base * 0.985f, disc)
        canvas.restore()

        if (isShown) postInvalidateOnAnimation()
    }
}
