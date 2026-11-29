# Conversion de rigs Blender en personnages 2D

Script utilisé pour créer les 3 personnages fournis (`app/src/main/assets/stickmen.json`).

**Principe** (sans Blender, lecture directe du fichier `.blend` avec `blender-asset-tracer`) :
1. Squelette : positions des os au repos, en vue de face (x = X Blender, y = −Z), avec parentés et contraintes IK.
2. Pièces : chaque face du maillage est attribuée à l'os qui a le plus de poids (groupes de sommets), puis à son matériau. Les faces d'un même couple (os, matériau) sont unies en une silhouette 2D (`shapely`) et simplifiées.
3. Ordre d'affichage : profondeur moyenne (axe Y Blender).

Dans l'application, chaque pièce devient une forme remplie avec un contour noir, **rigide et liée à son os**. Les os reçoivent :
- des noms anatomiques (G / D = côté du personnage vu de face) ;
- des limites de rotation ;
- un verrouillage IK pour le tronc ;
- des contrôleurs de pose.

```bash
pip install blender-asset-tracer zstandard shapely
python3 extract.py <dossier contenant chars.blend et STICKMANRIG.blend> rigs.json
```

Les fichiers `.blend` ne sont pas versionnés (licences des auteurs).
