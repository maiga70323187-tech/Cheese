# Couverture du cahier des charges (version 3.4.0)

**Référence** : « Toon Boom Harmony 27.1 Premium — Inventaire des fonctionnalités » (rubriques 01 à 32).
**Application** : PixelPro Anim pour Android. C'est une réimplémentation fonctionnelle originale, sans code, ressource ni format Toon Boom.

**Légende**
- ✅ fait et couvert par un test automatique
- ✅* fait, mais dépend des codecs du téléphone : non vérifiable sans appareil réel, à valider en recette
- 🟡 partiel, version simplifiée adaptée au mobile
- ⛔ hors périmètre d'une application mobile

## Synthèse

- **Couvert** : les 10 grandes capacités sauf deux (compositing nodal complet, 3D), sous une forme adaptée au téléphone.
- **Tests** : 110 tests automatiques. Ils couvrent le modèle, le rendu, le calque automatique, le rig automatique et les animations toutes faites, la timeline, la sélection, la peinture, les os et l'IK, le morphing, les particules, les exports GIF, SVG, PDF et WAV, les raccourcis clavier et des parcours d'interface simulés au doigt.
- **À valider sur appareil réel** : l'export MP4, l'intégration du son dans le MP4 et la lecture du son. Ils reposent sur les encodeurs matériels.

## I. Les dix grandes capacités

| # | Capacité | État | Mise en œuvre |
|---|---|---|---|
| 01 | Image par image | ✅ | Dessins, exposition, pelure d'oignon, duplication, intervalles par morphing |
| 02 | Cut-out | ✅ | Un calque par partie, parenté, pivots, clés interpolées, poses |
| 03 | Rigging | ✅ | Pantin articulé type, bibliothèque de personnages réutilisables, limites anatomiques (calques et os), IK, contrôleurs, hiérarchie FK |
| 04 | Dessin et illustration | ✅ | Vectoriel, styles de pinceau (dont pinceau texturé à grains fournis ou importés), trait invisible, enveloppe de déformation, symétrie à axe incliné, formes, texte, dégradés |
| 05 | Compositing | 🟡 | Calques, modes de fusion, masques, effets ; pas de vue nodale |
| 06 | Motion design | ✅ | Texte animé, clés (position, rotation, échelle, opacité), interpolations, particules |
| 07 | Hybride 2D/3D | ⛔ | — |
| 08 | Effets et simulations | ✅ | 8 systèmes de particules, lueur, ombre, flou, couleurs (animables par clés), étalonnage du film à l'export |
| 09 | Caméra virtuelle | ✅ | Cadrage, zoom, rotation, travelling, tremblement, parallaxe multiplan |
| 10 | Jeux vidéo | ✅ | Planche de sprites PNG + description JSON, séquences transparentes |

## II. Détail par rubrique

