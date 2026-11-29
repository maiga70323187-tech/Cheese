# Rétro-ingénierie fonctionnelle : de Toon Boom Harmony à PixelPro Anim (Android)

> Version 2.0.0 : le détail rubrique par rubrique du cahier des charges (inventaire Harmony 27.1 Premium) est dans [cahier-des-charges-couverture.md](cahier-des-charges-couverture.md).

## 1. Cadre et méthode

**Objectif :** reproduire sur Android, dans une application originale, les principes de travail d'un logiciel d'animation 2D professionnel de référence (Toon Boom Harmony).

**Méthode retenue : la rétro-ingénierie *fonctionnelle* (« boîte noire »).**

- On analyse ce que fait le logiciel du point de vue de l'animateur : concepts, flux de travail, comportements observables et documentés publiquement.
- On réimplémente ces comportements avec notre propre code, nos propres structures de données et notre propre interface.

**Ce qui n'a PAS été fait, et ne doit pas l'être :**

- aucune décompilation ni désassemblage de Harmony ;
- aucune réutilisation de code, d'icônes, de nom, de charte graphique ou de format de fichier propriétaire ;
- aucun contournement de licence.

Harmony est un logiciel commercial sous licence. Sa décompilation est interdite par son contrat de licence, et sa copie engagerait la responsabilité de l'auteur comme celle de l'institution. Les **idées** et **méthodes** d'animation (exposition, pelure d'oignon, interpolation par clés…) ne sont en revanche pas appropriables : elles font partie du savoir-faire du métier depuis l'animation traditionnelle.

## 2. Cartographie des concepts

| Concept professionnel (Harmony) | Rôle pour l'animateur | Implémentation dans PixelPro Anim | État |
|---|---|---|---|
| **Feuille d'exposition (X-sheet) / Timeline** | Organiser les dessins dans le temps, image par image | `TimelineView` : une ligne par calque, une colonne par image. ● début d'un dessin, ─ dessin maintenu | ✅ |
| **Exposition des dessins** (un dessin « tient » plusieurs images) | Animer « en deux » ou « en trois », économiser des dessins | `Layer.drawings : TreeMap<image, Dessin>`. Le dessin affiché est celui de la clé ≤ image courante (`floorEntry`). Boutons ⇥ +1 / ⇤ −1 | ✅ |
| **Calques de dessin** | Séparer personnage, décor, effets | `Layer` (visibilité, verrou, opacité, ordre, duplication) | ✅ |
| **Dessin vectoriel** | Lignes nettes à toute résolution, retouchables | Traits stockés en points (`Stroke`), rendus à la volée, lissage de saisie, pression du stylet | ✅ |
| **Séparation trait / remplissage** (peinture des zones fermées) | Colorier sans abîmer le trait | `Stroke.fillColor` distinct de `Stroke.color`. Outil 🪣 sur forme fermée | ✅ |
| **Palettes de couleurs** | Couleurs constantes d'un plan à l'autre (charte) | Palette enregistrée dans le projet, saisie hexadécimale, pipette | ✅ |
| **Pelure d'oignon (onion skin)** | Voir les dessins voisins pour garder le mouvement cohérent | Dessins précédents en rouge, suivants en vert, nombre réglable (0 à 5) | ✅ |
| **Pegs / clés de transformation** | Animer position, rotation, échelle par interpolation (animation « cut-out ») | `Layer.transforms : TreeMap<image, Transform>`, interpolation linéaire ou accélérée (*ease in-out*). Clé automatique avec l'outil ✥ | ✅ |
| **Pivot** | Point autour duquel tourne un élément | Pivot réglable par calque (Transfo. › mode Pivot) | ✅ |
| **Calque image / table lumineuse** | Rotoscopie, décors importés | Calque IMAGE importé de la galerie, opacité 60 % par défaut | ✅ |
| **Scène / caméra / résolution** | Cadre de diffusion | Formats 16:9, 9:16, 1:1, 4:5, 720p, cadence de 8 à 30 i/s, caméra animée | ✅ |
| **Rendu / export** | Livrer le film | MP4 H.264 natif (MediaCodec), séquence PNG (fond transparent possible), image unique | ✅ |
| **Annuler / rétablir** | Sécurité | Instantanés structurels (40 niveaux) | ✅ |
| Vue nodale (Node View) | Composer effets et hiérarchies | Remplacée par calques + modes de fusion + masques + effets | 🟡 |
| **Hiérarchie de pegs (parent/enfant)** | Rig de personnage (bras → avant-bras → main) | `Layer.parentId`, `Project.worldMatrix`, pivots réglables | ✅ |
| **Déformateurs (os)** | Plier des membres sans redessiner | `BoneDeformer` : os en chaîne, mélange pondéré | ✅ (os) |
| **Synchronisation labiale** | Associer bouches et phonèmes | Substitution de dessins nommés A–X, manuelle ou automatique (volume) | ✅ |
| **Son dans la timeline** | Caler l'animation sur la voix | Forme d'onde, décalage, lecture, mixage dans le MP4 | ✅ |
| **Multiplan / caméra** | Profondeur, travellings | Calque caméra animé + profondeur par calque (parallaxe), tremblement | ✅ (2D) |
| **Effets (flou, ombre, lueur)** | Finition | `LayerEffects` + particules (pluie, neige, feu…) | ✅ |

