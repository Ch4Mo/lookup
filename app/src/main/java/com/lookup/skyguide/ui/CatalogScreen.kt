package com.lookup.skyguide.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lookup.skyguide.SkyViewModel
import com.lookup.skyguide.astro.AstroMath
import com.lookup.skyguide.astro.Body
import com.lookup.skyguide.astro.SolarSystem
import com.lookup.skyguide.data.*
import java.util.Locale

private val TYPE_ORDER = listOf(
    ObjType.SUN, ObjType.MOON, ObjType.PLANET, ObjType.CONSTELLATION, ObjType.STAR, ObjType.GALAXY,
    ObjType.OPEN_CLUSTER, ObjType.GLOBULAR_CLUSTER, ObjType.PLANETARY_NEBULA, ObjType.EMISSION_NEBULA,
    ObjType.REFLECTION_NEBULA, ObjType.NEBULA, ObjType.DARK_NEBULA, ObjType.SUPERNOVA_REMNANT, ObjType.BLACK_HOLE
)

private sealed interface Row {
    data class Header(val type: ObjType, val count: Int, val open: Boolean) : Row
    data class Item(val obj: SkyObject) : Row
}

/** Liste de tous les objets du catalogue, regroupés par type (sections repliables, filtre texte). */
@Composable
fun CatalogScreen(vm: SkyViewModel, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val catalog = vm.catalog
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(setOf(ObjType.SUN, ObjType.MOON, ObjType.PLANET)) }

    val groups: Map<ObjType, List<SkyObject>> = remember(catalog) {
        if (catalog == null) emptyMap() else {
            val jd = AstroMath.julianDay(System.currentTimeMillis())
            val bodies = Body.entries.map { b -> val st = SolarSystem.state(b, jd); solarSystemObject(st, st.dirJ2000) }
            (bodies + catalog.constellations.map { it.asObject() } + catalog.selectableStars + catalog.dsos)
                .groupBy { it.type }
                .mapValues { (_, l) -> l.sortedWith(compareBy({ it.mag ?: 99.0 }, { it.name })) }
        }
    }
    val q = query.trim().lowercase()
    val rows = remember(groups, q, expanded) {
        buildList {
            for (t in TYPE_ORDER) {
                val all = groups[t] ?: continue
                val list = if (q.isEmpty()) all else all.filter { o ->
                    o.name.lowercase().contains(q) || o.subtitle.lowercase().contains(q) || o.shortLabel.lowercase().contains(q) ||
                        o.aliases.any { it.lowercase().contains(q) }
                }
                if (list.isEmpty()) continue
                val open = q.isNotEmpty() || t in expanded
                add(Row.Header(t, list.size, open))
                if (open) list.forEach { add(Row.Item(it)) }
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = Night) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("←", fontSize = 26.sp, modifier = Modifier.clickable(onClick = onClose).padding(12.dp))
                Column {
                    Text("Tous les objets", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text("${groups.values.sumOf { it.size }} objets · touchez pour la fiche", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedTextField(
                query, { query = it }, singleLine = true, placeholder = { Text("Filtrer : M31, Orion, nébuleuse…") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            )
            if (catalog == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(rows, key = { r -> when (r) { is Row.Header -> "h:${r.type}"; is Row.Item -> r.obj.id } }) { r ->
                    when (r) {
                        is Row.Header -> Row(
                            Modifier.fillMaxWidth().background(NightCard2).clickable {
                                expanded = if (r.type in expanded) expanded - r.type else expanded + r.type
                            }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(plural(r.type), fontWeight = FontWeight.Bold, color = Gold, modifier = Modifier.weight(1f))
                            Text("${r.count}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(if (r.open) "  ▾" else "  ▸", color = Accent)
                        }
                        is Row.Item -> Column(Modifier.fillMaxWidth().clickable { vm.select(r.obj) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(r.obj.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(r.obj.subtitle.ifBlank { null }, r.obj.mag?.let { String.format(Locale.FRANCE, "mag %.1f", it) }).joinToString(" · "),
                                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun plural(t: ObjType) = when (t) {
    ObjType.SUN -> "Soleil"
    ObjType.MOON -> "Lune"
    ObjType.PLANET -> "Planètes"
    ObjType.CONSTELLATION -> "Constellations"
    ObjType.STAR -> "Étoiles (nommées ou mag ≤ 4)"
    ObjType.GALAXY -> "Galaxies"
    ObjType.OPEN_CLUSTER -> "Amas ouverts"
    ObjType.GLOBULAR_CLUSTER -> "Amas globulaires"
    ObjType.PLANETARY_NEBULA -> "Nébuleuses planétaires"
    ObjType.EMISSION_NEBULA -> "Nébuleuses en émission"
    ObjType.REFLECTION_NEBULA -> "Nébuleuses par réflexion"
    ObjType.NEBULA -> "Nébuleuses"
    ObjType.DARK_NEBULA -> "Nébuleuses obscures"
    ObjType.SUPERNOVA_REMNANT -> "Rémanents de supernova"
    ObjType.BLACK_HOLE -> "Trous noirs connus"
}
