package com.lookup.skyguide.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import com.lookup.skyguide.Layers
import com.lookup.skyguide.astro.*
import com.lookup.skyguide.data.*
import kotlin.math.*

/** Caméra virtuelle exprimée dans le repère J2000. */
class SkyView(
    val fwd: Vec3, val up: Vec3, val right: Vec3,
    /** Direction du zénith local en J2000 (pour savoir si un objet est sous l'horizon). */
    val zenith: Vec3,
    val enuToJ2000: Mat3,
    val width: Float, val height: Float, val fovYDeg: Double
) {
    val focal = (height / 2.0) / tan(fovYDeg * DEG / 2.0)
    val cx = width / 2f
    val cy = height / 2f

    /** Projette un vecteur J2000 ; renvoie false s'il est derrière la caméra. */
    fun project(x: Double, y: Double, z: Double, out: FloatArray): Boolean {
        val d = x * fwd.x + y * fwd.y + z * fwd.z
        if (d <= 0.03) return false
        val px = x * right.x + y * right.y + z * right.z
        val py = x * up.x + y * up.y + z * up.z
        out[0] = (cx + focal * px / d).toFloat()
        out[1] = (cy - focal * py / d).toFloat()
        return true
    }

    fun project(v: Vec3, out: FloatArray) = project(v.x, v.y, v.z, out)

    fun inScreen(x: Float, y: Float, margin: Float = 40f) = x > -margin && x < width + margin && y > -margin && y < height + margin

    /** Distance angulaire entre l'axe de visée et un objet (degrés). */
    fun angleFromCenter(v: Vec3) = fwd.angleTo(v)
}

/**
 * Construit la caméra virtuelle à partir de la direction visée (forward) et du haut de l'écran (up),
 * exprimés dans le repère local (Est, Nord vrai, Zénith).
 */
fun buildSkyView(
    fwdEnu: Vec3, upEnu: Vec3, jd: Double, lat: Double, lon: Double,
    width: Float, height: Float, fovYDeg: Double
): SkyView {
    val enuToJ = AstroMath.j2000ToEnu(jd, lat, lon).transpose()
    val fJ = (enuToJ * fwdEnu).unit()
    val uJ0 = enuToJ * upEnu
    val rJ = (fJ cross uJ0).unit()
    val uJ = (rJ cross fJ).unit()
    val zen = enuToJ * Vec3(0.0, 0.0, 1.0)
    return SkyView(fJ, uJ, rJ, zen, enuToJ, width, height, fovYDeg)
}

class Hit(val x: Float, val y: Float, val obj: SkyObject, val radius: Float, val priority: Int)

class SkyPaints(density: Float, scaledDensity: Float) {
    val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f * scaledDensity; color = 0xFFD7E3FF.toInt(); typeface = Typeface.DEFAULT }
    val dso = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f * scaledDensity; color = 0xFFFFD27F.toInt() }
    val con = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f * scaledDensity; color = 0xAA9CC3FF.toInt(); typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC); textAlign = Paint.Align.CENTER }
    val planet = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f * scaledDensity; color = 0xFFFFFFFF.toInt(); typeface = Typeface.DEFAULT_BOLD }
    val cardinal = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 18f * scaledDensity; color = 0xFFFF8A65.toInt(); typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f * scaledDensity; color = 0x886E85A8.toInt(); textAlign = Paint.Align.CENTER }
    val hud = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f * scaledDensity; color = 0xFFFFD54F.toInt(); typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    val d = density
}

fun bvColor(bv: Float): Color {
    // interpolation sur quelques points (indice B-V -> couleur approchée du corps noir)
    val stops = listOf(
        -0.3f to intArrayOf(155, 176, 255), 0.0f to intArrayOf(190, 205, 255), 0.3f to intArrayOf(235, 238, 255),
        0.6f to intArrayOf(255, 244, 232), 0.9f to intArrayOf(255, 224, 180), 1.4f to intArrayOf(255, 190, 130), 2.0f to intArrayOf(255, 150, 100)
    )
    val b = bv.coerceIn(stops.first().first, stops.last().first)
    for (i in 0 until stops.size - 1) {
        val (b0, c0) = stops[i]; val (b1, c1) = stops[i + 1]
        if (b <= b1) {
            val t = (b - b0) / (b1 - b0)
            return Color((c0[0] + (c1[0] - c0[0]) * t) / 255f, (c0[1] + (c1[1] - c0[1]) * t) / 255f, (c0[2] + (c1[2] - c0[2]) * t) / 255f)
        }
    }
    return Color.White
}

