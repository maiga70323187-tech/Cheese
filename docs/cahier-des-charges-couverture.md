# Couverture du cahier des charges

**Référence** : « Toon Boom Harmony 27.1 Premium — Inventaire des fonctionnalités » (8 pages, rubriques 01 à 32).
**Application** : PixelPro Anim pour Android. Le cahier des charges sert de cible fonctionnelle ; l'application est une réimplémentation originale, sans code ni ressource Toon Boom.

**Légende**
- ✅ fait
- 🟡 partiel
- 🔜 lot suivant (L2 = animation pro, L3 = rigging, caméra et effets)
- ⛔ hors périmètre mobile, ou réservé à une version ordinateur ou serveur

## Synthèse

| Lot | Contenu | État |
|---|---|---|
| **L1 — Socle** (v1.0 → v1.1) | Accueil et gestion des projets, dessin vectoriel, timeline / exposition, pelure d'oignon, clés interpolées, calques, palette, rotoscopie, export MP4 / PNG | ✅ livré |
| **L2 — Animation pro** | Sélection et transformation de traits, copier/coller, texte, son et lip-sync manuel, GIF, pivot réglable, parenté de calques, rotation de la vue, guides | 🔜 proposé |
| **L3 — Rigging, caméra, effets** | Os simples, bibliothèque de poses, caméra animée et multiplan 2D, effets de base, particules prêtes à l'emploi, pinceaux texturés, bibliothèque de ressources | 🔜 à planifier |
| **Hors périmètre** | 3D (FBX/USD/Alembic), compositing nodal complet, Cryptomatte/OpenFX, scripts Python/JS, Harmony Server, ProRes/EXR/DPX, IA générative embarquée | ⛔ |

## Détail par rubrique

### I. Les dix grandes capacités (01–10)

| # | Capacité | État |
|---|---|---|
| 01 | Animation image par image | ✅ |
| 02 | Animation cut-out | 🟡 calques + clés interpolées ; parenté des membres en L2 |
| 03 | Rigging professionnel | 🔜 L2 (parenté, pivots) / L3 (os) |
| 04 | Dessin et illustration | ✅ vectoriel ; 🔜 bitmap et texturé en L3 |
| 05 | Compositing nodal | ⛔ (remplacé par des calques avec opacité) |
| 06 | Motion design | 🟡 clés interpolées ; 🔜 texte en L2 |
| 07 | Hybride 2D/3D | ⛔ |
| 08 | Effets et simulations | 🔜 L3 (préréglages pluie, neige, étincelles) |
| 09 | Caméra virtuelle | 🔜 L3 (zoom, panoramique, tremblement, parallaxe 2D) |
| 10 | Jeux vidéo | 🟡 séquence PNG transparente ; 🔜 planches de sprites en L3 |

### 11. Rigging et contrôle des personnages

| État | Éléments |
|---|---|
| 🟡 | Pivots d'articulation (pivot fixe au centre), verrouillage sélectif |
| 🔜 L2 | Pivot réglable, hiérarchisation parent-enfant, cinématique directe (FK) |
| 🔜 L3 | Squelettes simples, bibliothèque de poses, substitution de dessins (bouches, mains) |
| ⛔ | IK avancée, contraintes multiples, Master / Attribute / Skeleton Controllers, scripts de rig |

### 12. Déformation avancée

| État | Éléments |
|---|---|
| 🔜 L3 | Déformation par os simple (chaîne de 2 ou 3 os), étirement et compression |
| ⛔ | Courbes, enveloppes, maillage, Game Bone, Dynamic Springs, déformation de textures |

### 13. Animation et gestion des mouvements

| État | Éléments |
|---|---|
| ✅ | Images clés, interpolation automatique et linéaire, accélération / décélération, rotation, dimensions et position X/Y animées, animation en boucle (lecture) |
| 🔜 L2 | Opacité animée, trajectoires visibles, inversion, modification de vitesse, décalage temporel, répétition de cycles (marche, course) |
| 🔜 L3 | Courbes de Bézier (éditeur simplifié), animation sur chemin |
| ⛔ | Axe Z (profondeur 3D) |

