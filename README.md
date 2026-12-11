# PixelPro Anim — studio d'animation 2D pour Android

Application Android originale d'animation 2D vectorielle. Elle reprend les **principes de travail** des logiciels professionnels comme Toon Boom Harmony : feuille d'exposition, pelure d'oignon, clés de transformation, palettes, séparation trait / remplissage. Elle a été conçue pour les formations PixelPro (communicants, journalistes, agents publics, créateurs de contenus).

> Rétro-ingénierie **fonctionnelle** uniquement : aucun code, aucune ressource ni aucun format de Toon Boom n'a été décompilé ou réutilisé. Voir [docs/analyse-fonctionnelle.md](docs/analyse-fonctionnelle.md) et la **couverture du cahier des charges** (inventaire Harmony 27.1 Premium) : [docs/cahier-des-charges-couverture.md](docs/cahier-des-charges-couverture.md).

| Accueil | Éditeur | Sélection au lasso | Paysage |
|---|---|---|---|
| <img src="docs/captures/home_portrait.png" width="200"> | <img src="docs/captures/ui_portrait.png" width="200"> | <img src="docs/captures/ui_advanced.png" width="200"> | <img src="docs/captures/ui_landscape.png" width="400"> |

## Installer l'APK

1. Copier [`dist/PixelProAnim-3.4.0.apk`](dist/PixelProAnim-3.4.0.apk) sur le téléphone (Android 8.0 ou plus récent).
2. L'ouvrir et autoriser « Installer des applications inconnues » pour le gestionnaire de fichiers ou le navigateur.
3. Play Protect peut afficher un avertissement, car l'APK est signé avec une **clé de démonstration**. Choisir « Installer quand même ».

## Nouveautés v3.4.0

| Fonction | Où la trouver |
|---|---|
| **Gomme couleur** | Outil Gomme › « Gomme couleur » : toucher une couleur efface **tous les pixels de cette couleur**. « Toute l'image » ou « Zone touchée » (seulement la zone de cette couleur sous le doigt). « Tolérance » (0 = couleur exacte ; 30 à 60 conseillé pour une photo ou un JPEG) : les nuances proches partent aussi, les bords sont adoucis (pas de liseré). « Effacer la couleur active » retire la couleur du pinceau dans tout le calque. Sur une **image importée** : les pixels deviennent transparents (conservé à l'enregistrement). Sur un **dessin** : les aplats et traits de cette couleur sont retirés. Annulable |

<img src="docs/captures/ui_v34_color_eraser.png" width="220">

## Nouveautés v3.3.0

