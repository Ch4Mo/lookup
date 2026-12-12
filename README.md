# SkyGuide — guide du ciel et d'astrophotographie pour Android

Pointez votre téléphone vers le ciel : l'application affiche en temps réel les étoiles, les
constellations, les objets du ciel profond (Messier, NGC/IC), le Soleil, la Lune et les planètes
correspondant à la direction visée. Touchez un objet pour obtenir sa fiche : description,
**photos réelles** (NASA, Wikimedia Commons) et **conseils d'astrophotographie** pour votre matériel.

## Fonctionnalités

- **Vue ciel temps réel** : capteur de rotation (accéléromètre + gyroscope + magnétomètre), correction de
  la déclinaison magnétique, projection rectilinéaire, pincer pour zoomer (6°–100°).
  Option **caméra** en fond (le champ de vision est déduit des caractéristiques du capteur).
- **Catalogue embarqué (hors-ligne)** : 5 044 étoiles jusqu'à la magnitude 6 (493 nommées), 89
  constellations avec leurs lignes, ~1 300 objets du ciel profond (≈ 106 Messier, galaxies, amas,
  nébuleuses…), plus Soleil, Lune et planètes calculés en direct.
- **Détection** : l'objet le plus proche du réticule est proposé en bas de l'écran ; un tap sur
  n'importe quel objet ou ligne de constellation ouvre sa fiche.
- **Recherche + guidage** : cherchez « M31 », « Jupiter », « Orion »… une flèche vous indique
  dans quelle direction tourner.
- **Fiche objet** : texte Wikipédia (français, sinon anglais), caractéristiques, position actuelle,
  lever / culmination / coucher, phase et position de la Lune, galerie de photos plein écran avec
  crédit et lien vers la source.
- **Astrophotographie** : pour chaque objet, six profils de matériel (smartphone, reflex sur trépied,
  reflex + suiveur, télescope + monture équatoriale, caméra planétaire, visuel) avec focale, pose (règle
  NPF), ISO, nombre d'images, filtres, instrument conseillé, échelle en ″/pixel, fenêtre d'imagerie de
  la nuit, impact de la Lune, meilleurs mois… et avertissements (dont la sécurité solaire).

## Compiler

Prérequis : JDK 17+, SDK Android (plateforme 35).

```bash
export ANDROID_HOME=/chemin/vers/android-sdk
./gradlew assembleDebug          # APK : app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # tests unitaires (astronomie, projection, catalogue)
```

## Architecture

| Dossier | Rôle |
| --- | --- |
| `astro/` | Temps sidéral, précession, repères, éphémérides Soleil/Lune/planètes, visibilité |
| `data/` | Modèles, chargement du catalogue, clients Wikipédia / NASA |
| `advice/` | Moteur de conseils d'astrophotographie |
| `sensors/` | Orientation du téléphone et localisation |
| `ui/` | Rendu du ciel (Canvas Compose), fiche objet, recherche |
| `tools/build_catalog.py` | Régénère `app/src/main/assets` depuis le paquet npm `d3-celestial` |

Le calcul : chaque étoile est un vecteur J2000 ; à chaque image, la visée du téléphone (repère local
Est-Nord-Zénith) est convertie en J2000 via temps sidéral + latitude + précession, puis chaque objet est
projeté par produit scalaire. Aucun calcul par étoile de coordonnées horizontales n'est nécessaire.

## Données et licences

- Étoiles : Hipparcos / Yale Bright Star ; ciel profond : OpenNGC (CC-BY-SA 4.0) ; lignes et noms de
  constellations : via **d3-celestial** (BSD-3, Olaf Frohn).
- Textes : Wikipédia (CC-BY-SA). Photos : NASA Image and Video Library (domaine public en règle générale,
  vérifier le crédit) et Wikimedia Commons (licences variables, indiquées sur la page du fichier — l'app
  affiche un lien vers celle-ci).
- Éphémérides : éléments képlériens basse précision (P. Schlyter) : ≈ 1′ pour les planètes, ≈ 0,2° pour la
  Lune ; largement suffisant pour pointer, pas pour des occultations.

## Limites connues

- Photos et textes nécessitent Internet (mis en cache 12 h ensuite). Wikipédia limite les requêtes
  rapides : en cas de refus, un bouton « Réessayer » apparaît.
- La précision du pointage dépend de la boussole du téléphone : éloignez-vous des masses métalliques
  et calibrez en dessinant des « 8 ».
- Les conseils d'astrophotographie sont indicatifs (modèles simples) ; ajustez-les à votre ciel et matériel.
