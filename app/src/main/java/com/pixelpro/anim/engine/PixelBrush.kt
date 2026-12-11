package com.pixelpro.anim.engine

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** Outils du crayon pixel : calage sur la grille et tracé cellule par cellule. */
object PixelBrush {
    /** Largeur du carré en pixels entiers (au moins 1). */
    fun size(width: Float): Int = max(1, width.roundToInt())

    /** Centre du pixel qui contient la coordonnée. */
    fun snap(v: Float): Float = floor(v) + 0.5f

    /** Parcourt les pixels traversés par la polyligne (Bresenham), sans répéter un pixel aux jointures. */
    inline fun cells(points: FloatArray, fn: (Int, Int) -> Unit) {
        val n = points.size / 2
        if (n == 0) return
        var px = floor(points[0]).toInt(); var py = floor(points[1]).toInt()
        fn(px, py)
        for (i in 1 until n) {
            val tx = floor(points[2 * i]).toInt(); val ty = floor(points[2 * i + 1]).toInt()
            val dx = abs(tx - px); val dy = -abs(ty - py)
            val sx = if (px < tx) 1 else -1; val sy = if (py < ty) 1 else -1
            var err = dx + dy
            var x = px; var y = py
            while (x != tx || y != ty) {
                val e2 = 2 * err
                if (e2 >= dy) { err += dy; x += sx }
                if (e2 <= dx) { err += dx; y += sy }
                fn(x, y)
            }
            px = tx; py = ty
        }
    }
}
