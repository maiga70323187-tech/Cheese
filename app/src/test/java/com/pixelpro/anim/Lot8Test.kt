package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.pixelpro.anim.data.Library
import com.pixelpro.anim.editor.PoseData
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.model.Bone
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.PressureFx
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.Transform
import com.pixelpro.anim.ui.CanvasView
import com.pixelpro.anim.ui.ReferenceView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Lot 8 (v2.7) : axe de symétrie mobile, opacité à la pression, outil Couper, vue de référence, mélange de poses. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-port-xhdpi")
class Lot8Test {

    private fun activity(): MainActivity {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        return a
    }

    @Test
    fun symmetryAxisCanBeMovedThenLockedAndSnapsToTheCentre() {
        val a = activity()
        val cv = find(a.window.decorView, CanvasView::class.java)!!
        val e = a.editor
        e.tool = Tool.BRUSH
        e.symmetry = 1
        e.symAxisEdit = true
        val w = cv.width.toFloat(); val h = cv.height.toFloat()
        drag(cv, w * 0.5f, h * 0.5f, w * 0.30f, h * 0.5f)
        assertTrue("l'axe est déplacé vers la gauche", e.symX < 0.45f)
        assertEquals("axe vertical : la hauteur ne change pas", 0.5f, e.symY, 1e-4f)
        assertTrue("aucun trait n'est dessiné pendant le déplacement de l'axe", e.layer!!.drawingAt(0)?.strokes.isNullOrEmpty())
        // Axe verrouillé : on dessine, la copie est symétrique par rapport au nouvel axe
        e.symAxisEdit = false
        drag(cv, w * 0.1f, h * 0.45f, w * 0.2f, h * 0.55f)
        val strokes = e.layer!!.drawingAt(0)!!.strokes
        assertEquals(2, strokes.size)
        val ax = e.project.width * e.symX
        assertEquals(2 * ax, strokes[0].bounds().centerX() + strokes[1].bounds().centerX(), e.project.width * 0.01f)
        // Aimantation au centre
        e.setSymmetryAxis(0.508f, 0.493f)
        assertEquals(0.5f, e.symX, 0f)
        assertEquals(0.5f, e.symY, 0f)
    }

    @Test
    fun pressureCanDriveOpacityInsteadOfWidthAndIsSaved() {
        val n = 40
        val pts = FloatArray(n * 2) { if (it % 2 == 0) 10f + (it / 2) * 180f / (n - 1) else 50f }
        val prs = FloatArray(n) { 0.1f + 0.9f * it / (n - 1) }
        fun render(fx: Int): Bitmap {
            val b = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
            Renderer().drawStroke(Canvas(b), Stroke(ShapeKind.FREEHAND, pts, prs, Color.BLACK, 12f, pressureFx = fx), null, 1f)
            return b
        }
        val op = render(PressureFx.OPACITY)
        val light = Color.alpha(op.getPixel(22, 50)); val dark = Color.alpha(op.getPixel(180, 50))
        assertTrue("début léger ($light) < fin appuyée ($dark)", light < dark - 100)
        assertTrue("l'épaisseur reste pleine au début", Color.alpha(op.getPixel(22, 54)) > 0)
        val wd = render(PressureFx.WIDTH)
        assertEquals("mode épaisseur : trait fin au début", 0, Color.alpha(wd.getPixel(22, 54)))
        assertTrue("mode épaisseur : opaque", Color.alpha(wd.getPixel(22, 50)) > 200)
        // Pas de surépaisseur aux jonctions : opacité régulière au milieu du trait
        val mid = (80..120).map { Color.alpha(op.getPixel(it, 50)) }
        assertTrue("opacité croissante sans à-coups", mid.zipWithNext().all { (x, y) -> y >= x - 12 })
        // Enregistrement
        val s = Stroke(ShapeKind.FREEHAND, pts, prs, Color.BLACK, 12f, pressureFx = PressureFx.BOTH)
        assertEquals(PressureFx.BOTH, ProjectIO.strokeFromJson(ProjectIO.strokeToJson(s)).pressureFx)
        assertEquals(0, ProjectIO.strokeFromJson(ProjectIO.strokeToJson(s.copy(pressureFx = 0))).pressureFx)
    }

