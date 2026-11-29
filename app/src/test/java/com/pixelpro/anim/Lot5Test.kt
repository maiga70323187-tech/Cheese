package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.AutoRig
import com.pixelpro.anim.export.AudioTools
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.model.Art
import com.pixelpro.anim.model.AudioClip
import com.pixelpro.anim.model.BrushStyle
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File
import kotlin.math.abs

/** Lot 5 : pistes son mixées, couches d'art, pinceaux, contrôleurs et limites, import de personnage riggé. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Lot5Test {

    @Test
    fun multiTrackMixResamplesOffsetsAndVolumes() {
        val voice = AudioTools.Pcm(ShortArray(22050) { 1000 }, 22050, 1)           // 1 s mono 22 kHz
        val music = AudioTools.Pcm(ShortArray(44100 * 2) { 4000 }, 44100, 2)        // 1 s stéréo 44 kHz
        val mix = AudioTools.mix(listOf(AudioTools.TrackIn(voice, 0, 1f), AudioTools.TrackIn(music, 500_000, 0.5f)), 1_000_000)
        assertEquals(44100 * 2, mix.size)
        assertEquals(1000, mix[2 * 10_000].toInt())               // 0,23 s : voix seule
        assertEquals(3000, mix[2 * 30_000 + 1].toInt())           // 0,68 s : voix + musique à 50 %
        val loud = AudioTools.mix(listOf(AudioTools.TrackIn(AudioTools.Pcm(ShortArray(100) { 30000 }, 44100, 1), 0, 2f)), 1000)
        assertTrue(loud.all { it.toInt() == 32767 })              // écrêtage sans débordement
    }

    @Test
    fun multiTrackRoundTripAndLegacyAudio() {
        val p = Project.createDefault()
        p.audioTracks.add(AudioClip("voix", "audio/mp4", "AAA", 1000, floatArrayOf(0.5f)))
        p.audioTracks.add(AudioClip("musique", "audio/mpeg", "BBB", 3000, floatArrayOf(0.2f), offsetFrame = 4, volume = 0.3f))
        val q = ProjectIO.fromJson(ProjectIO.toJson(p))
        assertEquals(listOf("voix", "musique"), q.audioTracks.map { it.name })
        assertEquals(0.3f, q.audioTracks[1].volume, 0.01f)
        val legacy = """{"format":"pixelpro-anim","version":2,"layers":[],"audio":{"name":"ancien","mime":"audio/wav","data":"CC","duration":500,"peaks":"0.1"}}"""
        assertEquals("ancien", ProjectIO.fromJson(legacy).audio!!.name)
        // L'annulation restaure les réglages de piste (copie profonde)
        val e = Editor(p)
        e.checkpoint()
        p.audioTracks[1].volume = 1f
        e.undo()
        assertEquals(0.3f, e.project.audioTracks[1].volume, 0.01f)
    }

    @Test
    fun artLayersAndCalligraphy() {
        val p = Project.createDefault("A", 100, 100)
        val d = p.layers[0].drawings[0]!!
        d.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(0f, 50f, 100f, 50f), null, Color.BLACK, 6f))
        // Couleur ajoutée APRÈS le trait mais sur la couche Couleur : le trait reste visible
        d.strokes.add(Stroke(ShapeKind.RECT, floatArrayOf(10f, 10f, 90f, 90f), null, 0, 0f, Color.RED, art = Art.COLOUR))
        val b = FrameRenderer.render(p, 0, 100, 100, transparent = false)
        assertTrue(Color.red(b.getPixel(50, 50)) < 60)
        assertTrue(Color.red(b.getPixel(50, 30)) > 200)
        // Plume biseautée : épaisseur selon la direction
        val c = Project.createDefault("C", 200, 200)
        val dd = c.layers[0].drawings[0]!!
        dd.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(20f, 40f, 180f, 40f), null, Color.BLACK, 20f, style = BrushStyle.CALLIGRAPHY))
        dd.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(20f, 180f, 180f, 20f + 160f - 160f + 20f), null, Color.BLACK, 20f, style = BrushStyle.CALLIGRAPHY))
        val cb = FrameRenderer.render(c, 0, 200, 200, transparent = true)
        val horiz = (20 until 60).count { y -> (cb.getPixel(100, y) ushr 24) > 128 }
        assertTrue("trait horizontal : $horiz px", horiz in 8..20)          // ≈ 20 × sin(45°)
        assertTrue(ProjectIO.fromJson(ProjectIO.toJson(p)).layers[0].drawings[0]!!.strokes[1].art == Art.COLOUR)
    }

    @Test
    fun controllersRespectLimitsAndJointAdjustment() {
        val e = Editor(Project.createDefault("R", 400, 800))
        val rig = AutoRig.rig(AutoRigTest.character(), android.graphics.RectF(0f, 0f, 400f, 800f))
        val l = e.addRiggedCharacter(AutoRigTest.character(), "x", "Héros", rig)
        assertEquals(Tool.BONE, e.tool)
        val ci = l.controllers.indexOfFirst { it.name == "Fermer la main G" }
        e.applyController(ci, 1f)
        val a = l.boneAnglesAt(e.frame)
        for (i in a.indices) assertTrue("${l.bones[i].name} hors limites", a[i] in l.bones[i].minA - 0.01f..l.bones[i].maxA + 0.01f)
        val idx = l.bones.indexOfFirst { it.name == "Index G 1" }
        assertTrue(abs(a[idx]) > 40f)
        // Tentative d'hyperextension du coude : ramenée à la limite
        val el = l.bones.indexOfFirst { it.name == "Avant-bras G" }
        val bad = a.copyOf().also { it[el] = 120f }
        e.setBoneAngles(bad)
        assertEquals(l.bones[el].maxA, l.boneAnglesAt(e.frame)[el], 0.01f)
        // Ajuster le coude : le bras (parent) s'allonge jusqu'au nouveau point, l'avant-bras repart de là
        val bras = l.bones.indexOfFirst { it.name == "Bras G" }
        e.moveJoint(el, tip = false, x = 320f, y = 330f)
        assertEquals(320f, l.bones[el].x, 0.01f)
        assertEquals(320f, l.bones[bras].tipX, 0.5f)
        assertEquals(330f, l.bones[bras].tipY, 0.5f)
        // Contrôleur créé depuis la pose
        assertTrue(e.controllerFromPose("Ma pose"))
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun importCharacterInEditor() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        val p = a.editor.project
        p.width = 1080; p.height = 1920
        a.editor.notifyChanged()
        a.importCharacter(AutoRigTest.character(), "Héros")
        repeat(80) {
            Thread.sleep(50)
            shadowOf(Looper.getMainLooper()).idle()
            if (a.editor.project.layers.any { it.name == "Héros" }) return@repeat
        }
        repeat(5) { Thread.sleep(30); shadowOf(Looper.getMainLooper()).idle() }
        val l = a.editor.project.layers.first { it.name == "Héros" }
        assertEquals(LayerType.IMAGE, l.type)
        assertTrue(l.bones.size > 50)
        (ShadowDialog.getLatestDialog())?.dismiss()
        // Pose : fermer la main D, plier le coude G, lever le bras D, pencher la tête
        for (n in listOf("Plier le coude G", "Lever le bras D", "Pencher la tête", "Fermer la main D")) {
            a.editor.applyController(l.controllers.indexOfFirst { it.name == n }, 0.8f)
        }
        shadowOf(Looper.getMainLooper()).idle()
        val root = a.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File("build/screens").apply { mkdirs() }.resolve("ui_autorig.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
