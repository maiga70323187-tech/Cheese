package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.pixelpro.anim.model.Bone
import com.pixelpro.anim.model.PoseController
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pose automatique d'un squelette complet sur un personnage importé (PNG transparent, ou JPG à fond uni),
 * des cheveux aux orteils, avec limites anatomiques et contrôleurs de pose.
 *
 * Méthode (sans IA ni réseau) :
 *  1. silhouette (alpha) → repères : tête, cou, épaules, entrejambe, hanches ;
 *  2. membres suivis par un chemin médian (Dijkstra pondéré par la distance au bord) → coudes, poignets,
 *     genoux, chevilles placés au centre du membre, même plié ;
 *  3. doigts / orteils : extrémités géodésiques de la main / du pied ;
 *  4. cheveux longs : continuité de la couleur des cheveux sous la tête ;
 *  5. limites de rotation par articulation (côtés G/D symétrisés).
 * Convention : « G » / « D » = gauche / droite DU PERSONNAGE vu de face (G = à droite de l'écran).
 */
object AutoRig {

    class Result(
        val bones: List<Bone>,
        val controllers: List<PoseController>,
        val report: List<String>,
    )

    private val FINGERS = listOf("Pouce", "Index", "Majeur", "Annulaire", "Auriculaire")

    // ------------------------------------------------------------------ Préparation de l'image

    /** Vrai si l'image comporte une vraie transparence (≥ 2 % de pixels transparents). */
    fun hasTransparency(b: Bitmap): Boolean {
        if (!b.hasAlpha()) return false
        val step = max(1, (b.width * b.height / 40000.0).let { sqrt(it).toInt() })
        var n = 0; var t = 0
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) { n++; if (Color.alpha(b.getPixel(x, y)) < 128) t++; x += step }
            y += step
        }
        return t * 50 > n
    }

    /**
     * Retire un fond uni (couleur des coins) par remplissage depuis les bords, avec tolérance.
     * Renvoie une nouvelle image ARGB transparente autour du personnage.
     */
    fun removeBackground(src: Bitmap, tolerance: Int = 48): Bitmap {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val corners = intArrayOf(px[0], px[w - 1], px[(h - 1) * w], px[h * w - 1])
        val ref = corners.groupBy { (Color.red(it) / 16) * 256 + (Color.green(it) / 16) * 16 + Color.blue(it) / 16 }.maxByOrNull { it.value.size }!!.value[0]
        fun close(c: Int) = abs(Color.red(c) - Color.red(ref)) + abs(Color.green(c) - Color.green(ref)) + abs(Color.blue(c) - Color.blue(ref)) <= tolerance * 3 / 2
        val bg = BooleanArray(w * h)
        val stack = IntArray(w * h)
        var sp = 0
        fun push(i: Int) { if (!bg[i] && close(px[i])) { bg[i] = true; stack[sp++] = i } }
        for (x in 0 until w) { push(x); push((h - 1) * w + x) }
        for (y in 0 until h) { push(y * w); push(y * w + w - 1) }
        while (sp > 0) {
            val i = stack[--sp]
            val x = i % w; val y = i / w
            if (x > 0) push(i - 1)
            if (x < w - 1) push(i + 1)
            if (y > 0) push(i - w)
            if (y < h - 1) push(i + w)
        }
        for (i in px.indices) if (bg[i]) px[i] = 0
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    // ------------------------------------------------------------------ Grille de travail

    private class Grid(val w: Int, val h: Int, val m: BooleanArray, val col: IntArray) {
        fun inside(x: Int, y: Int) = x in 0 until w && y in 0 until h && m[y * w + x]
        /** Course horizontale contenant x (ou la plus proche) sur la ligne y : [a, b] ou null. */
        fun runNear(y: Int, x: Int): IntArray? {
            if (y !in 0 until h) return null
            var best: IntArray? = null
            var bd = Int.MAX_VALUE
            var i = 0
            while (i < w) {
                if (m[y * w + i]) {
                    val a = i
                    while (i < w && m[y * w + i]) i++
                    val b = i - 1
                    val d = if (x in a..b) 0 else min(abs(x - a), abs(x - b))
                    if (d < bd) { bd = d; best = intArrayOf(a, b) }
                } else i++
            }
            return best
        }
        fun width(y: Int, x: Int): Int = runNear(y, x)?.let { if (x in it[0]..it[1]) it[1] - it[0] + 1 else 0 } ?: 0
        fun nearestInside(x: Float, y: Float): IntArray {
            val xi = x.roundToInt().coerceIn(0, w - 1); val yi = y.roundToInt().coerceIn(0, h - 1)
            if (m[yi * w + xi]) return intArrayOf(xi, yi)
            for (r in 1 until max(w, h)) {
                var best: IntArray? = null; var bd = Float.MAX_VALUE
                for (dy in -r..r) for (dx in -r..r) {
                    if (max(abs(dx), abs(dy)) != r) continue
                    val xx = xi + dx; val yy = yi + dy
                    if (inside(xx, yy)) { val d = hypot(dx.toFloat(), dy.toFloat()); if (d < bd) { bd = d; best = intArrayOf(xx, yy) } }
                }
                if (best != null) return best
            }
            return intArrayOf(xi, yi)
        }
    }

    /** Distance au bord (chanfrein 3-4), en pixels de grille. */
    private fun distanceTransform(g: Grid): FloatArray {
        val w = g.w; val h = g.h
        val inf = 1e9f
        val d = FloatArray(w * h) { if (g.m[it]) inf else 0f }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (d[i] == 0f) continue
            var v = d[i]
            if (x > 0) v = min(v, d[i - 1] + 3)
            if (y > 0) v = min(v, d[i - w] + 3)
            if (x > 0 && y > 0) v = min(v, d[i - w - 1] + 4)
            if (x < w - 1 && y > 0) v = min(v, d[i - w + 1] + 4)
            if (x == 0 || y == 0 || x == w - 1 || y == h - 1) v = min(v, 3f)
            d[i] = v
        }
        for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) {
            val i = y * w + x
            if (d[i] == 0f) continue
            var v = d[i]
            if (x < w - 1) v = min(v, d[i + 1] + 3)
            if (y < h - 1) v = min(v, d[i + w] + 3)
            if (x < w - 1 && y < h - 1) v = min(v, d[i + w + 1] + 4)
            if (x > 0 && y < h - 1) v = min(v, d[i + w - 1] + 4)
            d[i] = v
        }
        for (i in d.indices) d[i] /= 3f
        return d
    }

    /** Chemins médians : Dijkstra 8-voisins, coût plus élevé près des bords. */
    private class Paths(val dist: FloatArray, val len: FloatArray, val prev: IntArray)

    private fun dijkstra(g: Grid, dt: FloatArray, sx: Int, sy: Int, allowed: ((Int) -> Boolean)? = null): Paths {
        val n = g.w * g.h
        val dist = FloatArray(n) { Float.MAX_VALUE }
        val len = FloatArray(n) { Float.MAX_VALUE }
        val prev = IntArray(n) { -1 }
        val s = sy * g.w + sx
        dist[s] = 0f; len[s] = 0f
        val pq = PriorityQueue<Long>(1024)
        fun key(d: Float, i: Int) = (java.lang.Float.floatToIntBits(d).toLong() shl 32) or i.toLong()
        pq.add(key(0f, s))
        val dxs = intArrayOf(-1, 1, 0, 0, -1, 1, -1, 1)
        val dys = intArrayOf(0, 0, -1, 1, -1, -1, 1, 1)
        while (pq.isNotEmpty()) {
            val k = pq.poll()!!
            val i = (k and 0xFFFFFFFFL).toInt()
            val d = java.lang.Float.intBitsToFloat((k ushr 32).toInt())
            if (d > dist[i]) continue
            val x = i % g.w; val y = i / g.w
            for (q in 0 until 8) {
                val xx = x + dxs[q]; val yy = y + dys[q]
                if (!g.inside(xx, yy)) continue
                val j = yy * g.w + xx
                if (allowed != null && !allowed(j)) continue
                val step = if (q < 4) 1f else 1.4142f
                val nd = d + step * (1f + 6f / (dt[j] + 1f))
                if (nd < dist[j]) {
                    dist[j] = nd; len[j] = len[i] + step; prev[j] = i
                    pq.add(key(nd, j))
                }
            }
        }
        return Paths(dist, len, prev)
    }

    private fun pathTo(p: Paths, w: Int, target: Int): List<IntArray> {
        val out = ArrayList<IntArray>()
        var i = target
        var guard = 0
        while (i >= 0 && guard++ < 1_000_000) { out.add(intArrayOf(i % w, i / w)); i = p.prev[i] }
        out.reverse()
        return out
    }

    /** Point situé à la distance `d` (longueur euclidienne) le long d'un chemin. */
    private fun along(path: List<IntArray>, d: Float): FloatArray {
        var acc = 0f
        for (k in 1 until path.size) {
            val a = path[k - 1]; val b = path[k]
            val seg = hypot((b[0] - a[0]).toFloat(), (b[1] - a[1]).toFloat())
            if (acc + seg >= d) {
                val t = if (seg == 0f) 0f else (d - acc) / seg
                return floatArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)
            }
            acc += seg
        }
        val l = path.last()
        return floatArrayOf(l[0].toFloat(), l[1].toFloat())
    }

    private fun pathLength(path: List<IntArray>): Float {
        var acc = 0f
        for (k in 1 until path.size) acc += hypot((path[k][0] - path[k - 1][0]).toFloat(), (path[k][1] - path[k - 1][1]).toFloat())
        return acc
    }

    // ------------------------------------------------------------------ Limites anatomiques

    private fun norm(a: Float): Float { var d = a; while (d > 180f) d -= 360f; while (d <= -180f) d += 360f; return d }

    /**
     * Limites (min, max) relatives au repos, en degrés (repère écran, y vers le bas, sens horaire positif).
     * Les valeurs sont définies pour le côté G (à droite de l'écran) puis symétrisées pour D.
     */
    fun limitsFor(name: String, restAngle: Float): Pair<Float, Float> {
        val side = when { name.endsWith(" G") -> 1; name.endsWith(" D") -> -1; else -> 0 }
        val rest = if (side < 0) norm(180f - restAngle) else norm(restAngle)
        fun abs2rel(lo: Float, hi: Float) = (lo - rest) to (hi - rest)
        val base: Pair<Float, Float> = when {
            name.startsWith("Bassin") -> -30f to 30f
            name.startsWith("Torse") -> -35f to 35f
            name.startsWith("Cou") -> -40f to 40f
            name.startsWith("Tête") -> -35f to 35f
            name.startsWith("Mâchoire") -> -12f to 12f
            name.startsWith("Sourcil") -> -15f to 15f
            name.startsWith("Mèche") -> -40f to 40f
            name.startsWith("Cheveux") -> -35f to 35f
            name.startsWith("Clavicule") -> -25f to 20f
            name.startsWith("Bras") -> abs2rel(-115f, 100f)          // de bras levé au-dessus de la tête à bras le long du corps
            name.startsWith("Avant-bras") -> -150f to 5f              // flexion du coude jusqu'à 150°, pas d'hyperextension
            name.startsWith("Main") -> -70f to 70f
            name.startsWith("Pouce") -> -45f to 45f
            FINGERS.any { name.startsWith(it) } -> -95f to 10f        // phalanges : flexion vers la paume
            name.startsWith("Cuisse") -> abs2rel(20f, 115f)           // écart de jambe ≈ 70°, pas de croisement excessif
            name.startsWith("Jambe") -> -5f to 140f                    // flexion du genou
            name.startsWith("Pied") -> -35f to 45f
            name.startsWith("Orteils") -> -30f to 45f
            else -> -180f to 180f
        }
        var (lo, hi) = if (side < 0) -base.second to -base.first else base
        if (lo > hi) { val t = lo; lo = hi; hi = t }
        return min(lo, 0f) to max(hi, 0f)
    }

    // ------------------------------------------------------------------ Rig

    fun rig(bmp: Bitmap, rect: RectF, maxGrid: Int = 360): Result {
        val k = min(1f, maxGrid / max(bmp.width, bmp.height).toFloat())
        val gw = max(16, (bmp.width * k).roundToInt())
        val gh = max(16, (bmp.height * k).roundToInt())
        val small = if (gw == bmp.width && gh == bmp.height) bmp else Bitmap.createScaledBitmap(bmp, gw, gh, true)
        val px = IntArray(gw * gh)
        small.getPixels(px, 0, gw, 0, 0, gw, gh)
        var mask = BooleanArray(gw * gh) { Color.alpha(px[it]) > 110 }
        mask = largestComponent(mask, gw, gh)
        val count = mask.count { it }
        require(count > 60) { "Personnage introuvable : l'image doit avoir un fond transparent (PNG) ou uni" }
        val g = Grid(gw, gh, mask, px)
        val dt = distanceTransform(g)
        val report = ArrayList<String>()

        var top = gh; var bot = -1
        for (y in 0 until gh) for (x in 0 until gw) if (mask[y * gw + x]) { top = min(top, y); bot = max(bot, y) }
        val H = (bot - top + 1).toFloat()
        fun Y(f: Float) = (top + f * H).roundToInt().coerceIn(0, gh - 1)

        // Axe central : médiane des x du tronc
        val xs = ArrayList<Int>()
        for (y in Y(0.3f)..Y(0.5f)) for (x in 0 until gw) if (mask[y * gw + x]) xs.add(x)
        xs.sort()
        val cx = if (xs.isEmpty()) gw / 2 else xs[xs.size / 2]

        // Tête et cou
        var yMaxHead = top; var wMax = 0
        for (y in top..Y(0.2f)) { val w = g.width(y, cx); if (w > wMax) { wMax = w; yMaxHead = y } }
        var neckY = Y(0.15f); var wNeck = Int.MAX_VALUE
        for (y in yMaxHead..Y(0.5f)) { val w = g.width(y, cx); if (w in 1 until wNeck) { wNeck = w; neckY = y } ; if (w > 1.6f * wMax && y > yMaxHead + 2) break }
        var headW = 1; var sumC = 0f; var nC = 0
        for (y in top..neckY) g.runNear(y, cx)?.let { r -> headW = max(headW, r[1] - r[0] + 1); sumC += (r[0] + r[1]) / 2f; nC++ }
        val headCx = if (nC > 0) sumC / nC else cx.toFloat()
        val headH = (neckY - top).toFloat().coerceAtLeast(4f)
        report.add("Tête et cou repérés (tête ≈ ${(headH / H * 100).roundToInt()} % de la hauteur)")

        // Épaules
        var shoulderY = (neckY + 0.06f * H).roundToInt()
        for (y in neckY + 1..Y(0.6f)) if (g.width(y, cx) >= 1.5f * max(1, wNeck)) { shoulderY = y; break }
        shoulderY = max(shoulderY, (neckY + 0.02f * H).roundToInt())
        val chestW = g.width((shoulderY + 0.04f * H).roundToInt().coerceAtMost(gh - 1), cx)
        val shoulderHalf = (chestW / 2f * 0.85f).coerceIn(0.55f * headW, 1.4f * headW)

        // Entrejambe et hanches
        var crotchY = -1
        for (y in Y(0.42f)..Y(0.88f)) {
            if (g.inside(cx, y)) continue
            val left = (max(0, cx - (0.25f * H).toInt()) until cx).any { g.inside(it, y) }
            val right = (cx + 1..min(gw - 1, cx + (0.25f * H).toInt())).any { g.inside(it, y) }
            if (left && right) { crotchY = y; break }
        }
        val split = crotchY >= 0
        if (!split) { crotchY = Y(0.55f); report.add("⚠️ Jambes non séparées (robe, manteau ?) : hanches placées selon les proportions") }
        val hipY = max(crotchY - (0.04f * H).roundToInt(), shoulderY + (0.15f * H).roundToInt()).toFloat()
        val legRow = min(gh - 1, crotchY + (0.05f * H).roundToInt())
        var xl = cx - 0.5f * shoulderHalf; var xr = cx + 0.5f * shoulderHalf
        var legsMin = (cx - shoulderHalf).roundToInt(); var legsMax = (cx + shoulderHalf).roundToInt()
        if (split) {
            var i = 0
            var bestL = Float.MAX_VALUE; var bestR = Float.MAX_VALUE
            while (i < gw) {
                if (mask[legRow * gw + i]) {
                    val a = i; while (i < gw && mask[legRow * gw + i]) i++
                    val c = (a + i - 1) / 2f
                    if (c < cx && cx - c < bestL) { bestL = cx - c; xl = c; legsMin = a }
                    if (c > cx && c - cx < bestR) { bestR = c - cx; xr = c; legsMax = i - 1 }
                } else i++
            }
        }
        // Zones interdites : les bras n'entrent pas dans les jambes, les jambes ne remontent pas dans le torse
        val armAllowed = { j: Int -> val x = j % gw; val y = j / gw; y < hipY || x < legsMin - 1 || x > legsMax + 1 }
        val legAllowed = { j: Int -> j / gw >= hipY - 0.03f * H }

        val bones = ArrayList<Bone>()
        val names = HashMap<String, Int>()
        fun toLocal(x: Float, y: Float) = floatArrayOf(rect.left + (x + 0.5f) / gw * rect.width(), rect.top + (y + 0.5f) / gh * rect.height())
        fun add(name: String, parent: Int, a: FloatArray, b: FloatArray): Int {
            val p0 = toLocal(a[0], a[1]); val p1 = toLocal(b[0], b[1])
            val len = max(1f, hypot(p1[0] - p0[0], p1[1] - p0[1]))
            val ang = Math.toDegrees(atan2((p1[1] - p0[1]).toDouble(), (p1[0] - p0[0]).toDouble())).toFloat()
            val (lo, hi) = limitsFor(name, ang)
            bones.add(Bone(parent, p0[0], p0[1], len, ang, name, lo, hi))
            names[name] = bones.size - 1
            return bones.size - 1
        }

        // Colonne, cou, tête
        val pelvis = floatArrayOf(cx.toFloat(), hipY)
        val chest = floatArrayOf(cx.toFloat(), shoulderY + 0.02f * H)
        val mid = floatArrayOf(cx.toFloat(), (hipY + chest[1]) / 2f)
        val neck = floatArrayOf(headCx, neckY.toFloat())
        val iBassin = add("Bassin", -1, pelvis, mid)
        val iTorse = add("Torse", iBassin, mid, chest)
        val iCou = add("Cou", iTorse, chest, neck)
        val iTete = add("Tête", iCou, neck, floatArrayOf(headCx, top.toFloat()))
        add("Mâchoire", iTete, floatArrayOf(headCx, top + 0.62f * headH), floatArrayOf(headCx, neckY - 0.02f * H))
        for ((sd, suf) in listOf(1 to "G", -1 to "D")) {
            val yb = top + 0.42f * headH
            add("Sourcil $suf", iTete, floatArrayOf(headCx + sd * 0.08f * headW, yb), floatArrayOf(headCx + sd * 0.32f * headW, yb))
        }

        // Cheveux : sommet + mèches (cheveux longs détectés par continuité de couleur)
        add("Cheveux", iTete, floatArrayOf(headCx, top + 0.3f * headH), floatArrayOf(headCx, top.toFloat()))
        var hairR = 0; var hairG = 0; var hairB = 0; var hn = 0
        for (y in top..(top + 0.1f * headH).roundToInt()) for (x in (headCx - 0.3f * headW).toInt()..(headCx + 0.3f * headW).toInt()) {
            if (g.inside(x, y)) { val c = px[y * gw + x]; hairR += Color.red(c); hairG += Color.green(c); hairB += Color.blue(c); hn++ }
        }
        var longHair = false
        for ((sd, suf) in listOf(1 to "G", -1 to "D")) {
            var x0 = (headCx + sd * 0.45f * headW).roundToInt()
            var yEnd = neckY
            if (hn > 0) {
                val hc = Color.rgb(hairR / hn, hairG / hn, hairB / hn)
                for (f in listOf(0.2f, 0.25f, 0.3f, 0.35f, 0.4f, 0.45f, 0.5f, 0.55f, 0.6f)) {
                    val xc = (headCx + sd * f * headW).roundToInt()
                    var y = neckY
                    var end = neckY
                    while (y < gh && g.inside(xc, y)) {
                        val c = px[y * gw + xc]
                        if (abs(Color.red(c) - Color.red(hc)) + abs(Color.green(c) - Color.green(hc)) + abs(Color.blue(c) - Color.blue(hc)) > 90) break
                        end = y; y++
                    }
                    if (end > yEnd) { yEnd = end; x0 = xc }
                }
            }
            if (yEnd - neckY > 0.03f * H) {
                longHair = true
                add("Mèche $suf", iTete, floatArrayOf(x0.toFloat(), top + 0.45f * headH), floatArrayOf(x0.toFloat(), yEnd.toFloat()))
            } else {
                add("Mèche $suf", iTete, floatArrayOf(headCx + sd * 0.42f * headW, top + 0.35f * headH), floatArrayOf(headCx + sd * 0.5f * headW, top + 0.75f * headH))
            }
        }
        report.add(if (longHair) "Cheveux longs détectés" else "Cheveux : sommet et mèches")

        // Bras, mains, doigts
        var fingersFound = 0
        for ((sd, suf) in listOf(1 to "G", -1 to "D")) {
            val sh = g.nearestInside(cx + sd * shoulderHalf, shoulderY + 0.02f * H)
            val iClav = add("Clavicule $suf", iTorse, chest, floatArrayOf(sh[0].toFloat(), sh[1].toFloat()))
            val paths = dijkstra(g, dt, sh[0], sh[1], armAllowed)
            var tip = -1; var best = -1f
            for (y in Y(0.04f)..Y(0.75f)) for (x in 0 until gw) {
                val i = y * gw + x
                if (!mask[i] || sd * (x - cx) <= shoulderHalf * 0.9f) continue
                if (y < neckY && abs(x - headCx) < 0.8f * headW) continue
                if (paths.len[i] < Float.MAX_VALUE && paths.len[i] > best) { best = paths.len[i]; tip = i }
            }
            val shF = floatArrayOf(sh[0].toFloat(), sh[1].toFloat())
            val elbow: FloatArray; val wrist: FloatArray; val handTip: FloatArray; val handLen: Float
            if (tip >= 0 && best > 0.12f * H) {
                val path = pathTo(paths, gw, tip)
                val L = pathLength(path)
                handLen = (0.22f * L).coerceIn(0.05f * H, 0.14f * H)
                wrist = along(path, L - handLen)
                elbow = along(path, (L - handLen) * 0.5f)
                handTip = floatArrayOf((tip % gw).toFloat(), (tip / gw).toFloat())
                report.add("Bras $suf suivi jusqu'à la main")
            } else {
                handLen = 0.1f * H
                elbow = floatArrayOf(shF[0] + sd * 0.06f * H, shF[1] + 0.16f * H)
                wrist = floatArrayOf(shF[0] + sd * 0.1f * H, shF[1] + 0.3f * H)
                handTip = floatArrayOf(wrist[0] + sd * 0.03f * H, wrist[1] + handLen)
                report.add("⚠️ Bras $suf non détecté : placé selon les proportions (à ajuster)")
            }
            val iBras = add("Bras $suf", iClav, shF, elbow)
            val iAvant = add("Avant-bras $suf", iBras, elbow, wrist)
            val palm = floatArrayOf(wrist[0] + (handTip[0] - wrist[0]) * 0.45f, wrist[1] + (handTip[1] - wrist[1]) * 0.45f)
            val iMain = add("Main $suf", iAvant, wrist, palm)
            val tips = findTips(g, wrist, palm, handTip, handLen, 5)
            val useTips = if (tips.size >= 3) tips else templateFan(palm, handTip, handLen, 5, sd)
            if (tips.size >= 3) fingersFound += tips.size
            for ((fName, ft) in nameFingers(useTips, palm, sd)) {
                val base = if (fName == "Pouce") floatArrayOf(palm[0] + (ft[0] - palm[0]) * 0.15f, palm[1] + (ft[1] - palm[1]) * 0.15f)
                else floatArrayOf(palm[0] + (ft[0] - palm[0]) * 0.35f, palm[1] + (ft[1] - palm[1]) * 0.35f)
                var parent = iMain
                var a = base
                for ((pi, frac) in listOf(0.45f, 0.75f, 1f).withIndex()) {
                    val b = floatArrayOf(base[0] + (ft[0] - base[0]) * frac, base[1] + (ft[1] - base[1]) * frac)
                    parent = add("$fName $suf ${pi + 1}", parent, a, b)
                    a = b
                }
            }
        }
        report.add(if (fingersFound >= 6) "Doigts détectés sur le contour ($fingersFound bouts de doigts)" else "Doigts placés en éventail (doigts trop serrés ou trop petits pour être séparés)")

        // Jambes, pieds, orteils
        for ((sd, suf) in listOf(1 to "G", -1 to "D")) {
            val hx = if (sd > 0) xr else xl
            val hip = g.nearestInside(hx, hipY)
            val hipF = floatArrayOf(hip[0].toFloat(), hip[1].toFloat())
            val paths = dijkstra(g, dt, hip[0], hip[1], legAllowed)
            var tip = -1; var best = -1f
            for (y in max(crotchY, Y(0.55f)) until gh) for (x in 0 until gw) {
                val i = y * gw + x
                if (!mask[i] || sd * (x - cx) < 0) continue
                if (paths.len[i] < Float.MAX_VALUE && paths.len[i] > best) { best = paths.len[i]; tip = i }
            }
            val knee: FloatArray; val ankle: FloatArray; val toe: FloatArray; val footLen: Float
            if (tip >= 0 && best > 0.15f * H) {
                val path = pathTo(paths, gw, tip)
                val L = pathLength(path)
                footLen = (0.15f * L).coerceIn(0.03f * H, 0.1f * H)
                ankle = along(path, L - footLen)
                knee = along(path, (L - footLen) * 0.5f)
                toe = floatArrayOf((tip % gw).toFloat(), (tip / gw).toFloat())
                report.add("Jambe $suf suivie jusqu'au pied")
            } else {
                footLen = 0.06f * H
                knee = floatArrayOf(hipF[0], hipF[1] + 0.22f * H)
                ankle = floatArrayOf(hipF[0], (bot - 0.05f * H))
                toe = floatArrayOf(hipF[0] + sd * 0.04f * H, bot.toFloat())
                report.add("⚠️ Jambe $suf non détectée : placée selon les proportions (à ajuster)")
            }
            val iCuisse = add("Cuisse $suf", iBassin, hipF, knee)
            val iJambe = add("Jambe $suf", iCuisse, knee, ankle)
            val ball = floatArrayOf(ankle[0] + (toe[0] - ankle[0]) * 0.6f, ankle[1] + (toe[1] - ankle[1]) * 0.6f)
            val iPied = add("Pied $suf", iJambe, ankle, ball)
            add("Orteils $suf", iPied, ball, toe)
        }

        report.add(0, "${bones.size} os posés : colonne, cou, tête, visage, cheveux, bras, mains, 10 doigts, jambes, pieds, orteils")
        return Result(bones, controllers(bones, names), report)
    }

    private fun largestComponent(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val label = IntArray(w * h)
        var bestLabel = 0; var bestSize = 0; var cur = 0
        val stack = IntArray(w * h)
        for (s in m.indices) {
            if (!m[s] || label[s] != 0) continue
            cur++
            var sp = 0; var size = 0
            stack[sp++] = s; label[s] = cur
            while (sp > 0) {
                val i = stack[--sp]; size++
                val x = i % w; val y = i / w
                for (dy in -1..1) for (dx in -1..1) {
                    val xx = x + dx; val yy = y + dy
                    if (xx in 0 until w && yy in 0 until h) {
                        val j = yy * w + xx
                        if (m[j] && label[j] == 0) { label[j] = cur; stack[sp++] = j }
                    }
                }
            }
            if (size > bestSize) { bestSize = size; bestLabel = cur }
        }
        return BooleanArray(w * h) { label[it] == bestLabel && bestLabel != 0 }
    }

    /** Bouts de doigts : maxima locaux de la distance géodésique depuis la paume, dans la zone de la main. */
    private fun findTips(g: Grid, wrist: FloatArray, palm: FloatArray, handTip: FloatArray, handLen: Float, maxTips: Int): List<FloatArray> {
        val r = handLen * 1.4f
        val dirX = handTip[0] - wrist[0]; val dirY = handTip[1] - wrist[1]
        val inHand = { i: Int ->
            val x = i % g.w; val y = i / g.w
            hypot(x - palm[0], y - palm[1]) < r && ((x - wrist[0]) * dirX + (y - wrist[1]) * dirY) > 0f
        }
        val p = g.nearestInside(palm[0], palm[1])
        val dist = IntArray(g.w * g.h) { -1 }
        val q = ArrayDeque<Int>()
        val s = p[1] * g.w + p[0]
        if (!inHand(s)) return emptyList()
        dist[s] = 0; q.addLast(s)
        var maxD = 0
        while (q.isNotEmpty()) {
            val i = q.removeFirst()
            val x = i % g.w; val y = i / g.w
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (!g.inside(xx, yy)) continue
                val j = yy * g.w + xx
                if (dist[j] >= 0 || !inHand(j)) continue
                dist[j] = dist[i] + 1; maxD = max(maxD, dist[j]); q.addLast(j)
            }
        }
        if (maxD < 3) return emptyList()
        val rad = max(2, (handLen * 0.12f).roundToInt())
        val cands = ArrayList<IntArray>()
        for (i in dist.indices) {
            val d = dist[i]
            if (d < maxD * 0.5f) continue
            val x = i % g.w; val y = i / g.w
            var isMax = true
            loop@ for (dy in -rad..rad) for (dx in -rad..rad) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until g.w && yy in 0 until g.h && dist[yy * g.w + xx] > d) { isMax = false; break@loop }
            }
            if (isMax) cands.add(intArrayOf(x, y, d))
        }
        cands.sortByDescending { it[2] }
        val out = ArrayList<FloatArray>()
        val minSep = max(2f, handLen * 0.16f)
        for (c in cands) {
            if (out.size >= maxTips) break
            if (out.all { hypot(it[0] - c[0], it[1] - c[1]) >= minSep }) out.add(floatArrayOf(c[0].toFloat(), c[1].toFloat()))
        }
        return out
    }

    /** Éventail de doigts par défaut autour de la direction de la main. */
    private fun templateFan(palm: FloatArray, tip: FloatArray, handLen: Float, n: Int, sd: Int): List<FloatArray> {
        val a0 = atan2(tip[1] - palm[1], tip[0] - palm[0])
        val offs = listOf(-60f, -25f, -5f, 15f, 35f).map { it * sd }
        val lens = listOf(0.55f, 0.75f, 0.8f, 0.75f, 0.62f)
        return (0 until n).map { k ->
            val a = a0 + Math.toRadians(offs[k].toDouble()).toFloat()
            floatArrayOf(palm[0] + cos(a) * handLen * lens[k], palm[1] + sin(a) * handLen * lens[k])
        }
    }

    /** Pouce = doigt le plus écarté des autres ; les suivants dans l'ordre angulaire. */
    private fun nameFingers(tips: List<FloatArray>, palm: FloatArray, sd: Int): List<Pair<String, FloatArray>> {
        val ang = tips.map { atan2(it[1] - palm[1], it[0] - palm[0]) }
        val mean = atan2(ang.map { sin(it) }.sum(), ang.map { cos(it) }.sum())
        fun dAng(a: Float) = abs(norm(Math.toDegrees((a - mean).toDouble()).toFloat()))
        val thumb = ang.indices.maxByOrNull { dAng(ang[it]) } ?: 0
        val thumbSign = Math.signum(norm(Math.toDegrees((ang[thumb] - mean).toDouble()).toFloat()))
        val rest = ang.indices.filter { it != thumb }.sortedBy { -thumbSign * norm(Math.toDegrees((ang[it] - mean).toDouble()).toFloat()) }
        val order = listOf(thumb) + rest
        return order.mapIndexed { k, i -> FINGERS[k.coerceAtMost(4)] to tips[i] }
    }

    /** Contrôleurs de pose générés : mains, coudes, genoux, bras, tête, sourcils, buste. */
    private fun controllers(bones: List<Bone>, idx: Map<String, Int>): List<PoseController> {
        fun flex(b: Bone, k: Float) = (if (abs(b.minA) > abs(b.maxA)) b.minA else b.maxA) * k
        val out = ArrayList<PoseController>()
        for (s in listOf("G", "D")) {
            val fingers = bones.indices.filter { i -> FINGERS.drop(1).any { bones[i].name.startsWith("$it $s ") } }
            val thumb = bones.indices.filter { bones[it].name.startsWith("Pouce $s ") }
            out.add(PoseController("Fermer la main $s", (fingers.associateWith { flex(bones[it], 0.85f) }) + thumb.associateWith { flex(bones[it], 0.6f) }))
            idx["Avant-bras $s"]?.let { out.add(PoseController("Plier le coude $s", mapOf(it to flex(bones[it], 0.8f)))) }
            idx["Bras $s"]?.let { val b = bones[it]; out.add(PoseController("Lever le bras $s", mapOf(it to (if (s == "G") b.minA else b.maxA) * 0.75f))) }
            idx["Jambe $s"]?.let { out.add(PoseController("Plier le genou $s", mapOf(it to flex(bones[it], 0.6f)))) }
        }
        idx["Tête"]?.let { out.add(PoseController("Pencher la tête", mapOf(it to 25f))) }
        val brows = listOfNotNull(idx["Sourcil G"]?.let { it to -12f }, idx["Sourcil D"]?.let { it to 12f })
        if (brows.isNotEmpty()) out.add(PoseController("Hausser les sourcils", brows.toMap()))
        idx["Torse"]?.let { out.add(PoseController("Pencher le buste", mapOf(it to 20f))) }
        return out
    }
}