    @Test
    fun fingerSpeedReplacesPressureWhenEnabled() {
        val a = activity()
        val cv = find(a.window.decorView, CanvasView::class.java)!!
        val e = a.editor
        e.tool = Tool.BRUSH
        e.pressureFx = PressureFx.OPACITY
        drag(cv, cv.width * 0.2f, cv.height * 0.5f, cv.width * 0.8f, cv.height * 0.5f)
        assertNull("sans l'option, le doigt n'a pas de pression", e.layer!!.drawingAt(0)!!.strokes.last().pressures)
        e.speedPressure = true
        drag(cv, cv.width * 0.1f, cv.height * 0.6f, cv.width * 0.9f, cv.height * 0.6f, steps = 6)
        val s = e.layer!!.drawingAt(0)!!.strokes.last()
        assertNotNull(s.pressures)
        assertTrue("geste rapide : pression simulée faible", s.pressures!!.min() < 0.6f)
        assertEquals(PressureFx.OPACITY, s.pressureFx)
    }

    @Test
    fun cutterTrimsOverhangsAtTheNearestCrossings() {
        val a = activity()
        val e = a.editor
        val d = e.drawingForEdit()!!
        fun line(x0: Float, y0: Float, x1: Float, y1: Float) = Stroke(ShapeKind.LINE, floatArrayOf(x0, y0, x1, y1), null, Color.BLACK, 4f)
        d.strokes.add(line(100f, 500f, 900f, 500f))
        d.strokes.add(line(500f, 100f, 500f, 900f))
        e.tool = Tool.CUTTER
        assertFalse("rien sous le doigt", e.cutAt(300f, 300f, 10f))
        assertTrue(e.cutAt(800f, 502f, 10f))
        val cur = e.layer!!.drawingAt(0)!!.strokes
        assertEquals(2, cur.size)
        val h = cur.first { it.bounds().height() < 20f }
        assertEquals("le dépassement à droite est coupé net au croisement", 500f, h.points[h.points.size - 2], 1f)
        assertEquals(100f, h.points[0], 1f)
        // Plus aucun croisement sur ce morceau : il disparaît entièrement
        assertTrue(e.cutAt(200f, 500f, 10f))
        assertEquals(1, e.layer!!.drawingAt(0)!!.strokes.size)
        e.undo(); e.undo()
        assertEquals(2, e.layer!!.drawingAt(0)!!.strokes.size)
        assertEquals(900f, e.layer!!.drawingAt(0)!!.strokes[0].points[2], 0f)
    }

