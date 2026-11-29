package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Peinture de zones délimitées par plusieurs traits (pot de peinture « pro ») avec fermeture
 * des petits trous, et vectorisation d'images (dessins papier numérisés).
 * Principe : rasterisation → remplissage par diffusion → dilatation → contours (marching squares)
 * → simplification → zone vectorielle (REGION, règle pair-impair pour les trous).
 */
object RegionFill {

    enum class Failure { ON_LINE, OPEN, OUTSIDE }

    class Result(val points: FloatArray?, val failure: Failure?)

    private fun isLine(s: Stroke) = s.hasLine && s.kind != ShapeKind.TEXT

    /** @param gap taille maximale des trous à fermer (unités locales). */
    fun fill(strokes: List<Stroke>, x: Float, y: Float, gap: Float, maxRes: Int = 1200): Result {
        val lines = strokes.filter { isLine(it) }
        if (lines.isEmpty()) return Result(null, Failure.OUTSIDE)
        val u = RectF(lines[0].bounds())
        lines.forEach { u.union(it.bounds()) }
        if (!u.contains(x, y)) return Result(null, Failure.OUTSIDE)
        val margin = gap + 6f
        u.inset(-margin, -margin)
        val s = min(4f, maxRes / max(u.width(), u.height()))
        val w = ceil(u.width() * s).toInt() + 2
        val h = ceil(u.height() * s).toInt() + 2
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(s, s)
        c.translate(-u.left, -u.top)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = Color.BLACK; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        var maxW = 0f
        for (st in lines) {
            paint.strokeWidth = st.width + gap
            maxW = max(maxW, st.width)
            c.drawPath(st.path(), paint)
        }
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        bmp.recycle()
        val barrier = BooleanArray(w * h) { (px[it] ushr 24) > 60 }
        val sx = ((x - u.left) * s).toInt().coerceIn(0, w - 1)
        val sy = ((y - u.top) * s).toInt().coerceIn(0, h - 1)
        if (barrier[sy * w + sx]) return Result(null, Failure.ON_LINE)
        val mask = BooleanArray(w * h)
        val stack = IntArray(w * h)
        var sp = 0
        stack[sp++] = sy * w + sx
        mask[sy * w + sx] = true
        while (sp > 0) {
            val i = stack[--sp]
            val ix = i % w
            val iy = i / w
            if (ix == 0 || iy == 0 || ix == w - 1 || iy == h - 1) return Result(null, Failure.OPEN)
            for (n in intArrayOf(i - 1, i + 1, i - w, i + w)) {
                if (!mask[n] && !barrier[n]) { mask[n] = true; stack[sp++] = n }
            }
        }
        // Dilatation : la zone passe sous les traits (aucun liseré blanc)
        val r = ceil((gap / 2f + maxW / 2f) * s).toInt().coerceIn(1, 40)
        val dil = dilate(mask, w, h, r)
        val loops = trace(dil, w, h)
        if (loops.isEmpty()) return Result(null, Failure.OPEN)
        return Result(toLocal(loops, s, u.left, u.top, 0.7f), null)
    }

    /** Vectorise les zones sombres d'une image (encre) dans le rectangle `dst` (coordonnées de scène). */
    fun vectorize(src: Bitmap, threshold: Int, dst: RectF, maxRes: Int = 1000): FloatArray? {
        val k = min(1f, maxRes / max(src.width, src.height).toFloat())
        val bw = max(1, (src.width * k).toInt())
        val bh = max(1, (src.height * k).toInt())
        val b = if (k < 1f) Bitmap.createScaledBitmap(src, bw, bh, true) else src
        val px = IntArray(bw * bh)
        b.getPixels(px, 0, bw, 0, 0, bw, bh)
        val mask = BooleanArray(bw * bh) {
            val c = px[it]
            val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
            (c ushr 24) > 128 && lum < threshold
        }
        val loops = trace(mask, bw, bh)
        if (loops.isEmpty()) return null
        val s = bw / dst.width()
        return toLocal(loops, s, dst.left, dst.top, 0.9f)
    }

    private fun toLocal(loops: List<FloatArray>, s: Float, ox: Float, oy: Float, eps: Float): FloatArray {
        val out = ArrayList<Float>()
        for (loop in loops) {
            val simp = simplify(loop, eps)
            if (simp.size < 6) continue
            if (out.isNotEmpty()) { out.add(Float.NaN); out.add(Float.NaN) }
            var i = 0
            while (i + 1 < simp.size) {
                out.add((simp[i] + 0.5f) / s + ox)
                out.add((simp[i + 1] + 0.5f) / s + oy)
                i += 2
            }
        }
        return out.toFloatArray()
    }

