package com.lookup.skyguide.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper

data class Place(val lat: Double, val lon: Double, val altM: Double, val source: String)

class LocationTracker(private val ctx: Context, private val onPlace: (Place) -> Unit) : LocationListener {
    private val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    @SuppressLint("MissingPermission")
    fun start() {
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        var best: Location? = null
        for (p in providers) {
            try {
                if (!lm.isProviderEnabled(p)) continue
                val l = lm.getLastKnownLocation(p) ?: continue
                if (best == null || l.time > best.time) best = l
            } catch (_: SecurityException) { }
        }
        best?.let { publish(it, "dernière position connue") }
        for (p in providers.take(2)) {
            try {
                if (lm.isProviderEnabled(p)) lm.requestLocationUpdates(p, 60_000L, 500f, this, Looper.getMainLooper())
            } catch (_: SecurityException) { } catch (_: IllegalArgumentException) { }
        }
    }

    fun stop() = lm.removeUpdates(this)

    private fun publish(l: Location, src: String) = onPlace(Place(l.latitude, l.longitude, if (l.hasAltitude()) l.altitude else 0.0, src))

    override fun onLocationChanged(l: Location) = publish(l, "GPS")
    override fun onProviderEnabled(p: String) {}
    override fun onProviderDisabled(p: String) {}
    @Deprecated("") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
}
