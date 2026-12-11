package com.pixelpro.anim.engine

import android.graphics.Color
import com.pixelpro.anim.model.Art
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pantin articulé type (vue de face, découpe « cut-out ») à redessiner : chaque partie est un calque
 * relié à son parent, avec pivot à l'articulation et limites anatomiques de rotation.
 * G / D = gauche / droite du personnage vu de face (G est à droite de l'écran).
 */
object Puppet {
    private const val SKIN = 0xFFE8B48A.toInt()
    private const val SHIRT = 0xFF3F6FD8.toInt()
    private const val PANTS = 0xFF2E3B55.toInt()
    private const val SHOE = 0xFF222222.toInt()
    private const val HAIR = 0xFF4A2C1A.toInt()
    private const val INK = 0xFF1A1A1A.toInt()

    /** Polygone fermé en forme de gélule entre deux points (membre). */
    private fun capsule(x0: Float, y0: Float, x1: Float, y1: Float, r0: Float, r1: Float): FloatArray {
        val a = atan2(y1 - y0, x1 - x0)
        val pts = ArrayList<Float>()
        for (k in 0..10) { val t = a + Math.PI.toFloat() / 2 + Math.PI.toFloat() * k / 10; pts.add(x0 + r0 * cos(t)); pts.add(y0 + r0 * sin(t)) }
        for (k in 0..10) { val t = a - Math.PI.toFloat() / 2 + Math.PI.toFloat() * k / 10; pts.add(x1 + r1 * cos(t)); pts.add(y1 + r1 * sin(t)) }
        pts.add(pts[0]); pts.add(pts[1])
        return pts.toFloatArray()
    }

    private fun shape(pts: FloatArray, fill: Int) = Stroke(ShapeKind.POLYLINE, pts, null, INK, 3f, fill)
    private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, fill: Int?, line: Int = INK, w: Float = 3f) =
        Stroke(ShapeKind.ELLIPSE, floatArrayOf(cx - rx, cy - ry, cx + rx, cy + ry), null, line, w, fill)

    /** Bouches de lip-sync (A–X), à redessiner. */
    internal fun mouths(cx: Float, cy: Float, s: Float, ink: Int = INK, lw: Float = 3f): List<Drawing> {
        val red = 0xFF8E2A2A.toInt()
        fun line(w: Float) = Stroke(ShapeKind.LINE, floatArrayOf(cx - w, cy, cx + w, cy), null, ink, lw)
        fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, fill: Int?) = Puppet.ellipse(cx, cy, rx, ry, fill, ink, lw)
        return listOf(
            Drawing("A", mutableListOf(line(s * 0.35f))),
            Drawing("B", mutableListOf(ellipse(cx, cy, s * 0.4f, s * 0.1f, Color.WHITE))),
            Drawing("C", mutableListOf(ellipse(cx, cy, s * 0.42f, s * 0.18f, red))),
            Drawing("D", mutableListOf(ellipse(cx, cy + s * 0.05f, s * 0.45f, s * 0.32f, red))),
            Drawing("E", mutableListOf(ellipse(cx, cy, s * 0.25f, s * 0.28f, red))),
            Drawing("F", mutableListOf(ellipse(cx, cy, s * 0.15f, s * 0.15f, red))),
            Drawing("G", mutableListOf(ellipse(cx, cy, s * 0.38f, s * 0.12f, Color.WHITE), line(s * 0.38f))),
            Drawing("X", mutableListOf(Stroke(ShapeKind.FREEHAND, floatArrayOf(cx - s * 0.3f, cy, cx, cy + s * 0.08f, cx + s * 0.3f, cy), null, ink, lw))),
        )
    }

    /** Construit le pantin dans un projet (calques dans l'ordre d'affichage, de l'arrière vers l'avant). */
    fun build(p: Project): List<Layer> {
        val h = p.height * 0.82f
        val top = p.height * 0.08f
        val cx = p.width / 2f
        fun Y(f: Float) = top + f * h
        val u = h / 100f
        val layers = ArrayList<Layer>()
        fun part(name: String, parent: Layer?, px: Float, py: Float, strokes: List<Stroke>, restAngle: Float? = null): Layer {
            val l = Layer(name)
            l.parentId = parent?.id
            l.pivotX = px; l.pivotY = py
            l.drawings[0] = Drawing("1", strokes.toMutableList())
            if (restAngle != null) {
                val (lo, hi) = Anatomy.limitsFor(name, restAngle)
                l.rotMin = lo; l.rotMax = hi
            } else {
                val (lo, hi) = Anatomy.limitsFor(name, 0f)
                if (lo > -180f || hi < 180f) { l.rotMin = lo; l.rotMax = hi }
            }
            return l
        }
        fun ang(x0: Float, y0: Float, x1: Float, y1: Float) = Math.toDegrees(atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())).toFloat()

        // Repères
        val neckY = Y(0.2f); val shoulderY = Y(0.23f); val waistY = Y(0.4f); val hipY = Y(0.5f)
        val shX = 13 * u; val hipX = 6 * u
        val bassin = part("Bassin", null, cx, Y(0.47f), listOf(shape(capsule(cx - 4.5f * u, Y(0.46f), cx + 4.5f * u, Y(0.46f), 6.5f * u, 6.5f * u), PANTS)))
        // Jambes (derrière le torse)
        val legs = ArrayList<Layer>()
        for ((sd, suf) in listOf(-1 to "D", 1 to "G")) {
            val hx = cx + sd * hipX
            val kx = hx + sd * 1 * u; val ky = Y(0.71f)
            val ax = kx; val ay = Y(0.93f)
            val cuisse = part("Cuisse $suf", bassin, hx, hipY, listOf(shape(capsule(hx, hipY, kx, ky, 5.5f * u, 4.5f * u), PANTS)), ang(hx, hipY, kx, ky))
            val jambe = part("Jambe $suf", cuisse, kx, ky, listOf(shape(capsule(kx, ky, ax, ay, 4.5f * u, 3.5f * u), PANTS)), ang(kx, ky, ax, ay))
            val pied = part("Pied $suf", jambe, ax, ay, listOf(shape(capsule(ax, ay + 1.5f * u, ax + sd * 6 * u, ay + 3 * u, 3.5f * u, 2.5f * u), SHOE)), ang(ax, ay, ax + sd * 6 * u, ay + 3 * u))
            legs += listOf(cuisse, jambe, pied)
        }
        val torse = part("Torse", bassin, cx, waistY, listOf(shape(capsule(cx, Y(0.27f), cx, Y(0.44f), 12 * u, 9 * u), SHIRT)))
        val cou = part("Cou", torse, cx, Y(0.23f), listOf(shape(capsule(cx, Y(0.17f), cx, Y(0.24f), 3 * u, 3.2f * u), SKIN)))
        // Bras (le bras D derrière, le bras G devant)
        val armsBack = ArrayList<Layer>(); val armsFront = ArrayList<Layer>()
        for ((sd, suf) in listOf(-1 to "D", 1 to "G")) {
            val sx = cx + sd * shX
            val ex = sx + sd * 5 * u; val ey = Y(0.39f)
            val wx = ex + sd * 2 * u; val wy = Y(0.53f)
            val bras = part("Bras $suf", torse, sx, shoulderY + u, listOf(shape(capsule(sx, shoulderY + u, ex, ey, 4 * u, 3.4f * u), SHIRT)), ang(sx, shoulderY, ex, ey))
            val avant = part("Avant-bras $suf", bras, ex, ey, listOf(shape(capsule(ex, ey, wx, wy, 3.3f * u, 2.6f * u), SKIN)), ang(ex, ey, wx, wy))
            val main = part("Main $suf", avant, wx, wy, listOf(
                shape(capsule(wx, wy + 1 * u, wx + sd * 0.5f * u, wy + 5 * u, 3.2f * u, 2.6f * u), SKIN),
                Stroke(ShapeKind.FREEHAND, floatArrayOf(wx - sd * 2.5f * u, wy + 1.5f * u, wx - sd * 4 * u, wy + 4 * u), null, INK, 3f),
            ), ang(wx, wy, wx, wy + 5 * u))
            (if (sd < 0) armsBack else armsFront) += listOf(bras, avant, main)
        }
        // Tête : visage, yeux, cheveux ; bouche en calque enfant (lip-sync)
        val headCy = Y(0.1f); val headRx = 9.5f * u; val headRy = 11 * u
        val tete = part("Tête", cou, cx, Y(0.19f), listOf(
            ellipse(cx, headCy, headRx, headRy, SKIN),
            Stroke(ShapeKind.FREEHAND, floatArrayOf(cx - headRx, headCy - 2 * u, cx - 6 * u, Y(-0.01f), cx, Y(-0.02f), cx + 6 * u, Y(-0.01f), cx + headRx, headCy - 2 * u), null, INK, 3f, HAIR),
            ellipse(cx - 3.5f * u, headCy, 1.4f * u, 2 * u, Color.WHITE),
            ellipse(cx + 3.5f * u, headCy, 1.4f * u, 2 * u, Color.WHITE),
            ellipse(cx - 3.5f * u, headCy + 0.4f * u, 0.7f * u, 0.9f * u, INK, INK, 1f),
            ellipse(cx + 3.5f * u, headCy + 0.4f * u, 0.7f * u, 0.9f * u, INK, INK, 1f),
        ).map { it.copy(art = Art.LINE) })
        val bouche = Layer("Bouche").also { b ->
            b.parentId = tete.id
            b.pivotX = cx; b.pivotY = headCy + 6 * u
            val ms = mouths(cx, headCy + 6 * u, 5 * u)
            b.drawings[0] = ms.last()                      // bouche au repos « X »
            b.reserve = ms.dropLast(1).toMutableList()     // A–G en réserve (🔁 Substituer, 👄 Lip-sync)
        }
        layers += listOf(bassin) + legs + listOf(torse) + armsBack + listOf(cou, tete, bouche) + armsFront
        return layers
    }

    /** Crée un projet « personnage » à partir du pantin. */
    fun newCharacterProject(name: String, w: Int = 1080, h: Int = 1920): Project {
        val p = Project(name, w, h, 12, 24)
        p.background = Color.WHITE
        p.palette.addAll(Project.DEFAULT_PALETTE)
        p.layers.addAll(build(p))
        p.characterId = java.util.UUID.randomUUID().toString()
        p.frameCount = 24
        return p
    }

}
