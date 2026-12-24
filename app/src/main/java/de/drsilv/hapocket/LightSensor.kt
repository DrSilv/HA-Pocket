package de.drsilv.hapocket

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Helligkeitssensor des Geräts (Lux) für Home Assistant. Der Wert wird gerundet, damit HA nicht bei
 * jedem kleinen Flackern einen neuen Eintrag in die Datenbank schreibt.
 */
object LightSensor : SensorEventListener {
    @Volatile var lux: Float? = null; private set
    @Volatile var available = false; private set
    private var started = false

    fun start(ctx: Context) {
        if (started) return
        val sm = ctx.getSystemService(SensorManager::class.java) ?: return
        val s = sm.getDefaultSensor(Sensor.TYPE_LIGHT) ?: run { AppLog.i(tr("Helligkeit: kein Lichtsensor im Gerät", "Brightness: no light sensor in this device")); return }
        available = true
        started = sm.registerListener(this, s, SensorManager.SENSOR_DELAY_NORMAL)
    }

    override fun onSensorChanged(e: SensorEvent) { lux = e.values.firstOrNull() }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    /** Gerundet: unter 10 auf 1 lx, unter 100 auf 5 lx, unter 1000 auf 10 lx, darüber auf 2 Stellen. */
    fun rounded(): Int? {
        val v = lux ?: return null
        return when {
            v < 10 -> Math.round(v)
            v < 100 -> Math.round(v / 5) * 5
            v < 1000 -> Math.round(v / 10) * 10
            else -> { val p = Math.pow(10.0, Math.floor(Math.log10(v.toDouble())) - 1).toFloat(); (Math.round(v / p) * p).toInt() }
        }
    }
}