private fun dsoColor(t: ObjType) = when (t) {
    ObjType.GALAXY -> Color(0xFFFFB74D)
    ObjType.OPEN_CLUSTER -> Color(0xFFFFF176)
    ObjType.GLOBULAR_CLUSTER -> Color(0xFFFFCC80)
    ObjType.PLANETARY_NEBULA -> Color(0xFF4DD0E1)
    ObjType.EMISSION_NEBULA, ObjType.NEBULA, ObjType.SUPERNOVA_REMNANT -> Color(0xFFF06292)
    ObjType.REFLECTION_NEBULA -> Color(0xFF81D4FA)
    ObjType.DARK_NEBULA -> Color(0xFF9E9E9E)
    ObjType.BLACK_HOLE -> Color(0xFFB388FF)
    else -> Color.White
}

/** Réglages dérivés du champ de vision. */
fun starLimit(fov: Double) = (5.0 + 1.2 * log2(60.0 / fov)).coerceIn(4.2, 6.1)
fun dsoLimit(fov: Double) = (6.5 + 2.0 * log2(60.0 / fov)).coerceIn(5.5, 12.5)

fun DrawScope.drawSky(
    view: SkyView, catalog: Catalog, bodies: List<Pair<SkyObject, BodyState>>, layers: Layers,
    paints: SkyPaints, hits: MutableList<Hit>, target: SkyObject?, selectedId: String?
) {
    hits.clear()
    val tmp = FloatArray(2)
    val tmp2 = FloatArray(2)
    val d = density
    val fov = view.fovYDeg
    val zen = view.zenith

    // ---- grille hauteur/azimut + horizon
    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        val m = view.enuToJ2000
        fun proj(alt: Double, az: Double, o: FloatArray): Boolean {
            val v = m * AstroMath.altAzToEnu(alt, az)
            return view.project(v, o)
        }
        if (layers.grid) {
            for (alt in listOf(-30, 30, 60)) {
                var prevOk = false
                for (az in 0..360 step 3) {
                    val ok = proj(alt.toDouble(), az.toDouble(), tmp)
                    if (ok && prevOk) drawLine(Color(0x336E85A8), Offset(tmp2[0], tmp2[1]), Offset(tmp[0], tmp[1]), 1f)
                    tmp2[0] = tmp[0]; tmp2[1] = tmp[1]; prevOk = ok
                }
            }
            for (az in 0 until 360 step 30) {
                var prevOk = false
                for (alt in -80..90 step 4) {
                    val ok = proj(alt.toDouble(), az.toDouble(), tmp)
                    if (ok && prevOk) drawLine(Color(0x336E85A8), Offset(tmp2[0], tmp2[1]), Offset(tmp[0], tmp[1]), 1f)
                    tmp2[0] = tmp[0]; tmp2[1] = tmp[1]; prevOk = ok
                }
            }
        }
        // horizon
        var prevOk = false
        for (az in 0..360 step 2) {
            val ok = proj(0.0, az.toDouble(), tmp)
            if (ok && prevOk) drawLine(Color(0xAAFF8A65), Offset(tmp2[0], tmp2[1]), Offset(tmp[0], tmp[1]), 2.5f * d)
            tmp2[0] = tmp[0]; tmp2[1] = tmp[1]; prevOk = ok
        }
        val names = listOf(0 to "N", 45 to "NE", 90 to "E", 135 to "SE", 180 to "S", 225 to "SO", 270 to "O", 315 to "NO")
        for ((az, n) in names) if (proj(0.0, az.toDouble(), tmp) && view.inScreen(tmp[0], tmp[1], 0f))
            nc.drawText(n, tmp[0], tmp[1] - 8 * d, paints.cardinal)
        if (proj(90.0, 0.0, tmp) && view.inScreen(tmp[0], tmp[1], 0f)) nc.drawText("Zénith", tmp[0], tmp[1], paints.grid)
    }

    // ---- constellations
    if (layers.constellationLines) {
        val col = Color(0x667FA6E6)
        for (c in catalog.constellations) {
            for ((a, b) in c.segments) {
                val okA = view.project(a, tmp)
                val okB = view.project(b, tmp2)
                if (okA && okB) drawLine(col, Offset(tmp[0], tmp[1]), Offset(tmp2[0], tmp2[1]), 1.3f * d)
            }
        }
    }

    // ---- étoiles
    val limit = starLimit(fov)
    for (i in 0 until catalog.starCount) {
        val mag = catalog.starMag[i]
        if (mag > limit) break // trié par magnitude croissante
        if (!view.project(catalog.starX[i].toDouble(), catalog.starY[i].toDouble(), catalog.starZ[i].toDouble(), tmp)) continue
        if (!view.inScreen(tmp[0], tmp[1])) continue
        val r = (((limit - mag) * 0.62 + 0.8).toFloat()).coerceIn(0.8f, 8f) * d * 0.85f
        val c = bvColor(catalog.starBv[i])
        val below = catalog.starX[i] * zen.x + catalog.starY[i] * zen.y + catalog.starZ[i] * zen.z < 0
        val a = if (below) 0.35f else 1f
        if (mag < 1.8f) drawCircle(c.copy(alpha = 0.18f * a), r * 2.6f, Offset(tmp[0], tmp[1]))
        drawCircle(c.copy(alpha = a), r, Offset(tmp[0], tmp[1]))
    }
    // noms d'étoiles + objets sélectionnables
    val starNameLimit = if (fov < 40) 3.8 else if (fov < 70) 2.6 else 1.8
    for (o in catalog.selectableStars) {
        val mag = o.mag ?: 9.0
        if (mag > limit) continue
        if (!view.project(o.vec, tmp) || !view.inScreen(tmp[0], tmp[1])) continue
        hits += Hit(tmp[0], tmp[1], o, 26f * d, if (mag < 1.5) 3 else 1)
        if (layers.starNames && mag < starNameLimit && !o.name.startsWith("HIP") && o.name.length > 1)
            drawIntoCanvas { it.nativeCanvas.drawText(o.name, tmp[0] + 8 * d, tmp[1] - 6 * d, paints.label) }
    }

    // ---- ciel profond
    if (layers.deepSky) {
        val dl = dsoLimit(fov)
        for (o in catalog.dsos) {
            val mag = o.mag ?: 99.0
            val messier = o.shortLabel.length > 1 && o.shortLabel[0] == 'M' && o.shortLabel.drop(1).all { it.isDigit() }
            if (mag > dl && !(messier && fov < 90) && !(o.type == ObjType.BLACK_HOLE && fov < 100)) continue
            if (!view.project(o.vec, tmp) || !view.inScreen(tmp[0], tmp[1], 60f)) continue
            val sizePx = (view.focal * tan(o.majorArcmin / 60.0 * DEG)).toFloat()
            val r = max(sizePx / 2f, 6f * d).coerceAtMost(120f * d)
            val col = dsoColor(o.type)
            val c = Offset(tmp[0], tmp[1])
            val below = o.vec.dot(zen) < 0
            val colr = if (below) col.copy(alpha = 0.4f) else col
            val sw = 1.6f * d
            when (o.type) {
                ObjType.GALAXY -> {
                    val minorR = max(r * (o.minorArcmin / max(o.majorArcmin, 0.1)).toFloat().coerceIn(0.3f, 1f), 3.5f * d)
                    drawOval(colr, Offset(c.x - r, c.y - minorR), Size(2 * r, 2 * minorR), style = Stroke(sw))
                }
                ObjType.OPEN_CLUSTER -> drawCircle(colr, r, c, style = Stroke(sw, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * d, 4f * d))))
                ObjType.GLOBULAR_CLUSTER -> {
                    drawCircle(colr, r, c, style = Stroke(sw))
                    drawLine(colr, Offset(c.x - r, c.y), Offset(c.x + r, c.y), sw); drawLine(colr, Offset(c.x, c.y - r), Offset(c.x, c.y + r), sw)
                }
                ObjType.BLACK_HOLE -> {
                    val br = 7f * d
                    drawCircle(Color(0xFF000000), br, c)
                    drawCircle(colr, br, c, style = Stroke(sw * 1.4f))
                    drawCircle(colr.copy(alpha = colr.alpha * 0.5f), br * 1.7f, c, style = Stroke(sw * 0.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * d, 3f * d))))
                }
                ObjType.PLANETARY_NEBULA -> {
                    drawCircle(colr, r * 0.7f, c, style = Stroke(sw))
                    for (a in 0 until 4) { val ang = a * PI / 2; drawLine(colr, Offset(c.x + (r * 0.7f * cos(ang)).toFloat(), c.y + (r * 0.7f * sin(ang)).toFloat()), Offset(c.x + (r * 1.3f * cos(ang)).toFloat(), c.y + (r * 1.3f * sin(ang)).toFloat()), sw) }
                }
                else -> drawRect(colr, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(sw, pathEffect = if (o.type == ObjType.DARK_NEBULA) PathEffect.dashPathEffect(floatArrayOf(3f * d, 3f * d)) else null))
            }
            val showLabel = fov < 55 || mag < 6.0 || messier && fov < 90 || o.type == ObjType.BLACK_HOLE
            if (showLabel) drawIntoCanvas { it.nativeCanvas.drawText(o.shortLabel, c.x + r + 4 * d, c.y + 4 * d, paints.dso) }
            hits += Hit(c.x, c.y, o, max(r, 18f * d) + 8f * d, 4)
        }
    }

    // ---- Soleil, Lune, planètes
    if (layers.planets) {
        for ((o, st) in bodies) {
            if (!view.project(o.vec, tmp) || !view.inScreen(tmp[0], tmp[1], 60f)) continue
            val c = Offset(tmp[0], tmp[1])
            val body = o.body!!
            val physR = (view.focal * tan(o.majorArcmin / 60.0 * DEG / 2)).toFloat()
            val r = when (body) {
                Body.SUN, Body.MOON -> max(physR, 11f * d)
                else -> (6.5f - (st.magnitude.toFloat() * 0.55f)).coerceIn(4f, 11f) * d
            }
            val col = Color(body.color)
            val below = o.vec.dot(zen) < 0
            val a = if (below) 0.45f else 1f
            drawCircle(col.copy(alpha = 0.22f * a), r * 2.2f, c)
            drawCircle(col.copy(alpha = a), r, c)
            if (body == Body.MOON && st.illumination < 0.98f) {
                // ombre grossière : fraction non éclairée
                drawCircle(Color(0xCC0B1020), r * (1f - st.illumination.toFloat()).coerceIn(0f, 0.9f), Offset(c.x - r * 0.45f, c.y))
            }
            drawIntoCanvas { it.nativeCanvas.drawText(o.name, c.x + r + 5 * d, c.y + 5 * d, paints.planet) }
            hits += Hit(c.x, c.y, o, max(r, 18f * d) + 12f * d, 6)
        }
    }

    // ---- noms de constellations
    if (layers.constellationNames) {
        for (c in catalog.constellations) {
            if (!view.project(c.center, tmp) || !view.inScreen(tmp[0], tmp[1], 0f)) continue
            drawIntoCanvas { it.nativeCanvas.drawText(c.nameFr.uppercase(), tmp[0], tmp[1], paints.con) }
            hits += Hit(tmp[0], tmp[1], c.asObject(), 40f * d, 0)
        }
    }

    // ---- cible / sélection
    if (target != null) drawTarget(view, target, paints, tmp)
    selectedId?.let { id ->
        hits.firstOrNull { it.obj.id == id }?.let { drawCircle(Color.White, 20f * d, Offset(it.x, it.y), style = Stroke(2f * d)) }
    }

    // ---- réticule central
    val rr = 22f * d
    val c = Offset(view.cx, view.cy)
    drawCircle(Color(0x88FFFFFF), rr, c, style = Stroke(1.5f * d))
    for (k in 0 until 4) rotate(k * 90f, c) { drawLine(Color(0x88FFFFFF), Offset(c.x + rr, c.y), Offset(c.x + rr + 9 * d, c.y), 1.5f * d) }
}

