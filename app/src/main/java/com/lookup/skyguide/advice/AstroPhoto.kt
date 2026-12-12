package com.lookup.skyguide.advice

import com.lookup.skyguide.astro.*
import com.lookup.skyguide.data.ObjType
import com.lookup.skyguide.data.SkyObject
import kotlin.math.*

enum class Suitability(val fr: String) {
    EXCELLENT("Idéal"), GOOD("Adapté"), POSSIBLE("Possible"), POOR("Difficile"), NO("Déconseillé")
}

enum class Gear(val title: String, val subtitle: String) {
    PHONE("Smartphone", "sur trépied, mode nuit / Pro"),
    DSLR_TRIPOD("Reflex / hybride", "objectif sur trépied fixe"),
    DSLR_TRACKER("Reflex + suiveur", "objectif sur monture équatoriale légère"),
    SCOPE("Télescope / lunette", "monture équatoriale motorisée + APN ou caméra"),
    PLANETARY("Caméra planétaire", "télescope + Barlow, capture vidéo"),
    VISUAL("Observation visuelle", "œil nu, jumelles, télescope")
}

data class Setting(val label: String, val value: String)

data class GearAdvice(
    val gear: Gear,
    val suitability: Suitability,
    val headline: String,
    val settings: List<Setting>,
    val tips: List<String>
)

data class PhotoPlan(
    val surfaceBrightness: Double?,
    val summary: List<String>,
    val warnings: List<String>,
    val gear: List<GearAdvice>,
    val visibility: Visibility
)

/**
 * Génère des conseils d'observation / d'astrophotographie à partir des propriétés de l'objet
 * (type, magnitude, taille angulaire, déclinaison) et des conditions de la nuit (Lune, hauteur).
 * Il s'agit de recommandations indicatives issues des règles usuelles (NPF, échantillonnage, etc.).
 */
object AstroPhotoAdvisor {
    // Capteur APS-C de référence : 23,5 x 15,6 mm, pixels de 3,9 µm.
    private const val SENSOR_W = 23.5
    private const val SENSOR_H = 15.6
    private const val PIXEL_UM = 3.9

    fun surfaceBrightness(o: SkyObject): Double? {
        val m = o.mag ?: return null
        if (o.majorArcmin <= 0.0) return null
        val minor = if (o.minorArcmin > 0) o.minorArcmin else o.majorArcmin
        val areaArcsec2 = PI / 4.0 * o.majorArcmin * 60.0 * minor * 60.0
        return m + 2.5 * log10(areaArcsec2)
    }

    /** Distance focale (mm) pour que la plus grande dimension remplisse ~45 % du côté long d'un capteur APS-C. */
    fun idealFocal(sizeArcmin: Double): Double {
        val deg = max(sizeArcmin / 60.0, 0.02) / 0.45
        return SENSOR_W / (2 * tan(deg * DEG / 2))
    }

    private fun fov(focal: Double) = 2 * atan(SENSOR_W / (2 * focal)) * RAD
    private fun f(v: Double, d: Int = 0) = String.format(java.util.Locale.FRANCE, "%.${d}f", v)
    private fun fmtSeconds(s: Double): String = when {
        s < 1.0 -> "1/${(1 / s).roundToInt().coerceAtLeast(1)} s"
        s < 100 -> "${s.roundToInt()} s"
        else -> "${(s / 60).let { f(it, 1) }} min"
    }
    private fun fmtHours(h: Double): String = when {
        h < 1 -> "${(h * 60).roundToInt()} min"
        else -> "${f(h, 1)} h"
    }

    /** Règle NPF (secondes) pour une pose sans suivi. */
    fun npf(focalMm: Double, aperture: Double, pixelUm: Double, decDeg: Double): Double =
        (35 * aperture + 30 * pixelUm) / (focalMm * max(cos(decDeg * DEG), 0.2))

