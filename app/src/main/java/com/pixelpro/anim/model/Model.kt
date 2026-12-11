package com.pixelpro.anim.model

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Typeface
import java.util.IdentityHashMap
import java.util.TreeMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Type d'élément vectoriel. REGION = zone peinte (contours multiples séparés par NaN). */
enum class ShapeKind { FREEHAND, LINE, RECT, ELLIPSE, POLYLINE, TEXT, REGION }

/** Ce que pilote la pression du stylet (ou la vitesse du doigt). */
object PressureFx {
    const val WIDTH = 0
    const val OPACITY = 1
    const val BOTH = 2
    val NAMES = listOf("Épaisseur", "Opacité", "Épaisseur et opacité")
    /** Opacité minimale d'un trait très léger. */
    const val MIN_ALPHA = 0.12f
}

/** Rendu du trait (pinceaux « texturés »). */
enum class BrushStyle(val label: String) {
    SMOOTH("Pinceau lisse"), PENCIL("Crayon (grain)"), MARKER("Marqueur"), AIRBRUSH("Aérographe (flou)"),
    CALLIGRAPHY("Calligraphie (plume biseautée)"),
    SCATTER("Pinceau texturé (empreintes dispersées)"),
    /** Crayon pixel : points calés sur la grille des pixels, carrés nets sans lissage (pixel art, retouches au pixel près). */
    PIXEL("Crayon pixel (net, au pixel près)")
}

enum class FillType(val label: String) {
    SOLID("Uni"), LINEAR("Dégradé linéaire"), RADIAL("Dégradé radial"),
    HATCH("Motif : hachures"), CROSS("Motif : quadrillage"), DOTS("Motif : points")
}

/** Animations d'apparition du texte (lettre par lettre). */
object TextAnims {
    val NAMES = listOf("Machine à écrire", "Fondu", "Montée", "Rebond", "Zoom")
}

/** Polices proposées pour l'outil Texte. */
object Fonts {
    val NAMES = listOf("Sans", "Sans gras", "Serif", "Serif gras", "Condensée", "Mono", "Manuscrite", "Décontractée")
    private val cache = HashMap<Int, Typeface>()
    fun typeface(i: Int): Typeface = cache.getOrPut(i) {
        when (i) {
            1 -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            2 -> Typeface.SERIF
            3 -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            4 -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            5 -> Typeface.MONOSPACE
            6 -> Typeface.create("cursive", Typeface.NORMAL)
            7 -> Typeface.create("casual", Typeface.NORMAL)
            else -> Typeface.SANS_SERIF
        }
    }
}

/**
 * Élément vectoriel immuable (coordonnées locales au calque).
 * Trait (color/width/style) et remplissage (fillColor, dégradé) sont séparés.
 */
