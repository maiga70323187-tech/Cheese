# Analyse d'un tutoriel vidéo : montage (*rigging*) d'un personnage découpé

**Objet** : comprendre la méthode de montage d'un personnage découpé (marionnette) dans Toon Boom Harmony, puis appliquer ce qui manque à PixelPro Anim (v3.0.0).

## Méthode

- **Source** : 9 fichiers vidéo, assemblés dans l'ordre de leur numéro. Total : 76 min 32 s, 720p, 30 images/s. L'assemblage est continu, sans coupure ni doublon aux raccords.
- **Langue** : tutoriel en anglais, par un créateur tiers.
- **Transcription** : faite sur place avec Whisper (modèle *small*), sans envoi à un service extérieur. Elle compte 1 403 segments horodatés. Les termes techniques ont été vérifiés sur les images de la vidéo (une image toutes les 30 s, en planches-contacts).
- **Droits** : seule la méthode est retenue. Le personnage, son nom, la marque de l'auteur et les séquences de partenariat ne sont pas repris. Le résumé ci-dessous est une reformulation, pas une citation.

## Déroulé du tutoriel (reformulé)

| Repère | Étape | Ce qu'il faut retenir |
|---|---|---|
| 00:00 | Introduction | Harmony permet l'animation image par image et l'animation de marionnette. Le montage prépare la seconde. |
| 03:30 | Préparation du dessin | Importer l'image de référence et la verrouiller ; table lumineuse. Le crayon et le pinceau n'ont pas les mêmes bouts de trait : cela compte quand on coupe les traits en trop. |
| 06:30 | Articulations | Une articulation se dessine avec un cercle. Un tout petit cercle invisible marque son centre, où l'on placera le pivot. |
| 10:00 | Membres symétriques | Pour la seconde jambe, on duplique le calque au lieu de le cloner : un clone partagerait toutes les modifications. |
| 12:50 | Pivots (*pegs*) | Chaque partie reçoit un pivot, placé au centre du cercle d'articulation. |
| 18:00 | Vue nodale et hiérarchie | Exemple d'un bras (épaule, bras, avant-bras, main), puis tout le corps : bassin, ventre, poitrine, bras, cou, tête. Un pivot maître sous les pieds porte l'ensemble. |
| 24:20 | Raccord automatique (*auto-patch*) | Il efface le trait de l'articulation entre deux parties. La couleur doit être séparée du trait. |
| 27:25 | Organisation | Fonds colorés (*backdrops*), regroupements, groupes. Un masque inversé (*cutter*) découpe l'ombre du cou. |
| 46:00 | Clignement | Animé image par image sur son propre calque. Les pupilles sont découpées par le masque de l'œil ; le trait est isolé au-dessus. |
| 51:50 | Bouches | Tableau de bouches pour la synchronisation labiale (variantes tristes comprises). La mâchoire est séparée et synchronisée avec la bouche (*sync layer*). |
| 59:00 | Bibliothèque de mains | Les mains sont rangées dans une bibliothèque de dessins ; la seconde main est un clone qui partage les dessins. |
| 64:25 | Transformation statique | Décaler une partie une fois pour toutes sans toucher à l'animation. |
| 65:25 | Déformeurs | Os, courbe, enveloppe. Les clés se posent sur le groupe de déformation ; la taille du cercle règle la douceur de la courbe. |

## Comparaison avec PixelPro Anim

