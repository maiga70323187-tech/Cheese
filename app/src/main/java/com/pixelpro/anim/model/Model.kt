package com.pixelpro.anim.model

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import java.util.TreeMap
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Type de trait vectoriel. */
enum class ShapeKind { FREEHAND, LINE, RECT, ELLIPSE }

/**
 * Trait vectoriel immuable (coordonnées locales au calque, en pixels de scène).
 * Le trait (ligne) et le remplissage sont séparés, comme dans les logiciels d'animation 2D pro :
 * on peut remplir une forme fermée sans toucher à son contour.
 */
class Stroke(
    val kind: ShapeKind,
    /** Paires x,y. Pour LINE / RECT / ELLIPSE : point de départ puis point d'arrivée. */
    val points: FloatArray,
    /** Pression par point (main levée uniquement), ou null pour une largeur constante. */
    val pressures: FloatArray?,
    val color: Int,
    val width: Float,
    val fillColor: Int? = null,
) {
    val pointCount: Int get() = points.size / 2

    @Volatile private var pathCache: Path? = null
    @Volatile private var fillPathCache: Path? = null
    @Volatile private var boundsCache: RectF? = null
    @Volatile private var outlineCache: FloatArray? = null

    fun withFill(c: Int?) = Stroke(kind, points, pressures, color, width, c)

    val isClosable: Boolean
        get() = kind == ShapeKind.RECT || kind == ShapeKind.ELLIPSE ||
            (kind == ShapeKind.FREEHAND && pointCount >= 3)

    fun path(): Path = pathCache ?: buildPath().also { pathCache = it }

    fun fillPath(): Path = fillPathCache ?: Path(path()).apply { close() }.also { fillPathCache = it }

    private fun buildPath(): Path {
        val p = Path()
        val pts = points
        when (kind) {
            ShapeKind.FREEHAND -> {
                val n = pointCount
                if (n == 0) return p
                p.moveTo(pts[0], pts[1])
                if (n == 1) {
                    p.lineTo(pts[0] + 0.01f, pts[1])
                    return p
                }
                for (i in 1 until n - 1) {
                    val x = pts[2 * i]
                    val y = pts[2 * i + 1]
                    val nx = pts[2 * i + 2]
                    val ny = pts[2 * i + 3]
                    p.quadTo(x, y, (x + nx) / 2f, (y + ny) / 2f)
                }
                p.lineTo(pts[2 * n - 2], pts[2 * n - 1])
            }
            ShapeKind.LINE -> {
                p.moveTo(pts[0], pts[1]); p.lineTo(pts[2], pts[3])
            }
            ShapeKind.RECT -> p.addRect(
                min(pts[0], pts[2]), min(pts[1], pts[3]),
                max(pts[0], pts[2]), max(pts[1], pts[3]), Path.Direction.CW
            )
            ShapeKind.ELLIPSE -> p.addOval(
                RectF(
                    min(pts[0], pts[2]), min(pts[1], pts[3]),
                    max(pts[0], pts[2]), max(pts[1], pts[3])
                ), Path.Direction.CW
            )
        }
        return p
    }

    /** Polyligne approximant le contour, pour les tests de contact (gomme, pipette). */
    fun outline(): FloatArray = outlineCache ?: computeOutline().also { outlineCache = it }

    private fun computeOutline(): FloatArray = when (kind) {
        ShapeKind.FREEHAND, ShapeKind.LINE -> points
        ShapeKind.RECT -> {
            val l = min(points[0], points[2]); val t = min(points[1], points[3])
            val r = max(points[0], points[2]); val b = max(points[1], points[3])
            floatArrayOf(l, t, r, t, r, b, l, b, l, t)
        }
        ShapeKind.ELLIPSE -> {
            val cx = (points[0] + points[2]) / 2f; val cy = (points[1] + points[3]) / 2f
            val rx = kotlin.math.abs(points[2] - points[0]) / 2f
            val ry = kotlin.math.abs(points[3] - points[1]) / 2f
            FloatArray(66) { i ->
                val a = 2.0 * PI * (i / 2) / 32.0
                if (i % 2 == 0) (cx + rx * cos(a)).toFloat() else (cy + ry * sin(a)).toFloat()
            }
        }
    }

    fun bounds(): RectF = boundsCache ?: run {
        val o = outline()
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        var i = 0
        while (i + 1 < o.size) {
            l = min(l, o[i]); r = max(r, o[i]); t = min(t, o[i + 1]); b = max(b, o[i + 1]); i += 2
        }
        if (l > r) { l = 0f; r = 0f; t = 0f; b = 0f }
        val m = width * 0.75f + 1f
        RectF(l - m, t - m, r + m, b + m)
    }.also { boundsCache = it }

    /** Vrai si le point (x,y) touche le trait à une distance r près (ou l'intérieur s'il est rempli). */
    fun hitTest(x: Float, y: Float, r: Float): Boolean {
        val b = bounds()
        if (x < b.left - r || x > b.right + r || y < b.top - r || y > b.bottom + r) return false
        val o = outline()
        val lim = r + width / 2f
        if (o.size == 2) return hypot(x - o[0], y - o[1]) <= lim
        var i = 0
        while (i + 3 < o.size) {
            if (distToSegment(x, y, o[i], o[i + 1], o[i + 2], o[i + 3]) <= lim) return true
            i += 2
        }
        return fillColor != null && containsPoint(x, y)
    }

    /** Vrai si le point est à l'intérieur de la forme fermée (fermeture automatique à main levée). */
    fun containsPoint(x: Float, y: Float): Boolean {
        if (!isClosable) return false
        val fp = fillPath()
        val rb = RectF()
        fp.computeBounds(rb, true)
        if (!rb.contains(x, y)) return false
        val clip = Region(
            floor(rb.left).toInt() - 1, floor(rb.top).toInt() - 1,
            ceil(rb.right).toInt() + 1, ceil(rb.bottom).toInt() + 1
        )
        val reg = Region()
        reg.setPath(fp, clip)
        return reg.contains(x.roundToInt(), y.roundToInt())
    }
}

