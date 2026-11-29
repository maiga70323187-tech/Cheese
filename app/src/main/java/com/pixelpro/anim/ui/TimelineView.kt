package com.pixelpro.anim.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.TextPaint
import android.text.TextUtils
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.model.LayerType
import kotlin.math.max
import kotlin.math.min

/**
 * Timeline façon « feuille d'exposition » : une ligne par calque, une colonne par image.
 *  ● début d'un dessin   ○ dessin vide   ─ dessin maintenu (exposé)   ◆ clé de transformation
 */
@SuppressLint("ViewConstructor")
class TimelineView(context: Context, private val editor: Editor) : View(context) {

    interface Host {
        fun onLayerLongPress(index: Int)
        fun stopPlayback()
    }

    var host: Host? = null

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    private val labelW = 118 * d
    private val headerH = 22 * d
    private val rowH = 30 * d
    private val cellW = 22 * d
    private val iconW = 26 * d

    private var sx = 0f
    private var sy = 0f
    private var scrubbing = false
    private var lastFrame = -1

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = d }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE8E8E8.toInt(); textSize = 12 * sp }
    private val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9AA0AA.toInt(); textSize = 9.5f * sp }
    private val diamond = Path()

    private val gd = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            if (editor.playing) host?.stopPlayback()
            scrubbing = e.y < headerH && e.x > labelW
            if (scrubbing) editor.setFrame(colAt(e.x))
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            handleTap(e.x, e.y)
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            if (e.x < labelW && e.y > headerH) {
                val li = layerAtY(e.y)
                if (li >= 0) {
                    editor.selectLayer(li)
                    host?.onLayerLongPress(li)
                }
            }
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (scrubbing) {
                editor.setFrame(colAt(e2.x))
            } else {
                sx = (sx + distanceX).coerceIn(0f, maxSX())
                sy = (sy + distanceY).coerceIn(0f, maxSY())
                invalidate()
            }
            return true
        }
    })

    init {
        editor.addListener {
            if (editor.frame != lastFrame) {
                lastFrame = editor.frame
                ensureVisible()
            }
            sy = sy.coerceIn(0f, maxSY())
            invalidate()
        }
    }

    private fun maxSX() = max(0f, (editor.project.frameCount + 12) * cellW - (width - labelW))
    private fun maxSY() = max(0f, headerH + editor.project.layers.size * rowH - height)

    private fun colAt(x: Float) = ((x - labelW + sx) / cellW).toInt().coerceIn(0, editor.project.frameCount - 1)

    private fun layerAtY(y: Float): Int {
        val row = ((y - headerH + sy) / rowH).toInt()
        val li = editor.project.layers.size - 1 - row
        return if (row >= 0 && li in editor.project.layers.indices) li else -1
    }

    private fun ensureVisible() {
        if (width == 0) return
        val x = editor.frame * cellW
        val vw = width - labelW
        if (x < sx) sx = x
        else if (x + cellW > sx + vw) sx = x + cellW - vw
        sx = sx.coerceIn(0f, maxSX())
    }

    private fun handleTap(x: Float, y: Float) {
        if (y < headerH) {
            if (x > labelW) editor.setFrame(colAt(x))
            return
        }
        val li = layerAtY(y)
        if (li < 0) return
        if (x < labelW) {
            when {
                x < iconW -> editor.toggleVisible(li)
                x > labelW - iconW -> editor.toggleLock(li)
                else -> editor.selectLayer(li)
            }
        } else {
            editor.select(li, colAt(x))
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = gd.onTouchEvent(event) || super.onTouchEvent(event)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        ensureVisible()
        sy = sy.coerceIn(0f, maxSY())
    }

    override fun onDraw(c: Canvas) {
        val p = editor.project
        val w = width.toFloat()
        val h = height.toFloat()
        fill.color = 0xFF1B1C21.toInt()
        c.drawRect(0f, 0f, w, h, fill)

        val firstCol = max(0, (sx / cellW).toInt())
        val lastCol = ((sx + w - labelW) / cellW).toInt() + 1
        val rows = p.layers.size

        // ---- Cases
        c.save()
        c.clipRect(labelW, headerH, w, h)
        for (row in 0 until rows) {
            val li = rows - 1 - row
            val layer = p.layers[li]
            val top = headerH + row * rowH - sy
            if (top > h || top + rowH < headerH) continue
            val mid = top + rowH / 2f
            for (col in firstCol..lastCol) {
                val x = labelW + col * cellW - sx
                fill.color = when {
                    col >= p.frameCount -> 0xFF111216.toInt()
                    (col / 6) % 2 == 1 -> 0xFF22242A.toInt()
                    else -> 0xFF26282F.toInt()
                }
                c.drawRect(x, top, x + cellW, top + rowH, fill)
                if (col >= p.frameCount) continue
                if (layer.type == LayerType.IMAGE) {
                    fill.color = 0xFF3F6E8C.toInt()
                    c.drawRect(x, mid - 3 * d, x + cellW, mid + 3 * d, fill)
                } else {
                    val dr = layer.drawings[col]
                    if (dr != null) {
                        if (dr.strokes.isEmpty()) {
                            stroke.color = 0xFFBFC5CE.toInt()
                            c.drawCircle(x + cellW / 2f, mid, 4.5f * d, stroke)
                        } else {
                            fill.color = 0xFFE8E8E8.toInt()
                            c.drawCircle(x + cellW / 2f, mid, 5f * d, fill)
                        }
                    } else if (layer.drawingAt(col) != null) {
                        fill.color = 0xFF7D838D.toInt()
                        c.drawRect(x, mid - 1.5f * d, x + cellW, mid + 1.5f * d, fill)
                    }
                }
                layer.transforms[col]?.let { t ->
                    val cx = x + cellW / 2f
                    val cy = top + rowH - 6 * d
                    val r = 4 * d
                    diamond.reset()
                    diamond.moveTo(cx, cy - r); diamond.lineTo(cx + r, cy); diamond.lineTo(cx, cy + r); diamond.lineTo(cx - r, cy); diamond.close()
                    fill.color = if (t.ease) 0xFFB388FF.toInt() else 0xFF4FC3F7.toInt()
                    c.drawPath(diamond, fill)
                }
                stroke.color = 0xFF15161A.toInt()
                c.drawLine(x, top, x, top + rowH, stroke)
            }
            if (li == editor.layerIndex) {
                fill.color = 0x26F5A623
                c.drawRect(labelW, top, w, top + rowH, fill)
            }
            stroke.color = 0xFF15161A.toInt()
            c.drawLine(labelW, top + rowH, w, top + rowH, stroke)
        }
        c.restore()

        // ---- Colonne courante
        val cx = labelW + editor.frame * cellW - sx
        if (cx + cellW > labelW) {
            c.save()
            c.clipRect(labelW, 0f, w, h)
            fill.color = 0x40F5A623
            c.drawRect(cx, headerH, cx + cellW, h, fill)
            c.restore()
        }

        // ---- En-tête (numéros d'images)
        fill.color = 0xFF15161A.toInt()
        c.drawRect(0f, 0f, w, headerH, fill)
        c.save()
        c.clipRect(labelW, 0f, w, headerH)
        for (col in firstCol..min(lastCol, p.frameCount - 1)) {
            val x = labelW + col * cellW - sx
            val n = col + 1
            if (n == 1 || n % 5 == 0 || col == editor.frame) {
                val s = n.toString()
                small.color = if (col == editor.frame) 0xFF15161A.toInt() else 0xFF9AA0AA.toInt()
                if (col == editor.frame) {
                    fill.color = 0xFFF5A623.toInt()
                    c.drawRoundRect(x + 1, 2 * d, x + cellW - 1, headerH - 2 * d, 4 * d, 4 * d, fill)
                }
                c.drawText(s, x + (cellW - small.measureText(s)) / 2f, headerH - 7 * d, small)
            }
        }
        c.restore()
        small.color = 0xFF9AA0AA.toInt()
        c.drawText("${p.fps} i/s", 8 * d, headerH - 7 * d, small)

        // ---- Noms des calques
        c.save()
        c.clipRect(0f, headerH, labelW, h)
        for (row in 0 until rows) {
            val li = rows - 1 - row
            val layer = p.layers[li]
            val top = headerH + row * rowH - sy
            if (top > h || top + rowH < headerH) continue
            fill.color = if (li == editor.layerIndex) 0xFF3A3020.toInt() else 0xFF24262D.toInt()
            c.drawRect(0f, top, labelW, top + rowH, fill)
            val base = top + rowH / 2f + 4.5f * sp
            text.alpha = if (layer.visible) 255 else 110
            c.drawText(if (layer.visible) "👁" else "–", 6 * d, base, text)
            val icon = if (layer.type == LayerType.IMAGE) "🖼 " else ""
            val avail = labelW - 2 * iconW - 4 * d
            val name = TextUtils.ellipsize(icon + layer.name, text, avail, TextUtils.TruncateAt.END).toString()
            c.drawText(name, iconW + 2 * d, base, text)
            text.alpha = if (layer.locked) 255 else 70
            c.drawText(if (layer.locked) "🔒" else "🔓", labelW - iconW + 2 * d, base, text)
            text.alpha = 255
            stroke.color = 0xFF15161A.toInt()
            c.drawLine(0f, top + rowH, labelW, top + rowH, stroke)
        }
        c.restore()
        stroke.color = 0xFF0E0F13.toInt()
        c.drawLine(labelW, 0f, labelW, h, stroke)
    }
}
