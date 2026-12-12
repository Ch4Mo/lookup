package com.lookup.skyguide

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lookup.skyguide.advice.AstroPhotoAdvisor
import com.lookup.skyguide.advice.PhotoPlan
import com.lookup.skyguide.astro.*
import com.lookup.skyguide.data.*
import com.lookup.skyguide.sensors.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Layers(
    val constellationLines: Boolean = true,
    val constellationNames: Boolean = true,
    val starNames: Boolean = true,
    val deepSky: Boolean = true,
    val planets: Boolean = true,
    val grid: Boolean = false,
    val camera: Boolean = false
)

sealed interface DetailState {
    data object Loading : DetailState
    data class Ready(val details: ObjectDetails) : DetailState
}

class SkyViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("sky", 0)
    val remote = Remote(app)

    var catalog by mutableStateOf<Catalog?>(null); private set
    var place by mutableStateOf(
        Place(prefs.getFloat("lat", 48.8566f).toDouble(), prefs.getFloat("lon", 2.3522f).toDouble(), 35.0,
            if (prefs.contains("lat")) "dernière position" else "position par défaut (Paris) — activez la localisation")
    ); private set
    var manualPlace by mutableStateOf(prefs.getBoolean("manual", false)); private set
    var layers by mutableStateOf(Layers())
    var selected by mutableStateOf<SkyObject?>(null); private set
    var target by mutableStateOf<SkyObject?>(null)
    var detail by mutableStateOf<DetailState>(DetailState.Loading); private set
    var plan by mutableStateOf<PhotoPlan?>(null); private set
    var searchOpen by mutableStateOf(false)
    var settingsOpen by mutableStateOf(false)
    var listOpen by mutableStateOf(false)

    private var detailJob: Job? = null

    init {
        viewModelScope.launch {
            val c = withContext(Dispatchers.Default) { Catalog.load(app) }
            catalog = c
        }
    }

    fun onLocation(p: Place) {
        if (manualPlace) return
        place = p
        prefs.edit().putFloat("lat", p.lat.toFloat()).putFloat("lon", p.lon.toFloat()).apply()
    }

    fun setManualPlace(lat: Double, lon: Double) {
        manualPlace = true
        place = Place(lat, lon, 0.0, "position saisie manuellement")
        prefs.edit().putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).putBoolean("manual", true).apply()
    }

    fun useGps() {
        manualPlace = false
        prefs.edit().putBoolean("manual", false).apply()
    }

    fun select(obj: SkyObject?) {
        selected = obj
        detailJob?.cancel()
        plan = null
        if (obj == null) return
        detail = DetailState.Loading
        // les objets mobiles (planètes) sont recalculés à l'instant de l'ouverture
        val now = System.currentTimeMillis()
        val lat = place.lat; val lon = place.lon
        detailJob = viewModelScope.launch {
            plan = withContext(Dispatchers.Default) {
                val vis = VisibilityCalc.compute(positionFn(obj, lat, lon), now, lat, lon)
                AstroPhotoAdvisor.plan(obj, vis, lat)
            }
            val d = remote.details(obj)
            detail = DetailState.Ready(d)
        }
    }

    fun retry() { selected?.let { select(it) } }

    /** Position J2000 de l'objet en fonction du temps (constante pour les objets fixes). */
    fun positionFn(obj: SkyObject, lat: Double, lon: Double): (Double) -> Vec3 {
        val b = obj.body ?: return { _ -> obj.vec }
        return { jd ->
            val s = SolarSystem.state(b, jd)
            if (b == Body.MOON) SolarSystem.topocentricMoon(s, jd, lat, lon) else s.dirJ2000
        }
    }
}
