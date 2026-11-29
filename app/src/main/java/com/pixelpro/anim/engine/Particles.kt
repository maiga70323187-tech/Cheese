package com.pixelpro.anim.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.pixelpro.anim.model.ParticlePreset
import com.pixelpro.anim.model.ParticleSettings
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Système de particules déterministe : l'état à l'image N est calculé directement
 * (pas de simulation cumulative), donc lecture, retour arrière et export donnent le même résultat.
 */
object Particles {
    private val CONFETTI = intArrayOf(
        0xFFE91E63.toInt(), 0xFFFFC107.toInt(), 0xFF4CAF50.toInt(), 0xFF2196F3.toInt(), 0xFF9C27B0.toInt(), 0xFFFF5722.toInt()
    )
    private const val MAX = 3000

    fun rnd(seed: Int, i: Int, k: Int): Float {
        var h = seed * 73856093 xor i * 19349663 xor k * 83492791
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777216f
    }

    fun draw(
        c: Canvas, w: Int, h: Int, s: ParticleSettings, frame: Int, fps: Int, paint: Paint, tint: Int?, alphaMul: Float,
        sprite: ((Canvas, Float, Float, Float, Float, Int) -> Unit)? = null,
    ) {
        val t = frame / fps.toFloat()
        val rate = s.rate.coerceAtLeast(0.1f)
        val life = s.life.coerceAtLeast(0.05f)
        val i0 = ceil(t * rate).toInt()
        val i1 = min(floor((t + life) * rate).toInt(), i0 + MAX)
        paint.strokeCap = Paint.Cap.ROUND
        for (i in i0..i1) {
            val born = i / rate - life
            val age = t - born
            if (age < 0f || age > life) continue
            val frac = age / life
            val r1 = rnd(s.seed, i, 1); val r2 = rnd(s.seed, i, 2); val r3 = rnd(s.seed, i, 3)
            val r4 = rnd(s.seed, i, 4); val r5 = rnd(s.seed, i, 5); val r6 = rnd(s.seed, i, 6)
            var x0: Float
            var y0: Float
            when (s.preset) {
                ParticlePreset.RAIN, ParticlePreset.SNOW, ParticlePreset.CONFETTI -> { x0 = -0.1f * w + r1 * 1.2f * w; y0 = -0.05f * h }
                ParticlePreset.BUBBLES -> { x0 = r1 * w; y0 = h * 1.02f }
                ParticlePreset.DUST -> { x0 = r1 * w; y0 = r2 * h }
                ParticlePreset.FIRE -> { x0 = w / 2f + (r1 - 0.5f) * w * 0.12f; y0 = h * 0.8f }
                else -> { x0 = w / 2f + (r1 - 0.5f) * w * 0.04f; y0 = h * 0.75f }
            }
            val ang = Math.toRadians((s.angle + (r3 - 0.5f) * 2f * s.spread).toDouble())
            val sp = s.speed * (0.7f + 0.6f * r4)
            val vx0 = (cos(ang) * sp).toFloat()
            val vy0 = (sin(ang) * sp).toFloat()
            var x = x0 + vx0 * age + 0.5f * s.wind * age * age
            val y = y0 + vy0 * age + 0.5f * s.gravity * age * age
            val vx = vx0 + s.wind * age
            val vy = vy0 + s.gravity * age
            val fade = min(1f, frac * 8f) * min(1f, (1f - frac) * 4f)
            val size = s.size * (0.6f + 0.8f * r5)
            val base = tint ?: s.color
            val a = (Color.alpha(s.color) * fade * alphaMul).toInt().coerceIn(0, 255)
            if (a == 0) continue
            paint.color = base
            paint.alpha = a
            if (sprite != null) {
                val sx = if (s.preset == ParticlePreset.SNOW || s.preset == ParticlePreset.BUBBLES) x + sin(age * 1.7f + r6 * 6.28f) * size * 4f else x
                sprite(c, sx, y, size, age * 120f * (r2 - 0.5f) * 2f, a)
                continue
            }
            when (s.preset) {
                ParticlePreset.RAIN, ParticlePreset.SPARKS -> {
                    val v = hypot(vx, vy).coerceAtLeast(1f)
                    val len = if (s.preset == ParticlePreset.RAIN) min(v * 0.035f, h * 0.08f) else min(v * 0.018f, h * 0.04f)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = size * (if (s.preset == ParticlePreset.RAIN) 0.6f else 0.8f)
                    if (s.preset == ParticlePreset.SPARKS && tint == null) paint.color = blend(s.color, 0xFFFF5722.toInt(), frac)
                    paint.alpha = a
                    c.drawLine(x, y, x - vx / v * len, y - vy / v * len, paint)
                }
                ParticlePreset.SNOW -> {
                    x += sin(age * 1.7f + r6 * 6.28f) * size * 4f
                    paint.style = Paint.Style.FILL
                    c.drawCircle(x, y, size, paint)
                }
                ParticlePreset.DUST -> {
                    paint.style = Paint.Style.FILL
                    c.drawCircle(x + sin(age + r6 * 6f) * size * 3f, y, size, paint)
                }
                ParticlePreset.BUBBLES -> {
                    x += sin(age * 2.2f + r6 * 6.28f) * size * 1.5f
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = (size * 0.12f).coerceAtLeast(1f)
                    c.drawCircle(x, y, size, paint)
                    paint.style = Paint.Style.FILL
                    paint.alpha = a / 2
                    c.drawCircle(x - size * 0.35f, y - size * 0.35f, size * 0.18f, paint)
                }
                ParticlePreset.CONFETTI -> {
                    if (tint == null) paint.color = CONFETTI[(r6 * CONFETTI.size).toInt().coerceIn(0, CONFETTI.size - 1)]
                    paint.alpha = a
                    paint.style = Paint.Style.FILL
                    c.save()
                    c.rotate(age * 360f * (r2 - 0.5f) * 2f, x, y)
                    val k = 0.4f + 0.6f * kotlin.math.abs(cos(age * 6f + r1 * 6f))
                    c.drawRect(x - size / 2, y - size * k / 4, x + size / 2, y + size * k / 4, paint)
                    c.restore()
                }
                ParticlePreset.SMOKE -> {
                    paint.style = Paint.Style.FILL
                    paint.alpha = (a * 0.6f * (1f - frac)).toInt()
                    c.drawCircle(x + sin(age * 1.3f + r6 * 6f) * size * 0.5f, y, size * (0.5f + frac * 1.5f), paint)
                }
                ParticlePreset.FIRE -> {
                    paint.style = Paint.Style.FILL
                    if (tint == null) paint.color = blend(0xFFFFEB3B.toInt(), s.color, frac)
                    paint.alpha = a
                    c.drawCircle(x, y, size * (1f - frac * 0.7f), paint)
                }
            }
        }
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        return Color.argb(
            (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * u).toInt(),
            (Color.red(a) + (Color.red(b) - Color.red(a)) * u).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * u).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * u).toInt(),
        )
    }
}
