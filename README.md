# PixelPro Anim — studio d'animation 2D pour Android

Application Android originale d'animation 2D vectorielle. Elle reprend les **principes de travail** des logiciels professionnels comme Toon Boom Harmony : feuille d'exposition, pelure d'oignon, clés de transformation, palettes, séparation trait / remplissage. Elle a été conçue pour les formations PixelPro (communicants, journalistes, agents publics, créateurs de contenus).

> Rétro-ingénierie **fonctionnelle** uniquement : aucun code, aucune ressource ni aucun format de Toon Boom n'a été décompilé ou réutilisé. Voir [docs/analyse-fonctionnelle.md](docs/analyse-fonctionnelle.md) et la **couverture du cahier des charges** (inventaire Harmony 27.1 Premium) : [docs/cahier-des-charges-couverture.md](docs/cahier-des-charges-couverture.md).

| Accueil | Éditeur (portrait) | Éditeur (paysage) |
|---|---|---|
| <img src="docs/captures/home_portrait.png" width="220"> | <img src="docs/captures/home_characters.png" width="220"> | <img src="docs/captures/ui_landscape.png" width="440"> |

## Installer l'APK

1. Copier [`dist/PixelProAnim-2.4.0.apk`](dist/PixelProAnim-2.4.0.apk) sur le téléphone (Android 8.0 ou plus récent).
2. L'ouvrir et autoriser « Installer des applications inconnues » pour le gestionnaire de fichiers ou le navigateur.
3. Play Protect peut afficher un avertissement, car l'APK est signé avec une **clé de démonstration**. Choisir « Installer quand même ».

## Fonctions (v2.4.0)

- **Accueil « Mes projets »** : vignettes, création rapide par format, renommer, dupliquer, exporter / importer (.ppa), supprimer.
- **Dessin** :
  - pinceau vectoriel (pression du stylet, lissage) avec 4 styles : lisse, crayon, marqueur, aérographe ;
  - ligne, polyligne, rectangle, ellipse ;
  - texte en 8 polices, avec apparition lettre par lettre ;
  - gomme, pipette.
- **Sélection** (toucher ou lasso) : déplacer, pivoter, redimensionner, miroir, copier / couper / coller, ordre, couleur, épaisseur et style.
- **Peinture** :
  - pot de peinture multi-traits qui ferme les petits trous et gère les zones avec trous ;
  - dégradés linéaire et radial ;
  - remplacement global d'une couleur ;
  - palette partagée entre projets.
- **Timeline / feuille d'exposition** :
  - expositions, pelure d'oignon, repères 🚩 ;
  - substitution de dessins nommés ;
  - opérations sur une plage : répéter, inverser, vitesse, décaler, intervalles automatiques par morphing.
- **Animation par clés** : position, rotation, échelle, opacité, tremblement, avec 5 interpolations, l'éditeur de clé numérique et la trajectoire affichée.
- **Rig cut-out** : parenté des calques (bras → avant-bras → main), pivots réglables, **os de déformation**, bibliothèque de poses.
- **Son et parole** : import d'une voix ou d'une musique, forme d'onde, décalage, volume, lip-sync manuel (bouches A–X) ou automatique.
- **Mise en scène** : caméra animée (cadrage, zoom, rotation, tremblement), parallaxe par profondeur de calque.
- **Effets** :
  - modes de fusion, masques de découpe ;
  - lueur, ombre portée, flou, teinte / saturation / luminosité / contraste ;
  - **particules** : pluie, neige, étincelles, poussière, bulles, confettis, fumée, flammes.
- **Rotoscopie et papier** : calque image de référence et **vectorisation** d'un dessin numérisé.
- **Bibliothèque** : personnages, accessoires et décors (avec leur rig), poses.
- **Export** :
  - MP4 avec le son ;
  - **GIF animé** ;
  - séquence PNG (fond transparent possible) ;
  - **planche de sprites** + JSON ;
  - image unique.
- **Vue** : zoom, rotation, miroir, grille et zones de sécurité, plein écran, interface portrait et paysage.
- **Nouveautés 2.4** :
  - **3 personnages fournis déjà riggés**, convertis depuis les rigs Blender : Stickman, Stickwoman, Stickman RIG 2. Pièces rigides liées aux os, chaque articulation entraîne les suivantes, IK main / pied arrêtée au tronc, limites et contrôleurs ;
  - genou plié vers l'extérieur en vue de face.

  <img src="docs/captures/stickmen_poses.png" width="640">
- **Nouveautés 2.3** :
  - **🧍 Mes personnages** : créer (pantin articulé à redessiner, fiche vierge ou image), rigger, enregistrer, puis **insérer dans n'importe quel projet** ; une mise à jour de la fiche se répercute dans les projets sans perdre l'animation ;
  - limites anatomiques par calque (le coude se plie de 0° à 150°, jamais à l'envers) ;
  - **gomme précise** : n'efface que ce qui est sous la gomme (traits coupés, zones trouées) ;
  - rig automatique retiré pour le moment.
- **Nouveautés 2.2** :
  - limites anatomiques des os, contrôleurs de pose, mode « Ajuster » ;
  - l'image se plie avec ses os grâce à une déformation par maillage ;
  - pistes son multiples mixées ;
  - couches d'art Trait / Couleur / Dessus / Dessous ;
  - pinceaux personnalisés et plume calligraphique.
- **Nouveautés 2.1** :
  - cinématique inverse (IK) sur les os ;
  - animation le long d'un chemin ;
  - éditeur de courbe de Bézier par clé ;
  - édition point par point des tracés ;
  - remplissages à motifs ;
  - ondulation animée ;
  - typographie animée (fondu, montée, rebond, zoom) ;
  - masque inversé ;
  - guides de perspective ;
  - outil tampon ;
  - feuilletage et table lumineuse ;
  - particules avec sprite personnalisé ;
  - exports SVG, storyboard PDF, JPEG, WAV et MP4 jusqu'à 4K ;
  - raccourcis clavier.

> À valider sur téléphone réel avant diffusion : l'export MP4 (avec son) et la lecture du son. Ils dépendent des codecs de l'appareil. La recette est décrite dans [docs/cahier-des-charges-couverture.md](docs/cahier-des-charges-couverture.md).

## Gestes

- **1 doigt / stylet** : outil actif.
- **2 doigts** : zoom et déplacement de la vue (Menu › Recadrer pour revenir).
- **Outil Transformer** : 1 doigt = déplacer, 2 doigts = pivoter / agrandir. Une clé est posée automatiquement.
- **Timeline** : toucher une case pour la sélectionner, glisser sur les numéros pour parcourir l'animation, appui long sur un nom de calque pour ses options.

## Compiler

Prérequis : JDK 17 ou plus, SDK Android (plateforme 34).

```bash
./gradlew assembleRelease        # APK dans app/build/outputs/apk/release/
./gradlew testReleaseUnitTest    # 52 tests (Robolectric, rendu natif)
```

Le workflow GitHub Actions `.github/workflows/build-apk.yml` recompile l'APK à chaque push. L'APK est téléchargeable dans l'onglet *Actions*, rubrique *Artifacts*.

**Avant une diffusion publique** (Play Store), il faut créer une clé de signature de production et la configurer dans `app/build.gradle.kts`. La clé de démonstration ne doit pas servir en production.
