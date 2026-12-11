package com.pixelpro.anim.engine

import android.graphics.RectF
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke

/**
 * Enveloppe de déformation 3 × 3 (carreau de Bézier biquadratique) posée sur un rectangle.
 * Points de contrôle numérotés ligne par ligne : 0 1 2 / 3 4 5 / 6 7 8 (4 = centre).
 * Au repos, les points sont régulièrement répartis et l'enveloppe ne change rien.
 */
class Envelope(rect: RectF) {
    val rect = RectF(rect).apply {
        if (width() < 1f) { left -= 0.5f; right += 0.5f }
        if (height() < 1f) { top -= 0.5f; bottom += 0.5f }
    }
    /** Points de contrôle (x, y) × 9, en coordonnées du dessin. */
    val points = FloatArray(18)

    init { reset() }

    fun reset() {
        for (j in 0..2) for (i in 0..2) {
            points[2 * (j * 3 + i)] = rect.left + rect.width() * i / 2f
            points[2 * (j * 3 + i) + 1] = rect.top + rect.height() * j / 2f
        }
    }

    val isIdentity: Boolean get() {
        val ref = Envelope(rect)
        return points.indices.all { kotlin.math.abs(points[it] - ref.points[it]) < 1e-3f }
    }

    fun map(x: Float, y: Float, out: FloatArray, o: Int) {
        val u = (x - rect.left) / rect.width()
        val v = (y - rect.top) / rect.height()
        val bu = floatArrayOf((1 - u) * (1 - u), 2 * u * (1 - u), u * u)
        val bv = floatArrayOf((1 - v) * (1 - v), 2 * v * (1 - v), v * v)
        var rx = 0f; var ry = 0f
        for (j in 0..2) for (i in 0..2) {
            val w = bu[i] * bv[j]
            rx += w * points[2 * (j * 3 + i)]
            ry += w * points[2 * (j * 3 + i) + 1]
        }
        out[o] = rx; out[o + 1] = ry
    }

    /** Déforme un élément ; formes et segments sont d'abord découpés pour se courber en douceur. */
    fun apply(s: Stroke): Stroke {
        val step = maxOf(4f, maxOf(rect.width(), rect.height()) / 48f)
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
}
