package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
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
import android.graphics.Path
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
import com.pixelpro.anim.model.Marks
import com.pixelpro.anim.model.LayerEffects
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.PressureFx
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
        /** Filtre des marqueurs : 0 = tous les dessins, 1 = clés, 2 = clés et extrêmes. */
        var onionFilter: Int = 0,
        var drawBackground: Boolean = true,
        /** Pelure d'oignon en contour coloré (traits seuls, sans les aplats). */
        var onionOutline: Boolean = false,
        /** Calques guides (papier calque) : affichés dans l'éditeur seulement. */
        var showGuides: Boolean = false,
        /** Images sans lissage (pixels nets quand la vue est très agrandie). */
        var pixelated: Boolean = false,
    ) {
        companion object {
            /** onionLayer = ALL : table lumineuse (pelure d'oignon sur tous les calques). */
            const val ALL = -2
        }
    }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val srcMode = PorterDuffXfermode(PorterDuff.Mode.SRC)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val layerPaint = Paint()
    private val srcIn = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
    private val dstOut = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val tiles = HashMap<String, Bitmap>()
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
        bmpPaint.isFilterBitmap = !opt.pixelated
        bmpPaint.isAntiAlias = !opt.pixelated
        var lastDrawn: Layer? = null
        for (i in p.layers.indices) {
            val layer = p.layers[i]
            if (!layer.visible || layer.type == LayerType.CAMERA || (layer.guide && !opt.showGuides)) continue
            if (opt.onion && (i == opt.onionLayer || opt.onionLayer == Options.ALL) && layer.type == LayerType.VECTOR) {
                partMode = if (opt.onionOutline) PART_LINE else PART_ALL
                drawOnion(c, p, layer, frame, opt)
                partMode = PART_ALL
            }
            val below = lastDrawn
            if (layer.clipInvert && below != null) drawInvertClipped(c, p, layer, below, frame)
            else if (layer.clip && below != null) drawClipped(c, p, layer, below, frame)
            else drawLayer(c, p, layer, frame, 1f)
            lastDrawn = layer
            // Raccords automatiques posés sur ce calque (auto-patch des articulations, trait isolé)
            for (src in p.layers) if (src.patchOnto == layer.id && src !== layer && src.visible && src.type == LayerType.VECTOR) drawPatch(c, p, src, frame)
        }
    }

    /** Redessine la couleur (ou le trait seul) d'un calque, avec sa transformation et sa déformation. */
    private fun drawPatch(c: Canvas, p: Project, src: Layer, frame: Int) {
        val t = src.transformAt(frame)
        val alpha = src.opacity * t.alpha
        if (alpha <= 0.01f) return
        p.layerMatrix(src, frame, m)
        val sc = if (alpha < 0.999f) c.saveLayerAlpha(null, (alpha * 255).toInt()) else c.save()
        c.concat(m)
        partMode = if (src.patchLine) PART_LINE else PART_FILL
        drawRaw(c, p, src, frame, null, 1f)
        partMode = PART_ALL
        c.restoreToCount(sc)
    }

    /** Partie dessinée : tout, aplats seuls (raccord) ou traits seuls (trait isolé, pelure en contour). */
    var partMode = PART_ALL

    /** Masque de découpe : le calque n'apparaît que là où le calque du dessous a du contenu. */
    private fun drawClipped(c: Canvas, p: Project, layer: Layer, below: Layer, frame: Int) {
        val sc = c.saveLayer(null, null)
        drawLayer(c, p, below, frame, 1f, solidMask = true)
        val sc2 = c.saveLayer(null, srcIn)
        drawLayer(c, p, layer, frame, 1f)
        c.restoreToCount(sc2)
        c.restoreToCount(sc)
    }

    /** Masque inversé : le calque est retiré là où le calque du dessous a du contenu. */
    private fun drawInvertClipped(c: Canvas, p: Project, layer: Layer, below: Layer, frame: Int) {
        val sc = c.saveLayer(null, null)
        drawLayer(c, p, layer, frame, 1f)
        val sc2 = c.saveLayer(null, dstOut)
        drawLayer(c, p, below, frame, 1f, solidMask = true)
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
        val fx = if (tint == null && !solidMask) layer.effectsAt(frame) else null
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
            LayerType.IMAGE -> layer.image?.let { b ->
                if (layer.bones.isNotEmpty() && layer.boneKeys.isNotEmpty()) {
                    val ang = layer.boneAnglesAt(frame)
                    if (ang.any { it != 0f }) {
                        val r = RectF(layerImageRect(layer, b, p, dst))
                        val skin = SkinCache.get(layer, b, r)
                        c.drawBitmapMesh(b, skin.mw, skin.mh, skin.deform(BoneDeformer(layer.bones, ang)), 0, null, 0, bmpPaint)
                        return
                    }
                }
                c.drawBitmap(b, null, layerImageRect(layer, b, p, dst), bmpPaint)
            }
            LayerType.VECTOR -> {
                val d = p.drawingFor(layer, frame) ?: return
                val key = (p.layerById(layer.syncWith) ?: layer).keyAt(frame) ?: frame
                elapsed = (frame - key) / p.fps.toFloat()
                val deform = layer.deformer?.let { Deformers.at(it, frame) }
                val def = if (layer.bones.isNotEmpty() && layer.boneKeys.isNotEmpty()) {
                    val ang = layer.boneAnglesAt(frame)
                    if (ang.any { it != 0f }) BoneDeformer(layer.bones, ang) else null
                } else null
                val fx = layer.effectsAt(frame)
                val wave = if (fx.wave > 0f) WaveDeformer(fx.wave, fx.waveLength, fx.waveSpeed, frame / p.fps.toFloat()) else null
                for (art in 0..3) for (s in d.strokes) {
                    if (s.art != art) continue
                    var st = def?.apply(s) ?: s
                    if (deform != null) st = deform(st)
                    if (wave != null) st = wave.apply(st)
                    drawStroke(c, st, tint, alphaMul)
                }
                elapsed = 1e9f
            }
            LayerType.PARTICLES -> layer.particles?.let {
                pfx.maskFilter = mask
                Particles.draw(c, p.width, p.height, it, frame, p.fps, pfx, tint, alphaMul, spriteDrawer(p, it.spriteLayerId, frame, tint))
                pfx.maskFilter = null
            }
            LayerType.CAMERA -> {}
        }
    }

    /** Particules personnalisées : le dessin d'un autre calque sert de sprite. */
    private fun spriteDrawer(p: Project, id: String?, frame: Int, tint: Int?): ((Canvas, Float, Float, Float, Float, Int) -> Unit)? {
        val src = p.layerById(id)?.takeIf { it.type == LayerType.VECTOR } ?: return null
        val d = src.drawingAt(frame) ?: return null
        if (d.strokes.isEmpty()) return null
        val b = RectF(d.strokes[0].bounds())
        d.strokes.forEach { b.union(it.bounds()) }
        val big = max(b.width(), b.height()).coerceAtLeast(1f)
        return { cv, x, y, size, rot, alpha ->
            val k = size * 4f / big
            val sc = cv.saveLayerAlpha(x - size * 4f, y - size * 4f, x + size * 4f, y + size * 4f, alpha)
            cv.translate(x, y)
            cv.rotate(rot)
            cv.scale(k, k)
            cv.translate(-b.centerX(), -b.centerY())
            for (s in d.strokes) drawStroke(cv, s, tint, 1f)
            cv.restoreToCount(sc)
        }
    }

    /** Tuile de motif (hachures, quadrillage, points). */
    private fun tile(type: FillType, fg: Int, bg: Int?): Bitmap = tiles.getOrPut("$type|$fg|$bg") {
        val t = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        t.eraseColor(bg ?: 0)
        val c = Canvas(t)
        val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fg; strokeWidth = 2.2f; style = Paint.Style.STROKE }
        when (type) {
            FillType.HATCH -> { c.drawLine(-4f, 20f, 20f, -4f, pt); c.drawLine(-4f, 4f, 4f, -4f, pt); c.drawLine(12f, 20f, 20f, 12f, pt) }
            FillType.CROSS -> { c.drawLine(-4f, 20f, 20f, -4f, pt); c.drawLine(-4f, -4f, 20f, 20f, pt) }
            else -> { pt.style = Paint.Style.FILL; c.drawCircle(8f, 8f, 3f, pt) }
        }
        t
    }

    /** Cadre d'une image de calque : cadre mémorisé (personnage inséré) ou ajusté à la scène. */
    fun layerImageRect(l: Layer, b: Bitmap, p: Project, out: RectF): RectF {
        l.imageRect?.let { out.set(it); return out }
        return imageRect(b, p, out)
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
        fun ok(f: Int) = Marks.accepts(opt.onionFilter, layer.drawings[f]?.mark ?: 0)
        var k: Int? = if (key != null) layer.drawings.lowerKey(key) else null
        var n = 0
        while (n < opt.onionPrev) {
            val kk = k ?: break
            if (ok(kk)) { drawLayer(c, p, layer, kk, (0.42f - n * 0.11f).coerceAtLeast(0.08f), ONION_PREV, kk); n++ }
            k = layer.drawings.lowerKey(kk)
        }
        var nk: Int? = layer.drawings.higherKey(frame)
        n = 0
        while (n < opt.onionNext) {
            val kk = nk ?: break
            if (ok(kk)) { drawLayer(c, p, layer, kk, (0.42f - n * 0.11f).coerceAtLeast(0.08f), ONION_NEXT, kk); n++ }
            nk = layer.drawings.higherKey(kk)
        }
    }

    fun drawDrawing(c: Canvas, d: Drawing, tint: Int?) {
        for (s in d.strokes) drawStroke(c, s, tint, 1f)
    }

    private val pixPath = Path()
    private val pixPaint = Paint().apply { style = Paint.Style.FILL; isAntiAlias = false }

    /**
     * Crayon pixel : chaque segment est tracé cellule par cellule (Bresenham) avec des carrés
     * de `largeur` pixels entiers, sans anticrénelage. Un seul chemin : pas de surépaisseur aux recouvrements.
     */
    private fun drawPixels(c: Canvas, s: Stroke, tint: Int?, alphaMul: Float) {
        val a = (Color.alpha(s.color) * alphaMul).toInt().coerceIn(0, 255)
        if (a == 0) return
        pixPath.rewind()
        val w = PixelBrush.size(s.width)
        PixelBrush.cells(s.points) { cx, cy ->
            val x0 = (cx - (w - 1) / 2).toFloat(); val y0 = (cy - (w - 1) / 2).toFloat()
            pixPath.addRect(x0, y0, x0 + w, y0 + w, Path.Direction.CW)
        }
        pixPaint.color = tint ?: s.color
        pixPaint.alpha = a
        pixPaint.maskFilter = mask
        c.drawPath(pixPath, pixPaint)
    }

    fun drawStroke(c: Canvas, s: Stroke, tint: Int?, alphaMul: Float) {
        when (s.kind) {
            ShapeKind.TEXT -> { if (partMode != PART_FILL) drawText(c, s, tint, alphaMul); return }
            else -> {}
        }
        if (partMode != PART_LINE) s.fillColor?.let { fc -> drawFill(c, s, fc, tint, alphaMul) }
        if (!s.hasLine || partMode == PART_FILL) return
        if (s.invisible) {
            // Trait invisible : jamais rendu au film ; repère pointillé dans l'éditeur
            if (showInvisible && tint == null) {
                guide.strokeWidth = 0f
                c.drawPath(s.path(), guide)
            }
            return
        }
        if (s.style == BrushStyle.SCATTER) { drawScatter(c, s, tint, alphaMul); return }
        if (s.style == BrushStyle.PIXEL) { drawPixels(c, s, tint, alphaMul); return }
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
            BrushStyle.CALLIGRAPHY, BrushStyle.SCATTER, BrushStyle.PIXEL -> {}
            BrushStyle.AIRBRUSH -> {
                if (mask == null) line.maskFilter = BlurMaskFilter(max(1f, s.width * 0.5f), BlurMaskFilter.Blur.NORMAL)
                alpha = (a * 0.75f).toInt()
            }
        }
        val pr = s.pressures
        val n = s.pointCount
        val calli = s.style == BrushStyle.CALLIGRAPHY && n > 1 && (s.kind == ShapeKind.FREEHAND || s.kind == ShapeKind.LINE || s.kind == ShapeKind.POLYLINE)
        val variable = calli || (s.kind == ShapeKind.FREEHAND && pr != null && n > 1 && pr.size >= n && s.style != BrushStyle.MARKER)
        if (variable || needLayer || (alpha < 255 && s.style == BrushStyle.MARKER)) {
            // Composition dans un calque : pas de surépaisseur aux recouvrements
            val b = s.bounds()
            val sc = c.saveLayerAlpha(b.left - width, b.top - width, b.right + width, b.bottom + width, alpha)
            line.alpha = 255
            if (variable) {
                val pts = s.points
                val fxWidth = s.pressureFx != PressureFx.OPACITY
                val fxAlpha = s.pressureFx != PressureFx.WIDTH && pr != null && pr.size >= n
                // Opacité variable : chaque segment remplace (SRC) au lieu de s'accumuler aux recouvrements
                if (fxAlpha) line.xfermode = srcMode
                for (i in 1 until n) {
                    val p0 = if (pr != null && pr.size >= n) (pr[i - 1] + pr[i]) * 0.5f else 1f
                    val nib = if (calli) {
                        val a = kotlin.math.atan2(pts[2 * i + 1] - pts[2 * i - 1], pts[2 * i] - pts[2 * i - 2]) - (Math.PI / 4).toFloat()
                        0.15f + 0.85f * kotlin.math.abs(kotlin.math.sin(a))
                    } else 1f
                    line.strokeWidth = max(0.5f, width * (if (fxWidth) p0 else 1f) * nib)
                    if (fxAlpha) line.alpha = (255 * (PressureFx.MIN_ALPHA + (1f - PressureFx.MIN_ALPHA) * p0.coerceIn(0f, 1f))).toInt()
                    c.drawLine(pts[2 * i - 2], pts[2 * i - 1], pts[2 * i], pts[2 * i + 1], line)
                }
                line.xfermode = null
                line.alpha = 255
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

    /** Affiche les traits invisibles (repères dans l'éditeur ; jamais à l'export). */
    var showInvisible = false
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xCC00ACC1.toInt()
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f, 5f), 0f)
    }
    private val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val grainPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val grainM = android.graphics.Matrix()

    /**
     * Pinceau texturé : empreintes rondes posées le long du trait, avec un nombre d'empreintes par pas et une dispersion
     * aléatoire en X et Y (tirage fixe pour chaque trait : le rendu ne « grésille » pas d'une image à l'autre).
     */
    private fun drawScatter(c: Canvas, s: Stroke, tint: Int?, alphaMul: Float) {
        val pts = s.outline()
        val n = pts.size / 2
        if (n == 0) return
        val pr = s.pressures?.takeIf { it.size == s.pointCount && s.kind == ShapeKind.FREEHAND }
        val base = tint ?: s.color
        val a0 = Color.alpha(s.color) * alphaMul
        var seed = 17L
        for (i in 0 until minOf(pts.size, 8)) seed = seed * 31 + java.lang.Float.floatToIntBits(pts[i])
        val rnd = java.util.Random(seed)
        val step = max(0.8f, s.width * 0.35f)
        val count = s.stamps.coerceIn(1, 12)
        val spread = s.scatter * s.width
        val grain = Grains.get(s.grain)
        if (grain == null) {
            stampPaint.color = base
            stampPaint.maskFilter = mask
        } else {
            grainPaint.colorFilter = android.graphics.PorterDuffColorFilter(base or 0xFF000000.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
        }
        fun stamp(x: Float, y: Float, p: Float) {
            for (k in 0 until count) {
                val dx = (rnd.nextFloat() * 2f - 1f) * spread
                val dy = (rnd.nextFloat() * 2f - 1f) * spread
                val r = s.width * 0.5f * (0.35f + 0.65f * rnd.nextFloat()) * (if (s.pressureFx != PressureFx.OPACITY) p else 1f)
                val a = a0 * (0.35f + 0.4f * rnd.nextFloat()) * (if (s.pressureFx != PressureFx.WIDTH) (0.3f + 0.7f * p) else 1f)
                if (grain == null) {
                    stampPaint.alpha = a.toInt().coerceIn(0, 255)
                    c.drawCircle(x + dx, y + dy, max(0.4f, r), stampPaint)
                } else {
                    // Empreinte de grain : agrandie au diamètre voulu, tournée au hasard
                    val k2 = max(0.8f, 2f * r) / Grains.SIZE
                    grainM.setTranslate(-Grains.SIZE / 2f, -Grains.SIZE / 2f)
                    grainM.postRotate(rnd.nextFloat() * 360f)
                    grainM.postScale(k2, k2)
                    grainM.postTranslate(x + dx, y + dy)
                    grainPaint.alpha = (a * 1.6f).toInt().coerceIn(0, 255)
                    c.drawBitmap(grain, grainM, grainPaint)
                }
            }
        }
        if (n == 1) { stamp(pts[0], pts[1], pr?.get(0) ?: 1f); return }
        var carry = 0f
        for (i in 1 until n) {
            val x0 = pts[2 * i - 2]; val y0 = pts[2 * i - 1]; val x1 = pts[2 * i]; val y1 = pts[2 * i + 1]
            val len = kotlin.math.hypot(x1 - x0, y1 - y0)
            var d = carry
            while (d <= len) {
                val t = if (len < 1e-6f) 0f else d / len
                val p = if (pr != null) pr[i - 1] + (pr[i] - pr[i - 1]) * t else 1f
                stamp(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, p)
                d += step
            }
            carry = d - len
        }
        stampPaint.maskFilter = null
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
            if (s.fillType == FillType.HATCH || s.fillType == FillType.CROSS || s.fillType == FillType.DOTS) {
                fill.color = Color.BLACK
                fill.alpha = (255 * alphaMul).toInt().coerceIn(0, 255)
                fill.shader = BitmapShader(tile(s.fillType, fc, c2), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            } else if (s.fillType != FillType.SOLID && c2 != null) {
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
        if (s.reveal > 0f && s.textAnim != 0) {
            drawAnimatedText(c, s, full, y)
        } else {
            for (ln in shown.split('\n')) {
                c.drawText(ln, s.points[0], y, textPaint)
                y += textPaint.fontSpacing
            }
        }
        c.restore()
        textPaint.maskFilter = null
    }

    /** Apparition lettre par lettre : fondu, montée, rebond ou zoom (0,35 s par lettre). */
    private fun drawAnimatedText(c: Canvas, s: Stroke, full: String, y0: Float) {
        val baseAlpha = textPaint.alpha
        var y = y0
        var idx = 0
        for (ln in full.split('\n')) {
            var x = s.points[0]
            for (ch in ln) {
                val str = ch.toString()
                val adv = textPaint.measureText(str)
                val p = ((elapsed - idx / s.reveal) / 0.35f).coerceIn(0f, 1f)
                if (p > 0f) {
                    c.save()
                    val cx = x + adv / 2f
                    val cy = y - textPaint.textSize * 0.35f
                    when (s.textAnim) {
                        1 -> textPaint.alpha = (baseAlpha * p).toInt()
                        2 -> { textPaint.alpha = (baseAlpha * p).toInt(); c.translate(0f, (1f - p) * textPaint.textSize * 0.8f) }
                        3 -> {
                            val k = 1.70158f
                            val q = p - 1f
                            val sc = 1f + (k + 1f) * q * q * q + k * q * q
                            c.scale(sc, sc, cx, y)
                        }
                        else -> { textPaint.alpha = (baseAlpha * p).toInt(); c.scale(p, p, cx, cy) }
                    }
                    c.drawText(str, x, y, textPaint)
                    textPaint.alpha = baseAlpha
                    c.restore()
                }
                x += adv
                idx++
            }
            idx++
            y += textPaint.fontSpacing
        }
    }

    companion object {
        const val ONION_PREV = 0xFFE53935.toInt()
        const val PART_ALL = 0
        const val PART_FILL = 1
        const val PART_LINE = 2
        const val ONION_NEXT = 0xFF43A047.toInt()
    }
}
