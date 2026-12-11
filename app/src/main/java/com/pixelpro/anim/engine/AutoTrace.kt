package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.pixelpro.anim.model.Art
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.distToSegment
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Calque automatique : transforme une image (personnage, décor, dessin) en dessin vectoriel modifiable.
 *
 * 1. Réduction des couleurs (k-moyennes, graine fixe : même image → même résultat).
 * 2. Nettoyage : filtre majoritaire 3 × 3, petites taches fondues dans leur voisine.
 * 3. Fond uni retiré (couleur dominante du bord, reliée au bord : le blanc des yeux reste).
 * 4. Aplats : une zone vectorielle par couleur (contours + trous, simplifiés et lissés).
 * 5. Traits : frontières entre couleurs assez différentes, chaînées en lignes continues.
 */
object AutoTrace {

    enum class Mode(val label: String) {
        COLORS_LINES("Couleurs et contours (dessin animé)"),
        LINES("Dessin au trait (contours seuls)"),
        COLORS("Couleurs seules (aplats)"),
        INK("Traits sombres seulement (dessin papier photographié)"),
    }

    class Settings(
        val mode: Mode = Mode.COLORS_LINES,
        /** 0 = simple, 1 = normal, 2 = fin. */
        val detail: Int = 1,
        /** Épaisseur des contours (unités du projet). */
        val lineWidth: Float = 3f,
        val lineColor: Int = 0xFF1B1B24.toInt(),
        /** Mode INK : seuil de noir (0-255). */
        val inkThreshold: Int = 110,
        /** Retirer le fond uni. */
        val removeBackground: Boolean = true,
    )

    class Preset(val res: Int, val k: Int, val minArea: Int, val eps: Float, val minLen: Float, val contrast: Float)

    fun preset(d: Int) = when (d) {
        0 -> Preset(520, 6, 40, 1.2f, 12f, 46f)
        2 -> Preset(1300, 16, 16, 0.8f, 6f, 24f)
        else -> Preset(900, 10, 28, 1.0f, 9f, 32f)
    }

    /** Résultat intermédiaire (exposé pour les tests). */
    class Analysis(val w: Int, val h: Int, val labels: IntArray, val palette: IntArray, val lum: IntArray)

    /** @param dst rectangle de l'image dans la scène (ou dans le calque). */
    fun trace(src: Bitmap, dst: RectF, st: Settings = Settings()): List<Stroke> {
        if (st.mode == Mode.INK) {
            val pts = RegionFill.vectorize(src, st.inkThreshold, dst) ?: return emptyList()
            return listOf(Stroke(ShapeKind.REGION, pts, null, 0, 0f, st.lineColor))
        }
        val pr = preset(st.detail)
        val a = analyse(src, pr.res, pr.k, pr.minArea, st.removeBackground)
        val s = a.w / dst.width()
        val out = ArrayList<Stroke>()
        if (st.mode != Mode.LINES) out += fills(a, pr, s, dst)
        if (st.mode != Mode.COLORS) {
            ink(a, pr, s, dst, st)?.let { out += it }
            out += lines(a, pr, s, dst, st)
        }
        return out
    }

    // ------------------------------------------------------------------ Analyse de l'image

