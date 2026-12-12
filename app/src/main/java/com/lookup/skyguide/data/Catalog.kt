package com.lookup.skyguide.data

import android.content.Context
import com.lookup.skyguide.astro.AstroMath
import com.lookup.skyguide.astro.Body
import com.lookup.skyguide.astro.Vec3
import kotlin.math.max

/** Catalogue en mémoire (étoiles ≤ mag 6, ~1300 objets du ciel profond, 89 constellations). */
class Catalog(
    val starX: FloatArray, val starY: FloatArray, val starZ: FloatArray,
    val starMag: FloatArray, val starBv: FloatArray,
    /** Étoiles nommées ou brillantes que l'on peut sélectionner. */
    val selectableStars: List<SkyObject>,
    val starObjectIndex: IntArray,
    val dsos: List<SkyObject>,
    val constellations: List<Constellation>
) {
    val starCount get() = starX.size
    val constellationByAbbr: Map<String, Constellation> = constellations.associateBy { it.abbr }

    /** Tous les objets recherchables par nom (hors corps du système solaire). */
    val searchable: List<SkyObject> by lazy {
        selectableStars.filter { it.name.isNotBlank() && !it.name.startsWith("HIP") } + dsos.filter { it.mag != null || it.name != it.id } +
            constellations.map { it.asObject() }
    }

    companion object {
        private val GREEK = mapOf(
            "α" to "Alpha", "β" to "Beta", "γ" to "Gamma", "δ" to "Delta", "ε" to "Epsilon", "ζ" to "Zeta",
            "η" to "Eta", "θ" to "Theta", "ι" to "Iota", "κ" to "Kappa", "λ" to "Lambda", "μ" to "Mu",
            "ν" to "Nu", "ξ" to "Xi", "ο" to "Omicron", "π" to "Pi", "ρ" to "Rho", "σ" to "Sigma",
            "τ" to "Tau", "υ" to "Upsilon", "φ" to "Phi", "χ" to "Chi", "ψ" to "Psi", "ω" to "Omega"
        )

        fun load(ctx: Context): Catalog = load { ctx.assets.open(it) }

        fun load(open: (String) -> java.io.InputStream): Catalog {
            // --- constellations
            val conLines = open("constellations.csv").bufferedReader().readLines().drop(1)
            data class ConRaw(val abbr: String, val fr: String, val la: String, val gen: String, val ra: Double, val dec: Double)
            val conRaw = conLines.filter { it.isNotBlank() }.map {
                val p = it.split(",")
                ConRaw(p[0], p[1], p[2], p[3], p[4].toDouble(), p[5].toDouble())
            }
            val segMap = HashMap<String, MutableList<Pair<Vec3, Vec3>>>()
            open("constellation_lines.txt").bufferedReader().forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                val (abbr, pts) = line.split("|")
                val v = pts.split(";").map {
                    val (ra, dec) = it.split(",")
                    AstroMath.unitVector(ra.toDouble(), dec.toDouble())
                }
                val list = segMap.getOrPut(abbr) { mutableListOf() }
                for (i in 0 until v.size - 1) list += v[i] to v[i + 1]
            }
            val constellations = conRaw.map { c ->
                val segs = segMap[c.abbr].orEmpty()
                val pts = segs.flatMap { listOf(it.first, it.second) }.distinct()
                var ext = 0.0
                for (i in pts.indices) for (j in i + 1 until pts.size) ext = max(ext, pts[i].angleTo(pts[j]))
                Constellation(c.abbr, c.fr, c.la, c.gen, c.ra, c.dec, AstroMath.unitVector(c.ra, c.dec), segs, ext)
            }
            val conByAbbr = constellations.associateBy { it.abbr }

            // --- étoiles
            val lines = open("stars.csv").bufferedReader().readLines().drop(1).filter { it.isNotBlank() }
            val n = lines.size
            val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n)
            val mags = FloatArray(n); val bvs = FloatArray(n)
            val sel = ArrayList<SkyObject>()
            val selIdx = IntArray(n) { -1 }
            lines.forEachIndexed { i, l ->
                val p = l.split(",")
                val ra = p[1].toDouble(); val dec = p[2].toDouble()
                val v = AstroMath.unitVector(ra, dec)
                xs[i] = v.x.toFloat(); ys[i] = v.y.toFloat(); zs[i] = v.z.toFloat()
                mags[i] = p[3].toFloat(); bvs[i] = p[4].toFloatOrNull() ?: 0.6f
                val name = p.getOrElse(5) { "" }; val bayer = p.getOrElse(6) { "" }; val con = p.getOrElse(7) { "" }
                val mag = p[3].toDouble()
                if (name.isNotBlank() || mag <= 4.0) {
                    val c = conByAbbr[con]
                    val greek = GREEK[bayer]
                    val designation = if (bayer.isNotBlank() && c != null) "$bayer ${c.genitive}" else "HIP ${p[0]}"
                    val wiki = buildList {
                        if (name.isNotBlank()) { add("$name (étoile)"); add(name) }
                        if (greek != null && c != null) { add("$greek ${c.genitive}"); }
                        add("HIP ${p[0]}")
                    }
                    val display = if (name.isNotBlank()) name else designation
                    selIdx[i] = sel.size
                    sel += SkyObject(
                        id = "HIP${p[0]}", name = display,
                        subtitle = if (name.isNotBlank() && bayer.isNotBlank() && c != null) designation else "Étoile de ${c?.nameFr ?: "?"}",
                        type = ObjType.STAR, raDeg = ra, decDeg = dec, vec = v, mag = mag, constellation = con.ifBlank { null },
                        wikiTitles = wiki, nasaQueries = listOfNotNull(name.ifBlank { null }?.let { "$it star" }),
                        bayer = bayer.ifBlank { null }, shortLabel = display
                    )
                }
            }

            // --- ciel profond
            val dsos = open("dso.csv").bufferedReader().readLines().drop(1).filter { it.isNotBlank() }.mapNotNull { l ->
                val p = l.split("|")
                if (p.size < 10) return@mapNotNull null
                val id = p[0]; val alias = p[1]; val nameEn = p[2]; val nameFr = p[3]
                val type = when (p[4]) {
                    "g", "s", "s0", "e", "i", "d", "sd", "gg" -> ObjType.GALAXY
                    "oc" -> ObjType.OPEN_CLUSTER
                    "gc" -> ObjType.GLOBULAR_CLUSTER
                    "pn" -> ObjType.PLANETARY_NEBULA
                    "en", "sfr" -> ObjType.EMISSION_NEBULA
                    "rn" -> ObjType.REFLECTION_NEBULA
                    "dn", "bn" -> if (p[4] == "dn") ObjType.DARK_NEBULA else ObjType.NEBULA
                    "snr" -> ObjType.SUPERNOVA_REMNANT
                    else -> return@mapNotNull null
                }
                val ra = p[6].toDouble(); val dec = p[7].toDouble()
                val mag = p[5].toDoubleOrNull()
                val messier = alias.startsWith("M ")
                val primary = if (messier) alias.replace(" ", "") else id
                val shown = nameFr.ifBlank { nameEn.ifBlank { primary } }
                val sub = buildList {
                    if (shown != primary) add(primary)
                    if (messier) add(id)
                }.joinToString(" · ")
                val major = p[8].toDoubleOrNull() ?: 0.0
                val minor = p[9].toDoubleOrNull() ?: major
                SkyObject(
                    id = id, name = shown, subtitle = sub, type = type, raDeg = ra, decDeg = dec,
                    vec = AstroMath.unitVector(ra, dec), mag = mag, majorArcmin = major, minorArcmin = minor,
                    wikiTitles = buildList {
                        if (nameFr.isNotBlank()) add(nameFr)
                        if (messier) add("Messier ${alias.drop(2)}")
                        add(id)
                        if (nameEn.isNotBlank()) add(nameEn)
                    },
                    nasaQueries = buildList {
                        if (nameEn.isNotBlank()) add(nameEn)
                        if (messier) add("M${alias.drop(2)}")
                        add(id)
                    },
                    shortLabel = if (messier) primary else if (nameFr.isNotBlank() && id.length > 9) nameFr else id,
                    aliases = listOf(id, alias, nameEn, nameFr).filter { it.isNotBlank() }
                )
            }
            return Catalog(xs, ys, zs, mags, bvs, sel, selIdx, dsos + BlackHoles.all, constellations)
        }
    }
}

/** Objets mobiles : le Soleil, la Lune et les planètes. */
fun solarSystemObject(state: com.lookup.skyguide.astro.BodyState, dir: Vec3): SkyObject {
    val b = state.body
    val (ra, dec) = AstroMath.raDec(dir)
    val type = when (b) {
        Body.SUN -> ObjType.SUN
        Body.MOON -> ObjType.MOON
        else -> ObjType.PLANET
    }
    val sizeArcmin = state.angularDiameterArcsec / 60.0
    return SkyObject(
        id = "BODY:${b.name}", name = b.fr, subtitle = if (type == ObjType.PLANET) "Planète du système solaire" else type.fr,
        type = type, raDeg = ra, decDeg = dec, vec = dir, mag = state.magnitude,
        majorArcmin = sizeArcmin, minorArcmin = sizeArcmin,
        wikiTitles = listOf(b.wikiFr, b.fr),
        nasaQueries = listOf(b.en + if (type == ObjType.PLANET) " planet" else ""), body = b, shortLabel = b.fr
    )
}