    fun plan(obj: SkyObject, vis: Visibility, latDeg: Double): PhotoPlan {
        val dec = obj.decDeg
        val sb = surfaceBrightness(obj)
        val size = max(obj.majorArcmin, 0.0)
        val warnings = ArrayList<String>()
        val summary = ArrayList<String>()
        val ideal = idealFocal(max(size, 1.0))
        val mag = obj.mag ?: 99.0

        // ---- contexte
        if (obj.type == ObjType.SUN) warnings += "⚠ NE JAMAIS regarder le Soleil sans filtre solaire certifié (ISO 12312-2 / film Baader) devant l'instrument. Risque de cécité immédiate."
        if (vis.neverRises) warnings += "Cet objet ne se lève jamais à votre latitude."
        else if (vis.altNow < 0 && obj.type != ObjType.CONSTELLATION) warnings += "Actuellement sous l'horizon (${f(vis.altNow)}°)."
        else if (vis.altNow < 30 && vis.altNow >= 0) warnings += "Basse sur l'horizon (${f(vis.altNow)}°) : turbulence et extinction atmosphérique, attendez qu'elle dépasse 30°."
        val moonUp = vis.moonAltNow > 0 && obj.type != ObjType.MOON
        if (moonUp && vis.moonIllumination > 0.4 && vis.moonSeparationDeg < 50 && obj.type.deepSky) {
            warnings += "La Lune (${f(vis.moonIllumination * 100)} % éclairée) est à ${f(vis.moonSeparationDeg)}° de l'objet : le fond de ciel sera lumineux. Préférez des filtres à bande étroite ou une autre nuit."
        } else if (vis.moonIllumination > 0.7 && vis.moonAltNow > 0 && obj.type.deepSky) {
            warnings += "Pleine Lune dans le ciel : mauvaise nuit pour les objets faibles du ciel profond."
        }
        if (vis.sunAltNow > -12 && obj.type.deepSky) warnings += "Il ne fait pas encore (ou plus) nuit noire : attendez que le Soleil soit à plus de 12° sous l'horizon."

        summary += when {
            vis.circumpolar -> "Circumpolaire à votre latitude : visible toute la nuit, toute l'année."
            vis.neverRises -> "Invisible depuis votre latitude."
            else -> "Culmine à ${f(vis.maxAltitudeYear)}° au-dessus de l'horizon à votre latitude."
        }
        vis.bestMonths?.let { summary += "Meilleure période d'observation en soirée : $it." }
        if (vis.windowStartMillis != null) summary += "Fenêtre d'imagerie : ${VisibilityCalc.formatTime(vis.windowStartMillis)}–${VisibilityCalc.formatTime(vis.windowEndMillis)} (≈ ${fmtHours(vis.windowHours)} avec l'objet à plus de 30° en pleine nuit)."
        if (sb != null) summary += "Brillance surfacique ≈ ${f(sb, 1)} mag/arcsec² (${when { sb < 20.5 -> "brillant, facile"; sb < 22.5 -> "moyen"; sb < 24 -> "faible, nécessite un ciel noir"; else -> "très faible" }})."
        if (size > 0) summary += "Taille apparente ≈ ${sizeText(size)} (la Pleine Lune mesure 31′)."

        val gear = when (obj.type) {
            ObjType.SUN, ObjType.MOON, ObjType.PLANET -> solarSystemGear(obj, vis, dec)
            ObjType.CONSTELLATION -> constellationGear(obj, dec)
            ObjType.STAR -> starGear(obj, dec)
            ObjType.BLACK_HOLE -> blackHoleGear(obj, vis, dec, sb, size, ideal, mag)
            else -> deepSkyGear(obj, vis, dec, sb, size, ideal, mag)
        }
        return PhotoPlan(sb, summary, warnings, gear, vis)
    }

    fun sizeText(arcmin: Double): String = when {
        arcmin >= 60 -> "${f(arcmin / 60, 1)}°"
        arcmin >= 1 -> "${f(arcmin, 1)}′"
        else -> "${f(arcmin * 60, 0)}″"
    }

    // ---------------------------------------------------------------- ciel profond
    private data class Scope(val name: String, val focal: Double, val aperture: Double)
    private val SCOPES = listOf(
        Scope("lunette apochromatique 72 mm f/6 (≈ 430 mm)", 430.0, 72.0),
        Scope("lunette apochromatique 80 mm f/6 (≈ 480 mm)", 480.0, 80.0),
        Scope("lunette 102 mm f/7 (≈ 714 mm)", 714.0, 102.0),
        Scope("Newton 150/750 f/5", 750.0, 150.0),
        Scope("Newton 200/1000 f/5", 1000.0, 200.0),
        Scope("Schmidt-Cassegrain 8\" + réducteur f/6,3 (≈ 1260 mm)", 1260.0, 203.0),
        Scope("Schmidt-Cassegrain 8\" f/10 (2032 mm)", 2032.0, 203.0),
        Scope("Schmidt-Cassegrain 11\" f/10 (2800 mm)", 2800.0, 279.0)
    )

