package com.lookup.skyguide.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lookup.skyguide.SkyViewModel
import com.lookup.skyguide.astro.*
import com.lookup.skyguide.data.*
import com.lookup.skyguide.sensors.OrientationTracker
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.*

private fun f1(v: Double) = String.format(Locale.FRANCE, "%.1f", v)

@Composable
fun SkyScreen(vm: SkyViewModel, tracker: OrientationTracker) {
    val ctx = LocalContext.current
    val catalog = vm.catalog
    val density = LocalDensity.current
    val paints = remember(density) { SkyPaints(density.density, density.fontScale * density.density) }

    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize(1080, 2200)) }
    var fov by remember { mutableDoubleStateOf(55.0) }
    var manual by remember { mutableStateOf(!tracker.available) }
    var manualAlt by remember { mutableDoubleStateOf(35.0) }
    var manualAz by remember { mutableDoubleStateOf(180.0) }
    var frame by remember { mutableLongStateOf(0L) }
    var cameraFov by remember { mutableStateOf<Double?>(null) }
    var cameraDenied by remember { mutableStateOf(false) }

    val hits = remember { ArrayList<Hit>() }
    var bodies by remember { mutableStateOf<List<Pair<SkyObject, BodyState>>>(emptyList()) }
    var centerObj by remember { mutableStateOf<SkyObject?>(null) }
    var centerCon by remember { mutableStateOf<Constellation?>(null) }
    var centerAltAz by remember { mutableStateOf(AltAz(0.0, 0.0)) }
    var lastView by remember { mutableStateOf<SkyView?>(null) }

    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.layers = vm.layers.copy(camera = true) else cameraDenied = true
    }

    // cadence d'affichage (~40 images/s) et recalcul des corps mobiles
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameMillis { t ->
                if (t - last >= 25) { frame = t; last = t }
            }
        }
    }
    val lat = vm.place.lat; val lon = vm.place.lon
    LaunchedEffect(lat, lon) {
        while (true) {
            val jd = AstroMath.julianDay(System.currentTimeMillis())
            bodies = Body.entries.map { b ->
                val st = SolarSystem.state(b, jd)
                val dir = if (b == Body.MOON) SolarSystem.topocentricMoon(st, jd, lat, lon) else st.dirJ2000
                solarSystemObject(st, dir) to st
            }
            delay(2000)
        }
    }

    // détection de l'objet au centre du champ (5 Hz)
    LaunchedEffect(catalog, lastView == null) {
        while (true) {
            val v = lastView
            if (v != null && catalog != null) {
                val radius = max(2.5, v.fovYDeg * 0.07)
                var best: SkyObject? = null; var bestScore = Double.MAX_VALUE
                fun consider(o: SkyObject, extra: Double = 0.0) {
                    val a = v.angleFromCenter(o.vec)
                    val sizeDeg = o.majorArcmin / 60.0 / 2
                    val d = max(0.0, a - sizeDeg * 0.7)
                    if (d > radius) return
                    val score = d + 0.12 * (o.mag ?: 10.0) + extra
                    if (score < bestScore) { bestScore = score; best = o }
                }
                bodies.forEach { (o, _) -> consider(o, -1.0) }
                catalog.selectableStars.forEach { if ((it.mag ?: 9.0) < 3.6) consider(it) }
                if (vm.layers.deepSky) catalog.dsos.forEach { if ((it.mag ?: 99.0) < dsoLimit(v.fovYDeg) || it.type == ObjType.BLACK_HOLE) consider(it, -0.3) }
                centerObj = best
                var bc: Constellation? = null; var bd = Double.MAX_VALUE
                for (c in catalog.constellations) {
                    var md = Double.MAX_VALUE
                    for ((a, b) in c.segments) {
                        // distance angulaire du centre au segment (approximation par les extrémités + milieu)
                        val m = (a + b).unit()
                        md = min(md, min(v.fwd.angleTo(a), min(v.fwd.angleTo(b), v.fwd.angleTo(m))))
                    }
                    if (md < bd) { bd = md; bc = c }
                }
                centerCon = if (bd < 14.0) bc else null
            }
            delay(200)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (vm.layers.camera) {
            CameraBackground(onFov = { cameraFov = it })
        }
        val effectiveFov = if (vm.layers.camera) (cameraFov ?: fov) else fov

        Canvas(
            Modifier.fillMaxSize()
                .onSizeChanged { size = it }
                .pointerInput(manual, vm.layers.camera) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (zoom != 1f && !vm.layers.camera) fov = (fov / zoom).coerceIn(6.0, 100.0)
                        if (manual && size.height > 0) {
                            val k = effectiveFov / size.height
                            manualAz = AstroMath.norm360(manualAz - pan.x * k)
                            manualAlt = (manualAlt + pan.y * k).coerceIn(-89.0, 89.0)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { p ->
                        var best: Hit? = null; var bestD = Float.MAX_VALUE
                        for (h in hits) {
                            val dist = hypot(h.x - p.x, h.y - p.y)
                            if (dist > h.radius) continue
                            val score = dist - h.priority * 14f
                            if (score < bestD) { bestD = score; best = h }
                        }
                        if (best == null) {
                            // proche d'une ligne de constellation ?
                            val v = lastView
                            if (v != null && catalog != null) {
                                val t = FloatArray(2); val t2 = FloatArray(2)
                                var bc: Constellation? = null; var bdist = 36f * density.density
                                for (c in catalog.constellations) for ((a, b) in c.segments) {
                                    if (!v.project(a, t) || !v.project(b, t2)) continue
                                    val d = distToSegment(p.x, p.y, t[0], t[1], t2[0], t2[1])
                                    if (d < bdist) { bdist = d; bc = c }
                                }
                                bc?.let { vm.select(it.asObject()) }
                            }
                        } else vm.select(best.obj)
                    }
                }
        ) {
            frame // lecture : redessine à chaque image
            if (catalog == null) return@Canvas
            val nowMs = System.currentTimeMillis()
            val jd = AstroMath.julianDay(nowMs)
            val (fE, uE) = if (manual) {
                AstroMath.altAzToEnu(manualAlt, manualAz) to AstroMath.altAzToEnu(manualAlt + 90.0, manualAz)
            } else tracker.forward to tracker.up
            val view = buildSkyView(fE, uE, jd, lat, lon, size.width.toFloat(), size.height.toFloat(), effectiveFov)
            lastView = view
            centerAltAz = AstroMath.enuToAltAz(fE)
            drawSky(view, catalog, bodies, vm.layers, paints, hits, vm.target, vm.selected?.id)
        }

        // ---------------- surcouches
        TopBar(vm, Modifier.align(Alignment.TopCenter))

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val t = vm.target
            if (t != null) {
                val v = lastView
                if (v != null) TargetBanner(t, v, centerAltAz, lat, lon) { vm.target = null }
            }
            if (!manual && tracker.available && tracker.accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW) {
                Pill("Boussole imprécise : dessinez des « 8 » avec le téléphone pour la calibrer.", Danger)
            }
            if (cameraDenied) Pill("Autorisation caméra refusée : l'image réelle est désactivée.", Danger)
            centerObj?.let { o -> CenterChip(o, catalog) { vm.select(o) } }
            centerCon?.let { c ->
                if (centerObj?.type != ObjType.CONSTELLATION) AssistChipRow("Constellation : ${c.nameFr}", "voir la fiche") { vm.select(c.asObject()) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                val az = centerAltAz
                Text(
                    "Az ${az.azDeg.roundToInt()}° ${VisibilityCalc.azimuthName(az.azDeg)}  ·  Haut. ${if (az.altDeg >= 0) "+" else ""}${az.altDeg.roundToInt()}°  ·  Champ ${effectiveFov.roundToInt()}°",
                    color = Color(0xCCFFFFFF), fontSize = 12.sp, modifier = Modifier.background(Color(0x88000000), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallBtn(if (manual) "✋ Manuel" else "📡 Capteurs") {
                        if (tracker.available) {
                            if (manual) { // reprend à la visée actuelle
                                manual = false
                            } else {
                                manualAz = centerAltAz.azDeg; manualAlt = centerAltAz.altDeg
                                manual = true
                            }
                        }
                    }
                    SmallBtn(if (vm.layers.camera) "📷 Caméra ✓" else "📷 Caméra") {
                        if (vm.layers.camera) vm.layers = vm.layers.copy(camera = false)
                        else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) vm.layers = vm.layers.copy(camera = true)
                        else camPerm.launch(Manifest.permission.CAMERA)
                    }
                }
            }
        }
        if (catalog == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

        if (vm.searchOpen && catalog != null) SearchDialog(vm, catalog, bodies.map { it.first })
        if (vm.settingsOpen) SettingsDialog(vm)
    }
}

private fun distToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax; val dy = by - ay
    val l2 = dx * dx + dy * dy
    val t = if (l2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
    return hypot(px - (ax + t * dx), py - (ay + t * dy))
}

@Composable
private fun TopBar(vm: SkyViewModel, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f).background(Color(0x88000000), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text("SkyGuide", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text("${f1(vm.place.lat)}°, ${f1(vm.place.lon)}° · ${vm.place.source}", color = Color(0xAAFFFFFF), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SmallBtn("🔍") { vm.searchOpen = true }
        SmallBtn("📋 Liste") { vm.listOpen = true }
        Box {
            SmallBtn("☰") { menu = true }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                @Composable fun row(label: String, v: Boolean, set: (Boolean) -> Unit) = DropdownMenuItem(
                    text = { Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(v, null); Spacer(Modifier.width(6.dp)); Text(label) } },
                    onClick = { set(!v) })
                val l = vm.layers
                row("Lignes des constellations", l.constellationLines) { vm.layers = l.copy(constellationLines = it) }
                row("Noms des constellations", l.constellationNames) { vm.layers = l.copy(constellationNames = it) }
                row("Noms des étoiles", l.starNames) { vm.layers = l.copy(starNames = it) }
                row("Ciel profond (Messier, NGC)", l.deepSky) { vm.layers = l.copy(deepSky = it) }
                row("Soleil, Lune, planètes", l.planets) { vm.layers = l.copy(planets = it) }
                row("Grille hauteur / azimut", l.grid) { vm.layers = l.copy(grid = it) }
                HorizontalDivider()
                DropdownMenuItem(text = { Text("⚙ Réglages & position") }, onClick = { menu = false; vm.settingsOpen = true })
            }
        }
    }
}

