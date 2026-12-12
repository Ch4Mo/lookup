package com.lookup.skyguide

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import com.lookup.skyguide.sensors.LocationTracker
import com.lookup.skyguide.sensors.OrientationTracker
import com.lookup.skyguide.ui.DetailScreen
import com.lookup.skyguide.ui.SkyScreen
import com.lookup.skyguide.ui.SkyTheme

class MainActivity : ComponentActivity() {
    private val vm: SkyViewModel by viewModels()
    private lateinit var tracker: OrientationTracker
    private var location: LocationTracker? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        tracker = OrientationTracker(this)
        location = LocationTracker(this) { p ->
            vm.onLocation(p)
            tracker.updateDeclination(p.lat, p.lon, p.altM)
        }
        setContent {
            SkyTheme {
                val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
                    if (r.values.any { it }) location?.start()
                }
                LaunchedEffect(Unit) {
                    tracker.updateDeclination(vm.place.lat, vm.place.lon, 0.0)
                    perm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
                Box(Modifier.fillMaxSize()) {
                    SkyScreen(vm, tracker)
                    if (vm.listOpen) com.lookup.skyguide.ui.CatalogScreen(vm) { vm.listOpen = false }
                    vm.selected?.let { DetailScreen(vm, it) { vm.select(null) } }
                }
            }
        }
    }

    override fun onResume() { super.onResume(); tracker.start() }
    override fun onPause() { super.onPause(); tracker.stop() }
    override fun onStop() { super.onStop(); location?.stop() }
    override fun onStart() {
        super.onStart()
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) location?.start()
    }
}