class Stroke(
    val kind: ShapeKind,
    val points: FloatArray,
    val pressures: FloatArray?,
    val color: Int,
    val width: Float,
    val fillColor: Int? = null,
    val style: BrushStyle = BrushStyle.SMOOTH,
    /** TEXT : contenu (lignes séparées par \n). */
    val text: String? = null,
    /** TEXT : index de police. */
    val font: Int = 0,
    /** TEXT : angle en degrés. */
    val angle: Float = 0f,
    /** TEXT : apparition lettre par lettre (caractères / seconde, 0 = tout de suite). */
    val reveal: Float = 0f,
    val fillType: FillType = FillType.SOLID,
    val fillColor2: Int? = null,
    /** TEXT : style d'apparition (voir TextAnims). */
    val textAnim: Int = 0,
    /** Couche d'art (voir Art) : les zones peintes vont en « Couleur », sous les traits. */
    val art: Int = Art.LINE,
    /** Pièce rigide liée à un os (index), ou -1 pour une déformation souple selon la distance. */
    val bone: Int = -1,
    /** Effet de la pression du stylet : 0 = épaisseur, 1 = opacité, 2 = les deux (voir PressureFx). */
    val pressureFx: Int = 0,
    /** Trait invisible : ferme les zones de couleur sans apparaître au rendu final. */
    val invisible: Boolean = false,
    /** Pinceau texturé : dispersion des empreintes (en largeurs de trait) et nombre d'empreintes par pas. */
    val scatter: Float = 0.6f,
    val stamps: Int = 3,
    /** Pinceau texturé : grain des empreintes (null = rond ; « @craie »… = fourni ; sinon grain importé du projet). */
    val grain: String? = null,
) {
    val pointCount: Int get() = points.size / 2

    @Volatile private var pathCache: Path? = null
    @Volatile private var fillPathCache: Path? = null
    @Volatile private var boundsCache: RectF? = null
    @Volatile private var outlineCache: FloatArray? = null

    fun copy(
        kind: ShapeKind = this.kind, points: FloatArray = this.points, pressures: FloatArray? = this.pressures,
        color: Int = this.color, width: Float = this.width, fillColor: Int? = this.fillColor,
        style: BrushStyle = this.style, text: String? = this.text, font: Int = this.font, angle: Float = this.angle,
        reveal: Float = this.reveal, fillType: FillType = this.fillType, fillColor2: Int? = this.fillColor2,
        textAnim: Int = this.textAnim, art: Int = this.art, bone: Int = this.bone, pressureFx: Int = this.pressureFx,
        invisible: Boolean = this.invisible, scatter: Float = this.scatter, stamps: Int = this.stamps, grain: String? = this.grain,
    ) = Stroke(kind, points, pressures, color, width, fillColor, style, text, font, angle, reveal, fillType, fillColor2, textAnim, art, bone, pressureFx,
        invisible, scatter, stamps, grain)

    fun withFill(c: Int?) = copy(fillColor = c)

    val isClosable: Boolean
        get() = kind == ShapeKind.RECT || kind == ShapeKind.ELLIPSE || kind == ShapeKind.REGION ||
            ((kind == ShapeKind.FREEHAND || kind == ShapeKind.POLYLINE) && pointCount >= 3)

    /** Ce type d'élément dessine-t-il un contour ? */
    val hasLine: Boolean get() = kind != ShapeKind.REGION && kind != ShapeKind.TEXT

    fun path(): Path = pathCache ?: buildPath().also { pathCache = it }

    fun fillPath(): Path = fillPathCache ?: Path(path()).apply {
        if (kind == ShapeKind.REGION) fillType = Path.FillType.EVEN_ODD
        close()
    }.also { fillPathCache = it }

    private fun buildPath(): Path {
        val p = Path()
        val pts = points
        when (kind) {
            ShapeKind.FREEHAND -> {
                val n = pointCount
                if (n == 0) return p
                p.moveTo(pts[0], pts[1])
                if (n == 1) { p.lineTo(pts[0] + 0.01f, pts[1]); return p }
                for (i in 1 until n - 1) {
                    val x = pts[2 * i]; val y = pts[2 * i + 1]
                    p.quadTo(x, y, (x + pts[2 * i + 2]) / 2f, (y + pts[2 * i + 3]) / 2f)
                }
                p.lineTo(pts[2 * n - 2], pts[2 * n - 1])
            }
            ShapeKind.LINE -> { p.moveTo(pts[0], pts[1]); p.lineTo(pts[2], pts[3]) }
            ShapeKind.POLYLINE -> {
                if (pts.size >= 2) {
                    p.moveTo(pts[0], pts[1])
                    var i = 2
                    while (i + 1 < pts.size) { p.lineTo(pts[i], pts[i + 1]); i += 2 }
                    if (pointCount >= 3 && pts[0] == pts[pts.size - 2] && pts[1] == pts[pts.size - 1]) p.close()
                }
            }
            ShapeKind.REGION -> {
                var start = true
                var i = 0
                while (i + 1 < pts.size) {
                    val x = pts[i]; val y = pts[i + 1]
                    if (x.isNaN()) { p.close(); start = true } else if (start) { p.moveTo(x, y); start = false } else p.lineTo(x, y)
                    i += 2
                }
                p.close()
                p.fillType = Path.FillType.EVEN_ODD
            }
            ShapeKind.RECT -> p.addRect(rectOf(), Path.Direction.CW)
            ShapeKind.ELLIPSE -> p.addOval(rectOf(), Path.Direction.CW)
            ShapeKind.TEXT -> p.addRect(textBounds(), Path.Direction.CW)
        }
        return p
    }

    private fun rectOf() = RectF(min(points[0], points[2]), min(points[1], points[3]), max(points[0], points[2]), max(points[1], points[3]))

    /** Lignes de texte et métriques (police = width). */
    fun textLines(): List<String> = (text ?: "").split('\n')

    fun textPaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Fonts.typeface(font)
        textSize = max(1f, width)
    }

    /** Boîte du texte non pivoté, ancrée en (points[0], points[1]) = coin haut-gauche. */
    fun textBoxUnrotated(): RectF {
        val tp = textPaint()
        val lines = textLines()
        val w = lines.maxOfOrNull { tp.measureText(it) } ?: 0f
        val h = lines.size * tp.fontSpacing
        return RectF(points[0], points[1], points[0] + max(w, width * 0.5f), points[1] + h)
    }

    private fun textBounds(): RectF {
        val r = textBoxUnrotated()
        if (angle == 0f) return r
        val m = Matrix().apply { setRotate(angle, points[0], points[1]) }
        m.mapRect(r)
        return r
    }

    fun outline(): FloatArray = outlineCache ?: computeOutline().also { outlineCache = it }

    private fun computeOutline(): FloatArray = when (kind) {
        ShapeKind.FREEHAND, ShapeKind.LINE, ShapeKind.POLYLINE -> points
        ShapeKind.REGION -> points.filter { !it.isNaN() }.toFloatArray()
        ShapeKind.RECT -> {
            val r = rectOf()
            floatArrayOf(r.left, r.top, r.right, r.top, r.right, r.bottom, r.left, r.bottom, r.left, r.top)
        }
        ShapeKind.ELLIPSE -> {
            val r = rectOf()
            FloatArray(66) { i ->
                val a = 2.0 * PI * (i / 2) / 32.0
                if (i % 2 == 0) (r.centerX() + r.width() / 2 * cos(a)).toFloat() else (r.centerY() + r.height() / 2 * sin(a)).toFloat()
            }
        }
        ShapeKind.TEXT -> {
            val r = textBoxUnrotated()
            val o = floatArrayOf(r.left, r.top, r.right, r.top, r.right, r.bottom, r.left, r.bottom, r.left, r.top)
            if (angle != 0f) Matrix().apply { setRotate(angle, points[0], points[1]) }.mapPoints(o)
            o
        }
    }

    fun bounds(): RectF = boundsCache ?: run {
        val o = outline()
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        var i = 0
        while (i + 1 < o.size) {
            l = min(l, o[i]); r = max(r, o[i]); t = min(t, o[i + 1]); b = max(b, o[i + 1]); i += 2
        }
        if (l > r) { l = 0f; r = 0f; t = 0f; b = 0f }
        val m = if (kind == ShapeKind.TEXT || kind == ShapeKind.REGION) 1f else width * 0.75f + 1f
        RectF(l - m, t - m, r + m, b + m)
    }.also { boundsCache = it }

    fun hitTest(x: Float, y: Float, r: Float): Boolean {
        val b = bounds()
        if (x < b.left - r || x > b.right + r || y < b.top - r || y > b.bottom + r) return false
        if (kind == ShapeKind.TEXT || kind == ShapeKind.REGION) return containsPoint(x, y) || nearOutline(x, y, r + 2f)
        if (nearOutline(x, y, r + width / 2f)) return true
        return fillColor != null && containsPoint(x, y)
    }

    private fun nearOutline(x: Float, y: Float, lim: Float): Boolean {
        val o = outline()
        if (o.size == 2) return hypot(x - o[0], y - o[1]) <= lim
        var i = 0
        while (i + 3 < o.size) {
            if (distToSegment(x, y, o[i], o[i + 1], o[i + 2], o[i + 3]) <= lim) return true
            i += 2
        }
        return false
    }

    fun containsPoint(x: Float, y: Float): Boolean {
        if (!isClosable && kind != ShapeKind.TEXT) return false
        if (kind == ShapeKind.TEXT) {
            val inv = Matrix().apply { setRotate(-angle, points[0], points[1]) }
            val p = floatArrayOf(x, y); inv.mapPoints(p)
            return textBoxUnrotated().contains(p[0], p[1])
        }
        val fp = fillPath()
        val rb = RectF()
        fp.computeBounds(rb, true)
        if (!rb.contains(x, y)) return false
        val clip = Region(floor(rb.left).toInt() - 1, floor(rb.top).toInt() - 1, ceil(rb.right).toInt() + 1, ceil(rb.bottom).toInt() + 1)
        val reg = Region()
        reg.setPath(fp, clip)
        return reg.contains(x.roundToInt(), y.roundToInt())
    }

    /** Applique une matrice (sélection : déplacer, pivoter, redimensionner, retourner). */
    fun transformed(m: Matrix): Stroke {
        val v = FloatArray(9).also { m.getValues(it) }
        val det = v[Matrix.MSCALE_X] * v[Matrix.MSCALE_Y] - v[Matrix.MSKEW_X] * v[Matrix.MSKEW_Y]
        val k = sqrt(abs(det)).coerceAtLeast(0.01f)
        val axisAligned = abs(v[Matrix.MSKEW_X]) < 1e-4f && abs(v[Matrix.MSKEW_Y]) < 1e-4f
        return when {
            kind == ShapeKind.TEXT -> {
                val p = points.copyOf(); m.mapPoints(p)
                val rot = Math.toDegrees(kotlin.math.atan2(v[Matrix.MSKEW_Y].toDouble(), v[Matrix.MSCALE_X].toDouble())).toFloat()
                copy(points = p, width = width * k, angle = angle + rot)
            }
            (kind == ShapeKind.RECT || kind == ShapeKind.ELLIPSE) && !axisAligned -> {
                // Une forme pivotée devient une polyligne fermée
                val o = if (kind == ShapeKind.ELLIPSE) FloatArray(130) { i ->
                    val r = rectOf(); val a = 2.0 * PI * (i / 2) / 64.0
                    if (i % 2 == 0) (r.centerX() + r.width() / 2 * cos(a)).toFloat() else (r.centerY() + r.height() / 2 * sin(a)).toFloat()
                } else outline().copyOf()
                m.mapPoints(o)
                copy(kind = ShapeKind.POLYLINE, points = o, width = width * k)
            }
            else -> {
                val p = points.copyOf()
                if (kind == ShapeKind.REGION) {
                    var i = 0
                    while (i + 1 < p.size) {
                        if (!p[i].isNaN()) { val q = floatArrayOf(p[i], p[i + 1]); m.mapPoints(q); p[i] = q[0]; p[i + 1] = q[1] }
                        i += 2
                    }
                } else m.mapPoints(p)
                copy(points = p, width = if (kind == ShapeKind.REGION) width else width * k)
            }
        }
    }
}

