package com.lookup.skyguide

import com.lookup.skyguide.advice.AstroPhotoAdvisor
import com.lookup.skyguide.astro.*
import com.lookup.skyguide.data.ObjType
import com.lookup.skyguide.data.SkyObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.abs

class AstroMathTest {
    private fun jd(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) =
        AstroMath.julianDay(LocalDateTime.of(y, m, d, h, min).toEpochSecond(ZoneOffset.UTC) * 1000)

    @Test fun julianDayJ2000() = assertEquals(2451545.0, jd(2000, 1, 1, 12), 1e-6)

    @Test fun gmstAtJ2000() = assertEquals(280.4606, AstroMath.gmstDeg(2451545.0), 1e-3)

    @Test fun sunOnJ2000() {
        val s = SolarSystem.state(Body.SUN, 2451545.0)
        val (ra, dec) = AstroMath.raDec(s.dirJ2000)
        assertEquals(281.3, ra, 0.6)       // 18h 45m
        assertEquals(-23.03, dec, 0.2)
        assertEquals(0.983, s.distanceAU, 0.002)
    }

    @Test fun sunAtMarchEquinox2024() {
        val s = SolarSystem.state(Body.SUN, jd(2024, 3, 20, 3, 6))
        val (_, dec) = AstroMath.raDec(s.dirJ2000)
        assertEquals(0.0, dec, 0.3)
    }

    @Test fun newMoonJan2000() {
        val s = SolarSystem.state(Body.MOON, jd(2000, 1, 6, 18, 14))
        assertTrue("illum=${s.illumination}", s.illumination < 0.02)
    }

    @Test fun fullMoonJan2000() {
        val s = SolarSystem.state(Body.MOON, jd(2000, 1, 21, 4, 40))
        assertTrue("illum=${s.illumination}", s.illumination > 0.98)
    }

    @Test fun marsAtOpposition2020() {
        val st = SolarSystem.state(Body.MARS, jd(2020, 10, 13, 23, 19))
        val (ra, dec) = AstroMath.raDec(st.dirJ2000)
        // Mars à l opposition le 13/10/2020 : ≈ 1h 21m (20,3°), +5,6°
        assertEquals(20.3, ra, 1.5)
        assertEquals(5.5, dec, 1.5)
        assertEquals(-2.6, st.magnitude, 0.4)
        assertEquals(180.0, st.elongationDeg, 3.0)
    }

    @Test fun jupiterJan2024() {
        val st = SolarSystem.state(Body.JUPITER, jd(2024, 1, 1, 0, 0))
        val (ra, dec) = AstroMath.raDec(st.dirJ2000)
        assertEquals(32.0, ra, 4.0)   // ≈ 2h 08m
        assertEquals(11.5, dec, 1.5)
    }

    @Test fun meridianTransitAltitude() {
        val lat = 48.8; val lon = 2.3
        val t = jd(2024, 6, 1, 22)
        val lst = AstroMath.lstDeg(t, lon)
        // objet sur le méridien (RA = LST, vue de la date, on le prend en coordonnées de la date)
        val v = AstroMath.unitVector(lst, 20.0)
        val enu = AstroMath.equatorialToEnu(lst, lat) * v
        val aa = AstroMath.enuToAltAz(enu)
        assertEquals(90 - (lat - 20.0), aa.altDeg, 1e-6)
        assertEquals(180.0, aa.azDeg, 1e-6)
    }

    @Test fun polarisAltitudeEqualsLatitude() {
        val polaris = AstroMath.unitVector(37.9546, 89.2641)
        val aa = AstroMath.altAz(polaris, jd(2025, 1, 15, 21), 48.85, 2.35)
        assertEquals(48.85, aa.altDeg, 1.2)
        assertTrue(abs(AstroMath.norm180(aa.azDeg)) < 2.0)
    }

    @Test fun precessionRoundTrip() {
        val t = jd(2030, 1, 1)
        val v = AstroMath.unitVector(120.0, 30.0)
        val back = AstroMath.dateToJ2000(AstroMath.precession(t) * v, t)
        assertEquals(0.0, back.angleTo(v), 1e-4)
    }

    @Test fun altAzRoundTrip() {
        val v = AstroMath.altAzToEnu(33.0, 250.0)
        val aa = AstroMath.enuToAltAz(v)
        assertEquals(33.0, aa.altDeg, 1e-9); assertEquals(250.0, aa.azDeg, 1e-9)
    }

    @Test fun andromedaSurfaceBrightness() {
        val m31 = SkyObject("NGC 224", "Galaxie d'Andromède", "", ObjType.GALAXY, 10.68, 41.27, AstroMath.unitVector(10.68, 41.27), 3.44, 189.1, 61.7)
        val sb = AstroPhotoAdvisor.surfaceBrightness(m31)!!
        assertEquals(22.2, sb, 0.6)
        // M31 mesure ~3° : une focale d'environ 190 mm la cadre sur un APS-C
        val f = AstroPhotoAdvisor.idealFocal(189.1)
        assertTrue("f=$f", f in 100.0..260.0)
    }

    @Test fun npfRule() {
        // 24 mm f/2.8, pixels de 3,9 µm, à l'équateur céleste -> ≈ 8 s
        val t = AstroPhotoAdvisor.npf(24.0, 2.8, 3.9, 0.0)
        assertEquals(8.5, t, 1.0)
    }

    @Test fun visibilityOfCircumpolarStar() {
        val polaris = AstroMath.unitVector(37.95, 89.26)
        val v = VisibilityCalc.compute({ polaris }, jd(2025, 1, 15, 21).let { ((it - 2440587.5) * 86_400_000).toLong() }, 48.85, 2.35)
        assertTrue(v.circumpolar)
        assertNull(v.riseMillis)
    }
}
