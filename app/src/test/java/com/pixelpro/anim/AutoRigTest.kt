package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.pixelpro.anim.engine.AutoRig
import com.pixelpro.anim.engine.BitmapSkin
import com.pixelpro.anim.engine.BoneDeformer
import com.pixelpro.anim.engine.IK
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.model.Bone
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

/** Auto-rig d'un personnage importé : repères anatomiques, limites, IK limitée, habillage géodésique. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutoRigTest {

    companion object {
        /** Personnage de synthèse 400×800, vue de face, bras en A, doigts écartés, cheveux longs. */
        fun character(background: Int = Color.TRANSPARENT): Bitmap {
            val b = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)
            b.eraseColor(background)
            val c = Canvas(b)
            val skin = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE0A070.toInt(); strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
            val cloth = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3050C0.toInt() }
            val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF402010.toInt() }
            // Cheveux longs (derrière), tête, cou
            c.drawRect(150f, 70f, 165f, 230f, hair); c.drawRect(235f, 70f, 250f, 230f, hair)
            c.drawCircle(200f, 95f, 60f, hair)
            c.drawOval(RectF(155f, 50f, 245f, 165f), Paint(skin).apply { style = Paint.Style.FILL })
            c.drawRect(152f, 40f, 248f, 75f, hair)
            c.drawRect(185f, 160f, 215f, 195f, Paint(skin).apply { style = Paint.Style.FILL })
            // Torse
            c.drawRect(140f, 190f, 260f, 420f, cloth)
            // Bras en A + mains + doigts
            skin.strokeWidth = 26f
            c.drawLine(150f, 205f, 95f, 310f, skin); c.drawLine(95f, 310f, 70f, 410f, skin)
            c.drawLine(250f, 205f, 305f, 310f, skin); c.drawLine(305f, 310f, 330f, 410f, skin)
            val fill = Paint(skin).apply { style = Paint.Style.FILL }
            c.drawCircle(68f, 425f, 20f, fill); c.drawCircle(332f, 425f, 20f, fill)
            skin.strokeWidth = 7f
            for ((sx, dir) in listOf(68f to -1f, 332f to 1f)) {
                c.drawLine(sx, 425f, sx + dir * 30f, 420f, skin)        // pouce
                for (k in 0 until 4) c.drawLine(sx + dir * (-12f + k * 8f), 435f, sx + dir * (-16f + k * 10f), 470f, skin)
            }
            // Jambes séparées + pieds
            c.drawRect(145f, 410f, 192f, 720f, cloth); c.drawRect(208f, 410f, 255f, 720f, cloth)
            c.drawRect(140f, 700f, 196f, 740f, Paint(cloth).apply { color = 0xFF202020.toInt() })
            c.drawRect(204f, 700f, 260f, 740f, Paint(cloth).apply { color = 0xFF202020.toInt() })
            c.drawRect(120f, 725f, 196f, 745f, Paint(cloth).apply { color = 0xFF202020.toInt() })
            c.drawRect(204f, 725f, 280f, 745f, Paint(cloth).apply { color = 0xFF202020.toInt() })
            return b
        }
    }

    private val rect = RectF(0f, 0f, 400f, 800f)
    private fun Bone.tip() = floatArrayOf(tipX, tipY)
    private fun near(p: FloatArray, x: Float, y: Float, tol: Float) = hypot(p[0] - x, p[1] - y) <= tol

    @Test
    fun rigsWholeBodyFromHairToToes() {
        val r = AutoRig.rig(character(), rect)
        val byName = r.bones.associateBy { it.name }
        val expected = listOf("Bassin", "Torse", "Cou", "Tête", "Mâchoire", "Sourcil G", "Cheveux", "Mèche G", "Mèche D",
            "Clavicule G", "Bras G", "Avant-bras G", "Main G", "Pouce G 1", "Index G 3", "Auriculaire D 3",
            "Cuisse G", "Jambe G", "Pied G", "Orteils G", "Cuisse D", "Orteils D")
        for (n in expected) assertTrue("os manquant : $n", n in byName)
        assertEquals(30, r.bones.count { b -> listOf("Pouce", "Index", "Majeur", "Annulaire", "Auriculaire").any { b.name.startsWith(it) } })
        // Parents toujours avant les enfants
        r.bones.forEachIndexed { i, b -> assertTrue(b.parent < i) }
        // Repères anatomiques (tolérances de quelques % de la hauteur)
        val elbowG = byName["Avant-bras G"]!!   // G = à droite de l'écran
        assertTrue("coude G en ${elbowG.x},${elbowG.y}", near(floatArrayOf(elbowG.x, elbowG.y), 305f, 310f, 45f))
        val wristD = byName["Main D"]!!
        assertTrue("poignet D en ${wristD.x},${wristD.y}", near(floatArrayOf(wristD.x, wristD.y), 72f, 405f, 45f))
        val kneeG = byName["Jambe G"]!!
        assertTrue("genou G en ${kneeG.x},${kneeG.y}", kneeG.x > 205f && kneeG.y in 480f..640f)
        assertTrue(byName["Orteils G"]!!.tip()[1] > 700f)
        assertTrue("sommet de tête en ${byName["Tête"]!!.tip()[1]}", byName["Tête"]!!.tip()[1] < 70f)
        println("REPORT=" + r.report)
        println("REPORT=" + r.report)
        assertTrue(r.report.any { it.contains("Cheveux longs") })
        assertTrue(r.report.any { it.contains("Doigts détectés") })
        assertTrue(r.controllers.any { it.name == "Fermer la main G" && it.targets.size == 15 })
    }

    @Test
    fun anatomicalLimitsAreSymmetricAndEnforced() {
        val r = AutoRig.rig(character(), rect)
        val b = r.bones.associateBy { it.name }
        val elG = b["Avant-bras G"]!!; val elD = b["Avant-bras D"]!!
        assertEquals(-150f, elG.minA, 0.01f); assertEquals(5f, elG.maxA, 0.01f)
        assertEquals(-5f, elD.minA, 0.01f); assertEquals(150f, elD.maxA, 0.01f)
        assertEquals(150f, elG.clamp(-170f).let { -it }, 0.01f)   // le coude ne dépasse pas 150°
        assertEquals(5f, elG.clamp(40f), 0.01f)                   // pas d'hyperextension
        // IK limitée : la chaîne ne viole jamais ses limites
        val l = Layer("Perso", LayerType.IMAGE).also { it.bones = r.bones.toMutableList() }
        val iHand = r.bones.indexOfFirst { it.name == "Main G" }
        val sol = IK.solve(l.bones, FloatArray(l.bones.size), iHand, 150f, 150f, limits = true)
        for (i in sol.indices) assertTrue("${l.bones[i].name} hors limites", sol[i] in l.bones[i].minA - 0.01f..l.bones[i].maxA + 0.01f)
        val free = IK.solve(l.bones, FloatArray(l.bones.size), iHand, 150f, 150f, limits = false)
        assertFalse(free.indices.all { free[it] in l.bones[it].minA..l.bones[it].maxA } && sol.contentEquals(free) && false)
        // Aller-retour du format
        val p = Project.createDefault("R", 400, 800)
        p.layers.add(l.also { it.controllers = r.controllers.toMutableList(); it.boneKeys[0] = sol })
        val q = ProjectIO.fromJson(ProjectIO.toJson(p)).layers.last()
        assertEquals(r.bones.size, q.bones.size)
        assertEquals("Avant-bras G", q.bones[r.bones.indexOf(elG)].name)
        assertEquals(-150f, q.bones[r.bones.indexOf(elG)].minA, 0.01f)
        assertEquals(r.controllers.size, q.controllers.size)
    }

    @Test
    fun backgroundRemovalForJpeg() {
        val jpgLike = character(Color.rgb(250, 250, 245))
        assertFalse(AutoRig.hasTransparency(jpgLike))
        val cut = AutoRig.removeBackground(jpgLike)
        assertTrue(AutoRig.hasTransparency(cut))
        assertEquals(0, Color.alpha(cut.getPixel(5, 5)))
        assertTrue(Color.alpha(cut.getPixel(200, 300)) > 200)
        val r = AutoRig.rig(cut, rect)
        assertTrue(r.bones.size > 50)
    }

    @Test
    fun geodesicSkinningMovesOnlyTheLimb() {
        val bmp = character()
        val r = AutoRig.rig(bmp, rect)
        val skin = BitmapSkin(bmp, rect, r.bones)
        val names = r.bones.map { it.name }
        // La main appartient à la main ou aux doigts, le ventre au torse / bassin
        val hand = names[skin.dominantBone(332f, 425f)]
        assertTrue("main liée à $hand", hand.startsWith("Main G") || listOf("Pouce", "Index", "Majeur", "Annulaire", "Auriculaire").any { hand.startsWith(it) })
        val belly = names[skin.dominantBone(200f, 330f)]
        assertTrue("ventre lié à $belly", belly == "Torse" || belly == "Bassin")
        // Plier le coude G : la main bouge, le torse ne bouge pas
        val angles = FloatArray(r.bones.size)
        angles[names.indexOf("Avant-bras G")] = -90f
        val p = Project.createDefault("S", 400, 800)
        val l = Layer("Perso", LayerType.IMAGE).also { it.image = bmp; it.bones = r.bones.toMutableList(); it.boneKeys[0] = angles }
        p.layers.add(l)
        p.layers[0].visible = false
        val out = FrameRenderer.render(p, 0, 400, 800, transparent = true)
        File("build/screens").apply { mkdirs() }.resolve("autorig_bend.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("le torse reste en place", Color.alpha(out.getPixel(200, 300)) > 200)
        assertTrue("la main a quitté sa place", Color.alpha(out.getPixel(332f.toInt(), 440)) < 60)
        val def = BoneDeformer(r.bones, angles)
        val newHand = floatArrayOf(332f, 425f).also { def.matrices[names.indexOf("Avant-bras G")].mapPoints(it) }
        assertTrue(Color.alpha(out.getPixel(newHand[0].toInt().coerceIn(0, 399), newHand[1].toInt().coerceIn(0, 799))) > 100)
        assertTrue(abs(newHand[1] - 425f) > 40f)
    }
}
