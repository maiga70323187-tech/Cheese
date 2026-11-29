package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import kotlin.math.max
import kotlin.math.min

/**
 * Rendu d'une image de l'animation sur un Canvas déjà exprimé en coordonnées de scène.
 * Une instance par fil d'exécution (les Paint ne sont pas partagés).
 */
class Renderer {
    class Options(
        var onion: Boolean = false,
        var onionLayer: Int = -1,
        var onionPrev: Int = 2,
        var onionNext: Int = 1,
        var drawBackground: Boolean = true,
    )

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val m = Matrix()
    private val dst = RectF()

    fun renderFrame(c: Canvas, p: Project, frame: Int, opt: Options) {
        if (opt.drawBackground) {
            fill.color = p.background
            c.drawRect(0f, 0f, p.width.toFloat(), p.height.toFloat(), fill)
        }
        for (i in p.layers.indices) {
            val layer = p.layers[i]
            if (!layer.visible) continue
            if (opt.onion && i == opt.onionLayer && layer.type == LayerType.VECTOR) drawOnion(c, p, layer, frame, opt)
            drawLayer(c, p, layer, frame, 1f)
        }
    }

    fun drawLayer(c: Canvas, p: Project, layer: Layer, frame: Int, alphaMul: Float, tint: Int? = null, atFrameForTransform: Int = frame) {
        val alpha = layer.opacity * alphaMul
        if (alpha <= 0.01f) return
        p.layerMatrix(layer, atFrameForTransform, m)
        val save = if (alpha < 0.999f) {
            c.saveLayerAlpha(-p.width.toFloat(), -p.height.toFloat(), p.width * 2f, p.height * 2f, (alpha * 255).toInt())
        } else c.save()
        c.concat(m)
        when (layer.type) {
            LayerType.IMAGE -> layer.image?.let { drawImageFit(c, it, p) }
            LayerType.VECTOR -> layer.drawingAt(frame)?.let { drawDrawing(c, it, tint) }
        }
        c.restoreToCount(save)
    }

    private fun drawImageFit(c: Canvas, b: Bitmap, p: Project) {
        val s = min(p.width / b.width.toFloat(), p.height / b.height.toFloat())
        val w = b.width * s
        val h = b.height * s
        dst.set((p.width - w) / 2f, (p.height - h) / 2f, (p.width + w) / 2f, (p.height + h) / 2f)
        c.drawBitmap(b, null, dst, bmpPaint)
    }

    private fun drawOnion(c: Canvas, p: Project, layer: Layer, frame: Int, opt: Options) {
        val key = layer.keyAt(frame)
        var k: Int? = if (key != null) layer.drawings.lowerKey(key) else null
        for (n in 0 until opt.onionPrev) {
            val kk = k ?: break
            drawLayer(c, p, layer, kk, (0.42f - n * 0.11f).coerceAtLeast(0.08f), ONION_PREV, kk)
            k = layer.drawings.lowerKey(kk)
        }
        var nk: Int? = layer.drawings.higherKey(frame)
        for (n in 0 until opt.onionNext) {
            val kk = nk ?: break
            drawLayer(c, p, layer, kk, (0.42f - n * 0.11f).coerceAtLeast(0.08f), ONION_NEXT, kk)
            nk = layer.drawings.higherKey(kk)
        }
    }

    fun drawDrawing(c: Canvas, d: Drawing, tint: Int?) {
        for (s in d.strokes) drawStroke(c, s, tint, 1f)
    }

    fun drawStroke(c: Canvas, s: Stroke, tint: Int?, alphaMul: Float) {
        s.fillColor?.let { fc ->
            fill.color = tint ?: fc
            fill.alpha = (Color.alpha(fc) * alphaMul * (if (tint != null) 0.5f else 1f)).toInt().coerceIn(0, 255)
            c.drawPath(s.fillPath(), fill)
        }
        val a = (Color.alpha(s.color) * alphaMul).toInt().coerceIn(0, 255)
        if (a == 0) return
        line.color = tint ?: s.color
        val pr = s.pressures
        val n = s.pointCount
        if (s.kind == ShapeKind.FREEHAND && pr != null && n > 1 && pr.size >= n) {
            // Largeur variable selon la pression : segments opaques composés dans un calque si translucide.
            val translucent = a < 255
            var sc = 0
            if (translucent) {
                val b = s.bounds()
                sc = c.saveLayerAlpha(b.left, b.top, b.right, b.bottom, a)
            }
            line.alpha = 255
            val pts = s.points
            for (i in 1 until n) {
                line.strokeWidth = max(0.5f, s.width * (pr[i - 1] + pr[i]) * 0.5f)
                c.drawLine(pts[2 * i - 2], pts[2 * i - 1], pts[2 * i], pts[2 * i + 1], line)
            }
            if (translucent) c.restoreToCount(sc)
        } else {
            line.alpha = a
            line.strokeWidth = s.width
            c.drawPath(s.path(), line)
        }
    }

    companion object {
        const val ONION_PREV = 0xFFE53935.toInt()
        const val ONION_NEXT = 0xFF43A047.toInt()
    }
}
