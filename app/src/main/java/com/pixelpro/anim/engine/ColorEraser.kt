package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import kotlin.math.abs
import kotlin.math.max

/**
 * Gomme couleur : efface tous les pixels d'une couleur (avec une tolérance), dans toute l'image
 * ou seulement dans la zone touchée (pixels voisins de même couleur). Bords adoucis : les pixels
 * à peine plus éloignés de la couleur deviennent semi-transparents (pas de liseré).
 * Sur un dessin vectoriel : les aplats et les traits de cette couleur sont retirés.
 */
object ColorEraser {

    /** Marge d'adoucissement des bords, au-delà de la tolérance. */
    const val FEATHER = 24

    /** Écart entre deux couleurs : plus grande différence sur un canal (0 = identiques, 255 = opposées). */
    fun distance(a: Int, b: Int): Int = max(
        abs(Color.red(a) - Color.red(b)),
        max(abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b))),
    )

    class BitmapResult(val bitmap: Bitmap, val erased: Int, val color: Int)

    /** Couleur du pixel (x, y), ou null s'il est transparent ou hors de l'image. */
    fun colorAt(src: Bitmap, x: Int, y: Int): Int? {
        if (x !in 0 until src.width || y !in 0 until src.height) return null
        val c = src.getPixel(x, y)
        return if (Color.alpha(c) < 16) null else c or (0xFF shl 24)
    }

    /**
     * Nouvelle image sans la couleur `target` (l'image source n'est pas modifiée : l'annulation la garde).
     * @param seedX, seedY point touché, pour le mode « zone touchée » (`contiguous`).
     * @return null si aucun pixel n'a été effacé.
     */
    fun eraseBitmap(src: Bitmap, target: Int, tolerance: Int, contiguous: Boolean, seedX: Int = -1, seedY: Int = -1): BitmapResult? {
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val tol = tolerance.coerceIn(0, 255)
        val soft = if (tol > 0) FEATHER else 0
        fun d(i: Int) = if (Color.alpha(px[i]) < 16) Int.MAX_VALUE else distance(px[i], target)
        var erased = 0
        fun hit(i: Int) {
            val v = d(i)
            if (v == Int.MAX_VALUE) return
            if (v <= tol) {
                px[i] = 0; erased++
            } else if (v <= tol + soft) {
                // Bord : transparence progressive
                val k = (v - tol).toFloat() / (soft + 1)
                val a = (Color.alpha(px[i]) * k).toInt().coerceIn(0, 255)
                px[i] = (px[i] and 0x00FFFFFF) or (a shl 24); erased++
            }
        }
        if (!contiguous) {
            for (i in px.indices) hit(i)
        } else {
            if (seedX !in 0 until w || seedY !in 0 until h) return null
            val seen = BooleanArray(w * h)
            val stack = IntArray(w * h)
            var sp = 0
            val s0 = seedY * w + seedX
            if (d(s0) > tol) return null
            stack[sp++] = s0; seen[s0] = true
            while (sp > 0) {
                val i = stack[--sp]
                val inside = d(i) <= tol
                hit(i)
                if (!inside) continue // bord adouci : on ne s'étend pas au-delà
                val x = i % w; val y = i / w
                if (x > 0 && !seen[i - 1]) { seen[i - 1] = true; if (d(i - 1) <= tol + soft) stack[sp++] = i - 1 }
                if (x < w - 1 && !seen[i + 1]) { seen[i + 1] = true; if (d(i + 1) <= tol + soft) stack[sp++] = i + 1 }
                if (y > 0 && !seen[i - w]) { seen[i - w] = true; if (d(i - w) <= tol + soft) stack[sp++] = i - w }
                if (y < h - 1 && !seen[i + w]) { seen[i + w] = true; if (d(i + w) <= tol + soft) stack[sp++] = i + w }
            }
        }
        if (erased == 0) return null
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setHasAlpha(true)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return BitmapResult(out, erased, target)
    }

    // ------------------------------------------------------------------ Dessin vectoriel

    /** Couleur visible sous le point (aplat ou trait le plus en avant), ou null. */
    fun colorAt(strokes: List<Stroke>, x: Float, y: Float, r: Float): Int? {
        for (s in strokes.asReversed()) {
            if (s.kind == ShapeKind.TEXT) { if (s.hitTest(x, y, r)) return s.color; continue }
            if (s.hasLine && !s.invisible && s.withFill(null).hitTest(x, y, r)) return s.color
            val f = s.fillColor
            if (f != null && s.containsPoint(x, y)) return f
        }
        return null
    }

    class VectorResult(val strokes: List<Stroke>, val changed: Int)

    /**
     * Retire la couleur `target` : aplat retiré (le trait reste), trait rendu invisible (l'aplat reste,
     * la zone reste fermée), élément supprimé s'il ne reste rien. `only` limite à un élément (zone touchée).
     */
    fun eraseVector(strokes: List<Stroke>, target: Int, tolerance: Int, only: Stroke? = null): VectorResult {
        val out = ArrayList<Stroke>(strokes.size)
        var changed = 0
        for (s in strokes) {
            if (only != null && s !== only) { out += s; continue }
            val fill = s.fillColor?.let { distance(it, target) <= tolerance && Color.alpha(it) > 0 } == true
            val line = (s.hasLine || s.kind == ShapeKind.TEXT) && !s.invisible && distance(s.color, target) <= tolerance
            if (!fill && !line) { out += s; continue }
            changed++
            val keepLine = s.hasLine && !s.invisible && !line
            val keepFill = s.fillColor != null && !fill
            when {
                !keepLine && !keepFill -> {}                                   // plus rien de visible : supprimé
                keepLine && !keepFill -> out += s.withFill(null)
                else -> out += if (s.hasLine) s.copy(invisible = true) else s // aplat seul (zone) conservé
            }
        }
        return VectorResult(out, changed)
    }

    /** Élément vectoriel visible sous le point (pour le mode « zone touchée »). */
    fun strokeAt(strokes: List<Stroke>, x: Float, y: Float, r: Float): Stroke? {
        for (s in strokes.asReversed()) {
            if (s.hasLine && !s.invisible && s.withFill(null).hitTest(x, y, r)) return s
            if (s.fillColor != null && s.containsPoint(x, y)) return s
            if (s.kind == ShapeKind.TEXT && s.hitTest(x, y, r)) return s
        }
        return null
    }
}
