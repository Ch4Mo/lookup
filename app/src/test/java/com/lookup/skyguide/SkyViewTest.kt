package com.lookup.skyguide

import com.lookup.skyguide.astro.*
import com.lookup.skyguide.data.Catalog
import com.lookup.skyguide.data.ObjType
import com.lookup.skyguide.ui.buildSkyView
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset

class SkyViewTest {
    private val assets = File("src/main/assets")
    private val catalog by lazy { Catalog.load { File(assets, it).inputStream() } }
    private fun jd(y: Int, m: Int, d: Int, h: Int) =
        AstroMath.julianDay(LocalDateTime.of(y, m, d, h, 0).toEpochSecond(ZoneOffset.UTC) * 1000)

    @Test fun catalogLoads() {
        assertEquals(5044, catalog.starCount)
        assertEquals(89, catalog.constellations.size)
        val m31 = catalog.dsos.first { it.id == "NGC 224" }
        assertEquals("Galaxie d'Andromède", m31.name)
        assertEquals(ObjType.GALAXY, m31.type)
        assertEquals("M31", m31.shortLabel)
        assertTrue(catalog.dsos.count { it.shortLabel.matches(Regex("M\\d+")) } > 100)
        val orion = catalog.constellations.first { it.abbr == "Ori" }
        assertEquals("Orion", orion.nameFr)
        assertTrue(orion.segments.size > 8)
        assertTrue(catalog.selectableStars.any { it.name == "Sirius" })
        // étoiles triées par magnitude (le rendu s'arrête au premier astre trop faible)
        for (i in 1 until catalog.starCount) assertTrue(catalog.starMag[i] >= catalog.starMag[i - 1])
        assertTrue(catalog.searchable.size > 1500)
    }

    /** Viser Sirius (calculé en hauteur/azimut) doit le projeter au centre exact de l'écran. */
    @Test fun aimingAtSiriusCentersIt() {
        val sirius = catalog.selectableStars.first { it.name == "Sirius" }
        val t = jd(2025, 1, 15, 21); val lat = 48.85; val lon = 2.35
        val aa = AstroMath.altAz(sirius.vec, t, lat, lon)
        assertTrue("Sirius doit être levé à Paris en janvier 21h UTC (alt=${aa.altDeg})", aa.altDeg > 10)
        val fwd = AstroMath.altAzToEnu(aa.altDeg, aa.azDeg)
        val up = AstroMath.altAzToEnu(aa.altDeg + 90, aa.azDeg)
        val v = buildSkyView(fwd, up, t, lat, lon, 1080f, 2200f, 60.0)
        val out = FloatArray(2)
        assertTrue(v.project(sirius.vec, out))
        assertEquals(540f, out[0], 0.5f); assertEquals(1100f, out[1], 0.5f)
    }

    /** Orientation : le zénith est « en haut » quand on regarde l'horizon, l'Est est à droite quand on regarde le nord... */
    @Test fun screenOrientation() {
        val t = jd(2025, 1, 15, 21)
        val v = buildSkyView(AstroMath.altAzToEnu(0.0, 0.0), Vec3(0.0, 0.0, 1.0), t, 48.85, 2.35, 1000f, 2000f, 60.0)
        val out = FloatArray(2)
        // un point à 10° au-dessus de l'horizon nord -> au-dessus du centre (y plus petit)
        assertTrue(v.project(v.enuToJ2000 * AstroMath.altAzToEnu(10.0, 0.0), out)); assertTrue(out[1] < 1000f)
        // un point à l'est (az 20°) -> à droite du centre quand on regarde le nord
        assertTrue(v.project(v.enuToJ2000 * AstroMath.altAzToEnu(0.0, 20.0), out)); assertTrue(out[0] > 500f)
        // un point à l'ouest (az 340°) -> à gauche
        assertTrue(v.project(v.enuToJ2000 * AstroMath.altAzToEnu(0.0, 340.0), out)); assertTrue(out[0] < 500f)
        // 10° d'écart ≈ focal * tan(10°)
        assertTrue(v.project(v.enuToJ2000 * AstroMath.altAzToEnu(0.0, 10.0), out))
        assertEquals(500f + (v.focal * Math.tan(Math.toRadians(10.0))).toFloat(), out[0], 0.5f)
        // le zénith local est bien celui calculé
        assertEquals(0.0, v.zenith.angleTo(v.enuToJ2000 * Vec3(0.0, 0.0, 1.0)), 1e-4)
    }

    @Test fun orionIsVisibleFromParisInWinterEvening() {
        val t = jd(2025, 1, 15, 21)
        val orion = catalog.constellations.first { it.abbr == "Ori" }
        val aa = AstroMath.altAz(orion.center, t, 48.85, 2.35)
        assertTrue("alt=${aa.altDeg}", aa.altDeg > 20)
        assertEquals("sud-est à sud", true, aa.azDeg in 120.0..210.0)
    }

    @Test fun blackHolesAreCataloguedAndPlaced() {
        val bhs = catalog.dsos.filter { it.type == ObjType.BLACK_HOLE }
        assertTrue(bhs.size >= 15)
        assertEquals(bhs.size, bhs.map { it.id }.toSet().size)
        // Sgr A* est près du centre galactique (RA 17h45m, Dec -29°) ; M87* dans la Vierge
        val sgr = bhs.first { it.shortLabel == "Sgr A*" }
        assertEquals(0.0, sgr.vec.angleTo(AstroMath.unitVector(266.417, -29.008)), 0.01)
        val m87 = bhs.first { it.shortLabel == "M87*" }
        assertEquals(12.39, m87.decDeg, 0.01)
        assertTrue(bhs.all { it.facts.any { f -> f.first == "Masse" } })
        // chaque fiche produit des conseils sans erreur
        for (b in bhs) {
            val vis = com.lookup.skyguide.astro.VisibilityCalc.compute({ b.vec }, System.currentTimeMillis(), 48.85, 2.35)
            assertTrue(com.lookup.skyguide.advice.AstroPhotoAdvisor.plan(b, vis, 48.85).gear.isNotEmpty())
        }
    }
}
