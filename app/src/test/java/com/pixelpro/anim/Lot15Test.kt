package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.ColorEraser
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Lot 15 : gomme couleur (effacer tous les pixels d'une couleur). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-port-xhdpi")
class Lot15Test {

    private val RED = 0xFFE53935.toInt()
    private val BLUE = 0xFF1E88E5.toInt()

    /** Fond blanc, deux carrés rouges séparés, un carré bleu ; un rouge légèrement différent (JPEG). */
    private fun sample(): Bitmap {
        val b = Bitmap.createBitmap(100, 60, Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.WHITE)
        for (y in 10 until 30) for (x in 10 until 30) b.setPixel(x, y, RED)
        for (y in 10 until 30) for (x in 60 until 80) b.setPixel(x, y, if (x < 70) RED else 0xFFE8403A.toInt())
        for (y in 40 until 55) for (x in 40 until 55) b.setPixel(x, y, BLUE)
        return b
    }

    @Test
    fun erasesEveryPixelOfAColourInTheWholeImage() {
        val src = sample()
        val r = ColorEraser.eraseBitmap(src, RED, 12, contiguous = false)!!
        val b = r.bitmap
        assertEquals("les deux carrés rouges, nuance proche comprise", 0, Color.alpha(b.getPixel(15, 15)))
        assertEquals(0, Color.alpha(b.getPixel(75, 15)))
        assertEquals(BLUE, b.getPixel(45, 45))
        assertEquals(Color.WHITE, b.getPixel(2, 2))
        assertEquals(400 + 400, r.erased)
        // L'image d'origine n'est pas modifiée (annulation possible)
        assertEquals(RED, src.getPixel(15, 15))
        // Tolérance 0 : la nuance proche reste
        val exact = ColorEraser.eraseBitmap(src, RED, 0, contiguous = false)!!.bitmap
        assertTrue(Color.alpha(exact.getPixel(75, 15)) > 200)
        // Fond blanc retiré : il ne reste que les carrés
        val bg = ColorEraser.eraseBitmap(src, Color.WHITE, 10, contiguous = false)!!.bitmap
        assertEquals(0, Color.alpha(bg.getPixel(2, 2)))
        assertEquals(RED, bg.getPixel(15, 15))
        // Couleur absente : rien
        assertNull(ColorEraser.eraseBitmap(src, Color.GREEN, 10, contiguous = false))
        // Transparence conservée à l'enregistrement (PNG)
        val back = ProjectIO.decodeBitmap(ProjectIO.encodeBitmap(b))!!
        assertEquals(0, Color.alpha(back.getPixel(15, 15)))
        assertEquals(BLUE or 0, back.getPixel(45, 45))
    }

    @Test
    fun touchedZoneOnlyErasesTheConnectedArea() {
        val r = ColorEraser.eraseBitmap(sample(), RED, 12, contiguous = true, seedX = 15, seedY = 15)!!
        assertEquals(0, Color.alpha(r.bitmap.getPixel(15, 15)))
        assertEquals("l'autre carré rouge reste", RED, r.bitmap.getPixel(65, 15))
        assertEquals(400, r.erased)
    }

    @Test
    fun softEdgesBecomeSemiTransparent() {
        val b = Bitmap.createBitmap(3, 1, Bitmap.Config.ARGB_8888)
        b.setPixel(0, 0, RED); b.setPixel(1, 0, 0xFFF04E48.toInt()); b.setPixel(2, 0, BLUE)
        val r = ColorEraser.eraseBitmap(b, RED, 4, contiguous = false)!!.bitmap
        assertEquals(0, Color.alpha(r.getPixel(0, 0)))
        val a = Color.alpha(r.getPixel(1, 0))
        assertTrue("bord adouci : $a", a in 1..254)
        assertEquals(255, Color.alpha(r.getPixel(2, 0)))
    }

    @Test
    fun vectorDrawingLosesTheFillsAndLinesOfThatColour() {
        val fillRed = Stroke(ShapeKind.RECT, floatArrayOf(0f, 0f, 50f, 50f), null, Color.BLACK, 3f, RED)
        val lineRed = Stroke(ShapeKind.LINE, floatArrayOf(0f, 80f, 100f, 80f), null, RED, 4f)
        val region = Stroke(ShapeKind.REGION, floatArrayOf(60f, 0f, 90f, 0f, 90f, 30f, 60f, 30f), null, 0, 0f, RED)
        val blue = Stroke(ShapeKind.ELLIPSE, floatArrayOf(100f, 0f, 140f, 40f), null, RED, 3f, BLUE)
        val list = listOf(fillRed, lineRed, region, blue)
        assertEquals(RED, ColorEraser.colorAt(list, 25f, 25f, 2f))
        val r = ColorEraser.eraseVector(list, RED, 10)
        assertEquals(4, r.changed)
        assertEquals(2, r.strokes.size)
        assertNull("aplat retiré, contour noir gardé", r.strokes[0].fillColor)
        assertEquals(Color.BLACK, r.strokes[0].color)
        assertTrue("trait rouge invisible, aplat bleu gardé", r.strokes[1].invisible && r.strokes[1].fillColor == BLUE)
        // Zone touchée seulement
        val one = ColorEraser.eraseVector(list, RED, 10, only = region)
        assertEquals(1, one.changed)
        assertEquals(3, one.strokes.size)
    }

    @Test
    fun editorTapOnAnImageLayerErasesTheColourAndUndoRestoresIt() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        val e = a.editor
        val p = e.project
        val img = Layer("Photo", LayerType.IMAGE)
        img.image = sample()
        img.imageData = ProjectIO.encodeBitmap(img.image!!)
        img.imageRect = RectF(100f, 100f, 1100f, 700f) // 10 unités par pixel
        p.layers.add(img)
        e.selectLayer(p.layers.size - 1)
        e.tool = Tool.ERASER
        e.eraserColor = true
        e.colorEverywhere = true
        e.notifyChanged()
        val cv = find(a.window.decorView)
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        val vm = com.pixelpro.anim.ui.CanvasView::class.java.getDeclaredField("viewM").apply { isAccessible = true }.get(cv) as Matrix
        val q = floatArrayOf(100f + 15 * 10f + 5f, 100f + 15 * 10f + 5f) // pixel (15, 15) : rouge
        vm.mapPoints(q)
        val t = android.os.SystemClock.uptimeMillis()
        fun ev(act: Int) { val m = android.view.MotionEvent.obtain(t, t + 10, act, q[0], q[1], 0); cv.dispatchTouchEvent(m); m.recycle() }
        ev(android.view.MotionEvent.ACTION_DOWN); ev(android.view.MotionEvent.ACTION_UP)
        val l = e.project.layers.first { it.name == "Photo" }
        assertEquals(0, Color.alpha(l.image!!.getPixel(15, 15)))
        assertEquals(0, Color.alpha(l.image!!.getPixel(65, 15)))
        assertEquals(BLUE, l.image!!.getPixel(45, 45))
        assertNotNull(ProjectIO.decodeBitmap(l.imageData!!))
        e.undo()
        assertEquals(RED, e.project.layers.first { it.name == "Photo" }.image!!.getPixel(15, 15))

        // Couleur active sur un calque de dessin
        e.addLayer()
        e.drawingForEdit()!!.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(0f, 0f, 100f, 100f), null, BLUE, 4f))
        e.drawingForEdit()!!.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(0f, 50f, 100f, 50f), null, RED, 4f))
        e.color = BLUE
        assertTrue(e.eraseActiveColor().startsWith("Couleur"))
        assertEquals(1, e.drawingForEdit()!!.strokes.size)
        assertEquals(RED, e.drawingForEdit()!!.strokes[0].color)
        assertSame(e.layer, e.project.layers.last())
    }

    private fun find(v: android.view.View): com.pixelpro.anim.ui.CanvasView {
        if (v is com.pixelpro.anim.ui.CanvasView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) runCatching { return find(v.getChildAt(i)) }
        throw NoSuchElementException()
    }
}
