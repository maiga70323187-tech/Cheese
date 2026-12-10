package com.pixelpro.anim.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * Vue de référence flottante : un modèle (image importée ou palette du projet) reste visible au-dessus de la feuille,
 * quel que soit le zoom. Toucher le modèle prend sa couleur (pipette) ; la barre de titre sert à déplacer la vue,
 * le coin en bas à droite à la redimensionner.
 */
class ReferenceView(context: Context) : View(context) {

    interface Host {
        fun onReferencePick(color: Int)
        fun onReferenceChooseImage()
        fun onReferenceClose()
        fun onReferenceChanged()
    }

    var host: Host? = null
    var image: Bitmap? = null
        set(v) { field = v; invalidate() }
    /** 0 = image, 1 = palette du projet. */
    var mode = 0
        set(v) { field = v; invalidate() }
    var palette: List<Int> = emptyList()
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private val header = 30f * d
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.NAVY; textSize = 12f * d; isFakeBoldText = true }
    private val dim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.TEXT_DIM; textSize = 11f * d }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val content = RectF()

    init {
        background = Theme.round(Color.WHITE, 14f * d)
        clipToOutline = true
        elevation = 8f * d
        contentDescription = "Vue de référence"
    }

    private fun iconRect(i: Int) = RectF(width - (i + 1) * 28f * d - 2f * d, 3f * d, width - i * 28f * d - 2f * d, header - 3f * d).apply { inset(4f * d, 2f * d) }

    override fun onDraw(c: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = Theme.ACCENT_SOFT
        c.drawRect(0f, 0f, width.toFloat(), header, paint)
        c.drawText(if (mode == 0) "Référence" else "Palette", 10f * d, header / 2f + 4f * d, text)
        Icons.draw(c, "close", iconRect(0), Theme.ICON, 2f, iconPaint)
        Icons.draw(c, "swap", iconRect(1), Theme.ICON, 2f, iconPaint)
        if (mode == 0) Icons.draw(c, "image", iconRect(2), Theme.ICON, 2f, iconPaint)
        content.set(6f * d, header + 6f * d, width - 6f * d, height - 6f * d)
        if (mode == 0) drawImage(c) else drawPalette(c)
        // Poignée de redimensionnement
        paint.color = 0x5514213D
        paint.strokeWidth = 1.5f * d
        val w = width.toFloat(); val h = height.toFloat()
        c.drawLine(w - 14f * d, h - 4f * d, w - 4f * d, h - 14f * d, paint)
        c.drawLine(w - 9f * d, h - 4f * d, w - 4f * d, h - 9f * d, paint)
    }

    /** Rectangle où l'image est affichée (ajustée, centrée). */
    private fun imageRect(b: Bitmap): RectF {
        val k = min(content.width() / b.width, content.height() / b.height)
        val iw = b.width * k; val ih = b.height * k
        val l = content.centerX() - iw / 2f; val t = content.centerY() - ih / 2f
        return RectF(l, t, l + iw, t + ih)
    }

    private fun drawImage(c: Canvas) {
        val b = image
        if (b == null) {
            val lines = listOf("Touchez l'icône image", "pour choisir un modèle", "(personnage, couleurs…)")
            var y = content.centerY() - 14f * d
            for (ln in lines) { c.drawText(ln, content.centerX() - dim.measureText(ln) / 2f, y, dim); y += 15f * d }
            return
        }
        c.drawBitmap(b, null, imageRect(b), paint.apply { isFilterBitmap = true })
    }

    private fun cols() = max(3, (content.width() / (34f * d)).toInt())

    private fun swatch(i: Int): RectF {
        val n = cols()
        val s = content.width() / n
        val r = i / n; val k = i % n
        return RectF(content.left + k * s, content.top + r * s, content.left + (k + 1) * s, content.top + (r + 1) * s).apply { inset(3f * d, 3f * d) }
    }

    private fun drawPalette(c: Canvas) {
        if (palette.isEmpty()) { c.drawText("Palette vide", content.left + 4f * d, content.top + 16f * d, dim); return }
        paint.style = Paint.Style.FILL
        for ((i, col) in palette.withIndex()) {
            val r = swatch(i)
            if (r.top > content.bottom) break
            paint.style = Paint.Style.FILL
            paint.color = col or (0xFF shl 24)
            c.drawRoundRect(r, 6f * d, 6f * d, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f * d
            paint.color = 0x2214213D
            c.drawRoundRect(r, 6f * d, 6f * d, paint)
        }
    }

    /** Couleur sous le point (x, y) de la vue, ou null. */
    fun colorAt(x: Float, y: Float): Int? {
        if (mode == 1) {
            for (i in palette.indices) if (swatch(i).contains(x, y)) return palette[i] or (0xFF shl 24)
            return null
        }
        val b = image ?: return null
        val r = imageRect(b)
        if (!r.contains(x, y)) return null
        val px = ((x - r.left) / r.width() * b.width).toInt().coerceIn(0, b.width - 1)
        val py = ((y - r.top) / r.height() * b.height).toInt().coerceIn(0, b.height - 1)
        val col = b.getPixel(px, py)
        return if (Color.alpha(col) < 16) null else col or (0xFF shl 24)
    }

    private enum class Drag { NONE, MOVE, RESIZE, PICK }
    private var drag = Drag.NONE
    private var lx = 0f
    private var ly = 0f
    private var moved = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lx = e.rawX; ly = e.rawY; moved = false
                drag = when {
                    e.x > width - 24f * d && e.y > height - 24f * d -> Drag.RESIZE
                    e.y < header -> Drag.MOVE
                    else -> Drag.PICK
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - lx; val dy = e.rawY - ly
                if (!moved && kotlin.math.hypot(dx, dy) < 6f * d) return true
                moved = true
                lx = e.rawX; ly = e.rawY
                val parentView = parent as? View
                when (drag) {
                    Drag.MOVE -> {
                        val pw = parentView?.width ?: Int.MAX_VALUE; val ph = parentView?.height ?: Int.MAX_VALUE
                        x = (x + dx).coerceIn(-width + 60f * d, pw - 60f * d)
                        y = (y + dy).coerceIn(0f, ph - header)
                    }
                    Drag.RESIZE -> {
                        val lp = layoutParams
                        lp.width = (width + dx).toInt().coerceIn((110 * d).toInt(), parentView?.width ?: 4000)
                        lp.height = (height + dy).toInt().coerceIn((90 * d).toInt(), parentView?.height ?: 4000)
                        layoutParams = lp
                    }
                    Drag.PICK -> colorAt(e.x, e.y)?.let { host?.onReferencePick(it) }
                    Drag.NONE -> {}
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) when (drag) {
                    Drag.MOVE -> when {
                        iconRect(0).apply { inset(-4f * d, -4f * d) }.contains(e.x, e.y) -> host?.onReferenceClose()
                        iconRect(1).apply { inset(-4f * d, -4f * d) }.contains(e.x, e.y) -> { mode = 1 - mode; host?.onReferenceChanged() }
                        mode == 0 && iconRect(2).apply { inset(-4f * d, -4f * d) }.contains(e.x, e.y) -> host?.onReferenceChooseImage()
                    }
                    Drag.PICK -> {
                        val col = colorAt(e.x, e.y)
                        if (col != null) host?.onReferencePick(col)
                        else if (mode == 0 && image == null) host?.onReferenceChooseImage()
                    }
                    else -> {}
                }
                if (moved && (drag == Drag.MOVE || drag == Drag.RESIZE)) host?.onReferenceChanged()
                drag = Drag.NONE
            }
            MotionEvent.ACTION_CANCEL -> drag = Drag.NONE
        }
        return true
    }
}