    private fun deepSkyGear(o: SkyObject, vis: Visibility, dec: Double, sb: Double?, size: Double, ideal: Double, mag: Double): List<GearAdvice> {
        val nebula = o.type.isNebula
        val emission = o.type == ObjType.EMISSION_NEBULA || o.type == ObjType.PLANETARY_NEBULA || o.type == ObjType.SUPERNOVA_REMNANT ||
            (o.type == ObjType.NEBULA)
        val faint = (sb ?: 21.0) > 22.5 || mag > 9
        val veryFaint = (sb ?: 21.0) > 24 || mag > 11
        val list = ArrayList<GearAdvice>()

        // intégration totale suggérée (APN, ciel Bortle 4-5)
        val baseHours = when {
            sb == null -> 2.0
            sb < 19.5 -> 1.0
            sb < 21.0 -> 2.0
            sb < 22.5 -> 3.5
            sb < 24.0 -> 6.0
            else -> 10.0
        }
        val filterAdvice = when (o.type) {
            ObjType.EMISSION_NEBULA, ObjType.SUPERNOVA_REMNANT -> "Filtre bi-bande Hα/OIII (ex. L-eNhance, NBZ) ou Hα seul ; sinon filtre anti-pollution lumineuse (L-Pro, CLS)."
            ObjType.PLANETARY_NEBULA -> "Filtre OIII ou bi-bande Hα/OIII : les nébuleuses planétaires émettent surtout dans l'OIII (500,7 nm)."
            ObjType.NEBULA -> "Filtre bi-bande Hα/OIII si l'objet est en émission ; sinon aucun filtre."
            ObjType.REFLECTION_NEBULA, ObjType.DARK_NEBULA -> "Pas de filtre à bande étroite (lumière réfléchie large bande). Un filtre anti-pollution léger (L-Pro) est utile en ville. Ciel noir impératif."
            ObjType.GALAXY -> "Aucun filtre à bande étroite : large bande uniquement (filtre anti-pollution type CLS/L-Pro en ciel urbain, UV/IR-cut sur APN modifié)."
            else -> "Aucun filtre nécessaire (amas = étoiles) ; un UV/IR-cut évite les halos bleus des étoiles."
        }

        // --- smartphone
        run {
            val f = 6.5 // mm réels (module principal)
            val exp = npf(f, 1.8, 1.2, dec).coerceIn(5.0, 30.0)
            val ok = size > 120 || mag < 4.5
            list += GearAdvice(
                Gear.PHONE,
                if (o.type == ObjType.GALAXY && mag < 5 && sb != null && sb < 23.5) Suitability.GOOD else if (ok) Suitability.POSSIBLE else Suitability.NO,
                if (ok) "Un smartphone récent peut révéler cet objet sous un ciel noir, mais sans détails fins."
                else "Trop petit/faible pour un smartphone : l'objet apparaîtra au mieux comme un point flou.",
                listOf(
                    Setting("Mode", "Nuit / astrophoto ou Pro (manuel)"),
                    Setting("Pose", "${fmtSeconds(exp)} à 30 s (selon l'appareil)"),
                    Setting("ISO", "1600 – 3200"),
                    Setting("Mise au point", "Manuelle sur l'infini (∞) ou sur une étoile brillante"),
                    Setting("Balance des blancs", "3800 – 4200 K"),
                    Setting("Empilement", "20 – 60 images + logiciel (Sequator, Siril)")
                ),
                listOf(
                    "Trépied indispensable, déclencheur retardé de 2 s ou télécommande.",
                    "Capturez en RAW/DNG si disponible. Désactivez le flash et le HDR.",
                    "Utilisez l'objectif principal (pas l'ultra grand-angle, plus bruité)."
                )
            )
        }

        // --- reflex sur trépied fixe
        run {
            val focal = ideal.coerceIn(14.0, 200.0)
            val exp = npf(focal, 2.8, PIXEL_UM, dec)
            val fits = ideal in 12.0..260.0
            val suit = when {
                !fits -> Suitability.NO
                veryFaint -> Suitability.POOR
                faint -> Suitability.POSSIBLE
                else -> Suitability.GOOD
            }
            val n = (baseHours * 3600 / exp).roundToInt().coerceIn(30, 1500)
            list += GearAdvice(
                Gear.DSLR_TRIPOD, suit,
                if (!fits) "L'objet est trop petit (${sizeText(size)}) pour un objectif photo classique sans suivi : il resterait minuscule."
                else "Focale ≈ ${f(focal)} mm pour cadrer l'objet (champ ≈ ${f(fov(focal), 1)}° sur APS-C). Les poses sont courtes, il faut empiler beaucoup d'images.",
                listOf(
                    Setting("Focale conseillée", "${f(focal)} mm (APS-C) / ${f(focal * 1.5)} mm (plein format)"),
                    Setting("Ouverture", "f/2,8 (ou f/4 pour des étoiles plus nettes)"),
                    Setting("Pose max sans filé (NPF)", fmtSeconds(exp)),
                    Setting("ISO", "1600 – 3200"),
                    Setting("Nombre d'images", "≈ $n × ${fmtSeconds(exp)} (≈ ${fmtHours(n * exp / 3600)})"),
                    Setting("Format", "RAW + darks, offsets, flats")
                ),
                listOf(
                    "Visez la mise au point avec le Live View grossi ×10 sur une étoile brillante (masque de Bahtinov conseillé).",
                    "Empilez avec Siril, DeepSkyStacker ou Astro Pixel Processor.",
                    filterAdvice
                )
            )
        }

        // --- suiveur
        run {
            val focal = ideal.coerceIn(35.0, 400.0)
            val fits = ideal in 28.0..480.0
            val sub = (7000.0 / focal).coerceIn(30.0, 300.0)
            val iso = if (nebula) "800 – 1600" else "800"
            val n = (baseHours * 3600 / sub).roundToInt().coerceAtLeast(10)
            list += GearAdvice(
                Gear.DSLR_TRACKER,
                when {
                    !fits && ideal > 480 -> Suitability.POOR
                    !fits -> Suitability.POSSIBLE
                    veryFaint -> Suitability.GOOD
                    else -> Suitability.EXCELLENT
                },
                if (ideal > 480) "Objet petit (${sizeText(size)}) : même à 400 mm le résultat reste modeste ; un télescope est plus adapté."
                else "Combinaison très efficace : ${f(focal)} mm suivi → poses de ${fmtSeconds(sub)} sans filé, bon rendu en grand champ.",
                listOf(
                    Setting("Focale conseillée", "${f(focal)} mm (APS-C)"),
                    Setting("Ouverture", "f/2,8 – f/4"),
                    Setting("Pose unitaire", "${fmtSeconds(sub)} (réduire si les étoiles s'allongent)"),
                    Setting("ISO", iso),
                    Setting("Nombre d'images", "≈ $n × ${fmtSeconds(sub)} (≈ ${fmtHours(baseHours)} cumulées)"),
                    Setting("Alignement polaire", "Soigné (polarscope / app type PS Align) — précision < 5′")
                ),
                listOf(
                    "Vérifiez l'alignement polaire avant chaque séance : c'est lui qui limite la pose unitaire.",
                    filterAdvice,
                    "Prenez 20+ darks, 20+ flats et 50 offsets/bias pour un fond propre."
                )
            )
        }

        // --- télescope
        run {
            val cand = SCOPES.minByOrNull { abs(ln(it.focal / ideal)) }!!
            val pxScale = 206.265 * PIXEL_UM / cand.focal
            val fovLong = fov(cand.focal)
            val tooSmall = size < 1.0
            val sub = when {
                emission && !veryFaint && nebula -> 180.0
                else -> if (cand.focal > 1500) 120.0 else 180.0
            }
            val guiding = cand.focal > 600
            val n = (baseHours * 3600 / sub).roundToInt().coerceAtLeast(10)
            list += GearAdvice(
                Gear.SCOPE,
                when {
                    tooSmall && mag > 11 -> Suitability.POSSIBLE
                    abs(ln(cand.focal / ideal)) < 0.5 -> Suitability.EXCELLENT
                    else -> Suitability.GOOD
                },
                "Instrument conseillé : ${cand.name}. Champ ≈ ${f(fovLong, 1)}° × ${f(fovLong * SENSOR_H / SENSOR_W, 1)}° avec un APN APS-C, échelle ≈ ${f(pxScale, 2)}″/pixel${if (pxScale < 0.8) " (suréchantillonné : le ciel local limite à 1,5–2″, préférez un réducteur ou le binning)" else ""}.",
                listOf(
                    Setting("Monture", "Équatoriale GoTo (EQ5/HEQ5/AM5) ${if (guiding) "+ autoguidage (lunette guide + caméra)" else "(autoguidage conseillé)"}"),
                    Setting("Pose unitaire", "${fmtSeconds(sub)} ; ISO 800 (APN) ou gain unité (caméra CMOS refroidie)"),
                    Setting("Intégration totale", "≈ ${fmtHours(baseHours)} (${n} poses de ${fmtSeconds(sub)})"),
                    Setting("Température capteur", "−10 °C (caméra refroidie)"),
                    Setting("Pixel scale cible", "1 – 2 ″/pixel"),
                    Setting("Mise au point", "Masque de Bahtinov ou autofocus (FWHM minimale)")
                ),
                listOf(
                    filterAdvice,
                    "Cadrez avec Stellarium / Telescopius pour vérifier le champ avant de partir.",
                    "Pour la galaxie ou la nébuleuse faible, visez 4 h et plus sur plusieurs nuits : le signal/bruit croît en √(temps)."
                )
            )
        }

        // --- visuel
        run {
            val sbv = sb ?: 20.0
            val trueFov = max(size / 60.0 * 1.6, 0.3)
            val mag52 = (52.0 / trueFov).coerceIn(20.0, 250.0)
            val needed = when {
                mag <= 5.5 && sbv <= 23.0 -> "œil nu (ciel très noir)"
                mag <= 8.5 && sbv <= 23.5 -> "jumelles 10×50"
                mag <= 10.5 && sbv <= 24.5 -> "télescope de 114 – 150 mm"
                mag <= 12.5 -> "télescope de 200 – 250 mm"
                else -> "télescope ≥ 300 mm (objet très difficile)"
            }
            val suit = when {
                mag <= 5.5 && sbv <= 23.0 -> Suitability.EXCELLENT
                mag <= 10.5 -> Suitability.GOOD
                else -> Suitability.POSSIBLE
            }
            list += GearAdvice(
                Gear.VISUAL, suit,
                "Instrument minimal conseillé : $needed.",
                listOf(
                    Setting("Grossissement", "≈ ×${f(mag52)} (champ apparent de l'oculaire 52°)"),
                    Setting("Pupille de sortie", "4 – 6 mm pour les objets étendus"),
                    Setting("Ciel", if (faint) "Bortle ≤ 4 vivement conseillé" else "Tolère un ciel de banlieue (Bortle 5–6)"),
                    Setting("Adaptation à l'obscurité", "20 – 30 min sans lumière blanche (lampe rouge)")
                ),
                listOf(
                    "Utilisez la vision décalée : regardez légèrement à côté de l'objet pour le voir plus nettement.",
                    if (nebula && o.type != ObjType.REFLECTION_NEBULA) "Un filtre UHC ou OIII améliore nettement les nébuleuses en émission au télescope." else "Un ciel sombre améliore davantage le contraste que n'importe quel accessoire."
                )
            )
        }
        return list
    }

