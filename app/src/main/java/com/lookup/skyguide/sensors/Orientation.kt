package com.lookup.skyguide.sensors

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.lookup.skyguide.astro.Vec3
import kotlin.math.cos
import kotlin.math.sin

/**
 * Oriente la caméra arrière du téléphone dans le repère local (Est, Nord vrai, Zénith)
 * à partir du vecteur rotation (accéléromètre + gyroscope + magnétomètre fusionnés par Android).
 */
class OrientationTracker(ctx: Context) : SensorEventListener {
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    val available get() = sensor != null

    /** Direction visée par l'arrière du téléphone (ENU, nord vrai). */
    @Volatile var forward = Vec3(0.0, 1.0, 0.0); private set
    /** Direction du haut de l'écran. */
    @Volatile var up = Vec3(0.0, 0.0, 1.0); private set
    /** 0 = inutilisable … 3 = haute précision */
    @Volatile var accuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH; private set

    @Volatile var declinationDeg = 0.0
    private var initialized = false
    private val rot = FloatArray(9)

    fun start() {
        sensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() = sm.unregisterListener(this)

    fun updateDeclination(lat: Double, lon: Double, altM: Double) {
        declinationDeg = GeomagneticField(lat.toFloat(), lon.toFloat(), altM.toFloat(), System.currentTimeMillis()).declination.toDouble()
    }

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rot, e.values)
        // colonnes du repère appareil exprimées dans le monde (Est, Nord magnétique, Zénith)
        var f = Vec3(-rot[2].toDouble(), -rot[5].toDouble(), -rot[8].toDouble())
        var u = Vec3(rot[1].toDouble(), rot[4].toDouble(), rot[7].toDouble())
        // correction de la déclinaison magnétique : rotation autour de l'axe vertical
        val d = Math.toRadians(declinationDeg)
        fun rz(v: Vec3) = Vec3(v.x * cos(d) + v.y * sin(d), -v.x * sin(d) + v.y * cos(d), v.z)
        f = rz(f); u = rz(u)
        if (!initialized) { forward = f; up = u; initialized = true; return }
        val a = 0.18
        forward = (forward * (1 - a) + f * a).unit()
        up = (up * (1 - a) + u * a).unit()
    }

    override fun onAccuracyChanged(s: Sensor?, accuracy: Int) { this.accuracy = accuracy }
}
