package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Personnage synthétique (de face, bras légèrement écartés, jambes écartées) pour les tests du rig automatique. */
object TestCharacters {
    const val SKIN = 0xFFF0C39A.toInt()
    const val SHIRT = 0xFF2F8F5B.toInt()
    const val PANTS = 0xFF2B3A67.toInt()
    const val SHOE = 0xFF5A3A22.toInt()
    const val HAIR = 0xFF3A2414.toInt()
    const val INK = 0xFF151515.toInt()

    fun front(w: Int = 600, h: Int = 900): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.WHITE)
        val u = h / 100f
        val cx = w / 2f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.6f * u; color = INK; strokeJoin = Paint.Join.ROUND }
        fun shape(p: Path, col: Int) { fill.color = col; c.drawPath(p, fill); c.drawPath(p, line) }
        fun limb(x0: Float, y0: Float, x1: Float, y1: Float, r: Float, col: Int) {
            val p = Path(); val dx = x1 - x0; val dy = y1 - y0; val l = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
            val nx = -dy / l * r; val ny = dx / l * r
            p.moveTo(x0 + nx, y0 + ny); p.lineTo(x1 + nx, y1 + ny); p.lineTo(x1 - nx, y1 - ny); p.lineTo(x0 - nx, y0 - ny); p.close()
            p.op(Path().apply { addCircle(x1, y1, r, Path.Direction.CW) }, Path.Op.UNION)
            p.op(Path().apply { addCircle(x0, y0, r, Path.Direction.CW) }, Path.Op.UNION)
            shape(p, col)
        }
        // Jambes (écartées)
        for (sd in listOf(-1, 1)) {
            limb(cx + sd * 6 * u, 56 * u, cx + sd * 10 * u, 90 * u, 4.2f * u, PANTS)
            shape(Path().apply { addOval(RectF(cx + sd * 10 * u - 5 * u + sd * 2 * u, 89 * u, cx + sd * 10 * u + 5 * u + sd * 2 * u, 95 * u), Path.Direction.CW) }, SHOE)
        }
        // Torse + bassin
        shape(Path().apply { addRoundRect(RectF(cx - 12 * u, 26 * u, cx + 12 * u, 58 * u), 4 * u, 4 * u, Path.Direction.CW) }, SHIRT)
        // Bras en A (écartés du corps)
        for (sd in listOf(-1, 1)) {
            limb(cx + sd * 13 * u, 29 * u, cx + sd * 21 * u, 44 * u, 3.4f * u, SHIRT)
            limb(cx + sd * 21 * u, 44 * u, cx + sd * 27 * u, 58 * u, 2.8f * u, SKIN)
            shape(Path().apply { addCircle(cx + sd * 28.5f * u, 61 * u, 3.4f * u, Path.Direction.CW) }, SKIN)
        }
        // Cou et tête
        shape(Path().apply { addRect(RectF(cx - 3.2f * u, 19 * u, cx + 3.2f * u, 27 * u), Path.Direction.CW) }, SKIN)
        shape(Path().apply { addOval(RectF(cx - 10 * u, 2 * u, cx + 10 * u, 21 * u), Path.Direction.CW) }, SKIN)
        shape(Path().apply { moveTo(cx - 10 * u, 10 * u); quadTo(cx, -4 * u, cx + 10 * u, 10 * u); quadTo(cx, 5 * u, cx - 10 * u, 10 * u); close() }, HAIR)
        for (sd in listOf(-1, 1)) {
            shape(Path().apply { addOval(RectF(cx + sd * 4.5f * u - 2.2f * u, 9.5f * u, cx + sd * 4.5f * u + 2.2f * u, 13.5f * u), Path.Direction.CW) }, Color.WHITE)
            fill.color = INK; c.drawCircle(cx + sd * 4.5f * u, 11.8f * u, 1f * u, fill)
        }
        shape(Path().apply { moveTo(cx - 3.5f * u, 16 * u); quadTo(cx, 18.5f * u, cx + 3.5f * u, 16 * u); quadTo(cx, 17 * u, cx - 3.5f * u, 16 * u); close() }, 0xFFB0302C.toInt())
        return b
    }
}
