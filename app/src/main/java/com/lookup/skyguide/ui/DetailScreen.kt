package com.lookup.skyguide.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog as PlatformDialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import com.lookup.skyguide.DetailState
import com.lookup.skyguide.SkyViewModel
import com.lookup.skyguide.advice.*
import com.lookup.skyguide.astro.*
import com.lookup.skyguide.data.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

private fun fr1(v: Double) = String.format(Locale.FRANCE, "%.1f", v)

fun raText(raDeg: Double): String {
    val h = raDeg / 15.0
    val hh = floor(h).toInt(); val mm = floor((h - hh) * 60).toInt(); val ss = ((h - hh) * 60 - mm) * 60
    return String.format(Locale.FRANCE, "%dh %02dm %04.1fs", hh, mm, ss)
}

fun decText(dec: Double): String {
    val s = if (dec < 0) "−" else "+"
    val a = abs(dec)
    val d = floor(a).toInt(); val m = floor((a - d) * 60).toInt(); val sec = (((a - d) * 60 - m) * 60).roundToInt()
    return "$s$d° ${m}′ ${sec}″"
}

@Composable
fun DetailScreen(vm: SkyViewModel, obj: SkyObject, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val ctx = LocalContext.current
    val loader = remember { ImageLoader.Builder(ctx).okHttpClient(vm.remote.client).crossfade(true).build() }
    var tab by remember(obj.id) { mutableIntStateOf(0) }
    val state = vm.detail
    val details = (state as? DetailState.Ready)?.details
    var viewerStart by remember { mutableStateOf<Int?>(null) }

    Surface(Modifier.fillMaxSize(), color = Night) {
        Column(Modifier.fillMaxSize()) {
            Header(obj, details?.photos?.firstOrNull(), loader, onClose, vm)
            val photoCount = details?.photos?.size
            TabRow(selectedTabIndex = tab, containerColor = NightCard, contentColor = Accent) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Infos") })
                Tab(tab == 1, { tab = 1 }, text = { Text(if (photoCount != null && photoCount > 0) "Photos ($photoCount)" else "Photos") })
                Tab(tab == 2, { tab = 2 }, text = { Text("Astrophoto") })
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    0 -> InfoTab(vm, obj, details, state is DetailState.Loading)
                    1 -> PhotosTab(vm, details, state is DetailState.Loading, loader) { viewerStart = it }
                    else -> AstroTab(vm, obj)
                }
            }
        }
        viewerStart?.let { start ->
            details?.photos?.let { PhotoViewer(it, start, loader) { viewerStart = null } }
        }
    }
}