fun distToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax; val dy = by - ay
    val len2 = dx * dx + dy * dy
    if (len2 < 1e-6f) return hypot(px - ax, py - ay)
    val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
    return hypot(px - (ax + t * dx), py - (ay + t * dy))
}

/** Un dessin = une liste de traits. Il est « exposé » (maintenu) jusqu'au dessin suivant du calque. */
class Drawing(val strokes: MutableList<Stroke> = mutableListOf()) {
    fun copy() = Drawing(strokes.toMutableList())
}

/** Valeur d'une clé de transformation (équivalent fonctionnel d'un « peg »). */
data class Transform(
    val tx: Float = 0f,
    val ty: Float = 0f,
    val rotation: Float = 0f,
    val sx: Float = 1f,
    val sy: Float = 1f,
    /** Accélération / décélération (ease in-out) vers la clé suivante. */
    val ease: Boolean = false,
) {
    companion object {
        val IDENTITY = Transform()
        fun lerp(a: Transform, b: Transform, t: Float) = Transform(
            a.tx + (b.tx - a.tx) * t,
            a.ty + (b.ty - a.ty) * t,
            a.rotation + (b.rotation - a.rotation) * t,
            a.sx + (b.sx - a.sx) * t,
            a.sy + (b.sy - a.sy) * t,
            a.ease,
        )
    }
}

enum class LayerType { VECTOR, IMAGE }

class Layer(var name: String, val type: LayerType = LayerType.VECTOR) {
    var visible = true
    var opacity = 1f
    var locked = false

    /** Clé = image de début d'exposition du dessin. */
    var drawings = TreeMap<Int, Drawing>()

    /** Clés de transformation interpolées. */
    var transforms = TreeMap<Int, Transform>()

    /** Calque image (référence / rotoscopie). */
    var image: Bitmap? = null
    var imageData: String? = null

    fun keyAt(frame: Int): Int? = drawings.floorKey(frame)
    fun drawingAt(frame: Int): Drawing? = drawings.floorEntry(frame)?.value

    fun transformAt(frame: Int): Transform {
        if (transforms.isEmpty()) return Transform.IDENTITY
        val a = transforms.floorEntry(frame)
        val b = transforms.ceilingEntry(frame)
        if (a == null) return b!!.value
        if (b == null || a.key == b.key) return a.value
        var t = (frame - a.key).toFloat() / (b.key - a.key).toFloat()
        if (a.value.ease) t = t * t * (3f - 2f * t)
        return Transform.lerp(a.value, b.value, t).copy(ease = a.value.ease)
    }

    fun deepCopy(): Layer {
        val l = Layer(name, type)
        l.visible = visible
        l.opacity = opacity
        l.locked = locked
        val d = TreeMap<Int, Drawing>()
        for ((k, v) in drawings) d[k] = v.copy()
        l.drawings = d
        l.transforms = TreeMap(transforms)
        l.image = image
        l.imageData = imageData
        return l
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
    val layers = mutableListOf<Layer>()
    val palette = mutableListOf<Int>()

    /** Matrice locale → scène d'un calque à une image donnée. Pivot = centre de la scène. */
    fun layerMatrix(layer: Layer, frame: Int, out: Matrix): Matrix {
        val t = layer.transformAt(frame)
        val cx = width / 2f
        val cy = height / 2f
        out.reset()
        out.setScale(t.sx, t.sy, cx, cy)
        out.postRotate(t.rotation, cx, cy)
        out.postTranslate(t.tx, t.ty)
        return out
    }

    fun lastUsedFrame(): Int {
        var m = 0
        for (l in layers) {
            if (l.drawings.isNotEmpty()) m = max(m, l.drawings.lastKey())
            if (l.transforms.isNotEmpty()) m = max(m, l.transforms.lastKey())
        }
        return m
    }

    fun deepCopy(): Project {
        val p = Project(name, width, height, fps, frameCount)
        p.background = background
        layers.forEach { p.layers.add(it.deepCopy()) }
        p.palette.addAll(palette)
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
            l.drawings[0] = Drawing()
            p.layers.add(l)
            p.palette.addAll(DEFAULT_PALETTE)
            return p
        }
    }
}
