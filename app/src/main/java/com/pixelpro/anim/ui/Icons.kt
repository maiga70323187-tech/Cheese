package com.pixelpro.anim.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Jeu d'icônes au trait propre à PixelPro Anim (dessinées pour l'application, grille 24 × 24).
 * Chaque icône est un tracé de type SVG simplifié (commandes M L H V C Q Z, absolues ou relatives)
 * et des cercles « O cx cy r ». Rendu net à toutes les tailles, teinte libre.
 */
object Icons {

    private val DATA = mapOf(
        "back" to "M15 5 L8 12 L15 19",
        "undo" to "M9 7 L4 11 L9 15 M4 11 H15 C18 11 20 13 20 16 C20 18 19 19 18 19",
        "redo" to "M15 7 L20 11 L15 15 M20 11 H9 C6 11 4 13 4 16 C4 18 5 19 6 19",
        "more" to "O12 5 1.4 O12 12 1.4 O12 19 1.4",
        "brush" to "M19 4 L11 12 M14 9 L18 5 M11 12 C8 11 5 13 5 16 C5 18 4 19 3 20 C7 20 11 19 12 15 C12 14 12 13 11 12",
        "eraser" to "M4 15 L13 6 C14 5 15 5 16 6 L19 9 C20 10 20 11 19 12 L12 19 H7 Z M8 11 L15 18 M12 19 H20",
        "lasso" to "M12 5 C17 5 20 7 20 10 C20 13 16 15 12 15 C7 15 4 13 4 10 C4 7 7 5 12 5 Z M8 14 C6 15 6 17 8 18 C9 19 9 20 8 21",
        "fill" to "M5 11 L11 5 L18 12 L12 18 Z M5 11 H18 M8 3 L11 5 M19 15 C19 15 21 18 21 19 C21 20 20 21 19 21 C18 21 17 20 17 19 C17 18 19 15 19 15 Z",
        "text" to "M5 6 V4 H19 V6 M12 4 V20 M9 20 H15",
        "shapes" to "M4 4 H12 V12 H4 Z O16 16 4.5",
        "line" to "M5 19 L19 5 O5 19 1.4 O19 5 1.4",
        "polyline" to "M4 18 L9 7 L15 14 L20 5",
        "rect" to "M4 6 H20 V18 H4 Z",
        "ellipse" to "O12 12 8",
        "picker" to "M14 4 L20 10 M17 7 L8 16 L5 19 L4 20 M8 16 L6 17 M16 4 L20 8 L18 10 L14 6 Z",
        "transform" to "M12 3 V21 M3 12 H21 M9 6 L12 3 L15 6 M9 18 L12 21 L15 18 M6 9 L3 12 L6 15 M18 9 L21 12 L18 15",
        "stamp" to "M9 4 H15 V10 L18 12 V15 H6 V12 L9 10 Z M5 19 H19",
        "cut" to "O6 6 2.6 O6 18 2.6 M8 7.6 L20 17 M8 16.4 L20 7",
        "axis" to "M12 3 V21 M5 8 L2 12 L5 16 M19 8 L22 12 L19 16",
        "reference" to "M4 5 H20 V19 H4 Z M4 15 L9 10 L13 14 L15 12 L20 17 O16 8.5 1.4",
        "blend" to "O8 12 5 O16 12 5",
        "pressure" to "M3 17 C7 17 8 7 12 7 C16 7 17 17 21 17",
        "bone" to "O6 6 2.2 O18 18 2.2 O4 9 1.6 O9 4 1.6 O20 15 1.6 O15 20 1.6 M7.5 7.5 L16.5 16.5",
        "play" to "M8 5 L19 12 L8 19 Z",
        "pause" to "M8 5 V19 M16 5 V19",
        "prev" to "M17 6 L10 12 L17 18 M7 6 V18",
        "next" to "M7 6 L14 12 L7 18 M17 6 V18",
        "first" to "M19 6 L13 12 L19 18 M13 6 L7 12 L13 18 M5 6 V18",
        "last" to "M5 6 L11 12 L5 18 M11 6 L17 12 L11 18 M19 6 V18",
        "music" to "M9 17 V5 L19 3 V15 O7 17 2.2 O17 15 2.2",
        "layers" to "M12 4 L20 8 L12 12 L4 8 Z M4 12 L12 16 L20 12 M4 16 L12 20 L20 16",
        "plus" to "M12 5 V19 M5 12 H19",
        "copy" to "M8 8 H19 V19 H8 Z M5 15 V5 H15",
        "onion" to "O10 12 6 O14 12 6",
        "close" to "M6 6 L18 18 M18 6 L6 18",
        "gear" to "O12 12 3 M12 3 V6 M12 18 V21 M3 12 H6 M18 12 H21 M5.6 5.6 L7.8 7.8 M16.2 16.2 L18.4 18.4 M5.6 18.4 L7.8 16.2 M16.2 7.8 L18.4 5.6",
        "grid" to "M4 4 H20 V20 H4 Z M9.3 4 V20 M14.6 4 V20 M4 9.3 H20 M4 14.6 H20",
        "image" to "M4 5 H20 V19 H4 Z M4 16 L9 11 L13 15 L15 13 L20 18 O15.5 9 1.5",
        "camera" to "M4 8 H15 V17 H4 Z M15 11 L20 8 V17 L15 14",
        "sparkle" to "M12 3 L13.5 10.5 L21 12 L13.5 13.5 L12 21 L10.5 13.5 L3 12 L10.5 10.5 Z",
        "export" to "M12 15 V4 M8 8 L12 4 L16 8 M5 13 V19 H19 V13",
        "home" to "M4 11 L12 4 L20 11 M6 9.5 V20 H18 V9.5",
        "trash" to "M4 7 H20 M9 7 V4 H15 V7 M6 7 L7 20 H17 L18 7 M10 11 V16 M14 11 V16",
        "check" to "M5 12 L10 17 L19 7",
        "key" to "M12 4 L18 10 L12 16 L6 10 Z",
        "film" to "M4 4 H20 V20 H4 Z M8 4 V20 M16 4 V20 M4 8 H8 M4 12 H8 M4 16 H8 M16 8 H20 M16 12 H20 M16 16 H20",
        "mouth" to "M4 11 C7 9 10 10 12 11 C14 10 17 9 20 11 C17 16 7 16 4 11 Z M4 11 H20",
        "swap" to "M5 8 H18 M14 4 L18 8 L14 12 M19 16 H6 M10 12 L6 16 L10 20",
        "timer" to "O12 13 7 M12 13 L12 9 M10 3 H14",
        "flag" to "M6 21 V4 M6 4 H17 L15 8 L17 12 H6",
        "flip" to "M4 6 H10 V18 H4 Z M14 6 H20 V18 H14 Z",
        "fullscreen" to "M4 9 V4 H9 M15 4 H20 V9 M20 15 V20 H15 M9 20 H4 V15",
        "save" to "M5 4 H16 L20 8 V20 H5 Z M8 4 V9 H15 V4 M8 20 V14 H16 V20",
        "help" to "O12 12 9 M9.5 9.5 C9.5 7 14.5 7 14.5 9.5 C14.5 11.5 12 11.5 12 14 O12 17 0.6",
        "user" to "O12 7 3.5 M5 20 C5 15 8 13 12 13 C16 13 19 15 19 20",
        "book" to "M12 6 C9 4 6 4 4 5 V19 C6 18 9 18 12 20 C15 18 18 18 20 19 V5 C18 4 15 4 12 6 Z M12 6 V20",
        "palette" to "M12 4 C7 4 4 8 4 12 C4 16 7 20 11 20 C13 20 13 18 12 17 C11 15 13 14 15 14 H17 C19 14 20 13 20 11 C20 7 16 4 12 4 Z O8 11 1 O11 7.5 1 O15.5 8 1",
        "keyboard" to "M3 7 H21 V17 H3 Z M7 14 H17 M6 10 H7 M9.5 10 H10.5 M13 10 H14 M16.5 10 H17.5",
        "info" to "O12 12 9 M12 11 V17 O12 7.8 0.6",
        "wand" to "M4 20 L15 9 M15 5 V3 M19 9 H21 M17.8 6.2 L19.2 4.8 M11 4.5 L12 5.5",
        "eye" to "M2 12 C5 6 19 6 22 12 C19 18 5 18 2 12 Z O12 12 3",
        "lock" to "M6 11 H18 V20 H6 Z M8.5 11 V8 C8.5 4 15.5 4 15.5 8 V11",
        "sound" to "M4 9 H8 L13 5 V19 L8 15 H4 Z M16 9 C17.5 10.5 17.5 13.5 16 15 M18.5 6.5 C21.5 9.5 21.5 14.5 18.5 17.5",
    )

