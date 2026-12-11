package com.pixelpro.anim.engine

import android.graphics.RectF
import com.pixelpro.anim.model.Deformer
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import kotlin.math.hypot

/**
 * Déformeur en courbe : le dessin suit une courbe de Bézier cubique (4 points).
 * Au repos, la courbe est un segment droit (points au 0, 1/3, 2/3, 1) et rien ne bouge.
 * Chaque point du dessin garde sa position le long du segment (t) et sa distance à celui-ci (d).
 */
class CurveDeformer(private val rest: FloatArray, private val cur: FloatArray) {
    private val ax = rest[0]; private val ay = rest[1]
    private val len = hypot(rest[6] - ax, rest[7] - ay).coerceAtLeast(1e-3f)
    private val ux = (rest[6] - ax) / len; private val uy = (rest[7] - ay) / len

    private fun bez(t: Float, o: Int): Float {
        val m = 1 - t
        return m * m * m * cur[o] + 3 * m * m * t * cur[2 + o] + 3 * m * t * t * cur[4 + o] + t * t * t * cur[6 + o]
    }

    private fun tangent(t: Float, o: Int): Float {
        val m = 1 - t
        return 3 * m * m * (cur[2 + o] - cur[o]) + 6 * m * t * (cur[4 + o] - cur[2 + o]) + 3 * t * t * (cur[6 + o] - cur[4 + o])
    }

    fun map(x: Float, y: Float, out: FloatArray, o: Int) {
        val qx = x - ax; val qy = y - ay
        val t = (qx * ux + qy * uy) / len
        val d = -qx * uy + qy * ux
        val tc = t.coerceIn(0f, 1f)
        var tx = tangent(tc, 0); var ty = tangent(tc, 1)
        val tl = hypot(tx, ty)
        if (tl < 1e-4f) { tx = ux; ty = uy } else { tx /= tl; ty /= tl }
        // Au-delà des extrémités, on prolonge en ligne droite selon la tangente
        val extra = (t - tc) * len
        out[o] = bez(tc, 0) + tx * extra - ty * d
        out[o + 1] = bez(tc, 1) + ty * extra + tx * d
    }

    fun apply(s: Stroke): Stroke = deformWith(s, maxOf(4f, len / 48f)) { x, y, out, i -> map(x, y, out, i) }
}

/** Points intermédiaires puis déformation point par point (formes converties en contour). */
internal fun deformWith(s: Stroke, step: Float, map: (Float, Float, FloatArray, Int) -> Unit): Stroke {
    val (kind, pts) = when (s.kind) {
        ShapeKind.FREEHAND, ShapeKind.TEXT -> s.kind to s.points
        ShapeKind.RECT, ShapeKind.ELLIPSE -> ShapeKind.POLYLINE to densify(s.outline(), step)
        ShapeKind.LINE -> ShapeKind.POLYLINE to densify(s.points, step)
        else -> s.kind to densify(s.points, step)
    }
    val out = FloatArray(pts.size)
    var i = 0
    while (i + 1 < pts.size) {
        if (pts[i].isNaN()) { out[i] = Float.NaN; out[i + 1] = Float.NaN } else map(pts[i], pts[i + 1], out, i)
        i += 2
    }
    return s.copy(kind = kind, points = out, pressures = if (pts.size == s.points.size) s.pressures else null)
}

object Deformers {
    /** Déformation d'un élément à l'image donnée (null = au repos, rien à faire). */
    fun at(d: Deformer, frame: Int): ((Stroke) -> Stroke)? {
        val pts = d.pointsAt(frame)
        if (d.isRest(pts)) return null
        return if (d.kind == Deformer.ENVELOPE) {
            val env = Envelope(RectF(d.rest[0], d.rest[1], d.rest[16], d.rest[17]))
            System.arraycopy(pts, 0, env.points, 0, 18)
            env::apply
        } else CurveDeformer(d.rest, pts)::apply
    }

    /** Déformeur posé sur un rectangle : enveloppe 3 × 3, ou courbe dans le sens de la plus grande dimension. */
    fun create(kind: Int, bounds: RectF): Deformer {
        val r = RectF(bounds).apply { inset(-width() * 0.04f - 2f, -height() * 0.04f - 2f) }
        val rest = if (kind == Deformer.ENVELOPE) {
            Envelope(r).points.copyOf()
        } else {
            val horiz = r.width() >= r.height()
            val ax = if (horiz) r.left else r.centerX(); val ay = if (horiz) r.centerY() else r.top
            val bx = if (horiz) r.right else r.centerX(); val by = if (horiz) r.centerY() else r.bottom
            FloatArray(8) { i -> val k = (i / 2) / 3f; if (i % 2 == 0) ax + (bx - ax) * k else ay + (by - ay) * k }
        }
        return Deformer(kind, rest)
    }
}
