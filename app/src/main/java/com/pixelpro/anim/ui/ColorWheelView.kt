package com.pixelpro.anim.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Roue chromatique : anneau de teinte + carré saturation / luminosité. */
@SuppressLint("ViewConstructor")
class ColorWheelView(context: Context, initial: Int, private val onChange: (Int) -> Unit) : View(context) {

    val hsv = FloatArray(3).also { Color.colorToHSV(initial, it) }
    val color: Int get() = Color.HSVToColor(hsv)

    private val d = resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val sq = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d }
    private val box = RectF()
    private var cx = 0f; private var cy = 0f; private var outer = 0f; private var thick = 0f
    private var drag = 0 // 1 = anneau, 2 = carré

    fun set(c: Int) {
        Color.colorToHSV(c, hsv)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val s = min(w, (260 * d).toInt())
        setMeasuredDimension(w, s)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cx = w / 2f; cy = h / 2f
        outer = min(w, h) / 2f - 4 * d
        thick = outer * 0.16f
        ring.strokeWidth = thick
        ring.shader = SweepGradient(cx, cy, intArrayOf(
            0xFFFF0000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF00.toInt(), 0xFF00FFFF.toInt(),
            0xFF0000FF.toInt(), 0xFFFF00FF.toInt(), 0xFFFF0000.toInt()), null)
        val inner = outer - thick - 8 * d
        val half = inner / Math.sqrt(2.0).toFloat()
        box.set(cx - half, cy - half, cx + half, cy + half)
    }

    override fun onDraw(c: Canvas) {
        c.drawCircle(cx, cy, outer - thick / 2f, ring)
        val hue = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
        val sat = LinearGradient(box.left, 0f, box.right, 0f, Color.WHITE, hue, Shader.TileMode.CLAMP)
        val val0 = LinearGradient(0f, box.top, 0f, box.bottom, Color.WHITE, Color.BLACK, Shader.TileMode.CLAMP)
        sq.shader = ComposeShader(val0, sat, PorterDuff.Mode.MULTIPLY)
        c.drawRoundRect(box, 6 * d, 6 * d, sq)
        // Repères
        val a = Math.toRadians(hsv[0].toDouble())
        val r = outer - thick / 2f
        val hx = cx + r * cos(a).toFloat(); val hy = cy + r * sin(a).toFloat()
        knob.color = Color.WHITE
        c.drawCircle(hx, hy, thick / 2f + 1 * d, knob)
        val sx = box.left + hsv[1] * box.width()
        val sy = box.top + (1 - hsv[2]) * box.height()
        knob.color = if (hsv[2] > 0.6f && hsv[1] < 0.4f) Color.BLACK else Color.WHITE
        c.drawCircle(sx, sy, 9 * d, knob)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            val dist = hypot(e.x - cx, e.y - cy)
            drag = when {
                dist > outer - thick - 6 * d && dist < outer + 10 * d -> 1
                box.contains(e.x, e.y) || dist < outer - thick -> 2
                else -> 0
            }
        }
        when (drag) {
            1 -> {
                var deg = Math.toDegrees(atan2((e.y - cy).toDouble(), (e.x - cx).toDouble())).toFloat()
                if (deg < 0) deg += 360f
                hsv[0] = deg
            }
            2 -> {
                hsv[1] = ((e.x - box.left) / box.width()).coerceIn(0f, 1f)
                hsv[2] = 1f - ((e.y - box.top) / box.height()).coerceIn(0f, 1f)
            }
            else -> return true
        }
        invalidate()
        onChange(color)
        return true
    }
}
