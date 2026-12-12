package com.lookup.skyguide.astro

import kotlin.math.*

enum class Body(val fr: String, val en: String, val wikiFr: String, val color: Long, val diameter1AU: Double) {
    SUN("Soleil", "Sun", "Soleil", 0xFFFFD54F, 1919.0),
    MOON("Lune", "Moon", "Lune", 0xFFE8E8E0, 1860.0),
    MERCURY("Mercure", "Mercury", "Mercure (planète)", 0xFFBDBDBD, 6.74),
    VENUS("Vénus", "Venus", "Vénus (planète)", 0xFFFFF3C4, 16.92),
    MARS("Mars", "Mars", "Mars (planète)", 0xFFFF7043, 9.36),
    JUPITER("Jupiter", "Jupiter", "Jupiter (planète)", 0xFFFFCC80, 196.94),
    SATURN("Saturne", "Saturn", "Saturne (planète)", 0xFFFFE082, 165.6),
    URANUS("Uranus", "Uranus", "Uranus (planète)", 0xFF80DEEA, 65.8),
    NEPTUNE("Neptune", "Neptune", "Neptune (planète)", 0xFF7986CB, 62.2)
}

/** Position d'un corps du système solaire (repère J2000, direction unitaire vue de la Terre). */
data class BodyState(
    val body: Body,
    val dirJ2000: Vec3,
    val distanceAU: Double,
    val magnitude: Double,
    val angularDiameterArcsec: Double,
    /** Fraction éclairée du disque (0..1). */
    val illumination: Double,
    val elongationDeg: Double
)

/**
 * Éphémérides basse précision (éléments képlériens de P. Schlyter, ~1-2 arcmin pour les planètes,
 * ~0,2° pour la Lune), largement suffisantes pour un pointage à l'œil ou au téléphone.
 */
object SolarSystem {
    private class Elements(
        val n: Double, val i: Double, val w: Double, val a: Double, val e: Double, val m: Double
    )

    private fun elements(b: Body, d: Double): Elements = when (b) {
        Body.MERCURY -> Elements(48.3313 + 3.24587E-5 * d, 7.0047 + 5.00E-8 * d, 29.1241 + 1.01444E-5 * d, 0.387098, 0.205635 + 5.59E-10 * d, 168.6562 + 4.0923344368 * d)
        Body.VENUS -> Elements(76.6799 + 2.46590E-5 * d, 3.3946 + 2.75E-8 * d, 54.8910 + 1.38374E-5 * d, 0.723330, 0.006773 - 1.302E-9 * d, 48.0052 + 1.6021302244 * d)
        Body.MARS -> Elements(49.5574 + 2.11081E-5 * d, 1.8497 - 1.78E-8 * d, 286.5016 + 2.92961E-5 * d, 1.523688, 0.093405 + 2.516E-9 * d, 18.6021 + 0.5240207766 * d)
        Body.JUPITER -> Elements(100.4542 + 2.76854E-5 * d, 1.3030 - 1.557E-7 * d, 273.8777 + 1.64505E-5 * d, 5.20256, 0.048498 + 4.469E-9 * d, 19.8950 + 0.0830853001 * d)
        Body.SATURN -> Elements(113.6634 + 2.38980E-5 * d, 2.4886 - 1.081E-7 * d, 339.3939 + 2.97661E-5 * d, 9.55475, 0.055546 - 9.499E-9 * d, 316.9670 + 0.0334442282 * d)
        Body.URANUS -> Elements(74.0005 + 1.3978E-5 * d, 0.7733 + 1.9E-8 * d, 96.6612 + 3.0565E-5 * d, 19.18171 - 1.55E-8 * d, 0.047318 + 7.45E-9 * d, 142.5905 + 0.011725806 * d)
        Body.NEPTUNE -> Elements(131.7806 + 3.0173E-5 * d, 1.7700 - 2.55E-7 * d, 272.8461 - 6.027E-6 * d, 30.05826 + 3.313E-8 * d, 0.008606 + 2.15E-9 * d, 260.2471 + 0.005995147 * d)
        else -> error("pas d'éléments pour $b")
    }

