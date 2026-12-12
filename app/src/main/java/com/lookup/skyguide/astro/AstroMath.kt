package com.lookup.skyguide.astro

import kotlin.math.*

const val DEG = PI / 180.0
const val RAD = 180.0 / PI

data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = Vec3(x * k, y * k, z * k)
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun norm() = sqrt(x * x + y * y + z * z)
    fun unit(): Vec3 { val n = norm(); return if (n == 0.0) this else Vec3(x / n, y / n, z / n) }

    /** Angle (en degrés) entre deux vecteurs unitaires. */
    fun angleTo(o: Vec3): Double = acos((this dot o).coerceIn(-1.0, 1.0)) * RAD
}

/** Matrice 3x3 ligne par ligne. */
class Mat3(val m: DoubleArray) {
    operator fun times(v: Vec3) = Vec3(
        m[0] * v.x + m[1] * v.y + m[2] * v.z,
        m[3] * v.x + m[4] * v.y + m[5] * v.z,
        m[6] * v.x + m[7] * v.y + m[8] * v.z
    )

    operator fun times(o: Mat3): Mat3 {
        val r = DoubleArray(9)
        for (i in 0..2) for (j in 0..2) {
            var s = 0.0
            for (k in 0..2) s += m[i * 3 + k] * o.m[k * 3 + j]
            r[i * 3 + j] = s
        }
        return Mat3(r)
    }

    fun transpose() = Mat3(doubleArrayOf(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]))

    companion object {
        fun rotX(a: Double) = Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, cos(a), -sin(a), 0.0, sin(a), cos(a)))
        fun rotY(a: Double) = Mat3(doubleArrayOf(cos(a), 0.0, sin(a), 0.0, 1.0, 0.0, -sin(a), 0.0, cos(a)))
        fun rotZ(a: Double) = Mat3(doubleArrayOf(cos(a), -sin(a), 0.0, sin(a), cos(a), 0.0, 0.0, 0.0, 1.0))
    }
}

data class AltAz(val altDeg: Double, val azDeg: Double)

object AstroMath {
    const val J2000 = 2451545.0

    fun julianDay(epochMillis: Long): Double = epochMillis / 86_400_000.0 + 2440587.5

    fun norm360(a: Double): Double { val r = a % 360.0; return if (r < 0) r + 360.0 else r }
    fun norm180(a: Double): Double { val r = norm360(a); return if (r > 180) r - 360 else r }

    /** Temps sidéral moyen de Greenwich, en degrés. */
    fun gmstDeg(jd: Double): Double {
        val d = jd - J2000
        val t = d / 36525.0
        return norm360(280.46061837 + 360.98564736629 * d + 0.000387933 * t * t - t * t * t / 38710000.0)
    }

    fun lstDeg(jd: Double, lonDeg: Double) = norm360(gmstDeg(jd) + lonDeg)

    fun unitVector(raDeg: Double, decDeg: Double): Vec3 {
        val ra = raDeg * DEG
        val dec = decDeg * DEG
        return Vec3(cos(dec) * cos(ra), cos(dec) * sin(ra), sin(dec))
    }

    fun raDec(v: Vec3): Pair<Double, Double> {
        val u = v.unit()
        return norm360(atan2(u.y, u.x) * RAD) to asin(u.z.coerceIn(-1.0, 1.0)) * RAD
    }

    /** Matrice de précession J2000 -> équinoxe de la date (IAU 1976). */
    fun precession(jd: Double): Mat3 {
        val t = (jd - J2000) / 36525.0
        val asec = DEG / 3600.0
        val zeta = (2306.2181 * t + 0.30188 * t * t + 0.017998 * t * t * t) * asec
        val z = (2306.2181 * t + 1.09468 * t * t + 0.018203 * t * t * t) * asec
        val theta = (2004.3109 * t - 0.42665 * t * t - 0.041833 * t * t * t) * asec
        return Mat3.rotZ(-z) * Mat3.rotY(theta) * Mat3.rotZ(-zeta)
    }

    /** Matrice équatoriale-de-la-date -> repère local (Est, Nord, Zénith). */
    fun equatorialToEnu(lstDeg: Double, latDeg: Double): Mat3 {
        val l = lstDeg * DEG
        val p = latDeg * DEG
        val e = doubleArrayOf(-sin(l), cos(l), 0.0)
        val n = doubleArrayOf(-sin(p) * cos(l), -sin(p) * sin(l), cos(p))
        val u = doubleArrayOf(cos(p) * cos(l), cos(p) * sin(l), sin(p))
        return Mat3(doubleArrayOf(e[0], e[1], e[2], n[0], n[1], n[2], u[0], u[1], u[2]))
    }

    /** J2000 -> repère local (Est, Nord, Zénith). */
    fun j2000ToEnu(jd: Double, latDeg: Double, lonDeg: Double): Mat3 =
        equatorialToEnu(lstDeg(jd, lonDeg), latDeg) * precession(jd)

    fun enuToAltAz(v: Vec3): AltAz {
        val alt = asin(v.z.coerceIn(-1.0, 1.0)) * RAD
        val az = norm360(atan2(v.x, v.y) * RAD)
        return AltAz(alt, az)
    }

    /** Direction (vecteur unitaire ENU) correspondant à une hauteur/azimut. */
    fun altAzToEnu(altDeg: Double, azDeg: Double): Vec3 {
        val a = altDeg * DEG
        val z = azDeg * DEG
        return Vec3(cos(a) * sin(z), cos(a) * cos(z), sin(a))
    }

    fun altAz(vJ2000: Vec3, jd: Double, latDeg: Double, lonDeg: Double): AltAz =
        enuToAltAz(j2000ToEnu(jd, latDeg, lonDeg) * vJ2000)

    /** Variante rapide quand la matrice est déjà connue. */
    fun altAz(vJ2000: Vec3, m: Mat3): AltAz = enuToAltAz(m * vJ2000)

    /** Obliquité moyenne de l'écliptique (rad). */
    fun obliquity(jd: Double): Double {
        val t = (jd - J2000) / 36525.0
        return (23.439291 - 0.0130042 * t) * DEG
    }

    /** Écliptique de la date -> équatorial de la date. */
    fun eclipticToEquatorial(v: Vec3, jd: Double): Vec3 = Mat3.rotX(obliquity(jd)) * v

    /** Équatorial de la date -> J2000. */
    fun dateToJ2000(v: Vec3, jd: Double): Vec3 = precession(jd).transpose() * v
}