fun distToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax; val dy = by - ay
    val len2 = dx * dx + dy * dy
    if (len2 < 1e-6f) return hypot(px - ax, py - ay)
    val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
    return hypot(px - (ax + t * dx), py - (ay + t * dy))
}

/**
 * Dessin nommé. Une même instance peut être exposée sur plusieurs images d'un calque :
 * c'est la substitution de dessins (modifier « A » modifie toutes ses expositions).
 */
class Drawing(var name: String = "", val strokes: MutableList<Stroke> = mutableListOf()) {
    constructor(strokes: MutableList<Stroke>) : this("", strokes)
    /** Marqueur d'animateur : 0 = aucun, 1 = clé, 2 = extrême (breakdown), 3 = intervalle. */
    var mark: Int = 0
    fun copy(newName: String = name) = Drawing(newName, strokes.toMutableList()).also { it.mark = mark }
}

/** Interpolation vers la clé suivante. */
enum class Interp(val label: String) {
    LINEAR("Linéaire"),
    EASE("Lissée (accélère puis ralentit)"),
    EASE_IN("Accélération progressive"),
    EASE_OUT("Décélération progressive"),
    HOLD("Maintien (saut à la clé suivante)"),
    BEZIER("Courbe personnalisée (Bézier)");

    fun apply(t: Float): Float = when (this) {
        LINEAR, BEZIER -> t
        EASE -> t * t * (3f - 2f * t)
        EASE_IN -> t * t
        EASE_OUT -> 1f - (1f - t) * (1f - t)
        HOLD -> 0f
    }
}

/** Courbe de Bézier cubique d'accélération (0,0)-(x1,y1)-(x2,y2)-(1,1), comme en CSS. */
fun cubicBezier(x1: Float, y1: Float, x2: Float, y2: Float, u: Float): Float {
    if (u <= 0f) return 0f
    if (u >= 1f) return 1f
    fun bx(t: Float) = 3 * (1 - t) * (1 - t) * t * x1 + 3 * (1 - t) * t * t * x2 + t * t * t
    fun by(t: Float) = 3 * (1 - t) * (1 - t) * t * y1 + 3 * (1 - t) * t * t * y2 + t * t * t
    var lo = 0f
    var hi = 1f
    var t = u
    repeat(30) {
        val x = bx(t)
        if (abs(x - u) < 1e-5f) return by(t)
        if (x < u) lo = t else hi = t
        t = (lo + hi) / 2f
    }
    return by(t)
}

