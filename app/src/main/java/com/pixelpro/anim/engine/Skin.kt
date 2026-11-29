package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.pixelpro.anim.model.Bone
import com.pixelpro.anim.model.Layer
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Habillage (skinning) d'une image par un squelette : maillage de sommets, chacun lié à 4 os au plus.
 * Les poids utilisent la distance GÉODÉSIQUE dans la silhouette : un bras proche du torse ne l'entraîne pas.
 */
class BitmapSkin(bmp: Bitmap, rect: RectF, bones: List<Bone>) {
    val mw: Int
    val mh: Int
    private val rest: FloatArray
    private val idx: IntArray
    private val wts: FloatArray

    init {
        val aspect = rect.height() / rect.width().coerceAtLeast(1f)
        mw = 36
        mh = (mw * aspect).roundToInt().coerceIn(8, 110)
        val nv = (mw + 1) * (mh + 1)
        rest = FloatArray(nv * 2)
        for (j in 0..mh) for (i in 0..mw) {
            val v = j * (mw + 1) + i
            rest[2 * v] = rect.left + rect.width() * i / mw
            rest[2 * v + 1] = rect.top + rect.height() * j / mh
        }
        // Grille de poids
        val k = min(1f, 150f / max(bmp.width, bmp.height))
        val gw = max(8, (bmp.width * k).roundToInt()); val gh = max(8, (bmp.height * k).roundToInt())
        val sm = Bitmap.createScaledBitmap(bmp, gw, gh, true)
        val px = IntArray(gw * gh); sm.getPixels(px, 0, gw, 0, 0, gw, gh)
        val mask = BooleanArray(gw * gh) { Color.alpha(px[it]) > 60 }
        // Cellule intérieure la plus proche (pour les sommets hors silhouette)
        val near = IntArray(gw * gh) { if (mask[it]) it else -1 }
        val q = ArrayDeque<Int>()
        for (i in near.indices) if (near[i] >= 0) q.addLast(i)
        while (q.isNotEmpty()) {
            val i = q.removeFirst(); val x = i % gw; val y = i / gw
            for ((dx, dy) in listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until gw && yy in 0 until gh && near[yy * gw + xx] < 0) { near[yy * gw + xx] = near[i]; q.addLast(yy * gw + xx) }
            }
        }
        fun cellOf(x: Float, y: Float): Int {
            val gx = ((x - rect.left) / rect.width() * gw).toInt().coerceIn(0, gw - 1)
            val gy = ((y - rect.top) / rect.height() * gh).toInt().coerceIn(0, gh - 1)
            return gy * gw + gx
        }
        val vCell = IntArray(nv) { v -> cellOf(rest[2 * v], rest[2 * v + 1]).let { c -> if (near[c] >= 0) near[c] else c } }
        // Épaisseur locale du membre (distance au bord) : chaque os « possède » la chair autour de lui
        val dtf = FloatArray(gw * gh) { if (mask[it]) 1e9f else 0f }
        for (y in 0 until gh) for (x in 0 until gw) {
            val i = y * gw + x; if (dtf[i] == 0f) continue
            var v = dtf[i]
            if (x > 0) v = min(v, dtf[i - 1] + 1f); if (y > 0) v = min(v, dtf[i - gw] + 1f)
            if (x > 0 && y > 0) v = min(v, dtf[i - gw - 1] + 1.414f); if (x < gw - 1 && y > 0) v = min(v, dtf[i - gw + 1] + 1.414f)
            if (x == 0 || y == 0 || x == gw - 1 || y == gh - 1) v = min(v, 1f)
            dtf[i] = v
        }
        for (y in gh - 1 downTo 0) for (x in gw - 1 downTo 0) {
            val i = y * gw + x; if (dtf[i] == 0f) continue
            var v = dtf[i]
            if (x < gw - 1) v = min(v, dtf[i + 1] + 1f); if (y < gh - 1) v = min(v, dtf[i + gw] + 1f)
            if (x < gw - 1 && y < gh - 1) v = min(v, dtf[i + gw + 1] + 1.414f); if (x > 0 && y < gh - 1) v = min(v, dtf[i + gw - 1] + 1.414f)
            dtf[i] = v
        }
        idx = IntArray(nv * 4) { -1 }
        wts = FloatArray(nv * 4)
        val dist = IntArray(gw * gh)
        val bq = IntArray(gw * gh)
        for (b in bones.indices) {
            val bone = bones[b]
            java.util.Arrays.fill(dist, -1)
            var head = 0; var tail = 0
            val steps = max(2, (bone.length / rect.width() * gw * 2).roundToInt())
            val samples = ArrayList<Int>()
            for (s in 0..steps) {
                val t = s / steps.toFloat()
                var c = cellOf(bone.x + (bone.tipX - bone.x) * t, bone.y + (bone.tipY - bone.y) * t)
                if (!mask[c]) c = near[c].takeIf { it >= 0 } ?: continue
                samples.add(c)
            }
            // Rayon du membre le long de l'os (médiane de la distance au bord), sans déborder sur les os voisins
            val radii = samples.map { dtf[it] }.sorted()
            val r = if (radii.isEmpty()) 0 else (radii[radii.size / 2] * 0.8f).toInt().coerceIn(0, 40)
            for (c in samples) {
                val sx = c % gw; val sy = c / gw
                for (dy in -r..r) for (dx in -r..r) {
                    if (dx * dx + dy * dy > r * r) continue
                    val xx = sx + dx; val yy = sy + dy
                    if (xx !in 0 until gw || yy !in 0 until gh) continue
                    val j = yy * gw + xx
                    if (mask[j] && dist[j] < 0) { dist[j] = 0; bq[tail++] = j }
                }
            }
            while (head < tail) {
                val i = bq[head++]; val x = i % gw; val y = i / gw
                for (dy in -1..1) for (dx in -1..1) {
                    val xx = x + dx; val yy = y + dy
                    if (xx !in 0 until gw || yy !in 0 until gh) continue
                    val j = yy * gw + xx
                    if (mask[j] && dist[j] < 0) { dist[j] = dist[i] + 1; bq[tail++] = j }
                }
            }
            for (v in 0 until nv) {
                val d = dist[vCell[v]]
                val dd = if (d < 0) 1e4f else d.toFloat()
                val w = 1f / ((dd + 1f) * (dd + 1f) * (dd + 1f) * (dd + 1f))
                // Garder les 4 os les plus influents
                var minK = 0
                for (kk in 1 until 4) if (wts[v * 4 + kk] < wts[v * 4 + minK]) minK = kk
                if (w > wts[v * 4 + minK]) { wts[v * 4 + minK] = w; idx[v * 4 + minK] = b }
            }
        }
        for (v in 0 until nv) {
            var sum = 0f
            for (kk in 0 until 4) sum += wts[v * 4 + kk]
            if (sum <= 0f) { idx[v * 4] = 0; wts[v * 4] = 1f; continue }
            for (kk in 0 until 4) wts[v * 4 + kk] /= sum
        }
    }

    /** Sommets déformés pour la pose donnée (pour Canvas.drawBitmapMesh). */
    fun deform(def: BoneDeformer): FloatArray {
        val out = FloatArray(rest.size)
        val tmp = FloatArray(2)
        for (v in 0 until rest.size / 2) {
            var x = 0f; var y = 0f
            for (kk in 0 until 4) {
                val b = idx[v * 4 + kk]
                val w = wts[v * 4 + kk]
                if (b < 0 || w == 0f) continue
                tmp[0] = rest[2 * v]; tmp[1] = rest[2 * v + 1]
                def.matrices[b].mapPoints(tmp)
                x += tmp[0] * w; y += tmp[1] * w
            }
            out[2 * v] = x; out[2 * v + 1] = y
        }
        return out
    }

    /** Os dominant d'un point de l'image (vérification / tests). */
    fun dominantBone(x: Float, y: Float): Int {
        var best = 0; var bd = Float.MAX_VALUE
        for (v in 0 until rest.size / 2) {
            val d = hypot(rest[2 * v] - x, rest[2 * v + 1] - y)
            if (d < bd) { bd = d; best = v }
        }
        var bi = idx[best * 4]; var bw = wts[best * 4]
        for (kk in 1 until 4) if (wts[best * 4 + kk] > bw) { bw = wts[best * 4 + kk]; bi = idx[best * 4 + kk] }
        return bi
    }
}

/** Cache des habillages (recalculés si l'image, le cadre ou les os changent). */
object SkinCache {
    private val map = LinkedHashMap<String, BitmapSkin>()

    @Synchronized
    fun get(layer: Layer, bmp: Bitmap, rect: RectF): BitmapSkin {
        val key = "${layer.id}|${System.identityHashCode(bmp)}|${layer.bones.hashCode()}|$rect"
        map[key]?.let { return it }
        val s = BitmapSkin(bmp, rect, layer.bones)
        map[key] = s
        while (map.size > 4) map.remove(map.keys.first())
        return s
    }
}