    private fun sinD(x: Double) = sin(x * DEG)
    private fun cosD(x: Double) = cos(x * DEG)

    /** Résout l'équation de Kepler (M en degrés) -> anomalie excentrique (rad). */
    private fun kepler(mDeg: Double, e: Double): Double {
        val m = AstroMath.norm360(mDeg) * DEG
        var ea = m + e * sin(m) * (1.0 + e * cos(m))
        repeat(12) {
            val d = (ea - e * sin(ea) - m) / (1 - e * cos(ea))
            ea -= d
            if (abs(d) < 1e-9) return ea
        }
        return ea
    }

    /** Position géocentrique écliptique du Soleil (équinoxe de la date), en UA. Renvoie aussi la longitude. */
    private fun sunEcliptic(d: Double): Pair<Vec3, Double> {
        val w = 282.9404 + 4.70935E-5 * d
        val e = 0.016709 - 1.151E-9 * d
        val m = 356.0470 + 0.9856002585 * d
        val ea = kepler(m, e)
        val xv = cos(ea) - e
        val yv = sqrt(1 - e * e) * sin(ea)
        val v = atan2(yv, xv) * RAD
        val r = sqrt(xv * xv + yv * yv)
        val lon = AstroMath.norm360(v + w)
        return Vec3(r * cosD(lon), r * sinD(lon), 0.0) to r
    }

    /** Position écliptique héliocentrique d'une planète (équinoxe de la date). */
    private fun helioEcliptic(b: Body, d: Double): Pair<Vec3, Double> {
        val el = elements(b, d)
        val ea = kepler(el.m, el.e)
        val xv = el.a * (cos(ea) - el.e)
        val yv = el.a * sqrt(1 - el.e * el.e) * sin(ea)
        val v = atan2(yv, xv) * RAD
        val r = sqrt(xv * xv + yv * yv)
        val vw = (v + el.w) * DEG
        val nn = el.n * DEG
        val ii = el.i * DEG
        var xh = r * (cos(nn) * cos(vw) - sin(nn) * sin(vw) * cos(ii))
        var yh = r * (sin(nn) * cos(vw) + cos(nn) * sin(vw) * cos(ii))
        var zh = r * sin(vw) * sin(ii)

        // perturbations Jupiter / Saturne / Uranus
        if (b == Body.JUPITER || b == Body.SATURN || b == Body.URANUS) {
            val mj = AstroMath.norm360(19.8950 + 0.0830853001 * d)
            val ms = AstroMath.norm360(316.9670 + 0.0334442282 * d)
            val mu = AstroMath.norm360(142.5905 + 0.011725806 * d)
            var lonCorr = 0.0
            var latCorr = 0.0
            when (b) {
                Body.JUPITER -> lonCorr = -0.332 * sinD(2 * mj - 5 * ms - 67.6) - 0.056 * sinD(2 * mj - 2 * ms + 21) +
                    0.042 * sinD(3 * mj - 5 * ms + 21) - 0.036 * sinD(mj - 2 * ms) + 0.022 * cosD(mj - ms) +
                    0.023 * sinD(2 * mj - 3 * ms + 52) - 0.016 * sinD(mj - 5 * ms - 69)
                Body.SATURN -> {
                    lonCorr = 0.812 * sinD(2 * mj - 5 * ms - 67.6) - 0.229 * cosD(2 * mj - 4 * ms - 2) +
                        0.119 * sinD(mj - 2 * ms - 3) + 0.046 * sinD(2 * mj - 6 * ms - 69) + 0.014 * sinD(mj - 3 * ms + 32)
                    latCorr = -0.020 * cosD(2 * mj - 4 * ms - 2) + 0.018 * sinD(2 * mj - 6 * ms - 49)
                }
                else -> lonCorr = 0.040 * sinD(ms - 2 * mu + 6) + 0.035 * sinD(ms - 3 * mu + 33) - 0.015 * sinD(mj - mu + 20)
            }
            val lon = atan2(yh, xh) * RAD + lonCorr
            val lat = atan2(zh, sqrt(xh * xh + yh * yh)) * RAD + latCorr
            val rr = sqrt(xh * xh + yh * yh + zh * zh)
            xh = rr * cosD(lat) * cosD(lon)
            yh = rr * cosD(lat) * sinD(lon)
            zh = rr * sinD(lat)
        }
        return Vec3(xh, yh, zh) to r
    }

