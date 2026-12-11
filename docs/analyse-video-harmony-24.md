# Analyse de la vidéo de présentation « Harmony 24 » (≈ 54 min, en français)

Source : vidéo fournie par l'utilisateur (2 parties, 30 min + 23 min 40 s), présentée par une spécialiste solutions de l'éditeur.
Méthode : transcription automatique locale (modèle Whisper « small », sans envoi à un service externe) + relevé d'images toutes les 45 s.
La transcription automatique comporte des erreurs de mots (« lièvre » pour *layer*, « vie nodale » pour *vue nodale*…) : le résumé ci-dessous en tient compte et reste une **reformulation**, pas une citation.

## 1. Ce que montre la vidéo (par séquence)

| Temps | Thème | Points clés |
|---|---|---|
| 0:00 | Introduction | Harmony couvre toute la chaîne : design, animation brute, animation, compositing, export, intégration 3D. |
| 1:40 | Bibliothèque et modèles (*templates*) | Un modèle est un morceau de scène réutilisable, glissé dans la caméra, la timeline ou la vue nodale. |
| 2:45 | Vues liées | Caméra, timeline, feuille d'exposition (Xsheet) et vue nodale montrent la même scène ; la vue nodale aide quand les calques sont trop nombreux. |
| 4:15 | Bitmap, vecteur, vecteur texturé | Bitmap : léger, joli trait texturé, peu modifiable. Vecteur : net à tout zoom, chaque trait modifiable. Vecteur texturé : la souplesse du vecteur avec le rendu du bitmap, plus lourd. |
| 8:00 | Pinceau personnalisable | Nouveaux réglages : nombre d'empreintes (*count*) et décalage aléatoire en X et en Y de la pointe, pour des pinceaux texturés. |
| 9:20 | Crayon (*pencil*) | Textures procédurales répétées le long du trait (dont un style « croquis ») ; nouvelle opacité mini / maxi pilotée par la pression, l'inclinaison ou la vitesse du stylet. |
| 11:45 | Guides de symétrie | Symétrie verticale, horizontale ou double ; axe déplaçable, pivotable et verrouillable ; utile pour le design et les retouches de rig. |
| 12:55 | Lien avec Storyboard Pro | L'animatique (avec mouvements de caméra) passe du logiciel de storyboard à Harmony. |
| 13:40 | Marqueurs de dessins | Chaque dessin est marqué clé, extrême (*breakdown*) ou intervalle ; on feuillette et on règle la pelure d'oignon sur les seuls dessins marqués, pour vérifier les arcs. |
| 15:35 | Mise au propre (encrage) | Outil de coupe : il retire d'un geste les bouts de traits qui dépassent après les croisements. |
| 16:20 | Vue de référence | Modèle couleur toujours visible dans l'interface (même en zoomant), avec pipette ; utile sur un seul écran. |
| 17:50 | Trait et couleur séparés | Un même calque contient un niveau « trait » et un niveau « couleur » sous le trait, comme les celluloïds. Création automatique de la couleur à partir du trait, avec des lignes invisibles pour fermer les zones. |
| 19:25 | Modes du pot de peinture | Peindre, Peindre les zones vides, Repeindre, Dépeindre, Encre (traits seulement), Trait invisible ; application à toutes les images en une sélection. |
| 21:25 | Cut-out (pantins) et *pegs* | Un calque par pièce, animé par des *pegs* (comme les réglettes à ergots du papier). |
| 22:55 | Déformeurs | Os, courbes, enveloppes ; nouveau déformeur « conscient de la forme » qui tient compte des trous du dessin (ex. une écharpe). |
| 25:10 | Animation hybride et lip-sync auto | Animation image par image + pièces sur *pegs* (ex. bouche) ; substitution de dessins ; détection des syllabes dans le son puis association aux bouches A, B, C… ; un point de départ à retoucher. |
| 29:30 | *Master controllers* | Poses de tête préparées par le rigger (face, trois-quarts, profil, haut / bas) ; le logiciel interpole entre elles ; aussi pour clignements et bouches. |
| 32:35 | Bibliothèque de poses et d'actions | Poses statiques glissées sur le bon personnage seulement ; actions animées (cycle de marche, clignement) réutilisables. |
| 34:35 | Multiplan et décors en profondeur | Décors 2D placés en profondeur sur des *pegs* ; vues de dessus et de côté pour placer la caméra. |
| 36:25 | Intégration 3D | Moteur Vulkan, modèles 3D avec os et géométrie qui plie, dessin sur un calque incliné, *toon shader* (contour), rendu via Blender ou Maya. |
| 43:00 | Compositing | Nœuds lueur (*glow*), transparence, flou, courbes de couleur sur toute la scène ; effets animables et partageables. |
| 48:10 | *Port filtering* | Appliquer un effet à une partie nommée d'un personnage (ex. le sac) ; mode cache qui respecte l'ordre devant / derrière. |
| 50:40 | Exports | Nœuds d'écriture (PNG, EXR, JPEG…) jusqu'en 8K, export vers After Effects, noms de fichiers automatiques ($scene, $date, numéro d'image). |

## 2. Comparaison avec PixelPro Anim

Légende : ✅ présent · 🆕 ajouté en 2.6, 2.7, 2.8 ou 2.9 · 🟡 partiel · ❌ manquant · ⛔ hors du champ d'une application mobile

| Fonction montrée | PixelPro Anim | Commentaire |
|---|---|---|
| Bibliothèque d'éléments, poses | ✅ | Éléments (avec rig) et poses ; personnages réutilisables entre projets. |
| Feuille d'exposition + timeline | ✅ | Bouton Calques. |
| Vue nodale | ⛔ | Trop lourd sur téléphone ; les propriétés de calque (parent, masque, effets) en tiennent lieu. |
| Vecteur pur | ✅ | Tout le dessin est vectoriel. |
| Bitmap / vecteur texturé | 🆕 2.8 | Pinceau texturé : empreintes dispersées (nombre et dispersion réglables, tirage aléatoire stable) ; en 2.9, grains fournis (craie, éponge, fusain, poils) ou image de grain importée. Pas de vrai calque bitmap. |
| Opacité du crayon selon pression / vitesse | 🆕 2.7 | Pinceau › « Pression » : épaisseur, opacité ou les deux ; « Vitesse du doigt » simule la pression sans stylet. L'inclinaison du stylet n'est pas utilisée. |
| Guides de symétrie | 🆕 | Verticale, horizontale, double ; en 2.7, axe déplaçable (« Déplacer l'axe »), verrouillable, aimanté au centre ; en 2.9, axe inclinable (curseur ou poignée, aimanté à 0° et ±45°). |
| Marqueurs clé / extrême / intervalle | 🆕 | Appui long sur une image › Marquer ; pastille C / E / I sur la miniature ; pelure et feuilletage filtrables. |
| Outil de coupe des dépassements | 🆕 2.7 | Outil Couper (Plus d'outils, touche X) : toucher ou balayer un bout qui dépasse le coupe net au croisement le plus proche. |
| Vue de référence | 🆕 2.7 | Panneau flottant (image modèle ou palette du projet), déplaçable et redimensionnable ; le toucher prend la couleur. |
| Trait et couleur séparés | ✅ | Couches Trait / Couleur / Dessus / Dessous dans chaque dessin. |
| Fermeture des zones ouvertes | ✅ | « Fermer les trous » du pot de peinture. |
| Modes de peinture | 🆕 | Peindre, Zones vides, Repeindre, Dépeindre. Encre seule : via Lasso › Couleur du trait. Trait invisible : 🆕 2.8 (pastille du pinceau). |
| Peindre toutes les images d'un coup | 🟡 | « Remplacer partout » une couleur de la palette. |
| Pantins, *pegs*, pivots | ✅ | Parent, pivot, clés interpolées, limites de rotation. |
| Os et cinématique inverse | ✅ | Os, IK, contrôleurs, limites anatomiques. |
| Déformeur tenant compte des trous | 🟡 | Pour les images : poids calculés en suivant la forme ; pour les traits vectoriels, liaison rigide ou pondérée classique. |
| Courbes et enveloppes de déformation | 🆕 3.0 ✅ | Enveloppe 3 × 3 et courbe de Bézier posées sur un calque, animées par clés et enregistrées (Transfo. › Enveloppe animée / Courbe animée). Enveloppe ponctuelle sur la sélection depuis 2.9. Pas de chaîne de plusieurs courbes. |
| Substitution de dessins | ✅ | |
| Lip-sync automatique | ✅ | Bouches A à X, détection d'après le son. |
| *Master controllers* (interpolation de poses de tête) | 🆕 2.7 | « Mélanger des poses » : 2 à 4 poses enregistrées, un curseur interpole transformations et os ; le dessin bascule à mi-chemin. En 2.8, les curseurs sont enregistrés dans le projet. |
| Actions animées en bibliothèque | 🟡 | Un élément garde ses calques ; à valider pour un cycle complet. |
| Multiplan, parallaxe | ✅ | Profondeur des calques + caméra. |
| Vues de dessus / de côté | ❌ | |
| 3D (modèles, toon shader, rendu Blender / Maya) | ⛔ | |
| Effets : lueur, flou, ombre, couleurs | ✅ 🆕 2.8 | Par calque ; animables dans le temps par clés d'effets (2.8). |
| Courbes de couleur sur toute la scène | 🆕 2.8 | Étalonnage du film appliqué à l'export (noirs, tons moyens, hautes lumières, contraste, saturation, température). Visible aussi dans l'éditeur depuis la 2.9 (désactivable). |
| Effet sur une partie du personnage / caches | 🟡 | Masques de calque (clip / clip inversé). |
| Exports PNG / JPEG / MP4 / GIF / SVG / PDF | ✅ | Jusqu'en 4K. |
| 8K, EXR, export After Effects | ❌ | 8K peu réaliste sur téléphone. |
| Noms de fichiers automatiques | 🆕 2.9 | Modèle personnalisable : projet, date, heure, format, cadence, durée, numéro d'export. |

## 3. Pistes prioritaires

Réalisées en 2.7 : axe de symétrie déplaçable, opacité selon la pression (et la vitesse du doigt), outil Couper, vue de référence flottante, mélange de poses.

Réalisées en 2.8 : curseurs de poses enregistrés, trait invisible, étalonnage du film, effets animables, pinceau texturé, icônes redessinées.

Réalisées en 2.9 : étalonnage visible dans l'éditeur, enveloppe de déformation, axe de symétrie incliné, modèle de nom de fichier, grains de pinceau importés (gardés dans les pinceaux enregistrés).

Réalisées en 3.0 : enveloppe animable et déformeur en courbe sur un calque, avec clés dans le temps (voir aussi [analyse-video-rigging.md](analyse-video-rigging.md)).

Suivantes (à valider) :
1. **Vue de dessus / de côté** de la scène multiplan.
2. **Texture de papier** sur la feuille (grain visible sous le trait et la couleur).
3. **Export par lot** de plusieurs formats en une fois (16:9, 9:16, 1:1).
4. **Transformation statique** : décaler un calque une fois pour toutes sans toucher à son animation.
