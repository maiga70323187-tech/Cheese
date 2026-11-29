package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Color
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Interp
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.Transform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreTest {

    private fun rect(x0: Float, y0: Float, x1: Float, y1: Float, color: Int = Color.BLACK, fill: Int? = null) =
        Stroke(ShapeKind.RECT, floatArrayOf(x0, y0, x1, y1), null, color, 4f, fill)

    @Test
    fun jsonRoundTripPreservesEverything() {
        val p = Project.createDefault("Test", 1080, 1920, 24)
        val l = p.layers[0]
        l.drawings[0]!!.strokes.add(
            Stroke(ShapeKind.FREEHAND, floatArrayOf(1f, 2f, 30.5f, 40.25f, 60f, 10f), floatArrayOf(0.5f, 0.8f, 1f), 0x80FF0000.toInt(), 6f, Color.BLUE)
        )
        l.drawings[5] = Drawing(mutableListOf(rect(10f, 10f, 100f, 50f)))
        l.transforms[0] = Transform()
        l.transforms[10] = Transform(100f, -50f, 45f, 2f, 2f, interp = Interp.EASE)
        l.opacity = 0.5f
        l.locked = true
        p.frameCount = 30

        val q = ProjectIO.fromJson(ProjectIO.toJson(p))
        assertEquals(1080, q.width)
        assertEquals(1920, q.height)
        assertEquals(24, q.fps)
        assertEquals(30, q.frameCount)
        val ql = q.layers[0]
        assertEquals(setOf(0, 5), ql.drawings.keys)
        val s = ql.drawings[0]!!.strokes[0]
        assertEquals(ShapeKind.FREEHAND, s.kind)
        assertEquals(3, s.pointCount)
        assertEquals(30.5f, s.points[2], 0.06f)
        assertEquals(0x80FF0000.toInt(), s.color)
        assertEquals(Color.BLUE, s.fillColor)
        assertEquals(0.8f, s.pressures!![1], 0.01f)
        assertEquals(Transform(100f, -50f, 45f, 2f, 2f, interp = Interp.EASE), ql.transforms[10])
        assertEquals(0.5f, ql.opacity, 0.001f)
        assertTrue(ql.locked)
    }

    @Test
    fun exposureAndHolds() {
        val l = Layer("A")
        l.drawings[0] = Drawing()
        l.drawings[4] = Drawing()
        assertEquals(0, l.keyAt(3))
        assertEquals(4, l.keyAt(9))
        assertTrue(l.drawingAt(3) === l.drawings[0])
    }

    @Test
    fun transformInterpolationLinearAndEase() {
        val l = Layer("A")
        l.transforms[0] = Transform(0f, 0f)
        l.transforms[10] = Transform(100f, 0f, 90f)
        assertEquals(50f, l.transformAt(5).tx, 0.001f)
        assertEquals(45f, l.transformAt(5).rotation, 0.001f)
        assertEquals(100f, l.transformAt(20).tx, 0.001f) // maintien après la dernière clé
        l.transforms[0] = Transform(0f, 0f, interp = Interp.EASE)
        val eased = l.transformAt(2).tx
        assertTrue("ease-in doit démarrer plus lentement", eased < 20f)
        assertEquals(50f, l.transformAt(5).tx, 0.001f)
    }

    @Test
    fun editorFrameByFrameWorkflowAndUndo() {
        val e = Editor(Project.createDefault())
        val l = e.layer!!
        e.drawingForEdit()!!.strokes.add(rect(0f, 0f, 10f, 10f))
        // Dupliquer : crée l'image 1 avec une copie
        assertTrue(e.newDrawing(duplicate = true))
        assertEquals(1, e.frame)
        assertEquals(1, l.drawings[1]!!.strokes.size)
        assertFalse(l.drawings[1] === l.drawings[0])
        // Vide : image 2 vierge
        assertTrue(e.newDrawing(duplicate = false))
        assertEquals(2, e.frame)
        assertEquals(0, e.layer!!.drawings[2]!!.strokes.size)
        // Retour sur l'image 0 et nouveau dessin : insertion sans écraser l'image 1
        e.setFrame(0)
        assertTrue(e.newDrawing(duplicate = false))
        assertEquals(setOf(0, 1, 2, 3), e.layer!!.drawings.keys)
        assertEquals(1, e.layer!!.drawings[2]!!.strokes.size) // l'ancien dessin 1 a été décalé en 2
        // Annuler restaure l'état précédent
        assertTrue(e.undo())
        assertEquals(setOf(0, 1, 2), e.layer!!.drawings.keys)
        assertTrue(e.redo())
        assertEquals(setOf(0, 1, 2, 3), e.layer!!.drawings.keys)
    }

    @Test
    fun extendAndReduceExposure() {
        val e = Editor(Project.createDefault())
        val l = e.layer!!
        l.drawings[2] = Drawing()
        e.setFrame(0)
        e.extendExposure()
        assertEquals(setOf(0, 3), e.layer!!.drawings.keys)
        e.reduceExposure()
        e.reduceExposure()
        assertEquals(setOf(0, 1), e.layer!!.drawings.keys)
        // Réduire sur un dessin d'une seule image le supprime
        e.setFrame(1)
        e.layer!!.drawings[2] = Drawing()
        e.reduceExposure()
        assertEquals(setOf(0, 1), e.layer!!.drawings.keys)
    }

    @Test
    fun hitTestAndFillContainment() {
        val r = rect(10f, 10f, 110f, 60f)
        assertTrue(r.hitTest(10f, 30f, 2f))
        assertFalse(r.hitTest(60f, 35f, 2f))
        assertTrue(r.containsPoint(60f, 35f))
        assertFalse(r.containsPoint(200f, 35f))
        val ell = Stroke(ShapeKind.ELLIPSE, floatArrayOf(0f, 0f, 100f, 100f), null, Color.BLACK, 2f)
        assertTrue(ell.containsPoint(50f, 50f))
        assertFalse(ell.containsPoint(3f, 3f))
        val line = Stroke(ShapeKind.LINE, floatArrayOf(0f, 0f, 100f, 0f), null, Color.BLACK, 2f)
        assertFalse(line.containsPoint(50f, 0f))
    }

    @Test
    fun rendererDrawsFillLineOnionAndTransform() {
        val p = Project.createDefault("R", 200, 100)
        val l = p.layers[0]
        l.drawings[0]!!.strokes.add(rect(50f, 25f, 150f, 75f, Color.BLACK, Color.RED))
        val bmp = FrameRenderer.render(p, 0, 200, 100, transparent = false)
        assertColor(Color.RED, bmp.getPixel(100, 50))
        assertColor(Color.WHITE, bmp.getPixel(5, 5))
        assertColor(Color.BLACK, bmp.getPixel(50, 50))

        // Transformation : translation de +40 px à l'image 0
        l.transforms[0] = Transform(tx = 40f)
        val moved = FrameRenderer.render(p, 0, 200, 100, transparent = false)
        assertColor(Color.WHITE, moved.getPixel(70, 50))
        assertColor(Color.RED, moved.getPixel(160, 50))

        // Fond transparent
        val tr = FrameRenderer.render(p, 0, 200, 100, transparent = true)
        assertEquals(0, Color.alpha(tr.getPixel(5, 5)))
        save(bmp, "render_fill.png")
    }

    @Test
    fun calqueImageReference() {
        val p = Project.createDefault("I", 100, 100)
        val img = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val e = Editor(p)
        e.addImageLayer(img, ProjectIO.encodeBitmap(img), "Ref")
        assertEquals(2, p.layers.size)
        assertEquals("Ref", p.layers[0].name)
        assertEquals(1, e.layerIndex) // le calque de dessin reste sélectionné
        val q = ProjectIO.fromJson(ProjectIO.toJson(p))
        assertNotNull(q.layers[0].image)
        assertNull(q.layers[1].image)
    }

    private fun assertColor(expected: Int, actual: Int) {
        val ok = abs(Color.red(expected) - Color.red(actual)) < 40 &&
            abs(Color.green(expected) - Color.green(actual)) < 40 &&
            abs(Color.blue(expected) - Color.blue(actual)) < 40
        assertTrue("attendu #%08X, obtenu #%08X".format(expected, actual), ok)
    }

    private fun save(b: Bitmap, name: String) {
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