## 3. Architecture de l'application

```
app/src/main/java/com/pixelpro/anim/
├── model/      Stroke, Drawing, Layer, Transform, Project (données)
│               ProjectIO : format ouvert .ppa (JSON lisible)
├── engine/     Renderer : rendu d'une image (calques, opacité, pression, pelure d'oignon)
├── editor/     Editor : état partagé, outils, historique, opérations de timeline et de calques
├── ui/         CanvasView (dessin + gestes), TimelineView (feuille d'exposition)
├── export/     VideoExporter (H.264/MP4), MediaSaver (galerie), FrameRenderer
└── MainActivity  Interface adaptative portrait / paysage, menus, import et export
```

**Choix techniques :**

- **Kotlin, sans aucune bibliothèque externe à l'exécution.** L'APK pèse environ 0,7 Mo, s'installe vite et tourne sur des téléphones d'entrée de gamme.
- **Android 8.0 minimum** (API 26). L'enregistrement dans la galerie se fait sans permission à partir d'Android 10.
- **Format de projet ouvert** (JSON). Il est pérenne, lisible et convertible plus tard (SVG, Lottie…).
- **Encodage vidéo matériel** du téléphone (MediaCodec), sans FFmpeg.

## 4. Vérifications effectuées

- Compilation de l'APK (signature de démonstration vérifiée avec `apksigner`).
- 32 tests automatisés (Robolectric, rendu graphique natif) :
  - format de projet : aller-retour complet ;
  - exposition et maintiens ;
  - interpolation linéaire et accélérée ;
  - flux image par image ;
  - annuler / rétablir ;
  - allonger / raccourcir l'exposition ;
  - détection des contours et des formes fermées ;
  - rendu (remplissage, trait, transformation, fond transparent) ;
  - calque image ;
  - parcours utilisateur complet simulé au doigt, en portrait et en paysage, avec captures d'écran (`docs/captures/`).
- **Non vérifiés automatiquement : l'export MP4, le son intégré au MP4 et la lecture du son.** Ils dépendent des codecs matériels de chaque téléphone et sont à tester sur 2 ou 3 appareils réels (voir la recette ci-dessous). En cas d'échec, l'application propose le 720p ou la séquence PNG.

## 5. Recette sur appareil réel (à faire)

1. Installer l'APK, créer un projet 9:16 à 12 i/s.
2. Dessiner une balle sur 6 images (⧉ Dupliquer + gomme / pinceau), puis vérifier la pelure d'oignon.
3. Créer un calque, dessiner un nuage, poser une clé ◆ à l'image 1, aller à l'image 24 et le déplacer avec ✥. Lire l'animation.
4. Exporter en MP4 720p, puis vérifier la lecture dans la galerie et le partage WhatsApp.
5. Exporter en PNG transparent, puis l'importer dans CapCut.
6. Fermer et rouvrir l'application : le projet doit être restauré.

## 6. Feuille de route proposée

- **Phase 2 (formation et production légère)** :
  - hiérarchie de calques (rig parent/enfant) ;
  - pivot réglable ;
  - import audio et forme d'onde dans la timeline ;
  - bibliothèque de bouches (lip-sync manuel) ;
  - export GIF ;
  - sauvegarde et partage du fichier `.ppa`.
- **Phase 3 (production avancée)** :
  - déformateurs ;
  - caméra animée ;
  - effets ;
  - export Lottie/SVG ;
  - outils de remplissage avec fermeture automatique des trous.
- **Publication** :
  - clé de signature de production ;
  - politique de confidentialité ;
  - fiche Play Store au nom de PixelPro.
