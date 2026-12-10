package com.pixelpro.anim.engine

import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Outil Couper (mise au propre) : retire le morceau de trait touché, jusqu'aux croisements les plus proches
 * avec les autres traits (ou avec lui-même). Sert à supprimer d'un geste les bouts qui dépassent.
 */
object Cutter {

    /** Géométrie réellement dessinée (courbes lissées aplaties), avec pressions. */
    private class Poly(val pts: FloatArray, val prs: FloatArray?) {
        val n get() = pts.size / 2
        val cum: FloatArray = FloatArray(n).also {
            for (i in 1 until n) it[i] = it[i - 1] + hypot(pts[2 * i] - pts[2 * i - 2], pts[2 * i + 1] - pts[2 * i - 1])
        }
        val length get() = if (n == 0) 0f else cum[n - 1]
    }

    private fun cuttable(s: Stroke) = s.hasLine && s.kind != ShapeKind.TEXT && s.kind != ShapeKind.REGION

    /** Aplatit le tracé (mêmes courbes que Stroke.path()) ; les formes fermées deviennent une polyligne. */
    private fun flatten(s: Stroke): Poly {
        val p = s.points
        val n = s.pointCount
        val pr = s.pressures?.takeIf { s.kind == ShapeKind.FREEHAND && it.size == n }
        if (s.kind != ShapeKind.FREEHAND || n < 3) {
            val g = if (s.kind == ShapeKind.RECT || s.kind == ShapeKind.ELLIPSE) s.outline() else p
            return Poly(g.copyOf(), if (g === p) pr?.copyOf() else null)
        }
        val xs = ArrayList<Float>(n * 8)
        val ps = if (pr != null) ArrayList<Float>(n * 4) else null
        var cx = p[0]; var cy = p[1]; var cp = pr?.get(0) ?: 1f
        xs.add(cx); xs.add(cy); ps?.add(cp)
        for (i in 1 until n - 1) {
            val qx = p[2 * i]; val qy = p[2 * i + 1]
            val ex = (qx + p[2 * i + 2]) / 2f; val ey = (qy + p[2 * i + 3]) / 2f
            val ep = if (pr != null) (pr[i] + pr[i + 1]) / 2f else 1f
            for (k in 1..4) {
                val t = k / 4f; val u = 1 - t
                xs.add(u * u * cx + 2 * u * t * qx + t * t * ex)
                xs.add(u * u * cy + 2 * u * t * qy + t * t * ey)
                ps?.add(cp + (ep - cp) * t)
            }
            cx = ex; cy = ey; cp = ep
        }
        xs.add(p[2 * n - 2]); xs.add(p[2 * n - 1]); ps?.add(pr?.get(n - 1) ?: 1f)
        return Poly(xs.toFloatArray(), ps?.toFloatArray())
    }

    /** Intersection des segments [a,b] et [c,d] : paramètre sur [a,b] (0..1) ou NaN. */
    private fun segParam(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float): Float {
        val rx = bx - ax; val ry = by - ay; val sx = dx - cx; val sy = dy - cy
        val den = rx * sy - ry * sx
        if (abs(den) < 1e-9f) return Float.NaN
        val t = ((cx - ax) * sy - (cy - ay) * sx) / den
        val u = ((cx - ax) * ry - (cy - ay) * rx) / den
        return if (t in 0f..1f && u in 0f..1f) t else Float.NaN
    }

    /** Abscisses curvilignes des croisements du trait avec les autres traits et avec lui-même. */
    private fun crossings(a: Poly, others: List<Poly>): List<Float> {
        val out = ArrayList<Float>()
        val n = a.n
        val pa = a.pts
        fun addHit(i: Int, t: Float) { out.add(a.cum[i] + (a.cum[i + 1] - a.cum[i]) * t) }
        for (o in others) {
            val q = o.pts
            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            for (j in 0 until o.n) { minX = minOf(minX, q[2 * j]); maxX = maxOf(maxX, q[2 * j]); minY = minOf(minY, q[2 * j + 1]); maxY = maxOf(maxY, q[2 * j + 1]) }
            for (i in 0 until n - 1) {
                val ax = pa[2 * i]; val ay = pa[2 * i + 1]; val bx = pa[2 * i + 2]; val by = pa[2 * i + 3]
                if (maxOf(ax, bx) < minX || minOf(ax, bx) > maxX || maxOf(ay, by) < minY || minOf(ay, by) > maxY) continue
                for (j in 0 until o.n - 1) {
                    val t = segParam(ax, ay, bx, by, q[2 * j], q[2 * j + 1], q[2 * j + 2], q[2 * j + 3])
                    if (!t.isNaN()) addHit(i, t)
                }
            }
        }
        // Boucles du trait sur lui-même (segments non voisins)
        for (i in 0 until n - 1) for (j in i + 2 until n - 1) {
            if (i == 0 && j == n - 2 && hypot(pa[0] - pa[2 * n - 2], pa[1] - pa[2 * n - 1]) < 1e-3f) continue
            val t = segParam(pa[2 * i], pa[2 * i + 1], pa[2 * i + 2], pa[2 * i + 3], pa[2 * j], pa[2 * j + 1], pa[2 * j + 2], pa[2 * j + 3])
            if (t.isNaN()) continue
            addHit(i, t)
            val u = segParam(pa[2 * j], pa[2 * j + 1], pa[2 * j + 2], pa[2 * j + 3], pa[2 * i], pa[2 * i + 1], pa[2 * i + 2], pa[2 * i + 3])
            if (!u.isNaN()) addHit(j, u)
        }
        return out
    }

