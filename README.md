# PixelPro Anim — studio d'animation 2D pour Android

Application Android originale d'animation 2D vectorielle. Elle reprend les **principes de travail** des logiciels professionnels comme Toon Boom Harmony : feuille d'exposition, pelure d'oignon, clés de transformation, palettes, séparation trait / remplissage. Elle a été conçue pour les formations PixelPro (communicants, journalistes, agents publics, créateurs de contenus).

> Rétro-ingénierie **fonctionnelle** uniquement : aucun code, aucune ressource ni aucun format de Toon Boom n'a été décompilé ou réutilisé. Voir [docs/analyse-fonctionnelle.md](docs/analyse-fonctionnelle.md) et la **couverture du cahier des charges** (inventaire Harmony 27.1 Premium) : [docs/cahier-des-charges-couverture.md](docs/cahier-des-charges-couverture.md).

| Accueil | Éditeur (portrait) | Éditeur (paysage) |
|---|---|---|
| <img src="docs/captures/home_portrait.png" width="220"> | <img src="docs/captures/ui_portrait.png" width="220"> | <img src="docs/captures/ui_landscape.png" width="440"> |

## Installer l'APK

1. Copier [`dist/PixelProAnim-1.1.0.apk`](dist/PixelProAnim-1.1.0.apk) sur le téléphone (Android 8.0 ou plus récent).
2. L'ouvrir et autoriser « Installer des applications inconnues » pour le gestionnaire de fichiers ou le navigateur.
3. Play Protect peut afficher un avertissement, car l'APK est signé avec une **clé de démonstration**. Choisir « Installer quand même ».

## Fonctions

- **Page d'accueil « Mes projets »** :
  - vignettes (aperçu de l'image 1), format, durée et date de modification ;
  - « Nouveau projet » (nom, format, cadence, durée, fond) ou **démarrage rapide** en un geste (YouTube 16:9, Reels 9:16, Carré, Post 4:5, HD 720p) ;
  - appui long ou ⋮ sur un projet : ouvrir, renommer, dupliquer, **exporter / partager (.ppa)**, supprimer ;
  - « Importer » : récupérer un projet .ppa reçu par WhatsApp, e-mail ou clé USB.
- **Dessin vectoriel** : pinceau à main levée avec lissage et pression du stylet, ligne, rectangle, ellipse, gomme, remplissage des formes fermées, pipette.
- **Timeline / feuille d'exposition** :
  - calques (afficher, verrouiller, opacité, ordre, duplication) ;
  - dessins maintenus sur plusieurs images ;
  - boutons ＋ Vide, ⧉ Dupliquer, ⇥ +1, ⇤ −1.
- **Pelure d'oignon** : dessins précédents en rouge, suivants en vert, de 0 à 5 de chaque côté.
- **Animation par clés** (cut-out) : déplacer, pivoter ou agrandir un calque. Les clés ◆ sont interpolées, avec une option d'accélération / décélération.
- **Rotoscopie** : import d'une photo ou d'une image en calque de référence.
- **Formats** : 16:9, 9:16 (Reels / TikTok / Statut), 1:1, 4:5, 720p, avec une cadence de 8 à 30 i/s et un fond blanc, noir ou d'incrustation (vert / bleu).
- **Export** : vidéo MP4 (720p / 1080p) dans *Films/PixelProAnim*, séquence PNG avec ou sans fond transparent, image unique, partage direct.
- Annuler / rétablir (40 niveaux), sauvegarde automatique, plusieurs projets.
- Mode « stylet uniquement » : le doigt déplace la vue (anti-paume).

## Gestes

- **1 doigt / stylet** : outil actif.
- **2 doigts** : zoom et déplacement de la vue (Menu › Recadrer pour revenir).
- **Outil Transformer** : 1 doigt = déplacer, 2 doigts = pivoter / agrandir. Une clé est posée automatiquement.
- **Timeline** : toucher une case pour la sélectionner, glisser sur les numéros pour parcourir l'animation, appui long sur un nom de calque pour ses options.

## Compiler

Prérequis : JDK 17 ou plus, SDK Android (plateforme 34).

```bash
./gradlew assembleRelease        # APK dans app/build/outputs/apk/release/
./gradlew testReleaseUnitTest    # 15 tests (Robolectric, rendu natif)
```

Le workflow GitHub Actions `.github/workflows/build-apk.yml` recompile l'APK à chaque push. L'APK est téléchargeable dans l'onglet *Actions*, rubrique *Artifacts*.

**Avant une diffusion publique** (Play Store), il faut créer une clé de signature de production et la configurer dans `app/build.gradle.kts`. La clé de démonstration ne doit pas servir en production.