/** Valeur d'une clé de transformation (équivalent fonctionnel d'un « peg »). */
data class Transform(
    val tx: Float = 0f,
    val ty: Float = 0f,
    val rotation: Float = 0f,
    val sx: Float = 1f,
    val sy: Float = 1f,
    val alpha: Float = 1f,
    /** Tremblement (amplitude en pixels de scène). */
    val shake: Float = 0f,
    val interp: Interp = Interp.LINEAR,
    /** Poignées de la courbe personnalisée (interp = BEZIER). */
    val bx1: Float = 0.25f,
    val by1: Float = 0.1f,
    val bx2: Float = 0.25f,
    val by2: Float = 1f,
) {
    fun ease(t: Float): Float = if (interp == Interp.BEZIER) cubicBezier(bx1, by1, bx2, by2, t) else interp.apply(t)

    companion object {
        val IDENTITY = Transform()
        fun lerp(a: Transform, b: Transform, t: Float) = Transform(
            a.tx + (b.tx - a.tx) * t, a.ty + (b.ty - a.ty) * t, a.rotation + (b.rotation - a.rotation) * t,
            a.sx + (b.sx - a.sx) * t, a.sy + (b.sy - a.sy) * t, a.alpha + (b.alpha - a.alpha) * t,
            a.shake + (b.shake - a.shake) * t, a.interp, a.bx1, a.by1, a.bx2, a.by2,
        )
    }
}

enum class LayerType { VECTOR, IMAGE, CAMERA, PARTICLES }

/**
 * Os de déformation (coordonnées locales du calque, pose de repos).
 * parent = index de l'os parent dans la liste (-1 = racine). angle en degrés.
 */
data class Bone(
    val parent: Int,
    val x: Float,
    val y: Float,
    val length: Float,
    val angle: Float,
    /** Nom anatomique (ex. « Coude G »). */
    val name: String = "",
    /** Limites anatomiques de rotation par rapport au repos (degrés). */
    val minA: Float = -180f,
    val maxA: Float = 180f,
    /** Os non entraîné par l'IK (bassin, buste) : la chaîne s'arrête avant lui. */
    val ikLock: Boolean = false,
) {
    val tipX: Float get() = x + length * cos(Math.toRadians(angle.toDouble())).toFloat()
    val tipY: Float get() = y + length * sin(Math.toRadians(angle.toDouble())).toFloat()
    fun clamp(a: Float): Float = a.coerceIn(minA, maxA)
}

/** Contrôleur de pose : un curseur 0..1 qui pilote plusieurs os (ex. « Fermer la main G »). */
data class PoseController(val name: String, val targets: Map<Int, Float>)

/** Couches d'un dessin (ordre d'affichage), comme Underlay / Colour / Line / Overlay. */
object Art {
    const val UNDER = 0
    const val COLOUR = 1
    const val LINE = 2
    const val OVER = 3
    val NAMES = listOf("Dessous", "Couleur", "Trait", "Dessus")
}

enum class BlendMode(val label: String) {
    NORMAL("Normal"), MULTIPLY("Produit"), SCREEN("Superposition claire (écran)"), OVERLAY("Incrustation"),
    DARKEN("Assombrir"), LIGHTEN("Éclaircir"), ADD("Addition (lumière)")
}

/** Effets d'un calque (non destructifs). */
data class LayerEffects(
    val blur: Float = 0f,
    val glow: Float = 0f,
    val glowColor: Int = 0xFFFFE082.toInt(),
    val shadow: Float = 0f,
    val shadowColor: Int = 0x99000000.toInt(),
    val hue: Float = 0f,
    val saturation: Float = 1f,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    /** Ondulation : amplitude (px), longueur d'onde (px), vitesse (cycles/s). */
    val wave: Float = 0f,
    val waveLength: Float = 200f,
    val waveSpeed: Float = 1f,
) {
    val hasColorAdjust get() = hue != 0f || saturation != 1f || brightness != 0f || contrast != 1f
    val isEmpty get() = blur == 0f && glow == 0f && shadow == 0f && wave == 0f && !hasColorAdjust

    companion object {
        private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
        private fun mixColor(a: Int, b: Int, t: Float): Int {
            fun ch(sh: Int) = (mix(((a ushr sh) and 0xFF).toFloat(), ((b ushr sh) and 0xFF).toFloat(), t) + 0.5f).toInt().coerceIn(0, 255) shl sh
            return ch(24) or ch(16) or ch(8) or ch(0)
        }

        /** Effets intermédiaires entre deux clés (animation des effets). */
        fun lerp(a: LayerEffects, b: LayerEffects, t: Float) = LayerEffects(
            mix(a.blur, b.blur, t), mix(a.glow, b.glow, t), mixColor(a.glowColor, b.glowColor, t),
            mix(a.shadow, b.shadow, t), mixColor(a.shadowColor, b.shadowColor, t),
            mix(a.hue, b.hue, t), mix(a.saturation, b.saturation, t), mix(a.brightness, b.brightness, t), mix(a.contrast, b.contrast, t),
            mix(a.wave, b.wave, t), mix(a.waveLength, b.waveLength, t), mix(a.waveSpeed, b.waveSpeed, t),
        )
    }
}

/**
 * Étalonnage de tout le film (appliqué à l'export) : courbe des tons (noirs, tons moyens, hautes lumières, contraste)
 * puis couleur (saturation, température). Valeurs de -1 à 1, sauf la saturation (1 = inchangée).
 */
