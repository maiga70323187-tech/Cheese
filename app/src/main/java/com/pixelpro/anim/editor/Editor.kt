package com.pixelpro.anim.editor

import android.graphics.Bitmap
import android.graphics.Color
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.Project
import java.util.TreeMap

enum class Tool(val icon: String, val label: String, val hint: String) {
    BRUSH("✏️", "Pinceau", "Dessin vectoriel à main levée (pression du stylet prise en charge)"),
    ERASER("🧽", "Gomme", "Efface les traits touchés"),
    LINE("╱", "Ligne", "Trait droit"),
    RECT("▭", "Rectangle", "Rectangle"),
    ELLIPSE("◯", "Ellipse", "Ellipse ou cercle"),
    FILL("🪣", "Remplir", "Remplit l'intérieur d'une forme fermée"),
    PICKER("💧", "Pipette", "Prélève la couleur d'un trait"),
    TRANSFORM("✥", "Transfo.", "Déplace (1 doigt) ou pivote / agrandit (2 doigts) le calque, avec clé automatique"),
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
    var brushSize = 8f
    var opacity = 1f
    var smoothing = 0.45f
    var onion = true
    var onionPrev = 2
    var onionNext = 1
    var stylusOnly = false
    var playing = false

    private val undoStack = ArrayDeque<Project>()
    private val redoStack = ArrayDeque<Project>()
    private val listeners = mutableListOf<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners += l }
    fun clearListeners() = listeners.clear()
    fun notifyChanged() { for (l in listeners.toList()) l() }

    val layer: Layer? get() = project.layers.getOrNull(layerIndex)

    // ---------- Historique ----------

    /** À appeler AVANT toute modification annulable. */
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
        notifyChanged()
        return true
    }

    fun redo(): Boolean {
        val next = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(project)
        project = next
        clampSelection()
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
        notifyChanged()
    }

    // ---------- Navigation ----------

    fun setFrame(f: Int) {
        val nf = f.coerceIn(0, (project.frameCount - 1).coerceAtLeast(0))
        if (nf != frame) {
            frame = nf
            notifyChanged()
        }
    }

    fun selectLayer(i: Int) {
        if (i in project.layers.indices && i != layerIndex) {
            layerIndex = i
            notifyChanged()
        }
    }

    fun select(layer: Int, f: Int) {
        if (layer in project.layers.indices) layerIndex = layer
        frame = f.coerceIn(0, (project.frameCount - 1).coerceAtLeast(0))
        notifyChanged()
    }

    // ---------- Dessins / exposition ----------

    /** Dessin modifiable sur l'image courante ; crée une clé si rien n'est exposé. */
    fun drawingForEdit(): Drawing? {
        val l = layer ?: return null
        if (l.type != LayerType.VECTOR || l.locked) return null
        l.drawingAt(frame)?.let { return it }
        val d = Drawing()
        l.drawings[frame] = d
        return d
    }

    fun isLayerEditable(): Boolean {
        val l = layer ?: return false
        return l.type == LayerType.VECTOR && !l.locked
    }

    /**
     * Nouveau dessin (vierge ou copie du dessin exposé). Si un dessin commence déjà sur l'image
     * courante, il est créé sur l'image suivante (flux « image par image »).
     */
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
        l.drawings[f] = if (duplicate && src != null) src.copy() else Drawing()
        if (f >= project.frameCount) project.frameCount = f + 1
        frame = f
        notifyChanged()
        return true
    }

    fun deleteDrawingKey(): Boolean {
        val l = layer ?: return false
        if (!l.drawings.containsKey(frame) || l.locked) return false
        checkpoint()
        l.drawings.remove(frame)
        notifyChanged()
        return true
    }

    /** Allonge l'exposition de l'image courante d'une image (décale la suite du calque). */
    fun extendExposure(): Boolean {
        val l = layer ?: return false
        if (l.locked) return false
        checkpoint()
        shiftLayer(l, frame + 1, 1)
        notifyChanged()
        return true
    }

    /** Raccourcit d'une image (supprime la case courante du calque, la suite recule). */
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

    // ---------- Transformations (clés interpolées) ----------

    fun setTransformKey(): Boolean {
        val l = layer ?: return false
        if (l.locked) return false
        checkpoint()
        l.transforms[frame] = l.transformAt(frame)
        notifyChanged()
        return true
    }

    fun deleteTransformKey(): Boolean {
        val l = layer ?: return false
        if (!l.transforms.containsKey(frame) || l.locked) return false
        checkpoint()
        l.transforms.remove(frame)
        notifyChanged()
        return true
    }

    /** Active / désactive l'accélération-décélération sur la clé courante. Renvoie l'état ou null. */
    fun toggleEase(): Boolean? {
        val l = layer ?: return null
        val t = l.transforms[frame] ?: return null
        checkpoint()
        val nt = t.copy(ease = !t.ease)
        l.transforms[frame] = nt
        notifyChanged()
        return nt.ease
    }

    fun resetTransforms(i: Int) {
        val l = project.layers.getOrNull(i) ?: return
        checkpoint()
        l.transforms.clear()
        notifyChanged()
    }

    // ---------- Calques ----------

    fun addLayer() {
        checkpoint()
        val l = Layer(nextLayerName())
        l.drawings[0] = Drawing()
        val at = (layerIndex + 1).coerceIn(0, project.layers.size)
        project.layers.add(at, l)
        layerIndex = at
        notifyChanged()
    }

    private fun nextLayerName(): String {
        var n = project.layers.size + 1
        while (project.layers.any { it.name == "Calque $n" }) n++
        return "Calque $n"
    }

    fun addImageLayer(bmp: Bitmap, data: String, name: String) {
        checkpoint()
        val l = Layer(name, LayerType.IMAGE)
        l.image = bmp
        l.imageData = data
        l.opacity = 0.6f
        l.locked = false
        project.layers.add(0, l)
        layerIndex += 1
        notifyChanged()
    }

    fun deleteLayer(i: Int): Boolean {
        if (project.layers.size <= 1 || i !in project.layers.indices) return false
        checkpoint()
        project.layers.removeAt(i)
        clampSelection()
        notifyChanged()
        return true
    }

    fun duplicateLayer(i: Int) {
        val src = project.layers.getOrNull(i) ?: return
        checkpoint()
        val c = src.deepCopy()
        c.name = src.name + " copie"
        project.layers.add(i + 1, c)
        layerIndex = i + 1
        notifyChanged()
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

    companion object {
        const val MAX_UNDO = 40
    }
}