private fun DrawScope.drawTarget(view: SkyView, target: SkyObject, paints: SkyPaints, tmp: FloatArray) {
    val d = density
    val v = target.vec
    val on = view.project(v, tmp) && view.inScreen(tmp[0], tmp[1], 0f)
    if (on) {
        drawCircle(Color(0xFFFFD54F), 30f * d, Offset(tmp[0], tmp[1]), style = Stroke(2.5f * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f * d, 6f * d))))
        return
    }
    val x = v.x * view.right.x + v.y * view.right.y + v.z * view.right.z
    val y = v.x * view.up.x + v.y * view.up.y + v.z * view.up.z
    val ang = atan2(-y, x).toFloat() // écran : y vers le bas
    val margin = 44f * d
    val cx = view.cx; val cy = view.cy
    val dx = cos(ang); val dy = sin(ang)
    val tx = if (abs(dx) < 1e-4) Float.MAX_VALUE else ((if (dx > 0) view.width - margin else margin) - cx) / dx
    val ty = if (abs(dy) < 1e-4) Float.MAX_VALUE else ((if (dy > 0) view.height - margin * 2.4f else margin * 2.4f) - cy) / dy
    val t = min(tx, ty)
    val px = cx + dx * t; val py = cy + dy * t
    rotate(Math.toDegrees(ang.toDouble()).toFloat(), Offset(px, py)) {
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(px + 22f * d, py); lineTo(px - 12f * d, py - 16f * d); lineTo(px - 4f * d, py); lineTo(px - 12f * d, py + 16f * d); close()
        }
        drawPath(p, Color(0xFFFFD54F))
    }
    drawIntoCanvas { it.nativeCanvas.drawText(target.name, px, py + 36f * d, paints.hud) }
}
