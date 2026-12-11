package com.pixelpro.anim.editor

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import com.pixelpro.anim.model.AudioClip
import com.pixelpro.anim.model.BrushStyle
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.FillType
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.ParticlePreset
import com.pixelpro.anim.model.ParticleSettings
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.PoseData
import com.pixelpro.anim.model.Transform
import java.util.TreeMap
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

enum class Tool(val icon: String, val label: String, val hint: String) {
    SELECT("⬚", "Sélection", "Touchez un trait ou entourez-en plusieurs, puis déplacez / pivotez (poignée ronde) / redimensionnez (coin)"),
    BRUSH("✏️", "Pinceau", "Dessin vectoriel à main levée (pression du stylet, styles crayon / marqueur / aérographe)"),
    ERASER("🧽", "Gomme", "Efface les traits touchés"),
    LINE("╱", "Ligne", "Trait droit"),
    POLYLINE("⌇", "Polyligne", "Touchez pour poser des points ; touchez le premier point pour fermer, ou « ✓ Terminer »"),
    RECT("▭", "Rectangle", "Rectangle"),
    ELLIPSE("◯", "Ellipse", "Ellipse ou cercle"),
    TEXT("T", "Texte", "Touchez pour écrire un titre ; touchez un texte existant pour le modifier"),
    FILL("🪣", "Remplir", "Peint la zone fermée par un ou plusieurs traits (petits trous fermés automatiquement)"),
    PICKER("💧", "Pipette", "Prélève la couleur d'un trait"),
    TRANSFORM("✥", "Transfo.", "Déplace (1 doigt) ou pivote / agrandit (2 doigts) le calque ou la caméra, avec clé automatique"),
    STAMP("⎘", "Tampon", "Touchez pour poser une copie du presse-papiers (copiez d'abord des traits avec Sélection)"),
    BONE("🦴", "Os", "Créer : tracez les os (partir du bout d'un os l'enchaîne). Animer : faites pivoter un os, la clé est posée"),
    CUTTER("✂", "Couper", "Touchez ou balayez un bout de trait qui dépasse : il est coupé net au croisement"),
}

/** Bouches standard pour la synchronisation labiale (tableau de bouches classique). */
enum class Phoneme(val letter: String, val hint: String) {
    A("A", "M, B, P — bouche fermée"),
    B("B", "Consonnes (K, S, T, D, R…) — dents serrées"),
    C("C", "É, I — bouche entrouverte"),
    D("D", "A — grande ouverture"),
    E("E", "O — arrondie"),
    F("F", "OU, U — lèvres en avant"),
    G("G", "F, V — dents sur la lèvre"),
    X("X", "Repos / silence"),
}

/** État de l'éditeur partagé par toutes les vues + historique d'annulation. */
class Editor(initial: Project) {
    var project: Project = initial
        private set
    var frame = 0
        private set
    var layerIndex = (initial.layers.size - 1).coerceAtLeast(0)
        private set

    var tool = Tool.BRUSH
    var color = Color.BLACK
    var color2 = Color.WHITE
    var brushSize = 8f
    var opacity = 1f
    var smoothing = 0.45f
    var brushStyle = BrushStyle.SMOOTH
    var fillType = FillType.SOLID
    var fillGap = 8f
    /** Mode du pot de peinture (peindre, zones vides seulement, repeindre, dépeindre). */
    var fillMode = FillMode.PAINT
    var textFont = 1
    var textSize = 96f
    var onion = true
    var onionPrev = 2
    var onionNext = 1
    /** Pelure d'oignon et feuilletage limités aux dessins marqués : 0 = tous, 1 = clés, 2 = clés et extrêmes. */
    var onionMarks = 0
    var stylusOnly = false
    var playing = false
    var pivotMode = false
    /** Mode « Poser » de l'outil Transfo. : toucher un membre et glisser le fait pivoter autour de son articulation. */
    var poseMode = false
    var boneAnimate = false
    var boneIK = false
    /** Mode « Ajuster » de l'outil Os : déplacer les articulations du squelette au repos. */
    var boneAdjust = false
    /** Gomme : false = précise (efface seulement sous la gomme), true = élément entier. */
    var eraserWhole = false
    /** Gomme couleur : toucher une couleur efface tous ses pixels (image) ou ses aplats / traits (dessin). */
    var eraserColor = false
    /** Gomme couleur : tolérance (0 = couleur exacte … 255 = tout). */
    var colorTolerance = 32
    /** Gomme couleur : true = dans toute l'image, false = seulement la zone touchée. */
    var colorEverywhere = true
    /** Couche d'art des nouveaux traits (voir Art). */
    var currentArt = com.pixelpro.anim.model.Art.LINE
    var pointEdit = false
    /** Table lumineuse : pelure d'oignon sur tous les calques. */
    var onionAll = false
    /** Guides de perspective : 0 aucun, 1 ou 2 points de fuite ; positions en fraction de la scène. */
    var perspective = 0
    var horizon = 0.4f
    var vp1 = 0.5f
    var vp2 = 0.9f
    var perspectiveSnap = true
    /** Chemin de mouvement (coordonnées de scène), défini depuis un trait sélectionné. */
    var motionPath: FloatArray? = null
    var showGrid = false
    /** Grille des pixels affichée quand la vue est très agrandie (≥ 800 %). */
    var pixelGrid = true
    var mirrorView = false
    /** Symétrie de dessin : 0 = non, 1 = axe vertical, 2 = axe horizontal, 3 = double. */
    var symmetry = 0
    /** Position de l'axe de symétrie (fraction de la largeur / hauteur de la feuille). */
    var symX = 0.5f
    var symY = 0.5f
    /** Axe de symétrie déverrouillé : glisser sur la feuille le déplace au lieu de dessiner. */
    var symAxisEdit = false
    /** Ce que pilote la pression : épaisseur, opacité ou les deux (voir PressureFx). */
    var pressureFx = com.pixelpro.anim.model.PressureFx.WIDTH
    /** Au doigt (sans stylet), la vitesse du geste remplace la pression : rapide = fin et léger. */
    var speedPressure = false
    /** Nouveaux traits invisibles (ferment les zones de couleur sans apparaître au film). */
    var invisibleLine = false
    /** Pinceau texturé : dispersion (en largeurs de trait) et empreintes par pas. */
    var brushScatter = 0.6f
    var brushStamps = 3
    /** Grain des empreintes du pinceau texturé (null = rond, voir engine.Grains). */
    var brushGrain: String? = null
    /** Inclinaison de l'axe de symétrie, en degrés (0 = droit). */
    var symAngle = 0f
    /** Montre l'étalonnage du film dans l'éditeur. */
    var gradePreview = true
    /** Pelure d'oignon en contour coloré (traits seuls). */
    var onionOutline = false

    /** Incline l'axe de symétrie (−90° à 90°), aimanté à 0° et ±45°. */
    fun setSymmetryAngle(deg: Float) {
        var a = deg.coerceIn(-90f, 90f)
        for (m in floatArrayOf(-90f, -45f, 0f, 45f, 90f)) if (kotlin.math.abs(a - m) < 1.5f) a = m
        symAngle = a
        notifyChanged()
    }

    /** Ajoute un grain importé au projet (masque déjà normalisé) et le choisit pour le pinceau. */
    fun addGrain(mask: android.graphics.Bitmap): String {
        checkpoint()
        val id = com.pixelpro.anim.engine.Grains.newId()
        project.grains[id] = mask
        com.pixelpro.anim.engine.Grains.register(id, mask)
        brushGrain = id
        brushStyle = com.pixelpro.anim.model.BrushStyle.SCATTER
        notifyChanged()
        return id
    }

    /** Place l'axe de symétrie (fractions de la feuille), avec aimantation au centre. */
    fun setSymmetryAxis(fx: Float, fy: Float) {
        fun snap(v: Float) = v.coerceIn(0f, 1f).let { if (kotlin.math.abs(it - 0.5f) < 0.015f) 0.5f else it }
        symX = snap(fx); symY = snap(fy)
        notifyChanged()
    }