    // ---------------------------------------------------------------- constellation
    private fun constellationGear(o: SkyObject, dec: Double): List<GearAdvice> {
        val ext = o.majorArcmin / 60.0
        val focalNeeded = SENSOR_W / (2 * tan(ext * 1.15 * DEG / 2))
        val focalLabel = if (focalNeeded < 14) "ultra grand-angle (< 14 mm) ou mosaïque" else "${f(focalNeeded.coerceAtLeast(14.0))} mm"
        val phoneFits = ext < 70
        return listOf(
            GearAdvice(Gear.PHONE, if (phoneFits) Suitability.EXCELLENT else Suitability.GOOD,
                "Étendue ≈ ${f(ext)}° : ${if (phoneFits) "tient dans le champ du module principal (≈ 70°)." else "préférez l'ultra grand-angle ou un panorama."}",
                listOf(Setting("Mode", "Nuit / Pro"), Setting("Pose", "15 – 30 s"), Setting("ISO", "1600 – 3200"), Setting("Mise au point", "Infini manuel"), Setting("Format", "RAW si possible")),
                listOf("Posez le téléphone sur un support stable ou un trépied, retardateur 2 s.", "Évitez les lampadaires dans le champ.")),
            GearAdvice(Gear.DSLR_TRIPOD, Suitability.EXCELLENT,
                "Focale ≈ $focalLabel sur APS-C pour cadrer toute la constellation.",
                listOf(Setting("Focale", focalLabel), Setting("Ouverture", "f/2,8"),
                    Setting("Pose", "${fmtSeconds(npf(focalNeeded.coerceIn(10.0, 50.0), 2.8, PIXEL_UM, dec))} (règle NPF)"),
                    Setting("ISO", "3200 – 6400"), Setting("Empilement", "20 – 50 images pour réduire le bruit")),
                listOf("Faites le point sur une étoile brillante en Live View.", "Pour la Voie lactée autour, ajoutez un filtre anti-pollution léger.")),
            GearAdvice(Gear.DSLR_TRACKER, Suitability.GOOD,
                "Un suiveur permet des poses de 1 – 3 min à 35 mm : étoiles fines, nébulosités de la constellation révélées.",
                listOf(Setting("Focale", "24 – 50 mm"), Setting("Pose", "90 – 180 s"), Setting("ISO", "800 – 1600"), Setting("Ouverture", "f/2,8 – f/4")),
                listOf("Utilisez un ciel noir et enchaînez 30+ poses.")),
            GearAdvice(Gear.VISUAL, Suitability.EXCELLENT,
                "À l'œil nu : repérez les étoiles principales, puis balayez aux jumelles.",
                listOf(Setting("Instrument", "œil nu, puis jumelles 7×50 ou 10×50"), Setting("Aide", "Cette application, ou lampe rouge + carte du ciel")),
                listOf("Les amas et nébuleuses de la constellation sont listés dans la vue ciel."))
        )
    }

