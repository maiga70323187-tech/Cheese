package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.Color
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Grains du pinceau texturé : masques 64 × 64 (noir, alpha = encre) posés comme empreintes.
 * Les grains fournis (« @craie »…) sont calculés à la demande ; les grains importés sont
 * enregistrés dans le projet et inscrits ici au chargement (identifiants uniques).
 */
object Grains {
    const val SIZE = 64

    /** Grains fournis : identifiant → libellé. */
    val BUILTIN = linkedMapOf(
        "@craie" to "Craie",
        "@eponge" to "Éponge",
        "@fusain" to "Fusain",
        "@poils" to "Poils de pinceau",
    )

    private val cache = ConcurrentHashMap<String, Bitmap>()

    fun register(id: String, mask: Bitmap) { cache[id] = mask }

    fun get(id: String?): Bitmap? {
        if (id == null) return null
        cache[id]?.let { return it }
        if (id !in BUILTIN) return null
        return build(id).also { cache[id] = it }
    }

    fun label(id: String?): String = when {
        id == null -> "Ronde"
        id in BUILTIN -> BUILTIN.getValue(id)
        else -> "Grain importé"
    }

    fun newId(): String = "g" + java.lang.Long.toString(System.currentTimeMillis(), 36) + Random().nextInt(1000)

    /**
     * Transforme une image quelconque en masque de grain : recadrage carré au centre, 64 × 64,
     * encre = sombre (ou opaque si l'image a de la transparence), fond sombre inversé,
     * puis étirement du contraste.
     */
    fun normalize(src: Bitmap): Bitmap {
        val side = min(src.width, src.height).coerceAtLeast(1)
        val crop = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val sm = Bitmap.createScaledBitmap(crop, SIZE, SIZE, true)
        val px = IntArray(SIZE * SIZE)
        sm.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
        val transparent = px.any { Color.alpha(it) < 250 }
        val ink = FloatArray(px.size) { i ->
            val c = px[i]
            val a = Color.alpha(c) / 255f
            val lum = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
            if (transparent) a * (1f - lum * 0.5f) else 1f - lum
        }
        if (!transparent) {
            // Bord majoritairement sombre : c'est un grain clair sur fond noir, on inverse
            var border = 0f; var n = 0
            for (k in 0 until SIZE) { border += ink[k] + ink[(SIZE - 1) * SIZE + k] + ink[k * SIZE] + ink[k * SIZE + SIZE - 1]; n += 4 }
            if (border / n > 0.6f) for (i in ink.indices) ink[i] = 1f - ink[i]
        }
        val lo = ink.minOrNull() ?: 0f
        val hi = ink.maxOrNull() ?: 1f
        val span = max(0.05f, hi - lo)
        for (i in px.indices) {
            val v = ((ink[i] - lo) / span).coerceIn(0f, 1f)
            px[i] = ((v * 255f + 0.5f).toInt() shl 24)
        }
        return Bitmap.createBitmap(px, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }

    /** Bruit de valeur lissé (0..1), répétable. */
    private fun noise(seed: Long, cells: Int): (Float, Float) -> Float {
        val r = Random(seed)
        val g = FloatArray((cells + 1) * (cells + 1)) { r.nextFloat() }
        return { x, y ->
            val fx = x * cells; val fy = y * cells
            val ix = min(cells - 1, fx.toInt()); val iy = min(cells - 1, fy.toInt())
            val tx = fx - ix; val ty = fy - iy
            val sx = tx * tx * (3 - 2 * tx); val sy = ty * ty * (3 - 2 * ty)
            fun v(a: Int, b: Int) = g[b * (cells + 1) + a]
            val top = v(ix, iy) + (v(ix + 1, iy) - v(ix, iy)) * sx
            val bot = v(ix, iy + 1) + (v(ix + 1, iy + 1) - v(ix, iy + 1)) * sx
            top + (bot - top) * sy
        }
    }

    private fun build(id: String): Bitmap {
        val px = IntArray(SIZE * SIZE)
        val n1 = noise(id.hashCode().toLong(), 8)
        val n2 = noise(id.hashCode() * 31L + 7, 21)
        val n3 = noise(5, 40)
        val rnd = Random(id.hashCode().toLong())
        val dots = Array(24) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 0.03f + rnd.nextFloat() * 0.07f) }
        val hairs = FloatArray(9) { rnd.nextFloat() * 0.5f + 0.5f }
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            val u = (x + 0.5f) / SIZE; val v = (y + 0.5f) / SIZE
            val d = hypot(u - 0.5f, v - 0.5f) * 2f
            val disc = ((1f - d) * 4f).coerceIn(0f, 1f)
            val a = when (id) {
                "@craie" -> disc * ((n2(u, v) * 0.7f + n1(u, v) * 0.5f - 0.35f) * 2.2f).coerceIn(0f, 1f)
                "@eponge" -> {
                    var hole = 1f
                    for (p in dots) { val dd = hypot(u - p[0], v - p[1]); if (dd < p[2]) hole = min(hole, dd / p[2]) }
                    disc * hole * (0.55f + 0.45f * n2(u, v))
                }
                "@fusain" -> {
                    val e = hypot((u - 0.5f) * 1.1f, (v - 0.5f) * 3.2f) * 2f
                    val streak = n3(u * 0.15f + 0.4f, v)
                    ((1f - e) * 3f).coerceIn(0f, 1f) * ((streak * 1.6f - 0.3f)).coerceIn(0f, 1f)
                }
                else -> { // poils : traits parallèles d'intensité inégale
                    val lane = (u * hairs.size).toInt().coerceIn(0, hairs.size - 1)
                    val inLane = abs((u * hairs.size) % 1f - 0.5f) * 2f
                    val edge = ((1f - abs(v - 0.5f) * 2f) * 5f).coerceIn(0f, 1f)
                    ((1f - inLane) * 2.5f).coerceIn(0f, 1f) * hairs[lane] * edge * ((1f - abs(u - 0.5f) * 2f) * 4f).coerceIn(0f, 1f)
                }
            }
            px[y * SIZE + x] = ((a.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 24)
        }
        return Bitmap.createBitmap(px, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }
}
