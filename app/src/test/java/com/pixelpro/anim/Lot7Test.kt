package com.pixelpro.anim

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.ui.CanvasView
import com.pixelpro.anim.ui.Icons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Lot 7 : symétrie de dessin, ajout d'image en fin de bande, jeu d'icônes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-port-xhdpi")
class Lot7Test {

    @Test
    fun verticalSymmetryMirrorsTheStrokeAroundTheSheetCentre() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        val cv = find(a.window.decorView, CanvasView::class.java)!!
        a.editor.tool = Tool.BRUSH
        a.editor.symmetry = 1
        val w = cv.width.toFloat(); val h = cv.height.toFloat()
        drag(cv, w * 0.25f, h * 0.45f, w * 0.35f, h * 0.55f)
        val strokes = a.editor.layer!!.drawingAt(0)!!.strokes
        assertEquals("trait + copie en miroir", 2, strokes.size)
        val pw = a.editor.project.width.toFloat()
        val b0 = strokes[0].bounds(); val b1 = strokes[1].bounds()
        assertEquals("les deux traits sont symétriques par rapport au centre", pw, b0.centerX() + b1.centerX(), pw * 0.01f)
        assertEquals(b0.centerY(), b1.centerY(), 1f)
        // Double symétrie : 4 traits ; un seul retour arrière annule le tout
        a.editor.symmetry = 3
        drag(cv, w * 0.25f, h * 0.40f, w * 0.30f, h * 0.42f)
        assertEquals(6, a.editor.layer!!.drawingAt(0)!!.strokes.size)
        a.editor.undo()
        assertEquals(2, a.editor.layer!!.drawingAt(0)!!.strokes.size)
    }

    @Test
    fun plusAtTheEndOfTheStripAddsABlankFrame() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        val before = a.editor.project.frameCount
        assertTrue(a.editor.appendFrame())
        assertEquals(before + 1, a.editor.project.frameCount)
        assertEquals(before, a.editor.frame)
        assertTrue(a.editor.layer!!.drawings.containsKey(before))
        assertTrue(a.editor.layer!!.drawingAt(before)!!.strokes.isEmpty())
        a.editor.undo()
        assertEquals(before, a.editor.project.frameCount)
    }

    @Test
    fun fillModesPaintEmptyRepaintAndUnpaint() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        val cv = find(a.window.decorView, CanvasView::class.java)!!
        val e = a.editor
        val p = e.project
        val d = e.drawingForEdit()!!
        d.strokes.add(com.pixelpro.anim.model.Stroke(com.pixelpro.anim.model.ShapeKind.RECT,
            floatArrayOf(p.width * 0.1f, p.height * 0.1f, p.width * 0.9f, p.height * 0.9f), null, android.graphics.Color.BLACK, 4f))
        e.tool = Tool.FILL
        fun tapCentre() { drag(cv, cv.width / 2f, cv.height / 2f, cv.width / 2f, cv.height / 2f) }
        // Repeindre : rien à repeindre au départ
        e.fillMode = com.pixelpro.anim.editor.FillMode.REPAINT
        e.color = 0xFFFF0000.toInt()
        tapCentre()
        assertEquals(null, d.strokes[0].fillColor)
        // Zones vides : peint
        e.fillMode = com.pixelpro.anim.editor.FillMode.UNPAINTED
        tapCentre()
        assertEquals(0xFFFF0000.toInt(), d.strokes[0].fillColor)
        // Zones vides : ne recouvre pas une couleur existante
        e.color = 0xFF0000FF.toInt()
        tapCentre()
        assertEquals(0xFFFF0000.toInt(), d.strokes[0].fillColor)
        // Repeindre : change la couleur
        e.fillMode = com.pixelpro.anim.editor.FillMode.REPAINT
        tapCentre()
        assertEquals(0xFF0000FF.toInt(), d.strokes[0].fillColor)
        // Dépeindre : retire la couleur
        e.fillMode = com.pixelpro.anim.editor.FillMode.UNPAINT
        tapCentre()
        assertEquals(null, d.strokes[0].fillColor)
    }

    @Test
    fun drawingMarksSurviveUndoAndSaveAndFilterTheOnionSkin() {
        val p = com.pixelpro.anim.model.Project.createDefault("Marques")
        val e = com.pixelpro.anim.editor.Editor(p)
        e.drawingForEdit()!!.strokes.add(com.pixelpro.anim.model.Stroke(com.pixelpro.anim.model.ShapeKind.LINE, floatArrayOf(0f, 0f, 50f, 50f), null, android.graphics.Color.BLACK, 3f))
        assertTrue(e.setMark(1))                       // image 1 : clé
        e.newDrawing(true)                              // image 2 : copie, sans marqueur
        assertEquals(0, e.layer!!.drawingAt(1)!!.mark)
        e.setMark(3)                                    // intervalle
        e.newDrawing(true); e.setMark(1)                // image 3 : clé
        e.addFrames(0)                                  // simple point d'annulation
        e.undo()
        assertEquals(1, e.layer!!.drawingAt(0)!!.mark)
        val q = com.pixelpro.anim.model.ProjectIO.fromJson(com.pixelpro.anim.model.ProjectIO.toJson(p))
        assertEquals(listOf(1, 3, 1), (0..2).map { q.layers[0].drawingAt(it)!!.mark })
        assertTrue(com.pixelpro.anim.model.Marks.accepts(1, 1))
        assertTrue(!com.pixelpro.anim.model.Marks.accepts(1, 3))
        assertTrue(com.pixelpro.anim.model.Marks.accepts(2, 2))
        assertTrue(com.pixelpro.anim.model.Marks.accepts(0, 3))
    }

    @Test
    fun everyIconParses() {
        for (n in Icons.names) {
            val (path, circles) = Icons.shape(n)
            assertTrue("icône vide : $n", !path.isEmpty || circles.isNotEmpty())
        }
    }

    private fun <T : View> find(v: View, cls: Class<T>): T? {
        if (cls.isInstance(v)) return cls.cast(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), cls)?.let { return it }
        return null
    }

    private fun drag(v: View, x0: Float, y0: Float, x1: Float, y1: Float) {
        val t = SystemClock.uptimeMillis()
        fun ev(action: Int, x: Float, y: Float, at: Long) {
            val e = MotionEvent.obtain(t, at, action, x, y, 0); v.dispatchTouchEvent(e); e.recycle()
        }
        ev(MotionEvent.ACTION_DOWN, x0, y0, t)
        for (i in 1..20) ev(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 20f, y0 + (y1 - y0) * i / 20f, t + i * 16L)
        ev(MotionEvent.ACTION_UP, x1, y1, t + 400)
        shadowOf(Looper.getMainLooper()).idle()
    }
}