### 11. Rigging et contrôle des personnages
- ✅ Hiérarchie parent-enfant, pivots d'articulation (mode Pivot), cinématique directe.
- ✅ Bibliothèque de poses, réutilisation entre rigs compatibles (par nom de calque).
- ✅ Substitution de dessins, verrouillage sélectif.
- 🟡 Squelettes articulés : os de déformation par calque.
- ✅ Cinématique inverse (IK) sur les chaînes d'os : on tire l'extrémité, la chaîne suit.
- ✅ **Bibliothèque de personnages** : création (pantin articulé type, fiche vierge ou image), rig, enregistrement, insertion dans tous les projets, mise à jour qui conserve l'animation.
- ✅ **Limites anatomiques par calque** pour les pantins découpés, en plus des limites d'os.
- ✅ **Contraintes anatomiques** : limites de rotation par articulation, symétrisées gauche / droite, appliquées en rotation directe, en IK et sur les clés (par exemple coude de 0° à 150°, jamais à l'envers ; genou de 0° à 140°), modifiables et désactivables.
- ✅ **Contrôleurs de pose** (équivalent simplifié des Attribute Controllers) : fermer la main, plier coude et genou, lever le bras, pencher la tête, hausser les sourcils, pencher le buste, plus des contrôleurs créés depuis une pose.
- ✅ Mode « Ajuster » : replacer les articulations au doigt.
- ⛔ Master / Skeleton Controllers, contraintes entre objets.

### 12. Déformation avancée
- ✅ Déformation par os, chaînes d'os, déformation des articulations (mélange pondéré).
- ✅ **Déformation d'image par maillage** : l'image se plie avec ses os, avec des poids géodésiques et une épaisseur de membre pour éviter qu'un bras entraîne le torse.
- ⛔ Courbes, enveloppes, maillage, Game Bone, ressorts dynamiques.

### 13. Animation et gestion des mouvements
- ✅ Images clés, interpolation automatique, linéaire, lissée, accélération, décélération, maintien.
- ✅ Rotation, échelle, position, opacité et tremblement animés.
- ✅ Trajectoire de mouvement affichée.
- ✅ Cycles et répétition, inversion, changement de vitesse, décalage temporel.
- ✅ Courbes de Bézier : éditeur de courbe par clé, avec deux poignées.
- ✅ Animation suivant un chemin dessiné, avec orientation automatique.
- ⛔ Axe Z.

### 14. Animation traditionnelle
- ✅ Poses principales et intermédiaires, image par image, pelure d'oignon réglable, duplication, expositions.
- ✅ Intervalles par morphing (traits appariés).
- ✅ Numérisation et **vectorisation** des dessins papier.
- ✅ Feuilletage (« flipping ») : précédent → actuel → suivant.
- ✅ Table lumineuse : pelure d'oignon sur tous les calques.
- ⛔ Shift & Trace.

### 15. Compositing
- ✅ Composition des calques, transparence et alpha.
- ✅ Modes de fusion : produit, écran, incrustation, assombrir, éclaircir, addition.
- ✅ Masque de découpe par le calque du dessous, et masque inversé.
- ⛔ Vue nodale, Deep Image, Cryptomatte, passes, OpenFX.

### 16. Effets visuels
- ✅ Lueur / halo (couleur réglable), ombre portée, flou.
- ✅ Teinte, saturation, luminosité, contraste ; variantes jour / nuit.
- ✅ Fondu par opacité animée.
- ✅ Ondulation animée (drapeau, eau, herbe).
- ⛔ Profondeur de champ.

### 17. Particules
- ✅ Pluie, neige, étincelles, poussière, bulles, confettis, fumée, flammes.
- ✅ Débit, vitesse, direction, dispersion, gravité, vent, taille, durée de vie, couleur.
- ✅ Simulation déterministe : identique en lecture et à l'export.
- ✅ Sprites personnalisés : le dessin d'un calque sert de particule.
- ⛔ Fragmentation d'image.

### 18. Caméra et 3D
- ✅ Caméra virtuelle : zoom, panoramique, travelling, rotation, tremblement.
- ✅ Multiplan et parallaxe par profondeur de calque.
- ⛔ Import 3D, vues 3D.

### 19. Dessin numérique
- ✅ Vectoriel, pinceau, crayon (grain), marqueur, aérographe.
- ✅ Pression, épaisseur, opacité, lissage, gomme.
- ✅ Lignes, polylignes, rectangles, ellipses, texte (8 polices).
- ✅ Guides : grille, tiers, zones de sécurité.
- ✅ Guides de perspective à 1 ou 2 points de fuite, avec ligne aimantée.
- ✅ Tampon : pose de copies du presse-papiers.
- ✅ **Pinceaux personnalisés** (préréglages enregistrés : style, taille, opacité, lissage, couleur) et plume calligraphique biseautée.
- ⛔ Bitmap pur.

### 20. Modification des dessins
- ✅ Sélection (toucher ou lasso) et sélection multiple.
- ✅ Déplacer, pivoter, redimensionner, retourner H/V.
- ✅ Copier, couper, coller, dupliquer, ordre d'empilement.
- ✅ Couleur, épaisseur et style d'une sélection.
- ✅ Édition point par point des tracés.
- ⛔ Lignes centrales.

### 21. Colorisation
- ✅ Pot de peinture multi-traits avec **fermeture des trous**, zones avec trous (yeux…).
- ✅ Modification des zones peintes, séparation trait / remplissage.
- ✅ Dégradés linéaire et radial.
- ✅ Palettes par projet et palette partagée entre projets, **remplacement global** d'une couleur, pipette, code hexadécimal.
- ✅ Remplissage à motifs : hachures, quadrillage, points.

### 22. Calques
- ✅ Dessin, image, caméra, particules.
- ✅ Hiérarchies, masquage, verrouillage, réorganisation, opacité, fusion, effets.
- ✅ Piste son.
- ✅ **Couches d'art** Dessous / Couleur / Trait / Dessus dans chaque dessin ; les zones peintes vont automatiquement en Couleur, sous les traits.

### 23. Temps
- ✅ Timeline / feuille d'exposition, images clés, cadence, ajout et suppression.
- ✅ Prolongement des expositions, décalage, duplication et répétition de séquences.
- ✅ Repères temporels, marquage des dessins substitués, lecture en boucle, image par image.
- ✅ Éditeur de courbes simplifié : Bézier par clé.

### 24. Audio et lip-sync
- ✅ Import audio, forme d'onde, décalage, volume.
- ✅ Lip-sync manuel (bouches A–X) et automatique approximatif (par le volume).
- ✅* Lecture synchronisée, son intégré au MP4.
- ✅ **Pistes multiples** (voix, musique, bruitages) avec décalage et volume par piste, mixées à l'export.
- ✅* Lecture simultanée, export MP4 et WAV du mixage.
- ⛔ Détection phonétique.

### 25. Texte et motion design
- ✅ Titres, polices, tailles, couleur, rotation.
- ✅ Typographie animée : machine à écrire, fondu, montée, rebond, zoom (lettre par lettre).
- ✅ Génériques et logos animés par clés.

### 26. IA (Ember)
- ⛔ Pas sur l'appareil. Option future : un service en ligne facultatif, sous réserve de confidentialité.

### 27. Automatisation
- 🟡 Format ouvert JSON (.ppa) et bibliothèque JSON, exploitables par des scripts externes.
- ⛔ Console de scripts.

### 28. Import
- ✅ Images (PNG, JPEG, WebP…), audio (MP3, M4A, WAV selon le téléphone), projets .ppa, éléments de bibliothèque.
- ⛔ PSD, AI, 3D.

### 29. Bibliothèques
- ✅ Personnages, accessoires, décors, effets, avec leur rig complet ; poses ; palettes partagées ; partage entre projets.

### 30. Rendu et export
- ✅ HD / Full HD, horizontal / vertical / carré.
- ✅ GIF animé (encodeur intégré, vérifié par décodage).
- ✅ Séquences PNG (avec transparence) et JPEG, planche de sprites + JSON.
- ✅ **SVG** vectoriel de l'image courante.
- ✅ **Storyboard PDF** (6 images par planche, numéros, temps, repères).
- ✅* MP4 H.264 avec son, jusqu'à 4K (format 4K UHD, selon l'encodeur de l'appareil).
- ⛔ ProRes, MOV, EXR, rendu par lots.

### 31. Collaboration
- 🟡 Export et import de projets .ppa, bibliothèque locale.
- ⛔ Serveur multi-utilisateur.

### 32. Interface
- ✅ Page d'accueil des projets, outils contextuels, annuler / rétablir (40 niveaux), sauvegarde automatique.
- ✅ Zoom, **rotation** et **miroir** de la vue, grille, plein écran, préférences, portrait et paysage.
- ✅ Raccourcis clavier (tablette, Chromebook), listés dans le menu.
- ⛔ Panneaux personnalisables, raccourcis modifiables.

## Recette sur appareil réel (à faire avant diffusion)

1. **Export MP4 720p et 1080p avec une voix off.** Vérifier sur 2 ou 3 téléphones (dont un d'entrée de gamme) que le son est bien synchronisé.
2. **Lecture avec son dans l'éditeur.** Vérifier qu'elle démarre bien depuis une image au milieu de l'animation.
3. **Lip-sync automatique sur une vraie voix**, puis ajustement à la main.
4. **Performance** :
   - 10 calques ;
   - 300 particules ;
   - effets de lueur.

   Vérifier la fluidité de la lecture, puis réduire le débit des particules si besoin.

## Bibliothèque de personnages (v2.3)

- **Créer** : Accueil › « Mes personnages » › ＋ Nouveau personnage. Trois points de départ :
  - le **pantin articulé type**, déjà relié et à redessiner : bassin, torse, cou, tête, bouche avec 8 bouches A–X en réserve, bras, avant-bras, mains, cuisses, jambes, pieds ;
  - une fiche **vierge** ;
  - une **image** PNG à laquelle on ajoute des os.
- **Rigger** : calques liés parent → enfant, pivots aux articulations, **limites anatomiques de rotation par calque** (par exemple avant-bras de 0° à 150° de flexion), os et limites d'os, contrôleurs de pose.
- **Enregistrer** : la fiche est enregistrée automatiquement dans la bibliothèque de personnages, avec sa vignette.
- **Réutiliser** : dans n'importe quel projet, Menu › « Insérer un personnage ». Le personnage arrive sous un calque racine « 🧍 Nom » qui le déplace et le met à l'échelle en entier, et il est adapté au format du projet.
- **Mettre à jour** : après une retouche de la fiche, Menu › « Mettre à jour les personnages de ce projet ». Les dessins et le rig sont remplacés et les nouvelles parties ajoutées ; l'animation du projet (clés, poses, bouches) est conservée.
- **Transférer** : exportez et importez le `.ppa` d'un personnage. Il est rangé automatiquement dans la bibliothèque de personnages.

## Personnages fournis (v2.4) — convertis depuis Blender

Trois personnages déjà riggés sont installés automatiquement dans « Mes personnages » au premier lancement. On peut les réinstaller depuis ＋ Nouveau personnage.

| Personnage | Source | Os | Pièces | Licence |
|---|---|---|---|---|
| Stickman | `Stickman Characters with Basic rig and Freestyle.blend` | 17 | 21 (peau, maillot, pantalon, chaussures, cheveux) | **Non indiquée dans le fichier : à vérifier** |
| Stickwoman | même fichier | 17 | 21 (dont cheveux rouges) | **Non indiquée : à vérifier** |
| Stickman RIG 2 | Blend Swap #92823 | 17 | 15 | CC0 1.0 mais **marqué « Fan Art » : usage commercial interdit** |

**Rig de chaque personnage** :
- **Hiérarchie** Racine → torse → cou → tête, épaules → avant-bras → mains, hanches → jambes → pieds : chaque articulation entraîne les suivantes.
- **IK** : on tire une main ou un pied, la chaîne suit. Elle s'arrête au tronc, comme l'IK à 2 os des jambes dans Blender.
- **Limites anatomiques** et **contrôleurs** : lever le bras, plier le coude ou le genou, écarter la jambe, pencher la tête, pencher le buste.

Conversion : `tools/blender_to_2d/`.

## Rig automatique

Retiré de l'application en v2.3 à la demande du porteur de projet. Le code reste dans l'historique Git (version 2.2.0) pour une reprise ultérieure.

## Gomme (v2.3)

- **Précise** (par défaut) : n'efface que ce qui est sous la gomme. Les traits sont coupés en morceaux (pression conservée), les zones peintes et formes remplies sont trouées.
- **Élément entier** : l'ancien comportement, à choisir dans la barre de l'outil.

## Interface et ergonomie (v2.5)

Refonte de la direction artistique et de la prise en main, sur le modèle des applications d'animation mobiles grand public (inspiration d'ergonomie uniquement : aucun logo, aucune icône ni ressource tierce n'est reprise ; les icônes sont dessinées pour PixelPro Anim).

| Élément | Réalisation |
|---|---|
| Couleurs | Blanc et bleu : barres blanches, fond bleuté, accent bleu #1F6FEB, titres bleu nuit #14213D, timeline claire |
| Barre d'outils | 5 outils principaux + formes + « plus d'outils », icônes au trait, outil actif sur fond accent |
| Réglages de l'outil | Toucher l'outil actif ou le rond de taille : taille, opacité, lissage, style |
| Options contextuelles | Pastille flottante au bas de la feuille |
| Navigation dans le temps | Bande d'images à miniatures numérotées, « + » en fin de bande, appui long = actions |
| Menu | Panneau bas : interrupteurs, sections, bouton « Exporter le film » |
| Couleur | Roue chromatique, code hexadécimal, palette en pastilles |
| Mode pro | Feuille d'exposition des calques derrière le bouton Calques |
| Accueil | Cartes avec badges durée / cadence, barre du bas avec bouton « + » |

À vérifier sur téléphone réel : fluidité de la bande d'images sur les longs projets (miniatures recalculées en tâche de fond).

## Apports de Harmony 24 (v2.6)

Fonctions repérées dans la vidéo de présentation de Harmony 24 (analyse complète : [analyse-video-harmony-24.md](analyse-video-harmony-24.md)).

| Fonction | État | Réalisation |
|---|---|---|
| Guides de symétrie | ✅ | Verticale, horizontale, double ; axe déplaçable, verrouillable, aimanté au centre (v2.7) ; pinceau et formes |
| Marqueurs de dessins | ✅ | Clé / Extrême / Intervalle, pastille sur la miniature, conservés à l'enregistrement et à l'annulation |
| Pelure et feuilletage filtrés | ✅ | Tous les dessins, seulement les clés, ou clés et extrêmes |
| Modes du pot de peinture | ✅ partiel | Peindre, Zones vides, Repeindre, Dépeindre ; « Trait invisible » non réalisé |
| Opacité selon la pression | ✅ | Épaisseur, opacité ou les deux ; vitesse du doigt sans stylet (v2.7) |
| Outil Couper (mise au propre) | ✅ | Coupe au croisement le plus proche, formes fermées comprises, remplissage conservé (v2.7) |
| Vue de référence | ✅ | Image modèle ou palette, flottante, pipette au toucher (v2.7) |
| Interpolation de poses (*master controller*) | ✅ partiel | 2 à 4 poses, transformations et os interpolés, dessin à mi-chemin ; curseur non enregistré dans le projet (v2.7) |

## Apports du tutoriel de *rigging* (v3.0)

Fonctions repérées dans un tutoriel vidéo sur le montage d'un personnage découpé (analyse : [analyse-video-rigging.md](analyse-video-rigging.md)).

| Fonction | État | Réalisation |
|---|---|---|
| Déformeurs enveloppe et courbe animés | ✅ | Posés sur un calque vectoriel, clés par image, interpolation, enregistrement |
| Raccord automatique (*auto-patch*) | ✅ | Couleur d'un calque redessinée sur un autre ; option trait seul (isolement du trait) |
| Calques synchronisés | ✅ | Suivi du dessin d'un calque maître par nom (bouche / mâchoire) |
| Calques clones | ✅ | Bibliothèque de dessins partagée, transformations propres ; conservé à l'annulation et à l'enregistrement |
| Pivot au centre des articulations | ✅ | Aimantation au centre d'un cercle (calque, parent, enfants) |
| Pelure en contour | ✅ | Images voisines en traits seuls |
| Vue nodale, fonds (*backdrops*), groupes | ⛔ | Remplacés par la hiérarchie et les propriétés des calques |
| Transformation statique | 🟡 | Non réalisée ; contournement : clé sur toute la durée |

## Précision et calque (v3.1)

| Fonction | État | Réalisation |
|---|---|---|
| Zoom jusqu'au pixel | ✅ | 3 % à 6 400 %, niveaux exacts (100 % = pixel pour pixel), images sans flou à fort zoom, grille des pixels dès 800 % |
| Crayon pixel | ✅ | Points calés au centre des pixels, tracé de Bresenham, carrés nets sans anticrénelage |
| Gomme au pixel près | ✅ | Taille 1, trace continue ; carré exact avec le crayon pixel, pixels isolés conservés |
| Gomme couleur | 🆕 3.4 ✅ | Toucher une couleur efface tous ses pixels (toute l'image ou zone touchée), tolérance réglable, bords adoucis ; image importée (transparence enregistrée) ou dessin vectoriel (aplats et traits) ; annulable |
| Papier calque | ✅ | Import dédié : modèle estompé, verrouillé, jamais exporté ; calque d'encrage créé au-dessus |
| Calque automatique (vectorisation) | 3.2 ✅ | Couleurs et contours, trait seul, aplats seuls ou traits sombres ; fond uni retiré ; résultat déterministe ; contours lissés (3.3). Les dégradés et ombres douces deviennent des aplats en paliers. |

## Rig automatique (v3.3)

| Fonction | État | Réalisation |
|---|---|---|
| Détection du corps depuis une image | 🆕 ✅ | Tête, cou, torse, bassin ; bras (bras, avant-bras, main) par distance le long du membre ; jambes (cuisse, jambe, pied) sous l'entrejambe ; repli raisonné si les jambes sont collées |
| Hiérarchie, pivots, limites | 🆕 ✅ | Racine sous les pieds, pivots aux articulations, limites anatomiques par membre, ordre avant / arrière des calques |
| Jointures sans trou | 🆕 ✅ | Chaque membre recouvre son parent autour de l'articulation, avec sa propre matière (pas de morceau d'une autre couleur) |
| Yeux et bouche | 🆕 ✅ | Yeux repérés (blancs ou points), dessin « fermés » ; tableau de 8 bouches masquant la bouche d'origine |
| Animations toutes faites | 🆕 ✅ | 9 animations combinables, clés relatives à la pose de départ, dans les limites anatomiques |
| Mode Poser | 🆕 ✅ | Toucher un membre et glisser : rotation autour du pivot, bornée, clé automatique |
| Personnage de profil, bras collés au corps, bras levés au-dessus de la tête | 🟡 | Non reconnus comme membres séparés : un message conseille une image de face, bras écartés |
