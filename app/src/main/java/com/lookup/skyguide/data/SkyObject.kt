package com.lookup.skyguide.data

import com.lookup.skyguide.astro.Body
import com.lookup.skyguide.astro.Vec3

enum class ObjType(val fr: String, val deepSky: Boolean = false) {
    STAR("Étoile"),
    CONSTELLATION("Constellation"),
    SUN("Étoile — le Soleil"),
    MOON("Satellite naturel — la Lune"),
    PLANET("Planète"),
    GALAXY("Galaxie", true),
    OPEN_CLUSTER("Amas ouvert", true),
    GLOBULAR_CLUSTER("Amas globulaire", true),
    PLANETARY_NEBULA("Nébuleuse planétaire", true),
    EMISSION_NEBULA("Nébuleuse en émission", true),
    REFLECTION_NEBULA("Nébuleuse par réflexion", true),
    NEBULA("Nébuleuse", true),
    DARK_NEBULA("Nébuleuse obscure", true),
    SUPERNOVA_REMNANT("Rémanent de supernova", true),
    BLACK_HOLE("Trou noir", true);

    val isNebula get() = this in setOf(PLANETARY_NEBULA, EMISSION_NEBULA, REFLECTION_NEBULA, NEBULA, DARK_NEBULA, SUPERNOVA_REMNANT)
}

/** Un objet pointable / sélectionnable dans le ciel. Les coordonnées sont J2000. */
data class SkyObject(
    val id: String,
    /** Nom affiché (français si possible). */
    val name: String,
    val subtitle: String,
    val type: ObjType,
    val raDeg: Double,
    val decDeg: Double,
    val vec: Vec3,
    val mag: Double?,
    /** Dimensions angulaires en minutes d'arc. */
    val majorArcmin: Double = 0.0,
    val minorArcmin: Double = 0.0,
    val constellation: String? = null,
    /** Titres d'articles Wikipédia à essayer, par ordre de préférence. */
    val wikiTitles: List<String> = emptyList(),
    /** Requêtes pour la bibliothèque d'images de la NASA. */
    val nasaQueries: List<String> = emptyList(),
    val body: Body? = null,
    val bayer: String? = null,
    /** Étiquette courte dessinée sur la carte (M31, NGC 7000…). */
    val shortLabel: String = name,
    val aliases: List<String> = emptyList(),
    /** Informations complémentaires affichées sur la fiche (masse, distance…). */
    val facts: List<Pair<String, String>> = emptyList()
) {
    val isMoving get() = body != null
}

class Constellation(
    val abbr: String,
    val nameFr: String,
    val nameLa: String,
    val genitive: String,
    val centerRa: Double,
    val centerDec: Double,
    val center: Vec3,
    /** Segments sous forme de paires de vecteurs J2000. */
    val segments: List<Pair<Vec3, Vec3>>,
    val extentDeg: Double
) {
    fun asObject() = SkyObject(
        id = "CON:$abbr", name = nameFr, subtitle = nameLa, type = ObjType.CONSTELLATION,
        raDeg = centerRa, decDeg = centerDec, vec = center, mag = null,
        majorArcmin = extentDeg * 60.0, minorArcmin = extentDeg * 60.0 * 0.7, constellation = abbr,
        wikiTitles = listOf("$nameFr (constellation)", nameFr, "$nameLa (constellation)"),
        nasaQueries = listOf("$nameLa constellation"),
        shortLabel = nameFr
    )
}
