package com.pixelpro.anim.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.text.TextPaint
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.OverScroller
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.engine.Renderer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Bande d'images façon « carnet à feuilleter » : une miniature par image, numérotée,
 * l'image courante encadrée, une case « + » pour ajouter une image à la fin.
 * Toucher = aller à l'image · glisser = défiler · appui long = actions sur l'image.
 */
@SuppressLint("ViewConstructor")
class FrameStripView(context: Context, private val editor: Editor) : View(context) {

    interface Host {
        fun onFrameLongPress(frame: Int)
        fun onAddFrame()
        fun stopPlayback()
    }

    var host: Host? = null

    private val d = resources.displayMetrics.density
    private val pad = 6 * d
    private val gap = 6 * d
    private val renderer = Renderer()
    private val thumbs = HashMap<Int, Bitmap>()
    private val dirty = HashSet<Int>()
    private var thumbKey = ""
    private var scrollX0 = 0f
    private val scroller = OverScroller(context)
    private val handler2 = Handler(Looper.getMainLooper())
    private var lastFrame = -1

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val badge = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9.5f * resources.displayMetrics.scaledDensity; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    private val r = RectF()

    private val cellH get() = height - 2 * pad
    private val cellW: Float get() {
        val p = editor.project
        val ratio = (p.width.toFloat() / p.height).coerceIn(0.5f, 1.9f)
        return max(cellH * ratio, 34 * d)
    }
    private val count get() = editor.project.frameCount
    private val contentW get() = pad * 2 + (count + 1) * (cellW + gap)
    private val maxScroll get() = max(0f, contentW - width)

    init {
        editor.addListener { onEditorChanged() }
    }

    private fun onEditorChanged() {
        val p = editor.project
        val key = "${System.identityHashCode(p)}|${p.width}x${p.height}|${p.background}"
        if (key != thumbKey) { thumbKey = key; thumbs.values.forEach { it.recycle() }; thumbs.clear() }
        // Les miniatures restent affichées et sont recalculées en tâche de fond (sans clignotement)
        for (f in 0 until count) dirty.add(f)
        thumbs.keys.filter { it >= count }.forEach { thumbs.remove(it)?.recycle() }
        if (editor.frame != lastFrame) { lastFrame = editor.frame; ensureVisible(editor.frame) }
        scheduleRender()
        invalidate()
    }

    private fun ensureVisible(f: Int) {
        if (width == 0) return
        val x = pad + f * (cellW + gap)
        if (x - scrollX0 < 0) scrollX0 = x - pad
        else if (x + cellW - scrollX0 > width) scrollX0 = x + cellW + gap * 2 - width
        scrollX0 = scrollX0.coerceIn(0f, maxScroll)
    }

    private val renderTask = Runnable { renderSome() }
    private fun scheduleRender() {
        handler2.removeCallbacks(renderTask)
        handler2.postDelayed(renderTask, if (editor.playing) 400L else 60L)
    }

    private fun visibleRange(): IntRange {
        val cw = cellW + gap
        val a = ((scrollX0 - pad) / cw).toInt().coerceAtLeast(0)
        val b = ((scrollX0 + width - pad) / cw).toInt().coerceAtMost(count - 1)
        return a..b
    }

    /** Calcule quelques miniatures par passage : l'interface reste fluide pendant le dessin. */
    private fun renderSome() {
        if (width == 0 || height == 0) return
        var budget = 4
        val order = visibleRange().sortedBy { kotlin.math.abs(it - editor.frame) }
        for (f in order) {
            if (budget == 0) break
            if (f !in dirty && thumbs.containsKey(f)) continue
            renderThumb(f)
            dirty.remove(f)
            budget--
        }
        invalidate()
        if (order.any { it in dirty || !thumbs.containsKey(it) }) handler2.postDelayed(renderTask, 16L)
    }