### 14. Animation traditionnelle

| État | Éléments |
|---|---|
| ✅ | Poses principales et intermédiaires, image par image, pelure d'oignon réglable (avant / après), duplication, gestion des expositions |
| 🟡 | Numérisation de dessins papier (import photo en calque de référence, sans vectorisation) |
| 🔜 L2 | Feuilletage rapide (flipping), Shift & Trace, calque de nettoyage (clean-up) dédié |
| 🔜 L3 | Vectorisation des dessins numérisés |
| ⛔ | Morphing entre dessins |

### 15. Compositing professionnel

| État | Éléments |
|---|---|
| ✅ | Composition des calques, transparence et canal alpha (export PNG transparent) |
| 🔜 L3 | Modes de fusion simples (produit, superposition), masque de découpe d'un calque par un autre |
| ⛔ | Vue nodale, Deep Image, Cryptomatte, passes de rendu, OpenFX |

### 16. Effets visuels

| État | Éléments |
|---|---|
| 🔜 L3 | Flou, lueur / halo, ombre portée, correction teinte / saturation / contraste, fondu |
| ⛔ | Profondeur de champ, ondulation et déplacement avancés |

### 17. Systèmes de particules

| État | Éléments |
|---|---|
| 🔜 L3 | Préréglages pluie, neige, étincelles, poussière (gravité, vitesse, durée de vie, taille) |
| ⛔ | Fumée et feu simulés, fragmentation d'images |

### 18. Caméra et 3D

| État | Éléments |
|---|---|
| 🔜 L3 | Caméra 2D animée (zoom, panoramique, travelling, rotation, tremblement), parallaxe multiplan |
| ⛔ | Import 3D (FBX, USD, OBJ, Alembic), vues 3D, moteurs de rendu externes |

### 19. Dessin numérique

| État | Éléments |
|---|---|
| ✅ | Vectoriel, pinceau, pression, variation d'épaisseur, variation d'opacité (par trait), lissage, gomme, lignes droites, rectangles, ellipses |
| 🔜 L2 | Polylignes, courbes, insertion de texte, guides et grille |
| 🔜 L3 | Bitmap, pinceaux texturés, pinceaux personnalisés, tampons |
| ⛔ | Outils de perspective avancés |

### 20. Modification des dessins

| État | Éléments |
|---|---|
| 🟡 | Déplacement, rotation et redimensionnement au niveau du calque |
| 🔜 L2 | Sélection (lasso) et sélection multiple de traits, déplacer / pivoter / redimensionner / retourner une sélection, copier-couper-coller, épaisseur et opacité d'un trait existant |
| ⛔ | Lignes centrales, édition de points vectoriels, correction de perspective |

### 21. Colorisation et peinture

| État | Éléments |
|---|---|
| ✅ | Remplissage de formes fermées, séparation trait / remplissage, création de palette, pipette, couleurs unies, code hexadécimal (charte graphique) |
| 🔜 L2 | Fermeture des espaces entre traits, remplacement global d'une couleur, palettes partagées entre projets |
| 🔜 L3 | Dégradés linéaires et radiaux, variantes jour / nuit |
| ⛔ | Remplissage texturé |

### 22. Gestion des calques

| État | Éléments |
|---|---|
| ✅ | Calques de dessin, calques image (sous-couche), masquage, verrouillage, réorganisation, opacité, transformation par calque (équivalent du peg) |
| 🔜 L2 | Groupes et hiérarchies, calque son |
| 🔜 L3 | Calque caméra, calques d'effets, sous-calques Line / Colour / Overlay / Underlay |

### 23. Gestion du temps