    fun analyse(src: Bitmap, res: Int = 560, k: Int = 10, minArea: Int = 18, removeBackground: Boolean = true): Analysis {
        val sc = min(1f, res / max(src.width, src.height).toFloat())
        val w = max(1, (src.width * sc).toInt())
        val h = max(1, (src.height * sc).toInt())
        val b = if (sc < 1f) Bitmap.createScaledBitmap(src, w, h, true) else src
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val opaque = BooleanArray(w * h) { (px[it] ushr 24) >= 128 }
        val centres = kmeans(px, opaque, k)
        val lab = IntArray(w * h) { if (opaque[it]) nearest(px[it], centres) else -1 }
        majority(lab, w, h)
        majority(lab, w, h)
        absorbSmall(lab, w, h, minArea)
        if (removeBackground) removeBackground(lab, w, h)
        val pal = IntArray(centres.size / 3) { Color.rgb(centres[3 * it].toInt(), centres[3 * it + 1].toInt(), centres[3 * it + 2].toInt()) }
        val lum = IntArray(w * h) { val c = px[it]; (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000 }
        return Analysis(w, h, lab, pal, lum)
    }

    private fun dist2(r: Float, g: Float, b: Float, c: FloatArray, i: Int): Float {
        val dr = r - c[3 * i]; val dg = g - c[3 * i + 1]; val db = b - c[3 * i + 2]
        return 2f * dr * dr + 4f * dg * dg + 3f * db * db
    }

    private fun nearest(p: Int, c: FloatArray): Int {
        val r = Color.red(p).toFloat(); val g = Color.green(p).toFloat(); val b = Color.blue(p).toFloat()
        var best = 0; var bd = Float.MAX_VALUE
        for (i in 0 until c.size / 3) { val d = dist2(r, g, b, c, i); if (d < bd) { bd = d; best = i } }
        return best
    }

    /** k-moyennes (initialisation k-means++, graine fixe) sur un échantillon des pixels opaques. */
    private fun kmeans(px: IntArray, opaque: BooleanArray, k: Int): FloatArray {
        val idx = px.indices.filter { opaque[it] }
        if (idx.isEmpty()) return floatArrayOf(255f, 255f, 255f)
        val step = max(1, idx.size / 30000)
        val sample = idx.filterIndexed { i, _ -> i % step == 0 }
        val n = sample.size
        val r = FloatArray(n) { Color.red(px[sample[it]]).toFloat() }
        val g = FloatArray(n) { Color.green(px[sample[it]]).toFloat() }
        val bl = FloatArray(n) { Color.blue(px[sample[it]]).toFloat() }
        val rnd = java.util.Random(7)
        val kk = min(k, n)
        val c = FloatArray(kk * 3)
        val first = rnd.nextInt(n)
        c[0] = r[first]; c[1] = g[first]; c[2] = bl[first]
        val dmin = FloatArray(n) { dist2(r[it], g[it], bl[it], c, 0) }
        for (j in 1 until kk) {
            var sum = 0.0
            for (i in 0 until n) sum += dmin[i]
            var pick = 0
            if (sum > 0) {
                var t = rnd.nextDouble() * sum
                for (i in 0 until n) { t -= dmin[i]; if (t <= 0) { pick = i; break } }
            }
            c[3 * j] = r[pick]; c[3 * j + 1] = g[pick]; c[3 * j + 2] = bl[pick]
            for (i in 0 until n) dmin[i] = min(dmin[i], dist2(r[i], g[i], bl[i], c, j))
        }
        val asg = IntArray(n)
        repeat(12) {
            for (i in 0 until n) {
                var best = 0; var bd = Float.MAX_VALUE
                for (j in 0 until kk) { val d = dist2(r[i], g[i], bl[i], c, j); if (d < bd) { bd = d; best = j } }
                asg[i] = best
            }
            val sr = DoubleArray(kk); val sg = DoubleArray(kk); val sb = DoubleArray(kk); val cnt = IntArray(kk)
            for (i in 0 until n) { val j = asg[i]; sr[j] += r[i].toDouble(); sg[j] += g[i].toDouble(); sb[j] += bl[i].toDouble(); cnt[j]++ }
            for (j in 0 until kk) if (cnt[j] > 0) {
                c[3 * j] = (sr[j] / cnt[j]).toFloat(); c[3 * j + 1] = (sg[j] / cnt[j]).toFloat(); c[3 * j + 2] = (sb[j] / cnt[j]).toFloat()
            }
        }
        return c
    }

    /** Filtre majoritaire 3 × 3 : supprime les liserés d'anticrénelage. */
    private fun majority(lab: IntArray, w: Int, h: Int) {
        val src = lab.copyOf()
        val vals = IntArray(9); val cnts = IntArray(9)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            var m = 0
            for (dy in -1..1) for (dx in -1..1) {
                val v = src[(y + dy) * w + x + dx]
                var f = -1
                for (q in 0 until m) if (vals[q] == v) { f = q; break }
                if (f < 0) { vals[m] = v; cnts[m] = 1; m++ } else cnts[f]++
            }
            var best = 0
            for (q in 1 until m) if (cnts[q] > cnts[best]) best = q
            if (cnts[best] >= 5) lab[y * w + x] = vals[best]
        }
    }

