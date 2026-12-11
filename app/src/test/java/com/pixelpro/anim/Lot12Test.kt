package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.Eraser
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.model.BrushStyle
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.ui.CanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Lot 12 (v3.1) : zoom jusqu'au pixel, crayon et gomme pixel, papier calque non exporté. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-port-xhdpi")
class Lot12Test {

    private fun activity(): MainActivity {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        return a
    }

    private fun findCanvas(v: android.view.View): CanvasView {
        if (v is CanvasView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) runCatching { return findCanvas(v.getChildAt(i)) }
        throw NoSuchElementException()
    }

    private fun render(p: Project, opt: Renderer.Options = Renderer.Options(drawBackground = false)): Bitmap =
        Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also { Renderer().renderFrame(Canvas(it), p, 0, opt) }

    private fun pixelStroke(vararg pts: Float, w: Float = 1f) =
        Stroke(ShapeKind.FREEHAND, pts, null, Color.BLACK, w, style = BrushStyle.PIXEL)

    private fun onePixelProject(vararg s: Stroke) = Project("t", 12, 8).also { p ->
        p.layers.add(Layer("px").apply { drawings[0] = Drawing("1", s.toMutableList()) })
    }

    private fun inked(b: Bitmap) = (0 until b.height).flatMap { y -> (0 until b.width).map { x -> x to y } }.filter { (x, y) -> Color.alpha(b.getPixel(x, y)) > 0 }.toSet()

    @Test
    fun pixelPencilDrawsExactSquareCellsWithoutAntialiasing() {
        val b = render(onePixelProject(pixelStroke(2.5f, 2.5f, 7.5f, 4.5f)))
        val cells = inked(b)
        assertEquals("ligne de Bresenham : 6 pixels", setOf(2 to 2, 3 to 2, 4 to 3, 5 to 3, 6 to 4, 7 to 4), cells)
        assertTrue("pixels pleins, sans anticrénelage", cells.all { (x, y) -> Color.alpha(b.getPixel(x, y)) == 255 })
        // Un toucher = un pixel ; largeur 3 = carré de 3 × 3
        assertEquals(setOf(5 to 5), inked(render(onePixelProject(pixelStroke(5.5f, 5.5f)))))
        assertEquals(9, inked(render(onePixelProject(pixelStroke(5.5f, 4.5f, w = 3f)))).size)
    }

    @Test
    fun pixelEraserRemovesExactlyOnePixelAndKeepsIsolatedOnes() {
        val s = pixelStroke(0.5f, 1.5f, 9.5f, 1.5f)
        val cut = Eraser.eraseLine(s, 4.5f, 1.5f, 0.49f)!!
        val b = render(onePixelProject(*cut.toTypedArray()))
        assertEquals("seul le pixel 4 disparaît", (0..9).filter { it != 4 }.map { it to 1 }.toSet(), inked(b))
        // Gommer de part et d'autre d'un pixel : il reste seul, mais il reste
        val s2 = Eraser.eraseLine(s, 3.5f, 1.5f, 0.49f)!!.flatMap { st -> Eraser.eraseLine(st, 5.5f, 1.5f, 0.49f) ?: listOf(st) }
        val left = inked(render(onePixelProject(*s2.toTypedArray())))
        assertTrue("pixel isolé conservé", (4 to 1) in left)
        assertFalse((3 to 1) in left); assertFalse((5 to 1) in left)
    }

