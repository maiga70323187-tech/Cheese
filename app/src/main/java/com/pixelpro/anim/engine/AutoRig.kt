package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.RectF
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Rig automatique : à partir d'une seule image de personnage (de face ou de trois-quarts, fond uni),
 * détecte la tête, le cou, le torse, le bassin, les bras (bras, avant-bras, main) et les jambes
 * (cuisse, jambe, pied), puis fabrique un personnage découpé prêt à animer :
 * calques vectoriels (calque automatique), hiérarchie parent → enfant, pivots aux articulations,
 * limites anatomiques, recouvrement aux jointures (pas de trou quand un membre pivote),
 * calque « Yeux » (ouverts / fermés) et calque « Bouche » (tableau de bouches A–X pour parler).
 *
 * Tout est calculé sur l'appareil, sans réseau.
 */
object AutoRig {

    // Parties (index dans le tableau des propriétaires)
    const val HEAD = 0; const val NECK = 1; const val TORSO = 2; const val HIPS = 3
    const val ARM_D = 4; const val FORE_D = 5; const val HAND_D = 6
    const val ARM_G = 7; const val FORE_G = 8; const val HAND_G = 9
    const val THIGH_D = 10; const val SHIN_D = 11; const val FOOT_D = 12
    const val THIGH_G = 13; const val SHIN_G = 14; const val FOOT_G = 15
    const val PARTS = 16

    val NAMES = arrayOf(
        "Tête", "Cou", "Torse", "Bassin",
        "Bras D", "Avant-bras D", "Main D", "Bras G", "Avant-bras G", "Main G",
        "Cuisse D", "Jambe D", "Pied D", "Cuisse G", "Jambe G", "Pied G",
    )
    /** Parent de chaque partie (-1 = racine du personnage). */
    private val PARENT = intArrayOf(
        NECK, TORSO, HIPS, -1,
        TORSO, ARM_D, FORE_D, TORSO, ARM_G, FORE_G,
        HIPS, THIGH_D, SHIN_D, HIPS, THIGH_G, SHIN_G,
    )
    /** Ordre d'affichage (arrière → avant), comme le pantin : jambes derrière le torse, bras devant. */
    private val ORDER = intArrayOf(
        HIPS, THIGH_D, SHIN_D, FOOT_D, THIGH_G, SHIN_G, FOOT_G, TORSO,
        ARM_D, FORE_D, HAND_D, NECK, HEAD, ARM_G, FORE_G, HAND_G,
    )

    class Options(
        val detail: Int = 1,
        val lineWidth: Float = 3f,
        val lineColor: Int = 0xFF1B1B24.toInt(),
        val lines: Boolean = true,
        /** Hauteur du personnage dans la scène (fraction de la hauteur du projet). */
        val heightFrac: Float = 0.68f,
    )

    /** Point (coordonnées de l'analyse, en pixels). */
    class P(val x: Float, val y: Float)

    /** Résultat de la détection du corps (en pixels de l'analyse). */
    class Body(
        val w: Int, val h: Int,
        /** Propriétaire de chaque pixel : index de partie, ou -1 (fond). */
        val owner: IntArray,
        /** Pivot de chaque partie (null = partie absente). */
        val pivot: Array<P?>,
        /** Point « suivant » (articulation enfant / bout du membre) : angle de repos. */
        val tip: Array<P?>,
        val bbox: IntArray,           // x0, y0, x1, y1
        val eyes: List<IntArray>,     // boîtes x0, y0, x1, y1
        val mouth: IntArray?,         // boîte, ou null (position estimée)
        val mouthGuess: IntArray,
        val skin: Int,                // couleur de peau (étiquette de la tête la plus fréquente)
        val notes: List<String>,
    ) {
        fun has(part: Int) = pivot[part] != null
    }

    class Result(
        /** Calques dans l'ordre d'affichage ; la racine « 🧍 Personnage » en premier. */
        val layers: List<Layer>,
        val root: Layer,
        /** Cadre de l'image d'origine dans la scène (pour le modèle en papier calque). */
        val imageRect: RectF,
        val found: List<String>,
        val notes: List<String>,
    )

    // ------------------------------------------------------------------ Construction complète