| Notion du tutoriel | Dans PixelPro Anim | État |
|---|---|---|
| Image de référence verrouillée, table lumineuse | Import d'image, verrou de calque, pelure d'oignon | Déjà présent |
| Pivots et hiérarchie (parent / enfant) | Pivot par calque, parent, pivot maître, os et IK | Déjà présent |
| Pivot au centre de l'articulation | **Aimantation du pivot au centre d'un cercle** (calque, parent, enfants) | Ajouté en 3.0 |
| Raccord automatique | **Calques › ⋮ › Raccord automatique** : couleur redessinée sur le calque voisin | Ajouté en 3.0 |
| Trait isolé au-dessus d'un masque | Option **« Trait seul »** du raccord | Ajouté en 3.0 |
| Masque inversé (*cutter*) | Masques de calque | Déjà présent |
| Clignement image par image | Dessins, duplication, marqueurs | Déjà présent |
| Tableau de bouches, synchronisation labiale | Substitution de dessins, synchro labiale | Déjà présent |
| Mâchoire synchronisée avec la bouche | **Calques › ⋮ › Synchroniser avec un calque** | Ajouté en 3.0 |
| Clone partageant les dessins | **Calques › ⋮ › Cloner** / Détacher le clone | Ajouté en 3.0 |
| Déformeur d'os | Os et IK | Déjà présent (réglage différent) |
| Déformeurs courbe et enveloppe animés | **Transfo. › Courbe animée / Enveloppe animée**, clés par image | Ajouté en 3.0 |
| Pelure d'oignon lisible | **Pelure en contour** (traits seuls) | Ajouté en 3.0 |
| Vue nodale, fonds colorés, groupes | Liste et propriétés des calques | Non repris : trop lourd sur téléphone |
| Transformation statique | — | Non réalisé (contournement : clé sur toute la durée) |
| Bouts de trait (crayon / pinceau) | — | Non réalisé |
| Tout le montage ci-dessus, fait à la main pendant 76 min | **Rig automatique** depuis une seule image (menu ⋮ › « Personnage animable depuis une image ») : découpage, pivots, hiérarchie, pivot maître sous les pieds, recouvrement des jointures, clignement, tableau de bouches | Ajouté en 3.3 |
| Poser le personnage | **Transfo. › Poser** : toucher un membre et glisser ; **animations toutes faites** | Ajouté en 3.3 |

## Version 3.3 : le montage automatique

La transcription du tutoriel a été relue pour automatiser chaque étape du montage. Un débutant n'a plus à les faire :

| Étape du tutoriel | Ce que fait l'application toute seule |
|---|---|
| Découper le dessin en parties, cercle d'articulation | Découpage en 16 membres ; chaque membre recouvre son parent autour de l'articulation |
| Placer un pivot au centre de chaque articulation | Pivots calculés aux épaules, coudes, poignets, hanches, genoux, chevilles, cou, taille |
| Hiérarchie et pivot maître sous les pieds | Racine « 🧍 Nom » sous les pieds ; chaîne main → avant-bras → bras → torse → bassin |
| Raccord des jointures | Recouvrement avec la matière du membre (manche, pantalon, peau) |
| Clignement sur son propre calque | Calque « Yeux » : ouverts / fermés |
| Tableau de bouches | Calque « Bouche » : 8 formes (A–X), la bouche d'origine est masquée quand il parle |
| Animer | 9 animations toutes faites, ou mode Poser au doigt |

## Limites

- Les déformeurs agissent sur les **calques vectoriels**. Une courbe se compose d'un seul segment de Bézier : il n'y a pas de chaîne de plusieurs courbes.
- Entre deux clés, la forme est interpolée de façon linéaire, sans courbe d'accélération propre au déformeur.
- Le raccord automatique redessine la couleur du calque source sur le calque cible. Il suppose, comme dans le tutoriel, que la couleur est un aplat séparé du trait.
- La synchronisation se fait par **nom de dessin** : les deux calques doivent employer les mêmes noms (A, E, O…).
- Rig automatique : il faut un personnage entier, debout, de face ou de trois-quarts, sur fond uni, bras un peu écartés. De profil, bras collés au corps ou levés, les bras ne sont pas séparés (un message le signale). Sur une vue de trois-quarts, la bouche ajoutée peut tomber sur la joue : on peut la déplacer (Transfo. › Déplacer, calque « Bouche »).
- Ce qui reste à vérifier sur un téléphone réel : la prise en main des poignées au doigt et la lisibilité de la pelure en contour.
