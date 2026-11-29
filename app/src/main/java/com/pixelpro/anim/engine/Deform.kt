package com.pixelpro.anim.engine

import android.graphics.Color
import android.graphics.Matrix
import com.pixelpro.anim.model.Bone
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.distToSegment
import kotlin.math.max
import kotlin.math.min

/**
 * Déformation par os (cinématique directe) : chaque point est déplacé par un mélange pondéré
 * des os les plus proches (pondération par la distance au segment de l'os en pose de repos).
 */
class BoneDeformer(private val bones: List<Bone>, angles: FloatArray) {
    /** Matrice repos → pose de chaque os. */
    val matrices: Array<Matrix> = Array(bones.size) { Matrix() }

    init {
        for (i in bones.indices) {
            val b = bones[i]
            val m = matrices[i]
            m.setRotate(angles.getOrElse(i) { 0f }, b.x, b.y)
            val p = b.parent
            if (p in 0 until i) m.postConcat(matrices[p])
        }
    }

    /** Position posée de l'articulation et de l'extrémité d'un os. */
    fun posed(i: Int): FloatArray {
        val b = bones[i]
        val q = floatArrayOf(b.x, b.y, b.tipX, b.tipY)
        matrices[i].mapPoints(q)
        return q
    }

    private val tmp = FloatArray(2)
    private val w = FloatArray(bones.size)

    fun map(x: Float, y: Float, out: FloatArray, o: Int) {
        var sum = 0f
        for (i in bones.indices) {
            val b = bones[i]
            val d = distToSegment(x, y, b.x, b.y, b.tipX, b.tipY) + 1f
            val k = 1f / (d * d * d * d)
            w[i] = k
            sum += k
        }
        var rx = 0f
        var ry = 0f
        for (i in bones.indices) {
            tmp[0] = x; tmp[1] = y
            matrices[i].mapPoints(tmp)
            val k = w[i] / sum
            rx += tmp[0] * k
            ry += tmp[1] * k
        }
        out[o] = rx
        out[o + 1] = ry
    }

    fun apply(s: Stroke): Stroke {
        // Pièce rigide : suit exactement son os
        if (s.bone in matrices.indices) return s.transformed(matrices[s.bone])
        val (kind, pts) = deformable(s)
        val out = FloatArray(pts.size)
        var i = 0
        while (i + 1 < pts.size) {
            if (pts[i].isNaN()) { out[i] = Float.NaN; out[i + 1] = Float.NaN } else map(pts[i], pts[i + 1], out, i)
            i += 2
        }
        val pr = if (kind == ShapeKind.FREEHAND && pts.size == s.points.size) s.pressures else null
        return s.copy(kind = kind, points = out, pressures = pr)
    }
}

/** Ajoute des points intermédiaires pour que les longs segments se plient en douceur. */
fun densify(p: FloatArray, step: Float): FloatArray {
    if (p.size < 4) return p
    val out = ArrayList<Float>(p.size * 2)
    out.add(p[0]); out.add(p[1])
    var i = 2
    while (i + 1 < p.size) {
        val x0 = p[i - 2]; val y0 = p[i - 1]; val x1 = p[i]; val y1 = p[i + 1]
        if (!x0.isNaN() && !x1.isNaN()) {
            val n = min(64, (kotlin.math.hypot(x1 - x0, y1 - y0) / step).toInt())
            for (k in 1 until n) { out.add(x0 + (x1 - x0) * k / n); out.add(y0 + (y1 - y0) * k / n) }
        }
        out.add(x1); out.add(y1)
        i += 2
    }
    return out.toFloatArray()
}

/** Géométrie déformable d'un élément (formes converties en contour). */
internal fun deformable(s: Stroke): Pair<ShapeKind, FloatArray> = when (s.kind) {
    ShapeKind.RECT, ShapeKind.ELLIPSE -> ShapeKind.POLYLINE to densify(s.outline(), 12f)
    ShapeKind.LINE -> ShapeKind.POLYLINE to densify(s.points, 12f)
    ShapeKind.TEXT -> s.kind to s.points
    else -> s.kind to densify(s.points, 12f)
}

/** Ondulation animée (drapeau, eau, herbe) : déplacement sinusoïdal perpendiculaire. */
class WaveDeformer(private val amp: Float, private val length: Float, private val speed: Float, private val time: Float) {
    fun apply(s: Stroke): Stroke {
        if (s.kind == ShapeKind.TEXT) return s
        val (kind, pts) = deformable(s)
        val out = pts.copyOf()
        val k = (2 * Math.PI / length.coerceAtLeast(1f)).toFloat()
        val ph = (2 * Math.PI * speed * time).toFloat()
        var i = 0
        while (i + 1 < out.size) {
            if (!out[i].isNaN()) {
                out[i + 1] += amp * kotlin.math.sin(out[i] * k + ph)
                out[i] += amp * 0.35f * kotlin.math.sin(out[i + 1] * k * 0.7f + ph * 1.3f)
            }
            i += 2
        }
        return s.copy(kind = kind, points = out, pressures = if (pts.size == s.points.size) s.pressures else null)
    }
}