    @Test
    fun cutterOnAClosedShapeRemovesOnlyTheTouchedArc() {
        val a = activity()
        val e = a.editor
        val d = e.drawingForEdit()!!
        d.strokes.add(Stroke(ShapeKind.RECT, floatArrayOf(200f, 200f, 800f, 800f), null, Color.BLACK, 4f, fillColor = Color.RED))
        d.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(500f, 100f, 500f, 900f), null, Color.BLACK, 4f))
        assertTrue(e.cutAt(300f, 200f, 10f))
        val cur = e.layer!!.drawingAt(0)!!.strokes
        val region = cur.filter { it.kind == ShapeKind.REGION }
        assertEquals("le remplissage est conservé à part", 1, region.size)
        val arc = cur.single { it.kind == ShapeKind.POLYLINE }
        val b = arc.bounds()
        assertEquals("seule la moitié gauche du contour est retirée", 500f, b.left + arc.width * 0.75f + 1f, 2f)
        assertEquals(800f, b.right - arc.width * 0.75f - 1f, 2f)
        assertNull(arc.fillColor)
    }

    @Test
    fun referenceViewPicksColoursFromTheModelAndThePalette() {
        val a = activity()
        val ref = find(a.window.decorView, ReferenceView::class.java)!!
        assertEquals(View.GONE, ref.visibility)
        val show = MainActivity::class.java.getDeclaredMethod("showReference", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        show.invoke(a, true)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, ref.visibility)
        val bmp = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until 20) for (y in 0 until 20) setPixel(x, y, if (x < 10) 0xFFE53935.toInt() else 0xFF1E88E5.toInt())
        }
        ref.image = bmp
        ref.mode = 0
        ref.measure(View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY))
        ref.layout(0, 0, 300, 360)
        ref.draw(Canvas(Bitmap.createBitmap(300, 360, Bitmap.Config.ARGB_8888)))
        val y = 200f
        assertEquals(0xFFE53935.toInt(), ref.colorAt(80f, y))
        assertEquals(0xFF1E88E5.toInt(), ref.colorAt(220f, y))
        // Toucher le modèle change la couleur du pinceau
        tap(ref, 220f, y)
        assertEquals(0xFF1E88E5.toInt(), a.editor.color or (0xFF shl 24))
        // Palette du projet
        ref.mode = 1
        ref.palette = listOf(0xFF00AA00.toInt(), 0xFFFFC107.toInt())
        ref.draw(Canvas(Bitmap.createBitmap(300, 360, Bitmap.Config.ARGB_8888)))
        val d = a.resources.displayMetrics.density
        tap(ref, 6 * d + 10 * d, 30 * d + 6 * d + 10 * d)
        assertEquals(0xFF00AA00.toInt(), a.editor.color or (0xFF shl 24))
        show.invoke(a, false)
        assertEquals(View.GONE, ref.visibility)
    }

    @Test
    fun posesBlendTransformsBonesAndSwapDrawingsHalfway() {
        val a = activity()
        val e = a.editor
        val l = e.layer!!
        val face = Drawing("face"); val profil = Drawing("profil")
        l.drawings[0] = face
        l.reserve.add(profil)
        l.bones.add(Bone(-1, 0f, 0f, 100f, 0f))
        l.bones.add(Bone(0, 100f, 0f, 80f, 0f))
        val poseA = e.capturePose()
        assertEquals("face", poseA.drawings[l.name])
        val poseB = PoseData(
            mapOf(l.name to Transform(tx = 100f, rotation = 40f)),
            mapOf(l.name to floatArrayOf(20f, -60f)),
            mapOf(l.name to "profil"),
        )
        // Enregistrement dans la bibliothèque : os et dessins conservés
        val lib = Library(a)
        lib.savePose("Tête profil", poseB)
        val back = lib.loadPose(lib.list(Library.Kind.POSE).single { it.name == "Tête profil" })
        assertEquals("profil", back.drawings[l.name])
        assertEquals(-60f, back.bones.getValue(l.name)[1], 1e-3f)

        e.beginPoseBlend()
        assertTrue(e.blendPoses(listOf(poseA, back), 0.25f) >= 1)
        val t = l.transformAt(0)
        assertEquals(25f, t.tx, 0.01f)
        assertEquals(10f, t.rotation, 0.01f)
        assertEquals(5f, l.boneAnglesAt(0)[0], 0.01f)
        assertEquals(-15f, l.boneAnglesAt(0)[1], 0.01f)
        assertTrue("avant la moitié : dessin de face", l.drawingAt(0) === face)
        e.blendPoses(listOf(poseA, back), 0.75f)
        assertEquals(30f, l.transformAt(0).rotation, 0.01f)
        assertTrue("après la moitié : dessin de profil", l.drawingAt(0) === profil)
        // Annuler revient à l'état d'avant le mélange
        e.undo()
        assertEquals(0f, e.layer!!.transformAt(0).rotation, 0.01f)
        assertEquals("face", e.layer!!.drawingAt(0)!!.name)
    }

    @Test
    fun cutterIsReachableFromTheExtraToolsAndHasItsIcon() {
        assertTrue(com.pixelpro.anim.ui.Icons.names.containsAll(listOf("cut", "axis", "reference", "blend", "pressure")))
        val a = activity()
        a.editor.tool = Tool.CUTTER
        a.editor.notifyChanged()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Tool.CUTTER, a.editor.tool)
    }

    private fun tap(v: View, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        val d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0); v.dispatchTouchEvent(d); d.recycle()
        val u = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0); v.dispatchTouchEvent(u); u.recycle()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun drag(v: View, x0: Float, y0: Float, x1: Float, y1: Float, steps: Int = 20) {
        val t = SystemClock.uptimeMillis()
        fun ev(action: Int, x: Float, y: Float, at: Long) {
            val e = MotionEvent.obtain(t, at, action, x, y, 0); v.dispatchTouchEvent(e); e.recycle()
        }
        ev(MotionEvent.ACTION_DOWN, x0, y0, t)
        for (i in 1..steps) ev(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / steps.toFloat(), y0 + (y1 - y0) * i / steps.toFloat(), t + i * 16L)
        ev(MotionEvent.ACTION_UP, x1, y1, t + 400)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun <T : View> find(v: View, cls: Class<T>): T? {
        if (cls.isInstance(v)) return cls.cast(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), cls)?.let { return it }
        return null
    }
}
