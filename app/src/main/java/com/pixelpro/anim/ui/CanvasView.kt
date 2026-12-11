package com.pixelpro.anim.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.view.MotionEvent
import android.view.View
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.RegionFill
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.Transform
import com.pixelpro.anim.util.FloatList
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class CanvasView(context: Context, private val editor: Editor) : View(context) {

    interface Host {
        fun toast(msg: String)
        fun onColorPicked(color: Int)
        fun stopPlayback()
        /** Demande de saisie de texte (editIndex = -1 pour un nouveau texte). */
        fun onTextRequest(localX: Float, localY: Float, editIndex: Int) {}
    }

    var host: Host? = null

    private val density = resources.displayMetrics.density
    private val renderer = Renderer()
    private val opts = Renderer.Options()
    private val viewM = Matrix()
    private val toLocal = Matrix()
    private val tmpM = Matrix()
    private val tmpPts = FloatArray(2)
    private var fitted = false
    private var fittedFor = ""
    private var mirrored = false
    private var cache: Bitmap? = null
    private var cacheDirty = true

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x3314213D; strokeWidth = density }
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = ACCENT; strokeWidth = 1.5f * density }
    private val pivotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF4FC3F7.toInt(); strokeWidth = 2f * density }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x5500BCD4; strokeWidth = density }
    private val safePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0x88FF5252.toInt(); strokeWidth = density
        pathEffect = DashPathEffect(floatArrayOf(8 * density, 6 * density), 0f)
    }
    private val selPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = ACCENT; strokeWidth = 1.5f * density
        pathEffect = DashPathEffect(floatArrayOf(6 * density, 4 * density), 0f)
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = ACCENT }

    private enum class Mode { NONE, TOOL, VIEW, TRANSFORM2, PAN1, IGNORE }
    private enum class SelOp { NONE, LASSO, MOVE, ROTATE, SCALE, POINT, ENVELOPE }
    private var pointIdx = -1

    private var mode = Mode.NONE
    private var downTime = 0L
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var moved = false

    private val pts = FloatList()
    private val prs = FloatList()
    private var smX = 0f
    private var smY = 0f
    private var hasPressure = false
    private var live: Stroke? = null
    private var shapeX0 = 0f
    private var shapeY0 = 0f
    private var erasedOnce = false
    private var cursorX = -1f
    private var cursorY = -1f
    private var baseT: Transform? = null
    private var axisDrag = false
    /** Geste sur la poignée de rotation de l'axe de symétrie. */
    private var axisRotate = false
    private var envIdx = -1
    /** Point du déformeur saisi (outil Transformer), ou -1. */
    private var defIdx = -1
    /** Mode Poser : membre saisi, rotation de départ, angle précédent du doigt autour du pivot. */
    private var poseLayer: Layer? = null
    private var poseRot = 0f
    private var poseLastA = 0f
    private var poseFlip = 1f
    private var cutOnce = false
    private var speedP = 1f
    private var rawX = 0f
    private var rawY = 0f

    // Polyligne en cours (coordonnées locales)
    private val poly = FloatList()

    // Sélection
    private var selOp = SelOp.NONE
    private val lasso = FloatList()
    private var selBase: List<Stroke> = emptyList()
    private var selCenterX = 0f
    private var selCenterY = 0f
    private var selDownLX = 0f
    private var selDownLY = 0f

    // Os
    private var boneIdx = -1
    private var boneBase = FloatArray(0)
    private var boneJX = 0f
    private var boneJY = 0f
    private var boneA0 = 0f
    private var boneParent = -1
    private var boneSX = 0f
    private var boneSY = 0f
    private var boneEX = Float.NaN
    private var boneEY = Float.NaN
    private val bonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = 0xCC7E57C2.toInt() }
    private val pathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xAA4FC3F7.toInt(); strokeWidth = 1.5f * density
        pathEffect = DashPathEffect(floatArrayOf(5 * density, 4 * density), 0f)
    }

    private val startM = Matrix()
    private var startDist = 1f
    private var startAngle = 0f
    private var startMidX = 0f
    private var startMidY = 0f

    init {
        renderer.showInvisible = true
        editor.addListener {
            cacheDirty = true
            if (editor.mirrorView != mirrored) applyMirror()
            invalidate()
        }
    }

    fun resetView() {
        fitted = false
        invalidate()
    }

    private fun applyMirror() {
        mirrored = editor.mirrorView
        viewM.postScale(-1f, 1f, width / 2f, height / 2f)
        cacheDirty = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        fitted = false
        cache = null
    }

    private fun fit() {
        val p = editor.project
        val pad = 14 * density
        val s = min((width - 2 * pad) / p.width, (height - 2 * pad) / p.height).coerceAtLeast(0.01f)
        viewM.setScale(s, s)
        viewM.postTranslate((width - p.width * s) / 2f, (height - p.height * s) / 2f)
        mirrored = false
        if (editor.mirrorView) applyMirror()
        fitted = true
        fittedFor = "${p.width}x${p.height}"
        cacheDirty = true
        onZoomChanged?.let { cb -> post { cb(zoomLevel()) } }
    }

    // ------------------------------------------------------------------ Dessin de la vue

    override fun onDraw(c: Canvas) {
        if (width == 0 || height == 0) return
        val p = editor.project
        if (!fitted || fittedFor != "${p.width}x${p.height}") fit()
        var bmp = cache
        if (bmp == null || bmp.width != width || bmp.height != height) {
            bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            cache = bmp
            cacheDirty = true
        }
        if (cacheDirty) { renderCache(bmp); cacheDirty = false }
        c.drawBitmap(bmp, 0f, 0f, null)

        val layer = editor.layer
        live?.let { s ->
            c.save()
            c.concat(viewM)
            c.clipRect(0f, 0f, p.width.toFloat(), p.height.toFloat())
            layer?.let { p.layerMatrix(it, editor.frame, tmpM); c.concat(tmpM) }
            for (st in withSymmetry(s)) renderer.drawStroke(c, decorate(st), null, 1f)
            c.restore()
        }
        if (editor.pixelGrid && zoomLevel() >= PIXEL_GRID_ZOOM) drawPixelGrid(c)
        if (editor.symmetry != 0) drawSymmetryGuides(c)
        if (editor.showGrid) drawGrid(c)
        if (editor.perspective > 0) drawPerspective(c)
        if (editor.tool == Tool.ERASER && cursorX >= 0f) {
            if (pixelMode) drawPixelCursor(c, cursorX, cursorY)
            else c.drawCircle(cursorX, cursorY, eraserRadiusLocal() * viewM.mapRadius(1f), cursorPaint)
        }
        if (editor.tool == Tool.CUTTER && cursorX >= 0f) c.drawCircle(cursorX, cursorY, 10f * density, cursorPaint)
        if (editor.tool == Tool.TRANSFORM && editor.poseMode) drawJoints(c, layer)
        else if (editor.tool == Tool.TRANSFORM && layer != null) { drawMotionPath(c, layer); drawDeformer(c, layer); drawPivot(c, layer) }
        if (editor.tool == Tool.BONE && layer != null) drawBones(c, layer)
        if (editor.tool == Tool.SELECT) drawSelection(c)
        if (editor.tool == Tool.POLYLINE && poly.size >= 2) drawPolyHint(c)
    }

    private val pixelGridPaint = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 0f; color = 0x40707A8A }

    /** Grille des pixels de la feuille (zoom fort) : une case = un pixel de l'image finale. */
    private fun drawPixelGrid(c: Canvas) {
        val p = editor.project
        val inv = Matrix()
        if (!viewM.invert(inv)) return
        val q = floatArrayOf(0f, 0f, width.toFloat(), 0f, width.toFloat(), height.toFloat(), 0f, height.toFloat())
        inv.mapPoints(q)
        val x0 = kotlin.math.floor(maxOf(0f, minOf(q[0], q[2], q[4], q[6]))).toInt()
        val x1 = kotlin.math.ceil(minOf(p.width.toFloat(), maxOf(q[0], q[2], q[4], q[6]))).toInt()
        val y0 = kotlin.math.floor(maxOf(0f, minOf(q[1], q[3], q[5], q[7]))).toInt()
        val y1 = kotlin.math.ceil(minOf(p.height.toFloat(), maxOf(q[1], q[3], q[5], q[7]))).toInt()
        if (x1 <= x0 || y1 <= y0 || (x1 - x0) > 600 || (y1 - y0) > 600) return
        c.save()
        c.concat(viewM)
        for (x in x0..x1) c.drawLine(x.toFloat(), y0.toFloat(), x.toFloat(), y1.toFloat(), pixelGridPaint)
        for (y in y0..y1) c.drawLine(x0.toFloat(), y.toFloat(), x1.toFloat(), y.toFloat(), pixelGridPaint)
        c.restore()
    }

    /** Curseur de la gomme pixel : le carré exact qui sera effacé. */
    private fun drawPixelCursor(c: Canvas, vx: Float, vy: Float) {
        if (!computeToLocal()) return
        val lp = local(vx, vy)
        val w = com.pixelpro.anim.engine.PixelBrush.size(editor.brushSize)
        val cx = kotlin.math.floor(lp[0]).toInt() - (w - 1) / 2; val cy = kotlin.math.floor(lp[1]).toInt() - (w - 1) / 2
        c.save()
        c.concat(localToView())
        cursorPaint.strokeWidth.let { sw ->
            cursorPaint.strokeWidth = 0f
            c.drawRect(cx.toFloat(), cy.toFloat(), (cx + w).toFloat(), (cy + w).toFloat(), cursorPaint)
            cursorPaint.strokeWidth = sw
        }
        c.restore()
    }

    private fun drawGrid(c: Canvas) {
        val p = editor.project
        val w = p.width.toFloat(); val h = p.height.toFloat()
        c.save()
        c.concat(viewM)
        val k = 1f / viewM.mapRadius(1f)
        gridPaint.strokeWidth = density * k
        for (i in 1..2) {
            c.drawLine(w * i / 3f, 0f, w * i / 3f, h, gridPaint)
            c.drawLine(0f, h * i / 3f, w, h * i / 3f, gridPaint)
        }
        c.drawLine(w / 2 - 20 * k * density, h / 2, w / 2 + 20 * k * density, h / 2, gridPaint)
        c.drawLine(w / 2, h / 2 - 20 * k * density, w / 2, h / 2 + 20 * k * density, gridPaint)
        safePaint.strokeWidth = density * k
        c.drawRect(w * 0.05f, h * 0.05f, w * 0.95f, h * 0.95f, safePaint)
        c.drawRect(w * 0.1f, h * 0.1f, w * 0.9f, h * 0.9f, safePaint)
        c.restore()
    }

    private fun vanishingPoints(): List<FloatArray> {
        val p = editor.project
        val hy = p.height * editor.horizon
        return if (editor.perspective == 1) listOf(floatArrayOf(p.width * editor.vp1, hy))
        else listOf(floatArrayOf(p.width * editor.vp1, hy), floatArrayOf(p.width * editor.vp2, hy))
    }

    /** Guides de perspective : ligne d'horizon et rayons issus des points de fuite. */
    private fun drawPerspective(c: Canvas) {
        val p = editor.project
        c.save()
        c.concat(viewM)
        c.clipRect(0f, 0f, p.width.toFloat(), p.height.toFloat())
        val k = 1f / viewM.mapRadius(1f)
        gridPaint.strokeWidth = density * k
        val hy = p.height * editor.horizon
        c.drawLine(0f, hy, p.width.toFloat(), hy, safePaint.apply { strokeWidth = density * k })
        val r = (p.width + p.height) * 2f
        for (vp in vanishingPoints()) {
            for (a in 0 until 360 step 10) {
                val rad = Math.toRadians(a.toDouble())
                c.drawLine(vp[0], vp[1], vp[0] + r * kotlin.math.cos(rad).toFloat(), vp[1] + r * kotlin.math.sin(rad).toFloat(), gridPaint)
            }
            c.drawCircle(vp[0], vp[1], 8 * density * k, handlePaint)
        }
        c.restore()
    }

    /**
     * Accroche une ligne (coordonnées de scène) à la direction la plus proche :
     * horizontale, verticale ou vers un point de fuite.
     */
    fun snapPerspective(x0: Float, y0: Float, x1: Float, y1: Float): FloatArray {
        val len = hypot(x1 - x0, y1 - y0)
        if (len < 1f) return floatArrayOf(x1, y1)
        val a = atan2(y1 - y0, x1 - x0)
        val dirs = ArrayList<Float>()
        dirs.add(0f); dirs.add(Math.PI.toFloat() / 2f)
        for (vp in vanishingPoints()) dirs.add(atan2(vp[1] - y0, vp[0] - x0))
        var best = a
        var bd = Float.MAX_VALUE
        for (d in dirs) for (cand in floatArrayOf(d, d + Math.PI.toFloat())) {
            var diff = abs(a - cand) % (2 * Math.PI.toFloat())
            if (diff > Math.PI) diff = 2 * Math.PI.toFloat() - diff
            if (diff < bd) { bd = diff; best = cand }
        }
        // Projection de la longueur sur la direction retenue
        val proj = len * kotlin.math.cos(bd)
        return floatArrayOf(x0 + proj * kotlin.math.cos(best), y0 + proj * kotlin.math.sin(best))
    }

    /** Matrice espace parent du calque → vue (pivot, déplacement de clés). */
    private fun parentToView(l: Layer, out: Matrix): Matrix {
        val p = editor.project
        val parent = p.layerById(l.parentId)
        if (parent != null) p.worldMatrix(parent, editor.frame, out) else out.reset()
        if (l.type != LayerType.CAMERA) out.postConcat(p.cameraMatrix(editor.frame, l.depth, Matrix()))
        out.postConcat(viewM)
        return out
    }

    private fun pivotOf(l: Layer): FloatArray {
        val t = l.transformAt(editor.frame)
        val p = editor.project
        return floatArrayOf((l.pivotX ?: p.width / 2f) + t.tx, (l.pivotY ?: p.height / 2f) + t.ty)
    }

    private fun drawPivot(c: Canvas, l: Layer) {
        val pt = pivotOf(l)
        parentToView(l, tmpM).mapPoints(pt)
        val r = 10 * density
        pivotPaint.color = if (editor.pivotMode) ACCENT else 0xFF4FC3F7.toInt()
        c.drawCircle(pt[0], pt[1], r, pivotPaint)
        c.drawLine(pt[0] - r * 1.8f, pt[1], pt[0] + r * 1.8f, pt[1], pivotPaint)
        c.drawLine(pt[0], pt[1] - r * 1.8f, pt[0], pt[1] + r * 1.8f, pivotPaint)
    }

    /** Mode Poser : articulations du personnage (point plein = membre saisi / sélectionné). */
    private fun drawJoints(c: Canvas, cur: Layer?) {
        val p = editor.project
        val root = editor.characterRootOf(cur) ?: p.layers.firstOrNull { it.characterRoot }
        val r = 5 * density
        for (l in p.layers) {
            if (!isPosable(l)) continue
            if (root != null && !p.isDescendant(l, root)) continue
            val pt = pivotOf(l)
            parentToView(l, tmpM).mapPoints(pt)
            pivotPaint.color = if (l === cur) ACCENT else 0xFF4FC3F7.toInt()
            c.drawCircle(pt[0], pt[1], if (l === cur) r * 1.6f else r, pivotPaint)
        }
    }

    private fun isPosable(l: Layer) = l.visible && !l.locked && !l.guide && !l.characterRoot && l.type == LayerType.VECTOR &&
        l.pivotX != null && l.parentId != null && l.name != "Yeux" && l.name != "Bouche"

    /** Membre du personnage sous le doigt (le plus en avant), en mode Poser. */
    private fun partAt(x: Float, y: Float): Layer? {
        val p = editor.project
        val m = Matrix(); val inv = Matrix()
        // 1er passage : le membre exactement sous le doigt ; 2e passage : avec une marge (membres fins)
        for (tol in floatArrayOf(0f, 6f * density)) for (l in p.layers.asReversed()) {
            if (!l.visible || l.guide || l.type != LayerType.VECTOR) continue
            val d = p.drawingFor(l, editor.frame) ?: continue
            if (d.strokes.isEmpty()) continue
            p.layerMatrix(l, editor.frame, m); m.postConcat(viewM)
            if (!m.invert(inv)) continue
            val pt = floatArrayOf(x, y); inv.mapPoints(pt)
            val hit = if (tol == 0f) d.strokes.any { it.containsPoint(pt[0], pt[1]) }
            else d.strokes.any { it.hitTest(pt[0], pt[1], inv.mapRadius(tol)) }
            if (!hit) continue
            // Yeux, bouche… : on pose la tête qui les porte
            var c: Layer? = l; var guard = 0
            while (c != null && !isPosable(c) && guard++ < 8) c = p.layerById(c.parentId)
            if (c != null && isPosable(c)) return c
        }
        return null
    }

    private fun angleAt(l: Layer, x: Float, y: Float): Float {
        val pt = pivotOf(l)
        parentToView(l, tmpM).mapPoints(pt)
        return Math.toDegrees(kotlin.math.atan2((y - pt[1]).toDouble(), (x - pt[0]).toDouble())).toFloat()
    }

    private fun poseDown(x: Float, y: Float) {
        val l = partAt(x, y)
        if (l == null) {
            host?.toast("Touchez un membre du personnage (bras, jambe, tête…) puis glissez pour le faire pivoter")
            mode = Mode.IGNORE; return
        }
        editor.checkpoint()
        val i = editor.project.layers.indexOf(l)
        if (i >= 0) editor.selectLayer(i)
        poseLayer = l
        poseRot = l.transformAt(editor.frame).rotation
        poseLastA = angleAt(l, x, y)
        // Vue ou parent en miroir : le sens de rotation s'inverse
        val v = FloatArray(9); parentToView(l, tmpM).getValues(v)
        poseFlip = if (v[Matrix.MSCALE_X] * v[Matrix.MSCALE_Y] - v[Matrix.MSKEW_X] * v[Matrix.MSKEW_Y] < 0) -1f else 1f
    }

    private fun poseMove(x: Float, y: Float) {
        val l = poseLayer ?: return
        val a = angleAt(l, x, y)
        var d = a - poseLastA
        while (d > 180f) d -= 360f
        while (d < -180f) d += 360f
        poseLastA = a
        poseRot += d * poseFlip
        // Limites anatomiques : la rotation reste bornée, le doigt peut continuer sans « sauter »
        val lo = l.rotMin; val hi = l.rotMax
        if (lo != null && hi != null) poseRot = poseRot.coerceIn(lo, hi)
        editor.poseRotate(l, poseRot)
    }

    /** Trajectoire du pivot du calque sur toute la durée (trajectoire de mouvement). */
    private fun drawMotionPath(c: Canvas, l: Layer) {
        if (l.transforms.size < 2 || l.type == LayerType.CAMERA) return
        val p = editor.project
        val n = min(p.frameCount, 600)
        val m = Matrix()
        val path = Path()
        val piv = floatArrayOf(l.pivotX ?: p.width / 2f, l.pivotY ?: p.height / 2f)
        for (f in 0 until n) {
            val q = piv.copyOf()
            p.layerMatrix(l, f, m)
            m.postConcat(viewM)
            m.mapPoints(q)
            if (f == 0) path.moveTo(q[0], q[1]) else path.lineTo(q[0], q[1])
            if (l.transforms.containsKey(f)) c.drawCircle(q[0], q[1], 4 * density, handlePaint)
        }
        c.drawPath(path, pathPaint)
    }

    private fun deformerFor(l: Layer) = com.pixelpro.anim.engine.BoneDeformer(l.bones, l.boneAnglesAt(editor.frame))

    private fun drawBones(c: Canvas, l: Layer) {
        val m = localToView()
        val def = if (editor.boneAdjust) com.pixelpro.anim.engine.BoneDeformer(l.bones, FloatArray(l.bones.size)) else deformerFor(l)
        if (editor.boneAdjust) {
            // Extrémités libres (bouts des doigts, orteils, sommet de la tête…) déplaçables
            for (i in l.bones.indices) if (l.bones.none { it.parent == i }) {
                val q = floatArrayOf(l.bones[i].tipX, l.bones[i].tipY); m.mapPoints(q)
                c.drawCircle(q[0], q[1], 5 * density, cursorPaint)
            }
        }
        for (i in l.bones.indices) {
            val q = def.posed(i)
            m.mapPoints(q)
            bonePaint.strokeWidth = (if (i == boneIdx) 9f else 6f) * density
            bonePaint.color = if (i == boneIdx) ACCENT else 0xCC7E57C2.toInt()
            c.drawLine(q[0], q[1], q[2], q[3], bonePaint)
            c.drawCircle(q[0], q[1], 6 * density, handlePaint)
        }
        if (!boneEX.isNaN()) {
            val q = floatArrayOf(boneSX, boneSY, boneEX, boneEY)
            m.mapPoints(q)
            bonePaint.strokeWidth = 6f * density
            bonePaint.color = ACCENT
            c.drawLine(q[0], q[1], q[2], q[3], bonePaint)
        }
    }

    private fun boneDown(l: Layer, x: Float, y: Float) {
        val lp = local(x, y)
        val tol = 22 * density / viewM.mapRadius(1f)
        boneIdx = -1
        adjTip = false
        if (editor.boneAdjust) {
            // Articulation la plus proche (début d'os) ou extrémité libre
            var best = Float.MAX_VALUE
            for (i in l.bones.indices) {
                val b = l.bones[i]
                val d0 = hypot(b.x - lp[0], b.y - lp[1])
                if (d0 < best) { best = d0; boneIdx = i; adjTip = false }
                if (l.bones.none { it.parent == i }) {
                    val d1 = hypot(b.tipX - lp[0], b.tipY - lp[1])
                    if (d1 < best) { best = d1; boneIdx = i; adjTip = true }
                }
            }
            if (best > tol * 1.5f) { boneIdx = -1; return }
            editor.checkpoint()
            return
        }
        if (editor.boneAnimate) {
            if (l.bones.isEmpty()) { host?.toast("Créez d'abord des os (mode Créer)"); return }
            val def = deformerFor(l)
            var best = Float.MAX_VALUE
            for (i in l.bones.indices) {
                val q = def.posed(i)
                val d = com.pixelpro.anim.model.distToSegment(lp[0], lp[1], q[0], q[1], q[2], q[3])
                if (d < best) { best = d; boneIdx = i }
            }
            if (best > tol * 2) { boneIdx = -1; return }
            editor.checkpoint()
            val q = def.posed(boneIdx)
            boneJX = q[0]; boneJY = q[1]
            boneA0 = Math.toDegrees(atan2((lp[1] - boneJY).toDouble(), (lp[0] - boneJX).toDouble())).toFloat()
            boneBase = l.boneAnglesAt(editor.frame)
        } else {
            boneParent = l.bones.indices.firstOrNull { hypot(l.bones[it].tipX - lp[0], l.bones[it].tipY - lp[1]) < tol } ?: -1
            if (boneParent >= 0) { boneSX = l.bones[boneParent].tipX; boneSY = l.bones[boneParent].tipY } else { boneSX = lp[0]; boneSY = lp[1] }
            boneEX = boneSX; boneEY = boneSY
        }
    }

    private var adjTip = false

    private fun boneMove(l: Layer, x: Float, y: Float) {
        val lp = local(x, y)
        if (editor.boneAdjust) {
            if (boneIdx >= 0) editor.moveJoint(boneIdx, adjTip, lp[0], lp[1])
            return
        }
        if (editor.boneAnimate) {
            if (boneIdx < 0) return
            if (editor.boneIK && !l.bones[boneIdx].ikLock) {
                editor.setBoneAngles(com.pixelpro.anim.engine.IK.solve(l.bones, boneBase, boneIdx, lp[0], lp[1], limits = l.limitsOn))
                return
            }
            val a = Math.toDegrees(atan2((lp[1] - boneJY).toDouble(), (lp[0] - boneJX).toDouble())).toFloat()
            val angles = boneBase.copyOf()
            angles[boneIdx] = boneBase[boneIdx] + norm(a - boneA0)
            editor.setBoneAngles(angles)
        } else {
            boneEX = lp[0]; boneEY = lp[1]
        }
    }

    private fun boneUp() {
        if (!editor.boneAnimate && !boneEX.isNaN()) {
            val len = hypot(boneEX - boneSX, boneEY - boneSY)
            if (len > 6f / viewM.mapRadius(1f)) {
                val ang = Math.toDegrees(atan2((boneEY - boneSY).toDouble(), (boneEX - boneSX).toDouble())).toFloat()
                editor.addBone(com.pixelpro.anim.model.Bone(boneParent, boneSX, boneSY, len, ang))
            }
        }
        boneEX = Float.NaN; boneEY = Float.NaN
        boneIdx = -1
    }

    /** Point de la vue → repère du calque actif (sans dépendre d'un calcul préalable). */
    private fun localPoint(x: Float, y: Float): FloatArray {
        val inv = Matrix()
        val q = floatArrayOf(x, y)
        if (localToView().invert(inv)) inv.mapPoints(q)
        return q
    }

    /** Poignée du déformeur sous le doigt (coordonnées de la vue), ou -1. */
    private fun deformerHandleAt(l: Layer, x: Float, y: Float): Int {
        val d = l.deformer ?: return -1
        val v = d.pointsAt(editor.frame).copyOf()
        localToView().mapPoints(v)
        var best = -1; var bd = 26 * density
        for (k in 0 until v.size / 2) { val dd = hypot(v[2 * k] - x, v[2 * k + 1] - y); if (dd < bd) { bd = dd; best = k } }
        return best
    }

    private val defPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF2E7D32.toInt() }
    private val defHandle = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xFF2E7D32.toInt() }

    /** Déformeur animable du calque : grille d'enveloppe ou courbe, poignées vertes (pleines = clé sur cette image). */
    private fun drawDeformer(c: Canvas, l: Layer) {
        val d = l.deformer ?: return
        val v = d.pointsAt(editor.frame).copyOf()
        localToView().mapPoints(v)
        defPaint.strokeWidth = 1.6f * density
        val path = Path()
        if (d.kind == com.pixelpro.anim.model.Deformer.ENVELOPE) {
            for (j in 0..2) { path.moveTo(v[6 * j], v[6 * j + 1]); path.quadTo(v[6 * j + 2], v[6 * j + 3], v[6 * j + 4], v[6 * j + 5]) }
            for (i in 0..2) { path.moveTo(v[2 * i], v[2 * i + 1]); path.quadTo(v[2 * (3 + i)], v[2 * (3 + i) + 1], v[2 * (6 + i)], v[2 * (6 + i) + 1]) }
        } else {
            path.moveTo(v[0], v[1]); path.cubicTo(v[2], v[3], v[4], v[5], v[6], v[7])
            path.moveTo(v[0], v[1]); path.lineTo(v[2], v[3])
            path.moveTo(v[6], v[7]); path.lineTo(v[4], v[5])
        }
        c.drawPath(path, defPaint)
        val keyed = d.keys.containsKey(editor.frame)
        val r = 7 * density
        for (k in 0 until v.size / 2) {
            if (keyed || k == defIdx) c.drawCircle(v[2 * k], v[2 * k + 1], r, defHandle)
            else { c.drawCircle(v[2 * k], v[2 * k + 1], r, handlePaint); c.drawCircle(v[2 * k], v[2 * k + 1], r, defPaint) }
        }
    }

    private fun localToView(): Matrix {
        val m = Matrix()
        editor.layer?.let { editor.project.layerMatrix(it, editor.frame, m) }
        m.postConcat(viewM)
        return m
    }

    private fun selectionCorners(): FloatArray? {
        val b = editor.selectionBounds() ?: return null
        val q = floatArrayOf(b.left, b.top, b.right, b.top, b.right, b.bottom, b.left, b.bottom, b.centerX(), b.top)
        localToView().mapPoints(q)
        return q
    }

    private fun rotateHandle(q: FloatArray): FloatArray {
        // Poignée de rotation : au-dessus du milieu du bord haut
        val cx = (q[0] + q[2] + q[4] + q[6]) / 4f
        val cy = (q[1] + q[3] + q[5] + q[7]) / 4f
        val dx = q[8] - cx; val dy = q[9] - cy
        val d = max(1f, hypot(dx, dy))
        return floatArrayOf(q[8] + dx / d * 28 * density, q[9] + dy / d * 28 * density)
    }

    private fun drawSelection(c: Canvas) {
        if (selOp == SelOp.LASSO && lasso.size >= 4) {
            val path = Path()
            path.moveTo(lasso[0], lasso[1])
            var i = 2
            while (i + 1 < lasso.size) { path.lineTo(lasso[i], lasso[i + 1]); i += 2 }
            c.drawPath(path, selPaint)
        }
        editor.envelope?.let { env ->
            if (editor.hasSelection()) { drawEnvelope(c, env); return }
        }
        val q = selectionCorners() ?: return
        if (editor.pointEdit && editor.selection.size == 1) {
            val pts = editor.selectedStrokes().firstOrNull()?.let { editor.editablePoints(it) }
            if (pts != null) {
                val v = pts.copyOf()
                localToView().mapPoints(v)
                val r = 5 * density
                for (i in 0 until v.size / 2) c.drawRect(v[2 * i] - r, v[2 * i + 1] - r, v[2 * i] + r, v[2 * i + 1] + r, if (i == pointIdx && selOp == SelOp.POINT) cursorPaint else handlePaint)
                return
            }
        }
        val path = Path().apply { moveTo(q[0], q[1]); lineTo(q[2], q[3]); lineTo(q[4], q[5]); lineTo(q[6], q[7]); close() }
        c.drawPath(path, selPaint)
        val r = 7 * density
        for (k in 0 until 4) c.drawCircle(q[2 * k], q[2 * k + 1], r, handlePaint)
        val rh = rotateHandle(q)
        c.drawLine(q[8], q[9], rh[0], rh[1], selPaint)
        c.drawCircle(rh[0], rh[1], r * 1.2f, cursorPaint)
    }

    /** Grille de l'enveloppe 3 × 3 et ses neuf poignées. */
    private fun drawEnvelope(c: Canvas, env: com.pixelpro.anim.engine.Envelope) {
        val v = env.points.copyOf()
        localToView().mapPoints(v)
        // Bords et lignes médianes, tracés comme des courbes de Bézier quadratiques
        val path = Path()
        for (j in 0..2) {
            path.moveTo(v[6 * j], v[6 * j + 1])
            path.quadTo(v[6 * j + 2], v[6 * j + 3], v[6 * j + 4], v[6 * j + 5])
        }
        for (i in 0..2) {
            path.moveTo(v[2 * i], v[2 * i + 1])
            path.quadTo(v[2 * (3 + i)], v[2 * (3 + i) + 1], v[2 * (6 + i)], v[2 * (6 + i) + 1])
        }
        c.drawPath(path, selPaint)
        val r = 8 * density
        for (k in 0 until 9) c.drawCircle(v[2 * k], v[2 * k + 1], if (k == 4) r * 1.15f else r, if (k == envIdx) cursorPaint else handlePaint)
    }

    private fun drawPolyHint(c: Canvas) {
        val q = floatArrayOf(poly[0], poly[1])
        localToView().mapPoints(q)
        c.drawCircle(q[0], q[1], 9 * density, cursorPaint)
    }

    private fun renderCache(bmp: Bitmap) {
        val cc = Canvas(bmp)
        cc.drawColor(Theme.BG)
        val p = editor.project
        cc.save()
        cc.concat(viewM)
        cc.clipRect(0f, 0f, p.width.toFloat(), p.height.toFloat())
        opts.onion = editor.onion && !editor.playing
        opts.onionLayer = if (editor.onionAll) Renderer.Options.ALL else editor.layerIndex
        opts.onionPrev = editor.onionPrev
        opts.onionNext = editor.onionNext
        opts.onionFilter = editor.onionMarks
        opts.onionOutline = editor.onionOutline
        opts.drawBackground = true
        opts.showGuides = true
        opts.pixelated = zoomLevel() >= 3f
        renderer.renderFrame(cc, p, editor.frame, opts)
        cc.restore()
        val q = floatArrayOf(0f, 0f, p.width.toFloat(), 0f, p.width.toFloat(), p.height.toFloat(), 0f, p.height.toFloat())
        viewM.mapPoints(q)
        val path = Path().apply { moveTo(q[0], q[1]); lineTo(q[2], q[3]); lineTo(q[4], q[5]); lineTo(q[6], q[7]); close() }
        if (editor.gradePreview && !p.grade.isNeutral) {
            // Étalonnage en direct : seulement sur la feuille ; le fond autour est repeint s'il a été touché
            val rb = RectF(); path.computeBounds(rb, true)
            p.grade.apply(bmp, android.graphics.Rect(rb.left.toInt(), rb.top.toInt(), kotlin.math.ceil(rb.right).toInt(), kotlin.math.ceil(rb.bottom).toInt()))
            cc.save()
            cc.clipOutPath(path)
            cc.drawColor(Theme.BG)
            cc.restore()
        }
        cc.drawPath(path, borderPaint)
    }

    // ------------------------------------------------------------------ Gestes

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (editor.playing) host?.stopPlayback()
                val finger = e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                lastX = e.x; lastY = e.y
                moved = false
                if (editor.stylusOnly && finger) {
                    mode = Mode.PAN1
                } else {
                    mode = Mode.TOOL
                    downTime = e.eventTime
                    toolDown(e.x, e.y, pressureOf(e, -1))
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.pointerCount == 2) {
                    if (mode == Mode.TOOL && editor.tool == Tool.TRANSFORM && baseT != null && !editor.pivotMode) {
                        mode = Mode.TRANSFORM2
                        startTwo(e)
                    } else if (mode != Mode.VIEW && mode != Mode.TRANSFORM2) {
                        if (mode == Mode.TOOL) {
                            if (e.eventTime - downTime < 250) toolCancel() else toolUp(lastX, lastY)
                        }
                        mode = Mode.VIEW
                        startTwo(e)
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> when (mode) {
                Mode.TOOL -> {
                    if (hypot(e.x - downX, e.y - downY) > 10 * density) moved = true
                    for (h in 0 until e.historySize) toolMove(e.getHistoricalX(0, h), e.getHistoricalY(0, h), pressureOf(e, h))
                    toolMove(e.x, e.y, pressureOf(e, -1))
                    lastX = e.x; lastY = e.y
                    if (editor.tool == Tool.BRUSH) updateLive()
                    invalidate()
                }
                Mode.VIEW -> if (e.pointerCount >= 2) moveView(e)
                Mode.TRANSFORM2 -> if (e.pointerCount >= 2) moveTransform2(e)
                Mode.PAN1 -> {
                    viewM.postTranslate(e.x - lastX, e.y - lastY)
                    lastX = e.x; lastY = e.y
                    cacheDirty = true
                    invalidate()
                }
                else -> {}
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (mode == Mode.VIEW) snapViewRotation()
                if (mode == Mode.VIEW || mode == Mode.TRANSFORM2) mode = Mode.IGNORE
            }
            MotionEvent.ACTION_UP -> {
                if (mode == Mode.TOOL) toolUp(e.x, e.y)
                if (mode == Mode.TRANSFORM2) baseT = null
                mode = Mode.NONE
                cursorX = -1f
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (mode == Mode.TOOL) toolCancel()
                mode = Mode.NONE
                cursorX = -1f
                invalidate()
            }
        }
        return true
    }

    private fun pressureOf(e: MotionEvent, h: Int): Float {
        val type = e.getToolType(0)
        if (type != MotionEvent.TOOL_TYPE_STYLUS && type != MotionEvent.TOOL_TYPE_ERASER) return 1f
        val p = if (h < 0) e.pressure else e.getHistoricalPressure(0, h)
        return p.coerceIn(0.08f, 1.3f)
    }

    private fun startTwo(e: MotionEvent) {
        startM.set(viewM)
        startDist = max(1f, dist(e))
        startAngle = angle(e)
        startMidX = (e.getX(0) + e.getX(1)) / 2f
        startMidY = (e.getY(0) + e.getY(1)) / 2f
        if (mode == Mode.TRANSFORM2) editor.layer?.let { baseT = it.transformAt(editor.frame) }
    }

    private fun dist(e: MotionEvent) = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0))
    private fun angle(e: MotionEvent) =
        Math.toDegrees(atan2((e.getY(1) - e.getY(0)).toDouble(), (e.getX(1) - e.getX(0)).toDouble())).toFloat()

    private fun norm(a: Float): Float {
        var d = a
        while (d > 180f) d -= 360f
        while (d < -180f) d += 360f
        return d
    }

    /** Zoom, déplacement et rotation de la vue (2 doigts). */
    private fun moveView(e: MotionEvent) {
        var s = dist(e) / startDist
        val base = startM.mapRadius(1f)
        s = (base * s).coerceIn(MIN_ZOOM, MAX_ZOOM) / base
        val mx = (e.getX(0) + e.getX(1)) / 2f
        val my = (e.getY(0) + e.getY(1)) / 2f
        val da = norm(angle(e) - startAngle)
        viewM.set(startM)
        viewM.postScale(s, s, startMidX, startMidY)
        if (abs(da) > 8f) viewM.postRotate(da - 8f * Math.signum(da), startMidX, startMidY)
        viewM.postTranslate(mx - startMidX, my - startMidY)
        cacheDirty = true
        invalidate()
        onZoomChanged?.invoke(zoomLevel())
    }

    /** Rotation de vue proche de 0/90/180/270° : alignement automatique. */
    private fun snapViewRotation() {
        val v = FloatArray(9).also { viewM.getValues(it) }
        val rot = Math.toDegrees(atan2(v[Matrix.MSKEW_Y].toDouble(), v[Matrix.MSCALE_X].toDouble())).toFloat()
        val target = (rot / 90f).roundToInt() * 90f
        if (abs(rot - target) < 6f && rot != target) {
            viewM.postRotate(target - rot, width / 2f, height / 2f)
            cacheDirty = true
            invalidate()
        }
    }

    fun resetRotation() {
        resetView()
    }

    private fun moveTransform2(e: MotionEvent) {
        val l = editor.layer ?: return
        val base = baseT ?: return
        val s = dist(e) / startDist
        val da = norm(angle(e) - startAngle)
        val mx = (e.getX(0) + e.getX(1)) / 2f
        val my = (e.getY(0) + e.getY(1)) / 2f
        val v = viewVectorToParent(l, mx - startMidX, my - startMidY)
        l.transforms[editor.frame] = l.clampRotation(base.copy(
            tx = base.tx + v[0], ty = base.ty + v[1],
            rotation = base.rotation + da * (if (mirrored) -1f else 1f),
            sx = (base.sx * s).coerceIn(0.02f, 50f), sy = (base.sy * s).coerceIn(0.02f, 50f),
        ))
        editor.notifyChanged()
    }

    private fun viewVectorToParent(l: Layer, dx: Float, dy: Float): FloatArray {
        val inv = Matrix()
        parentToView(l, Matrix()).invert(inv)
        val v = floatArrayOf(dx, dy)
        inv.mapVectors(v)
        return v
    }

    // ------------------------------------------------------------------ Outils

    private fun computeToLocal(): Boolean = localToView().invert(toLocal)

    private fun local(x: Float, y: Float): FloatArray {
        tmpPts[0] = x; tmpPts[1] = y
        toLocal.mapPoints(tmpPts)
        return tmpPts
    }

    private fun checkDrawable(l: Layer): Boolean {
        val msg = when {
            l.type == LayerType.IMAGE -> "Calque image : utilisez l'outil Transformer, ou choisissez un calque de dessin"
            l.type == LayerType.CAMERA -> "Calque caméra : utilisez l'outil Transformer pour cadrer"
            l.type == LayerType.PARTICLES -> "Calque de particules : réglez-le dans ses propriétés (appui long sur son nom)"
            l.locked -> "Calque verrouillé 🔒 (appui long sur son nom pour le déverrouiller)"
            !l.visible -> "Calque masqué : réaffichez-le pour dessiner"
            else -> null
        }
        if (msg != null) host?.toast(msg)
        return msg == null
    }

    private fun strokeColor(): Int =
        (editor.color and 0x00FFFFFF) or ((editor.opacity * 255).toInt().coerceIn(1, 255) shl 24)

    private fun color2(): Int = (editor.color2 and 0x00FFFFFF) or ((editor.opacity * 255).toInt().coerceIn(1, 255) shl 24)

    /** Crayon pixel actif : dessin et gomme calés sur la grille des pixels. */
    private val pixelMode get() = editor.brushStyle == com.pixelpro.anim.model.BrushStyle.PIXEL

    /** Rayon de la gomme (unités du calque). En mode pixel : exactement la largeur du carré (1 px = 1 pixel). */
    private fun eraserRadiusLocal() =
        if (pixelMode) com.pixelpro.anim.engine.PixelBrush.size(editor.brushSize) / 2f - 0.01f
        else max(editor.brushSize, 0.5f)

    private var lastEX = 0f
    private var lastEY = 0f

    /** Gomme le long du segment parcouru depuis le dernier point : pas de trou quand le doigt va vite. */
    private fun eraseTo(lx: Float, ly: Float) {
        val d = hypot(lx - lastEX, ly - lastEY)
        val step = max(0.35f, eraserRadiusLocal() * 0.5f)
        val n = kotlin.math.min(80, kotlin.math.ceil(d / step).toInt())
        val x0 = lastEX; val y0 = lastEY
        for (k in 1..n) eraseAt(x0 + (lx - x0) * k / n, y0 + (ly - y0) * k / n)
        if (n == 0) eraseAt(lx, ly)
        lastEX = lx; lastEY = ly
    }

    /** Niveau de zoom : pixels d'écran par pixel de la feuille (1 = 100 %). */
    fun zoomLevel(): Float = viewM.mapRadius(1f)

    /** Appelé quand le zoom change (pastille « 100 % »). */
    var onZoomChanged: ((Float) -> Unit)? = null

    /** Zoom exact autour du centre de la vue (ou d'un point donné). */
    fun zoomTo(z: Float, sx: Float = width / 2f, sy: Float = height / 2f) {
        if (width == 0) return
        if (!fitted) fit()
        val k = z.coerceIn(MIN_ZOOM, MAX_ZOOM) / zoomLevel()
        viewM.postScale(k, k, sx, sy)
        cacheDirty = true
        invalidate()
        onZoomChanged?.invoke(zoomLevel())
    }

    private fun toolDown(x: Float, y: Float, pr0: Float) {
        val l = editor.layer
        if (l == null) { mode = Mode.IGNORE; return }
        downX = x; downY = y
        axisDrag = editor.symmetry != 0 && editor.symAxisEdit && editor.tool in symTools
        if (axisDrag) {
            val rh = axisRotateHandle()
            axisRotate = rh != null && hypot(x - rh[0], y - rh[1]) < 26 * density
            if (!axisRotate) dragAxis(x, y)
            return
        }
        rawX = x; rawY = y
        speedP = 0.85f
        val pr = if (pr0 == 1f && editor.speedPressure && editor.tool == Tool.BRUSH) speedP else pr0
        if (editor.tool == Tool.ERASER && editor.eraserColor) {
            // Gomme couleur : un toucher = une couleur effacée
            mode = Mode.IGNORE
            if (!computeToLocal()) return
            val lp = local(x, y)
            val r = 4f * density / viewM.mapRadius(1f)
            host?.toast(editor.eraseColorAt(lp[0], lp[1], r))
            return
        }
        when (val t = editor.tool) {
            Tool.TRANSFORM -> {
                if (editor.poseMode) { poseDown(x, y); return }
                if (l.locked) { host?.toast("Calque verrouillé 🔒"); mode = Mode.IGNORE; return }
                editor.checkpoint()
                defIdx = if (editor.pivotMode) -1 else deformerHandleAt(l, x, y)
                if (defIdx >= 0) return
                baseT = l.transformAt(editor.frame)
                if (editor.pivotMode) setPivotAt(l, x, y)
            }
            Tool.PICKER -> if (!computeToLocal()) mode = Mode.IGNORE
            Tool.SELECT -> {
                if (!checkDrawable(l) || !computeToLocal()) { mode = Mode.IGNORE; return }
                selectDown(x, y)
            }
            Tool.BONE -> {
                val ok = !l.locked && (l.type == LayerType.VECTOR || l.type == LayerType.IMAGE)
                if (!ok) host?.toast("Os : choisissez un calque de dessin ou un personnage importé (non verrouillé)")
                if (!ok || !computeToLocal()) { mode = Mode.IGNORE; return }
                boneDown(l, x, y)
            }
            else -> {
                if (!checkDrawable(l) || !computeToLocal()) { mode = Mode.IGNORE; return }
                val lp = local(x, y)
                when (t) {
                    Tool.BRUSH -> {
                        pts.clear(); prs.clear()
                        smX = lp[0]; smY = lp[1]
                        if (pixelMode) { smX = com.pixelpro.anim.engine.PixelBrush.snap(smX); smY = com.pixelpro.anim.engine.PixelBrush.snap(smY) }
                        pts.add(smX); pts.add(smY); prs.add(pr)
                        hasPressure = pr != 1f
                        updateLive()
                        invalidate()
                    }
                    Tool.LINE, Tool.RECT, Tool.ELLIPSE -> { shapeX0 = lp[0]; shapeY0 = lp[1]; live = null }
                    Tool.ERASER -> {
                        erasedOnce = false
                        eraseTrail.clear()
                        cursorX = x; cursorY = y
                        var ex = lp[0]; var ey = lp[1]
                        if (pixelMode) { ex = com.pixelpro.anim.engine.PixelBrush.snap(ex); ey = com.pixelpro.anim.engine.PixelBrush.snap(ey) }
                        lastEX = ex; lastEY = ey
                        eraseAt(ex, ey)
                    }
                    Tool.POLYLINE -> updatePolyLive(lp[0], lp[1])
                    Tool.CUTTER -> { cutOnce = false; cursorX = x; cursorY = y; cutAtView(x, y) }
                    else -> {}
                }
            }
        }
    }

    private fun toolMove(x: Float, y: Float, pr0: Float) {
        if (axisDrag) { dragAxis(x, y); return }
        var pr = pr0
        if (pr0 == 1f && editor.speedPressure && editor.tool == Tool.BRUSH) {
            // Doigt : la vitesse remplace la pression (rapide = fin et léger)
            val d = hypot(x - rawX, y - rawY)
            val target = (1f - d / (30f * density)).coerceIn(0.15f, 1f)
            speedP += (target - speedP) * 0.35f
            pr = speedP
        }
        rawX = x; rawY = y
        when (editor.tool) {
            Tool.CUTTER -> { cursorX = x; cursorY = y; cutAtView(x, y) }
            Tool.BRUSH -> {
                val lp = local(x, y)
                if (pixelMode) {
                    // Crayon pixel : pas de lissage, un point par pixel nouveau
                    val sx = com.pixelpro.anim.engine.PixelBrush.snap(lp[0]); val sy = com.pixelpro.anim.engine.PixelBrush.snap(lp[1])
                    if (sx == pts[pts.size - 2] && sy == pts[pts.size - 1]) return
                    pts.add(sx); pts.add(sy); prs.add(1f)
                    updateLive(); invalidate()
                    return
                }
                val k = 1f - editor.smoothing * 0.85f
                smX += (lp[0] - smX) * k
                smY += (lp[1] - smY) * k
                if (hypot(smX - pts[pts.size - 2], smY - pts[pts.size - 1]) < 0.6f) return
                pts.add(smX); pts.add(smY); prs.add(pr)
                if (pr != 1f) hasPressure = true
            }
            Tool.LINE, Tool.RECT, Tool.ELLIPSE -> {
                val lp = local(x, y)
                var ex = lp[0]; var ey = lp[1]
                if (editor.tool == Tool.LINE && editor.perspective > 0 && editor.perspectiveSnap) {
                    // Accroche calculée en coordonnées de scène puis ramenée dans le calque
                    val lm = Matrix(); editor.layer?.let { editor.project.layerMatrix(it, editor.frame, lm) }
                    val q = floatArrayOf(shapeX0, shapeY0, ex, ey); lm.mapPoints(q)
                    val sn = snapPerspective(q[0], q[1], q[2], q[3])
                    val inv = Matrix(); lm.invert(inv)
                    inv.mapPoints(sn)
                    ex = sn[0]; ey = sn[1]
                }
                live = Stroke(shapeKind(), floatArrayOf(shapeX0, shapeY0, ex, ey), null, strokeColor(), editor.brushSize, style = editor.brushStyle)
            }
            Tool.POLYLINE -> { val lp = local(x, y); updatePolyLive(lp[0], lp[1]) }
            Tool.ERASER -> {
                cursorX = x; cursorY = y
                val lp = local(x, y)
                if (pixelMode) {
                    // Gomme pixel : on passe par le centre de chaque pixel traversé
                    val tx = com.pixelpro.anim.engine.PixelBrush.snap(lp[0]); val ty = com.pixelpro.anim.engine.PixelBrush.snap(lp[1])
                    if (tx != lastEX || ty != lastEY) {
                        com.pixelpro.anim.engine.PixelBrush.cells(floatArrayOf(lastEX, lastEY, tx, ty)) { cx, cy ->
                            val px = cx + 0.5f; val py = cy + 0.5f
                            if (px != lastEX || py != lastEY) eraseAt(px, py)
                        }
                        lastEX = tx; lastEY = ty
                    }
                } else eraseTo(lp[0], lp[1])
            }
            Tool.SELECT -> selectMove(x, y)
            Tool.BONE -> editor.layer?.let { boneMove(it, x, y) }
            Tool.TRANSFORM -> {
                if (editor.poseMode) { poseMove(x, y); return }
                val l = editor.layer ?: return
                if (defIdx >= 0) { val lp = localPoint(x, y); editor.moveDeformerPoint(defIdx, lp[0], lp[1]); return }
                if (editor.pivotMode) { setPivotAt(l, x, y); return }
                val base = baseT ?: return
                val v = viewVectorToParent(l, x - downX, y - downY)
                l.transforms[editor.frame] = base.copy(tx = base.tx + v[0], ty = base.ty + v[1])
                editor.notifyChanged()
            }
            else -> {}
        }
    }

    private fun shapeKind() = when (editor.tool) {
        Tool.LINE -> ShapeKind.LINE
        Tool.RECT -> ShapeKind.RECT
        else -> ShapeKind.ELLIPSE
    }

    private fun updateLive() {
        if (pts.size < 2) return
        live = Stroke(ShapeKind.FREEHAND, pts.toArray(), if (hasPressure && !pixelMode) prs.toArray() else null, strokeColor(),
            if (pixelMode) com.pixelpro.anim.engine.PixelBrush.size(editor.brushSize).toFloat() else editor.brushSize, style = editor.brushStyle,
            pressureFx = editor.pressureFx)
    }

    private fun toolUp(x: Float, y: Float) {
        if (axisDrag) { axisDrag = false; invalidate(); return }
        when (editor.tool) {
            Tool.BRUSH -> {
                val lp = local(x, y)
                if (pixelMode) { lp[0] = com.pixelpro.anim.engine.PixelBrush.snap(lp[0]); lp[1] = com.pixelpro.anim.engine.PixelBrush.snap(lp[1]) }
                if (hypot(lp[0] - pts[pts.size - 2], lp[1] - pts[pts.size - 1]) > (if (pixelMode) 0.5f else 0.6f)) {
                    pts.add(lp[0]); pts.add(lp[1]); prs.add(prs[prs.size - 1])
                }
                updateLive()
                live?.let { commit(it) }
            }
            Tool.LINE, Tool.RECT, Tool.ELLIPSE -> live?.let { s ->
                if (hypot(s.points[2] - s.points[0], s.points[3] - s.points[1]) > 1.5f) commit(s)
            }
            Tool.POLYLINE -> { val lp = local(x, y); polyTap(lp[0], lp[1], x, y) }
            Tool.FILL -> if (!moved) { val lp = local(x, y); fillAt(lp[0], lp[1]) }
            Tool.PICKER -> if (!moved) { val lp = local(x, y); pickAt(lp[0], lp[1]) }
            Tool.TEXT -> if (!moved) { val lp = local(x, y); textAt(lp[0], lp[1]) }
            Tool.STAMP -> if (!moved) {
                val lp = local(x, y)
                if (!editor.stamp(lp[0], lp[1])) host?.toast("Presse-papiers vide : sélectionnez des traits puis « Copier »")
            }
            Tool.SELECT -> selectUp(x, y)
            Tool.BONE -> boneUp()
            Tool.TRANSFORM -> { baseT = null; defIdx = -1; poseLayer = null }
            Tool.ERASER -> { cursorX = -1f; finishErase() }
            Tool.CUTTER -> cursorX = -1f
        }
        if (editor.tool != Tool.POLYLINE) live = null
        invalidate()
    }

    private fun toolCancel() {
        axisDrag = false
        if (editor.tool != Tool.POLYLINE) live = null
        cursorX = -1f
        selOp = SelOp.NONE
        lasso.clear()
        if (editor.tool != Tool.TRANSFORM) baseT = null
        invalidate()
    }

    /** Options du pinceau portées par le trait : invisible, empreintes du pinceau texturé. */
    private fun decorate(s: Stroke): Stroke =
        if (s.kind == ShapeKind.TEXT) s
        else s.copy(invisible = editor.invisibleLine, scatter = editor.brushScatter, stamps = editor.brushStamps, grain = editor.brushGrain)

    private fun commit(s: Stroke) {
        editor.checkpoint()
        val d = editor.drawingForEdit() ?: return
        for (st in withSymmetry(s)) d.strokes.add(decorate(st).copy(art = editor.currentArt))
        editor.notifyChanged()
    }

    // ---- Outil Couper

    private fun cutAtView(x: Float, y: Float) {
        val lp = local(x, y)
        val r = toLocal.mapRadius(10f * density)
        if (editor.cutAt(lp[0], lp[1], r, saveUndo = !cutOnce)) cutOnce = true
    }

    // ---- Symétrie de dessin

    /** Glisser l'axe de symétrie (mode « Déplacer l'axe ») ; depuis la poignée ronde, l'axe pivote. */
    private fun dragAxis(x: Float, y: Float) {
        val inv = Matrix()
        if (!viewM.invert(inv)) return
        val q = floatArrayOf(x, y); inv.mapPoints(q)
        val p = editor.project
        if (axisRotate) {
            val dx = q[0] - p.width * editor.symX; val dy = q[1] - p.height * editor.symY
            if (hypot(dx, dy) < 1f) return
            var a = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat() - (if (editor.symmetry == 2) 0f else 90f)
            while (a > 90f) a -= 180f
            while (a < -90f) a += 180f
            editor.setSymmetryAngle(a)
            return
        }
        // Axe droit : seule la composante utile change ; axe incliné : le point d'appui suit le doigt
        val straight = editor.symAngle == 0f
        val fx = if (straight && editor.symmetry == 2) editor.symX else q[0] / p.width
        val fy = if (straight && editor.symmetry == 1) editor.symY else q[1] / p.height
        editor.setSymmetryAxis(fx, fy)
    }

    /** Direction (page) de l'axe principal : vertical incliné, ou horizontal incliné en mode 2. */
    private fun axisDir(horizontal: Boolean): FloatArray {
        val r = Math.toRadians(editor.symAngle.toDouble())
        val c = kotlin.math.cos(r).toFloat(); val sn = kotlin.math.sin(r).toFloat()
        return if (horizontal) floatArrayOf(c, sn) else floatArrayOf(-sn, c)
    }

    /** Poignée de rotation de l'axe (coordonnées de la vue), en mode « Déplacer l'axe ». */
    private fun axisRotateHandle(): FloatArray? {
        if (editor.symmetry == 0 || !editor.symAxisEdit) return null
        val p = editor.project
        val d = axisDir(editor.symmetry == 2)
        val k = 1f / viewM.mapRadius(1f)
        val len = 64f * density * k
        val q = floatArrayOf(p.width * editor.symX + d[0] * len, p.height * editor.symY + d[1] * len)
        viewM.mapPoints(q)
        return q
    }

    private val symTools = setOf(Tool.BRUSH, Tool.LINE, Tool.POLYLINE, Tool.RECT, Tool.ELLIPSE)

    /**
     * Miroir dans le repère du calque actif (le dessin est stocké dans ce repère) :
     * symétrie autour de l'axe incliné de la page, ramenée au calque (calque → page → miroir → calque).
     */
    private fun mirrorMatrix(sx: Float, sy: Float): Matrix {
        val p = editor.project
        val ax = p.width * editor.symX; val ay = p.height * editor.symY
        val page = Matrix().apply {
            setRotate(-editor.symAngle, ax, ay)
            postScale(sx, sy, ax, ay)
            postRotate(editor.symAngle, ax, ay)
        }
        val l = editor.layer ?: return page
        val lm = Matrix(); p.layerMatrix(l, editor.frame, lm)
        val inv = Matrix()
        if (!lm.invert(inv)) return page
        return Matrix(lm).apply { postConcat(page); postConcat(inv) }
    }

    /** Le trait et ses copies symétriques (verticale, horizontale ou double, axe éventuellement incliné). */
    fun withSymmetry(s: Stroke): List<Stroke> {
        val mode = editor.symmetry
        if (mode == 0 || editor.tool !in symTools || s.kind == ShapeKind.TEXT) return listOf(s)
        val out = arrayListOf(s)
        if (mode == 1 || mode == 3) out += s.transformed(mirrorMatrix(-1f, 1f))
        if (mode == 2 || mode == 3) out += s.transformed(mirrorMatrix(1f, -1f))
        if (mode == 3) out += s.transformed(mirrorMatrix(-1f, -1f))
        return out
    }

    private val symHandle = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val symPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xCC1F6FEB.toInt()
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 7f), 0f)
    }

    private fun drawSymmetryGuides(c: Canvas) {
        val p = editor.project
        val w = p.width.toFloat(); val h = p.height.toFloat()
        c.save()
        c.concat(viewM)
        val k = 1f / viewM.mapRadius(1f)
        symPaint.strokeWidth = 1.5f * density * k
        symPaint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f * density * k, 7f * density * k), 0f)
        val cx = w * editor.symX; val cy = h * editor.symY
        val far = (w + h) * 2f
        c.save()
        c.clipRect(0f, 0f, w, h)
        for (horiz in listOf(false, true)) {
            if (horiz && editor.symmetry == 1 || !horiz && editor.symmetry == 2) continue
            val d = axisDir(horiz)
            c.drawLine(cx - d[0] * far, cy - d[1] * far, cx + d[0] * far, cy + d[1] * far, symPaint)
        }
        c.restore()
        if (editor.symAxisEdit) {
            // Poignées : centre (déplacer) et rond au bout de l'axe (faire pivoter)
            symHandle.color = 0xFF1F6FEB.toInt()
            c.drawCircle(cx, cy, 11f * density * k, symHandle)
            symHandle.color = 0xFFFFFFFF.toInt()
            c.drawCircle(cx, cy, 5f * density * k, symHandle)
            val d = axisDir(editor.symmetry == 2)
            val len = 64f * density * k
            val hx = cx + d[0] * len; val hy = cy + d[1] * len
            symPaint.pathEffect = null
            c.drawLine(cx, cy, hx, hy, symPaint)
            symHandle.color = 0xFFFFFFFF.toInt()
            c.drawCircle(hx, hy, 10f * density * k, symHandle)
            c.drawCircle(hx, hy, 10f * density * k, symPaint)
            symHandle.color = 0xFF1F6FEB.toInt()
            c.drawCircle(hx, hy, 3.5f * density * k, symHandle)
        }
        c.restore()
    }

    // ---- Polyligne

    private fun polyStroke(extraX: Float? = null, extraY: Float? = null): Stroke? {
        val arr = poly.toArray().let { if (extraX != null) it + floatArrayOf(extraX, extraY!!) else it }
        if (arr.size < 4) return null
        return Stroke(ShapeKind.POLYLINE, arr, null, strokeColor(), editor.brushSize, style = editor.brushStyle)
    }

    private fun updatePolyLive(lx: Float, ly: Float) {
        live = if (poly.size >= 2) polyStroke(lx, ly) else null
    }

    private fun polyTap(lx: Float, ly: Float, vx: Float, vy: Float) {
        if (poly.size >= 6) {
            val q = floatArrayOf(poly[0], poly[1])
            localToView().mapPoints(q)
            if (hypot(q[0] - vx, q[1] - vy) < 16 * density) {
                poly.add(poly[0]); poly.add(poly[1])
                finishPolyline()
                return
            }
        }
        poly.add(lx); poly.add(ly)
        live = polyStroke()
        if (poly.size == 2) host?.toast("Point posé. Continuez, touchez le premier point pour fermer, ou « ✓ Terminer ».")
    }

    /** Valide la polyligne en cours (appelé aussi au changement d'outil). */
    fun finishPolyline(): Boolean {
        val s = polyStroke()
        poly.clear()
        live = null
        if (s != null) { commit(s); return true }
        invalidate()
        return false
    }

    // ---- Texte

    private fun textAt(lx: Float, ly: Float) {
        val d = editor.layer?.drawingAt(editor.frame)
        val idx = d?.strokes?.indices?.reversed()?.firstOrNull { d.strokes[it].kind == ShapeKind.TEXT && d.strokes[it].containsPoint(lx, ly) } ?: -1
        host?.onTextRequest(lx, ly, idx)
    }

    // ---- Sélection

    private fun selectDown(x: Float, y: Float) {
        selOp = SelOp.LASSO
        lasso.clear()
        lasso.add(x); lasso.add(y)
        val env = editor.envelope
        if (env != null && editor.hasSelection()) {
            val v = env.points.copyOf()
            localToView().mapPoints(v)
            var best = Float.MAX_VALUE
            for (k in 0 until 9) {
                val d = hypot(v[2 * k] - x, v[2 * k + 1] - y)
                if (d < best) { best = d; envIdx = k }
            }
            if (best < 26 * density) {
                editor.checkpoint()
                selOp = SelOp.ENVELOPE
                val lp = local(x, y)
                selDownLX = lp[0] - env.points[2 * envIdx]; selDownLY = lp[1] - env.points[2 * envIdx + 1]
            }
            return
        }
        if (editor.pointEdit && editor.selection.size == 1) {
            val st = editor.selectedStrokes().firstOrNull()
            val pts = st?.let { editor.editablePoints(it) }
            if (pts != null) {
                val q = pts.copyOf()
                localToView().mapPoints(q)
                var best = Float.MAX_VALUE
                for (i in 0 until q.size / 2) {
                    val d = hypot(q[2 * i] - x, q[2 * i + 1] - y)
                    if (d < best) { best = d; pointIdx = i }
                }
                if (best < 24 * density) {
                    editor.checkpoint()
                    selOp = SelOp.POINT
                    return
                }
            }
        }
        val q = selectionCorners() ?: return
        val rh = rotateHandle(q)
        val b = editor.selectionBounds() ?: return
        val lp = local(x, y)
        selDownLX = lp[0]; selDownLY = lp[1]
        selCenterX = b.centerX(); selCenterY = b.centerY()
        val near = 22 * density
        selOp = when {
            hypot(x - rh[0], y - rh[1]) < near -> SelOp.ROTATE
            (0 until 4).any { hypot(x - q[2 * it], y - q[2 * it + 1]) < near } -> SelOp.SCALE
            b.contains(lp[0], lp[1]) -> SelOp.MOVE
            else -> SelOp.LASSO
        }
        if (selOp != SelOp.LASSO) {
            editor.checkpoint()
            selBase = editor.selectedStrokes()
        }
    }

    private fun selectMove(x: Float, y: Float) {
        when (selOp) {
            SelOp.LASSO -> { lasso.add(x); lasso.add(y) }
            SelOp.POINT -> { val lp = local(x, y); editor.movePoint(editor.selection.first(), pointIdx, lp[0], lp[1]) }
            SelOp.ENVELOPE -> { val lp = local(x, y); editor.moveEnvelopePoint(envIdx, lp[0] - selDownLX, lp[1] - selDownLY) }
            SelOp.MOVE, SelOp.ROTATE, SelOp.SCALE -> {
                val lp = local(x, y)
                val m = Matrix()
                when (selOp) {
                    SelOp.MOVE -> m.setTranslate(lp[0] - selDownLX, lp[1] - selDownLY)
                    SelOp.ROTATE -> {
                        val a0 = atan2(selDownLY - selCenterY, selDownLX - selCenterX)
                        val a1 = atan2(lp[1] - selCenterY, lp[0] - selCenterX)
                        m.setRotate(Math.toDegrees((a1 - a0).toDouble()).toFloat(), selCenterX, selCenterY)
                    }
                    else -> {
                        val d0 = max(1f, hypot(selDownLX - selCenterX, selDownLY - selCenterY))
                        val k = (hypot(lp[0] - selCenterX, lp[1] - selCenterY) / d0).coerceIn(0.02f, 50f)
                        m.setScale(k, k, selCenterX, selCenterY)
                    }
                }
                editor.replaceSelectedStrokes(selBase.map { it.transformed(m) })
            }
            SelOp.NONE -> {}
        }
    }

    private fun selectUp(x: Float, y: Float) {
        val d = editor.layer?.drawingAt(editor.frame)
        if (selOp == SelOp.LASSO && d != null) {
            if (!moved) {
                val lp = local(x, y)
                val idx = d.strokes.indices.reversed().firstOrNull { d.strokes[it].hitTest(lp[0], lp[1], 8f / viewM.mapRadius(1f)) }
                if (idx != null) editor.setSelection(listOf(idx)) else { editor.clearSelection(); editor.notifyChanged() }
            } else if (lasso.size >= 6) {
                val path = Path()
                val q = lasso.toArray()
                toLocal.mapPoints(q)
                path.moveTo(q[0], q[1])
                var i = 2
                while (i + 1 < q.size) { path.lineTo(q[i], q[i + 1]); i += 2 }
                path.close()
                val rb = RectF(); path.computeBounds(rb, true)
                val reg = Region()
                reg.setPath(path, Region(rb.left.toInt() - 1, rb.top.toInt() - 1, rb.right.toInt() + 1, rb.bottom.toInt() + 1))
                val hits = d.strokes.indices.filter { i2 ->
                    val o = d.strokes[i2].outline()
                    val b = d.strokes[i2].bounds()
                    reg.contains(b.centerX().roundToInt(), b.centerY().roundToInt()) ||
                        (0 until o.size / 2).any { k -> !o[2 * k].isNaN() && reg.contains(o[2 * k].roundToInt(), o[2 * k + 1].roundToInt()) }
                }
                editor.setSelection(hits)
                if (hits.isEmpty()) host?.toast("Aucun trait dans la zone entourée")
            }
        }
        selOp = SelOp.NONE
        envIdx = -1
        lasso.clear()
        selBase = emptyList()
    }

    // ---- Pivot

    /**
     * Centre de cercle d'articulation le plus proche (calque, parent et enfants), en coordonnées de la vue :
     * le pivot s'y aimante, comme le petit point central de la méthode des articulations rondes.
     */
    private fun jointCenterNear(l: Layer, x: Float, y: Float): FloatArray? {
        val p = editor.project
        var best: FloatArray? = null; var bd = 22 * density
        val m = Matrix()
        for (o in p.layers) {
            if (o !== l && o.id != l.parentId && o.parentId != l.id) continue
            if (o.type != LayerType.VECTOR || !o.visible) continue
            val d = p.drawingFor(o, editor.frame) ?: continue
            p.layerMatrix(o, editor.frame, m); m.postConcat(viewM)
            for (st in d.strokes) {
                if (st.kind != ShapeKind.ELLIPSE) continue
                val b = st.bounds()
                val q = floatArrayOf(b.centerX(), b.centerY()); m.mapPoints(q)
                val dd = hypot(q[0] - x, q[1] - y)
                if (dd < bd) { bd = dd; best = q }
            }
        }
        return best
    }

    private fun setPivotAt(l: Layer, x0: Float, y0: Float) {
        if (l.type == LayerType.CAMERA) return
        val snap = jointCenterNear(l, x0, y0)
        val x = snap?.get(0) ?: x0
        val y = snap?.get(1) ?: y0
        val inv = Matrix()
        parentToView(l, Matrix()).invert(inv)
        val q = floatArrayOf(x, y)
        inv.mapPoints(q)
        val t = l.transformAt(editor.frame)
        l.pivotX = q[0] - t.tx
        l.pivotY = q[1] - t.ty
        editor.notifyChanged()
    }

    // ---- Gomme, remplissage, pipette

    private val eraseTrail = FloatList()

    private fun eraseAt(lx: Float, ly: Float) {
        val l = editor.layer ?: return
        val d = l.drawingAt(editor.frame) ?: return
        val r = eraserRadiusLocal()
        var changed = false
        if (editor.eraserWhole) {
            var i = d.strokes.size - 1
            while (i >= 0) {
                if (d.strokes[i].hitTest(lx, ly, r)) {
                    if (!erasedOnce) { editor.checkpoint(); erasedOnce = true }
                    d.strokes.removeAt(i)
                    changed = true
                }
                i--
            }
        } else {
            // Gomme précise : les traits sont coupés sous la gomme ; les zones peintes sont trouées au relâcher
            eraseTrail.add(lx); eraseTrail.add(ly)
            var i = d.strokes.size - 1
            while (i >= 0) {
                val res = com.pixelpro.anim.engine.Eraser.eraseLine(d.strokes[i], lx, ly, r)
                if (res != null) {
                    if (!erasedOnce) { editor.checkpoint(); erasedOnce = true }
                    d.strokes.removeAt(i)
                    d.strokes.addAll(i, res)
                    changed = true
                }
                i--
            }
        }
        if (changed) { editor.clearSelection(); editor.notifyChanged() } else invalidate()
    }

    /** Fin du geste de gomme précise : trouer les zones peintes et formes remplies traversées. */
    private fun finishErase() {
        val trail = eraseTrail.toArray()
        eraseTrail.clear()
        if (editor.eraserWhole || trail.isEmpty()) return
        val l = editor.layer ?: return
        val d = l.drawingAt(editor.frame) ?: return
        val r = eraserRadiusLocal()
        val tb = RectF(trail[0], trail[1], trail[0], trail[1])
        var k = 0
        while (k + 1 < trail.size) { tb.union(trail[k], trail[k + 1]); k += 2 }
        tb.inset(-r, -r)
        var changed = false
        var i = d.strokes.size - 1
        while (i >= 0) {
            var s = d.strokes[i]
            if (s.fillColor != null && s.kind != ShapeKind.REGION && s.isClosable && RectF.intersects(s.bounds(), tb)) {
                val parts = com.pixelpro.anim.engine.Eraser.splitFill(s)
                if (parts.size == 2) {
                    val res = com.pixelpro.anim.engine.Eraser.eraseRegion(parts[0], trail, r)
                    if (res != null) {
                        if (!erasedOnce) { editor.checkpoint(); erasedOnce = true }
                        d.strokes.removeAt(i)
                        d.strokes.addAll(i, res + parts[1])
                        changed = true
                    }
                }
            } else if (s.kind == ShapeKind.REGION) {
                val res = com.pixelpro.anim.engine.Eraser.eraseRegion(s, trail, r)
                if (res != null) {
                    if (!erasedOnce) { editor.checkpoint(); erasedOnce = true }
                    d.strokes.removeAt(i)
                    d.strokes.addAll(i, res)
                    changed = true
                }
            }
            i--
        }
        if (changed) { editor.clearSelection(); editor.notifyChanged() }
    }

    private fun applyFillStyle(s: Stroke): Stroke =
        s.copy(fillColor = strokeColor(), fillType = editor.fillType, fillColor2 = if (editor.fillType == com.pixelpro.anim.model.FillType.SOLID) null else color2())

    private fun fillAt(lx: Float, ly: Float) {
        val l = editor.layer ?: return
        val d = l.drawingAt(editor.frame)
        if (d == null) { host?.toast("Dessinez d'abord des contours sur cette image"); return }
        val mode = editor.fillMode
        // 1. Zone déjà peinte : changer sa couleur (ou la retirer)
        val region = d.strokes.indices.reversed().firstOrNull { d.strokes[it].kind == ShapeKind.REGION && d.strokes[it].containsPoint(lx, ly) }
        if (region != null) {
            when (mode) {
                com.pixelpro.anim.editor.FillMode.UNPAINTED -> { host?.toast("Zone déjà peinte (mode « Zones vides »)"); return }
                com.pixelpro.anim.editor.FillMode.UNPAINT -> { editor.checkpoint(); d.strokes.removeAt(region) }
                else -> { editor.checkpoint(); d.strokes[region] = applyFillStyle(d.strokes[region]) }
            }
            editor.notifyChanged()
            return
        }
        // Forme fermée déjà remplie (rectangle, ellipse…)
        val filledShape = d.strokes.indices.reversed().firstOrNull {
            val s = d.strokes[it]
            s.kind != ShapeKind.TEXT && s.kind != ShapeKind.REGION && s.fillColor != null && s.containsPoint(lx, ly)
        }
        when (mode) {
            com.pixelpro.anim.editor.FillMode.UNPAINT -> {
                if (filledShape == null) { host?.toast("Rien à dépeindre ici"); return }
                editor.checkpoint()
                d.strokes[filledShape] = d.strokes[filledShape].copy(fillColor = null, fillColor2 = null)
                editor.notifyChanged()
                return
            }
            com.pixelpro.anim.editor.FillMode.REPAINT -> {
                if (filledShape == null) { host?.toast("Mode « Repeindre » : touchez une zone déjà peinte"); return }
                editor.checkpoint()
                d.strokes[filledShape] = applyFillStyle(d.strokes[filledShape])
                editor.notifyChanged()
                return
            }
            com.pixelpro.anim.editor.FillMode.UNPAINTED -> if (filledShape != null && !enclosesOtherLineAt(d.strokes, filledShape, lx, ly)) {
                host?.toast("Zone déjà peinte (mode « Zones vides »)"); return
            }
            else -> {}
        }
        // 2. Forme fermée unique (rectangle, ellipse, tracé refermé)
        val single = d.strokes.indices.reversed().firstOrNull {
            val s = d.strokes[it]
            s.kind != ShapeKind.TEXT && s.kind != ShapeKind.REGION && s.containsPoint(lx, ly)
        }
        val fillSingle = {
            editor.checkpoint()
            d.strokes[single!!] = applyFillStyle(d.strokes[single])
            editor.notifyChanged()
        }
        if (single != null && !enclosesOtherLineAt(d.strokes, single, lx, ly)) { fillSingle(); return }
        // 3. Zone délimitée par plusieurs traits (avec fermeture des trous)
        val res = RegionFill.fill(d.strokes, lx, ly, editor.fillGap)
        val pts = res.points
        if ((pts == null || pts.isEmpty()) && single != null) { fillSingle(); return }
        if (pts == null || pts.isEmpty()) {
            host?.toast(
                when (res.failure) {
                    RegionFill.Failure.ON_LINE -> "Touchez l'intérieur de la zone, pas le trait"
                    else -> "Zone non fermée : refermez le contour ou augmentez « Fermer les trous »"
                }
            )
            return
        }
        editor.checkpoint()
        val st = Stroke(ShapeKind.REGION, pts, null, 0, 0f, strokeColor())
        d.strokes.add(0, applyFillStyle(st).copy(art = com.pixelpro.anim.model.Art.COLOUR))
        editor.clearSelection()
        editor.notifyChanged()
    }

    /** Une autre ligne traverse-t-elle la forme près du point ? (alors on peint la zone, pas toute la forme) */
    private fun enclosesOtherLineAt(strokes: List<Stroke>, idx: Int, x: Float, y: Float): Boolean {
        val outer = strokes[idx]
        return strokes.indices.any { j ->
            j != idx && strokes[j].hasLine && strokes[j].kind != ShapeKind.TEXT &&
                outer.bounds().contains(strokes[j].bounds().centerX(), strokes[j].bounds().centerY()) &&
                (strokes[j].containsPoint(x, y) || lineSeparates(strokes[j], outer, x, y))
        }
    }

    private fun lineSeparates(line: Stroke, outer: Stroke, x: Float, y: Float): Boolean {
        // Une ligne ouverte qui coupe la forme : test simple par la boîte englobante
        if (line.isClosable && line.kind != ShapeKind.FREEHAND) return false
        val b = line.bounds()
        val ob = outer.bounds()
        return b.width() > ob.width() * 0.5f || b.height() > ob.height() * 0.5f
    }

    private fun pickAt(lx: Float, ly: Float) {
        val l = editor.layer
        val d = l?.drawingAt(editor.frame)
        var picked: Int? = null
        if (d != null && l.type == LayerType.VECTOR) {
            for (i in d.strokes.indices.reversed()) {
                val s = d.strokes[i]
                if (s.kind == ShapeKind.TEXT && s.containsPoint(lx, ly)) { picked = s.color; break }
                if (s.hasLine && s.withFill(null).hitTest(lx, ly, 3f)) { picked = s.color; break }
                if (s.fillColor != null && s.containsPoint(lx, ly)) { picked = s.fillColor; break }
            }
        }
        val c = (picked ?: editor.project.background) or (0xFF shl 24)
        host?.onColorPicked(c)
    }

    companion object {
        private const val ACCENT = Theme.ACCENT
        /** Zoom de 3 % à 6 400 % (un pixel de la feuille = 64 pixels d'écran). */
        const val MIN_ZOOM = 0.03f
        const val MAX_ZOOM = 64f
        /** La grille des pixels apparaît à partir de 800 %. */
        const val PIXEL_GRID_ZOOM = 8f
    }
}