/** Cinématique inverse (CCD) : oriente la chaîne d'os pour amener l'extrémité vers la cible. */
object IK {
    fun solve(
        bones: List<Bone>, angles: FloatArray, end: Int, gx: Float, gy: Float,
        maxChain: Int = 4, iterations: Int = 20, limits: Boolean = false,
    ): FloatArray {
        val a = FloatArray(bones.size) { angles.getOrElse(it) { 0f }.let { v -> if (limits) bones[it].clamp(v) else v } }
        val chain = ArrayList<Int>()
        var b = end
        while (b >= 0 && chain.size < maxChain && !bones[b].ikLock) { chain.add(b); b = bones[b].parent }
        repeat(iterations) {
            for (j in chain) {
                val d = BoneDeformer(bones, a)
                val tip = d.posed(end)
                val jt = d.posed(j)
                val a1 = kotlin.math.atan2(tip[3] - jt[1], tip[2] - jt[0])
                val a2 = kotlin.math.atan2(gy - jt[1], gx - jt[0])
                var delta = Math.toDegrees((a2 - a1).toDouble()).toFloat()
                while (delta > 180f) delta -= 360f
                while (delta < -180f) delta += 360f
                a[j] += delta
                if (limits) a[j] = bones[j].clamp(a[j])
            }
            val t = BoneDeformer(bones, a).posed(end)
            if (kotlin.math.hypot(t[2] - gx, t[3] - gy) < 0.5f) return a
        }
        return a
    }
}

/** Intervalles automatiques (morphing) entre deux dessins clés. */
object Morph {
    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun lerpColor(a: Int, b: Int, t: Float) = Color.argb(
        lerp(Color.alpha(a).toFloat(), Color.alpha(b).toFloat(), t).toInt(),
        lerp(Color.red(a).toFloat(), Color.red(b).toFloat(), t).toInt(),
        lerp(Color.green(a).toFloat(), Color.green(b).toFloat(), t).toInt(),
        lerp(Color.blue(a).toFloat(), Color.blue(b).toFloat(), t).toInt(),
    )

    /** Rééchantillonne une polyligne en n points régulièrement espacés. */
    fun resample(p: FloatArray, n: Int): FloatArray {
        val m = p.size / 2
        if (m == 0) return FloatArray(2 * n)
        if (m == 1) return FloatArray(2 * n) { p[it % 2] }
        val acc = FloatArray(m)
        for (i in 1 until m) acc[i] = acc[i - 1] + kotlin.math.hypot(p[2 * i] - p[2 * i - 2], p[2 * i + 1] - p[2 * i - 1])
        val total = max(acc[m - 1], 1e-3f)
        val out = FloatArray(2 * n)
        var seg = 1
        for (k in 0 until n) {
            val d = total * k / (n - 1).coerceAtLeast(1)
            while (seg < m - 1 && acc[seg] < d) seg++
            val d0 = acc[seg - 1]; val d1 = acc[seg]
            val t = if (d1 - d0 < 1e-6f) 0f else ((d - d0) / (d1 - d0)).coerceIn(0f, 1f)
            out[2 * k] = lerp(p[2 * seg - 2], p[2 * seg], t)
            out[2 * k + 1] = lerp(p[2 * seg - 1], p[2 * seg + 1], t)
        }
        return out
    }

    private fun geometry(s: Stroke): FloatArray = when (s.kind) {
        ShapeKind.RECT, ShapeKind.ELLIPSE -> s.outline()
        else -> s.points
    }

    fun between(a: Stroke, b: Stroke, t: Float): Stroke {
        if (a.kind == ShapeKind.TEXT || b.kind == ShapeKind.TEXT || a.kind == ShapeKind.REGION || b.kind == ShapeKind.REGION) {
            return if (t < 0.5f) a else b
        }
        val sameSimple = a.kind == b.kind && a.points.size == b.points.size && (a.kind == ShapeKind.RECT || a.kind == ShapeKind.ELLIPSE || a.kind == ShapeKind.LINE)
        val pts: FloatArray
        val kind: ShapeKind
        if (sameSimple) {
            pts = FloatArray(a.points.size) { lerp(a.points[it], b.points[it], t) }
            kind = a.kind
        } else {
            val n = max(a.pointCount, b.pointCount).coerceIn(2, 400)
            val pa = resample(geometry(a), n)
            val pb = resample(geometry(b), n)
            pts = FloatArray(pa.size) { lerp(pa[it], pb[it], t) }
            kind = if (a.kind == ShapeKind.FREEHAND && b.kind == ShapeKind.FREEHAND) ShapeKind.FREEHAND else ShapeKind.POLYLINE
        }
        val fill = when {
            a.fillColor != null && b.fillColor != null -> lerpColor(a.fillColor, b.fillColor, t)
            else -> if (t < 0.5f) a.fillColor else b.fillColor
        }
        return a.copy(kind = kind, points = pts, pressures = null, color = lerpColor(a.color, b.color, t), width = lerp(a.width, b.width, t), fillColor = fill)
    }

    /** Dessin intermédiaire : traits appariés par ordre ; les traits sans partenaire apparaissent / disparaissent à mi-parcours. */
    fun between(a: Drawing, b: Drawing, t: Float, name: String): Drawing {
        val out = ArrayList<Stroke>()
        val n = max(a.strokes.size, b.strokes.size)
        for (i in 0 until n) {
            val sa = a.strokes.getOrNull(i)
            val sb = b.strokes.getOrNull(i)
            when {
                sa != null && sb != null -> out.add(between(sa, sb, t))
                sa != null && t < 0.5f -> out.add(sa)
                sb != null && t >= 0.5f -> out.add(sb)
            }
        }
        return Drawing(name, out)
    }
}