    private val undoStack = ArrayDeque<Project>()
    private val redoStack = ArrayDeque<Project>()
    private val listeners = mutableListOf<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners += l }
    fun clearListeners() = listeners.clear()
    fun notifyChanged() { for (l in listeners.toList()) l() }

    val layer: Layer? get() = project.layers.getOrNull(layerIndex)

    // ---------- Historique ----------

    fun checkpoint() {
        undoStack.addLast(project.deepCopy())
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
    }

    fun undo(): Boolean {
        val prev = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(project)
        project = prev
        clampSelection()
        clearSelection()
        notifyChanged()
        return true
    }

    fun redo(): Boolean {
        val next = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(project)
        project = next
        clampSelection()
        clearSelection()
        notifyChanged()
        return true
    }

    private fun clampSelection() {
        layerIndex = layerIndex.coerceIn(0, (project.layers.size - 1).coerceAtLeast(0))
        frame = frame.coerceIn(0, (project.frameCount - 1).coerceAtLeast(0))
    }

    fun setProject(p: Project) {
        project = p
        frame = 0
        layerIndex = (p.layers.size - 1).coerceAtLeast(0)
        undoStack.clear()
        redoStack.clear()
        clearSelection()
        notifyChanged()
    }

    // ---------- Navigation ----------

    fun setFrame(f: Int) {
        val nf = f.coerceIn(0, (project.frameCount - 1).coerceAtLeast(0))
        if (nf != frame) {
            frame = nf
            clearSelection()
            notifyChanged()
        }
    }

    fun selectLayer(i: Int) {
        if (i in project.layers.indices && i != layerIndex) {
            layerIndex = i
            clearSelection()
            notifyChanged()
        }
    }

    fun select(layer: Int, f: Int) {
        if (layer in project.layers.indices) layerIndex = layer
        frame = f.coerceIn(0, (project.frameCount - 1).coerceAtLeast(0))
        clearSelection()
        notifyChanged()
    }

    // ---------- Dessins / exposition ----------

    fun drawingForEdit(): Drawing? {
        val l = layer ?: return null
        if (l.type != LayerType.VECTOR || l.locked) return null
        project.drawingFor(l, frame)?.let { return it }
        val d = Drawing(l.nextDrawingName())
        l.drawings[frame] = d
        shareWithClones(l, d)
        return d
    }

    /** Un nouveau dessin d'un clone rejoint la bibliothèque commune (visible depuis la source). */
    private fun shareWithClones(l: Layer, d: Drawing) {
        val src = l.cloneSource ?: return
        if (src.pool().none { it === d }) src.reserve.add(d)
    }

    fun isLayerEditable(): Boolean {
        val l = layer ?: return false
        return l.type == LayerType.VECTOR && !l.locked
    }

    fun newDrawing(duplicate: Boolean): Boolean {
        val l = layer ?: return false
        if (l.type != LayerType.VECTOR || l.locked) return false
        checkpoint()
        var f = frame
        if (l.drawings.containsKey(f)) {
            f += 1
            if (l.drawings.containsKey(f)) shiftLayer(l, f, 1)
        }
        val src = l.drawingAt(f)
        val name = l.nextDrawingName()
        l.drawings[f] = if (duplicate && src != null) src.copy(name).also { it.mark = 0 } else Drawing(name)
        shareWithClones(l, l.drawings.getValue(f))
        if (f >= project.frameCount) project.frameCount = f + 1
        frame = f
        clearSelection()
        notifyChanged()
        return true
    }

    /** Ajoute une image à la fin (bande d'images, case « + ») avec un dessin vierge sur le calque actif. */
    fun appendFrame(): Boolean {
        val l = layer ?: return false
        if (l.type != LayerType.VECTOR || l.locked) return false
        checkpoint()
        val f = project.frameCount
        project.frameCount = f + 1
        l.drawings[f] = Drawing(l.nextDrawingName())
        frame = f
        clearSelection()
        notifyChanged()
        return true
    }

    /** Marque le dessin exposé sur l'image courante (clé, extrême, intervalle ou aucun). */
    fun setMark(mark: Int): Boolean {
        val l = layer ?: return false
        val d = l.drawingAt(frame) ?: return false
        if (l.locked) return false
        checkpoint()
        d.mark = mark
        notifyChanged()
        return true
    }

    fun deleteDrawingKey(): Boolean {
        val l = layer ?: return false
        if (!l.drawings.containsKey(frame) || l.locked) return false
        checkpoint()
        l.drawings.remove(frame)
        clearSelection()
        notifyChanged()
        return true
    }

    fun extendExposure(): Boolean {
        val l = layer ?: return false
        if (l.locked) return false
        checkpoint()
        shiftLayer(l, frame + 1, 1)
        notifyChanged()
        return true
    }

    fun reduceExposure(): Boolean {
        val l = layer ?: return false
        if (l.locked) return false
        checkpoint()
        l.drawings = shifted(l.drawings, frame + 1, -1)
        l.transforms = shifted(l.transforms, frame + 1, -1)
        notifyChanged()
        return true
    }

    private fun shiftLayer(l: Layer, from: Int, by: Int) {
        l.drawings = shifted(l.drawings, from, by)
        l.transforms = shifted(l.transforms, from, by)
        project.frameCount = maxOf(project.frameCount + by, project.lastUsedFrame() + 1, 1)
    }

    private fun <T> shifted(map: TreeMap<Int, T>, from: Int, by: Int): TreeMap<Int, T> {
        val out = TreeMap<Int, T>()
        for ((k, v) in map) if (k < from) out[k] = v
        for ((k, v) in map) if (k >= from) {
            val nk = k + by
            if (nk >= 0) out[nk] = v
        }
        return out
    }

    fun addFrames(n: Int) {
        checkpoint()
        project.frameCount = (project.frameCount + n).coerceAtLeast(1)
        notifyChanged()
    }

    // ---------- Substitution de dessins et lip-sync ----------

    /** Expose un dessin existant du calque (substitution) sur l'image courante. */
    fun exposeDrawing(d: Drawing) {
        val l = layer ?: return
        checkpoint()
        l.drawings[frame] = d
        clearSelection()
        notifyChanged()
    }

    fun renameCurrentDrawing(name: String): Boolean {
        val d = layer?.drawingAt(frame) ?: return false
        checkpoint()
        d.name = name.trim()
        notifyChanged()
        return true
    }

    private fun drawingNamed(l: Layer, name: String): Drawing =
        l.pool().firstOrNull { it.name.equals(name, ignoreCase = true) } ?: Drawing(name)

    /** Pose la bouche `p` sur l'image courante puis avance de `step` images. */
    fun lipSync(p: Phoneme, step: Int): Boolean {
        val l = layer ?: return false
        if (l.type != LayerType.VECTOR || l.locked) return false
        checkpoint()
        l.drawings[frame] = drawingNamed(l, p.letter)
        val next = frame + step
        if (next >= project.frameCount) project.frameCount = next + 1
        frame = next
        clearSelection()
        notifyChanged()
        return true
    }

    /**
     * Lip-sync automatique approximatif d'après le volume de la piste son :
     * silence → X, faible → B, moyen → C, fort → D, très fort → E. Maintien minimal de 2 images.
     */
    fun autoLipSync(): Int {
        val l = layer ?: return 0
        val a = project.audio ?: return 0
        if (l.type != LayerType.VECTOR || l.locked) return 0
        checkpoint()
        val start = max(0, a.offsetFrame)
        val end = minOf(project.frameCount - 1, a.offsetFrame + (a.durationMs * project.fps / 1000).toInt())
        if (end < start) return 0
        val levels = (start..end).map { a.levelAtFrame(it, project.fps) }
        val peak = levels.maxOrNull()?.takeIf { it > 0f } ?: return 0
        val keysToRemove = l.drawings.subMap(start, true, end, true).keys.toList()
        keysToRemove.forEach { l.drawings.remove(it) }
        var last: String? = null
        var held = 0
        var count = 0
        for ((i, lv) in levels.withIndex()) {
            val r = lv / peak
            val ph = when {
                r < 0.08f -> Phoneme.X
                r < 0.30f -> Phoneme.B
                r < 0.55f -> Phoneme.C
                r < 0.80f -> Phoneme.D
                else -> Phoneme.E
            }.letter
            if (ph != last && (held >= 2 || last == null)) {
                l.drawings[start + i] = drawingNamed(l, ph)
                last = ph; held = 0; count++
            }
            held++
        }
        // Retour au repos après la fin du son
        if (end + 1 < project.frameCount && !l.drawings.containsKey(end + 1)) l.drawings[end + 1] = drawingNamed(l, Phoneme.X.letter)
        notifyChanged()
        return count
    }

    // ---------- Opérations sur une plage d'images ----------

    private fun targets(all: Boolean): List<Layer> = if (all) project.layers.filter { !it.locked } else listOfNotNull(layer?.takeIf { !it.locked })

    private fun exposures(l: Layer, from: Int, to: Int): Array<Drawing?> = Array(to - from + 1) { l.drawingAt(from + it) }

    private fun writeExposures(l: Layer, from: Int, arr: Array<Drawing?>, after: Drawing?) {
        val end = from + arr.size - 1
        l.drawings.subMap(from, true, end, true).keys.toList().forEach { l.drawings.remove(it) }
        var prev: Drawing? = l.drawingAt(from - 1)
        for ((i, d) in arr.withIndex()) {
            val dd = d ?: if (prev != null) Drawing("") else null
            if (dd != null && dd !== prev) l.drawings[from + i] = dd
            prev = dd ?: prev
        }
        if (!l.drawings.containsKey(end + 1) && after !== l.drawingAt(end + 1) && after != null) l.drawings[end + 1] = after
    }

    /** Décale toutes les clés à partir de `from` de `by` images. */
    fun shiftFrom(from: Int, by: Int, all: Boolean) {
        checkpoint()
        for (l in targets(all)) {
            l.drawings = shifted(l.drawings, from, by)
            l.transforms = shifted(l.transforms, from, by)
        }
        project.frameCount = maxOf(1, project.frameCount + max(0, by), project.lastUsedFrame() + 1)
        notifyChanged()
    }

    fun reverseRange(from: Int, to: Int, all: Boolean) {
        if (to <= from) return
        checkpoint()
        for (l in targets(all)) {
            val after = l.drawingAt(to + 1)
            writeExposures(l, from, exposures(l, from, to).reversedArray(), after)
            val tk = l.transforms.subMap(from, true, to, true).toList()
            tk.forEach { l.transforms.remove(it.first) }
            tk.forEach { (k, v) -> l.transforms[from + to - k] = v }
        }
        notifyChanged()
    }

    /** Vitesse : facteur > 1 ralentit (plage plus longue), < 1 accélère. */
    fun scaleRange(from: Int, to: Int, factor: Float, all: Boolean) {
        if (to < from || factor <= 0f) return
        checkpoint()
        val len = to - from + 1
        val newLen = max(1, (len * factor).roundToInt())
        val delta = newLen - len
        for (l in targets(all)) {
            val old = exposures(l, from, to)
            val after = l.drawingAt(to + 1)
            l.drawings = shifted(l.drawings, to + 1, delta)
            val arr = Array(newLen) { j -> old[floor(j / factor).toInt().coerceIn(0, len - 1)] }
            writeExposures(l, from, arr, after)
            val tk = l.transforms.subMap(from, true, to, true).toList()
            l.transforms = shifted(l.transforms, to + 1, delta)
            tk.forEach { l.transforms.remove(it.first) }
            tk.forEach { (k, v) -> l.transforms[from + ((k - from) * factor).roundToInt()] = v }
        }
        project.frameCount = maxOf(1, project.frameCount + delta, project.lastUsedFrame() + 1)
        notifyChanged()
    }

    /** Répète la plage `times` fois juste après elle (cycles de marche, boucles). */
    fun repeatRange(from: Int, to: Int, times: Int, all: Boolean) {
        if (to < from || times < 1) return
        checkpoint()
        val len = to - from + 1
        val delta = len * times
        for (l in targets(all)) {
            val old = exposures(l, from, to)
            val after = l.drawingAt(to + 1)
            l.drawings = shifted(l.drawings, to + 1, delta)
            val arr = Array(len * (times + 1)) { old[it % len] }
            writeExposures(l, from, arr, after)
            val tk = l.transforms.subMap(from, true, to, true).toList()
            l.transforms = shifted(l.transforms, to + 1, delta)
            for (n in 1..times) tk.forEach { (k, v) -> l.transforms[k + n * len] = v }
        }
        project.frameCount = maxOf(1, project.frameCount + delta, project.lastUsedFrame() + 1)
        notifyChanged()
    }

    // ---------- Repères ----------

    fun setMarker(label: String?) {
        checkpoint()
        if (label.isNullOrBlank()) project.markers.remove(frame) else project.markers[frame] = label.trim()
        notifyChanged()
    }

    // ---------- Couleurs ----------

    fun replaceColor(old: Int, new: Int): Int {
        checkpoint()
        var n = 0
        for (l in project.layers) for (d in l.pool()) {
            for (i in d.strokes.indices) {
                val s = d.strokes[i]
                if (s.color == old || s.fillColor == old || s.fillColor2 == old) {
                    d.strokes[i] = s.copy(
                        color = if (s.color == old) new else s.color,
                        fillColor = if (s.fillColor == old) new else s.fillColor,
                        fillColor2 = if (s.fillColor2 == old) new else s.fillColor2,
                    )
                    n++
                }
            }
        }
        val idx = project.palette.indexOf(old)
        if (idx >= 0) project.palette[idx] = new
        notifyChanged()
        return n
    }

    // ---------- Sélection de traits ----------

    val selection = sortedSetOf<Int>()
    private var selDrawing: Drawing? = null
    var clipboard: List<Stroke> = emptyList()
        private set

    private fun currentDrawing(): Drawing? = layer?.takeIf { it.type == LayerType.VECTOR }?.drawingAt(frame)

    fun hasSelection(): Boolean = selection.isNotEmpty() && selDrawing != null && selDrawing === currentDrawing()

    fun selectedStrokes(): List<Stroke> {
        val d = currentDrawing() ?: return emptyList()
        if (!hasSelection()) return emptyList()
        return selection.filter { it in d.strokes.indices }.map { d.strokes[it] }
    }

    fun setSelection(indices: Collection<Int>) {
        envelope = null; envelopeBase = emptyList()
        selection.clear()
        selection.addAll(indices)
        selDrawing = currentDrawing()
        notifyChanged()
    }

    fun clearSelection() {
        envelope = null; envelopeBase = emptyList()
        selection.clear()
        selDrawing = null
    }

    fun selectAll() {
        val d = currentDrawing() ?: return
        setSelection(d.strokes.indices.toList())
    }

    fun selectionBounds(): RectF? {
        val s = selectedStrokes()
        if (s.isEmpty()) return null
        val r = RectF(s[0].bounds())
        s.forEach { r.union(it.bounds()) }
        return r
    }

    /** Applique une matrice aux traits sélectionnés (appeler checkpoint() avant le geste). */
    fun transformSelection(m: Matrix, notify: Boolean = true) {
        val d = currentDrawing() ?: return
        if (!hasSelection()) return
        for (i in selection) if (i in d.strokes.indices) d.strokes[i] = d.strokes[i].transformed(m)
        if (notify) notifyChanged()
    }

    // ---------- Enveloppe de déformation (sur la sélection) ----------

    /** Enveloppe 3 × 3 active sur la sélection, ou null. */
    var envelope: com.pixelpro.anim.engine.Envelope? = null
        private set
    private var envelopeBase: List<Stroke> = emptyList()

    fun beginEnvelope(): Boolean {
        val b = selectionBounds() ?: return false
        envelope = com.pixelpro.anim.engine.Envelope(b)
        envelopeBase = selectedStrokes()
        notifyChanged()
        return true
    }

    fun endEnvelope() {
        envelope = null; envelopeBase = emptyList()
        notifyChanged()
    }

    /** Déplace le point de contrôle i (0..8) ; appeler checkpoint() au début du geste. */
    fun moveEnvelopePoint(i: Int, x: Float, y: Float) {
        val e = envelope ?: return
        if (i !in 0..8 || !hasSelection()) return
        e.points[2 * i] = x; e.points[2 * i + 1] = y
        replaceSelectedStrokes(envelopeBase.map { e.apply(it) })
    }

    /** Remet l'enveloppe au repos (traits d'origine). */
    fun resetEnvelope() {
        val e = envelope ?: return
        checkpoint()
        e.reset()
        replaceSelectedStrokes(envelopeBase)
    }

    fun replaceSelectedStrokes(strokes: List<Stroke>) {
        val d = currentDrawing() ?: return
        selection.forEachIndexed { k, i -> if (i in d.strokes.indices && k < strokes.size) d.strokes[i] = strokes[k] }
        notifyChanged()
    }

    fun deleteSelection(): Boolean {
        val d = currentDrawing() ?: return false
        if (!hasSelection()) return false
        checkpoint()
        selection.sortedDescending().forEach { if (it in d.strokes.indices) d.strokes.removeAt(it) }
        clearSelection()
        notifyChanged()
        return true
    }

    fun copySelection(): Int {
        clipboard = selectedStrokes()
        return clipboard.size
    }

    fun cutSelection(): Int {
        val n = copySelection()
        if (n > 0) deleteSelection()
        return n
    }

    fun paste(offset: Float = 0f): Boolean {
        if (clipboard.isEmpty()) return false
        checkpoint()
        val d = drawingForEdit() ?: return false
        val start = d.strokes.size
        val m = Matrix().apply { setTranslate(offset, offset) }
        clipboard.forEach { d.strokes.add(if (offset != 0f) it.transformed(m) else it) }
        selection.clear()
        selection.addAll(start until d.strokes.size)
        selDrawing = d
        notifyChanged()
        return true
    }

    fun duplicateSelection(): Boolean {
        if (copySelection() == 0) return false
        return paste(24f)
    }

    /** Ordre d'empilement : premier plan (true) ou arrière-plan (false). */
    fun orderSelection(front: Boolean) {
        val d = currentDrawing() ?: return
        if (!hasSelection()) return
        checkpoint()
        val sel = selectedStrokes()
        selection.sortedDescending().forEach { d.strokes.removeAt(it) }
        if (front) {
            val start = d.strokes.size
            d.strokes.addAll(sel)
            setSelection((start until d.strokes.size).toList())
        } else {
            d.strokes.addAll(0, sel)
            setSelection(sel.indices.toList())
        }
    }

    fun styleSelection(color: Int? = null, fill: Int? = null, removeFill: Boolean = false, width: Float? = null, style: BrushStyle? = null) {
        if (!hasSelection()) return
        checkpoint()
        replaceSelectedStrokes(selectedStrokes().map { s ->
            s.copy(
                color = color ?: s.color,
                fillColor = if (removeFill) null else fill ?: s.fillColor,
                width = if (width != null && s.kind != com.pixelpro.anim.model.ShapeKind.TEXT) width else s.width,
                style = style ?: s.style,
            )
        })
    }

    // ---------- Transformations (clés interpolées) ----------

    fun setTransformKey(): Boolean {
        val l = layer ?: return false
        if (l.locked) return false
        checkpoint()
        l.transforms[frame] = l.transformAt(frame)
        notifyChanged()
        return true
    }

    fun setTransformValue(t: Transform) {
        val l = layer ?: return
        checkpoint()
        l.transforms[frame] = l.clampRotation(t)
        notifyChanged()
    }

    fun deleteTransformKey(): Boolean {
        val l = layer ?: return false
        if (!l.transforms.containsKey(frame) || l.locked) return false
        checkpoint()
        l.transforms.remove(frame)
        notifyChanged()
        return true
    }

    fun resetTransforms(i: Int) {
        val l = project.layers.getOrNull(i) ?: return
        checkpoint()
        l.transforms.clear()
        notifyChanged()
    }

    // ---------- Os de déformation ----------

    fun addBone(b: com.pixelpro.anim.model.Bone): Boolean {
        val l = layer ?: return false
        if ((l.type != LayerType.VECTOR && l.type != LayerType.IMAGE) || l.locked) return false
        checkpoint()
        l.bones.add(b)
        l.boneKeys.replaceAll { _, v -> FloatArray(l.bones.size) { v.getOrElse(it) { 0f } } }
        notifyChanged()
        return true
    }

    fun clearBones(): Boolean {
        val l = layer ?: return false
        if (l.bones.isEmpty()) return false
        checkpoint()
        l.bones.clear()
        l.boneKeys.clear()
        notifyChanged()
        return true
    }

    fun deleteBoneKey(): Boolean {
        val l = layer ?: return false
        if (!l.boneKeys.containsKey(frame)) return false
        checkpoint()
        l.boneKeys.remove(frame)
        notifyChanged()
        return true
    }

    fun setBoneKey(): Boolean {
        val l = layer ?: return false
        if (l.bones.isEmpty()) return false
        checkpoint()
        l.boneKeys[frame] = l.boneAnglesAt(frame)
        notifyChanged()
        return true
    }

    // ---------- Chemins de mouvement, points, tampon ----------

    /** Utilise le premier trait sélectionné comme chemin de mouvement (en coordonnées de scène). */
    fun motionPathFromSelection(): Boolean {
        val l = layer ?: return false
        val st = selectedStrokes().firstOrNull() ?: return false
        val pts = when (st.kind) {
            com.pixelpro.anim.model.ShapeKind.RECT, com.pixelpro.anim.model.ShapeKind.ELLIPSE -> st.outline().copyOf()
            com.pixelpro.anim.model.ShapeKind.TEXT, com.pixelpro.anim.model.ShapeKind.REGION -> return false
            else -> st.points.copyOf()
        }
        if (pts.size < 4) return false
        project.layerMatrix(l, frame, Matrix()).mapPoints(pts)
        motionPath = pts
        return true
    }

    /** Pose une clé par image pour que le pivot du calque suive le chemin entre `from` et `to`. */
    fun followPath(from: Int, to: Int, orient: Boolean): Boolean {
        val l = layer ?: return false
        val path = motionPath ?: return false
        if (to <= from || l.locked) return false
        checkpoint()
        val n = to - from + 1
        val pts = com.pixelpro.anim.engine.Morph.resample(path, n)
        val px = l.pivotX ?: (project.width / 2f)
        val py = l.pivotY ?: (project.height / 2f)
        val base = (from..to).map { l.transformAt(it) }
        for (i in 0 until n) {
            val x = pts[2 * i]; val y = pts[2 * i + 1]
            val j0 = maxOf(0, i - 1); val j1 = minOf(n - 1, i + 1)
            val ang = Math.toDegrees(kotlin.math.atan2((pts[2 * j1 + 1] - pts[2 * j0 + 1]).toDouble(), (pts[2 * j1] - pts[2 * j0]).toDouble())).toFloat()
            l.transforms[from + i] = base[i].copy(tx = x - px, ty = y - py, rotation = if (orient) ang else base[i].rotation, interp = com.pixelpro.anim.model.Interp.LINEAR)
        }
        if (to >= project.frameCount) project.frameCount = to + 1
        notifyChanged()
        return true
    }

    /** Déplace un point d'un trait (édition point par point). Les formes deviennent des polylignes. */
    fun movePoint(strokeIndex: Int, pointIndex: Int, x: Float, y: Float, notify: Boolean = true) {
        val d = currentDrawing() ?: return
        val s = d.strokes.getOrNull(strokeIndex) ?: return
        val base = editablePoints(s) ?: return
        if (pointIndex !in 0 until base.size / 2) return
        val pts = base.copyOf()
        pts[2 * pointIndex] = x
        pts[2 * pointIndex + 1] = y
        val kind = if (s.kind == com.pixelpro.anim.model.ShapeKind.RECT || s.kind == com.pixelpro.anim.model.ShapeKind.ELLIPSE) com.pixelpro.anim.model.ShapeKind.POLYLINE else s.kind
        // Polyligne fermée : le dernier point suit le premier
        if (kind == com.pixelpro.anim.model.ShapeKind.POLYLINE && pts.size >= 6 && base[0] == base[base.size - 2] && base[1] == base[base.size - 1]) {
            if (pointIndex == 0) { pts[pts.size - 2] = x; pts[pts.size - 1] = y }
            if (pointIndex == pts.size / 2 - 1) { pts[0] = x; pts[1] = y }
        }
        d.strokes[strokeIndex] = s.copy(kind = kind, points = pts, pressures = if (pts.size == s.points.size) s.pressures else null)
        if (notify) notifyChanged()
    }

    /** Points modifiables d'un élément (null si non éditable). */
    fun editablePoints(s: Stroke): FloatArray? = when (s.kind) {
        com.pixelpro.anim.model.ShapeKind.TEXT, com.pixelpro.anim.model.ShapeKind.REGION -> null
        com.pixelpro.anim.model.ShapeKind.RECT -> s.outline()
        com.pixelpro.anim.model.ShapeKind.ELLIPSE -> s.outline()
        else -> if (s.pointCount in 1..600) s.points else null
    }

    /** Tampon : colle le presse-papiers centré sur (x, y) en coordonnées locales. */
    /**
     * Outil Couper : retire le morceau du trait touché jusqu'aux croisements voisins.
     * @param saveUndo poser un point d'annulation avant la coupe (premier contact du geste).
     */
    fun cutAt(lx: Float, ly: Float, r: Float, saveUndo: Boolean = true): Boolean {
        val l = layer ?: return false
        if (l.type != LayerType.VECTOR || l.locked) return false
        val d = l.drawingAt(frame) ?: return false
        val list = d.strokes
        for (i in list.indices.reversed()) {
            val res = com.pixelpro.anim.engine.Cutter.cut(list[i], list, lx, ly, r) ?: continue
            if (saveUndo) checkpoint()
            val dd = l.drawingAt(frame) ?: return false
            dd.strokes.removeAt(i)
            dd.strokes.addAll(i, res)
            clearSelection()
            notifyChanged()
            return true
        }
        return false
    }

    fun stamp(x: Float, y: Float): Boolean {
        if (clipboard.isEmpty()) return false
        val b = RectF(clipboard[0].bounds())
        clipboard.forEach { b.union(it.bounds()) }
        checkpoint()
        val d = drawingForEdit() ?: return false
        val m = Matrix().apply { setTranslate(x - b.centerX(), y - b.centerY()) }
        clipboard.forEach { d.strokes.add(it.transformed(m)) }
        notifyChanged()
        return true
    }

    fun setBoneAngles(angles: FloatArray) {
        val l = layer ?: return
        l.boneKeys[frame] = l.clampAngles(angles)
        notifyChanged()
    }

    // ---------- Intervalles automatiques (morphing) ----------

    /** Crée les dessins intermédiaires entre le dessin exposé à `from` et celui à `to`. */
    fun morphBetween(from: Int, to: Int): Int {
        val l = layer ?: return 0
        if (l.type != LayerType.VECTOR || l.locked || to - from < 2) return 0
        val a = l.drawingAt(from) ?: return 0
        val b = l.drawingAt(to) ?: return 0
        if (a === b) return 0
        checkpoint()
        if (!l.drawings.containsKey(to)) l.drawings[to] = b
        if (!l.drawings.containsKey(from)) l.drawings[from] = a
        var n = 0
        for (f in from + 1 until to) {
            val t = (f - from).toFloat() / (to - from)
            l.drawings[f] = com.pixelpro.anim.engine.Morph.between(a, b, t, "${a.name}>${b.name} ${f - from}")
            n++
        }
        notifyChanged()
        return n
    }

    // ---------- Poses (bibliothèque de poses entre rigs compatibles) ----------

    /** Pose courante : transformations, angles des os et dessin exposé de chaque calque. */
    fun capturePose(): PoseData {
        val ls = project.layers.filter { it.type != LayerType.CAMERA }
        return PoseData(
            ls.associate { it.name to it.transformAt(frame) },
            ls.filter { it.bones.isNotEmpty() }.associate { it.name to it.boneAnglesAt(frame) },
            ls.mapNotNull { l -> l.drawingAt(frame)?.name?.takeIf { it.isNotEmpty() }?.let { l.name to it } }.toMap(),
        )
    }

    fun applyPose(pose: PoseData): Int {
        checkpoint()
        val n = putPose(pose)
        notifyChanged()
        return n
    }

    /** Pose une clé par calque concerné sur l'image courante (sans point d'annulation). */
    private fun putPose(pose: PoseData): Int {
        var n = 0
        for (l in project.layers) {
            var hit = false
            pose.transforms[l.name]?.let { l.transforms[frame] = l.clampRotation(it); hit = true }
            pose.bones[l.name]?.let { a ->
                if (l.bones.isNotEmpty()) { l.boneKeys[frame] = l.clampAngles(FloatArray(l.bones.size) { a.getOrElse(it) { 0f } }); hit = true }
            }
            pose.drawings[l.name]?.let { name ->
                if (l.type == LayerType.VECTOR && l.drawingAt(frame)?.name != name) {
                    l.pool().firstOrNull { it.name == name }?.let { l.drawings[frame] = it; hit = true }
                }
            }
            if (hit) n++
        }
        return n
    }

    /**
     * Mélange de poses (équivalent d'un « master controller ») : `value` va de 0 (première pose) à n - 1
     * (dernière) ; transformations et os sont interpolés, le dessin suit la pose la plus proche.
     * Appelé en continu par le curseur : le point d'annulation est posé par l'appelant (beginPoseBlend).
     */
    fun blendPoses(poses: List<PoseData>, value: Float): Int {
        if (poses.isEmpty()) return 0
        val v = value.coerceIn(0f, (poses.size - 1).toFloat())
        val i = kotlin.math.floor(v).toInt().coerceAtMost(poses.size - 2).coerceAtLeast(0)
        val n = if (poses.size == 1) putPose(poses[0]) else putPose(PoseData.lerp(poses[i], poses[i + 1], v - i))
        notifyChanged()
        return n
    }

    fun beginPoseBlend() = checkpoint()

    // ---------- Curseurs de poses enregistrés dans le projet ----------

    fun addPoseSlider(name: String, names: List<String>, poses: List<PoseData>, value: Float = 0f): Int {
        checkpoint()
        project.poseSliders.add(com.pixelpro.anim.model.PoseSlider(name, names, poses, value))
        notifyChanged()
        return project.poseSliders.size - 1
    }

    fun removePoseSlider(i: Int): Boolean {
        if (i !in project.poseSliders.indices) return false
        checkpoint()
        project.poseSliders.removeAt(i)
        notifyChanged()
        return true
    }

    /** Mémorise la position du curseur (sans point d'annulation : déjà posé à l'ouverture). */
    fun rememberSliderValue(i: Int, value: Float) {
        project.poseSliders.getOrNull(i)?.let { project.poseSliders[i] = it.copy(value = value) }
    }

    // ---------- Effets animés ----------

    /** Pose une clé d'effets sur l'image courante (la première clé reprend les effets fixes). */
    fun setEffectKey(): Boolean {
        val l = layer ?: return false
        if (l.type == LayerType.CAMERA) return false
        checkpoint()
        l.effectKeys[frame] = l.effectsAt(frame)
        notifyChanged()
        return true
    }

    fun deleteEffectKey(): Boolean {
        val l = layer ?: return false
        if (!l.effectKeys.containsKey(frame)) return false
        checkpoint()
        val last = l.effectKeys.remove(frame)
        if (l.effectKeys.isEmpty() && last != null) l.effects = last
        notifyChanged()
        return true
    }

    /** Modifie les effets du calque : la clé de l'image courante s'il y a des clés, sinon les effets fixes. */
    fun editEffects(l: Layer, block: (com.pixelpro.anim.model.LayerEffects) -> com.pixelpro.anim.model.LayerEffects) {
        if (l.effectKeys.isEmpty()) l.effects = block(l.effects)
        else l.effectKeys[frame] = block(l.effectsAt(frame))
        notifyChanged()
    }

    // ---------- Calques ----------

    fun addLayer() {
        checkpoint()
        val l = Layer(nextLayerName())
        l.drawings[0] = Drawing("1")
        insertAboveCurrent(l)
        notifyChanged()
    }

    private fun insertAboveCurrent(l: Layer) {
        val at = (layerIndex + 1).coerceIn(0, project.layers.size)
        project.layers.add(at, l)
        layerIndex = at
        clearSelection()
    }

    private fun nextLayerName(base: String = "Calque"): String {
        var n = project.layers.count { it.name.startsWith(base) } + 1
        while (project.layers.any { it.name == "$base $n" }) n++
        return "$base $n"
    }

    fun addImageLayer(bmp: Bitmap, data: String, name: String) {
        checkpoint()
        val l = Layer(name, LayerType.IMAGE)
        l.image = bmp
        l.imageData = data
        l.opacity = 0.6f
        project.layers.add(0, l)
        layerIndex += 1
        notifyChanged()
    }

    /**
     * Papier calque : l'image est posée tout en bas, estompée, verrouillée et marquée « guide »
     * (visible dans l'éditeur, jamais exportée). Un calque d'encrage vide est créé tout en haut
     * et sélectionné, avec le pinceau : on dessine directement par-dessus le modèle.
     */
    fun addTracingImage(bmp: Bitmap, data: String, opacity: Float = 0.35f): Layer {
        checkpoint()
        val img = Layer("Modèle à calquer", LayerType.IMAGE)
        img.image = bmp
        img.imageData = data
        img.opacity = opacity.coerceIn(0.05f, 1f)
        img.locked = true
        img.guide = true
        project.layers.add(0, img)
        val ink = Layer(nextLayerName("Encrage"))
        ink.drawings[0] = Drawing("1")
        project.layers.add(ink)
        layerIndex = project.layers.size - 1
        clearSelection()
        tool = Tool.BRUSH
        notifyChanged()
        return ink
    }

    /**
     * Calque automatique d'une nouvelle image : l'image devient papier calque (estompée, verrouillée, non exportée,
     * masquée si `keepModel` est faux) et le dessin vectoriel obtenu va sur un calque « Calque auto » en haut.
     */
    fun addAutoTraced(bmp: Bitmap, data: String, strokes: List<Stroke>, keepModel: Boolean): Layer {
        checkpoint()
        val img = Layer("Modèle à calquer", LayerType.IMAGE)
        img.image = bmp
        img.imageData = data
        img.opacity = 0.35f
        img.locked = true
        img.guide = true
        img.visible = keepModel
        project.layers.add(0, img)
        val l = Layer(nextLayerName("Calque auto"))
        l.drawings[0] = Drawing("1", strokes.toMutableList())
        project.layers.add(l)
        layerIndex = project.layers.size - 1
        clearSelection()
        notifyChanged()
        return l
    }

    // ---------- Gomme couleur ----------

    private fun hex(c: Int) = String.format("#%06X", c and 0xFFFFFF)

    /**
     * Gomme couleur au point (lx, ly) en coordonnées du calque courant : prend la couleur touchée
     * et l'efface (toute l'image ou zone touchée). @return message pour l'utilisateur.
     */
    fun eraseColorAt(lx: Float, ly: Float, r: Float): String {
        val l = layer ?: return "Choisissez un calque"
        if (l.locked) return "Calque verrouillé 🔒 (appui long sur son nom pour le déverrouiller)"
        if (!l.visible) return "Calque masqué : réaffichez-le"
        when (l.type) {
            LayerType.IMAGE -> {
                val bmp = l.image ?: return "Ce calque n'a pas d'image"
                val rect = com.pixelpro.anim.engine.Renderer().layerImageRect(l, bmp, project, RectF())
                val x = ((lx - rect.left) / rect.width() * bmp.width).toInt()
                val y = ((ly - rect.top) / rect.height() * bmp.height).toInt()
                val c = com.pixelpro.anim.engine.ColorEraser.colorAt(bmp, x, y) ?: return "Touchez une partie colorée de l'image"
                return eraseImageColor(l, c, x, y)
            }
            LayerType.VECTOR -> {
                val d = project.drawingFor(l, frame) ?: return "Rien à effacer sur cette image"
                val c = com.pixelpro.anim.engine.ColorEraser.colorAt(d.strokes, lx, ly, r) ?: return "Touchez un trait ou une zone colorée"
                val only = if (colorEverywhere) null else com.pixelpro.anim.engine.ColorEraser.strokeAt(d.strokes, lx, ly, r)
                return eraseVectorColor(l, c, only)
            }
            else -> return "La gomme couleur agit sur un calque image ou un calque de dessin"
        }
    }

    /** Efface la couleur active (celle du pinceau) dans tout le calque courant. */
    fun eraseActiveColor(): String {
        val l = layer ?: return "Choisissez un calque"
        if (l.locked) return "Calque verrouillé 🔒"
        val c = color or (0xFF shl 24)
        return when (l.type) {
            LayerType.IMAGE -> eraseImageColor(l, c, -1, -1, everywhere = true)
            LayerType.VECTOR -> eraseVectorColor(l, c, null)
            else -> "La gomme couleur agit sur un calque image ou un calque de dessin"
        }
    }

    private fun eraseImageColor(l: Layer, c: Int, x: Int, y: Int, everywhere: Boolean = colorEverywhere): String {
        val bmp = l.image ?: return "Ce calque n'a pas d'image"
        val res = com.pixelpro.anim.engine.ColorEraser.eraseBitmap(bmp, c, colorTolerance, !everywhere, x, y)
            ?: return "Aucun pixel de la couleur ${hex(c)} (augmentez la tolérance)"
        checkpoint()
        l.image = res.bitmap
        l.imageData = com.pixelpro.anim.model.ProjectIO.encodeBitmap(res.bitmap)
        notifyChanged()
        return "Couleur ${hex(c)} effacée : ${res.erased} pixels" + if (everywhere) " dans toute l'image" else " dans la zone touchée"
    }

    private fun eraseVectorColor(l: Layer, c: Int, only: Stroke?): String {
        val d = project.drawingFor(l, frame) ?: return "Rien à effacer sur cette image"
        val res = com.pixelpro.anim.engine.ColorEraser.eraseVector(d.strokes, c, colorTolerance, only)
        if (res.changed == 0) return "Aucun élément de la couleur ${hex(c)} (augmentez la tolérance)"
        checkpoint()
        d.strokes.clear(); d.strokes.addAll(res.strokes)
        clearSelection()
        notifyChanged()
        return "Couleur ${hex(c)} effacée sur ${res.changed} élément(s)"
    }

    // ---------- Rig automatique (personnage animable depuis une image) ----------

    /**
     * Ajoute un personnage riggé automatiquement : l'image d'origine en papier calque (guide, jamais exportée),
     * puis la racine et ses membres au-dessus des calques existants. Passe en mode « Poser ».
     */
    fun addRig(res: com.pixelpro.anim.engine.AutoRig.Result, bmp: Bitmap, data: String?, keepModel: Boolean): Layer {
        checkpoint()
        if (data != null) {
            val img = Layer("Modèle du personnage", LayerType.IMAGE)
            img.image = bmp
            img.imageData = data
            img.imageRect = RectF(res.imageRect)
            img.opacity = 0.35f
            img.locked = true
            img.guide = true
            img.visible = keepModel
            project.layers.add(0, img)
        }
        project.layers.addAll(res.layers)
        layerIndex = project.layers.indexOf(res.root)
        clearSelection()
        tool = Tool.TRANSFORM
        pivotMode = false
        poseMode = true
        notifyChanged()
        return res.root
    }

    /** Racine de personnage du calque (lui-même ou un ancêtre), ou null. */
    fun characterRootOf(l: Layer?): Layer? {
        var c = l; var guard = 0
        while (c != null && guard++ < 64) { if (c.characterRoot) return c; c = project.layerById(c.parentId) }
        return null
    }

    /** Personnages animables du projet (racines), le personnage du calque courant en premier. */
    fun characterRoots(): List<Layer> {
        val all = project.layers.filter { it.characterRoot }
        val cur = characterRootOf(layer) ?: return all
        return listOf(cur) + all.filter { it !== cur }
    }

    /** Applique des animations prêtes (en même temps) à partir de l'image courante. @return dernière image. */
    fun applyRigAnimations(root: Layer?, anims: List<com.pixelpro.anim.engine.RigAnimations.Anim>): Int {
        checkpoint()
        val members = com.pixelpro.anim.engine.RigAnimations.members(project, root)
        var end = frame
        for (a in anims) end = maxOf(end, com.pixelpro.anim.engine.RigAnimations.apply(project, members, a, frame))
        notifyChanged()
        return end
    }

    /** Remet un personnage au repos (supprime ses clés et expositions animées). */
    fun resetRig(root: Layer?) {
        checkpoint()
        com.pixelpro.anim.engine.RigAnimations.reset(com.pixelpro.anim.engine.RigAnimations.members(project, root))
        notifyChanged()
    }

    /** Fait pivoter un membre (mode Poser) : clé à l'image courante, limitée par l'anatomie. */
    fun poseRotate(l: Layer, rotation: Float, notify: Boolean = true) {
        if (l.locked) return
        val t = l.transformAt(frame)
        l.transforms[frame] = l.clampRotation(t.copy(rotation = rotation))
        if (frame >= project.frameCount) project.frameCount = frame + 1
        if (notify) notifyChanged()
    }

    /** Calque automatique d'un calque image existant : dessin vectoriel juste au-dessus (mêmes transformations), image en papier calque. */
    fun autoTraceLayer(src: Layer, strokes: List<Stroke>, keepModel: Boolean): Layer {
        checkpoint()
        val l = Layer(nextLayerName("Calque auto"))
        l.drawings[0] = Drawing("1", strokes.toMutableList())
        l.transforms = TreeMap(src.transforms)
        l.parentId = src.parentId
        l.pivotX = src.pivotX; l.pivotY = src.pivotY
        val at = (project.layers.indexOf(src) + 1).coerceIn(0, project.layers.size)
        project.layers.add(at, l)
        src.guide = true
        src.locked = true
        src.opacity = minOf(src.opacity, 0.35f)
        src.visible = keepModel
        layerIndex = at
        clearSelection()
        notifyChanged()
        return l
    }

    /** Active ou retire le statut « guide » (papier calque non exporté) d'un calque. */
    fun setGuide(l: Layer, on: Boolean) {
        if (l.guide == on) return
        checkpoint()
        l.guide = on
        notifyChanged()
    }

    /** Ajoute la caméra si besoin et la sélectionne. Renvoie vrai si elle vient d'être créée. */
    fun ensureCamera(): Boolean {
        val existing = project.layers.indexOfFirst { it.type == LayerType.CAMERA }
        if (existing >= 0) { selectLayer(existing); return false }
        checkpoint()
        project.layers.add(Layer("Caméra", LayerType.CAMERA))
        layerIndex = project.layers.size - 1
        clearSelection()
        tool = Tool.TRANSFORM
        notifyChanged()
        return true
    }

    fun addParticles(preset: ParticlePreset) {
        checkpoint()
        val l = Layer(nextLayerName(preset.label), LayerType.PARTICLES)
        l.particles = ParticleSettings.of(preset)
        insertAboveCurrent(l)
        notifyChanged()
    }

    fun addVectorLayer(name: String, d: Drawing) {
        checkpoint()
        val l = Layer(name)
        l.drawings[frame.coerceAtLeast(0)] = d
        insertAboveCurrent(l)
        notifyChanged()
    }

    /** Insère des calques venant de la bibliothèque (identifiants et parentés renouvelés). */
    fun insertLayers(src: List<Layer>) {
        if (src.isEmpty()) return
        checkpoint()
        val ids = HashMap<String, String>()
        val copies = src.map { s -> s.deepCopy(keepId = false).also { ids[s.id] = it.id } }
        copies.forEachIndexed { i, c -> c.parentId = src[i].parentId?.let { ids[it] } }
        var at = (layerIndex + 1).coerceIn(0, project.layers.size)
        for (c in copies) project.layers.add(at++, c)
        layerIndex = at - 1
        project.frameCount = maxOf(project.frameCount, project.lastUsedFrame() + 1)
        clearSelection()
        notifyChanged()
    }

    /** Calque et tous ses descendants (pour enregistrer un rig complet). */
    fun withDescendants(l: Layer): List<Layer> =
        project.layers.filter { it === l || (it !== l && project.isDescendant(it, l)) }

    fun setParent(i: Int, parent: Layer?): Boolean {
        val l = project.layers.getOrNull(i) ?: return false
        if (parent != null && project.isDescendant(parent, l)) return false
        checkpoint()
        l.parentId = parent?.id
        notifyChanged()
        return true
    }

    fun updateLayer(i: Int, block: (Layer) -> Unit) {
        val l = project.layers.getOrNull(i) ?: return
        block(l)
        notifyChanged()
    }

    fun deleteLayer(i: Int): Boolean {
        if (project.layers.count { it.type != LayerType.CAMERA } <= 1 && project.layers.getOrNull(i)?.type != LayerType.CAMERA) return false
        if (i !in project.layers.indices) return false
        checkpoint()
        val removed = project.layers.removeAt(i)
        project.layers.forEach {
            if (it.parentId == removed.id) it.parentId = removed.parentId
            if (it.patchOnto == removed.id) it.patchOnto = null
            if (it.syncWith == removed.id) it.syncWith = null
        }
        // Les clones d'un calque supprimé gardent leurs dessins et deviennent indépendants
        for (l in project.layers) if (l.cloneSource === removed) {
            removed.pool().forEach { d -> if (l.pool().none { it === d }) l.reserve.add(d) }
        }
        project.relinkClones()
        clampSelection()
        clearSelection()
        notifyChanged()
        return true
    }

    fun duplicateLayer(i: Int) {
        val src = project.layers.getOrNull(i) ?: return
        if (src.type == LayerType.CAMERA) return
        checkpoint()
        val map = java.util.IdentityHashMap<Drawing, Drawing>()
        val c = src.deepCopy(keepId = false, map = map)
        src.cloneSource?.let { cs -> cs.pool().forEach { d -> if (!map.containsKey(d)) c.reserve.add(d.copy()) } }
        c.cloneOf = null; c.cloneSource = null
        c.name = src.name + " copie"
        project.layers.add(i + 1, c)
        layerIndex = i + 1
        notifyChanged()
    }

    // ---------- Rigging : clones, synchronisation, raccords, déformeurs ----------

    /**
     * Clone le calque : même bibliothèque de dessins (un dessin modifié ou ajouté vaut pour les deux),
     * minutage et transformations indépendants. Idéal pour les mains gauche et droite.
     */
    fun cloneLayer(i: Int): Boolean {
        val l0 = project.layers.getOrNull(i) ?: return false
        if (l0.type != LayerType.VECTOR) return false
        val src = l0.cloneSource ?: l0
        checkpoint()
        val c = Layer(l0.name + " (clone)", LayerType.VECTOR)
        c.drawings = java.util.TreeMap(l0.drawings)
        c.transforms = java.util.TreeMap(l0.transforms)
        c.parentId = l0.parentId; c.pivotX = l0.pivotX; c.pivotY = l0.pivotY; c.opacity = l0.opacity; c.depth = l0.depth
        c.cloneOf = src.id
        project.layers.add(i + 1, c)
        project.relinkClones()
        layerIndex = i + 1
        notifyChanged()
        return true
    }

    /** Détache un clone : il garde une copie de la bibliothèque et devient indépendant. */
    fun detachClone(l: Layer): Boolean {
        val src = l.cloneSource ?: return false
        checkpoint()
        val l2 = project.layerById(l.id) ?: return false
        val src2 = project.layerById(src.id) ?: return false
        val map = java.util.IdentityHashMap<Drawing, Drawing>()
        for (k in l2.drawings.keys.toList()) l2.drawings[k] = map.getOrPut(l2.drawings.getValue(k)) { l2.drawings.getValue(k).copy() }
        src2.pool().forEach { d -> if (!map.containsKey(d)) l2.reserve.add(d.copy()) }
        l2.cloneOf = null; l2.cloneSource = null
        notifyChanged()
        return true
    }

    /**
     * Synchronise le calque `l` sur `master` (mâchoire ↔ bouche) : à chaque image, il montre son dessin
     * qui porte le même nom que celui du modèle. Les dessins manquants sont créés (copie du dessin courant).
     * Renvoie le nombre de dessins créés.
     */
    fun syncLayer(l: Layer, master: Layer?): Int {
        checkpoint()
        if (master == null || master === l) { l.syncWith = null; notifyChanged(); return 0 }
        val base = l.drawingAt(frame) ?: l.pool().firstOrNull() ?: Drawing("1")
        var n = 0
        for (md in master.pool()) {
            if (md.name.isEmpty() || l.pool().any { it.name == md.name }) continue
            val d = base.copy(md.name).also { it.mark = 0 }
            l.reserve.add(d); shareWithClones(l, d); n++
        }
        l.syncWith = master.id
        notifyChanged()
        return n
    }

    /** Raccord automatique : couleur (ou trait seul) de `l` redessinée par-dessus `target`. */
    fun setPatch(l: Layer, target: Layer?, lineOnly: Boolean) {
        checkpoint()
        l.patchOnto = target?.takeIf { it !== l }?.id
        l.patchLine = lineOnly
        notifyChanged()
    }

    /** Pose un déformeur animable sur le calque actif, ajusté à ses dessins. */
    fun createDeformer(kind: Int): Boolean {
        val l = layer ?: return false
        if (l.type != LayerType.VECTOR || l.locked) return false
        var b: android.graphics.RectF? = null
        for (d in l.pool()) for (st in d.strokes) { val r = st.bounds(); if (b == null) b = android.graphics.RectF(r) else b.union(r) }
        val bounds = b ?: return false
        checkpoint()
        l.deformer = com.pixelpro.anim.engine.Deformers.create(kind, bounds)
        notifyChanged()
        return true
    }

    fun removeDeformer(): Boolean {
        val l = layer ?: return false
        if (l.deformer == null) return false
        checkpoint()
        l.deformer = null
        notifyChanged()
        return true
    }

    /** Déplace un point du déformeur : pose (ou modifie) la clé de l'image courante. Appeler checkpoint() avant le geste. */
    fun moveDeformerPoint(i: Int, x: Float, y: Float) {
        val d = layer?.deformer ?: return
        if (i < 0 || 2 * i + 1 >= d.rest.size) return
        val pts = d.keys[frame] ?: d.pointsAt(frame).copyOf().also { d.keys[frame] = it }
        pts[2 * i] = x; pts[2 * i + 1] = y
        notifyChanged()
    }

    /** Remet le déformeur au repos sur l'image courante (clé de repos). */
    fun restDeformerKey(): Boolean {
        val d = layer?.deformer ?: return false
        checkpoint()
        layer!!.deformer!!.keys[frame] = d.rest.copyOf()
        notifyChanged()
        return true
    }

    fun deleteDeformerKey(): Boolean {
        val d = layer?.deformer ?: return false
        if (!d.keys.containsKey(frame)) return false
        checkpoint()
        layer!!.deformer!!.keys.remove(frame)
        notifyChanged()
        return true
    }

    fun moveLayer(i: Int, dir: Int): Boolean {
        val j = i + dir
        if (i !in project.layers.indices || j !in project.layers.indices) return false
        checkpoint()
        val l = project.layers.removeAt(i)
        project.layers.add(j, l)
        layerIndex = j
        notifyChanged()
        return true
    }

    fun renameLayer(i: Int, name: String) {
        val l = project.layers.getOrNull(i) ?: return
        checkpoint()
        l.name = name.ifBlank { l.name }
        notifyChanged()
    }

    fun toggleVisible(i: Int) {
        val l = project.layers.getOrNull(i) ?: return
        l.visible = !l.visible
        notifyChanged()
    }

    fun toggleLock(i: Int) {
        val l = project.layers.getOrNull(i) ?: return
        l.locked = !l.locked
        notifyChanged()
    }

    // ---------- Son ----------

    /**
     * Déplace une articulation au repos (mode Ajuster) : le début de l'os `i`, ou son extrémité si `tip`.
     * Les os reliés (parent dont l'extrémité coïncide, enfants qui partent de l'extrémité) suivent.
     */
    fun moveJoint(i: Int, tip: Boolean, x: Float, y: Float) {
        val l = layer ?: return
        val bones = l.bones
        val b = bones.getOrNull(i) ?: return
        fun rebuild(k: Int, sx: Float, sy: Float, ex: Float, ey: Float) {
            val o = bones[k]
            val len = kotlin.math.hypot(ex - sx, ey - sy).coerceAtLeast(1f)
            val ang = Math.toDegrees(kotlin.math.atan2((ey - sy).toDouble(), (ex - sx).toDouble())).toFloat()
            bones[k] = o.copy(x = sx, y = sy, length = len, angle = ang)
        }
        val eps = 0.75f
        if (tip) {
            val ox = b.tipX; val oy = b.tipY
            rebuild(i, b.x, b.y, x, y)
            for (k in bones.indices) if (bones[k].parent == i && kotlin.math.hypot(bones[k].x - ox, bones[k].y - oy) < eps) rebuild(k, x, y, bones[k].tipX, bones[k].tipY)
        } else {
            val ox = b.x; val oy = b.y
            for (k in bones.indices) {
                val o = bones[k]
                if (kotlin.math.hypot(o.x - ox, o.y - oy) < eps) rebuild(k, x, y, o.tipX, o.tipY)
                else if (kotlin.math.hypot(o.tipX - ox, o.tipY - oy) < eps) rebuild(k, o.x, o.y, x, y)
            }
        }
        notifyChanged()
    }

    /** Applique un contrôleur (0..1) sur l'image courante : pose une clé d'os. */
    fun applyController(index: Int, value: Float) {
        val l = layer ?: return
        val c = l.controllers.getOrNull(index) ?: return
        val a = l.boneAnglesAt(frame)
        for ((b, t) in c.targets) if (b in a.indices) a[b] = t * value
        l.boneKeys[frame] = l.clampAngles(a)
        notifyChanged()
    }

    /** Crée un contrôleur à partir de la pose courante (os écartés du repos). */
    fun controllerFromPose(name: String): Boolean {
        val l = layer ?: return false
        val a = l.boneAnglesAt(frame)
        val t = a.indices.filter { kotlin.math.abs(a[it]) > 0.5f }.associateWith { a[it] }
        if (t.isEmpty()) return false
        checkpoint()
        l.controllers.add(com.pixelpro.anim.model.PoseController(name, t))
        notifyChanged()
        return true
    }

    // ---------- Personnages de bibliothèque ----------

    /**
     * Insère un personnage (projet-personnage de la bibliothèque) : copie de ses calques avec leurs rigs,
     * sous un calque racine « 🧍 Nom » qui permet de déplacer / mettre à l'échelle tout le personnage.
     */
    fun insertCharacter(ch: Project, name: String): Layer {
        checkpoint()
        val id = ch.characterId ?: ch.name
        val src = ch.layers.filter { it.type != LayerType.CAMERA && !it.characterRoot }
        val ids = HashMap<String, String>()
        val copies = src.map { s -> s.deepCopy(keepId = false).also { ids[s.id] = it.id } }
        val root = Layer("🧍 $name")
        root.drawings[0] = Drawing("1")
        root.sourceCharacter = id
        root.characterRoot = true
        val renderer = com.pixelpro.anim.engine.Renderer()
        copies.forEachIndexed { i, c ->
            c.parentId = src[i].parentId?.let { ids[it] } ?: root.id
            c.sourceCharacter = id
            // Garder la géométrie de la fiche : pivot au centre de la fiche, image dans son cadre d'origine
            if (c.pivotX == null || c.pivotY == null) { c.pivotX = ch.width / 2f; c.pivotY = ch.height / 2f }
            c.image?.let { b -> if (c.imageRect == null) c.imageRect = RectF(renderer.imageRect(b, ch, RectF())) }
        }
        // Adapter la taille de la fiche personnage au format du projet (centrée)
        val k = minOf(project.width / ch.width.toFloat(), project.height / ch.height.toFloat())
        root.transforms[0] = Transform(
            tx = k * (project.width / 2f - ch.width / 2f), ty = k * (project.height / 2f - ch.height / 2f), sx = k, sy = k,
        )
        var at = (layerIndex + 1).coerceIn(0, project.layers.size)
        project.layers.add(at++, root)
        for (c in copies) project.layers.add(at++, c)
        layerIndex = project.layers.indexOf(root)
        project.frameCount = maxOf(project.frameCount, project.lastUsedFrame() + 1)
        clearSelection()
        notifyChanged()
        return root
    }

    /**
     * Met à jour toutes les copies d'un personnage depuis sa fiche : dessins, rig (os, pivots, limites,
     * contrôleurs), effets. L'animation du projet (clés de transformation, clés d'os, expositions) est conservée.
     * @return nombre de calques mis à jour et ajoutés.
     */
    fun updateCharacter(ch: Project): Pair<Int, Int> {
        val id = ch.characterId ?: return 0 to 0
        val roots = project.layers.filter { it.characterRoot && it.sourceCharacter == id }
        if (roots.isEmpty()) return 0 to 0
        checkpoint()
        var updated = 0
        var added = 0
        for (root in roots) {
            val group = project.layers.filter { it !== root && it.sourceCharacter == id && project.isDescendant(it, root) }
            val byName = group.associateBy { it.name }
            val srcLayers = ch.layers.filter { it.type != LayerType.CAMERA && !it.characterRoot }
            val idMap = HashMap<String, String>()   // id fiche → id projet
            for (s in srcLayers) byName[s.name]?.let { idMap[s.id] = it.id }
            for (s in srcLayers) {
                val target = byName[s.name]
                if (target != null) {
                    val fresh = s.deepCopy(keepId = false)
                    // Dessins : mêmes images de début que dans la fiche ; expositions propres au projet conservées si possible
                    val byDrawingName = fresh.pool().associateBy { it.name }
                    val newDrawings = java.util.TreeMap<Int, Drawing>()
                    for ((f, d) in target.drawings) newDrawings[f] = byDrawingName[d.name] ?: fresh.drawingAt(0) ?: d
                    target.drawings = if (newDrawings.isEmpty()) fresh.drawings else newDrawings
                    target.reserve = fresh.pool().filter { d -> target.drawings.values.none { it === d } }.toMutableList()
                    target.image = fresh.image; target.imageData = fresh.imageData
                    if (target.bones.size != fresh.bones.size) target.boneKeys.clear()
                    target.bones = fresh.bones; target.controllers = fresh.controllers; target.limitsOn = fresh.limitsOn
                    target.pivotX = fresh.pivotX; target.pivotY = fresh.pivotY
                    target.rotMin = fresh.rotMin; target.rotMax = fresh.rotMax
                    target.effects = fresh.effects; target.blend = fresh.blend; target.clip = fresh.clip; target.clipInvert = fresh.clipInvert
                    for (k in target.transforms.keys.toList()) target.transforms[k] = target.clampRotation(target.transforms[k]!!)
                    updated++
                } else {
                    // Nouvelle partie dans la fiche : ajoutée au personnage
                    val c = s.deepCopy(keepId = false)
                    c.sourceCharacter = id
                    c.parentId = s.parentId?.let { idMap[it] } ?: root.id
                    idMap[s.id] = c.id
                    val last = (group.maxOfOrNull { project.layers.indexOf(it) } ?: project.layers.indexOf(root))
                    project.layers.add(last + 1, c)
                    added++
                }
            }
        }
        notifyChanged()
        return updated to added
    }

    /** Identifiants des personnages de bibliothèque présents dans le projet. */
    fun charactersInProject(): Set<String> = project.layers.filter { it.characterRoot }.mapNotNull { it.sourceCharacter }.toSet()

    // ---------- Pistes son ----------

    fun addAudioTrack(a: AudioClip) {
        checkpoint()
        project.audioTracks.add(a)
        val end = a.offsetFrame + (a.durationMs * project.fps / 1000).toInt() + 1
        if (end > project.frameCount) project.frameCount = end
        notifyChanged()
    }

    fun removeAudioTrack(i: Int) {
        if (i !in project.audioTracks.indices) return
        checkpoint()
        project.audioTracks.removeAt(i)
        notifyChanged()
    }

    fun setAudio(a: AudioClip?) {
        checkpoint()
        project.audio = a
        if (a != null) {
            val end = a.offsetFrame + (a.durationMs * project.fps / 1000).toInt() + 1
            if (end > project.frameCount) project.frameCount = end
        }
        notifyChanged()
    }

    companion object {
        const val MAX_UNDO = 40
    }
}

/** Noms des modes de symétrie de dessin. */
val SYMMETRY_NAMES = listOf("non", "verticale", "horizontale", "double")

/** Modes du pot de peinture. */
enum class FillMode(val label: String, val hint: String) {
    PAINT("Peindre", "Peint la zone touchée ; une zone déjà peinte change de couleur"),
    UNPAINTED("Zones vides", "Ne peint que les zones encore vides : impossible de recouvrir une couleur par erreur"),
    REPAINT("Repeindre", "Change seulement la couleur des zones déjà peintes"),
    UNPAINT("Dépeindre", "Retire la couleur de la zone touchée"),
}
