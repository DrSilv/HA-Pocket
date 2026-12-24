package de.drsilv.hapocket

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import org.json.JSONObject

/**
 * Kamera als Bewegungsmelder: Die Frontkamera liefert ein winziges Bild (ca. 2 je Sekunde),
 * die App vergleicht nur Helligkeitswerte eines groben Rasters mit dem vorigen Bild. Es wird
 * nichts gespeichert oder gesendet – Home Assistant bekommt nur „Bewegung ja/nein“.
 */
object Motion {
    private const val PREFS = "hapocket"
    private const val GRID_W = 32
    private const val GRID_H = 24
    private const val HOLD_MS = 30_000L      // so lange bleibt „Bewegung“ nach der letzten Bewegung an
    private const val FRAME_MS = 500L

    @Volatile var running = false; private set
    @Volatile var motion = false; private set
    @Volatile var lastMotion = 0L; private set
    @Volatile var lastError: String? = null; private set

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var prev: IntArray? = null
    private var lastFrame = 0L
    private var hits = 0

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun enabled(ctx: Context) = prefs(ctx).getBoolean("motion_enabled", false)
    /** 1 (unempfindlich) … 5 (sehr empfindlich) */
    fun sensitivity(ctx: Context) = prefs(ctx).getInt("motion_sens", 3)
    fun wakeScreen(ctx: Context) = prefs(ctx).getBoolean("motion_wake", true)
    fun hasCamera(ctx: Context) = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    fun hasPermission(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun configure(ctx: Context, on: Boolean?, sens: Int?, wake: Boolean?) {
        prefs(ctx).edit().apply {
            on?.let { putBoolean("motion_enabled", it) }
            sens?.let { putInt("motion_sens", it.coerceIn(1, 5)) }
            wake?.let { putBoolean("motion_wake", it) }
        }.apply()
        if (on == true) { if (!hasPermission(ctx)) Screen.askCamera(); start(ctx) }
        if (on == false) stop()
    }

    @Synchronized
    @SuppressLint("MissingPermission")
    fun start(ctx: Context) {
        val app = ctx.applicationContext
        if (running || !enabled(app) || !hasCamera(app)) return
        if (!hasPermission(app)) { lastError = "no_permission"; return }
        val cm = app.getSystemService(CameraManager::class.java)
        val id = try {
            cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT }
                ?: cm.cameraIdList.firstOrNull()
        } catch (e: Exception) { null }
        if (id == null) { lastError = "no_camera"; return }
        val chars = cm.getCameraCharacteristics(id)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val size = map?.getOutputSizes(ImageFormat.YUV_420_888)
            ?.filter { it.width >= 160 && it.height >= 120 }
            ?.minByOrNull { it.width * it.height } ?: Size(320, 240)
        val fps: Range<Int>? = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.minByOrNull { it.upper * 100 + it.lower }
        val t = HandlerThread("motion").apply { start() }
        thread = t
        val h = Handler(t.looper); handler = h
        val r = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
        reader = r
        r.setOnImageAvailableListener({ rd ->
            val img = try { rd.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastFrame >= FRAME_MS) { lastFrame = now; analyse(app, img.planes[0].buffer, img.planes[0].rowStride, img.width, img.height) }
            } catch (_: Exception) {} finally { img.close() }
        }, h)
        running = true
        lastError = null
        try {
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(cam: CameraDevice) {
                    camera = cam
                    @Suppress("DEPRECATION")
                    cam.createCaptureSession(listOf(r.surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(s: CameraCaptureSession) {
                            session = s
                            try {
                                val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                    addTarget(r.surface)
                                    fps?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                                }.build()
                                s.setRepeatingRequest(req, null, h)
                                AppLog.i(tr("Bewegungsmelder: Kamera läuft (${size.width}×${size.height})", "Motion detector: camera is running (${size.width}×${size.height})"))
                            } catch (e: Exception) { fail("start_failed", e) }
                        }
                        override fun onConfigureFailed(s: CameraCaptureSession) { fail("config_failed", null) }
                    }, h)
                }
                override fun onDisconnected(cam: CameraDevice) { fail("disconnected", null) }   // z. B. andere App nimmt die Kamera
                override fun onError(cam: CameraDevice, error: Int) { fail("camera_error_$error", null) }
            }, h)
        } catch (e: Exception) { fail("open_failed", e) }
    }

    private fun fail(code: String, e: Exception?) {
        lastError = code
        if (e != null) AppLog.e(tr("Bewegungsmelder: $code", "Motion detector: $code"), e) else AppLog.i(tr("Bewegungsmelder: $code", "Motion detector: $code"))
        stop()
        // in einer Minute noch einmal versuchen (Kamera war vielleicht nur kurz belegt)
        val h = Handler(android.os.Looper.getMainLooper())
        h.postDelayed({ ctxRef?.let { start(it) } }, 60_000)
    }

    private var ctxRef: Context? = null
    fun init(ctx: Context) { ctxRef = ctx.applicationContext; start(ctx) }

    @Synchronized
    fun stop() {
        val wasRunning = running
        running = false
        try { session?.close() } catch (_: Exception) {}
        try { camera?.close() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        session = null; camera = null; reader = null; prev = null; hits = 0
        thread?.quitSafely(); thread = null; handler = null
        if (motion) setMotion(false)
        if (wasRunning) AppLog.i(tr("Bewegungsmelder: aus", "Motion detector: off"))
    }

    /** Raster aus Mittelwerten der Helligkeit; Bewegung = genug Felder haben sich deutlich verändert. */
    private fun analyse(ctx: Context, y: java.nio.ByteBuffer, stride: Int, w: Int, h: Int) {
        val grid = IntArray(GRID_W * GRID_H)
        val cw = w / GRID_W; val ch = h / GRID_H
        val step = 2
        for (gy in 0 until GRID_H) for (gx in 0 until GRID_W) {
            var sum = 0; var n = 0
            var py = gy * ch
            while (py < (gy + 1) * ch) {
                var px = gx * cw
                val row = py * stride
                while (px < (gx + 1) * cw) { sum += y.get(row + px).toInt() and 0xff; n++; px += step }
                py += step
            }
            grid[gy * GRID_W + gx] = if (n > 0) sum / n else 0
        }
        val p = prev
        prev = grid
        if (p == null) return
        // gleichmäßige Helligkeitsänderung (Licht an/aus, Belichtung) herausrechnen
        var shift = 0
        for (i in grid.indices) shift += grid[i] - p[i]
        shift /= grid.size
        val sens = sensitivity(ctx)
        val threshold = intArrayOf(0, 30, 22, 16, 12, 9)[sens]
        val needCells = intArrayOf(0, 40, 24, 14, 8, 5)[sens]
        var changed = 0
        for (i in grid.indices) if (kotlin.math.abs(grid[i] - p[i] - shift) > threshold) changed++
        val now = System.currentTimeMillis()
        // große Sprünge über das halbe Bild sind meist Licht an/aus → nicht als Bewegung zählen
        if (changed >= needCells && changed < grid.size / 2) {
            hits++
            if (hits >= 2) {   // zwei Bilder hintereinander: weniger Fehlalarme durch Rauschen
                lastMotion = now
                if (!motion) {
                    setMotion(true)
                    if (wakeScreen(ctx) && Screen.standby) Screen.turnOn(ctx)
                }
            }
        } else {
            hits = 0
            if (motion && now - lastMotion > HOLD_MS) setMotion(false)
        }
    }

    private fun setMotion(on: Boolean) {
        motion = on
        if (on) AppLog.i(tr("Bewegungsmelder: Bewegung", "Motion detector: motion"))
        Voice.control(JSONObject().put("refresh", true))   // HA sofort Bescheid geben
    }

    fun status(ctx: Context): JSONObject = JSONObject()
        .put("available", hasCamera(ctx))
        .put("enabled", enabled(ctx))
        .put("running", running)
        .put("permission", hasPermission(ctx))
        .put("motion", motion)
        .put("last", if (lastMotion > 0) lastMotion / 1000 else JSONObject.NULL)
        .put("sensitivity", sensitivity(ctx))
        .put("wake", wakeScreen(ctx))
        .put("error", lastError ?: JSONObject.NULL)
}