    // ---------------------------------------------------------------- trou noir
    private fun blackHoleGear(o: SkyObject, vis: Visibility, dec: Double, sb: Double?, size: Double, ideal: Double, mag: Double): List<GearAdvice> {
        val intro = "Un trou noir est invisible : on photographie son environnement (${o.facts.firstOrNull { it.first == "Ce que l'on peut observer" }?.second ?: "objet associé"})"
        if (o.mag == null) {
            return listOf(
                GearAdvice(Gear.DSLR_TRACKER, Suitability.GOOD, "$intro. Visez la région du ciel où il se trouve en champ large.",
                    listOf(Setting("Focale", "35 – 85 mm"), Setting("Pose", "60 – 120 s"), Setting("ISO", "1600"), Setting("Ouverture", "f/2,8"), Setting("Empilement", "30+ images")),
                    listOf("Le trou noir n'apparaîtra pas : seul le champ stellaire environnant.")),
                GearAdvice(Gear.VISUAL, Suitability.NO, "Aucun objet observable directement : repérez la direction et imaginez la scène.",
                    listOf(Setting("Instrument", "jumelles pour situer le champ")), emptyList())
            )
        }
        // objet associé visible : réutilise les conseils du ciel profond (galaxie hôte) ou d'une étoile faible
        val host = if (size >= 1.0) o.copy(type = ObjType.GALAXY) else o.copy(type = ObjType.OPEN_CLUSTER, majorArcmin = 1.0, minorArcmin = 1.0)
        val base = deepSkyGear(host, vis, dec, surfaceBrightness(host), max(size, 1.0), idealFocal(max(size, 1.0)), mag)
        return listOf(GearAdvice(Gear.VISUAL, Suitability.NO, "$intro.", listOf(Setting("Remarque", "Le trou noir lui-même ne peut être vu avec aucun instrument optique")), emptyList())) +
            base.filter { it.gear != Gear.VISUAL }.map { it.copy(headline = it.headline) } +
            base.filter { it.gear == Gear.VISUAL }
    }