    /** Taches plus petites que `minArea` pixels : fondues dans la couleur voisine la plus fréquente. */
    private fun absorbSmall(lab: IntArray, w: Int, h: Int, minArea: Int) {
        val comp = IntArray(w * h) { -1 }
        val queue = IntArray(w * h)
        var id = 0
        for (s in 0 until w * h) {
            if (comp[s] >= 0 || lab[s] < 0) continue
            val l = lab[s]
            var head = 0; var tail = 0
            queue[tail++] = s; comp[s] = id
            while (head < tail) {
                val p = queue[head++]
                val x = p % w; val y = p / w
                if (x > 0) { val q = p - 1; if (comp[q] < 0 && lab[q] == l) { comp[q] = id; queue[tail++] = q } }
                if (x < w - 1) { val q = p + 1; if (comp[q] < 0 && lab[q] == l) { comp[q] = id; queue[tail++] = q } }
                if (y > 0) { val q = p - w; if (comp[q] < 0 && lab[q] == l) { comp[q] = id; queue[tail++] = q } }
                if (y < h - 1) { val q = p + w; if (comp[q] < 0 && lab[q] == l) { comp[q] = id; queue[tail++] = q } }
            }
            if (tail < minArea) {
                val counts = HashMap<Int, Int>()
                for (i in 0 until tail) {
                    val p = queue[i]; val x = p % w; val y = p / w
                    fun see(q: Int) { val v = lab[q]; if (v != l && v >= 0) counts[v] = (counts[v] ?: 0) + 1 }
                    if (x > 0) see(p - 1); if (x < w - 1) see(p + 1); if (y > 0) see(p - w); if (y < h - 1) see(p + w)
                }
                val nl = counts.maxByOrNull { it.value }?.key
                if (nl != null) for (i in 0 until tail) lab[queue[i]] = nl
            }
            id++
        }
    }

    /** Fond uni : couleur dominante du bord (≥ 60 % du bord), seulement ce qui touche le bord. */
    private fun removeBackground(lab: IntArray, w: Int, h: Int) {
        val border = ArrayList<Int>()
        for (x in 0 until w) { border += x; border += (h - 1) * w + x }
        for (y in 1 until h - 1) { border += y * w; border += y * w + w - 1 }
        val counts = HashMap<Int, Int>()
        for (p in border) { val v = lab[p]; if (v >= 0) counts[v] = (counts[v] ?: 0) + 1 }
        val (bg, n) = counts.maxByOrNull { it.value }?.toPair() ?: return
        if (n < border.size * 0.6f) return
        val queue = IntArray(w * h)
        var tail = 0
        for (p in border) if (lab[p] == bg) { lab[p] = -1; queue[tail++] = p }
        var head = 0
        while (head < tail) {
            val p = queue[head++]
            val x = p % w; val y = p / w
            if (x > 0 && lab[p - 1] == bg) { lab[p - 1] = -1; queue[tail++] = p - 1 }
            if (x < w - 1 && lab[p + 1] == bg) { lab[p + 1] = -1; queue[tail++] = p + 1 }
            if (y > 0 && lab[p - w] == bg) { lab[p - w] = -1; queue[tail++] = p - w }
            if (y < h - 1 && lab[p + w] == bg) { lab[p + w] = -1; queue[tail++] = p + w }
        }
    }

    // ------------------------------------------------------------------ Aplats

    /** Aplats vectoriels, une zone par couleur ; `mask` limite aux pixels d'une partie (rig automatique). */
    fun fills(a: Analysis, pr: Preset, s: Float, dst: RectF, mask: BooleanArray? = null): List<Stroke> {
        val w = a.w; val h = a.h
        val count = IntArray(a.palette.size)
        for (i in a.labels.indices) { val v = a.labels[i]; if (v >= 0 && (mask == null || mask[i])) count[v]++ }
        val notBg = BooleanArray(w * h) { a.labels[it] >= 0 && (mask == null || mask[it]) }
        val out = ArrayList<Stroke>()
        // Grandes zones d'abord, détails par-dessus ; dilatation d'un pixel : pas de liseré entre deux couleurs
        for (l in count.indices.sortedByDescending { count[it] }) {
            if (count[l] == 0) continue
            val m = BooleanArray(w * h) { a.labels[it] == l && notBg[it] }
            val d = RegionFill.dilate(m, w, h, 1)
            for (i in d.indices) if (!notBg[i]) d[i] = false
            val pts = maskToRegionPoints(d, w, h, pr.eps, s, dst) ?: continue
            out += Stroke(ShapeKind.REGION, pts, null, 0, 0f, a.palette[l] or (0xFF shl 24), art = Art.COLOUR)
        }
        return out
    }

