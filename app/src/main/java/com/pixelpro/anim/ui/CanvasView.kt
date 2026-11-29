package com.pixelpro.anim.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.Transform
import com.pixelpro.anim.util.FloatList
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

@SuppressLint("ViewConstructor")
class CanvasView(context: Context, private val editor: Editor) : View(context) {

    interface Host {
        fun toast(msg: String)
        fun onColorPicked(color: Int)
        fun stopPlayback()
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
    private var cache: Bitmap? = null
    private var cacheDirty = true

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0x55FFFFFF; strokeWidth = density
    }
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xFFF5A623.toInt(); strokeWidth = 1.5f * density
    }
    private val pivotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xFF4FC3F7.toInt(); strokeWidth = 2f * density
    }

    private enum class Mode { NONE, TOOL, VIEW, TRANSFORM2, PAN1, IGNORE }

    private var mode = Mode.NONE
    private var downTime = 0L
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f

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

    private val startM = Matrix()
    private var startDist = 1f
    private var startAngle = 0f
    private var startMidX = 0f
    private var startMidY = 0f

    init {
        editor.addListener { cacheDirty = true; invalidate() }
    }

    fun resetView() {
        fitted = false
        invalidate()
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
        fitted = true
        fittedFor = "${p.width}x${p.height}"
        cacheDirty = true
    }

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
        if (cacheDirty) {
            renderCache(bmp)
            cacheDirty = false
        }
        c.drawBitmap(bmp, 0f, 0f, null)

        live?.let { s ->
            c.save()
            c.concat(viewM)
            c.clipRect(0f, 0f, p.width.toFloat(), p.height.toFloat())
            editor.layer?.let { p.layerMatrix(it, editor.frame, tmpM); c.concat(tmpM) }
            renderer.drawStroke(c, s, null, 1f)
            c.restore()
        }
        if (editor.tool == Tool.ERASER && cursorX >= 0f) {
            c.drawCircle(cursorX, cursorY, eraserRadiusLocal() * viewM.mapRadius(1f), cursorPaint)
        }
        if (editor.tool == Tool.TRANSFORM) editor.layer?.let { drawPivot(c, it) }
    }

    private fun drawPivot(c: Canvas, l: Layer) {
        val p = editor.project
        p.layerMatrix(l, editor.frame, tmpM)
        tmpM.postConcat(viewM)
        val pt = floatArrayOf(p.width / 2f, p.height / 2f)
        tmpM.mapPoints(pt)
        val r = 10 * density
        c.drawCircle(pt[0], pt[1], r, pivotPaint)
        c.drawLine(pt[0] - r * 1.8f, pt[1], pt[0] + r * 1.8f, pt[1], pivotPaint)
        c.drawLine(pt[0], pt[1] - r * 1.8f, pt[0], pt[1] + r * 1.8f, pivotPaint)
    }

    private fun renderCache(bmp: Bitmap) {
        val cc = Canvas(bmp)
        cc.drawColor(0xFF0E0F13.toInt())
        val p = editor.project
        cc.save()
        cc.concat(viewM)
        cc.clipRect(0f, 0f, p.width.toFloat(), p.height.toFloat())
        opts.onion = editor.onion && !editor.playing
        opts.onionLayer = editor.layerIndex
        opts.onionPrev = editor.onionPrev
        opts.onionNext = editor.onionNext
        opts.drawBackground = true
        renderer.renderFrame(cc, p, editor.frame, opts)
        cc.restore()
        val r = RectF(0f, 0f, p.width.toFloat(), p.height.toFloat())
        viewM.mapRect(r)
        cc.drawRect(r, borderPaint)
    }

    // ------------------------------------------------------------------ Gestes

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (editor.playing) host?.stopPlayback()
                val finger = e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                lastX = e.x; lastY = e.y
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
                    if (mode == Mode.TOOL && editor.tool == Tool.TRANSFORM && baseT != null) {
                        mode = Mode.TRANSFORM2
                        startTwo(e)
                    } else if (mode == Mode.TOOL || mode == Mode.PAN1 || mode == Mode.NONE || mode == Mode.IGNORE) {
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
                    for (h in 0 until e.historySize) {
                        toolMove(e.getHistoricalX(0, h), e.getHistoricalY(0, h), pressureOf(e, h))
                    }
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

    private fun moveView(e: MotionEvent) {
        var s = dist(e) / startDist
        val base = startM.mapRadius(1f)
        s = (base * s).coerceIn(0.03f, 40f) / base
        val mx = (e.getX(0) + e.getX(1)) / 2f
        val my = (e.getY(0) + e.getY(1)) / 2f
        viewM.set(startM)
        viewM.postScale(s, s, startMidX, startMidY)
        viewM.postTranslate(mx - startMidX, my - startMidY)
        cacheDirty = true
        invalidate()
    }

    private fun moveTransform2(e: MotionEvent) {
        val l = editor.layer ?: return
        val base = baseT ?: return
        val s = dist(e) / startDist
        var da = angle(e) - startAngle
        while (da > 180f) da -= 360f
        while (da < -180f) da += 360f
        val mx = (e.getX(0) + e.getX(1)) / 2f
        val my = (e.getY(0) + e.getY(1)) / 2f
        val v = viewVectorToStage(mx - startMidX, my - startMidY)
        l.transforms[editor.frame] = base.copy(
            tx = base.tx + v[0], ty = base.ty + v[1],
            rotation = base.rotation + da,
            sx = (base.sx * s).coerceIn(0.02f, 50f), sy = (base.sy * s).coerceIn(0.02f, 50f),
        )
        editor.notifyChanged()
    }

    private fun viewVectorToStage(dx: Float, dy: Float): FloatArray {
        val inv = Matrix()
        viewM.invert(inv)
        val v = floatArrayOf(dx, dy)
        inv.mapVectors(v)
        return v
    }

    // ------------------------------------------------------------------ Outils

    private fun computeToLocal(): Boolean {
        val l = editor.layer ?: return false
        editor.project.layerMatrix(l, editor.frame, tmpM)
        val full = Matrix(tmpM)
        full.postConcat(viewM)
        return full.invert(toLocal)
    }

    private fun local(x: Float, y: Float): FloatArray {
        tmpPts[0] = x; tmpPts[1] = y
        toLocal.mapPoints(tmpPts)
        return tmpPts
    }

    private fun checkDrawable(l: Layer): Boolean {
        val msg = when {
            l.type == LayerType.IMAGE -> "Calque image : utilisez l'outil Transformer, ou choisissez un calque de dessin"
            l.locked -> "Calque verrouillé 🔒 (appui long sur son nom pour le déverrouiller)"
            !l.visible -> "Calque masqué : réaffichez-le pour dessiner"
            else -> null
        }
        if (msg != null) host?.toast(msg)
        return msg == null
    }

    private fun strokeColor(): Int =
        (editor.color and 0x00FFFFFF) or ((editor.opacity * 255).toInt().coerceIn(1, 255) shl 24)

    private fun eraserRadiusLocal() = max(editor.brushSize, 6f)

    private fun toolDown(x: Float, y: Float, pr: Float) {
        val l = editor.layer
        if (l == null) { mode = Mode.IGNORE; return }
        downX = x; downY = y
        when (val t = editor.tool) {
            Tool.TRANSFORM -> {
                if (l.locked) { host?.toast("Calque verrouillé 🔒"); mode = Mode.IGNORE; return }
                editor.checkpoint()
                baseT = l.transformAt(editor.frame)
            }
            else -> {
                if (t == Tool.PICKER) {
                    if (!computeToLocal()) { mode = Mode.IGNORE }
                    return
                }
                if (!checkDrawable(l) || !computeToLocal()) { mode = Mode.IGNORE; return }
                val lp = local(x, y)
                when (t) {
                    Tool.BRUSH -> {
                        pts.clear(); prs.clear()
                        smX = lp[0]; smY = lp[1]
                        pts.add(smX); pts.add(smY); prs.add(pr)
                        hasPressure = pr != 1f
                        updateLive()
                        invalidate()
                    }
                    Tool.LINE, Tool.RECT, Tool.ELLIPSE -> {
                        shapeX0 = lp[0]; shapeY0 = lp[1]; live = null
                    }
                    Tool.ERASER -> {
                        erasedOnce = false
                        cursorX = x; cursorY = y
                        eraseAt(lp[0], lp[1])
                    }
                    else -> {}
                }
            }
        }
    }

    private fun toolMove(x: Float, y: Float, pr: Float) {
        when (editor.tool) {
            Tool.BRUSH -> {
                val lp = local(x, y)
                val k = 1f - editor.smoothing * 0.85f
                smX += (lp[0] - smX) * k
                smY += (lp[1] - smY) * k
                val lx = pts[pts.size - 2]
                val ly = pts[pts.size - 1]
                if (hypot(smX - lx, smY - ly) < 0.6f) return
                pts.add(smX); pts.add(smY); prs.add(pr)
                if (pr != 1f) hasPressure = true
            }
            Tool.LINE, Tool.RECT, Tool.ELLIPSE -> {
                val lp = local(x, y)
                live = Stroke(shapeKind(), floatArrayOf(shapeX0, shapeY0, lp[0], lp[1]), null, strokeColor(), editor.brushSize)
            }
            Tool.ERASER -> {
                cursorX = x; cursorY = y
                val lp = local(x, y)
                eraseAt(lp[0], lp[1])
            }
            Tool.TRANSFORM -> {
                val l = editor.layer ?: return
                val base = baseT ?: return
                val v = viewVectorToStage(x - downX, y - downY)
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
        live = Stroke(
            ShapeKind.FREEHAND, pts.toArray(), if (hasPressure) prs.toArray() else null,
            strokeColor(), editor.brushSize
        )
    }

    private fun toolUp(x: Float, y: Float) {
        val moved = hypot(x - downX, y - downY) > 12 * density
        when (editor.tool) {
            Tool.BRUSH -> {
                val lp = local(x, y)
                val lx = pts[pts.size - 2]
                val ly = pts[pts.size - 1]
                if (hypot(lp[0] - lx, lp[1] - ly) > 0.6f) {
                    pts.add(lp[0]); pts.add(lp[1]); prs.add(prs[prs.size - 1])
                }
                updateLive()
                live?.let { commit(it) }
            }
            Tool.LINE, Tool.RECT, Tool.ELLIPSE -> {
                live?.let { s ->
                    if (hypot(s.points[2] - s.points[0], s.points[3] - s.points[1]) > 1.5f) commit(s)
                }
            }
            Tool.FILL -> if (!moved) { val lp = local(x, y); fillAt(lp[0], lp[1]) }
            Tool.PICKER -> if (!moved) { val lp = local(x, y); pickAt(lp[0], lp[1]) }
            Tool.TRANSFORM -> baseT = null
            Tool.ERASER -> cursorX = -1f
        }
        live = null
        invalidate()
    }

    private fun toolCancel() {
        live = null
        cursorX = -1f
        if (editor.tool != Tool.TRANSFORM) baseT = null
        invalidate()
    }

    private fun commit(s: Stroke) {
        editor.checkpoint()
        val d = editor.drawingForEdit() ?: return
        d.strokes.add(s)
        editor.notifyChanged()
    }

    private fun eraseAt(lx: Float, ly: Float) {
        val l = editor.layer ?: return
        val d = l.drawingAt(editor.frame) ?: return
        val r = eraserRadiusLocal()
        var changed = false
        var i = d.strokes.size - 1
        while (i >= 0) {
            if (d.strokes[i].hitTest(lx, ly, r)) {
                if (!erasedOnce) { editor.checkpoint(); erasedOnce = true }
                d.strokes.removeAt(i)
                changed = true
            }
            i--
        }
        if (changed) editor.notifyChanged() else invalidate()
    }

    private fun fillAt(lx: Float, ly: Float) {
        val l = editor.layer ?: return
        val d = l.drawingAt(editor.frame)
        val idx = d?.strokes?.indices?.reversed()?.firstOrNull { d.strokes[it].containsPoint(lx, ly) }
        if (d == null || idx == null) {
            host?.toast("Touchez l'intérieur d'une forme fermée (rectangle, ellipse ou tracé refermé)")
            return
        }
        editor.checkpoint()
        d.strokes[idx] = d.strokes[idx].withFill(strokeColor())
        editor.notifyChanged()
    }

    private fun pickAt(lx: Float, ly: Float) {
        val l = editor.layer
        val d = l?.drawingAt(editor.frame)
        var picked: Int? = null
        if (d != null && l.type == LayerType.VECTOR) {
            for (i in d.strokes.indices.reversed()) {
                val s = d.strokes[i]
                if (nearLine(s, lx, ly)) { picked = s.color; break }
                if (s.fillColor != null && s.containsPoint(lx, ly)) { picked = s.fillColor; break }
            }
        }
        val c = (picked ?: editor.project.background) or (0xFF shl 24)
        host?.onColorPicked(c)
    }

    private fun nearLine(s: Stroke, x: Float, y: Float): Boolean = s.withFill(null).hitTest(x, y, 3f)
}