    private fun moonGeocentricEcliptic(d: Double): Pair<Vec3, Double> {
        val n = 125.1228 - 0.0529538083 * d
        val i = 5.1454
        val w = 318.0634 + 0.1643573223 * d
        val a = 60.2666
        val e = 0.054900
        val m = 115.3654 + 13.0649929509 * d
        val ea = kepler(m, e)
        val xv = a * (cos(ea) - e)
        val yv = a * sqrt(1 - e * e) * sin(ea)
        val v = atan2(yv, xv) * RAD
        var r = sqrt(xv * xv + yv * yv)
        val vw = (v + w) * DEG
        val nn = n * DEG
        val ii = i * DEG
        val xg = r * (cos(nn) * cos(vw) - sin(nn) * sin(vw) * cos(ii))
        val yg = r * (sin(nn) * cos(vw) + cos(nn) * sin(vw) * cos(ii))
        val zg = r * sin(vw) * sin(ii)
        var lon = atan2(yg, xg) * RAD
        var lat = atan2(zg, sqrt(xg * xg + yg * yg)) * RAD

        val ms = 356.0470 + 0.9856002585 * d
        val ws = 282.9404 + 4.70935E-5 * d
        val ls = ms + ws
        val lm = m + w + n
        val dd = lm - ls
        val f = lm - n
        lon += -1.274 * sinD(m - 2 * dd) + 0.658 * sinD(2 * dd) - 0.186 * sinD(ms) - 0.059 * sinD(2 * m - 2 * dd) -
            0.057 * sinD(m - 2 * dd + ms) + 0.053 * sinD(m + 2 * dd) + 0.046 * sinD(2 * dd - ms) + 0.041 * sinD(m - ms) -
            0.035 * sinD(dd) - 0.031 * sinD(m + ms) - 0.015 * sinD(2 * f - 2 * dd) + 0.011 * sinD(m - 4 * dd)
        lat += -0.173 * sinD(f - 2 * dd) - 0.055 * sinD(m - f - 2 * dd) - 0.046 * sinD(m + f - 2 * dd) +
            0.033 * sinD(f + 2 * dd) + 0.017 * sinD(2 * m + f)
        r += -0.58 * cosD(m - 2 * dd) - 0.46 * cosD(2 * dd)
        return Vec3(r * cosD(lat) * cosD(lon), r * cosD(lat) * sinD(lon), r * sinD(lat)) to r
    }

    /** Distance Terre-Lune moyenne = 60,27 rayons terrestres ; 1 rayon = 4,2635e-5 UA. */
    private const val EARTH_RADIUS_AU = 4.2635e-5

