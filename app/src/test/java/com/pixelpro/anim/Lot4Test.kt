package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Color
import android.view.KeyEvent
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.BoneDeformer
import com.pixelpro.anim.engine.IK
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.export.AudioTools
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.export.StoryboardPdf
import com.pixelpro.anim.export.SvgExporter
import com.pixelpro.anim.model.Bone
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.FillType
import com.pixelpro.anim.model.Interp
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerEffects
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.ParticlePreset
import com.pixelpro.anim.model.ParticleSettings
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.Transform
import com.pixelpro.anim.model.cubicBezier
import com.pixelpro.anim.ui.CanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

/** Lot 4 : IK, chemins, courbes, points, motifs, ondulation, texte animé, masques inversés, perspective, exports. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Lot4Test {

    private fun rect(x0: Float, y0: Float, x1: Float, y1: Float, fill: Int? = null, ft: FillType = FillType.SOLID, fill2: Int? = null) =
        Stroke(ShapeKind.RECT, floatArrayOf(x0, y0, x1, y1), null, Color.BLACK, 2f, fill, fillType = ft, fillColor2 = fill2)

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    @Test
    fun inverseKinematicsReachesTarget() {
        val bones = listOf(Bone(-1, 0f, 0f, 100f, 0f), Bone(0, 100f, 0f, 100f, 0f))
        val a = IK.solve(bones, FloatArray(2), 1, 120f, 80f)
        val tip = BoneDeformer(bones, a).posed(1)
        assertTrue("extrémité à ${tip[2]},${tip[3]}", hypot(tip[2] - 120f, tip[3] - 80f) < 1.5f)
        // Cible hors de portée : la chaîne s'étire vers elle
        val far = BoneDeformer(bones, IK.solve(bones, FloatArray(2), 1, 0f, 500f)).posed(1)
        assertTrue(far[3] > 190f)
    }

    @Test
    fun bezierEasingAndRoundTrip() {
        assertEquals(0.5f, cubicBezier(0f, 0f, 1f, 1f, 0.5f), 0.01f)
        assertTrue(cubicBezier(0.9f, 0f, 1f, 0.1f, 0.5f) < 0.2f)   // départ très lent
        val l = Layer("A")
        l.transforms[0] = Transform(tx = 0f, interp = Interp.BEZIER, bx1 = 0.9f, by1 = 0f, bx2 = 1f, by2 = 0.1f)
        l.transforms[10] = Transform(tx = 100f)
        assertTrue(l.transformAt(5).tx < 20f)
        val p = Project.createDefault()
        p.layers[0].transforms.putAll(l.transforms)
        val q = ProjectIO.fromJson(ProjectIO.toJson(p)).layers[0].transforms[0]!!
        assertEquals(Interp.BEZIER, q.interp)
        assertEquals(0.9f, q.bx1, 0.01f)
    }

    @Test
    fun followPathPointEditAndStamp() {
        val e = Editor(Project.createDefault("P", 200, 100))
        e.motionPath = floatArrayOf(0f, 0f, 100f, 0f)
        assertTrue(e.followPath(0, 10, orient = true))
        val l = e.layer!!
        assertEquals(-100f, l.transformAt(0).tx, 0.5f)   // pivot (100,50) amené en (0,0)
        assertEquals(-50f, l.transformAt(0).ty, 0.5f)
        assertEquals(0f, l.transformAt(10).tx, 0.5f)
        assertEquals(0f, l.transformAt(5).rotation, 0.5f)
        // Chemin issu d'une sélection
        val d = e.drawingForEdit()!!
        d.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(10f, 10f, 50f, 10f), null, Color.BLACK, 2f))
        e.setSelection(listOf(0))
        e.layer!!.transforms.clear()
        assertTrue(e.motionPathFromSelection())
        // Édition de points : le rectangle devient polyligne
        d.strokes.add(rect(0f, 0f, 10f, 10f))
        e.movePoint(1, 2, 30f, 30f)
        assertEquals(ShapeKind.POLYLINE, d.strokes[1].kind)
        assertEquals(30f, d.strokes[1].points[4], 0.01f)
        // Tampon
        e.setSelection(listOf(1))
        e.copySelection()
        assertTrue(e.stamp(150f, 80f))
        val stamped = d.strokes.last().bounds()
        assertEquals(150f, stamped.centerX(), 1f)
        assertEquals(80f, stamped.centerY(), 1f)
    }

    @Test
    fun patternWaveTextAnimInvertMaskSpriteRendering() {
        val p = Project.createDefault("R", 200, 100)
        val base = p.layers[0]
        base.drawings[0]!!.strokes.add(rect(20f, 20f, 120f, 80f, Color.BLUE, FillType.HATCH, Color.WHITE))
        var px = pixels(FrameRenderer.render(p, 0, 200, 100, false))
        val inside = (25 until 115).flatMap { x -> (25 until 75).map { y -> px[y * 200 + x] } }
        assertTrue(inside.any { Color.blue(it) > 200 && Color.red(it) < 80 })     // hachures bleues
        assertTrue(inside.any { Color.red(it) > 230 && Color.blue(it) > 230 })    // fond blanc entre les hachures
        // Masque inversé : un rouge plein n'apparaît qu'en dehors du rectangle
        val over = Layer("Fond rouge").also { it.clipInvert = true; it.drawings[0] = Drawing("1", mutableListOf(rect(0f, 0f, 200f, 100f, Color.RED))); p.layers.add(it) }
        px = pixels(FrameRenderer.render(p, 0, 200, 100, false))
        assertTrue(Color.red(px[50 * 200 + 160]) > 200 && Color.green(px[50 * 200 + 160]) < 60)
        assertFalse(Color.red(px[50 * 200 + 60]) > 200 && Color.green(px[50 * 200 + 60]) < 60 && Color.blue(px[50 * 200 + 60]) < 60)
        over.visible = false
        // Ondulation : la ligne ne reste pas droite
        val w = Project.createDefault("W", 200, 100)
        w.layers[0].drawings[0]!!.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(0f, 50f, 200f, 50f), null, Color.BLACK, 3f))
        w.layers[0].effects = LayerEffects(wave = 20f, waveLength = 100f)
        val wp = pixels(FrameRenderer.render(w, 3, 200, 100, true))
        val rowsWithInk = (0 until 100).count { y -> (0 until 200).any { x -> (wp[y * 200 + x] ushr 24) > 100 } }
        assertTrue("ondulation sur $rowsWithInk lignes", rowsWithInk > 20)
        // Texte en fondu : à mi-chemin, la dernière lettre visible est translucide
        val t = Project.createDefault("T", 300, 100)
        t.layers[0].drawings[0]!!.strokes.add(Stroke(ShapeKind.TEXT, floatArrayOf(5f, 10f), null, Color.BLACK, 60f, text = "ABC", font = 1, reveal = 12f, textAnim = 1))
        val tp = pixels(FrameRenderer.render(t, 1, 300, 100, true))  // 1/12 s après : « A » en cours d'apparition
        val maxA = tp.maxOf { it ushr 24 }
        assertTrue("alpha max $maxA", maxA in 20..240)
        // Particules avec sprite personnalisé (étoile rouge dessinée sur un autre calque)
        val sp = Project.createDefault("S", 200, 100)
        val src = sp.layers[0].also { it.visible = false; it.drawings[0]!!.strokes.add(rect(0f, 0f, 10f, 10f, Color.RED)) }
        sp.layers.add(Layer("Pluie d'étoiles", LayerType.PARTICLES).also {
            it.particles = ParticleSettings.of(ParticlePreset.SNOW).copy(rate = 150f, size = 5f, spriteLayerId = src.id)
        })
        val spp = pixels(FrameRenderer.render(sp, 10, 200, 100, true))
        assertTrue(spp.count { Color.red(it) > 200 && (it ushr 24) > 200 && Color.blue(it) < 80 } > 20)
    }

    @Test
    fun lightTableShowsOnionOnAllLayers() {
        val p = Project.createDefault("L", 100, 100)
        val other = Layer("Autre").also { p.layers.add(0, it) }
        other.drawings[0] = Drawing("1", mutableListOf(rect(10f, 10f, 40f, 40f, Color.BLACK)))
        other.drawings[5] = Drawing("2")
        val bmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val opt = Renderer.Options(onion = true, onionLayer = Renderer.Options.ALL, onionPrev = 1, onionNext = 0, drawBackground = false)
        Renderer().renderFrame(android.graphics.Canvas(bmp), p, 5, opt)
        assertTrue(Color.red(bmp.getPixel(25, 25)) > 150 && (bmp.getPixel(25, 25) ushr 24) > 30) // fantôme rouge du dessin précédent
    }

    @Test
    fun perspectiveSnapping() {
        val e = Editor(Project.createDefault("V", 200, 100))
        e.perspective = 1; e.horizon = 0.5f; e.vp1 = 0.5f
        val cv = CanvasView(RuntimeEnvironment.getApplication(), e)
        val s = cv.snapPerspective(0f, 0f, 60f, 32f)        // presque vers le point de fuite (100,50)
        assertEquals(0.5f, s[1] / s[0], 0.01f)
        val h = cv.snapPerspective(0f, 80f, 100f, 83f)      // presque horizontal
        assertEquals(80f, h[1], 0.01f)
    }

    @Test
    fun svgPdfAndWavExports() {
        val p = Project.createDefault("Export", 320, 180)
        val d = p.layers[0].drawings[0]!!
        d.strokes.add(rect(10f, 10f, 100f, 60f, Color.YELLOW, FillType.LINEAR, Color.RED))
        d.strokes.add(Stroke(ShapeKind.TEXT, floatArrayOf(20f, 100f), null, Color.BLACK, 30f, text = "Titre & co"))
        d.strokes.add(Stroke(ShapeKind.REGION, floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, Float.NaN, Float.NaN, 2f, 2f, 4f, 2f, 4f, 4f), null, 0, 0f, Color.GREEN))
        d.strokes.add(Stroke(ShapeKind.FREEHAND, floatArrayOf(0f, 0f, 5f, 5f, 10f, 0f), null, Color.BLUE, 3f))
        p.layers[0].transforms[0] = Transform(tx = 5f, rotation = 10f)
        val svg = SvgExporter.export(p, 0)
        assertTrue(svg.startsWith("<?xml"))
        for (k in listOf("<svg", "<rect", "linearGradient", "<text", "Titre &amp; co", "evenodd", " Q", "matrix(")) assertTrue("SVG sans $k", svg.contains(k))
        // Storyboard PDF
        p.markers[0] = "Ouverture"
        val f = File(RuntimeEnvironment.getApplication().cacheDir, "sb.pdf")
        StoryboardPdf.export(p, listOf(0, 0, 0, 0, 0, 0, 0), f)       // 7 images → 2 planches
        f.copyTo(File("build/screens/storyboard.pdf").apply { parentFile?.mkdirs() }, true)
        val pdf = String(f.readBytes(), Charsets.ISO_8859_1)
        assertTrue(pdf.startsWith("%PDF-1.4"))
        assertTrue(pdf.trimEnd().endsWith("%%EOF"))
        assertTrue(pdf.contains("/Count 2"))
        assertEquals(7, Regex("/Subtype /Image").findAll(pdf).count())
        assertTrue(pdf.contains("Ouverture"))
        // La table xref pointe bien sur les objets
        val startxref = pdf.substringAfterLast("startxref\n").substringBefore("\n").trim().toInt()
        assertTrue(pdf.substring(startxref).startsWith("xref"))
        val firstObj = Regex("(\\d{10}) 00000 n").find(pdf.substring(startxref))!!.groupValues[1].toInt()
        assertTrue(pdf.substring(firstObj).startsWith("1 0 obj"))
        assertEquals(listOf(0), StoryboardPdf.keyFrames(p))
        // En-tête WAV
        val wav = File(RuntimeEnvironment.getApplication().cacheDir, "t.wav")
        AudioTools.writeWav(wav, ByteArray(400), 22050, 1)
        val b = wav.readBytes()
        assertEquals("RIFF", String(b, 0, 4))
        assertEquals("WAVE", String(b, 8, 4))
        assertEquals(444, b.size)
    }

    @Test
    fun keyboardShortcuts() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        a.onKeyDown(KeyEvent.KEYCODE_E, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_E))
        assertEquals(Tool.ERASER, a.editor.tool)
        a.editor.drawingForEdit()!!.strokes.add(rect(0f, 0f, 5f, 5f))
        a.editor.newDrawing(false)
        assertEquals(1, a.editor.frame)
        val ctrlZ = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_CTRL_ON)
        a.onKeyDown(KeyEvent.KEYCODE_Z, ctrlZ)
        assertFalse(a.editor.layer!!.drawings.containsKey(1))
        a.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
        assertTrue(a.editor.frame >= 1)
        assertTrue(abs(0) == 0)
    }
}