    val names: Set<String> get() = DATA.keys

    private val cache = HashMap<String, Pair<Path, List<FloatArray>>>()

    /** Tracé 24 × 24 et cercles d'une icône. */
    fun shape(name: String): Pair<Path, List<FloatArray>> = cache.getOrPut(name) { parse(DATA[name] ?: DATA.getValue("help")) }

    private fun parse(d: String): Pair<Path, List<FloatArray>> {
        val path = Path()
        val circles = ArrayList<FloatArray>()
        val tok = Regex("[MLHVCQZOmlhvcqzo]|-?\\d*\\.?\\d+").findAll(d).map { it.value }.toList()
        var i = 0
        var cmd = 'M'
        var x = 0f; var y = 0f; var sx = 0f; var sy = 0f
        fun n() = tok[i++].toFloat()
        while (i < tok.size) {
            val t = tok[i]
            if (t[0].isLetter()) { cmd = t[0]; i++ }
            val rel = cmd.isLowerCase()
            val ox = if (rel) x else 0f
            val oy = if (rel) y else 0f
            when (cmd.uppercaseChar()) {
                'M' -> { x = ox + n(); y = oy + n(); path.moveTo(x, y); sx = x; sy = y; cmd = if (rel) 'l' else 'L' }
                'L' -> { x = ox + n(); y = oy + n(); path.lineTo(x, y) }
                'H' -> { x = ox + n(); path.lineTo(x, y) }
                'V' -> { y = oy + n(); path.lineTo(x, y) }
                'C' -> {
                    val a = ox + n(); val b = oy + n(); val c = ox + n(); val e = oy + n()
                    x = ox + n(); y = oy + n(); path.cubicTo(a, b, c, e, x, y)
                }
                'Q' -> { val a = ox + n(); val b = oy + n(); x = ox + n(); y = oy + n(); path.quadTo(a, b, x, y) }
                'Z' -> { path.close(); x = sx; y = sy }
                'O' -> circles.add(floatArrayOf(n(), n(), n()))
                else -> i++
            }
        }
        return path to circles
    }

    /** Dessine l'icône dans [r] (le tracé est mis à l'échelle de la grille 24 × 24). */
    fun draw(c: Canvas, name: String, r: RectF, color: Int, stroke: Float = 1.9f, paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)) {
        val (path, circles) = shape(name)
        val k = minOf(r.width(), r.height()) / 24f
        c.save()
        c.translate(r.centerX() - 12f * k, r.centerY() - 12f * k)
        c.scale(k, k)
        paint.reset()
        paint.isAntiAlias = true
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, paint)
        for (ci in circles) {
            // Petits cercles (points) pleins, grands cercles au trait
            paint.style = if (ci[2] <= 1.6f) Paint.Style.FILL else Paint.Style.STROKE
            c.drawCircle(ci[0], ci[1], ci[2], paint)
        }
        c.restore()
    }

    /** Drawable teintable, utilisable sur n'importe quelle vue. */
    class IconDrawable(val name: String, var color: Int, private val sizePx: Int, private val stroke: Float = 1.9f) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        override fun draw(canvas: Canvas) {
            rect.set(bounds)
            Icons.draw(canvas, name, rect, color, stroke, paint)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        override fun getIntrinsicWidth() = sizePx
        override fun getIntrinsicHeight() = sizePx
    }
}