data class ColorGrade(
    val shadows: Float = 0f,
    val midtones: Float = 0f,
    val highlights: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 1f,
    val temperature: Float = 0f,
) {
    val isNeutral get() = shadows == 0f && midtones == 0f && highlights == 0f && contrast == 0f && saturation == 1f && temperature == 0f

    /** Courbe des tons (0..1 → 0..1). */
    fun curve(x: Float): Float {
        var y = x + shadows * 0.25f * (1f - x) * (1f - x) + highlights * 0.25f * x * x
        y = y.coerceIn(0f, 1f)
        if (midtones != 0f) y = Math.pow(y.toDouble(), Math.pow(2.0, -midtones.toDouble())).toFloat()
        if (contrast != 0f) { val sm = y * y * (3f - 2f * y); y += contrast * (sm - y) }
        return y.coerceIn(0f, 1f)
    }

    /** Applique l'étalonnage au bitmap (sur place), éventuellement limité à un rectangle. */
    fun apply(b: Bitmap, area: android.graphics.Rect? = null) {
        if (isNeutral) return
        val lut = IntArray(256) { (curve(it / 255f) * 255f + 0.5f).toInt() }
        val warm = temperature * 20f
        val x0 = (area?.left ?: 0).coerceIn(0, b.width); val y0 = (area?.top ?: 0).coerceIn(0, b.height)
        val x1 = (area?.right ?: b.width).coerceIn(x0, b.width); val y1 = (area?.bottom ?: b.height).coerceIn(y0, b.height)
        val w = x1 - x0
        if (w <= 0 || y1 <= y0) return
        val row = IntArray(w)
        for (y in y0 until y1) {
            b.getPixels(row, 0, w, x0, y, w, 1)
            for (i in 0 until w) {
                val c = row[i]
                val a = c ushr 24
                if (a == 0) continue
                var r = lut[(c shr 16) and 0xFF] + warm
                var g = lut[(c shr 8) and 0xFF].toFloat()
                var bl = lut[c and 0xFF] - warm
                if (saturation != 1f) {
                    val l = 0.299f * r + 0.587f * g + 0.114f * bl
                    r = l + (r - l) * saturation; g = l + (g - l) * saturation; bl = l + (bl - l) * saturation
                }
                row[i] = (a shl 24) or (r.toInt().coerceIn(0, 255) shl 16) or (g.toInt().coerceIn(0, 255) shl 8) or bl.toInt().coerceIn(0, 255)
            }
            b.setPixels(row, 0, w, x0, y, w, 1)
        }
    }
}

/**
 * Déformeur animable d'un calque : enveloppe 3 × 3 (18 valeurs) ou courbe de Bézier (8 valeurs).
 * `rest` = position de repos (aucune déformation) ; `keys` = positions clés, interpolées entre elles.
 */
class Deformer(val kind: Int, val rest: FloatArray, val keys: TreeMap<Int, FloatArray> = TreeMap()) {
    fun pointsAt(frame: Int): FloatArray {
        if (keys.isEmpty()) return rest
        val a = keys.floorEntry(frame)
        val b = keys.ceilingEntry(frame)
        if (a == null) return b!!.value
        if (b == null || a.key == b.key) return a.value
        val t = (frame - a.key).toFloat() / (b.key - a.key)
        return FloatArray(rest.size) { a.value[it] + (b.value[it] - a.value[it]) * t }
    }

    fun isRest(p: FloatArray) = p.indices.all { kotlin.math.abs(p[it] - rest[it]) < 1e-3f }

    fun copy() = Deformer(kind, rest.copyOf(), TreeMap<Int, FloatArray>().apply { for ((k, v) in this@Deformer.keys) put(k, v.copyOf()) })

    companion object {
        const val ENVELOPE = 0
        const val CURVE = 1
        val NAMES = arrayOf("Enveloppe", "Courbe")
    }
}

/** Pose enregistrable : transformations, angles des os et nom du dessin exposé, par nom de calque. */
data class PoseData(
    val transforms: Map<String, Transform> = emptyMap(),
    val bones: Map<String, FloatArray> = emptyMap(),
    val drawings: Map<String, String> = emptyMap(),
) {
    companion object {
        fun lerp(a: PoseData, b: PoseData, t: Float): PoseData {
            val tr = HashMap<String, Transform>()
            for (k in a.transforms.keys + b.transforms.keys) {
                val x = a.transforms[k]; val y = b.transforms[k]
                tr[k] = if (x != null && y != null) Transform.lerp(x, y, t) else (x ?: y)!!
            }
            val bo = HashMap<String, FloatArray>()
            for (k in a.bones.keys + b.bones.keys) {
                val x = a.bones[k]; val y = b.bones[k]
                bo[k] = if (x != null && y != null) FloatArray(maxOf(x.size, y.size)) { j ->
                    val u = x.getOrElse(j) { 0f }; u + (y.getOrElse(j) { 0f } - u) * t
                } else (x ?: y)!!
            }
            val near = if (t < 0.5f) a else b
            val far = if (t < 0.5f) b else a
            return PoseData(tr, bo, far.drawings + near.drawings)
        }
    }
}

/** Curseur de poses enregistré dans le projet (équivalent d'un « master controller »). */
data class PoseSlider(val name: String, val names: List<String>, val poses: List<PoseData>, val value: Float = 0f)

enum class ParticlePreset(val label: String) {
    RAIN("Pluie"), SNOW("Neige"), SPARKS("Étincelles"), DUST("Poussière"), BUBBLES("Bulles"),
    CONFETTI("Confettis"), SMOKE("Fumée"), FIRE("Flammes")
}

data class ParticleSettings(
    val preset: ParticlePreset = ParticlePreset.RAIN,
    /** Particules par seconde. */
    val rate: Float = 80f,
    /** Vitesse (px/s). */
    val speed: Float = 900f,
    /** Direction en degrés (0 = droite, 90 = bas). */
    val angle: Float = 100f,
    /** Dispersion angulaire (degrés). */
    val spread: Float = 6f,
    /** Gravité (px/s²) vers le bas. */
    val gravity: Float = 200f,
    /** Vent (px/s²) horizontal. */
    val wind: Float = 0f,
    val size: Float = 3f,
    /** Durée de vie (s). */
    val life: Float = 2f,
    val color: Int = 0xCCB3E5FC.toInt(),
    val seed: Int = 7,
    /** Calque dont le dessin sert de particule (sprite personnalisé), ou null. */
    val spriteLayerId: String? = null,
) {
    companion object {
        fun of(p: ParticlePreset): ParticleSettings = when (p) {
            ParticlePreset.RAIN -> ParticleSettings(p, 120f, 1400f, 100f, 4f, 300f, 0f, 2.5f, 1.4f, 0xAA90CAF9.toInt())
            ParticlePreset.SNOW -> ParticleSettings(p, 40f, 120f, 90f, 25f, 10f, 15f, 6f, 9f, 0xEEFFFFFF.toInt())
            ParticlePreset.SPARKS -> ParticleSettings(p, 90f, 650f, -90f, 70f, 900f, 0f, 3f, 1.1f, 0xFFFFC107.toInt())
            ParticlePreset.DUST -> ParticleSettings(p, 25f, 40f, -90f, 180f, -5f, 8f, 5f, 4f, 0x66BCAAA4.toInt())
            ParticlePreset.BUBBLES -> ParticleSettings(p, 10f, 160f, -90f, 20f, -40f, 0f, 14f, 6f, 0xCC81D4FA.toInt())
            ParticlePreset.CONFETTI -> ParticleSettings(p, 60f, 500f, -90f, 50f, 600f, 0f, 9f, 3f, 0xFFE91E63.toInt())
            ParticlePreset.SMOKE -> ParticleSettings(p, 18f, 90f, -90f, 25f, -20f, 20f, 40f, 4f, 0x55757575)
            ParticlePreset.FIRE -> ParticleSettings(p, 70f, 220f, -90f, 25f, -150f, 0f, 22f, 0.9f, 0xCCFF7043.toInt())
        }
    }
}