    @Test
    fun zoomGoesDownToThePixelAndPencilSnapsToPixelCentres() {
        val a = activity()
        val e = a.editor
        val cv = findCanvas(a.window.decorView)
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        cv.zoomTo(1f)
        assertEquals("100 % : un pixel pour un pixel", 1f, cv.zoomLevel(), 1e-3f)
        cv.zoomTo(500f)
        assertEquals("plafond : 6 400 %", CanvasView.MAX_ZOOM, cv.zoomLevel(), 1e-3f)
        cv.zoomTo(16f)
        val vm = CanvasView::class.java.getDeclaredField("viewM").apply { isAccessible = true }.get(cv) as android.graphics.Matrix
        e.tool = Tool.BRUSH
        e.brushStyle = BrushStyle.PIXEL
        e.brushSize = 1f
        val pIn = floatArrayOf(e.project.width / 2f + 0.2f, e.project.height / 2f + 0.7f, e.project.width / 2f + 4.9f, e.project.height / 2f + 0.3f)
        vm.mapPoints(pIn)
        val t = SystemClock.uptimeMillis()
        fun ev(act: Int, x: Float, y: Float) { val m = MotionEvent.obtain(t, t + 10, act, x, y, 0); cv.dispatchTouchEvent(m); m.recycle() }
        ev(MotionEvent.ACTION_DOWN, pIn[0], pIn[1])
        for (k in 1..8) ev(MotionEvent.ACTION_MOVE, pIn[0] + (pIn[2] - pIn[0]) * k / 8f, pIn[1] + (pIn[3] - pIn[1]) * k / 8f)
        ev(MotionEvent.ACTION_UP, pIn[2], pIn[3])
        val st = e.layer!!.drawingAt(e.frame)!!.strokes.last()
        assertEquals(BrushStyle.PIXEL, st.style)
        assertEquals(1f, st.width)
        assertTrue("points au centre des pixels", st.points.all { v -> (v - kotlin.math.floor(v)) == 0.5f })
        assertEquals("pas de pression au crayon pixel", null, st.pressures)
        // Gomme pixel : efface le pixel du milieu, sans toucher aux voisins
        val cx = e.project.width / 2 + 2
        val cy = e.project.height / 2
        val before = st.points.size
        assertTrue(before >= 4)
        e.tool = Tool.ERASER
        val q = floatArrayOf(cx + 0.5f, cy + 0.5f); vm.mapPoints(q)
        ev(MotionEvent.ACTION_DOWN, q[0], q[1]); ev(MotionEvent.ACTION_UP, q[0], q[1])
        val p = e.project
        val bmp = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888)
        Renderer().renderFrame(Canvas(bmp), p, e.frame, Renderer.Options(drawBackground = false))
        assertEquals("pixel gommé", 0, Color.alpha(bmp.getPixel(cx, cy)))
        assertEquals("voisin gauche intact", 255, Color.alpha(bmp.getPixel(cx - 1, cy)))
        assertEquals("voisin droit intact", 255, Color.alpha(bmp.getPixel(cx + 1, cy)))
    }

    @Test
    fun tracingImageIsVisibleInTheEditorButNeverExported() {
        val a = activity()
        val e = a.editor
        val p = e.project
        val red = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val n0 = p.layers.size
        val ink = e.addTracingImage(red, ProjectIO.encodeBitmap(red))
        val img = p.layers.first()
        assertEquals(LayerType.IMAGE, img.type)
        assertTrue(img.guide); assertTrue(img.locked)
        assertEquals(0.35f, img.opacity, 1e-3f)
        assertEquals("calque d'encrage en haut et actif", ink, e.layer)
        assertEquals(n0 + 2, p.layers.size)
        assertEquals(Tool.BRUSH, e.tool)
        val cx = p.width / 2; val cy = p.height / 2
        val shown = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888)
        Renderer().renderFrame(Canvas(shown), p, 0, Renderer.Options(showGuides = true))
        assertTrue("visible dans l'éditeur (estompé)", Color.green(shown.getPixel(cx, cy)) < 230 && Color.red(shown.getPixel(cx, cy)) > 200)
        val export = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888)
        Renderer().renderFrame(Canvas(export), p, 0, Renderer.Options())
        assertEquals("absent de l'export", p.background, export.getPixel(cx, cy))
        assertFalse("absent du SVG", com.pixelpro.anim.export.SvgExporter.export(p, 0).contains("Modèle à calquer"))
        // Conservé à l'enregistrement, réglable dans le menu du calque, annulable
        assertTrue(ProjectIO.fromJson(ProjectIO.toJson(p)).layers.first().guide)
        e.setGuide(img, false)
        assertFalse(img.guide)
        e.undo()
        assertTrue(e.project.layers.first().guide)
        e.undo()
        assertEquals(n0, e.project.layers.size)
    }
}