@Composable
private fun Header(obj: SkyObject, hero: Photo?, loader: ImageLoader, onClose: () -> Unit, vm: SkyViewModel) {
    Box(Modifier.fillMaxWidth().height(190.dp).background(Brush.verticalGradient(listOf(Color(0xFF1B2A48), Night)))) {
        if (hero != null) {
            AsyncImage(hero.thumbUrl, null, imageLoader = loader, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x55000000), Color(0xEE070B16)))))
        }
        Text("←", color = Color.White, fontSize = 26.sp, modifier = Modifier.statusBarsPadding().padding(8.dp).clickable(onClick = onClose).padding(8.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(obj.type.fr.uppercase(), color = Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(obj.name, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (obj.subtitle.isNotBlank()) Text(obj.subtitle, color = Color(0xFFD0D8EA), fontSize = 14.sp)
        }
        Text(
            "🎯 Guider", color = Color.White, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xAA1B2A48))
                .clickable { vm.target = obj; onClose() }.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun SectionTitle(t: String) = Text(t, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Accent, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f), fontSize = 14.sp)
        Text(value, modifier = Modifier.weight(0.58f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
    HorizontalDivider(color = Color(0x14FFFFFF))
}

@Composable
private fun InfoTab(vm: SkyViewModel, obj: SkyObject, details: ObjectDetails?, loading: Boolean) {
    val uri = LocalUriHandler.current
    val catalog = vm.catalog
    val plan = vm.plan
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        SectionTitle("Description")
        when {
            loading -> Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Chargement depuis Wikipédia…") }
            details?.summary != null -> {
                val s = details.summary
                s.description?.let { Text(it.replaceFirstChar { c -> c.uppercase() }, color = Gold, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp)) }
                Text(s.extract, fontSize = 15.sp, lineHeight = 22.sp)
                TextButton(onClick = { uri.openUri(s.pageUrl) }) { Text("Lire l'article complet sur Wikipédia ›") }
            }
            details?.networkError == true -> {
                Text("Impossible de joindre Wikipédia (connexion absente ou service saturé). Les informations calculées ci-dessous restent disponibles hors-ligne.", color = Danger)
                Button(onClick = { vm.retry() }, modifier = Modifier.padding(top = 8.dp)) { Text("Réessayer") }
            }
            else -> Text("Aucun article trouvé pour cet objet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SectionTitle("Caractéristiques")
        Fact("Type", obj.type.fr)
        obj.constellation?.let { c -> catalog?.constellationByAbbr?.get(c)?.let { Fact("Constellation", it.nameFr) } }
        obj.mag?.let { Fact("Magnitude apparente", fr1(it)) }
        if (obj.majorArcmin > 0) Fact("Taille apparente", AstroPhotoAdvisor.sizeText(obj.majorArcmin) + if (obj.minorArcmin > 0 && abs(obj.minorArcmin - obj.majorArcmin) > 0.1) " × " + AstroPhotoAdvisor.sizeText(obj.minorArcmin) else "")
        Fact("Ascension droite", raText(obj.raDeg))
        Fact("Déclinaison", decText(obj.decDeg))
        obj.facts.forEach { (k, v) -> Fact(k, v) }
        if (obj.aliases.size > 1) Fact("Autres désignations", obj.aliases.distinct().joinToString(", "))
        plan?.visibility?.let { v ->
            SectionTitle("Dans votre ciel maintenant")
            Fact("Hauteur / azimut", "${v.altNow.roundToInt()}° · ${v.azNow.roundToInt()}° (${VisibilityCalc.azimuthName(v.azNow)})")
            Fact("Lever", if (v.circumpolar) "circumpolaire" else if (v.neverRises) "jamais" else VisibilityCalc.formatTime(v.riseMillis))
            Fact("Culmination", "${VisibilityCalc.formatTime(v.transitMillis)} (${v.maxAltitudeToday.roundToInt()}°)")
            Fact("Coucher", if (v.circumpolar) "circumpolaire" else if (v.neverRises) "jamais" else VisibilityCalc.formatTime(v.setMillis))
            Fact("Lune", "${v.moonPhaseName}, ${(v.moonIllumination * 100).roundToInt()} % — à ${v.moonSeparationDeg.roundToInt()}° de l'objet")
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PhotosTab(vm: SkyViewModel, details: ObjectDetails?, loading: Boolean, loader: ImageLoader, onOpen: (Int) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        when {
            loading -> Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Recherche de photos (NASA, Wikimedia)…") }
            details == null || details.photos.isEmpty() -> {
                Text(if (details?.networkError == true) "Pas de connexion : impossible de récupérer les photos." else "Aucune photo trouvée pour cet objet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                if (details?.networkError == true) Button(onClick = { vm.retry() }, modifier = Modifier.padding(8.dp)) { Text("Réessayer") }
            }
            else -> {
                Text("Touchez une photo pour l'agrandir. Les crédits et licences sont indiqués sur chaque image.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp))
                details.photos.chunked(2).forEachIndexed { row, pair ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEachIndexed { i, p ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(NightCard).clickable { onOpen(row * 2 + i) }) {
                                AsyncImage(p.thumbUrl, p.title, imageLoader = loader, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(150.dp).background(Color(0xFF0B1020)))
                                Column(Modifier.padding(8.dp)) {
                                    Text(p.title, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                    Text(p.source, fontSize = 10.sp, color = Accent)
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoViewer(photos: List<Photo>, start: Int, loader: ImageLoader, onClose: () -> Unit) {
    val uri = LocalUriHandler.current
    PlatformDialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pager = rememberPagerState(start) { photos.size }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                val p = photos[page]
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        SubcomposeAsyncImage(
                            model = p.fullUrl, contentDescription = p.title, imageLoader = loader, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                            loading = {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    AsyncImage(p.thumbUrl, null, imageLoader = loader, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                                    CircularProgressIndicator()
                                }
                            },
                            error = { AsyncImage(p.thumbUrl, null, imageLoader = loader, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                        )
                    }
                    Column(Modifier.fillMaxWidth().background(Color(0xEE000000)).navigationBarsPadding().padding(14.dp)) {
                        Text(p.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text("${p.source} · ${p.credit}", color = Color(0xFFB7C2D9), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            p.pageUrl?.let { TextButton(onClick = { uri.openUri(it) }) { Text("Page source ›") } }
                            Text("${page + 1} / ${photos.size}", color = Color.Gray, fontSize = 12.sp)
                        }
                    }
                }
            }
            Text("✕", color = Color.White, fontSize = 22.sp, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp).clip(RoundedCornerShape(20.dp)).background(Color(0x99000000)).clickable(onClick = onClose).padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
}

// ---------------------------------------------------------------- astrophoto
@Composable
private fun AstroTab(vm: SkyViewModel, obj: SkyObject) {
    val plan = vm.plan
    if (plan == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    var selected by remember(obj.id) { mutableStateOf<Gear?>(null) }
    val best = plan.gear.firstOrNull { it.suitability == Suitability.EXCELLENT } ?: plan.gear.first()
    val current = plan.gear.firstOrNull { it.gear == (selected ?: best.gear) } ?: best

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        plan.warnings.forEach { w ->
            Text(w, color = Color.White, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().background(Color(0x99B3261E), RoundedCornerShape(10.dp)).padding(10.dp))
        }
        SectionTitle("Conditions d'observation")
        plan.summary.forEach { Text("•  $it", fontSize = 14.sp, lineHeight = 20.sp) }

        SectionTitle("Choisissez votre matériel")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            plan.gear.forEach { g ->
                FilterChip(
                    selected = g.gear == current.gear, onClick = { selected = g.gear },
                    label = { Text(g.gear.title) },
                    leadingIcon = { Box(Modifier.size(8.dp).background(suitColor(g.suitability), RoundedCornerShape(4.dp))) }
                )
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = NightCard), border = BorderStroke(1.dp, suitColor(current.suitability).copy(alpha = 0.6f))) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(current.gear.title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(current.gear.subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(current.suitability.fr, color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.background(suitColor(current.suitability), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
                }
                Text(current.headline, fontSize = 14.sp, lineHeight = 20.sp)
                HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(vertical = 4.dp))
                current.settings.forEach { s ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(s.label, fontSize = 13.sp, color = Gold, modifier = Modifier.weight(0.38f))
                        Text(s.value, fontSize = 13.sp, modifier = Modifier.weight(0.62f))
                    }
                }
                if (current.tips.isNotEmpty()) {
                    HorizontalDivider(color = Color(0x22FFFFFF), modifier = Modifier.padding(vertical = 4.dp))
                    Text("Conseils", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    current.tips.forEach { Text("•  $it", fontSize = 13.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        Text(
            "Ces valeurs sont des estimations indicatives (règle NPF, échantillonnage, brillance surfacique) calculées pour votre position et l'heure actuelle ; ajustez-les à votre matériel et à la qualité du ciel.",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)
        )
        Spacer(Modifier.height(24.dp))
    }
}

private fun suitColor(s: Suitability) = when (s) {
    Suitability.EXCELLENT -> Good
    Suitability.GOOD -> Color(0xFF9BD65B)
    Suitability.POSSIBLE -> Gold
    Suitability.POOR -> Color(0xFFFF9F43)
    Suitability.NO -> Danger
}
