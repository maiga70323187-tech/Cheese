package com.pixelpro.anim.engine

import android.content.Context
import android.graphics.Color
import com.pixelpro.anim.data.ProjectRepository
import com.pixelpro.anim.model.Bone
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Personnages fournis, convertis depuis les rigs Blender (vue de face) : Stickman, Stickwoman, Stickman RIG 2.
 * Chaque pièce est rigide et liée à son os ; la hiérarchie fait que chaque articulation entraîne les suivantes
 * (rotation directe) et l'IK fait remonter la chaîne depuis une main ou un pied, en s'arrêtant au tronc.
 */
object StickmanPack {
    const val ASSET = "stickmen.json"

    fun parse(json: String, w: Int = 1080, h: Int = 1920): List<Project> {
        val root = JSONObject(json)
        val chars = root.getJSONArray("characters")
        return (0 until chars.length()).map { build(chars.getJSONObject(it), w, h) }
    }

    private fun build(c: JSONObject, w: Int, h: Int): Project {
        val ba = c.getJSONArray("bones")
        val pa = c.getJSONArray("parts")
        // Cadre du personnage (pièces + os) → mise à l'échelle dans la fiche
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        fun acc(x: Float, y: Float) { minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y) }
        for (i in 0 until pa.length()) {
            val p = pa.getJSONObject(i).getJSONArray("pts")
            var k = 0
            while (k + 1 < p.length()) { acc(p.getDouble(k).toFloat(), p.getDouble(k + 1).toFloat()); k += 2 }
        }
        for (i in 0 until ba.length()) { val b = ba.getJSONObject(i); acc(b.getDouble("hx").toFloat(), b.getDouble("hy").toFloat()); acc(b.getDouble("tx").toFloat(), b.getDouble("ty").toFloat()) }
        val s = min(h * 0.84f / (maxY - minY), w * 0.84f / (maxX - minX))
        val ox = w / 2f - (minX + maxX) / 2f * s
        val oy = h / 2f - (minY + maxY) / 2f * s
        fun X(v: Double) = (v * s + ox).toFloat()
        fun Y(v: Double) = (v * s + oy).toFloat()

        val bones = (0 until ba.length()).map { i ->
            val b = ba.getJSONObject(i)
            val x0 = X(b.getDouble("hx")); val y0 = Y(b.getDouble("hy")); val x1 = X(b.getDouble("tx")); val y1 = Y(b.getDouble("ty"))
            val ang = Math.toDegrees(atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())).toFloat()
            val name = b.getString("name")
            val (lo, hi) = Anatomy.limitsFor(name, ang)
            Bone(b.getInt("parent"), x0, y0, max(1f, hypot(x1 - x0, y1 - y0)), ang, name, lo, hi, b.optBoolean("lock", false))
        }
        val strokes = (0 until pa.length()).map { i ->
            val p = pa.getJSONObject(i)
            val pts = p.getJSONArray("pts")
            val arr = FloatArray(pts.length()) { k -> if (k % 2 == 0) X(pts.getDouble(k)) else Y(pts.getDouble(k)) }
            Stroke(ShapeKind.POLYLINE, arr, null, 0xFF111111.toInt(), 4f, Color.parseColor(p.getString("color")), bone = p.getInt("bone"))
        }
        val p = Project(c.getString("name"), w, h, 12, 24)
        p.background = Color.WHITE
        p.palette.addAll(Project.DEFAULT_PALETTE)
        p.characterId = c.getString("id")
        p.notes = "Origine : ${c.optString("source")}\nLicence : ${c.optString("license")}" +
            (c.optString("ik").takeIf { it.isNotEmpty() }?.let { "\n$it" } ?: "")
        val l = Layer(c.getString("name"))
        l.drawings[0] = Drawing("1", strokes.toMutableList())
        l.bones = bones.toMutableList()
        l.limitsOn = true
        l.controllers = Anatomy.defaultControllers(bones).toMutableList()
        p.layers.add(l)
        return p
    }

    fun load(ctx: Context): List<Project> = parse(ctx.assets.open(ASSET).bufferedReader().readText())

    /** Ajoute les personnages fournis absents de la bibliothèque. @return nombre ajouté. */
    fun install(ctx: Context, repo: ProjectRepository): Int {
        var n = 0
        for (p in load(ctx)) if (repo.findCharacter(p.characterId!!) == null) { repo.create(p); n++ }
        return n
    }
}