    fun state(body: Body, jd: Double): BodyState {
        val d = jd - 2451543.5
        val (sunGeo, rSun) = sunEcliptic(d)
        val sunLonDir = sunGeo.unit()
        return when (body) {
            Body.SUN -> {
                val eq = AstroMath.eclipticToEquatorial(sunGeo, jd)
                BodyState(body, AstroMath.dateToJ2000(eq.unit(), jd), rSun, -26.74,
                    body.diameter1AU / rSun, 1.0, 0.0)
            }
            Body.MOON -> {
                val (moonGeo, rEr) = moonGeocentricEcliptic(d)
                val eq = AstroMath.eclipticToEquatorial(moonGeo, jd)
                val elong = moonGeo.unit().angleTo(sunLonDir)
                val illum = (1 - cos(elong * DEG)) / 2
                // diamètre apparent : 1860" à 1 UA -> à 60,27 R = 1865"
                val distAU = rEr * EARTH_RADIUS_AU
                val mag = -12.74 + 0.026 * (180 - elong) + 4E-9 * (180 - elong).pow(4)
                BodyState(body, AstroMath.dateToJ2000(eq.unit(), jd), distAU, mag,
                    1873.7 * 60.27 / rEr, illum, elong)
            }
            else -> {
                val (helio, r) = helioEcliptic(body, d)
                val geo = helio + sunGeo
                val rGeo = geo.norm()
                val eq = AstroMath.eclipticToEquatorial(geo, jd)
                val elong = geo.unit().angleTo(sunLonDir)
                // angle de phase par la loi des cosinus
                val cosFv = ((r * r + rGeo * rGeo - rSun * rSun) / (2 * r * rGeo)).coerceIn(-1.0, 1.0)
                val fv = acos(cosFv) * RAD
                val illum = (1 + cosFv) / 2
                val rr = 5 * log10(r * rGeo)
                val mag = when (body) {
                    Body.MERCURY -> -0.36 + rr + 0.027 * fv + 2.2E-13 * fv.pow(6)
                    Body.VENUS -> -4.34 + rr + 0.013 * fv + 4.2E-7 * fv.pow(3)
                    Body.MARS -> -1.51 + rr + 0.016 * fv
                    Body.JUPITER -> -9.25 + rr + 0.014 * fv
                    Body.SATURN -> -8.9 + rr + 0.044 * fv
                    Body.URANUS -> -7.15 + rr + 0.001 * fv
                    else -> -6.90 + rr + 0.001 * fv
                }
                BodyState(body, AstroMath.dateToJ2000(eq.unit(), jd), rGeo, mag,
                    body.diameter1AU / rGeo, illum, elong)
            }
        }
    }

    /**
     * Correction de parallaxe topocentrique (la Lune se déplace jusqu'à ~1° selon l'observateur) :
     * renvoie la direction J2000 corrigée pour un observateur à (lat, lon).
     */
    fun topocentricMoon(s: BodyState, jd: Double, latDeg: Double, lonDeg: Double): Vec3 {
        val m = AstroMath.j2000ToEnu(jd, latDeg, lonDeg)
        val enu = m * s.dirJ2000
        val parallax = EARTH_RADIUS_AU / s.distanceAU // rayon terrestre / distance (rad)
        // observateur sur la sphère : le zénith local est (0,0,1) en ENU
        val shifted = Vec3(enu.x, enu.y, enu.z - parallax).unit()
        return m.transpose() * shifted
    }

    /** Phase lunaire : 0 = nouvelle lune, 0,5 = pleine lune, 1 = retour. */
    fun moonPhaseFraction(jd: Double): Double {
        val sun = state(Body.SUN, jd).dirJ2000
        val moon = state(Body.MOON, jd).dirJ2000
        val (rs, _) = AstroMath.raDec(sun)
        val (rm, _) = AstroMath.raDec(moon)
        // élongation écliptique approchée par la différence d'ascension droite (suffisant pour nommer la phase)
        return AstroMath.norm360(rm - rs) / 360.0
    }

    fun moonPhaseName(phase: Double): String = when {
        phase < 0.03 || phase > 0.97 -> "Nouvelle Lune"
        phase < 0.22 -> "Premier croissant"
        phase < 0.28 -> "Premier quartier"
        phase < 0.47 -> "Gibbeuse croissante"
        phase < 0.53 -> "Pleine Lune"
        phase < 0.72 -> "Gibbeuse décroissante"
        phase < 0.78 -> "Dernier quartier"
        else -> "Dernier croissant"
    }
}