    private fun renderThumb(f: Int) {
        val p = editor.project
        val w = cellW.roundToInt().coerceAtLeast(8)
        val h = cellH.roundToInt().coerceAtLeast(8)
        var b = thumbs[f]
        if (b == null || b.width != w || b.height != h) { b?.recycle(); b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); thumbs[f] = b }
        b!!.eraseColor(0)
        val c = Canvas(b)
        val k = min(w / p.width.toFloat(), h / p.height.toFloat())
        c.translate((w - p.width * k) / 2f, (h - p.height * k) / 2f)
        c.scale(k, k)
        c.clipRect(0f, 0f, p.width.toFloat(), p.height.toFloat())
        runCatching { renderer.renderFrame(c, p, f, Renderer.Options(drawBackground = true)) }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        thumbs.values.forEach { it.recycle() }
        thumbs.clear()
        ensureVisible(editor.frame)
        scheduleRender()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler2.removeCallbacks(renderTask)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(STRIP_BG)
        if (scroller.computeScrollOffset()) { scrollX0 = scroller.currX.toFloat().coerceIn(0f, maxScroll); postInvalidateOnAnimation(); scheduleRender() }
        val cw = cellW
        val ch = cellH
        val rad = 5 * d
        for (f in visibleRange()) {
            val x = pad + f * (cw + gap) - scrollX0
            r.set(x, pad, x + cw, pad + ch)
            fill.color = 0xFFFFFFFF.toInt()
            c.drawRoundRect(r, rad, rad, fill)
            thumbs[f]?.let { c.save(); c.clipRect(r); c.drawBitmap(it, x, pad, null); c.restore() }
            val cur = f == editor.frame
            stroke.strokeWidth = if (cur) 2.5f * d else d
            stroke.color = if (cur) ACCENT else 0x2614213D
            c.drawRoundRect(r, rad, rad, stroke)
            // Marqueur du dessin qui commence ici (calque actif) : pastille en bas à gauche
            val mk = editor.layer?.drawings?.get(f)?.mark ?: 0
            if (mk != 0) {
                r.set(x + 3 * d, pad + ch - 15 * d, x + 17 * d, pad + ch - 2 * d)
                fill.color = com.pixelpro.anim.model.Marks.COLORS[mk]
                c.drawRoundRect(r, 4 * d, 4 * d, fill)
                badge.color = 0xFFFFFFFF.toInt()
                c.drawText(com.pixelpro.anim.model.Marks.SHORT[mk], r.centerX(), r.bottom - 3.5f * d, badge)
            }
            // Numéro d'image (pastille en haut à droite)
            val label = (f + 1).toString()
            val bw = max(16 * d, badge.measureText(label) + 8 * d)
            r.set(x + cw - bw - 2 * d, pad + 2 * d, x + cw - 2 * d, pad + 15 * d)
            fill.color = if (cur) ACCENT else 0xCC33405A.toInt()
            c.drawRoundRect(r, 4 * d, 4 * d, fill)
            badge.color = 0xFFFFFFFF.toInt()
            c.drawText(label, r.centerX(), r.bottom - 3.5f * d, badge)
        }
        // Case « + »
        val x = pad + count * (cw + gap) - scrollX0
        if (x < width) {
            r.set(x, pad, x + cw * 0.7f, pad + ch)
            stroke.strokeWidth = 1.5f * d
            stroke.color = 0x6614213D
            stroke.pathEffect = android.graphics.DashPathEffect(floatArrayOf(5 * d, 4 * d), 0f)
            c.drawRoundRect(r, rad, rad, stroke)
            stroke.pathEffect = null
            val s = min(r.width(), r.height()) * 0.45f
            Icons.draw(c, "plus", RectF(r.centerX() - s / 2, r.centerY() - s / 2, r.centerX() + s / 2, r.centerY() + s / 2), ACCENT, 2.2f)
        }
    }

    private fun frameAt(px: Float): Int {
        val v = ((px + scrollX0 - pad) / (cellW + gap)).toInt()
        val inCell = (px + scrollX0 - pad) - v * (cellW + gap) <= cellW
        return if (inCell) v else -2
    }

    private val gd = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            scroller.forceFinished(true)
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val f = frameAt(e.x)
            if (f == count) host?.onAddFrame()
            else if (f in 0 until count) {
                if (editor.playing) host?.stopPlayback()
                editor.setFrame(f)
            }
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            val f = frameAt(e.x)
            if (f in 0 until count) {
                if (editor.playing) host?.stopPlayback()
                editor.setFrame(f)
                host?.onFrameLongPress(f)
            }
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            scrollX0 = (scrollX0 + dx).coerceIn(0f, maxScroll)
            scheduleRender()
            invalidate()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            scroller.fling(scrollX0.roundToInt(), 0, -vx.roundToInt(), 0, 0, maxScroll.roundToInt(), 0, 0)
            postInvalidateOnAnimation()
            return true
        }
    })

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        return gd.onTouchEvent(event)
    }

    /** Pour les tests : force le calcul immédiat des miniatures visibles. */
    fun renderNow() {
        for (f in visibleRange()) renderThumb(f)
        dirty.clear()
        invalidate()
    }

    companion object {
        const val ACCENT = Theme.ACCENT
        const val STRIP_BG = 0xFFF3F6FB.toInt()
    }
}