| État | Éléments |
|---|---|
| ✅ | Timeline / feuille d'exposition, images clés, cadence, ajout et suppression d'images, prolongement des expositions, lecture en boucle, lecture image par image, aperçu |
| 🔜 L2 | Repères temporels, marquage des dessins (clé / intervalle), duplication et décalage de séquences |
| 🔜 L3 | Éditeur de courbes simplifié |

### 24. Audio et synchronisation labiale

| État | Éléments |
|---|---|
| 🔜 L2 | Import d'un fichier audio (voix ou musique), forme d'onde, son pendant la lecture et dans l'export MP4, lip-sync manuel (bouches par phonème) |
| ⛔ | Détection automatique des phonèmes, multipiste avancé, export WAV |

### 25. Texte et motion design

| État | Éléments |
|---|---|
| 🟡 | Animation de logos et pictogrammes dessinés, avec des clés |
| 🔜 L2 | Insertion de texte (police, taille, couleur), texte animé, titres et génériques |
| ⛔ | Typographie cinétique avancée |

### 26. Intelligence artificielle (Ember)

| État | Éléments |
|---|---|
| ⛔ (sur l'appareil) | Masquage IA, extension d'image, agrandissement, effacement et remplissage génératifs |

Option future : un service en ligne facultatif (agrandissement, détourage). Il faudra alors traiter la confidentialité et le coût des données.

### 27. Automatisation et scripts

| État | Éléments |
|---|---|
| 🟡 | Format de projet ouvert en JSON (.ppa), modifiable par un programme externe |
| ⛔ | Console JS / Python, SDK, plugins |

### 28. Importation

| État | Éléments |
|---|---|
| ✅ | Images PNG / JPEG / BMP / WebP de la galerie, projets .ppa |
| 🔜 L2 | Fichiers audio (MP3, M4A, WAV) |
| ⛔ | PSD avec calques, AI / PDF, 3D, Storyboard Pro |

### 29. Bibliothèques

| État | Éléments |
|---|---|
| 🟡 | Palettes par projet, duplication de projets comme modèles |
| 🔜 L3 | Bibliothèque de personnages, accessoires, décors, poses et sons, partagée entre projets |

### 30. Rendu et export

| État | Éléments |
|---|---|
| ✅ | HD / Full HD, horizontal / vertical / carré, H.264 MP4, séquences PNG avec transparence, image PNG unique, partage direct |
| 🔜 L2 | GIF animé |
| 🔜 L3 | Planches de sprites (sprite sheets), JSON d'animation |
| ⛔ | 4K/8K sur mobile (limite de l'encodeur), ProRes, MOV, DPX, EXR, TGA, SWF, rendu par lots |

### 31. Production collaborative

| État | Éléments |
|---|---|
| 🟡 | Export et import de projets .ppa (transfert entre appareils, WhatsApp, e-mail) |
| ⛔ | Serveur, utilisateurs, droits, files de rendu |

### 32. Interface

| État | Éléments |
|---|---|
| ✅ | **Page d'accueil avec les projets** (vignettes, création rapide par format, renommer, dupliquer, exporter, importer, supprimer), annulation / rétablissement, sauvegarde automatique, zoom, navigation entre images, préférences (pelure d'oignon, stylet uniquement), interface portrait et paysage |
| 🔜 L2 | Rotation de la zone de dessin, affichage miroir, grille et guides, plein écran |
| ⛔ | Panneaux et fenêtres personnalisables, raccourcis clavier configurables (prévus si une version tablette avec clavier est demandée) |

## Recommandation pour le lot 2

Ordre proposé, selon l'utilité pour les formations et la production institutionnelle :

1. **Sélection et transformation de traits, copier / coller.** C'est le manque le plus visible à l'usage.
2. **Texte** : titres, sous-titres, génériques, utiles pour la communication publique.
3. **Son et lip-sync manuel** : voix off dans l'export MP4, personnages qui parlent.
4. **Pivot réglable et parenté de calques** : vrai cut-out (bras, avant-bras, main).
5. **Export GIF**, **rotation et miroir de la vue**, **grille et guides**.