    // ---------------------------------------------------------------- étoile
    private fun starGear(o: SkyObject, dec: Double): List<GearAdvice> = listOf(
        GearAdvice(Gear.PHONE, Suitability.GOOD, "Visible sur n'importe quelle photo de nuit ; seules les étoiles brillantes ressortent.",
            listOf(Setting("Mode", "Nuit"), Setting("Pose", "10 – 20 s"), Setting("ISO", "1600")), listOf("Cadrez la constellation entière pour retrouver l'étoile.")),
        GearAdvice(Gear.DSLR_TRIPOD, Suitability.GOOD, "Pour des étoiles colorées, défocalisez légèrement ou prenez une courte pose sous-exposée.",
            listOf(Setting("Focale", "50 – 135 mm"), Setting("Pose", fmtSeconds(npf(85.0, 2.8, PIXEL_UM, dec))), Setting("ISO", "800 – 1600"), Setting("Ouverture", "f/2,8")),
            listOf("Les étoiles très brillantes saturent vite : sous-exposez pour conserver leur couleur.")),
        GearAdvice(Gear.SCOPE, Suitability.POSSIBLE, "Utile pour les étoiles doubles : grossissement ×100 ou plus, ciel stable.",
            listOf(Setting("Grossissement", "×100 – ×200"), Setting("Instrument", "lunette 80 mm ou télescope 150 mm")), listOf("Choisissez une nuit de bonne turbulence (seeing).")),
        GearAdvice(Gear.VISUAL, Suitability.EXCELLENT, "Observable à l'œil nu et aux jumelles.",
            listOf(Setting("Instrument", "œil nu"), Setting("Astuce", "Comparez les couleurs : bleutées (chaudes) ou orangées (froides)")), emptyList())
    )

