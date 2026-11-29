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
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Interp
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import java.util.IdentityHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Timeline façon « feuille d'exposition » : une ligne par calque, une colonne par image.
 *  ● début d'un dessin   ○ dessin vide   A/B… dessin substitué   ─ maintien   ◆ clé   🚩 repère   🔊 son
 */
@SuppressLint("ViewConstructor")
class TimelineView(context: Context, private val editor: Editor) : View(context) {

    interface Host {
        fun onLayerLongPress(index: Int)
        fun stopPlayback()
        fun onAudioLongPress(track: Int) {}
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
    private val keyText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF15161A.toInt(); textSize = 9.5f * sp; isFakeBoldText = true }
    private val diamond = Path()

    private val tracks get() = editor.project.audioTracks
    private val rowCount get() = editor.project.layers.size + tracks.size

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
                val t = audioTrackAt(e.y)
                if (t >= 0) { host?.onAudioLongPress(t); return }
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
    private fun maxSY() = max(0f, headerH + rowCount * rowH - height)

    private fun colAt(x: Float) = ((x - labelW + sx) / cellW).toInt().coerceIn(0, editor.project.frameCount - 1)

    private fun rowAtY(y: Float) = ((y - headerH + sy) / rowH).toInt()

    private fun audioTrackAt(y: Float): Int {
        val t = rowAtY(y) - editor.project.layers.size
        return if (t in tracks.indices) t else -1
    }

    private fun layerAtY(y: Float): Int {
        val row = rowAtY(y)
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
        if (audioTrackAt(y) >= 0) {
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

    /** Dessins à étiqueter (partagés ou nommés par une lettre). */
    private fun labelled(l: Layer): IdentityHashMap<Drawing, Boolean> {
        val count = IdentityHashMap<Drawing, Int>()
        for (dr in l.drawings.values) count[dr] = (count[dr] ?: 0) + 1
        val out = IdentityHashMap<Drawing, Boolean>()
        for ((dr, n) in count) if (n > 1 || (dr.name.isNotEmpty() && dr.name.toIntOrNull() == null)) out[dr] = true
        return out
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
            val names = if (layer.type == LayerType.VECTOR) labelled(layer) else null
            for (col in firstCol..lastCol) {
                val x = labelW + col * cellW - sx
                fill.color = when {
                    col >= p.frameCount -> 0xFF111216.toInt()
                    (col / 6) % 2 == 1 -> 0xFF22242A.toInt()
                    else -> 0xFF26282F.toInt()
                }
                c.drawRect(x, top, x + cellW, top + rowH, fill)
                if (col >= p.frameCount) continue
                when (layer.type) {
                    LayerType.IMAGE, LayerType.PARTICLES, LayerType.CAMERA -> {
                        fill.color = when (layer.type) {
                            LayerType.IMAGE -> 0xFF3F6E8C.toInt()
                            LayerType.PARTICLES -> 0xFF6A4C93.toInt()
                            else -> 0xFF2E7D32.toInt()
                        }
                        c.drawRect(x, mid - 3 * d, x + cellW, mid + 3 * d, fill)
                    }
                    LayerType.VECTOR -> {
                        val dr = layer.drawings[col]
                        if (dr != null) {
                            if (names != null && names.containsKey(dr)) {
                                fill.color = 0xFFF5A623.toInt()
                                c.drawRoundRect(x + 2 * d, mid - 7 * d, x + cellW - 2 * d, mid + 7 * d, 4 * d, 4 * d, fill)
                                val s = dr.name.take(2)
                                c.drawText(s, x + (cellW - keyText.measureText(s)) / 2f, mid + 3.5f * d, keyText)
                            } else if (dr.strokes.isEmpty()) {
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
                }
                layer.transforms[col]?.let { t ->
                    val cx = x + cellW / 2f
                    val cy = top + rowH - 6 * d
                    val r = 4 * d
                    diamond.reset()
                    diamond.moveTo(cx, cy - r); diamond.lineTo(cx + r, cy); diamond.lineTo(cx, cy + r); diamond.lineTo(cx - r, cy); diamond.close()
                    fill.color = when (t.interp) {
                        Interp.LINEAR -> 0xFF4FC3F7.toInt()
                        Interp.HOLD -> 0xFFEF5350.toInt()
                        else -> 0xFFB388FF.toInt()
                    }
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
        // ---- Piste son (forme d'onde)
        for ((ti, audio) in p.audioTracks.withIndex()) {
            val top = headerH + (rows + ti) * rowH - sy
            val mid = top + rowH / 2f
            fill.color = 0xFF1E2A2E.toInt()
            c.drawRect(labelW, top, w, top + rowH, fill)
            fill.color = if (ti == 0) 0xFF4DB6AC.toInt() else 0xFF7986CB.toInt()
            for (col in firstCol..min(lastCol, p.frameCount - 1)) {
                val lv = audio.levelAtFrame(col, p.fps)
                if (lv <= 0f) continue
                val x = labelW + col * cellW - sx
                val hh = max(1f, lv * (rowH / 2f - 3 * d))
                c.drawRect(x + 2 * d, mid - hh, x + cellW - 2 * d, mid + hh, fill)
            }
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

        // ---- En-tête (numéros d'images et repères)
        fill.color = 0xFF15161A.toInt()
        c.drawRect(0f, 0f, w, headerH, fill)
        c.save()
        c.clipRect(labelW, 0f, w, headerH)
        for (col in firstCol..min(lastCol, p.frameCount - 1)) {
            val x = labelW + col * cellW - sx
            val n = col + 1
            if (p.markers.containsKey(col)) {
                fill.color = 0xFFEF5350.toInt()
                c.drawRect(x + 1, 1f, x + 4 * d, headerH - 1, fill)
            }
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
        val mk = p.markers.floorEntry(editor.frame)?.value
        c.drawText(TextUtils.ellipsize(if (mk != null) "🚩 $mk" else "${p.fps} i/s", small, labelW - 10 * d, TextUtils.TruncateAt.END).toString(), 8 * d, headerH - 7 * d, small)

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
            val icon = when (layer.type) {
                LayerType.IMAGE -> "🖼 "
                LayerType.CAMERA -> "🎥 "
                LayerType.PARTICLES -> "✨ "
                else -> ""
            }
            val indent = if (layer.parentId != null && p.layerById(layer.parentId) != null) "↳" else ""
            val avail = labelW - 2 * iconW - 4 * d
            val name = TextUtils.ellipsize(indent + icon + layer.name, text, avail, TextUtils.TruncateAt.END).toString()
            c.drawText(name, iconW + 2 * d, base, text)
            text.alpha = if (layer.locked) 255 else 70
            c.drawText(if (layer.locked) "🔒" else "🔓", labelW - iconW + 2 * d, base, text)
            text.alpha = 255
            stroke.color = 0xFF15161A.toInt()
            c.drawLine(0f, top + rowH, labelW, top + rowH, stroke)
        }
        for ((ti, audio) in p.audioTracks.withIndex()) {
            val top = headerH + (rows + ti) * rowH - sy
            fill.color = 0xFF1E2A2E.toInt()
            c.drawRect(0f, top, labelW, top + rowH, fill)
            val name = TextUtils.ellipsize((if (ti == 0) "🎙 " else "🎵 ") + audio.name, text, labelW - 10 * d, TextUtils.TruncateAt.END).toString()
            c.drawText(name, 6 * d, top + rowH / 2f + 4.5f * sp, text)
        }
        c.restore()
        stroke.color = 0xFF0E0F13.toInt()
        c.drawLine(labelW, 0f, labelW, h, stroke)
    }
}