@Composable
fun SmallBtn(text: String, onClick: () -> Unit) {
    Text(
        text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xAA1B2A48)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun Pill(text: String, color: Color) {
    Text(text, color = Color.White, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().background(color.copy(alpha = 0.75f), RoundedCornerShape(10.dp)).padding(10.dp))
}

@Composable
private fun CenterChip(o: SkyObject, catalog: Catalog?, onClick: () -> Unit) {
    val con = o.constellation?.let { catalog?.constellationByAbbr?.get(it)?.nameFr }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xDD14213D)).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(10.dp).background(Gold, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(o.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(o.type.fr, o.subtitle.ifBlank { null }, o.mag?.let { "mag ${f1(it)}" }, con).joinToString(" · "),
                color = Color(0xFFB7C2D9), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Text("Infos & photos ›", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AssistChipRow(text: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xBB14213D)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text("$action ›", color = Accent, fontSize = 12.sp)
    }
}

@Composable
private fun TargetBanner(t: SkyObject, view: SkyView, center: AltAz, lat: Double, lon: Double, onClear: () -> Unit) {
    val jd = AstroMath.julianDay(System.currentTimeMillis())
    val aa = AstroMath.altAz(t.vec, jd, lat, lon)
    val dAz = AstroMath.norm180(aa.azDeg - center.azDeg)
    val dAlt = aa.altDeg - center.altDeg
    val ang = view.angleFromCenter(t.vec)
    val text = if (aa.altDeg < 0) "${t.name} est sous l'horizon (${aa.altDeg.roundToInt()}°)"
    else if (ang < 3) "${t.name} au centre ✓"
    else "${t.name} : ${if (dAz >= 0) "→ à droite" else "← à gauche"} ${abs(dAz).roundToInt()}°, ${if (dAlt >= 0) "↑ plus haut" else "↓ plus bas"} ${abs(dAlt).roundToInt()}°"
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xDD5A4300)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("🎯 $text", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text("✕", color = Color.White, modifier = Modifier.clickable(onClick = onClear).padding(6.dp))
    }
}