    // ---------------------------------------------------------------- Soleil, Lune, planètes
    private fun solarSystemGear(o: SkyObject, vis: Visibility, dec: Double): List<GearAdvice> {
        val body = o.body!!
        val diam = o.majorArcmin * 60.0
        return when (body) {
            Body.SUN -> listOf(
                GearAdvice(Gear.PHONE, Suitability.POSSIBLE, "Uniquement avec un filtre solaire devant l'objectif (film Baader / lunettes d'éclipse). Jamais sans.",
                    listOf(Setting("Filtre", "film solaire ND 5.0 ou lunettes d'éclipse devant l'objectif"), Setting("Mode", "Pro, ISO 50 – 100"), Setting("Pose", "1/500 – 1/2000 s")),
                    listOf("Zoom ×3 – ×5 pour les taches solaires.", "Ne regardez jamais l'écran de visée pointé vers le Soleil sans filtre.")),
                GearAdvice(Gear.DSLR_TRIPOD, Suitability.GOOD, "Téléobjectif 200 – 600 mm avec filtre solaire.",
                    listOf(Setting("Filtre", "film solaire densité 5 (ND 100 000)"), Setting("ISO", "100"), Setting("Ouverture", "f/8"), Setting("Pose", "1/1000 – 1/4000 s")), listOf("Le Soleil mesure ≈ 32′ (le disque remplit ~ 1 mm par 100 mm de focale sur APS-C).")),
                GearAdvice(Gear.SCOPE, Suitability.EXCELLENT, "Lunette 60 – 100 mm filtrée en lumière blanche, ou lunette Hα dédiée pour les protubérances.",
                    listOf(Setting("Filtre", "Film Baader (lumière blanche) ou Lunt/Coronado (Hα)"), Setting("Pose", "1/500 – 1/2000 s (ou vidéo 1000 images)"), Setting("Empilement", "AutoStakkert!")), listOf("Fixez le filtre solidement : il ne doit pas pouvoir tomber.")),
                GearAdvice(Gear.PLANETARY, Suitability.GOOD, "Vidéo courte (30 s) en lumière blanche filtrée, puis empilement des meilleures images.",
                    listOf(Setting("Cadence", "30 – 60 i/s"), Setting("Pose", "0,5 – 3 ms")), listOf("Idéal en milieu de matinée, quand l'air est calme.")),
                GearAdvice(Gear.VISUAL, Suitability.POSSIBLE, "Observation par projection ou filtre homologué uniquement.",
                    listOf(Setting("Instrument", "lunette filtrée / lunettes d'éclipse")), listOf("Danger : voir l'avertissement ci-dessus."))
            )
            Body.MOON -> listOf(
                GearAdvice(Gear.PHONE, Suitability.GOOD, "La Lune est lumineuse : désactivez le mode nuit, sous-exposez, utilisez le zoom.",
                    listOf(Setting("Mode", "Pro / manuel"), Setting("ISO", "50 – 100"), Setting("Pose", "1/500 – 1/1000 s (gibbeuse/pleine) ; 1/60 – 1/250 s (croissant)"), Setting("Zoom", "optique ×3 – ×10, trépied"), Setting("Exposition", "−1 à −2 EV")),
                    listOf("Faites le point en touchant la Lune, verrouillez AF/AE.", "Avec un télescope : photo afocale, téléphone collé à l'oculaire (support).")),
                GearAdvice(Gear.DSLR_TRIPOD, Suitability.EXCELLENT, "Un téléobjectif 300 – 600 mm sur APS-C remplit environ la moitié du cadre.",
                    listOf(Setting("Règle", "Looney 11 : f/11, 1/ISO"), Setting("Exemple", "f/8 – f/11, ISO 100, 1/250 – 1/500 s"), Setting("Mise au point", "Live View ×10 sur un cratère du terminateur"), Setting("Empilement", "10 – 20 images (Registax/AutoStakkert)")), listOf("La meilleure texture se voit sur le terminateur (ombre/lumière).")),
                GearAdvice(Gear.SCOPE, Suitability.EXCELLENT, "Mosaïque en 4 – 12 panneaux avec lunette 80 mm ou Newton 200 mm.",
                    listOf(Setting("Focale", "700 – 1500 mm"), Setting("Pose", "1/100 – 1/800 s ISO 100"), Setting("Filtre", "Gris neutre variable ou polarisant pour la pleine Lune")), listOf("La monture n'a pas besoin d'être précise : les poses sont courtes.")),
                GearAdvice(Gear.PLANETARY, Suitability.EXCELLENT, "Vidéo de 1 000 – 3 000 images, empilement et ondelettes (Registax).",
                    listOf(Setting("Focale", "1500 – 3000 mm (Barlow ×2)"), Setting("Pose", "2 – 8 ms"), Setting("Gain", "faible"), Setting("Logiciels", "SharpCap/FireCapture → AutoStakkert! → Registax")), listOf("Capturez par temps calme ; le seeing est le facteur limitant.")),
                GearAdvice(Gear.VISUAL, Suitability.EXCELLENT, "Splendide aux jumelles ; au télescope, ×60 – ×150.",
                    listOf(Setting("Instrument", "jumelles / n'importe quel télescope"), Setting("Filtre", "Filtre lunaire ND 13 % pour la pleine Lune")), listOf("Phase actuelle : ${vis.moonPhaseName} (${f(vis.moonIllumination * 100)} % éclairée)."))
            )
            else -> {
                val big = diam >= 30
                val barlow = if (diam >= 30) "×2 – ×3" else "×3 – ×5"
                val focalNeeded = (SENSOR_W / (2 * tan(max(diam * 8 / 3600, 0.01) * DEG / 2))) // planète = 1/8 du champ
                val details = when (body) {
                    Body.JUPITER -> "bandes nuageuses, Grande Tache Rouge, 4 lunes galiléennes dès 8× au jumelles"
                    Body.SATURN -> "anneaux (inclinaison variable), division de Cassini à partir de 100 mm, Titan"
                    Body.MARS -> "calottes polaires et albédos ; surtout autour de l'opposition (tous les 26 mois)"
                    Body.VENUS -> "phases (visible aux jumelles), nuages uniformes ; essayez l'UV ou l'IR"
                    Body.MERCURY -> "phases ; toujours près de l'horizon, observer au crépuscule"
                    else -> "petit disque verdâtre/bleuté, nécessite un télescope"
                }
                listOf(
                    GearAdvice(Gear.PHONE, if (diam > 30) Suitability.POSSIBLE else Suitability.POOR,
                        "Un smartphone montre ${o.name} comme un point lumineux (disque ≈ ${f(diam)}″). Utile pour situer la planète ou photographier une conjonction.",
                        listOf(Setting("Mode", "Pro, ISO 100 – 400"), Setting("Pose", "1/4 – 2 s (conjonction avec la Lune : 1/2 – 5 s)"), Setting("Zoom", "×3 – ×5")), listOf("Au télescope, la photo afocale (téléphone sur l'oculaire) donne des résultats corrects sur Jupiter et la Lune.")),
                    GearAdvice(Gear.DSLR_TRIPOD, Suitability.POOR, "Sur trépied la planète reste un point : pratique pour les conjonctions et les paysages.",
                        listOf(Setting("Focale", "135 – 300 mm"), Setting("Pose", "1 – 4 s"), Setting("ISO", "400 – 800"), Setting("Ouverture", "f/4 – f/5,6")), emptyList()),
                    GearAdvice(Gear.SCOPE, Suitability.GOOD, "Avec un télescope de 150 – 250 mm, vous verrez $details.",
                        listOf(Setting("Focale équivalente nécessaire", "≈ ${f(focalNeeded)} mm (APS-C)"), Setting("Barlow", barlow), Setting("Monture", "GoTo ou azimutale suiveuse")), listOf("Laissez le télescope se mettre en température 30 min avant d'observer.")),
                    GearAdvice(Gear.PLANETARY, Suitability.EXCELLENT,
                        "La méthode reine : vidéo à haute cadence puis empilement, jusqu'à ${if (big) "les détails fins des nuages" else "la forme du disque"}.",
                        listOf(
                            Setting("Caméra", "Planétaire couleur ou mono + roue à filtres (ASI224, ASI462, ASI678)"),
                            Setting("Focale effective", "f/20 – f/30 (≈ 3000 – 6000 mm) ; ${barlow} Barlow"),
                            Setting("Pose", if (body == Body.JUPITER || body == Body.SATURN) "3 – 10 ms (Jupiter), 8 – 20 ms (Saturne)" else "5 – 20 ms"),
                            Setting("Cadence / durée", "100 – 200 i/s ; 60 – 120 s (Jupiter : 60 s max, rotation rapide)"),
                            Setting("Gain", "50 – 70 % ; histogramme à 60 – 70 %"),
                            Setting("Filtres", "Luminance IR-pass 685 nm (turbulence), RGB, ADC si hauteur < 50°"),
                            Setting("Traitement", "PIPP → AutoStakkert!4 (top 10 – 25 %) → RegiStax / WaveSharp → Photoshop/GIMP")
                        ),
                        listOf("Capturez quand la planète est le plus haut (méridien).", "Le seeing prime sur l'ouverture : choisissez les nuits calmes.")),
                    GearAdvice(Gear.VISUAL, Suitability.EXCELLENT, "Visible à l'œil nu (${if ((o.mag ?: 9.0) < 6) "mag ${f(o.mag ?: 0.0, 1)}" else "non"}). Détails : $details.",
                        listOf(Setting("Grossissement", if (big) "×120 – ×250" else "×60 – ×150"), Setting("Instrument", "lunette 80 mm ou télescope 150 mm+"), Setting("Filtres", "Filtres de couleur #80A (bleu) pour Jupiter, #21 (orange) pour Mars")), emptyList())
                )
            }
        }
    }
}
