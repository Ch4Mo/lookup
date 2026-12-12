package com.lookup.skyguide.data

import com.lookup.skyguide.astro.AstroMath

/**
 * Trous noirs connus (catalogue curé à la main). Un trou noir est invisible : la magnitude et la taille
 * décrivent l'objet observable associé (étoile compagne, galaxie hôte ou quasar), pas le trou noir lui-même.
 */
object BlackHoles {
    private fun bh(
        id: String, label: String, name: String, ra: Double, dec: Double, mag: Double?, sizeArcmin: Double,
        massSun: String, distance: String, kind: String, observable: String, wiki: List<String>, nasa: List<String>, con: String? = null
    ) = SkyObject(
        id = "BH:$id", name = name, subtitle = "$kind · $massSun", type = ObjType.BLACK_HOLE,
        raDeg = ra, decDeg = dec, vec = AstroMath.unitVector(ra, dec), mag = mag,
        majorArcmin = sizeArcmin, minorArcmin = sizeArcmin, constellation = con,
        wikiTitles = wiki, nasaQueries = nasa, shortLabel = label,
        aliases = listOf(label, id),
        facts = listOf("Masse" to massSun, "Distance" to distance, "Nature" to kind, "Ce que l'on peut observer" to observable)
    )

    val all: List<SkyObject> = listOf(
        bh("SgrA", "Sgr A*", "Sagittarius A*", 266.4168, -29.0078, null, 0.0, "≈ 4,3 millions de M☉", "≈ 26 000 années-lumière", "Trou noir supermassif (centre de la Voie lactée)",
            "Invisible en lumière visible (poussières). Le noyau de la Voie lactée se photographie dans la région dense du Sagittaire ; l'image du trou noir lui-même vient de l'Event Horizon Telescope (radio).", listOf("Sagittarius A*"), listOf("Milky Way black hole", "Sagittarius A*"), "Sgr"),
        bh("M87", "M87*", "Trou noir de M87", 187.7059, 12.3911, 8.6, 7.2, "≈ 6,5 milliards de M☉", "≈ 53 millions d'années-lumière", "Trou noir supermassif (premier photographié, 2019)",
            "Galaxie hôte M87 (mag 8,6) accessible aux petits télescopes ; son jet relativiste se capte en pose longue au télescope de 200 mm+.", listOf("M87*", "Messier 87"), listOf("M87 black hole", "Messier 87"), "Vir"),
        bh("CygX1", "Cyg X-1", "Cygnus X-1", 299.5903, 35.2016, 8.9, 0.0, "≈ 21 M☉", "≈ 7 200 années-lumière", "Trou noir stellaire (binaire X)",
            "On voit seulement son étoile compagne, la supergéante bleue HDE 226868 (mag 8,9) : jumelles ou petit télescope.", listOf("Cygnus X-1"), listOf("Cygnus X-1"), "Cyg"),
        bh("V404Cyg", "V404 Cyg", "V404 Cygni", 306.0160, 33.8673, 12.5, 0.0, "≈ 9 M☉", "≈ 7 800 années-lumière", "Trou noir stellaire (binaire X, éruptions)",
            "Étoile compagne faible (mag ≈ 12,5 au repos) ; elle s'éclaircit fortement lors des éruptions.", listOf("V404 Cygni"), listOf("V404 Cygni"), "Cyg"),
        bh("A0620", "A0620-00", "V616 Monocerotis (A0620-00)", 95.6854, -0.3458, null, 0.0, "≈ 6,6 M☉", "≈ 3 500 années-lumière", "Trou noir stellaire (binaire X)",
            "Compagne très faible (mag ≈ 18) : hors de portée d'un instrument d'amateur ordinaire.", listOf("V616 Monocerotis", "A0620-00"), listOf("A0620-00"), "Mon"),
        bh("GRS1915", "GRS 1915", "GRS 1915+105", 288.7981, 10.9458, null, 0.0, "≈ 12 M☉", "≈ 36 000 années-lumière", "Trou noir stellaire (microquasar)",
            "Quasi invisible en optique (extinction par la poussière) ; étudié en rayons X et radio.", listOf("GRS 1915+105"), listOf("GRS 1915+105"), "Aql"),
        bh("V4641", "V4641 Sgr", "V4641 Sagittarii", 274.84, -25.407, 13.7, 0.0, "≈ 6 M☉", "≈ 20 000 années-lumière", "Trou noir stellaire (binaire X)",
            "Compagne faible (mag ≈ 13,7).", listOf("V4641 Sagittarii"), listOf("V4641 Sagittarii"), "Sgr"),
        bh("GX339", "GX 339-4", "GX 339-4", 255.7058, -48.7897, 15.4, 0.0, "≈ 5 – 10 M☉", "≈ 26 000 années-lumière", "Trou noir stellaire (binaire X récurrente)",
            "Compagne très faible (mag > 15).", listOf("GX 339-4"), listOf("GX 339-4"), "Ara"),
        bh("LMCX1", "LMC X-1", "LMC X-1", 84.912, -69.7433, 14.5, 0.0, "≈ 11 M☉", "≈ 160 000 années-lumière", "Trou noir stellaire (Grand Nuage de Magellan)",
            "Compagne (mag ≈ 14,5) dans le Grand Nuage de Magellan.", listOf("LMC X-1"), listOf("LMC X-1"), "Dor"),
        bh("LMCX3", "LMC X-3", "LMC X-3", 84.7358, -64.0842, 17.0, 0.0, "≈ 7 M☉", "≈ 160 000 années-lumière", "Trou noir stellaire (Grand Nuage de Magellan)",
            "Compagne faible (mag ≈ 17).", listOf("LMC X-3"), listOf("LMC X-3"), "Dor"),
        bh("GaiaBH1", "Gaia BH1", "Gaia BH1", 262.171, -0.581, 13.8, 0.0, "≈ 9,6 M☉", "≈ 1 560 années-lumière", "Trou noir stellaire dormant (le plus proche connu, 2022)",
            "Seule l'étoile compagne de type solaire (mag ≈ 13,8) est visible ; le trou noir est détecté par son effet gravitationnel.", listOf("Gaia BH1"), listOf("Gaia BH1"), "Oph"),
        bh("M31", "M31*", "Trou noir central d'Andromède", 10.6849, 41.2691, 3.4, 190.0, "≈ 100 millions de M☉", "≈ 2,5 millions d'années-lumière", "Trou noir supermassif",
            "Noyau de la galaxie d'Andromède, visible à l'œil nu sous un ciel noir (mag 3,4 pour la galaxie).", listOf("Galaxie d'Andromède"), listOf("Andromeda Galaxy"), "And"),
        bh("CenA", "Cen A*", "Centaurus A", 201.3650, -43.0192, 6.8, 25.7, "≈ 55 millions de M☉", "≈ 12 millions d'années-lumière", "Trou noir supermassif (radiogalaxie)",
            "Galaxie NGC 5128 (mag 6,8) à la bande de poussière caractéristique ; très belle aux jumelles et au télescope (hémisphère sud).", listOf("Centaurus A"), listOf("Centaurus A"), "Cen"),
        bh("M106", "M106*", "Trou noir de M106 (NGC 4258)", 184.7396, 47.3039, 9.1, 18.6, "≈ 40 millions de M☉", "≈ 23 millions d'années-lumière", "Trou noir supermassif",
            "Galaxie spirale M106 (mag 9,1), accessible dès 100 mm d'ouverture.", listOf("Messier 106", "NGC 4258"), listOf("M106", "NGC 4258"), "CVn"),
        bh("M104", "M104*", "Trou noir du Sombrero (M104)", 189.9975, -11.6231, 8.0, 8.7, "≈ 1 milliard de M☉", "≈ 29 millions d'années-lumière", "Trou noir supermassif",
            "Galaxie du Sombrero (mag 8,0) et sa bande de poussière, au télescope de 100 mm+.", listOf("Galaxie du Sombrero", "Messier 104"), listOf("Sombrero Galaxy", "M104"), "Vir"),
        bh("NGC4889", "NGC 4889", "Trou noir de NGC 4889", 195.0338, 27.9769, 11.5, 2.8, "≈ 21 milliards de M☉", "≈ 308 millions d'années-lumière", "Trou noir ultramassif (amas de la Chevelure)",
            "Galaxie elliptique géante (mag 11,5) : télescope de 200 mm+ ou photo en pose longue.", listOf("NGC 4889"), listOf("NGC 4889", "Coma Cluster"), "Com"),
        bh("NGC1277", "NGC 1277", "Trou noir de NGC 1277", 49.9646, 41.5736, 14.7, 1.2, "≈ 17 milliards de M☉", "≈ 220 millions d'années-lumière", "Trou noir ultramassif",
            "Galaxie lenticulaire très faible (mag ≈ 14,7) : imagerie au télescope.", listOf("NGC 1277"), listOf("NGC 1277"), "Per"),
        bh("3C273", "3C 273", "Quasar 3C 273", 187.2779, 2.0524, 12.9, 0.3, "≈ 886 millions de M☉", "≈ 2,4 milliards d'années-lumière", "Trou noir supermassif actif (quasar)",
            "Le quasar le plus brillant du ciel (mag 12,9) : visible dans un télescope de 200 mm sous un ciel noir.", listOf("3C 273"), listOf("3C 273"), "Vir"),
        bh("OJ287", "OJ 287", "OJ 287", 133.7037, 20.1086, 14.0, 0.1, "≈ 18 milliards de M☉ (binaire de trous noirs)", "≈ 3,5 milliards d'années-lumière", "Blazar, système binaire de trous noirs",
            "Variable faible (mag 12 – 16) : imagerie ou photométrie au télescope.", listOf("OJ 287"), listOf("OJ 287"), "Cnc"),
        bh("TON618", "TON 618", "TON 618", 187.1040, 31.4771, 15.9, 0.1, "≈ 66 milliards de M☉", "≈ 10,4 milliards d'années-lumière", "Quasar hyper-lumineux, l'un des trous noirs les plus massifs connus",
            "Mag ≈ 15,9 : hors de portée visuelle, détectable par imagerie longue pose au télescope de 300 mm+.", listOf("TON 618"), listOf("TON 618"), "CVn")
    )
}