class Layer(var name: String, val type: LayerType = LayerType.VECTOR, var id: String = newId()) {
    var visible = true
    var opacity = 1f
    var locked = false
    /** Calque guide (papier calque) : visible dans l'éditeur, jamais rendu dans les exports. */
    var guide = false

    /** Calque parent (hiérarchie de pegs : bras → avant-bras → main). */
    var parentId: String? = null
    /** Pivot en coordonnées de scène (null = centre de la scène). */
    var pivotX: Float? = null
    var pivotY: Float? = null
    /** Profondeur pour la parallaxe caméra (1 = normal, 0 = fixe, < 1 = lointain). */
    var depth = 1f
    var blend = BlendMode.NORMAL
    /** Masque : ce calque n'apparaît que sur le contenu du calque du dessous. */
    var clip = false
    /** Masque inversé : le calque est caché là où le calque du dessous a du contenu. */
    var clipInvert = false
    /** Limites anatomiques de rotation du calque (pantin découpé), en degrés ; null = libre. */
    var rotMin: Float? = null
    var rotMax: Float? = null
    /** Personnage d'origine (bibliothèque) : identifiant, et vrai pour le calque racine du personnage. */
    var sourceCharacter: String? = null
    var characterRoot = false
    /**
     * Raccord automatique : après le calque `patchOnto`, on redessine par-dessus la couleur de ce calque
     * (auto-patch : masque la jointure d'une articulation) ou seulement son trait (`patchLine`, trait isolé).
     */
    var patchOnto: String? = null
    var patchLine = false
    /** Calque synchronisé : expose le dessin de même nom que le calque `syncWith` (mâchoire ↔ bouche). */
    var syncWith: String? = null
    /** Calque cloné : partage la bibliothèque de dessins du calque `cloneOf` (minutage indépendant). */
    var cloneOf: String? = null
    /** Calque source d'un clone (lien rétabli après chargement ou copie). */
    var cloneSource: Layer? = null
    /** Déformeur animable (enveloppe ou courbe), ou null. */
    var deformer: Deformer? = null

    fun clampRotation(t: Transform): Transform {
        val lo = rotMin; val hi = rotMax
        if (lo == null || hi == null) return t
        return t.copy(rotation = t.rotation.coerceIn(lo, hi))
    }
    var effects = LayerEffects()
    /** Clés d'effets (effets animés) : vide = effets fixes (`effects`). */
    var effectKeys = TreeMap<Int, LayerEffects>()

    /** Effets à l'image donnée (interpolés entre les clés d'effets). */
    fun effectsAt(frame: Int): LayerEffects {
        if (effectKeys.isEmpty()) return effects
        val a = effectKeys.floorEntry(frame)
        val b = effectKeys.ceilingEntry(frame)
        if (a == null) return b!!.value
        if (b == null || a.key == b.key) return a.value
        return LayerEffects.lerp(a.value, b.value, (frame - a.key).toFloat() / (b.key - a.key))
    }
    var particles: ParticleSettings? = null

    /** Image de début d'exposition → dessin (instances partageables). */
    var drawings = TreeMap<Int, Drawing>()
    var transforms = TreeMap<Int, Transform>()

    var image: Bitmap? = null
    var imageData: String? = null
    /** Cadre fixe de l'image en coordonnées locales (null = ajustée à la scène du projet). */
    var imageRect: RectF? = null

    /** Squelette de déformation et clés d'angles (une valeur par os, en degrés, relative au repos). */
    var bones: MutableList<Bone> = mutableListOf()
    /** Limites anatomiques appliquées lors de la manipulation des os. */
    var limitsOn = true
    var controllers: MutableList<PoseController> = mutableListOf()

    /** Ramène des angles dans les limites anatomiques des os. */
    fun clampAngles(a: FloatArray): FloatArray =
        if (!limitsOn) a else FloatArray(a.size) { i -> bones.getOrNull(i)?.clamp(a[i]) ?: a[i] }
    var boneKeys = TreeMap<Int, FloatArray>()

    fun boneAnglesAt(frame: Int): FloatArray {
        val n = bones.size
        if (boneKeys.isEmpty() || n == 0) return FloatArray(n)
        val a = boneKeys.floorEntry(frame)
        val b = boneKeys.ceilingEntry(frame)
        fun pad(v: FloatArray) = FloatArray(n) { v.getOrElse(it) { 0f } }
        if (a == null) return pad(b!!.value)
        if (b == null || a.key == b.key) return pad(a.value)
        val t = (frame - a.key).toFloat() / (b.key - a.key)
        val va = pad(a.value); val vb = pad(b.value)
        return FloatArray(n) { va[it] + (vb[it] - va[it]) * t }
    }

    fun keyAt(frame: Int): Int? = drawings.floorKey(frame)
    fun drawingAt(frame: Int): Drawing? = drawings.floorEntry(frame)?.value