    /** @return null si le personnage n'a pas pu être séparé du fond. */
    fun build(src: Bitmap, sceneW: Int, sceneH: Int, opt: Options = Options(), name: String = "Personnage"): Result? {
        val pr = AutoTrace.preset(opt.detail)
        val a = AutoTrace.analyse(src, pr.res, pr.k, pr.minArea, true)
        val body = detect(a) ?: return null
        // Placement : personnage centré, pieds à 92 % de la hauteur (place au-dessus pour saluer, sauter)
        val b = body.bbox
        val bw = (b[2] - b[0] + 1).toFloat(); val bh = (b[3] - b[1] + 1).toFloat()
        val s = max(bh / (opt.heightFrac * sceneH), bw / (0.92f * sceneW))
        val left = sceneW / 2f - ((b[0] + b[2] + 1) / 2f) / s
        val top = sceneH * 0.92f - (b[3] + 1) / s
        val dst = RectF(left, top, left + a.w / s, top + a.h / s)
        fun sx(x: Float) = (x + 0.5f) / s + dst.left
        fun sy(y: Float) = (y + 0.5f) / s + dst.top

        val st = AutoTrace.Settings(AutoTrace.Mode.COLORS_LINES, opt.detail, opt.lineWidth, opt.lineColor)
        val w = a.w; val h = a.h
        // Masques étendus : partie + disque de recouvrement pris sur le parent autour du pivot
        val fg = BooleanArray(w * h) { body.owner[it] >= 0 }
        val ext = Array(PARTS) { p -> if (body.has(p)) BooleanArray(w * h) { body.owner[it] == p } else null }
        for (p in 0 until PARTS) {
            val m = ext[p] ?: continue
            val par = PARENT[p]
            if (par < 0 || ext[par] == null) continue
            val pv = body.pivot[p]!!
            val r = jointRadius(fg, w, h, pv) * 1.2f
            // Matière du membre autour de l'articulation (manche, pantalon, peau) : seule recopiée sur le parent,
            // pour qu'un membre qui pivote ne laisse ni trou ni morceau d'une autre couleur
            val hist = HashMap<Int, Int>()
            disc(pv, r * 1.6f, w, h) { i -> if (body.owner[i] == p) a.labels[i].let { l -> if (l >= 0) hist[l] = (hist[l] ?: 0) + 1 } }
            val mat = hist.maxByOrNull { it.value }?.key ?: -1
            disc(pv, r, w, h) { i -> if (body.owner[i] == par && (a.labels[i] == mat || mat < 0)) m[i] = true }
        }
        val ink = AutoTrace.inkMask(a, pr)
        val polys = if (opt.lines) AutoTrace.linePolys(a, pr) else emptyList()

        val layers = HashMap<Int, Layer>()
        for (p in 0 until PARTS) {
            val m = ext[p] ?: continue
            val strokes = partStrokes(a, pr, s, dst, m, ink, polys, st)
            if (strokes.isEmpty()) continue
            val l = Layer(NAMES[p])
            l.drawings[0] = Drawing("1", strokes.toMutableList())
            val pv = body.pivot[p]!!
            l.pivotX = sx(pv.x); l.pivotY = sy(pv.y)
            val tp = body.tip[p]
            val rest = if (tp != null) Math.toDegrees(atan2((tp.y - pv.y).toDouble(), (tp.x - pv.x).toDouble())).toFloat() else 0f
            val (lo, hi) = Anatomy.limitsFor(NAMES[p], rest)
            if (lo > -180f || hi < 180f) { l.rotMin = lo; l.rotMax = hi }
            layers[p] = l
        }
        if (HIPS !in layers || TORSO !in layers) return null
        // Parents manquants (ex. cou absent) : on remonte la chaîne
        fun parentOf(p: Int): Int { var q = PARENT[p]; while (q >= 0 && q !in layers) q = PARENT[q]; return q }

        val root = Layer("🧍 $name")
        root.drawings[0] = Drawing("1")
        root.characterRoot = true
        root.sourceCharacter = "auto-" + java.lang.Long.toString(System.nanoTime(), 36)
        root.pivotX = sx((b[0] + b[2]) / 2f); root.pivotY = sy(b[3].toFloat())
        for ((p, l) in layers) {
            val q = parentOf(p)
            l.parentId = if (q < 0) root.id else layers[q]!!.id
            l.sourceCharacter = root.sourceCharacter
        }

        val out = ArrayList<Layer>()
        out += root
        for (p in ORDER) {
            layers[p]?.let { out += it }
            if (p == HEAD) layers[HEAD]?.let { head ->
                eyesLayer(a, pr, s, dst, body, ink, polys, st, head)?.let { it.sourceCharacter = root.sourceCharacter; out += it }
                mouthLayer(a, s, dst, body, opt, head).let { it.sourceCharacter = root.sourceCharacter; out += it }
            }
        }
        val found = ArrayList<String>()
        found += "tête" + if (NECK in layers) " et cou" else ""
        found += "torse et bassin"
        val arms = listOf(ARM_D, ARM_G).count { it in layers }
        if (arms > 0) found += if (arms == 2) "2 bras (bras, avant-bras, main)" else "1 bras"
        val legs = listOf(THIGH_D, THIGH_G).count { it in layers }
        if (legs > 0) found += if (legs == 2) "2 jambes (cuisse, jambe, pied)" else "1 jambe"
        if (body.eyes.isNotEmpty()) found += "yeux (clignement)"
        found += if (body.mouth != null) "bouche (8 formes pour parler)" else "bouche ajoutée (8 formes)"
        return Result(out, root, dst, found, body.notes)
    }