    /** Point du tracé le plus proche de (x, y) : abscisse curviligne et distance. */
    private fun nearest(a: Poly, x: Float, y: Float): Pair<Float, Float> {
        var best = Float.MAX_VALUE; var at = 0f
        val p = a.pts
        if (a.n == 1) return 0f to hypot(x - p[0], y - p[1])
        for (i in 0 until a.n - 1) {
            val ax = p[2 * i]; val ay = p[2 * i + 1]; val bx = p[2 * i + 2]; val by = p[2 * i + 3]
            val dx = bx - ax; val dy = by - ay
            val l2 = dx * dx + dy * dy
            val t = if (l2 < 1e-9f) 0f else (((x - ax) * dx + (y - ay) * dy) / l2).coerceIn(0f, 1f)
            val d = hypot(x - (ax + dx * t), y - (ay + dy * t))
            if (d < best) { best = d; at = a.cum[i] + (a.cum[i + 1] - a.cum[i]) * t }
        }
        return at to best
    }

    /** Morceau du tracé entre deux abscisses curvilignes. */
    private fun slice(a: Poly, from: Float, to: Float): Pair<FloatArray, FloatArray?> {
        val xs = ArrayList<Float>(); val ps = if (a.prs != null) ArrayList<Float>() else null
        fun at(s: Float) {
            var i = 0
            while (i < a.n - 2 && a.cum[i + 1] < s) i++
            val seg = a.cum[i + 1] - a.cum[i]
            val t = if (seg < 1e-9f) 0f else ((s - a.cum[i]) / seg).coerceIn(0f, 1f)
            xs.add(a.pts[2 * i] + (a.pts[2 * i + 2] - a.pts[2 * i]) * t)
            xs.add(a.pts[2 * i + 1] + (a.pts[2 * i + 3] - a.pts[2 * i + 1]) * t)
            a.prs?.let { ps!!.add(it[i] + (it[i + 1] - it[i]) * t) }
        }
        at(from)
        for (i in 0 until a.n) if (a.cum[i] > from && a.cum[i] < to) {
            xs.add(a.pts[2 * i]); xs.add(a.pts[2 * i + 1]); a.prs?.let { ps!!.add(it[i]) }
        }
        at(to)
        return xs.toFloatArray() to ps?.toFloatArray()
    }

    /**
     * Coupe le trait `s` à l'endroit touché (x, y, rayon r) : le morceau entre les deux croisements voisins est retiré.
     * @return null si le trait n'est pas touché, sinon les éléments de remplacement (éventuellement aucun).
     */
    fun cut(s: Stroke, others: List<Stroke>, x: Float, y: Float, r: Float): List<Stroke>? {
        if (!cuttable(s)) return null
        val b = s.bounds()
        if (x < b.left - r || x > b.right + r || y < b.top - r || y > b.bottom + r) return null
        val a = flatten(s)
        if (a.n < 2) return null
        val (at, d) = nearest(a, x, y)
        if (d > r + s.width / 2f) return null
        val polys = others.filter { it !== s && cuttable(it) }.map { flatten(it) }
        val eps = max(0.5f, a.length * 1e-4f)
        val hits = crossings(a, polys).filter { it > eps && it < a.length - eps }.sorted()
        val lo = hits.lastOrNull { it < at }
        val hi = hits.firstOrNull { it > at }
        val out = ArrayList<Stroke>()
        if (s.fillColor != null && s.isClosable) out.add(Eraser.splitFill(s)[0])
        val kind = if (s.kind == ShapeKind.FREEHAND) ShapeKind.FREEHAND else ShapeKind.POLYLINE
        fun piece(from: Float, to: Float) {
            if (to - from < 0.5f) return
            val (pts, prs) = slice(a, from, to)
            if (pts.size >= 4) out.add(s.copy(kind = kind, points = pts, pressures = prs, fillColor = null))
        }
        val closed = hypot(a.pts[0] - a.pts[2 * a.n - 2], a.pts[1] - a.pts[2 * a.n - 1]) < 1e-3f
        if (closed && hits.isNotEmpty()) {
            // Boucle : le morceau retiré peut passer par le point de départ
            when {
                lo == null -> piece(hi!!, hits.last())
                hi == null -> piece(hits.first(), lo)
                else -> {
                    val (p1, r1) = slice(a, hi, a.length)
                    val (p2, r2) = slice(a, 0f, lo)
                    val pts = p1 + p2.copyOfRange(2, p2.size)
                    val prs = if (r1 != null && r2 != null) r1 + r2.copyOfRange(1, r2.size) else null
                    if (pts.size >= 4) out.add(s.copy(kind = kind, points = pts, pressures = prs, fillColor = null))
                }
            }
            return out
        }
        if (lo != null) piece(0f, lo)
        if (hi != null) piece(hi, a.length)
        return out
    }
}