    /** Dilatation carrée (distance de Tchebychev) séparable en O(w·h). */
    fun dilate(m: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        val dist = IntArray(max(w, h))
        for (y in 0 until h) {
            var last = -1_000_000
            for (x in 0 until w) { if (m[y * w + x]) last = x; dist[x] = x - last }
            last = 1_000_000
            for (x in w - 1 downTo 0) {
                if (m[y * w + x]) last = x
                tmp[y * w + x] = min(dist[x], last - x) <= r
            }
        }
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            var last = -1_000_000
            for (y in 0 until h) { if (tmp[y * w + x]) last = y; dist[y] = y - last }
            last = 1_000_000
            for (y in h - 1 downTo 0) {
                if (tmp[y * w + x]) last = y
                out[y * w + x] = min(dist[y], last - y) <= r
            }
        }
        return out
    }

    // Segments par cas (arêtes : 0 haut, 1 droite, 2 bas, 3 gauche)
    private val CASES: Array<IntArray> = arrayOf(
        intArrayOf(), intArrayOf(3, 2), intArrayOf(2, 1), intArrayOf(3, 1),
        intArrayOf(0, 1), intArrayOf(0, 1, 3, 2), intArrayOf(0, 2), intArrayOf(0, 3),
        intArrayOf(0, 3), intArrayOf(0, 2), intArrayOf(0, 3, 2, 1), intArrayOf(0, 1),
        intArrayOf(3, 1), intArrayOf(1, 2), intArrayOf(3, 2), intArrayOf(),
    )

    /** Contours fermés (coordonnées pixels) d'un masque, par marching squares. */
    fun trace(m: BooleanArray, w: Int, h: Int): List<FloatArray> {
        fun at(x: Int, y: Int) = x in 0 until w && y in 0 until h && m[y * w + x]
        val stride = 2L * (h + 4)
        fun key(dx2: Int, dy2: Int): Long = (dx2 + 4).toLong() * stride + (dy2 + 4)
        val adj = HashMap<Long, LongArray>()
        val deg = HashMap<Long, Int>()
        fun link(a: Long, b: Long) {
            for ((p, q) in listOf(a to b, b to a)) {
                val arr = adj.getOrPut(p) { LongArray(2) { Long.MIN_VALUE } }
                val n = deg[p] ?: 0
                if (n < 2) { arr[n] = q; deg[p] = n + 1 }
            }
        }
        for (y in -1 until h) for (x in -1 until w) {
            val c = (if (at(x, y)) 8 else 0) or (if (at(x + 1, y)) 4 else 0) or (if (at(x + 1, y + 1)) 2 else 0) or (if (at(x, y + 1)) 1 else 0)
            val segs = CASES[c]
            var i = 0
            while (i + 1 < segs.size) {
                link(edgeKey(x, y, segs[i], ::key), edgeKey(x, y, segs[i + 1], ::key))
                i += 2
            }
        }
        val visited = HashSet<Long>()
        val loops = ArrayList<FloatArray>()
        for (start in adj.keys) {
            if (start in visited) continue
            val pts = ArrayList<Float>()
            var prev = Long.MIN_VALUE
            var cur = start
            var guard = 0
            while (guard++ < 4_000_000) {
                visited.add(cur)
                pts.add(((cur / stride) - 4).toFloat() / 2f)
                pts.add(((cur % stride) - 4).toFloat() / 2f)
                val nb = adj[cur] ?: break
                val next = if (nb[0] != prev) nb[0] else nb[1]
                if (next == Long.MIN_VALUE || next == start) break
                prev = cur
                cur = next
                if (cur in visited) break
            }
            if (pts.size >= 8) loops.add(pts.toFloatArray())
        }
        return loops
    }

    private inline fun edgeKey(x: Int, y: Int, e: Int, key: (Int, Int) -> Long): Long = when (e) {
        0 -> key(2 * x + 1, 2 * y)
        1 -> key(2 * x + 2, 2 * y + 1)
        2 -> key(2 * x + 1, 2 * y + 2)
        else -> key(2 * x, 2 * y + 1)
    }

    /** Douglas-Peucker sur polygone fermé. */
    fun simplify(p: FloatArray, eps: Float): FloatArray {
        val n = p.size / 2
        if (n < 4) return p
        val keep = BooleanArray(n)
        keep[0] = true; keep[n - 1] = true
        // Point le plus éloigné du premier : découpe le polygone fermé en deux polylignes
        var far = 0
        var best = -1f
        for (i in 1 until n) {
            val d = abs(p[2 * i] - p[0]) + abs(p[2 * i + 1] - p[1])
            if (d > best) { best = d; far = i }
        }
        keep[far] = true
        val stack = ArrayDeque<IntArray>()
        stack.addLast(intArrayOf(0, far)); stack.addLast(intArrayOf(far, n - 1))
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast().let { it[0] to it[1] }
            if (b - a < 2) continue
            var idx = -1
            var md = eps
            for (i in a + 1 until b) {
                val d = com.pixelpro.anim.model.distToSegment(p[2 * i], p[2 * i + 1], p[2 * a], p[2 * a + 1], p[2 * b], p[2 * b + 1])
                if (d > md) { md = d; idx = i }
            }
            if (idx >= 0) {
                keep[idx] = true
                stack.addLast(intArrayOf(a, idx)); stack.addLast(intArrayOf(idx, b))
            }
        }
        val out = ArrayList<Float>()
        for (i in 0 until n) if (keep[i]) { out.add(p[2 * i]); out.add(p[2 * i + 1]) }
        return out.toFloatArray()
    }
}
