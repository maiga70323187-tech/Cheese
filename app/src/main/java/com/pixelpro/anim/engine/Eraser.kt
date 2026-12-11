package com.pixelpro.anim.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Gomme « précise » : n'efface que ce qui est sous la gomme, comme sur du papier.
 *  - traits : découpés en morceaux (la pression est conservée) ;
 *  - zones peintes et formes remplies : trouées le long du passage de la gomme.
 */
object Eraser {

    /** Sépare le remplissage d'une forme fermée en zone peinte (REGION) + contour sans remplissage. */
    fun splitFill(s: Stroke): List<Stroke> {
        if (s.fillColor == null || !s.isClosable || s.kind == ShapeKind.REGION || s.kind == ShapeKind.TEXT) return listOf(s)
        val poly = when (s.kind) {
            ShapeKind.RECT, ShapeKind.ELLIPSE -> s.outline().copyOf()
            else -> s.points.copyOf()
        }
        val region = Stroke(ShapeKind.REGION, poly, null, 0, 0f, s.fillColor, fillType = s.fillType, fillColor2 = s.fillColor2, art = s.art)
        return listOf(region, s.withFill(null))
    }

    /** Points + pressions rééchantillonnés tous les `step`. */
    private fun densify(p: FloatArray, pr: FloatArray?, step: Float): Pair<FloatArray, FloatArray?> {
        val n = p.size / 2
        if (n < 2) return p to pr
        val pts = ArrayList<Float>(p.size * 2)
        val prs = if (pr != null) ArrayList<Float>(n * 2) else null
        pts.add(p[0]); pts.add(p[1]); prs?.add(pr!![0])
        for (i in 1 until n) {
            val x0 = p[2 * i - 2]; val y0 = p[2 * i - 1]; val x1 = p[2 * i]; val y1 = p[2 * i + 1]
            val k = max(1, min(400, ceil(hypot(x1 - x0, y1 - y0) / step).toInt()))
            for (j in 1..k) {
                val t = j / k.toFloat()
                pts.add(x0 + (x1 - x0) * t); pts.add(y0 + (y1 - y0) * t)
                prs?.add(pr!![i - 1] + (pr[i] - pr[i - 1]) * t)
            }
        }
        return pts.toFloatArray() to prs?.toFloatArray()
    }

    /**
     * Efface la partie d'un trait sous la gomme (cercle cx, cy, r).
     * @return null si le trait n'est pas touché, sinon les éléments de remplacement (éventuellement aucun).
     */
    fun eraseLine(s: Stroke, cx: Float, cy: Float, r: Float): List<Stroke>? {
        if (!s.hasLine || s.kind == ShapeKind.TEXT) return null
        val lim = r + s.width / 2f
        if (!s.withFill(null).hitTest(cx, cy, r)) return null
        val geom = when (s.kind) {
            ShapeKind.RECT, ShapeKind.ELLIPSE -> s.outline()
            else -> s.points
        }
        val pr = s.pressures?.takeIf { s.kind == ShapeKind.FREEHAND && it.size == s.pointCount }
        val (pts, prs) = densify(geom, pr, max(0.5f, r / 3f))
        val n = pts.size / 2
        val keep = BooleanArray(n) { hypot(pts[2 * it] - cx, pts[2 * it + 1] - cy) > lim }
        if (keep.all { it }) return null
        val out = ArrayList<Stroke>()
        if (s.fillColor != null && s.isClosable) out.add(splitFill(s)[0])
        val kind = if (s.kind == ShapeKind.FREEHAND) ShapeKind.FREEHAND else ShapeKind.POLYLINE
        var i = 0
        while (i < n) {
            if (!keep[i]) { i++; continue }
            val a = i
            while (i < n && keep[i]) i++
            // Crayon pixel : un pixel isolé reste un pixel
            if (i - a >= 2 || (s.style == com.pixelpro.anim.model.BrushStyle.PIXEL && i - a >= 1)) {
                out.add(s.copy(
                    kind = kind,
                    points = pts.copyOfRange(2 * a, 2 * i),
                    pressures = prs?.copyOfRange(a, i),
                    fillColor = null,
                ))
            }
        }
        return out
    }

    /**
     * Troue une zone peinte le long de la trace de la gomme (points locaux, rayon r).
     * @return null si la zone n'est pas touchée, sinon la zone restante (liste vide si tout est effacé).
     */
    fun eraseRegion(s: Stroke, trail: FloatArray, r: Float, maxRes: Int = 700): List<Stroke>? {
        if (s.kind != ShapeKind.REGION || trail.size < 2) return null
        val b = RectF(s.bounds())
        val tb = RectF(trail[0], trail[1], trail[0], trail[1])
        var i = 0
        while (i + 1 < trail.size) { tb.union(trail[i], trail[i + 1]); i += 2 }
        tb.inset(-r, -r)
        if (!RectF.intersects(b, tb)) return null
        b.inset(-2f, -2f)
        val k = min(4f, maxRes / max(b.width(), b.height()).coerceAtLeast(1f))
        val w = max(2, ceil(b.width() * k).toInt()); val h = max(2, ceil(b.height() * k).toInt())
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(k, k)
        c.translate(-b.left, -b.top)
        c.drawPath(s.fillPath(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL })
        val before = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }.count { (it ushr 24) > 127 }
        val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            style = Paint.Style.STROKE; strokeWidth = 2 * r; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val path = Path().apply {
            moveTo(trail[0], trail[1])
            if (trail.size == 2) lineTo(trail[0] + 0.01f, trail[1])
            var j = 2
            while (j + 1 < trail.size) { lineTo(trail[j], trail[j + 1]); j += 2 }
        }
        c.drawPath(path, clear)
        val px = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        bmp.recycle()
        val mask = BooleanArray(w * h) { (px[it] ushr 24) > 127 }
        if (mask.count { it } == before) return null
        val loops = RegionFill.trace(mask, w, h)
        val out = ArrayList<Float>()
        for (loop in loops) {
            val simp = RegionFill.simplify(loop, 0.6f)
            if (simp.size < 6) continue
            if (out.isNotEmpty()) { out.add(Float.NaN); out.add(Float.NaN) }
            var j = 0
            while (j + 1 < simp.size) { out.add((simp[j] + 0.5f) / k + b.left); out.add((simp[j + 1] + 0.5f) / k + b.top); j += 2 }
        }
        return if (out.isEmpty()) emptyList() else listOf(s.copy(points = out.toFloatArray()))
    }
}
