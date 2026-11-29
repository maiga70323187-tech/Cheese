# Couverture du cahier des charges (version 2.2.0)

**Référence** : « Toon Boom Harmony 27.1 Premium — Inventaire des fonctionnalités » (rubriques 01 à 32).
**Application** : PixelPro Anim pour Android. C'est une réimplémentation fonctionnelle originale, sans code, ressource ni format Toon Boom.

**Légende**
- ✅ fait et couvert par un test automatique
- ✅* fait, mais dépend des codecs du téléphone : non vérifiable sans appareil réel, à valider en recette
- 🟡 partiel, version simplifiée adaptée au mobile
- ⛔ hors périmètre d'une application mobile

## Synthèse

- **Couvert** : les 10 grandes capacités sauf deux (compositing nodal complet, 3D), sous une forme adaptée au téléphone.
- **Tests** : 49 tests automatiques. Ils couvrent le modèle, le rendu, la timeline, la sélection, la peinture, les os et l'IK, le morphing, les particules, les exports GIF, SVG, PDF et WAV, les raccourcis clavier et des parcours d'interface simulés au doigt.
- **À valider sur appareil réel** : l'export MP4, l'intégration du son dans le MP4 et la lecture du son. Ils reposent sur les encodeurs matériels.

## I. Les dix grandes capacités

| # | Capacité | État | Mise en œuvre |
|---|---|---|---|
| 01 | Image par image | ✅ | Dessins, exposition, pelure d'oignon, duplication, intervalles par morphing |
| 02 | Cut-out | ✅ | Un calque par partie, parenté, pivots, clés interpolées, poses |
| 03 | Rigging | ✅ | Rig automatique depuis un PNG/JPG, limites anatomiques, IK, contrôleurs de pose, hiérarchie FK |
| 04 | Dessin et illustration | ✅ | Vectoriel, 4 styles de pinceau, formes, texte, dégradés |
| 05 | Compositing | 🟡 | Calques, modes de fusion, masques, effets ; pas de vue nodale |
| 06 | Motion design | ✅ | Texte animé, clés (position, rotation, échelle, opacité), interpolations, particules |
| 07 | Hybride 2D/3D | ⛔ | — |
| 08 | Effets et simulations | ✅ | 8 systèmes de particules, lueur, ombre, flou, couleurs |
| 09 | Caméra virtuelle | ✅ | Cadrage, zoom, rotation, travelling, tremblement, parallaxe multiplan |
| 10 | Jeux vidéo | ✅ | Planche de sprites PNG + description JSON, séquences transparentes |

## II. Détail par rubrique

### 11. Rigging et contrôle des personnages
- ✅ Hiérarchie parent-enfant, pivots d'articulation (mode Pivot), cinématique directe.
- ✅ Bibliothèque de poses, réutilisation entre rigs compatibles (par nom de calque).
- ✅ Substitution de dessins, verrouillage sélectif.
- 🟡 Squelettes articulés : os de déformation par calque.
- ✅ Cinématique inverse (IK) sur les chaînes d'os : on tire l'extrémité, la chaîne suit.
- ✅ **Rig automatique** d'un personnage importé (PNG transparent ou JPG à fond uni), des cheveux aux orteils : colonne, cou, tête, mâchoire, sourcils, cheveux et mèches, clavicules, bras, avant-bras, mains, 5 doigts × 3 phalanges par main, cuisses, jambes, pieds, orteils (56 os).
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

## Rig automatique d'un personnage importé — fonctionnement et limites

**Usage** : Menu › « Importer un personnage (PNG/JPG) avec rig automatique ».

**Ce qui est fait automatiquement**
1. Retrait du fond uni si l'image n'est pas transparente (JPG).
2. Silhouette : tête et cou (rétrécissement), épaules, entrejambe et hanches (séparation des jambes).
3. Bras et jambes suivis par un **chemin médian** : coudes, poignets, genoux et chevilles sont placés au centre du membre, même plié. Les bras ne peuvent pas « descendre » dans les jambes, ni les jambes « remonter » dans le torse.
4. Bouts des doigts et orteils : extrémités du contour, autour de la paume. Si les doigts sont collés, ils sont placés en éventail.
5. Cheveux longs : continuité de la couleur des cheveux sous la tête.
6. Limites anatomiques et contrôleurs de pose.

**Conditions pour un bon résultat**
- Personnage vu de face, bras écartés du corps (pose en A ou en T), jambes séparées, doigts écartés.
- Image nette d'au moins 600 px de haut.

**Ensuite** : outil Os › mode « Ajuster » pour corriger une articulation, « Animer » + IK pour poser, et 🎚 Contrôleurs.

**Limites connues**
- Un dessin unique ne contient pas ce qui est caché : lever un bras très haut étire un peu l'aisselle.
- Ouvrir la bouche ou cligner des yeux demande des dessins de substitution (bouches A–X) : aucun os ne peut inventer l'intérieur de la bouche.
- Pour les styles très éloignés d'un humain (animaux, créatures), le squelette est posé selon des proportions humaines et doit être ajusté.
- G / D = gauche / droite du personnage vu de face.