    /** Dessins distincts du calque (bibliothèque de substitution), dans l'ordre d'apparition. */
    /** Réserve : dessins disponibles pour la substitution mais exposés sur aucune image (ex. bouches A–X). */
    var reserve: MutableList<Drawing> = mutableListOf()

    fun pool(): List<Drawing> {
        val seen = IdentityHashMap<Drawing, Boolean>()
        val out = ArrayList<Drawing>()
        cloneSource?.let { src -> for (d in src.pool()) if (seen.put(d, true) == null) out.add(d) }
        for (d in drawings.values) if (seen.put(d, true) == null) out.add(d)
        for (d in reserve) if (seen.put(d, true) == null) out.add(d)
        return out
    }

    fun nextDrawingName(): String {
        val names = pool().map { it.name }.toSet()
        var n = 1
        while ("$n" in names) n++
        return "$n"
    }

    fun transformAt(frame: Int): Transform {
        if (transforms.isEmpty()) return Transform.IDENTITY
        val a = transforms.floorEntry(frame)
        val b = transforms.ceilingEntry(frame)
        if (a == null) return b!!.value
        if (b == null || a.key == b.key) return a.value
        val t = a.value.ease((frame - a.key).toFloat() / (b.key - a.key).toFloat())
        return Transform.lerp(a.value, b.value, t)
    }

    /** Copie profonde ; les dessins partagés le restent dans la copie. */
    fun deepCopy(keepId: Boolean = true, map: IdentityHashMap<Drawing, Drawing> = IdentityHashMap()): Layer {
        val l = Layer(name, type, if (keepId) id else newId())
        l.visible = visible; l.opacity = opacity; l.locked = locked; l.guide = guide
        l.parentId = parentId; l.pivotX = pivotX; l.pivotY = pivotY; l.depth = depth
        l.rotMin = rotMin; l.rotMax = rotMax; l.sourceCharacter = sourceCharacter; l.characterRoot = characterRoot
        l.blend = blend; l.clip = clip; l.clipInvert = clipInvert; l.effects = effects; l.particles = particles
        l.effectKeys = TreeMap(effectKeys)
        l.patchOnto = patchOnto; l.patchLine = patchLine; l.syncWith = syncWith; l.cloneOf = cloneOf
        l.deformer = deformer?.copy()
        val d = TreeMap<Int, Drawing>()
        for ((k, v) in drawings) d[k] = map.getOrPut(v) { v.copy() }
        l.reserve = reserve.map { r -> map.getOrPut(r) { r.copy() } }.toMutableList()
        l.drawings = d
        l.transforms = TreeMap(transforms)
        l.image = image
        l.imageData = imageData
        l.imageRect = imageRect?.let { RectF(it) }
        l.bones = bones.toMutableList()
        l.limitsOn = limitsOn
        l.controllers = controllers.toMutableList()
        l.boneKeys = TreeMap<Int, FloatArray>().apply { boneKeys.forEach { (k, v) -> put(k, v.copyOf()) } }
        return l
    }

    companion object {
        private var counter = 0
        fun newId(): String = java.lang.Long.toString(System.nanoTime(), 36) + (counter++ % 1000)
    }
}

/** Piste son (dialogue, musique). Données conservées dans le projet pour un fichier .ppa autonome. */
class AudioClip(
    var name: String,
    var mime: String,
    var data: String,
    var durationMs: Long,
    /** Niveau crête toutes les 10 ms (0..1), pour la forme d'onde et le lip-sync automatique. */
    var peaks: FloatArray,
    var offsetFrame: Int = 0,
    var volume: Float = 1f,
) {
    fun copy() = AudioClip(name, mime, data, durationMs, peaks, offsetFrame, volume)

    /** Niveau moyen sur la durée d'une image du projet. */
    fun levelAtFrame(frame: Int, fps: Int): Float {
        val t0 = (frame - offsetFrame) * 1000f / fps
        val t1 = t0 + 1000f / fps
        if (t1 <= 0 || peaks.isEmpty()) return 0f
        val i0 = (t0 / 10f).toInt().coerceAtLeast(0)
        val i1 = (t1 / 10f).toInt().coerceAtMost(peaks.size)
        if (i0 >= i1) return 0f
        var m = 0f
        for (i in i0 until i1) m = max(m, peaks[i])
        return m
    }
}