@Composable
private fun CameraBackground(onFov: (Double) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { cameraVerticalFov(ctx)?.let(onFov) }
    AndroidView(factory = { c ->
        val pv = PreviewView(c).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
        val fut = ProcessCameraProvider.getInstance(c)
        fut.addListener({
            try {
                val provider = fut.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                provider.unbindAll()
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
            } catch (_: Exception) { }
        }, ContextCompat.getMainExecutor(c))
        pv
    }, modifier = Modifier.fillMaxSize())
}

/** Champ de vision (degrés) le long du grand côté du capteur de la caméra arrière principale. */
fun cameraVerticalFov(ctx: Context): Double? = try {
    val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
    id?.let {
        val ch = cm.getCameraCharacteristics(it)
        val sensor = ch.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val focal = ch.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
        if (sensor != null && focal != null) 2 * atan(max(sensor.width, sensor.height) / (2.0 * focal)) * RAD else null
    }
} catch (_: Exception) { null }

// ---------------------------------------------------------------- recherche
@Composable
private fun SearchDialog(vm: SkyViewModel, catalog: Catalog, bodies: List<SkyObject>) {
    var q by remember { mutableStateOf("") }
    val all = remember(catalog, bodies) { bodies + catalog.searchable }
    val results = remember(q, all) {
        val s = q.trim().lowercase()
        if (s.length < 2) all.filter { it.type == ObjType.PLANET || it.type == ObjType.MOON || it.type == ObjType.SUN || (it.shortLabel.length in 2..4 && it.shortLabel.startsWith("M") && (it.mag ?: 9.0) < 4.5) }.take(20)
        else all.filter { o ->
            o.name.lowercase().contains(s) || o.shortLabel.lowercase().contains(s) || o.subtitle.lowercase().contains(s) || o.aliases.any { it.lowercase().replace(" ", "").contains(s.replace(" ", "")) }
        }.sortedBy { (if (it.name.lowercase().startsWith(s)) -10.0 else 0.0) + (it.mag ?: 12.0) }.take(40)
    }
    Dialog(onDismiss = { vm.searchOpen = false }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(16.dp)) {
            Text("Rechercher un objet", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("M31, Orion, Jupiter, Sirius, NGC 7000…") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            LazyColumn {
                items(results, key = { it.id }) { o ->
                    Column(Modifier.fillMaxWidth().clickable { vm.target = o; vm.searchOpen = false }.padding(vertical = 8.dp)) {
                        Text(o.name, fontWeight = FontWeight.SemiBold)
                        Text(listOfNotNull(o.type.fr, o.subtitle.ifBlank { null }, o.mag?.let { "mag ${f1(it)}" }).joinToString(" · "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider(color = Color(0x22FFFFFF))
                }
            }
            Text("Touchez un résultat : une flèche vous guidera jusqu'à lui.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
fun Dialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) { content() }
    }
}

@Composable
private fun SettingsDialog(vm: SkyViewModel) {
    var lat by remember { mutableStateOf(f1(vm.place.lat).replace(',', '.')) }
    var lon by remember { mutableStateOf(f1(vm.place.lon).replace(',', '.')) }
    Dialog(onDismiss = { vm.settingsOpen = false }) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Position d'observation", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("Actuelle : ${vm.place.source}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(lat, { lat = it }, label = { Text("Latitude °") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(lon, { lon = it }, label = { Text("Longitude °") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val a = lat.replace(',', '.').toDoubleOrNull(); val b = lon.replace(',', '.').toDoubleOrNull()
                    if (a != null && b != null && a in -90.0..90.0 && b in -180.0..180.0) { vm.setManualPlace(a, b); vm.settingsOpen = false }
                }) { Text("Utiliser cette position") }
                OutlinedButton(onClick = { vm.useGps(); vm.settingsOpen = false }) { Text("GPS") }
            }
            HorizontalDivider()
            Text("Sources & licences", fontWeight = FontWeight.Bold)
            Text(
                "Catalogues : Hipparcos / Yale (étoiles), OpenNGC (CC-BY-SA 4.0, ciel profond), via d3-celestial (BSD-3). " +
                    "Textes : Wikipédia (CC-BY-SA). Photos : NASA Image and Video Library et Wikimedia Commons — chaque photo indique son crédit et sa page source. " +
                    "Éphémérides : éléments képlériens de basse précision (≈ 1′ pour les planètes).",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = { vm.settingsOpen = false }, modifier = Modifier.align(Alignment.End)) { Text("Fermer") }
        }
    }
}