    /** Contours d'un masque → points de zone (REGION) lissés, en coordonnées de scène ; null si vide. */
    fun maskToRegionPoints(m: BooleanArray, w: Int, h: Int, eps: Float, s: Float, dst: RectF, relaxIt: Int = 3): FloatArray? {
        val pts = ArrayList<Float>()
        for (loop in RegionFill.trace(m, w, h)) {
            if (loop.size < 8) continue
            // Lissage laplacien (efface l'escalier des pixels), puis simplification et arrondi des coins
            var q = relax(loop, closed = true, it = relaxIt)
            q = RegionFill.simplify(q, eps * 0.6f)
            if (q.size < 6) continue
            q = chaikin(q, closed = true, it = 2)
            if (pts.isNotEmpty()) { pts.add(Float.NaN); pts.add(Float.NaN) }
            var i = 0
            while (i + 1 < q.size) { pts.add((q[i] + 0.5f) / s + dst.left); pts.add((q[i + 1] + 0.5f) / s + dst.top); i += 2 }
        }
        return if (pts.size >= 6) pts.toFloatArray() else null
    }

    /** Lissage laplacien (moyenne pondérée des voisins) ; une polyligne ouverte garde ses bouts. */
    fun relax(p: FloatArray, closed: Boolean, it: Int): FloatArray {
        val n = p.size / 2
        if (n < 3) return p
        var cur = p.copyOf()
        repeat(it) {
            val nx = cur.copyOf()
            for (i in 0 until n) {
                if (!closed && (i == 0 || i == n - 1)) continue
                val a = (i - 1 + n) % n; val b = (i + 1) % n
                nx[2 * i] = (cur[2 * a] + 2 * cur[2 * i] + cur[2 * b]) / 4f
                nx[2 * i + 1] = (cur[2 * a + 1] + 2 * cur[2 * i + 1] + cur[2 * b + 1]) / 4f
            }
            cur = nx
        }
        return cur
    }

    // ------------------------------------------------------------------ Détails fins (bouche, nez, plis)

    /**
     * Traits fins de l'image : pixels nettement plus sombres que leur voisinage (bouche, nez, plis de l'oreille),
     * que la réduction des couleurs ferait disparaître. Rendus en zone de la couleur du trait.
     */
    private fun ink(a: Analysis, pr: Preset, s: Float, dst: RectF, st: Settings): Stroke? {
        val pts = maskToRegionPoints(inkMask(a, pr), a.w, a.h, pr.eps * 0.7f, s, dst, relaxIt = 1) ?: return null
        return Stroke(ShapeKind.REGION, pts, null, 0, 0f, st.lineColor)
    }