    /** Aplats + encre + traits d'une partie (masque étendu), recadrés sur la partie pour aller vite. */
    private fun partStrokes(
        a: AutoTrace.Analysis, pr: AutoTrace.Preset, s: Float, dst: RectF, m: BooleanArray,
        ink: BooleanArray, polys: List<Pair<FloatArray, Boolean>>, st: AutoTrace.Settings,
    ): List<Stroke> {
        val w = a.w; val h = a.h
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (i in m.indices) if (m[i]) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        if (x1 < 0) return emptyList()
        x0 = max(0, x0 - 2); y0 = max(0, y0 - 2); x1 = min(w - 1, x1 + 2); y1 = min(h - 1, y1 + 2)
        val cw = x1 - x0 + 1; val ch = y1 - y0 + 1
        val lab = IntArray(cw * ch); val lum = IntArray(cw * ch); val cm = BooleanArray(cw * ch); val ci = BooleanArray(cw * ch)
        for (y in 0 until ch) for (x in 0 until cw) {
            val i = (y + y0) * w + x + x0; val j = y * cw + x
            lab[j] = a.labels[i]; lum[j] = a.lum[i]; cm[j] = m[i]; ci[j] = ink[i] && m[i]
        }
        val ca = AutoTrace.Analysis(cw, ch, lab, a.palette, lum)
        val cdst = RectF(dst.left + x0 / s, dst.top + y0 / s, dst.left + (x1 + 1) / s, dst.top + (y1 + 1) / s)
        val out = ArrayList<Stroke>()
        out += AutoTrace.fills(ca, pr, s, cdst, cm)
        AutoTrace.maskToRegionPoints(ci, cw, ch, pr.eps * 0.7f, s, cdst, relaxIt = 1)?.let {
            out += Stroke(ShapeKind.REGION, it, null, 0, 0f, st.lineColor)
        }
        // Traits : morceaux des contours globaux qui passent dans la partie (aucune couture à la découpe)
        fun inside(cx: Float, cy: Float): Boolean {
            val x = cx.roundToInt(); val y = cy.roundToInt()
            for (dy in -1..0) for (dx in -1..0) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h && m[yy * w + xx]) return true
            }
            return false
        }
        for ((p, closed) in polys) {
            val n = p.size / 2
            var allIn = true
            val flags = BooleanArray(n) { k -> inside(p[2 * k], p[2 * k + 1]).also { if (!it) allIn = false } }
            if (allIn) { AutoTrace.polyStroke(p, closed, pr, s, dst, st)?.let { out += it }; continue }
            var k = 0
            while (k < n) {
                if (!flags[k]) { k++; continue }
                var e = k
                while (e + 1 < n && flags[e + 1]) e++
                val a0 = max(0, k - 1); val a1 = min(n - 1, e + 1)
                if (a1 > a0) AutoTrace.polyStroke(p.copyOfRange(2 * a0, 2 * a1 + 2), false, pr, s, dst, st)?.let { out += it }
                k = e + 1
            }
        }
        return out
    }

    // ------------------------------------------------------------------ Détection du corps

    fun detect(a: AutoTrace.Analysis): Body? {
        val w = a.w; val h = a.h
        val fg0 = BooleanArray(w * h) { a.labels[it] >= 0 }
        val fg = mainComponent(fg0, w, h) ?: return null
        var area = 0
        var bx0 = w; var by0 = h; var bx1 = -1; var by1 = -1
        for (i in fg.indices) if (fg[i]) {
            area++
            val x = i % w; val y = i / w
            if (x < bx0) bx0 = x; if (x > bx1) bx1 = x; if (y < by0) by0 = y; if (y > by1) by1 = y
        }
        // Fond non séparé (image pleine) ou personnage minuscule : on renonce, avec un conseil
        if (area < w * h * 0.015f || area > w * h * 0.9f) return null
        val H = (by1 - by0 + 1).toFloat()
        val W = (bx1 - bx0 + 1).toFloat()
        if (H < 40) return null
        val notes = ArrayList<String>()
        fun f(y: Int, x: Int) = x in 0 until w && y in 0 until h && fg[y * w + x]

        // Séquences de pixels par ligne ; « séquence centrale » = celle qui contient (ou frôle) cx
        fun runAt(y: Int, cx: Float): IntArray? {
            if (y !in 0 until h) return null
            var best: IntArray? = null; var bd = Float.MAX_VALUE
            var x = bx0
            while (x <= bx1) {
                if (!fg[y * w + x]) { x++; continue }
                val s0 = x
                while (x <= bx1 && fg[y * w + x]) x++
                val d = if (cx < s0) s0 - cx else if (cx > x - 1) cx - (x - 1) else 0f
                if (d < bd) { bd = d; best = intArrayOf(s0, x - 1) }
            }
            return if (best != null && bd <= W * 0.06f) best else null
        }
        // Centre de la tête
        var sx = 0.0; var n = 0
        for (y in by0..(by0 + (0.12f * H).toInt())) for (x in bx0..bx1) if (f(y, x)) { sx += x; n++ }
        val cxHead = if (n > 0) (sx / n).toFloat() else (bx0 + bx1) / 2f
        val wc = FloatArray(h)
        val cRun = arrayOfNulls<IntArray>(h)
        run {
            var cx = cxHead
            for (y in by0..by1) {
                val r = runAt(y, cx)
                cRun[y] = r
                wc[y] = if (r != null) (r[1] - r[0] + 1).toFloat() else 0f
                if (r != null && y < by0 + 0.6f * H) cx = cx * 0.8f + (r[0] + r[1]) / 2f * 0.2f
            }
        }
        val ws = FloatArray(h) { y -> var t = 0f; var c = 0; for (k in -2..2) { val yy = y + k; if (yy in by0..by1) { t += wc[yy]; c++ } }; if (c > 0) t / c else 0f }

        // --- Cou : rétrécissement le plus marqué sous la tête
        // En descendant : la tête s'élargit, se resserre (menton, cou), puis s'élargit de nouveau (épaules)
        var headW = 0f
        var neckY = -1; var neckW = Float.MAX_VALUE
        run {
            var narrowing = false
            for (y in by0..(by0 + 0.55f * H).toInt().coerceAtMost(by1)) {
                val v = ws[y]
                if (!narrowing) {
                    if (v > headW) headW = v
                    if (y > by0 + 0.05f * H && v < headW * 0.75f) narrowing = true
                }
                if (narrowing) {
                    if (v > 0 && v < neckW) { neckW = v; neckY = y }
                    if (v > neckW * 1.6f && v > headW * 0.6f) break
                }
            }
        }
        if (neckY < 0 || neckW > headW * 0.85f) {
            neckY = (by0 + 0.24f * H).toInt(); neckW = headW * 0.45f
            notes += "Cou peu visible : séparation tête / corps estimée."
        }
        var chinY = neckY
        while (chinY > by0 + 0.05f * H && ws[chinY - 1] <= neckW * 1.12f) chinY--
        var neckBot = neckY
        while (neckBot < by1 && ws[neckBot + 1] <= neckW * 1.12f) neckBot++
        var shoulderY = neckBot
        val shLim = (neckBot + 0.1f * H).toInt().coerceAtMost(by1)
        while (shoulderY < shLim && ws[shoulderY] < neckW * 1.7f) shoulderY++
        val hasNeck = shoulderY - chinY >= 0.025f * H
        val neckRun = cRun[neckY]
        val cxNeck = if (neckRun != null) (neckRun[0] + neckRun[1]) / 2f else cxHead

        // --- Bassin / entrejambe : en remontant des pieds, le centre devient plein
        var cxBody = cxNeck
        run {
            val xs = ArrayList<Float>()
            for (y in shoulderY..(shoulderY + 0.2f * H).toInt().coerceAtMost(by1)) cRun[y]?.let { xs += (it[0] + it[1]) / 2f }
            if (xs.isNotEmpty()) { xs.sort(); cxBody = xs[xs.size / 2] }
        }
        fun centreFg(y: Int): Boolean { val c = cxBody.roundToInt(); return f(y, c) || f(y, c - 1) || f(y, c + 1) }
        var crotchY = -1
        run {
            var y = by1 - (0.01f * H).toInt()
            var gap = 0
            while (y > shoulderY + 0.15f * H) {
                if (!centreFg(y)) gap++ else if (gap >= 0.06f * H) { crotchY = y; break } else gap = 0
                y--
            }
        }
        val legsApart = crotchY > 0
        if (!legsApart) {
            crotchY = (shoulderY + 0.46f * (by1 - shoulderY)).toInt()
            notes += "Jambes collées ou robe : jambes séparées au milieu."
        }
        val waistY = (shoulderY + 0.62f * (crotchY - shoulderY)).toInt()

        // --- Bande du torse (sans les bras) : lignes les plus étroites entre aisselles et bassin
        var tL: Float; var tR: Float
        run {
            val rows = ArrayList<IntArray>()
            for (y in (shoulderY + 0.15f * (crotchY - shoulderY)).toInt()..(crotchY - (0.05f * (crotchY - shoulderY)).toInt())) cRun[y]?.let { rows += it }
            if (rows.isEmpty()) { tL = cxBody - W * 0.18f; tR = cxBody + W * 0.18f; return@run }
            val widths = rows.map { it[1] - it[0] + 1 }.sorted()
            val wT = widths[(widths.size * 0.3f).toInt().coerceAtMost(widths.size - 1)]
            val sel = rows.filter { it[1] - it[0] + 1 <= wT * 1.08f }
            val ls = sel.map { it[0] }.sorted(); val rs = sel.map { it[1] }.sorted()
            tL = ls[ls.size / 2].toFloat(); tR = rs[rs.size / 2].toFloat()
        }
        val bandW = tR - tL + 1

        // --- Bras : composantes hors de la bande du torse, accrochées à l'épaule
        val owner = IntArray(w * h) { -1 }
        val pivot = arrayOfNulls<P>(PARTS)
        val tip = arrayOfNulls<P>(PARTS)
        val armTop = (shoulderY - 0.03f * H).toInt()
        val outside = BooleanArray(w * h) { i ->
            if (!fg[i]) false else { val x = i % w; val y = i / w; y >= armTop && (x < tL - 1 || x > tR + 1) }
        }
        val comp = IntArray(w * h) { -1 }
        val compArea = ArrayList<Int>()
        run {
            val q = ArrayDeque<Int>()
            for (i in outside.indices) {
                if (!outside[i] || comp[i] >= 0) continue
                val id = compArea.size; var c = 0
                comp[i] = id; q.add(i)
                while (q.isNotEmpty()) {
                    val j = q.poll(); c++
                    val x = j % w; val y = j / w
                    if (x > 0 && outside[j - 1] && comp[j - 1] < 0) { comp[j - 1] = id; q.add(j - 1) }
                    if (x < w - 1 && outside[j + 1] && comp[j + 1] < 0) { comp[j + 1] = id; q.add(j + 1) }
                    if (y > 0 && outside[j - w] && comp[j - w] < 0) { comp[j - w] = id; q.add(j - w) }
                    if (y < h - 1 && outside[j + w] && comp[j + w] < 0) { comp[j + w] = id; q.add(j + w) }
                }
                compArea += c
            }
        }
        val attachEnd = (shoulderY + 0.4f * (crotchY - shoulderY)).toInt()
        fun armFor(side: Int, parts: IntArray) {
            // side -1 : gauche de l'écran (bras D du personnage), +1 : droite de l'écran (bras G)
            val edge = if (side < 0) (tL - 2).roundToInt() else (tR + 2).roundToInt()
            val counts = HashMap<Int, Int>()
            for (y in armTop..attachEnd) {
                if (edge !in 0 until w || y !in 0 until h) continue
                val c = comp[y * w + edge]; if (c >= 0) counts[c] = (counts[c] ?: 0) + 1
            }
            val id = counts.keys.maxByOrNull { compArea[it] } ?: return
            if (compArea[id] < area * 0.004f) return
            // Graines : contact avec le torse, en haut (épaule)
            var ya0 = Int.MAX_VALUE
            for (y in armTop..attachEnd) if (y in 0 until h && edge in 0 until w && comp[y * w + edge] == id) { ya0 = y; break }
            if (ya0 == Int.MAX_VALUE) return
            val seeds = ArrayList<Int>()
            for (y in ya0..min(h - 1, ya0 + (0.07f * H).toInt())) {
                for (dx in 0..2) {
                    val x = edge - side * dx
                    if (x in 0 until w && comp[y * w + x] == id) seeds += y * w + x
                }
            }
            if (seeds.isEmpty()) return
            val d = geodesic(comp, id, w, h, seeds)
            var L = 0; var tipI = seeds[0]
            for (i in d.indices) if (d[i] > L) { L = d[i]; tipI = i }
            if (L < 0.05f * H) return
            fun band(f0: Float, f1: Float): P? {
                var tx = 0.0; var ty = 0.0; var c = 0
                for (i in d.indices) if (d[i] >= 0 && d[i] >= f0 * L && d[i] <= f1 * L) { tx += i % w; ty += i / w; c++ }
                return if (c > 0) P((tx / c).toFloat(), (ty / c).toFloat()) else null
            }
            var syv = 0f; for (i in seeds) syv += i / w; syv /= seeds.size
            val sh = P(edge - side * (0.05f * bandW) , syv)
            val el = band(0.40f, 0.46f) ?: return
            val wr = band(0.75f, 0.81f) ?: return
            val ht = band(0.95f, 1f) ?: P((tipI % w).toFloat(), (tipI / w).toFloat())
            for (i in d.indices) {
                val v = d[i]; if (v < 0) continue
                owner[i] = when { v < 0.43f * L -> parts[0]; v < 0.78f * L -> parts[1]; else -> parts[2] }
            }
            pivot[parts[0]] = sh; tip[parts[0]] = el
            pivot[parts[1]] = el; tip[parts[1]] = wr
            pivot[parts[2]] = wr; tip[parts[2]] = ht
        }
        armFor(-1, intArrayOf(ARM_D, FORE_D, HAND_D))
        armFor(1, intArrayOf(ARM_G, FORE_G, HAND_G))
        if (pivot[ARM_D] == null || pivot[ARM_G] == null) {
            notes += "Bras collé au corps : écartez un peu les bras sur l'image pour qu'ils soient animables."
        }

        // --- Jambes : sous l'entrejambe, côté gauche / droit du centre
        val legBot = by1
        fun legRun(y: Int, side: Int): IntArray? {
            var best: IntArray? = null
            var x = bx0
            while (x <= bx1) {
                val i = y * w + x
                if (!fg[i] || owner[i] >= 0) { x++; continue }
                val s0 = x
                while (x <= bx1 && fg[y * w + x] && owner[y * w + x] < 0) x++
                val a0 = if (side < 0) s0 else max(s0, cxBody.roundToInt())
                val a1 = if (side < 0) min(x - 1, cxBody.roundToInt() - 1) else x - 1
                if (a1 >= a0 && (best == null || a1 - a0 > best[1] - best[0])) best = intArrayOf(a0, a1)
            }
            return best
        }
        val legLen = legBot - crotchY
        for ((side, parts) in listOf(-1 to intArrayOf(THIGH_D, SHIN_D, FOOT_D), 1 to intArrayOf(THIGH_G, SHIN_G, FOOT_G))) {
            if (legLen < 0.12f * H) break
            val top = legRun(min(by1, crotchY + (0.03f * H).toInt()), side) ?: continue
            // Largeur du tibia, puis cheville là où le pied s'élargit
            val shinW = ArrayList<Int>()
            for (y in (crotchY + 0.55f * legLen).toInt()..(crotchY + 0.8f * legLen).toInt()) legRun(y, side)?.let { shinW += it[1] - it[0] + 1 }
            val sw = if (shinW.isEmpty()) (top[1] - top[0] + 1) * 0.7f else shinW.sorted()[shinW.size / 2].toFloat()
            var ankleY = legBot - (0.03f * H).toInt()
            var y = legBot
            while (y > legBot - 0.13f * H) {
                val r = legRun(y, side)
                if (r != null && r[1] - r[0] + 1 <= sw * 1.2f) { ankleY = y; break }
                y--
            }
            ankleY = ankleY.coerceIn((legBot - 0.12f * H).toInt(), (legBot - 0.03f * H).toInt())
            val kneeY = (crotchY + 0.5f * (ankleY - crotchY)).toInt()
            fun mid(yy: Int): Float? = legRun(yy, side)?.let { (it[0] + it[1]) / 2f }
            val hx = (top[0] + top[1]) / 2f
            val hip = P(hx, crotchY - 0.2f * (top[1] - top[0] + 1))
            val knee = P(mid(kneeY) ?: hx, kneeY.toFloat())
            val ankle = P(mid(ankleY) ?: knee.x, ankleY.toFloat())
            // Pied : centre de la zone sous la cheville
            var fx = 0.0; var fyv = 0.0; var fc = 0
            for (yy in crotchY..legBot) for (xx in bx0..bx1) {
                val i = yy * w + xx
                if (!fg[i] || owner[i] >= 0) continue
                if ((side < 0) != (xx < cxBody)) continue
                owner[i] = when { yy < kneeY -> parts[0]; yy < ankleY -> parts[1]; else -> parts[2] }
                if (yy >= ankleY) { fx += xx; fyv += yy; fc++ }
            }
            val toe = if (fc > 0) P((fx / fc).toFloat() + side * 0.02f * H, (fyv / fc).toFloat()) else P(ankle.x, legBot.toFloat())
            pivot[parts[0]] = hip; tip[parts[0]] = knee
            pivot[parts[1]] = knee; tip[parts[1]] = ankle
            pivot[parts[2]] = ankle; tip[parts[2]] = toe
        }

        // --- Tronc et tête
        val nL = neckRun?.get(0) ?: (cxNeck - neckW / 2).toInt()
        val nR = neckRun?.get(1) ?: (cxNeck + neckW / 2).toInt()
        for (i in fg.indices) {
            if (!fg[i] || owner[i] >= 0) continue
            val x = i % w; val y = i / w
            owner[i] = when {
                y < chinY -> HEAD
                y < shoulderY -> if (hasNeck && x >= nL - 1 && x <= nR + 1) NECK else if (hasNeck) TORSO else HEAD
                y < waistY -> TORSO
                else -> HIPS
            }
        }
        pivot[HEAD] = P(cxNeck, if (hasNeck) chinY + 0.4f * (shoulderY - chinY) else chinY.toFloat())
        tip[HEAD] = P(cxHead, by0.toFloat())
        if (hasNeck) { pivot[NECK] = P(cxNeck, shoulderY.toFloat()); tip[NECK] = pivot[HEAD] }
        pivot[TORSO] = P(cxBody, waistY.toFloat()); tip[TORSO] = P(cxNeck, shoulderY.toFloat())
        pivot[HIPS] = P(cxBody, (waistY + crotchY) / 2f); tip[HIPS] = P(cxBody, crotchY.toFloat())
        // Partie sans aucun pixel : absente
        val cnt = IntArray(PARTS); for (v in owner) if (v >= 0) cnt[v]++
        for (p in 0 until PARTS) if (cnt[p] == 0) { pivot[p] = null; tip[p] = null }

        // --- Visage : peau, yeux, bouche
        val headMask = BooleanArray(w * h) { owner[it] == HEAD }
        val hc = IntArray(a.palette.size)
        for (i in headMask.indices) if (headMask[i]) a.labels[i].let { if (it >= 0) hc[it]++ }
        val skinL = hc.indices.maxByOrNull { hc[it] } ?: 0
        val headTop = by0; val headH = (chinY - by0).coerceAtLeast(1)
        val headArea = headMask.count { it }
        fun palLum(l: Int): Int { val c = a.palette[l]; return (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000 }
        val skinLum = palLum(skinL)
        val eyes = findEyes(a, headMask, w, h, headTop, headH, headArea, cxNeck, skinL, skinLum)
        val (mouth, guess) = findMouth(a, headMask, w, h, headTop, headH, headArea, cxNeck, headW, skinL, skinLum, eyes)
        return Body(w, h, owner, pivot, tip, intArrayOf(bx0, by0, bx1, by1), eyes, mouth, guess, a.palette[skinL] or (0xFF shl 24), notes)
    }

    private fun mainComponent(m: BooleanArray, w: Int, h: Int): BooleanArray? {
        val comp = IntArray(w * h) { -1 }
        val areas = ArrayList<Int>(); val boxes = ArrayList<IntArray>()
        val q = ArrayDeque<Int>()
        for (i in m.indices) {
            if (!m[i] || comp[i] >= 0) continue
            val id = areas.size; var c = 0
            val bb = intArrayOf(w, h, -1, -1)
            comp[i] = id; q.add(i)
            while (q.isNotEmpty()) {
                val j = q.poll(); c++
                val x = j % w; val y = j / w
                if (x < bb[0]) bb[0] = x; if (x > bb[2]) bb[2] = x; if (y < bb[1]) bb[1] = y; if (y > bb[3]) bb[3] = y
                for (dy in -1..1) for (dx in -1..1) {
                    val xx = x + dx; val yy = y + dy
                    if (xx !in 0 until w || yy !in 0 until h) continue
                    val k = yy * w + xx
                    if (m[k] && comp[k] < 0) { comp[k] = id; q.add(k) }
                }
            }
            areas += c; boxes += bb
        }
        if (areas.isEmpty()) return null
        val main = areas.indices.maxByOrNull { areas[it] }!!
        val mb = boxes[main]
        // Morceaux détachés (mèche, accessoire) à l'intérieur du cadre du personnage : conservés
        val keep = BooleanArray(areas.size) { k ->
            k == main || (areas[k] >= areas[main] * 0.004f && boxes[k][0] >= mb[0] && boxes[k][2] <= mb[2] && boxes[k][1] >= mb[1] && boxes[k][3] <= mb[3])
        }
        return BooleanArray(w * h) { comp[it] >= 0 && keep[comp[it]] }
    }

    /** Distance géodésique (pas de 1, voisinage 8) dans une composante, depuis des graines ; -1 ailleurs. */
    private fun geodesic(comp: IntArray, id: Int, w: Int, h: Int, seeds: List<Int>): IntArray {
        val d = IntArray(w * h) { -1 }
        val q = ArrayDeque<Int>()
        for (s in seeds) if (d[s] < 0) { d[s] = 0; q.add(s) }
        while (q.isNotEmpty()) {
            val j = q.poll()
            val x = j % w; val y = j / w
            for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val xx = x + dx; val yy = y + dy
                if (xx !in 0 until w || yy !in 0 until h) continue
                val k = yy * w + xx
                if (comp[k] == id && d[k] < 0) { d[k] = d[j] + 1; q.add(k) }
            }
        }
        return d
    }

    /** Rayon de l'articulation : distance du pivot au bord du personnage (16 directions). */
    private fun jointRadius(fg: BooleanArray, w: Int, h: Int, p: P): Float {
        var best = Float.MAX_VALUE
        for (k in 0 until 16) {
            val a = Math.PI * 2 * k / 16
            val dx = cos(a).toFloat(); val dy = sin(a).toFloat()
            var r = 0f
            while (r < max(w, h)) {
                val x = (p.x + dx * r).roundToInt(); val y = (p.y + dy * r).roundToInt()
                if (x !in 0 until w || y !in 0 until h || !fg[y * w + x]) break
                r += 1f
            }
            best = min(best, r)
        }
        return best.coerceIn(2f, max(w, h) * 0.08f)
    }

    private inline fun disc(c: P, r: Float, w: Int, h: Int, f: (Int) -> Unit) {
        val x0 = max(0, (c.x - r).toInt()); val x1 = min(w - 1, (c.x + r).toInt() + 1)
        val y0 = max(0, (c.y - r).toInt()); val y1 = min(h - 1, (c.y + r).toInt() + 1)
        for (y in y0..y1) for (x in x0..x1) if (hypot(x - c.x, y - c.y) <= r) f(y * w + x)
    }

    // ------------------------------------------------------------------ Yeux et bouche

    private fun components(m: BooleanArray, w: Int, h: Int): List<Pair<IntArray, Int>> {
        val seen = BooleanArray(w * h)
        val out = ArrayList<Pair<IntArray, Int>>()
        val q = ArrayDeque<Int>()
        for (i in m.indices) {
            if (!m[i] || seen[i]) continue
            val bb = intArrayOf(w, h, -1, -1); var c = 0
            seen[i] = true; q.add(i)
            while (q.isNotEmpty()) {
                val j = q.poll(); c++
                val x = j % w; val y = j / w
                if (x < bb[0]) bb[0] = x; if (x > bb[2]) bb[2] = x; if (y < bb[1]) bb[1] = y; if (y > bb[3]) bb[3] = y
                if (x > 0 && m[j - 1] && !seen[j - 1]) { seen[j - 1] = true; q.add(j - 1) }
                if (x < w - 1 && m[j + 1] && !seen[j + 1]) { seen[j + 1] = true; q.add(j + 1) }
                if (y > 0 && m[j - w] && !seen[j - w]) { seen[j - w] = true; q.add(j - w) }
                if (y < h - 1 && m[j + w] && !seen[j + w]) { seen[j + w] = true; q.add(j + w) }
            }
            out += bb to c
        }
        return out
    }

    private fun findEyes(
        a: AutoTrace.Analysis, head: BooleanArray, w: Int, h: Int, top: Int, hh: Int, area: Int, cx: Float, skin: Int, skinLum: Int,
    ): List<IntArray> {
        fun lumOf(l: Int): Int { val c = a.palette[l]; return (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000 }
        fun inZone(bb: IntArray) = ((bb[1] + bb[3]) / 2f - top) / hh in 0.25f..0.85f
        fun enclosed(bb: IntArray): Boolean {
            // Œil = tache entourée de tête (pas sur le bord du visage)
            for (x in bb[0]..bb[2]) { if (!headAt(head, w, h, x, bb[1] - 2) || !headAt(head, w, h, x, bb[3] + 2)) return false }
            for (y in bb[1]..bb[3]) { if (!headAt(head, w, h, bb[0] - 2, y) || !headAt(head, w, h, bb[2] + 2, y)) return false }
            return true
        }
        // 1) Blancs des yeux : couleur claire différente de la peau
        val light = BooleanArray(w * h) { i -> head[i] && a.labels[i] >= 0 && a.labels[i] != skin && lumOf(a.labels[i]) >= max(skinLum + 15, 165) }
        var cands = components(light, w, h).filter { (bb, c) -> c >= area * 0.0012f && c <= area * 0.07f && inZone(bb) && enclosed(bb) }
        if (cands.isEmpty()) {
            // 2) Yeux « points » : petites taches sombres, par paire
            val dark = BooleanArray(w * h) { i -> head[i] && a.labels[i] >= 0 && a.labels[i] != skin && lumOf(a.labels[i]) < min(skinLum - 60, 110) }
            cands = components(dark, w, h).filter { (bb, c) ->
                c >= area * 0.0006f && c <= area * 0.03f && inZone(bb) && enclosed(bb) &&
                    (bb[2] - bb[0] + 1) <= 2.5f * (bb[3] - bb[1] + 1) && (bb[3] - bb[1] + 1) <= 2.5f * (bb[2] - bb[0] + 1)
            }
        }
        val sorted = cands.sortedByDescending { it.second }.take(4)
        if (sorted.isEmpty()) return emptyList()
        // Meilleure paire : même hauteur, de part et d'autre (ou presque) du centre
        var best: List<IntArray> = listOf(sorted[0].first)
        var bestScore = -1f
        for (i in sorted.indices) for (j in i + 1 until sorted.size) {
            val p = sorted[i].first; val q = sorted[j].first
            val dy = abs((p[1] + p[3]) - (q[1] + q[3])) / 2f
            if (dy > hh * 0.1f) continue
            val score = (sorted[i].second + sorted[j].second).toFloat() - dy * 4
            if (score > bestScore) { bestScore = score; best = listOf(p, q) }
        }
        return best.map { bb ->
            // Élargir un peu (paupières, cils, pupille)
            val ew = bb[2] - bb[0] + 1; val eh = bb[3] - bb[1] + 1
            val m = max(2, (max(ew, eh) * 0.22f).toInt())
            intArrayOf(max(0, bb[0] - m), max(0, bb[1] - m), min(w - 1, bb[2] + m), min(h - 1, bb[3] + m))
        }.sortedBy { it[0] }
    }

    private fun headAt(head: BooleanArray, w: Int, h: Int, x: Int, y: Int) = x in 0 until w && y in 0 until h && head[y * w + x]

    private fun findMouth(
        a: AutoTrace.Analysis, head: BooleanArray, w: Int, h: Int, top: Int, hh: Int, area: Int, cx: Float, headW: Float,
        skin: Int, skinLum: Int, eyes: List<IntArray>,
    ): Pair<IntArray?, IntArray> {
        val eyeBottom = eyes.maxOfOrNull { it[3] } ?: (top + (0.55f * hh).toInt())
        val y0 = max(eyeBottom + 2, top + (0.55f * hh).toInt())
        val y1 = top + (0.97f * hh).toInt()
        val xl = cx - headW * 0.3f; val xr = cx + headW * 0.3f
        fun rgb(l: Int) = a.palette[l]
        val m = BooleanArray(w * h) { i ->
            val x = i % w; val y = i / w
            if (!head[i] || y < y0 || y > y1 || x < xl || x > xr) false else {
                val l = a.labels[i]
                if (l < 0 || l == skin) false else {
                    val c = rgb(l); val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
                    val lum = (r * 299 + g * 587 + b * 114) / 1000
                    lum < skinLum - 45 || (r > g + 45 && r > b + 30)
                }
            }
        }
        val cands = components(m, w, h).filter { (bb, c) ->
            c >= area * 0.0005f && c <= area * 0.08f && (bb[2] - bb[0] + 1) >= (bb[3] - bb[1] + 1) * 0.8f
        }
        val g = intArrayOf((cx - headW * 0.12f).toInt(), top + (0.74f * hh).toInt(), (cx + headW * 0.12f).toInt(), top + (0.80f * hh).toInt())
        val best = cands.minByOrNull { (bb, c) -> abs((bb[0] + bb[2]) / 2f - cx) * 3 - c * 0.02f } ?: return null to g
        return best.first to g
    }

    private fun eyesLayer(
        a: AutoTrace.Analysis, pr: AutoTrace.Preset, s: Float, dst: RectF, body: Body, ink: BooleanArray,
        polys: List<Pair<FloatArray, Boolean>>, st: AutoTrace.Settings, head: Layer,
    ): Layer? {
        if (body.eyes.isEmpty()) return null
        val w = a.w; val h = a.h
        val m = BooleanArray(w * h)
        for (bb in body.eyes) {
            val c = P((bb[0] + bb[2]) / 2f, (bb[1] + bb[3]) / 2f)
            val rx = (bb[2] - bb[0] + 1) / 2f; val ry = (bb[3] - bb[1] + 1) / 2f
            for (y in bb[1]..bb[3]) for (x in bb[0]..bb[2]) {
                val dx = (x - c.x) / rx; val dy = (y - c.y) / ry
                if (dx * dx + dy * dy <= 1.05f && body.owner[y * w + x] == HEAD) m[y * w + x] = true
            }
        }
        val open = partStrokes(a, pr, s, dst, m, ink, polys, st)
        if (open.isEmpty()) return null
        fun X(x: Float) = (x + 0.5f) / s + dst.left
        fun Y(y: Float) = (y + 0.5f) / s + dst.top
        val closed = ArrayList<Stroke>()
        for (bb in body.eyes) {
            val cx = X((bb[0] + bb[2]) / 2f); val cy = Y((bb[1] + bb[3]) / 2f)
            val rx = (bb[2] - bb[0] + 1) / 2f / s * 1.12f; val ry = (bb[3] - bb[1] + 1) / 2f / s * 1.12f
            closed += Stroke(ShapeKind.REGION, ellipsePts(cx, cy, rx, ry), null, 0, 0f, body.skin)
            val ly = cy + ry * 0.15f
            closed += Stroke(
                ShapeKind.FREEHAND,
                floatArrayOf(cx - rx * 0.8f, ly - ry * 0.05f, cx - rx * 0.4f, ly + ry * 0.22f, cx, ly + ry * 0.3f, cx + rx * 0.4f, ly + ry * 0.22f, cx + rx * 0.8f, ly - ry * 0.05f),
                null, st.lineColor, max(st.lineWidth, rx * 0.16f),
            )
        }
        val l = Layer("Yeux")
        l.parentId = head.id
        val b = body.eyes
        l.pivotX = X(b.map { (it[0] + it[2]) / 2f }.average().toFloat()); l.pivotY = Y(b.map { (it[1] + it[3]) / 2f }.average().toFloat())
        val o = Drawing("ouverts", open.toMutableList())
        l.drawings[0] = o
        l.reserve = mutableListOf(Drawing("fermés", closed))
        return l
    }

    private fun mouthLayer(a: AutoTrace.Analysis, s: Float, dst: RectF, body: Body, opt: Options, head: Layer): Layer {
        val bb = body.mouth ?: body.mouthGuess
        fun X(x: Float) = (x + 0.5f) / s + dst.left
        fun Y(y: Float) = (y + 0.5f) / s + dst.top
        val cx = X((bb[0] + bb[2]) / 2f); val cy = Y((bb[1] + bb[3]) / 2f)
        val mw = max((bb[2] - bb[0] + 1) / s, 6f)
        val size = mw / 0.8f
        val patch = Stroke(ShapeKind.REGION, ellipsePts(cx, cy, mw * 0.68f, max((bb[3] - bb[1] + 1) / s * 0.9f, size * 0.3f)), null, 0, 0f, body.skin)
        val shapes = Puppet.mouths(cx, cy, size, opt.lineColor, max(2f, opt.lineWidth))
        val l = Layer("Bouche")
        l.parentId = head.id
        l.pivotX = cx; l.pivotY = cy
        // Repos « X » : la bouche de l'image (vide = celle dessinée sur la tête) ; les autres masquent l'originale
        val rest = Drawing("X")
        val talk = shapes.filter { it.name != "X" }.map { d -> Drawing(d.name, (listOf(patch) + d.strokes).toMutableList()) }
        l.drawings[0] = rest
        l.reserve = (talk + Drawing("X·dessinée", (listOf(patch) + shapes.last().strokes).toMutableList())).toMutableList()
        return l
    }

    private fun ellipsePts(cx: Float, cy: Float, rx: Float, ry: Float): FloatArray {
        val n = 32
        return FloatArray(2 * n) { k -> val t = Math.PI * 2 * (k / 2) / n; if (k % 2 == 0) cx + rx * cos(t).toFloat() else cy + ry * sin(t).toFloat() }
    }
}