| Fonction | Où la trouver |
|---|---|
| **Personnage animable depuis une image** (rig automatique) | Menu ⋮ › « Personnage animable depuis une image », ou Calques › ⋮ d'un calque image › « Personnage animable ». À partir d'une seule image, l'application découpe le personnage en 16 membres (tête, cou, torse, bassin, bras, avant-bras, mains, cuisses, jambes, pieds), place les pivots aux articulations, construit la hiérarchie (main → avant-bras → bras → torse → bassin → racine sous les pieds), applique les limites anatomiques et recouvre chaque jointure (pas de trou quand un membre pivote). Elle ajoute un calque **Yeux** (ouverts / fermés) et un calque **Bouche** (8 formes A–X pour parler). L'image d'origine reste dessous en papier calque, masquée, jamais exportée |
| **Animations toutes faites** | Menu ⋮ › « Animations toutes faites », ou Transfo. › « Animations… » : saluer, marcher sur place, sauter, respirer, cligner des yeux, hocher la tête, pencher la tête, parler, danser. Plusieurs se combinent (saluer + parler + cligner). « Remettre au repos » efface les clés du personnage |
| **Mode « Poser »** | Outil Transfo. › « Poser » (activé d'office après le rig) : toucher un membre et glisser le fait pivoter autour de son articulation (points bleus), dans ses limites anatomiques ; la clé est posée sur l'image courante |
| **Calque automatique plus propre** | Contours lissés (lissage laplacien puis arrondi), moins de points, détails fins conservés |

Conseils pour l'image : personnage entier, debout, de face ou de trois-quarts, bras un peu écartés du corps, fond clair et uni.

| Mode Poser (articulations) | Saluer + parler + cligner |
|---|---|
| <img src="docs/captures/ui_v33_rig_pose.png" width="220"> | <img src="docs/captures/ui_v33_rig_anim.png" width="220"> |

## Nouveautés v3.2.0

| Fonction | Où la trouver |
|---|---|
| **Calque automatique** | Menu ⋮ › Importer › « Calquer une image (automatique) », ou Calques › ⋮ d'un calque image › « Calque automatique ». L'application redessine l'image toute seule en dessin vectoriel modifiable et animable. 4 résultats : couleurs et contours (dessin animé), dessin au trait, couleurs seules, traits sombres (dessin papier photographié). Réglages : détail (simple, normal, fin), épaisseur et couleur des contours, retrait du fond uni, image gardée dessous en papier calque (jamais exportée) |
| **Fenêtre « Nouveautés »** | Au premier lancement après chaque mise à jour : elle confirme que la nouvelle version est installée |

Méthode : réduction des couleurs, nettoyage des petites taches, retrait du fond relié au bord (le blanc des yeux reste), une zone vectorielle par couleur, contours chaînés en lignes continues et lissées, détails fins (bouche, nez, plis) repérés à part.

<img src="docs/captures/ui_v32_autotrace.png" width="220">

## Nouveautés v3.1.0

| Fonction | Où la trouver |
|---|---|
| **Zoom jusqu'au pixel** | Pincer à deux doigts jusqu'à 6 400 % (au lieu de 4 000 %). Pastille du zoom en haut à gauche : toucher pour « Ajuster à l'écran », « 100 % » (1 pixel de l'image = 1 pixel de l'écran), 200 % à 6 400 %. Dès 300 %, les images restent nettes (pixels carrés, sans flou) ; dès 800 %, la grille des pixels s'affiche (désactivable : menu ⋮ › Grille › Plus) |
| **Crayon pixel** | Pinceau › style « Crayon pixel (net, au pixel près) » : chaque point se cale au centre d'un pixel, sans lissage ni flou ; taille 1 = un seul pixel, taille 3 = carré de 3 × 3 |
| **Gomme précise** | La gomme descend à 1 (au lieu de 6 minimum) et ne laisse plus de trous quand le doigt va vite. Avec le crayon pixel actif, elle efface exactement un carré de pixels (curseur carré) |
| **Calquer une image** (papier calque) | Menu ⋮ › Importer › « Calquer une image » : l'image est posée en bas, estompée (35 %, réglable tout de suite), verrouillée ; un calque « Encrage » est créé au-dessus avec le pinceau. Le modèle reste visible pendant le travail mais **n'est jamais exporté** (vidéo, GIF, images, SVG). Tout calque peut devenir papier calque : Calques › ⋮ › « Papier calque » |

| Papier calque | Zoom 1 600 % et crayon pixel |
|---|---|
| <img src="docs/captures/ui_v31_tracing.png" width="220"> | <img src="docs/captures/ui_v31_pixel.png" width="220"> |

## Nouveautés v3.0.0 (d'après un tutoriel de *rigging* de personnage)

Fonctions tirées de l'analyse d'un tutoriel vidéo sur le montage (*rig*) d'un personnage découpé : [docs/analyse-video-rigging.md](docs/analyse-video-rigging.md).

| Fonction | Où la trouver |
|---|---|
| **Déformeurs animés** (enveloppe et courbe) | Outil Transfo. › « Enveloppe animée » (grille de 9 poignées) ou « Courbe animée » (4 poignées : bouts et tangentes). Déplacer une poignée pose une clé sur l'image courante (poignée pleine = clé) ; entre deux clés, la forme est interpolée. « Déformeur : repos ici », « Suppr. clé du déformeur », « Retirer le déformeur » |
| **Raccord automatique** (*auto-patch*) | Calques › ⋮ du calque › « 🩹 Raccord automatique… » : la couleur de ce calque est redessinée par-dessus un autre calque pour cacher le trait d'articulation (bras / avant-bras) ; option « Trait seul » pour isoler le trait au-dessus d'un masque (pupilles) |
| **Calques synchronisés** | Calques › ⋮ › « 🔄 Synchroniser avec un calque… » : le calque suit les changements de dessin d'un autre par nom (bouche et mâchoire, par exemple) ; les dessins manquants sont créés |
| **Calques clones** | Calques › ⋮ › « 🔗 Cloner » : nouveau calque qui partage la bibliothèque de dessins de la source (main gauche / main droite), avec ses propres transformations. « Détacher le clone » lui rend sa propre copie |
| **Pivot aimanté au centre des articulations** | Outil Transfo. › Pivot : toucher près d'un cercle d'articulation place le pivot exactement en son centre (calque, parent ou enfants) |
| **Pelure en contour** | Options de la pelure d'oignon › « Pelure en contour » : les images voisines en traits seuls, sans aplat |

<img src="docs/captures/ui_v30_rig.png" width="220">

## Nouveautés v2.9.0

| Fonction | Où la trouver |
|---|---|
| **Étalonnage visible dans l'éditeur** | Actif dès qu'un étalonnage existe ; case « Voir l'étalonnage dans l'éditeur » dans le dialogue, ou menu ⋮ › Affichage. Seule la feuille est étalonnée, pas le fond autour |
| **Enveloppe de déformation** | Lasso › sélection › « Enveloppe » : grille de 9 poignées (coins, milieux des bords, centre) qui courbe les traits ; « Remettre à plat » revient au dessin d'origine |
| **Axe de symétrie incliné** | Pinceau ou forme › Symétrie › « Inclinaison : 0° » (curseur, aimanté à 0° et ±45°), ou poignée ronde au bout de l'axe en mode « Déplacer l'axe » |
| **Noms des fichiers exportés** | Exporter › « Noms des fichiers… » : modèles prêts ou personnalisés avec {projet} {date} {heure} {format} {ips} {duree} {num} |
| **Grains de pinceau** | Pinceau texturé › « Texture… » : Ronde, Craie, Éponge, Fusain, Poils de pinceau, ou « Importer une image de grain… » (photo recadrée, le sombre devient l'encre ; enregistrée dans le projet ; un pinceau enregistré garde son grain pour tous les projets) |

| Axe incliné | Enveloppe, grains, étalonnage |
|---|---|
| <img src="docs/captures/ui_v29_symmetry.png" width="220"> | <img src="docs/captures/ui_v29_envelope.png" width="220"> |

## Nouveautés v2.8.0

| Fonction | Où la trouver |
|---|---|
| **Icônes redessinées** | 69 icônes deux tons (trait + aplat bleu léger), coins arrondis ; l'accueil n'utilise plus d'émojis |
| **Curseurs de poses enregistrés** | Menu ⋮ › « Curseurs de poses » : un mélange de poses gardé dans le projet (« Garder dans le projet »), réutilisable sans passer par la bibliothèque |
| **Trait invisible** | Pastille du pinceau ou des formes › « Trait invisible » : le trait ferme les zones de couleur mais n'apparaît pas au rendu (guide pointillé dans l'éditeur seulement) |
| **Étalonnage du film** | Menu ⋮ › Mise en scène › « Étalonnage du film », ou en tête du panneau d'export : noirs, tons moyens, hautes lumières, contraste, saturation, température, avec courbe et aperçu |
| **Effets animés** | Propriétés du calque › Effets › « ◆ Clé d'effets ici » : lueur, flou, ombre, couleurs varient dans le temps (interpolation entre les clés) |
| **Pinceau texturé** | Pinceau › Style › « Pinceau texturé » : empreintes dispersées ; pastille « Texture… » pour le nombre d'empreintes et la dispersion |

<img src="docs/captures/icones.png" width="420">

## Nouveautés v2.7.0

| Fonction | Où la trouver |
|---|---|
| **Axe de symétrie déplaçable** | Pinceau ou forme › « Symétrie » › « Déplacer l'axe », glisser sur la feuille, puis « Verrouiller l'axe » (aimanté au centre ; « Centrer l'axe ») |
| **Opacité selon la pression** | Pinceau › « Pression : Épaisseur / Opacité / Épaisseur et opacité » |
| **Vitesse du doigt** | Pinceau › « Vitesse du doigt » : sans stylet, un geste rapide donne un trait plus fin ou plus léger |
| **Outil Couper** | Plus d'outils › Couper (touche X) : toucher ou balayer un bout de trait qui dépasse ; il est coupé net au croisement |
| **Vue de référence** | Plus d'outils (ou menu ⋮ › Affichage) : image modèle ou palette toujours visible ; la toucher prend la couleur ; barre de titre = déplacer, coin = agrandir |
| **Mélanger des poses** | Menu ⋮ › « Mélanger des poses » : 2 à 4 poses (ex. tête de face, trois-quarts, profil), un curseur passe de l'une à l'autre et pose la clé |

Les poses enregistrées gardent désormais aussi les angles des os et le dessin exposé (bouche, tête…).

<img src="docs/captures/ui_harmony_tools.png" width="220">

## Nouveautés v2.6.0 (d'après la présentation de Harmony 24)

- **Guides de symétrie** : verticale, horizontale ou double (pastille du pinceau et des formes) ; le trait est reproduit en miroir autour du centre de la feuille.
- **Modes du pot de peinture** : Peindre, Zones vides (ne touche pas aux zones déjà peintes), Repeindre (seulement les zones déjà peintes), Dépeindre.
- **Marqueurs de dessins** : appui long sur une image › « Marquer le dessin » : Clé, Extrême ou Intervalle (pastille C / E / I sur la miniature). La pelure d'oignon et le feuilletage peuvent ne montrer que les clés, ou les clés et extrêmes (menu ⋮ › Options).
- **Direction artistique blanc et bleu** sur toute l'application.
- Analyse détaillée de la vidéo et des écarts restants : [docs/analyse-video-harmony-24.md](docs/analyse-video-harmony-24.md).

## Nouvelle interface (v2.5.0)

Direction artistique « carnet à feuilleter », pensée pour le téléphone et les débutants :

- **blanc et bleu** : barres blanches, fond bleuté autour de la feuille, accent bleu PixelPro (#1F6FEB), titres bleu nuit, icônes au trait dessinées pour l'application ;
- **barre du haut** : retour, annuler / rétablir, dupliquer l'image, pelure d'oignon, menu ⋮ ;
- **5 outils principaux** (pinceau, gomme, lasso, remplir, texte) + formes + « plus d'outils » (transformer, os, pipette, tampon) ; à droite, la **taille du trait** et la **couleur** ;
- **toucher l'outil actif** ouvre ses réglages (taille, opacité, lissage, style) ;
- **pastille flottante** au bas de la feuille : options de l'outil (formes, sélection, gomme, os, clés…) ;
- **bande d'images** avec miniatures numérotées : toucher = aller à l'image, glisser = défiler, appui long = actions (dupliquer, vider, allonger, clés, lip-sync, séquence…), « + » = nouvelle image ;
- **menu ⋮ en panneau bas** : interrupteurs (pelure, grille, stylet), calques, import, mise en scène, et grand bouton **« Exporter le film »** ;
- **roue chromatique** + code hexadécimal + palette du projet en pastilles rondes ;
- le mode **pro** (feuille d'exposition des calques, clés, sons) reste à un geste : bouton Calques ;
- **accueil** : cartes de projets avec badges durée / cadence, barre du bas avec grand bouton « + ».

## Fonctions (v3.4.0)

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
- **2 doigts** : zoom, déplacement et rotation de la vue.
- **Bande d'images** : toucher = aller à l'image, glisser = défiler, appui long = actions sur l'image, « + » = nouvelle image.
- **Outil Transformer** : 1 doigt = déplacer, 2 doigts = pivoter / agrandir. Une clé est posée automatiquement.
- **Timeline pro** (bouton Calques) : toucher une case pour la sélectionner, glisser sur les numéros pour parcourir l'animation, appui long sur un nom de calque pour ses options.

## Compiler

Prérequis : JDK 17 ou plus, SDK Android (plateforme 34).

```bash
./gradlew assembleRelease        # APK dans app/build/outputs/apk/release/
./gradlew testReleaseUnitTest    # 52 tests (Robolectric, rendu natif)
```

Le workflow GitHub Actions `.github/workflows/build-apk.yml` recompile l'APK à chaque push. L'APK est téléchargeable dans l'onglet *Actions*, rubrique *Artifacts*.

**Avant une diffusion publique** (Play Store), il faut créer une clé de signature de production et la configurer dans `app/build.gradle.kts`. La clé de démonstration ne doit pas servir en production.