    /** Masque des traits fins (bouche, nez, plis) : plus sombres que leur voisinage, loin des contours de couleurs. */
    fun inkMask(a: Analysis, pr: Preset): BooleanArray {
        val w = a.w; val h = a.h
        val r = max(2, max(w, h) / 160)
        // Moyenne locale par image intégrale
        val integ = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) { row += a.lum[y * w + x]; integ[(y + 1) * (w + 1) + x + 1] = integ[y * (w + 1) + x + 1] + row }
        }
        val m = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (a.labels[i] < 0) continue
            val x0 = max(0, x - r); val y0 = max(0, y - r); val x1 = min(w, x + r + 1); val y1 = min(h, y + r + 1)
            val sum = integ[y1 * (w + 1) + x1] - integ[y0 * (w + 1) + x1] - integ[y1 * (w + 1) + x0] + integ[y0 * (w + 1) + x0]
            val mean = sum / ((x1 - x0) * (y1 - y0)).toFloat()
            m[i] = a.lum[i] < mean - 18f && a.lum[i] < 190
        }
        // Pas de doublon le long des contours déjà tracés : bande exclue autour des frontières de couleurs
        val band = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val l = a.labels[y * w + x]
            if ((x + 1 < w && differs(a, pr, l, a.labels[y * w + x + 1])) || (y + 1 < h && differs(a, pr, l, a.labels[(y + 1) * w + x])) ||
                x == 0 || y == 0 || x == w - 1 || y == h - 1) band[y * w + x] = true
        }
        val excl = RegionFill.dilate(band, w, h, max(2, max(w, h) / 260))
        for (i in m.indices) if (excl[i]) m[i] = false
        // Garder les traits : taches assez grandes, mais fines (pas les grandes zones sombres)
        return thinComponents(m, w, h, pr.minArea / 2, r)
    }

    /** Composantes d'au moins `minArea` pixels et d'épaisseur moyenne ≤ `maxThick` (aire / longueur approchée). */
    private fun thinComponents(m: BooleanArray, w: Int, h: Int, minArea: Int, maxThick: Int): BooleanArray {
        val out = BooleanArray(w * h)
        val seen = BooleanArray(w * h)
        val queue = IntArray(w * h)
        for (s0 in 0 until w * h) {
            if (!m[s0] || seen[s0]) continue
            var head = 0; var tail = 0
            queue[tail++] = s0; seen[s0] = true
            var minX = w; var maxX = 0; var minY = h; var maxY = 0
            while (head < tail) {
                val p = queue[head++]
                val x = p % w; val y = p / w
                minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (m[q] && !seen[q]) { seen[q] = true; queue[tail++] = q }
                }
            }
            val len = max(maxX - minX, maxY - minY) + 1
            if (tail >= minArea && tail / len.toFloat() <= maxThick) for (i in 0 until tail) out[queue[i]] = true
        }
        return out
    }

    // ------------------------------------------------------------------ Contours

    /** Deux couleurs assez différentes pour mériter un contour (le fond compte toujours). */
    private fun differs(a: Analysis, pr: Preset, p: Int, q: Int): Boolean {
        if (p == q) return false
        if (p < 0 || q < 0) return true
        val c1 = a.palette[p]; val c2 = a.palette[q]
        val dr = (Color.red(c1) - Color.red(c2)).toFloat(); val dg = (Color.green(c1) - Color.green(c2)).toFloat(); val db = (Color.blue(c1) - Color.blue(c2)).toFloat()
        return sqrt((2 * dr * dr + 4 * dg * dg + 3 * db * db) / 9f) >= pr.contrast
    }

    private const val R = 1; private const val D = 2; private const val L = 4; private const val U = 8

    private fun lines(a: Analysis, pr: Preset, s: Float, dst: RectF, st: Settings): List<Stroke> =
        linePolys(a, pr).mapNotNull { (p, closed) -> polyStroke(p, closed, pr, s, dst, st) }

    /** Contour (coordonnées de coins de pixels) → trait lissé en coordonnées de scène ; null s'il est trop court. */
    fun polyStroke(p0: FloatArray, closed: Boolean, pr: Preset, s: Float, dst: RectF, st: Settings): Stroke? {
        if (length(p0) < pr.minLen) return null
        var p = relax(p0, closed, 4)
        p = if (closed) RegionFill.simplify(p, pr.eps * 0.6f) else simplifyOpen(p, pr.eps * 0.6f)
        if (p.size < 4) return null
        p = chaikin(p, closed, 2)
        val q = FloatArray(p.size + if (closed) 2 else 0)
        var i = 0
        while (i + 1 < p.size) { q[i] = p[i] / s + dst.left; q[i + 1] = p[i + 1] / s + dst.top; i += 2 }
        if (closed) { q[p.size] = q[0]; q[p.size + 1] = q[1] }
        return Stroke(ShapeKind.FREEHAND, q, null, st.lineColor, st.lineWidth)
    }

    /** Frontières entre couleurs assez différentes, chaînées en polylignes (coordonnées de coins de pixels). */
    fun linePolys(a: Analysis, pr: Preset): List<Pair<FloatArray, Boolean>> {
        val w = a.w; val h = a.h
        val cw = w + 1
        val edges = ByteArray(cw * (h + 1))
        fun lbl(x: Int, y: Int) = if (x in 0 until w && y in 0 until h) a.labels[y * w + x] else -1
        fun differs(p: Int, q: Int) = differs(a, pr, p, q)
        fun link(x0: Int, y0: Int, d0: Int, x1: Int, y1: Int, d1: Int) {
            edges[y0 * cw + x0] = (edges[y0 * cw + x0].toInt() or d0).toByte()
            edges[y1 * cw + x1] = (edges[y1 * cw + x1].toInt() or d1).toByte()
        }
        // Arêtes horizontales (entre la rangée y-1 et y) et verticales (entre la colonne x-1 et x)
        for (y in 0..h) for (x in 0 until w) if (differs(lbl(x, y - 1), lbl(x, y))) link(x, y, R, x + 1, y, L)
        for (x in 0..w) for (y in 0 until h) if (differs(lbl(x - 1, y), lbl(x, y))) link(x, y, D, x, y + 1, U)
        fun deg(i: Int) = Integer.bitCount(edges[i].toInt() and 0xF)
        val polys = ArrayList<Pair<FloatArray, Boolean>>()
        fun walk(start: Int, dir0: Int): Pair<FloatArray, Boolean> {
            val pts = ArrayList<Float>()
            var cur = start; var dir = dir0
            pts.add((cur % cw).toFloat()); pts.add((cur / cw).toFloat())
            while (true) {
                val nx = cur % cw + (if (dir == R) 1 else if (dir == L) -1 else 0)
                val ny = cur / cw + (if (dir == D) 1 else if (dir == U) -1 else 0)
                val nxt = ny * cw + nx
                val back = when (dir) { R -> L; L -> R; D -> U; else -> D }
                edges[cur] = (edges[cur].toInt() and dir.inv()).toByte()
                edges[nxt] = (edges[nxt].toInt() and back.inv()).toByte()
                pts.add(nx.toFloat()); pts.add(ny.toFloat())
                cur = nxt
                if (cur == start) return pts.toFloatArray() to true
                // Continuer seulement à travers un sommet simple (un seul chemin restant)
                val rest = edges[cur].toInt() and 0xF
                if (Integer.bitCount(rest) != 1) return pts.toFloatArray() to false
                dir = rest
            }
        }
        val initialDeg = IntArray(edges.size) { deg(it) }
        for (i in edges.indices) {
            if (initialDeg[i] == 0 || initialDeg[i] == 2) continue
            for (d in intArrayOf(R, D, L, U)) if (edges[i].toInt() and d != 0) polys += walk(i, d)
        }
        for (i in edges.indices) {
            while (edges[i].toInt() and 0xF != 0) {
                val e = edges[i].toInt() and 0xF
                polys += walk(i, Integer.lowestOneBit(e))
            }
        }
        return polys
    }

    fun length(p: FloatArray): Float {
        var l = 0f
        var i = 2
        while (i + 1 < p.size) { l += hypot(p[i] - p[i - 2], p[i + 1] - p[i - 1]); i += 2 }
        return l
    }

    /** Douglas-Peucker sur polyligne ouverte (bouts conservés). */
    fun simplifyOpen(p: FloatArray, eps: Float): FloatArray {
        val n = p.size / 2
        if (n < 3) return p
        val keep = BooleanArray(n)
        keep[0] = true; keep[n - 1] = true
        val stack = ArrayDeque<IntArray>()
        stack.addLast(intArrayOf(0, n - 1))
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast().let { it[0] to it[1] }
            if (b - a < 2) continue
            var idx = -1; var md = eps
            for (i in a + 1 until b) {
                val d = distToSegment(p[2 * i], p[2 * i + 1], p[2 * a], p[2 * a + 1], p[2 * b], p[2 * b + 1])
                if (d > md) { md = d; idx = i }
            }
            if (idx >= 0) { keep[idx] = true; stack.addLast(intArrayOf(a, idx)); stack.addLast(intArrayOf(idx, b)) }
        }
        val out = ArrayList<Float>()
        for (i in 0 until n) if (keep[i]) { out.add(p[2 * i]); out.add(p[2 * i + 1]) }
        return out.toFloatArray()
    }

    /** Lissage de Chaikin (coupe des coins) ; une polyligne ouverte garde ses bouts. */
    fun chaikin(p: FloatArray, closed: Boolean, it: Int): FloatArray {
        var cur = p
        repeat(it) {
            val n = cur.size / 2
            if (n < 3) return cur
            val out = ArrayList<Float>(n * 4)
            if (!closed) { out.add(cur[0]); out.add(cur[1]) }
            val segs = if (closed) n else n - 1
            for (i in 0 until segs) {
                val j = (i + 1) % n
                val ax = cur[2 * i]; val ay = cur[2 * i + 1]; val bx = cur[2 * j]; val by = cur[2 * j + 1]
                out.add(0.75f * ax + 0.25f * bx); out.add(0.75f * ay + 0.25f * by)
                out.add(0.25f * ax + 0.75f * bx); out.add(0.25f * ay + 0.75f * by)
            }
            if (!closed) { out.add(cur[2 * n - 2]); out.add(cur[2 * n - 1]) }
            cur = out.toFloatArray()
        }
        return cur
    }
}
