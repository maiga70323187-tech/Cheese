package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.os.Looper
import com.pixelpro.anim.data.ProjectRepository
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.engine.BoneDeformer
import com.pixelpro.anim.engine.IK
import com.pixelpro.anim.engine.StickmanPack
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

/** Les 3 personnages fournis, convertis depuis les rigs Blender. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StickmanPackTest {

    private fun pack() = StickmanPack.load(RuntimeEnvironment.getApplication())

    @Test
    fun threeRiggedCharactersFromBlender() {
        val chars = pack()
        assertEquals(listOf("Stickman", "Stickwoman", "Stickman RIG 2"), chars.map { it.name })
        for (p in chars) {
            val l = p.layers.single()
            val names = l.bones.map { it.name }
            for (n in listOf("Racine", "Torse bas", "Torse haut", "Tête", "Bras G", "Avant-bras G", "Main G", "Bras D", "Cuisse G", "Jambe G", "Pied G", "Pied D")) assertTrue("${p.name} : os $n", n in names)
            l.bones.forEachIndexed { i, b -> assertTrue(b.parent < i) }
            // Chaque pièce est rigide et liée à un os ; les pièces couvrent toutes les parties du corps
            val d = l.drawingAt(0)!!
            assertTrue(d.strokes.all { it.bone in l.bones.indices && it.fillColor != null })
            for (n in listOf("Tête", "Avant-bras G", "Jambe D", "Pied G")) assertTrue("${p.name} : pièce $n", d.strokes.any { l.bones[it.bone].name == n })
            // Tronc verrouillé pour l'IK, limites anatomiques posées
            assertTrue(l.bones.first { it.name == "Torse haut" }.ikLock)
            assertEquals(-150f, l.bones.first { it.name == "Avant-bras G" }.minA, 0.01f)
            assertEquals(150f, l.bones.first { it.name == "Avant-bras D" }.maxA, 0.01f)
            assertTrue(l.controllers.any { it.name == "Plier le genou G" })
            assertTrue(p.notes!!.contains("Licence"))
            // Taille et centrage dans la fiche 1080×1920
            val ys = d.strokes.flatMap { s -> s.points.filterIndexed { k, _ -> k % 2 == 1 } }
            assertTrue(ys.maxOrNull()!! - ys.minOrNull()!! > 1000f)
            // Format : aller-retour sans perte du rig
            val q = ProjectIO.fromJson(ProjectIO.toJson(p)).layers.single()
            assertEquals(l.bones.map { Triple(it.name, it.parent, it.ikLock) }, q.bones.map { Triple(it.name, it.parent, it.ikLock) })
            assertEquals(d.strokes.map { it.bone }, q.drawingAt(0)!!.strokes.map { it.bone })
        }
        assertTrue(chars[2].notes!!.contains("Fan Art"))
    }

    @Test
    fun eachJointDrivesTheNextAndIkStopsAtTheTorso() {
        val l = pack()[0].layers.single()
        val b = l.bones
        val iBras = b.indexOfFirst { it.name == "Bras G" }
        val iMain = b.indexOfFirst { it.name == "Main G" }
        // Rotation directe de l'épaule : l'avant-bras et la main suivent
        val a = FloatArray(b.size).also { it[iBras] = -60f }
        val p0 = BoneDeformer(b, FloatArray(b.size)).posed(iMain)
        val p1 = BoneDeformer(b, a).posed(iMain)
        assertTrue(hypot(p1[0] - p0[0], p1[1] - p0[1]) > 200f)
        // Les pièces rigides de la main bougent avec elle, le torse reste en place
        val d = l.drawingAt(0)!!
        val def = BoneDeformer(b, a)
        val hand = d.strokes.first { it.bone == iMain }
        val torso = d.strokes.first { b[it.bone].name == "Torse haut" }
        assertTrue(abs(def.apply(hand).bounds().centerY() - hand.bounds().centerY()) > 100f)
        assertEquals(torso.bounds().centerX(), def.apply(torso).bounds().centerX(), 0.01f)
        // IK depuis la main : bras + avant-bras + main tournent, le tronc (verrouillé) ne bouge jamais
        val tip = p0
        val goal = floatArrayOf(tip[2] - 150f, tip[3] - 250f)
        val sol = IK.solve(b, FloatArray(b.size), iMain, goal[0], goal[1], limits = true)
        for ((i, bone) in b.withIndex()) {
            if (bone.ikLock) assertEquals("${bone.name} ne doit pas bouger", 0f, sol[i], 0.001f)
            assertTrue("${bone.name} hors limites", sol[i] in bone.minA - 0.01f..bone.maxA + 0.01f)
        }
        val reached = BoneDeformer(b, sol).posed(iMain)
        assertTrue("main à ${hypot(reached[2] - goal[0], reached[3] - goal[1])} px de la cible", hypot(reached[2] - goal[0], reached[3] - goal[1]) < 40f)
        // IK depuis le pied : seule la jambe bouge
        val iPied = b.indexOfFirst { it.name == "Pied D" }
        val f0 = BoneDeformer(b, FloatArray(b.size)).posed(iPied)
        val legSol = IK.solve(b, FloatArray(b.size), iPied, f0[2] + 120f, f0[3] - 200f, limits = true)
        val moved = b.indices.filter { abs(legSol[it]) > 0.01f }.map { b[it].name }
        assertTrue("os entraînés : $moved", moved.all { it.endsWith(" D") && (it.startsWith("Cuisse") || it.startsWith("Jambe") || it.startsWith("Pied")) })
    }

    @Test
    fun posedRendersAndInstall() {
        val chars = pack()
        val sheet = Bitmap.createBitmap(1620, 960, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        c.drawColor(Color.WHITE)
        val poses = listOf(
            mapOf("Lever le bras G" to 1f, "Plier le coude D" to 0.9f, "Plier le genou G" to 0.8f, "Pencher la tête" to 0.6f),
            mapOf("Lever le bras D" to 1f, "Lever le bras G" to 0.5f, "Écarter la jambe D" to 1f, "Pencher le buste" to 1f),
            mapOf("Plier le coude G" to 1f, "Plier le coude D" to 1f, "Plier le genou D" to 1f, "Pencher la tête" to -0.6f),
        )
        for ((i, p) in chars.withIndex()) {
            val e = Editor(p.deepCopy())
            val l = e.layer!!
            for ((n, v) in poses[i]) e.applyController(l.controllers.indexOfFirst { it.name == n }, v)
            val rest = FrameRenderer.render(p, 0, 270, 480, transparent = false)
            val posed = FrameRenderer.render(e.project, 0, 270, 480, transparent = false)
            c.drawBitmap(rest, (i * 540).toFloat(), 0f, null)
            c.drawBitmap(posed, (i * 540 + 270).toFloat(), 0f, null)
            c.drawBitmap(FrameRenderer.render(e.project, 0, 270, 480, transparent = false), (i * 540 + 270).toFloat(), 480f, null)
            c.drawBitmap(rest, (i * 540).toFloat(), 480f, null)
        }
        File("build/screens").apply { mkdirs() }.resolve("stickmen_poses.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Installation au premier lancement de l'accueil
        Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        repeat(40) { Thread.sleep(50); shadowOf(Looper.getMainLooper()).idle() }
        val repo = ProjectRepository(RuntimeEnvironment.getApplication(), "characters")
        assertEquals(3, repo.list().size)
        assertEquals(0, StickmanPack.install(RuntimeEnvironment.getApplication(), repo))   // pas de doublon
        // Insertion dans un projet et rendu
        val e = Editor(Project.createDefault("Film", 1920, 1080))
        e.insertCharacter(repo.load(repo.findCharacter("stickpack-woman")!!), "Stickwoman")
        val m = Matrix()
        assertTrue(e.project.layers.any { it.name == "Stickwoman" && it.bones.size == 17 })
        e.project.layerMatrix(e.project.layers.last(), 0, m)
    }
}
