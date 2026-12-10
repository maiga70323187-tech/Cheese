package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import com.pixelpro.anim.engine.RegionFill
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.model.BrushStyle
import com.pixelpro.anim.model.ColorGrade
import com.pixelpro.anim.model.LayerEffects
import com.pixelpro.anim.model.PoseData
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.Transform
import com.pixelpro.anim.ui.Icons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** Lot 9 (v2.8) : icônes deux tons, trait invisible, pinceau texturé, effets animés, étalonnage, curseurs de poses. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-port-xhdpi")
class Lot9Test {

    private fun activity(): MainActivity {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        return a
    }

    @Test
    fun duotoneIconsPaintABlueTintUnderDarkIconsAndAWhiteOneUnderLightIcons() {
        assertTrue(Icons.hasFill("brush"))
        assertFalse(Icons.hasFill("back"))
        for (n in Icons.names) assertFalse("tracé vide : $n", Icons.shape(n).first.isEmpty && Icons.shape(n).second.isEmpty())
        fun render(color: Int, bg: Int): Int {
            val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); c.drawColor(bg)
            Icons.draw(c, "rect", RectF(0f, 0f, 96f, 96f), color)
            return b.getPixel(48, 48)
        }
        val dark = render(0xFF33405A.toInt(), Color.WHITE)
        assertTrue("aplat bleuté sous l'icône foncée", Color.blue(dark) > Color.red(dark) + 20 && Color.red(dark) < 250)
        val light = render(Color.WHITE, 0xFF1F6FEB.toInt())
        assertTrue("aplat blanc translucide sous l'icône claire", Color.red(light) > 0x1F + 40)
    }

    @Test
    fun invisibleLinesCloseZonesButNeverAppearInTheFilm() {
        fun line(x0: Float, y0: Float, x1: Float, y1: Float) = Stroke(ShapeKind.LINE, floatArrayOf(x0, y0, x1, y1), null, Color.BLACK, 6f, invisible = true)
        val box = listOf(line(20f, 20f, 180f, 20f), line(180f, 20f, 180f, 180f), line(180f, 180f, 20f, 180f), line(20f, 180f, 20f, 20f))
        val res = RegionFill.fill(box, 100f, 100f, 4f)
        assertNotNull("la zone est fermée par les traits invisibles", res.points)
        val film = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        val r = Renderer()
        box.forEach { r.drawStroke(Canvas(film), it, null, 1f) }
        assertEquals("rien au rendu final", 0, Color.alpha(film.getPixel(100, 20)))
        val editor = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        r.showInvisible = true
        box.forEach { r.drawStroke(Canvas(editor), it, null, 1f) }
        assertTrue("repère visible dans l'éditeur", (0 until 200).any { Color.alpha(editor.getPixel(it, 20)) > 0 })
        assertTrue(ProjectIO.strokeFromJson(ProjectIO.strokeToJson(box[0])).invisible)
        assertFalse(ProjectIO.strokeFromJson(ProjectIO.strokeToJson(box[0].copy(invisible = false))).invisible)
    }

    @Test
    fun invisibleOptionIsAppliedToNewStrokes() {
        val a = activity()
        val e = a.editor
        e.invisibleLine = true
        val cv = find(a.window.decorView)
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        e.tool = com.pixelpro.anim.editor.Tool.BRUSH
        val t = android.os.SystemClock.uptimeMillis()
        fun ev(act: Int, x: Float, y: Float, at: Long) { val m = android.view.MotionEvent.obtain(t, at, act, x, y, 0); cv.dispatchTouchEvent(m); m.recycle() }
        ev(android.view.MotionEvent.ACTION_DOWN, cv.width * 0.3f, cv.height * 0.5f, t)
        for (i in 1..10) ev(android.view.MotionEvent.ACTION_MOVE, cv.width * (0.3f + i * 0.03f), cv.height * 0.5f, t + i * 16)
        ev(android.view.MotionEvent.ACTION_UP, cv.width * 0.6f, cv.height * 0.5f, t + 300)
        assertTrue(e.layer!!.drawingAt(0)!!.strokes.last().invisible)
    }

    @Test
    fun scatterBrushSpreadsStampsReproduciblyAndIsSaved() {
        val pts = FloatArray(40) { if (it % 2 == 0) 20f + it * 4f else 100f }
        val s = Stroke(ShapeKind.FREEHAND, pts, null, Color.BLACK, 10f, style = BrushStyle.SCATTER, scatter = 2f, stamps = 6)
        fun render(st: Stroke): Bitmap {
            val b = Bitmap.createBitmap(220, 200, Bitmap.Config.ARGB_8888)
            Renderer().drawStroke(Canvas(b), st, null, 1f)
            return b
        }
        val b1 = render(s); val b2 = render(s)
        assertTrue("même trait, même texture", b1.sameAs(b2))
        val far = (0 until 220).count { x -> (80..86).any { y -> Color.alpha(b1.getPixel(x, y)) > 0 } }
        assertTrue("des empreintes s'écartent du centre du trait", far > 10)
        val tight = render(s.copy(scatter = 0f))
        assertEquals("sans dispersion, rien loin du trait", 0, (0 until 220).count { x -> (80..86).any { y -> Color.alpha(tight.getPixel(x, y)) > 0 } })
        val back = ProjectIO.strokeFromJson(ProjectIO.strokeToJson(s))
        assertEquals(BrushStyle.SCATTER, back.style)
        assertEquals(2f, back.scatter, 1e-3f)
        assertEquals(6, back.stamps)
    }

    @Test
    fun layerEffectsCanBeKeyedAndInterpolated() {
        val a = activity()
        val e = a.editor
        val l = e.layer!!
        assertTrue(e.setEffectKey())
        e.editEffects(l) { it.copy(glow = 0f, glowColor = 0xFF000000.toInt()) }
        e.setFrame(10)
        assertTrue(e.setEffectKey())
        e.editEffects(l) { it.copy(glow = 20f, glowColor = 0xFFFFFFFF.toInt(), saturation = 0f) }
        val mid = l.effectsAt(5)
        assertEquals(10f, mid.glow, 1e-3f)
        assertEquals(0.5f, mid.saturation, 1e-3f)
        assertEquals(0x80, Color.red(mid.glowColor).toLong().toInt(), 1)
        assertEquals("avant la première clé : première clé", 0f, l.effectsAt(0).glow, 0f)
        assertEquals("après la dernière clé : dernière clé", 20f, l.effectsAt(20).glow, 0f)
        // Enregistrement et annulation
        val p2 = ProjectIO.fromJson(ProjectIO.toJson(e.project))
        assertEquals(2, p2.layers.first { it.id == l.id }.effectKeys.size)
        assertEquals(10f, p2.layers.first { it.id == l.id }.effectsAt(5).glow, 1e-3f)
        assertTrue(e.deleteEffectKey())
        assertEquals(1, e.layer!!.effectKeys.size)
        e.undo()
        assertEquals(2, e.layer!!.effectKeys.size)
    }

    private fun assertEquals(expected: Int, actual: Int, tol: Int) = assertTrue("$actual ≠ $expected ± $tol", kotlin.math.abs(expected - actual) <= tol)

    @Test
    fun colourGradeShapesTheToneCurveAndIsAppliedAtExport() {
        assertTrue(ColorGrade().isNeutral)
        for (i in 0..10) assertEquals(i / 10f, ColorGrade().curve(i / 10f), 1e-5f)
        val lifted = ColorGrade(shadows = 1f)
        assertTrue("noirs relevés", lifted.curve(0f) > 0.2f)
        assertEquals("blanc conservé", 1f, lifted.curve(1f), 1e-4f)
        assertTrue("tons moyens éclaircis", ColorGrade(midtones = 0.5f).curve(0.5f) > 0.55f)
        assertTrue("contraste : ombres plus sombres", ColorGrade(contrast = 1f).curve(0.25f) < 0.25f)
        val b = Bitmap.createBitmap(4, 1, Bitmap.Config.ARGB_8888)
        b.setPixel(0, 0, 0xFF808080.toInt()); b.setPixel(1, 0, 0xFFFF0000.toInt())
        ColorGrade(temperature = 1f, saturation = 0f).apply(b)
        assertTrue("chaud puis désaturé : gris", Color.red(b.getPixel(1, 0)) == Color.green(b.getPixel(1, 0)))
        val warm = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { setPixel(0, 0, 0xFF808080.toInt()) }
        ColorGrade(temperature = 1f).apply(warm)
        assertTrue(Color.red(warm.getPixel(0, 0)) > Color.blue(warm.getPixel(0, 0)) + 20)
        // Export : le fond blanc devient chaud
        val p = Project.createDefault()
        p.grade = ColorGrade(temperature = 1f)
        val f = FrameRenderer.render(p, 0, 64, 36, transparent = false)
        assertTrue(Color.blue(f.getPixel(32, 18)) < 245)
        val back = ProjectIO.fromJson(ProjectIO.toJson(p))
        assertEquals(1f, back.grade.temperature, 1e-3f)
        assertTrue(ProjectIO.fromJson(ProjectIO.toJson(Project.createDefault())).grade.isNeutral)
    }

    @Test
    fun poseSlidersAreKeptInTheProject() {
        val a = activity()
        val e = a.editor
        val l = e.layer!!
        val face = PoseData(mapOf(l.name to Transform()), emptyMap(), mapOf(l.name to "1"))
        val profil = PoseData(mapOf(l.name to Transform(rotation = 30f)), mapOf(l.name to floatArrayOf(10f)), mapOf(l.name to "1"))
        val i = e.addPoseSlider("Tête", listOf("face", "profil"), listOf(face, profil), 0.5f)
        assertEquals(0, i)
        e.rememberSliderValue(0, 0.8f)
        val back = ProjectIO.fromJson(ProjectIO.toJson(e.project)).poseSliders.single()
        assertEquals("Tête", back.name)
        assertEquals(listOf("face", "profil"), back.names)
        assertEquals(30f, back.poses[1].transforms.getValue(l.name).rotation, 1e-3f)
        assertEquals(10f, back.poses[1].bones.getValue(l.name)[0], 1e-3f)
        assertEquals(0.8f, back.value, 1e-3f)
        // Le curseur pilote la pose
        e.beginPoseBlend()
        e.blendPoses(back.poses, 0.5f)
        assertEquals(15f, e.layer!!.transformAt(0).rotation, 1e-3f)
        // Copie profonde (annulation) : le curseur reste
        assertEquals(1, e.project.deepCopy().poseSliders.size)
        assertTrue(e.removePoseSlider(0))
        assertTrue(e.project.poseSliders.isEmpty())
        e.undo()
        assertEquals(1, e.project.poseSliders.size)
    }

    private fun find(v: android.view.View): com.pixelpro.anim.ui.CanvasView {
        if (v is com.pixelpro.anim.ui.CanvasView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) runCatching { return find(v.getChildAt(i)) }
        throw NoSuchElementException()
    }
}