class Project(
    var name: String = "Sans titre",
    var width: Int = 1920,
    var height: Int = 1080,
    var fps: Int = 12,
    var frameCount: Int = 24,
) {
    var background: Int = Color.WHITE
    /** Identifiant stable d'un personnage de bibliothèque (null pour un projet ordinaire). */
    var characterId: String? = null
    /** Notes (origine, licence d'un personnage fourni…). */
    var notes: String? = null
    val layers = mutableListOf<Layer>()
    val palette = mutableListOf<Int>()
    /** Repères temporels : image → libellé. */
    var markers = TreeMap<Int, String>()
    /** Pistes son (voix, musique, bruitages), mixées à l'export. La première sert au lip-sync. */
    val audioTracks = mutableListOf<AudioClip>()
    /** Étalonnage du film, appliqué à l'export. */
    var grade = ColorGrade()
    /** Curseurs de poses enregistrés (tête de face ↔ profil…). */
    val poseSliders = mutableListOf<PoseSlider>()
    /** Grains de pinceau importés (identifiant → masque 64 × 64, alpha = encre). */
    val grains = LinkedHashMap<String, Bitmap>()
    var audio: AudioClip?
        get() = audioTracks.firstOrNull()
        set(v) {
            if (v == null) { if (audioTracks.isNotEmpty()) audioTracks.removeAt(0) }
            else if (audioTracks.isEmpty()) audioTracks.add(v) else audioTracks[0] = v
        }

    fun layerById(id: String?): Layer? = if (id == null) null else layers.firstOrNull { it.id == id }

    /** Rétablit le lien des calques clonés (source absente : le clone devient un calque ordinaire). */
    fun relinkClones() {
        for (l in layers) {
            val src = layerById(l.cloneOf)?.takeIf { it !== l && it.cloneOf == null }
            l.cloneSource = src
            if (src == null) l.cloneOf = null
        }
    }

    /** Dessin exposé d'un calque à cette image (calque synchronisé : dessin de même nom que son modèle). */
    fun drawingFor(l: Layer, frame: Int): Drawing? {
        val m = layerById(l.syncWith)?.takeIf { it !== l } ?: return l.drawingAt(frame)
        val n = m.drawingAt(frame)?.name ?: return null
        return l.pool().firstOrNull { it.name == n } ?: l.drawingAt(frame)
    }
    val camera: Layer? get() = layers.firstOrNull { it.type == LayerType.CAMERA }

    private fun localMatrix(layer: Layer, frame: Int, out: Matrix, depth: Float = 1f): Matrix {
        val t = layer.transformAt(frame)
        val px = layer.pivotX ?: (width / 2f)
        val py = layer.pivotY ?: (height / 2f)
        val sx = 1f + (t.sx - 1f) * depth
        val sy = 1f + (t.sy - 1f) * depth
        out.reset()
        out.setScale(sx, sy, px, py)
        out.postRotate(t.rotation * depth, px, py)
        out.postTranslate(t.tx * depth, t.ty * depth)
        if (t.shake != 0f) {
            out.postTranslate(t.shake * noise(frame, 1) * depth, t.shake * noise(frame, 2) * depth)
        }
        return out
    }

    /** Matrice du calque sans caméra (hiérarchie parent → enfant). */
    fun worldMatrix(layer: Layer, frame: Int, out: Matrix): Matrix {
        localMatrix(layer, frame, out)
        var p = layerById(layer.parentId)
        var guard = 0
        val tmp = Matrix()
        while (p != null && p !== layer && guard++ < 32) {
            localMatrix(p, frame, tmp)
            out.postConcat(tmp)
            p = layerById(p.parentId)
        }
        return out
    }

    /** Matrice de cadrage caméra pour une profondeur donnée (parallaxe). */
    fun cameraMatrix(frame: Int, depth: Float, out: Matrix): Matrix {
        out.reset()
        val cam = camera ?: return out
        if (!cam.visible || depth == 0f) return out
        return localMatrix(cam, frame, out, depth)
    }

    /** Matrice locale → scène finale (hiérarchie + caméra). */
    fun layerMatrix(layer: Layer, frame: Int, out: Matrix): Matrix {
        worldMatrix(layer, frame, out)
        if (layer.type != LayerType.CAMERA) {
            val c = cameraMatrix(frame, layer.depth, Matrix())
            out.postConcat(c)
        }
        return out
    }

    /** Vrai si `candidate` est `layer` ou l'un de ses descendants (évite les boucles de parenté). */
    fun isDescendant(candidate: Layer, layer: Layer): Boolean {
        var p: Layer? = candidate
        var guard = 0
        while (p != null && guard++ < 64) {
            if (p === layer) return true
            p = layerById(p.parentId)
        }
        return false
    }

    fun lastUsedFrame(): Int {
        var m = 0
        for (l in layers) {
            if (l.drawings.isNotEmpty()) m = max(m, l.drawings.lastKey())
            if (l.transforms.isNotEmpty()) m = max(m, l.transforms.lastKey())
            if (l.boneKeys.isNotEmpty()) m = max(m, l.boneKeys.lastKey())
        }
        return m
    }

    fun deepCopy(): Project {
        val p = Project(name, width, height, fps, frameCount)
        p.background = background
        p.characterId = characterId
        p.notes = notes
        val shared = IdentityHashMap<Drawing, Drawing>()
        layers.forEach { p.layers.add(it.deepCopy(map = shared)) }
        // Table de copie commune : un dessin partagé par un clone et sa source reste partagé
        p.relinkClones()
        p.palette.addAll(palette)
        p.markers = TreeMap(markers)
        audioTracks.forEach { p.audioTracks.add(it.copy()) }
        p.grade = grade
        p.poseSliders.addAll(poseSliders)
        p.grains.putAll(grains)
        return p
    }

    companion object {
        val DEFAULT_PALETTE = listOf(
            0xFF000000, 0xFFFFFFFF, 0xFF7F8C8D, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835,
            0xFF43A047, 0xFF00ACC1, 0xFF1E88E5, 0xFF3949AB, 0xFF8E24AA, 0xFFD81B60,
            0xFF6D4C41, 0xFFF1C27D, 0xFFC68642, 0xFF8D5524, 0xFF5D4037, 0xFF009A44,
        ).map { it.toInt() }

        fun createDefault(name: String = "Sans titre", w: Int = 1920, h: Int = 1080, fps: Int = 12): Project {
            val p = Project(name, w, h, fps, 24)
            val l = Layer("Calque 1")
            l.drawings[0] = Drawing("1")
            p.layers.add(l)
            p.palette.addAll(DEFAULT_PALETTE)
            return p
        }

        /** Bruit déterministe dans [-1, 1] (tremblement). */
        fun noise(frame: Int, channel: Int): Float {
            var h = frame * 374761393 + channel * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            h = h xor (h ushr 16)
            return ((h and 0xFFFF) / 32767.5f) - 1f
        }
    }
}

/** Rectangle entier utilitaire (évite une dépendance aux API récentes). */
fun RectF.toRectInt() = Rect(floor(left).toInt(), floor(top).toInt(), ceil(right).toInt(), ceil(bottom).toInt())

/** Marqueurs de dessins (repérage des clés, extrêmes et intervalles). */
object Marks {
    val NAMES = listOf("Aucun", "Clé", "Extrême", "Intervalle")
    val SHORT = listOf("", "C", "E", "I")
    val COLORS = listOf(0, 0xFF14213D.toInt(), 0xFF1F6FEB.toInt(), 0xFF8EB4F0.toInt())
    /** Le dessin passe-t-il le filtre (0 = tous, 1 = clés, 2 = clés et extrêmes) ? */
    fun accepts(filter: Int, mark: Int) = when (filter) {
        1 -> mark == 1
        2 -> mark == 1 || mark == 2
        else -> true
    }
}
