package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.pixelpro.anim.engine.AutoTrace
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.Transform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Lot 13 (v3.2) : calque automatique (vectorisation d'une image en couleurs et contours). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-port-xhdpi")
class Lot13Test {

    /** Petit personnage de test : visage orange cerclé de noir, œil blanc à pupille noire, bouche fine, sur fond blanc. */
    private fun face(): Bitmap {
        val b = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFFFF8A65.toInt(); c.drawCircle(200f, 200f, 140f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 6f; p.color = Color.BLACK; c.drawCircle(200f, 200f, 140f, p)
        p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawCircle(150f, 170f, 30f, p)
        p.color = Color.BLACK; c.drawCircle(150f, 170f, 12f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0xFF6D2B12.toInt()
        c.drawLine(150f, 270f, 250f, 270f, p)
        return b
    }

    private fun render(strokes: List<Stroke>): Bitmap {
        val p = Project("t", 400, 400)
        p.layers.add(Layer("a").apply { drawings[0] = Drawing("1", strokes.toMutableList()) })
        return Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888).also { Renderer().renderFrame(Canvas(it), p, 0, Renderer.Options(drawBackground = false)) }
    }

    private fun dark(c: Int) = Color.alpha(c) > 200 && Color.red(c) + Color.green(c) + Color.blue(c) < 200

    @Test
    fun colourTraceRebuildsTheCharacterAsVectorShapes() {
        val strokes = AutoTrace.trace(face(), RectF(0f, 0f, 400f, 400f), AutoTrace.Settings(AutoTrace.Mode.COLORS_LINES, 1, 3f))
        assertTrue("des aplats", strokes.any { it.kind == ShapeKind.REGION && it.fillColor != null })
        assertTrue("des contours", strokes.any { it.kind == ShapeKind.FREEHAND })
        val b = render(strokes)
        assertEquals("fond uni retiré", 0, Color.alpha(b.getPixel(10, 10)))
        val skin = b.getPixel(250, 160)
        assertTrue("peau orange", Color.alpha(skin) == 255 && Color.red(skin) > 220 && Color.green(skin) in 110..170 && Color.blue(skin) < 140)
        val eye = b.getPixel(165, 155)
        assertTrue("le blanc de l'œil reste (fond intérieur)", Color.alpha(eye) == 255 && Color.green(eye) > 230)
        assertTrue("pupille noire", dark(b.getPixel(150, 170)))
        assertTrue("contour du visage", (55..65).any { dark(b.getPixel(it, 200)) })
        assertTrue("bouche fine retrouvée", (266..274).any { dark(b.getPixel(200, it)) })
        // Même image → même résultat
        assertEquals(strokes.size, AutoTrace.trace(face(), RectF(0f, 0f, 400f, 400f), AutoTrace.Settings(AutoTrace.Mode.COLORS_LINES, 1, 3f)).size)
    }

    @Test
    fun lineTraceGivesAnOutlineDrawingOnly() {
        val strokes = AutoTrace.trace(face(), RectF(0f, 0f, 400f, 400f), AutoTrace.Settings(AutoTrace.Mode.LINES, 1, 3f))
        assertTrue(strokes.none { it.kind == ShapeKind.REGION && it.fillColor != null && it.fillColor != 0xFF1B1B24.toInt() })
        val b = render(strokes)
        assertEquals("pas d'aplat dans le visage", 0, Color.alpha(b.getPixel(250, 160)))
        assertTrue("contour du visage", (55..65).any { dark(b.getPixel(it, 200)) })
        assertTrue("contour de l'œil", (118..124).any { dark(b.getPixel(it, 170)) })
        // Les contours sont des lignes continues (peu de morceaux), pas une poussière de segments
        assertTrue("lignes continues : ${strokes.size}", strokes.size < 25)
    }

    @Test
    fun editorAddsTheTraceAboveATracingModelAndCanUndo() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        val e = a.editor
        val p = e.project
        val n0 = p.layers.size
        val src = face()
        val strokes = AutoTrace.trace(src, RectF(0f, 0f, 400f, 400f))
        val l = e.addAutoTraced(src, ProjectIO.encodeBitmap(src), strokes, keepModel = true)
        assertEquals(n0 + 2, p.layers.size)
        assertEquals(l, e.layer)
        assertEquals(strokes.size, l.drawingAt(0)!!.strokes.size)
        val img = p.layers.first()
        assertTrue(img.guide && img.locked && img.visible && img.type == LayerType.IMAGE)
        e.undo()
        assertEquals(n0, e.project.layers.size)
        // Calque image existant : le dessin le suit (mêmes transformations), l'image passe en papier calque masqué
        e.addImageLayer(src, ProjectIO.encodeBitmap(src), "Photo")
        val photo = e.project.layers.first { it.type == LayerType.IMAGE }
        photo.transforms[0] = Transform(tx = 30f, ty = -10f)
        val t = e.autoTraceLayer(photo, strokes, keepModel = false)
        assertEquals(e.project.layers.indexOf(photo) + 1, e.project.layers.indexOf(t))
        assertEquals(30f, t.transformAt(0).tx, 1e-3f)
        assertTrue(photo.guide); assertFalse(photo.visible)
    }
}
