package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DiscretePathEffect
import android.graphics.LinearGradient
import android.graphics.MaskFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.pixelpro.anim.model.BlendMode
import com.pixelpro.anim.model.BrushStyle
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.FillType
import com.pixelpro.anim.model.Fonts
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerEffects
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Rendu d'une image de l'animation sur un Canvas exprimé en coordonnées de scène.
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
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val layerPaint = Paint()
    private val srcIn = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
    private val pfx = Paint(Paint.ANTI_ALIAS_FLAG)
    private val m = Matrix()
    private val dst = RectF()

    /** Filtre de flou de la passe courante (ombre, lueur, flou). */
    private var mask: MaskFilter? = null
    /** Secondes écoulées depuis le début du dessin courant (apparition du texte). */
    private var elapsed = 1e9f

    fun renderFrame(c: Canvas, p: Project, frame: Int, opt: Options) {
        if (opt.drawBackground) {
            fill.shader = null; fill.maskFilter = null
            fill.color = p.background
            c.drawRect(0f, 0f, p.width.toFloat(), p.height.toFloat(), fill)
        }
        var lastDrawn: Layer? = null
        for (i in p.layers.indices) {
            val layer = p.layers[i]
            if (!layer.visible || layer.type == LayerType.CAMERA) continue
            if (opt.onion && i == opt.onionLayer && layer.type == LayerType.VECTOR) drawOnion(c, p, layer, frame, opt)
            val below = lastDrawn
            if (layer.clip && below != null) drawClipped(c, p, layer, below, frame)
            else drawLayer(c, p, layer, frame, 1f)
            lastDrawn = layer
        }
    }

    /** Masque de découpe : le calque n'apparaît que là où le calque du dessous a du contenu. */
    private fun drawClipped(c: Canvas, p: Project, layer: Layer, below: Layer, frame: Int) {
        val sc = c.saveLayer(null, null)
        drawLayer(c, p, below, frame, 1f, solidMask = true)
        val sc2 = c.saveLayer(null, srcIn)
        drawLayer(c, p, layer, frame, 1f)
        c.restoreToCount(sc2)
        c.restoreToCount(sc)
    }

    fun drawLayer(
        c: Canvas, p: Project, layer: Layer, frame: Int, alphaMul: Float,
        tint: Int? = null, atFrameForTransform: Int = frame, solidMask: Boolean = false,
    ) {
        val t = layer.transformAt(atFrameForTransform)
        val alpha = if (solidMask) 1f else layer.opacity * t.alpha * alphaMul
        if (alpha <= 0.01f) return
        p.layerMatrix(layer, atFrameForTransform, m)
        val fx = if (tint == null && !solidMask) layer.effects else null
        val blend = if (solidMask || tint != null) BlendMode.NORMAL else layer.blend
        val needLayer = alpha < 0.999f || blend != BlendMode.NORMAL || (fx?.hasColorAdjust == true)
        val sc = if (needLayer) {
            layerPaint.reset()
            layerPaint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
            xfer(blend)?.let { layerPaint.xfermode = PorterDuffXfermode(it) }
            if (fx?.hasColorAdjust == true) layerPaint.colorFilter = ColorMatrixColorFilter(colorMatrix(fx))
            c.saveLayer(null, layerPaint)
        } else c.save()
        c.concat(m)
        val vectorFx = fx != null && layer.type != LayerType.IMAGE
        if (vectorFx && fx!!.shadow > 0f) {
            c.save()
            c.translate(fx.shadow, fx.shadow)
            mask = BlurMaskFilter(max(1f, fx.shadow * 0.7f), BlurMaskFilter.Blur.NORMAL)
            drawRaw(c, p, layer, frame, fx.shadowColor or (0xFF shl 24), Color.alpha(fx.shadowColor) / 255f)
            c.restore()
        }
        if (vectorFx && fx!!.glow > 0f) {
            mask = BlurMaskFilter(fx.glow, BlurMaskFilter.Blur.NORMAL)
            drawRaw(c, p, layer, frame, fx.glowColor, 1f)
            drawRaw(c, p, layer, frame, fx.glowColor, 0.7f)
        }
        mask = if (vectorFx && fx!!.blur > 0f) BlurMaskFilter(fx.blur, BlurMaskFilter.Blur.NORMAL) else null
        drawRaw(c, p, layer, frame, tint, 1f)
        mask = null
        c.restoreToCount(sc)
    }

    private fun xfer(b: BlendMode): PorterDuff.Mode? = when (b) {
        BlendMode.NORMAL -> null
        BlendMode.MULTIPLY -> PorterDuff.Mode.MULTIPLY
        BlendMode.SCREEN -> PorterDuff.Mode.SCREEN
        BlendMode.OVERLAY -> PorterDuff.Mode.OVERLAY
        BlendMode.DARKEN -> PorterDuff.Mode.DARKEN
        BlendMode.LIGHTEN -> PorterDuff.Mode.LIGHTEN
        BlendMode.ADD -> PorterDuff.Mode.ADD
    }

    private fun colorMatrix(fx: LayerEffects): ColorMatrix {
        val cm = ColorMatrix()
        if (fx.saturation != 1f) cm.postConcat(ColorMatrix().apply { setSaturation(fx.saturation) })
        if (fx.hue != 0f) cm.postConcat(hueMatrix(fx.hue))
        if (fx.contrast != 1f || fx.brightness != 0f) {
            val k = fx.contrast
            val off = (1f - k) * 128f + fx.brightness * 255f
            cm.postConcat(ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, off, 0f, k, 0f, 0f, off, 0f, 0f, k, 0f, off, 0f, 0f, 0f, 1f, 0f)))
        }
        return cm
    }

    private fun hueMatrix(deg: Float): ColorMatrix {
        val a = Math.toRadians(deg.toDouble())
        val cs = cos(a).toFloat(); val sn = sin(a).toFloat()
        val lr = 0.213f; val lg = 0.715f; val lb = 0.072f
        return ColorMatrix(floatArrayOf(
            lr + cs * (1 - lr) + sn * (-lr), lg + cs * (-lg) + sn * (-lg), lb + cs * (-lb) + sn * (1 - lb), 0f, 0f,
            lr + cs * (-lr) + sn * 0.143f, lg + cs * (1 - lg) + sn * 0.140f, lb + cs * (-lb) + sn * (-0.283f), 0f, 0f,
            lr + cs * (-lr) + sn * (-(1 - lr)), lg + cs * (-lg) + sn * lg, lb + cs * (1 - lb) + sn * lb, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ))
    }

    private fun drawRaw(c: Canvas, p: Project, layer: Layer, frame: Int, tint: Int?, alphaMul: Float) {
        when (layer.type) {
            LayerType.IMAGE -> layer.image?.let { drawImageFit(c, it, p) }
            LayerType.VECTOR -> {
                val key = layer.keyAt(frame) ?: return
                val d = layer.drawings[key] ?: return
                elapsed = (frame - key) / p.fps.toFloat()
                val def = if (layer.bones.isNotEmpty() && layer.boneKeys.isNotEmpty()) {
                    val ang = layer.boneAnglesAt(frame)
                    if (ang.any { it != 0f }) BoneDeformer(layer.bones, ang) else null
                } else null
                for (s in d.strokes) drawStroke(c, def?.apply(s) ?: s, tint, alphaMul)
                elapsed = 1e9f
            }
            LayerType.PARTICLES -> layer.particles?.let {
                pfx.maskFilter = mask
                Particles.draw(c, p.width, p.height, it, frame, p.fps, pfx, tint, alphaMul)
                pfx.maskFilter = null
            }
            LayerType.CAMERA -> {}
        }
    }

    /** Rectangle d'affichage d'une image de référence dans la scène. */
    fun imageRect(b: Bitmap, p: Project, out: RectF): RectF {
        val s = min(p.width / b.width.toFloat(), p.height / b.height.toFloat())
        val w = b.width * s
        val h = b.height * s
        out.set((p.width - w) / 2f, (p.height - h) / 2f, (p.width + w) / 2f, (p.height + h) / 2f)
        return out
    }

    private fun drawImageFit(c: Canvas, b: Bitmap, p: Project) {
        c.drawBitmap(b, null, imageRect(b, p, dst), bmpPaint)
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
        when (s.kind) {
            ShapeKind.TEXT -> { drawText(c, s, tint, alphaMul); return }
            else -> {}
        }
        s.fillColor?.let { fc -> drawFill(c, s, fc, tint, alphaMul) }
        if (!s.hasLine) return
        val a = (Color.alpha(s.color) * alphaMul).toInt().coerceIn(0, 255)
        if (a == 0) return
        line.color = tint ?: s.color
        line.maskFilter = mask
        line.pathEffect = null
        line.strokeCap = Paint.Cap.ROUND
        var width = s.width
        var alpha = a
        var needLayer = false
        when (s.style) {
            BrushStyle.SMOOTH -> {}
            BrushStyle.PENCIL -> {
                line.pathEffect = DiscretePathEffect(max(2f, s.width * 0.6f), s.width * 0.18f + 0.4f)
                alpha = (a * 0.9f).toInt()
            }
            BrushStyle.MARKER -> {
                line.strokeCap = Paint.Cap.SQUARE
                width = s.width * 1.3f
                needLayer = true
                alpha = (a * 0.6f).toInt()
            }
            BrushStyle.AIRBRUSH -> {
                if (mask == null) line.maskFilter = BlurMaskFilter(max(1f, s.width * 0.5f), BlurMaskFilter.Blur.NORMAL)
                alpha = (a * 0.75f).toInt()
            }
        }
        val pr = s.pressures
        val n = s.pointCount
        val variable = s.kind == ShapeKind.FREEHAND && pr != null && n > 1 && pr.size >= n && s.style != BrushStyle.MARKER
        if (variable || needLayer || (alpha < 255 && s.style == BrushStyle.MARKER)) {
            // Composition dans un calque : pas de surépaisseur aux recouvrements
            val b = s.bounds()
            val sc = c.saveLayerAlpha(b.left - width, b.top - width, b.right + width, b.bottom + width, alpha)
            line.alpha = 255
            if (variable) {
                val pts = s.points
                for (i in 1 until n) {
                    line.strokeWidth = max(0.5f, width * (pr!![i - 1] + pr[i]) * 0.5f)
                    c.drawLine(pts[2 * i - 2], pts[2 * i - 1], pts[2 * i], pts[2 * i + 1], line)
                }
            } else {
                line.strokeWidth = width
                c.drawPath(s.path(), line)
            }
            c.restoreToCount(sc)
        } else {
            line.alpha = alpha
            line.strokeWidth = width
            c.drawPath(s.path(), line)
        }
        line.pathEffect = null
        line.maskFilter = null
    }

    private fun drawFill(c: Canvas, s: Stroke, fc: Int, tint: Int?, alphaMul: Float) {
        fill.maskFilter = mask
        fill.shader = null
        if (tint != null) {
            fill.color = tint
            fill.alpha = (Color.alpha(fc) * alphaMul * 0.5f).toInt().coerceIn(0, 255)
        } else {
            fill.color = fc
            fill.alpha = (Color.alpha(fc) * alphaMul).toInt().coerceIn(0, 255)
            val c2 = s.fillColor2
            if (s.fillType != FillType.SOLID && c2 != null) {
                val b = s.bounds()
                fill.color = Color.BLACK
                fill.alpha = (255 * alphaMul).toInt().coerceIn(0, 255)
                fill.shader = if (s.fillType == FillType.LINEAR) {
                    LinearGradient(b.centerX(), b.top, b.centerX(), b.bottom, fc, c2, Shader.TileMode.CLAMP)
                } else {
                    RadialGradient(b.centerX(), b.centerY(), max(1f, max(b.width(), b.height()) / 2f), fc, c2, Shader.TileMode.CLAMP)
                }
            }
        }
        c.drawPath(s.fillPath(), fill)
        fill.shader = null
        fill.maskFilter = null
    }

    private fun drawText(c: Canvas, s: Stroke, tint: Int?, alphaMul: Float) {
        val full = s.text ?: return
        val shown = if (s.reveal > 0f) full.take(max(0, (elapsed * s.reveal).toInt())) else full
        if (shown.isEmpty()) return
        textPaint.typeface = Fonts.typeface(s.font)
        textPaint.textSize = max(1f, s.width)
        textPaint.color = tint ?: s.color
        textPaint.alpha = (Color.alpha(s.color) * alphaMul).toInt().coerceIn(0, 255)
        textPaint.maskFilter = mask
        c.save()
        if (s.angle != 0f) c.rotate(s.angle, s.points[0], s.points[1])
        var y = s.points[1] - textPaint.ascent()
        for (ln in shown.split('\n')) {
            c.drawText(ln, s.points[0], y, textPaint)
            y += textPaint.fontSpacing
        }
        c.restore()
        textPaint.maskFilter = null
    }

    companion object {
        const val ONION_PREV = 0xFFE53935.toInt()
        const val ONION_NEXT = 0xFF43A047.toInt()
    }
}
