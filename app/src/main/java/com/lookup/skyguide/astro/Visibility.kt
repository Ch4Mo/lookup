package com.lookup.skyguide.astro

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.*

data class Visibility(
    val altNow: Double,
    val azNow: Double,
    val maxAltitudeToday: Double,
    val maxAltitudeYear: Double,
    val neverRises: Boolean,
    val circumpolar: Boolean,
    val riseMillis: Long?,
    val transitMillis: Long?,
    val setMillis: Long?,
    /** Fenêtre d'imagerie de la nuit (objet > 30° pendant que le Soleil est < -12°). */
    val windowStartMillis: Long?,
    val windowEndMillis: Long?,
    val windowHours: Double,
    val bestMonths: String?,
    val sunAltNow: Double,
    val moonIllumination: Double,
    val moonPhaseName: String,
    val moonSeparationDeg: Double,
    val moonAltNow: Double
)

object VisibilityCalc {
    private val fmt = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
    fun formatTime(ms: Long?): String = if (ms == null) "—" else fmt.format(Instant.ofEpochMilli(ms))

    private val MONTHS = listOf("janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre")

    fun sunAlt(jd: Double, lat: Double, lon: Double): Double {
        val s = SolarSystem.state(Body.SUN, jd)
        return AstroMath.altAz(s.dirJ2000, jd, lat, lon).altDeg
    }

    /**
     * @param positionAt direction J2000 de l'objet à l'instant jd (constante pour les objets fixes).
     */
    fun compute(positionAt: (Double) -> Vec3, nowMillis: Long, lat: Double, lon: Double): Visibility {
        val jd0 = AstroMath.julianDay(nowMillis)
        val now = AstroMath.altAz(positionAt(jd0), jd0, lat, lon)

        // Balayage de 36 h par pas de 10 min.
        val step = 10.0 / 1440.0
        val n = (36 * 6)
        val alts = DoubleArray(n + 1)
        val sunAlts = DoubleArray(n + 1)
        for (i in 0..n) {
            val jd = jd0 + i * step
            alts[i] = AstroMath.altAz(positionAt(jd), jd, lat, lon).altDeg
            sunAlts[i] = sunAlt(jd, lat, lon)
        }
        fun ms(i: Double) = nowMillis + (i * 10 * 60_000).toLong()
        var rise: Long? = null; var set: Long? = null; var transit: Long? = null
        var maxAlt = -91.0
        var maxI = 0
        for (i in 1..n) {
            if (rise == null && alts[i - 1] < 0 && alts[i] >= 0) rise = ms(i - 1 + (0 - alts[i - 1]) / (alts[i] - alts[i - 1]))
            if (set == null && alts[i - 1] >= 0 && alts[i] < 0) set = ms(i - 1 + (alts[i - 1]) / (alts[i - 1] - alts[i]))
        }
        // culmination dans les prochaines 24 h
        for (i in 0..(24 * 6)) if (alts[i] > maxAlt) { maxAlt = alts[i]; maxI = i }
        if (maxI in 1 until 24 * 6) transit = ms(maxI.toDouble())
        val above = alts.count { it >= 0 }
        val circumpolar = alts.all { it > 0 }
        val never = alts.all { it < 0 }

        // fenêtre d'imagerie : première nuit (soleil < -12°) dans les 30 h
        var wStart: Long? = null; var wEnd: Long? = null; var count = 0
        var inRun = false
        var bestRun = 0; var curRun = 0; var curStart = -1
        var bestStart = -1; var bestEnd = -1
        for (i in 0..n) {
            val ok = alts[i] >= 30 && sunAlts[i] < -12
            if (ok) { if (curRun == 0) curStart = i; curRun++; if (curRun > bestRun) { bestRun = curRun; bestStart = curStart; bestEnd = i } } else curRun = 0
        }
        if (bestRun > 0) { wStart = ms(bestStart.toDouble()); wEnd = ms(bestEnd.toDouble()); count = bestRun }
        // Hauteur maximale possible (méridien) : 90 - |lat - dec|
        val (_, dec) = AstroMath.raDec(positionAt(jd0))
        val maxYear = 90.0 - abs(lat - dec)

        // meilleurs mois : hauteur à 22 h solaire locale le 15 de chaque mois, pour l'année en cours
        val best = BooleanArray(12)
        val year = java.time.LocalDate.now(ZoneId.of("UTC")).year
        for (m in 0 until 12) {
            val t = java.time.LocalDateTime.of(year, m + 1, 15, 22, 0).toEpochSecond(java.time.ZoneOffset.UTC) * 1000.0 - lon / 15.0 * 3_600_000.0
            val jd = AstroMath.julianDay(t.toLong())
            val a = AstroMath.altAz(positionAt(jd), jd, lat, lon).altDeg
            best[m] = a >= 35.0 && a >= maxYear * 0.6
        }
        val bestStr = bestMonthsText(best)

        val moon = SolarSystem.state(Body.MOON, jd0)
        val moonDir = SolarSystem.topocentricMoon(moon, jd0, lat, lon)
        val moonAlt = AstroMath.altAz(moonDir, jd0, lat, lon).altDeg
        val sep = positionAt(jd0).angleTo(moonDir)

        return Visibility(
            altNow = now.altDeg, azNow = now.azDeg, maxAltitudeToday = maxAlt, maxAltitudeYear = maxYear,
            neverRises = never, circumpolar = circumpolar, riseMillis = rise, transitMillis = transit, setMillis = set,
            windowStartMillis = wStart, windowEndMillis = wEnd, windowHours = count * 10.0 / 60.0,
            bestMonths = bestStr, sunAltNow = sunAlts[0], moonIllumination = moon.illumination,
            moonPhaseName = SolarSystem.moonPhaseName(SolarSystem.moonPhaseFraction(jd0)),
            moonSeparationDeg = sep, moonAltNow = moonAlt
        )
    }

    private fun bestMonthsText(best: BooleanArray): String? {
        if (best.none { it }) return null
        if (best.all { it }) return "toute l'année"
        // trouve le début d'une série circulaire
        var start = (0 until 12).first { best[it] && !best[(it + 11) % 12] }
        var len = 0
        while (best[(start + len) % 12] && len < 12) len++
        val first = MONTHS[start]
        val last = MONTHS[(start + len - 1) % 12]
        // d'autres séries ?
        val extra = (0 until 12).count { best[it] } - len
        return (if (len == 1) first else "de $first à $last") + if (extra > 0) " (et autres périodes)" else ""
    }

    fun azimuthName(az: Double): String {
        val names = listOf("nord", "nord-est", "est", "sud-est", "sud", "sud-ouest", "ouest", "nord-ouest")
        return names[((az + 22.5) / 45.0).toInt() % 8]
    }
}
