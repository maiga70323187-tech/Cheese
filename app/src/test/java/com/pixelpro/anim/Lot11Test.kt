package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.CurveDeformer
import com.pixelpro.anim.engine.Deformers
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.model.Deformer
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** Lot 11 (v3.0, tutoriel de rigging) : raccord automatique, calques synchronisés et clonés, déformeurs animés, pivot aimanté. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-port-xhdpi")
class Lot11Test {

    private fun activity(): MainActivity {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        return a
    }

    private fun render(p: Project, frame: Int = 0, opt: Renderer.Options = Renderer.Options()): Bitmap =
        Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also { Renderer().renderFrame(Canvas(it), p, frame, opt) }

    private fun vector(name: String, vararg s: Stroke) = Layer(name).apply { drawings[0] = Drawing("1", s.toMutableList()) }

    @Test
    fun autoPatchHidesTheJointLineAndLineIsolateRedrawsTheLine() {
        val p = Project("t", 200, 120)
        // Avant-bras (dessous) : rond blanc cerclé ; bras (dessus) : trait noir qui traverse l'articulation
        val fore = vector("avant-bras", Stroke(ShapeKind.ELLIPSE, floatArrayOf(70f, 30f, 130f, 90f), null, Color.BLACK, 4f, fillColor = Color.WHITE))
        val arm = vector("bras", Stroke(ShapeKind.LINE, floatArrayOf(20f, 60f, 180f, 60f), null, Color.BLACK, 6f))
        p.layers.add(fore); p.layers.add(arm)
        assertEquals("sans raccord, le trait du bras traverse", Color.BLACK, render(p).getPixel(100, 60))
        fore.patchOnto = arm.id
        assertEquals("auto-patch : la couleur de l'avant-bras masque la jointure", Color.WHITE, render(p).getPixel(100, 60))
        assertEquals("hors du rond, le trait reste", Color.BLACK, render(p).getPixel(30, 60))
        assertTrue("la moitié extérieure du contour de l'avant-bras reste visible", Color.red(render(p).getPixel(100, 29)) < 90)
        // Trait isolé : seul le trait repasse au-dessus
        val pupil = vector("pupille", Stroke(ShapeKind.RECT, floatArrayOf(60f, 20f, 140f, 100f), null, 0xFF1F6FEB.toInt(), 2f, fillColor = 0xFF1F6FEB.toInt()))
        p.layers.add(pupil)
        assertEquals(0xFF1F6FEB.toInt(), render(p).getPixel(71, 60))
        fore.patchOnto = pupil.id; fore.patchLine = true
        val b = render(p)
        assertTrue("le contour de l'œil repasse sur la pupille", Color.red(b.getPixel(71, 60)) < 60 && Color.blue(b.getPixel(71, 60)) < 60)
        assertEquals("pas d'aplat redessiné", 0xFF1F6FEB.toInt(), b.getPixel(100, 60))
        val back = ProjectIO.fromJson(ProjectIO.toJson(p)).layers.first { it.id == fore.id }
        assertEquals(pupil.id, back.patchOnto); assertTrue(back.patchLine)
    }

    @Test
    fun syncedLayerFollowsTheMasterDrawingByName() {
        val a = activity()
        val e = a.editor
        val p = e.project
        val mouth = p.layers.first { it.type == com.pixelpro.anim.model.LayerType.VECTOR }
        mouth.name = "bouche"
        mouth.drawings.clear()
        val dA = Drawing("A", mutableListOf(Stroke(ShapeKind.LINE, floatArrayOf(0f, 0f, 10f, 0f), null, Color.BLACK, 2f)))
        val dO = Drawing("O", mutableListOf(Stroke(ShapeKind.ELLIPSE, floatArrayOf(0f, 0f, 10f, 10f), null, Color.BLACK, 2f)))
        mouth.drawings[0] = dA; mouth.drawings[6] = dO
        val jaw = Layer("mâchoire").apply { drawings[0] = Drawing("1", mutableListOf(Stroke(ShapeKind.LINE, floatArrayOf(0f, 50f, 40f, 50f), null, Color.BLACK, 3f))) }
        p.layers.add(jaw)
        e.selectLayer(p.layers.indexOf(jaw))
        val created = e.syncLayer(jaw, mouth)
        assertEquals("un dessin de mâchoire par bouche (A, O)", 2, created)
        assertEquals("A", p.drawingFor(jaw, 3)!!.name)
        assertEquals("O", p.drawingFor(jaw, 8)!!.name)
        // Retouche de la mâchoire « O » sur l'image 8 : seule la version O change
        e.setFrame(8)
        e.drawingForEdit()!!.strokes[0] = Stroke(ShapeKind.LINE, floatArrayOf(0f, 70f, 40f, 70f), null, Color.BLACK, 3f)
        assertEquals(70f, p.drawingFor(jaw, 8)!!.strokes[0].points[1], 0f)
        assertEquals(50f, p.drawingFor(jaw, 2)!!.strokes[0].points[1], 0f)
        // Changer la bouche entraîne la mâchoire
        mouth.drawings[6] = dA
        assertEquals("A", p.drawingFor(jaw, 8)!!.name)
        val back = ProjectIO.fromJson(ProjectIO.toJson(p))
        val j2 = back.layers.first { it.id == jaw.id }
        assertEquals(mouth.id, j2.syncWith)
        mouth.drawings[6] = dO
        assertEquals(70f, ProjectIO.fromJson(ProjectIO.toJson(p)).let { pp -> pp.drawingFor(pp.layers.first { it.id == jaw.id }, 8)!!.strokes[0].points[1] }, 0f)
    }

    @Test
    fun clonedLayersShareTheirDrawingLibrary() {
        val a = activity()
        val e = a.editor
        val p = e.project
        val hand = p.layers.first { it.type == com.pixelpro.anim.model.LayerType.VECTOR }
        hand.drawings.clear()
        hand.drawings[0] = Drawing("ouverte", mutableListOf(Stroke(ShapeKind.LINE, floatArrayOf(0f, 0f, 10f, 0f), null, Color.BLACK, 2f)))
        val i = p.layers.indexOf(hand)
        assertTrue(e.cloneLayer(i))
        val clone = p.layers[i + 1]
        assertSame(hand, clone.cloneSource)
        assertSame("même dessin", hand.drawings[0], clone.drawings[0])
        // Nouveau dessin dans le clone : il rejoint la bibliothèque commune
        e.selectLayer(i + 1); e.setFrame(4)
        assertTrue(e.newDrawing(duplicate = false))
        val fist = clone.drawingAt(4)!!
        fist.name = "poing"
        assertTrue("la source voit le dessin du clone", hand.pool().any { it === fist })
        // Annulation (copie profonde) : le partage est conservé
        e.checkpoint(); e.undo()
        val h2 = e.project.layers.first { it.id == hand.id }; val c2 = e.project.layers.first { it.id == clone.id }
        assertSame(h2.drawings[0], c2.drawings[0])
        assertSame(h2, c2.cloneSource)
        // Enregistrement : le partage est rétabli au chargement
        val back = ProjectIO.fromJson(ProjectIO.toJson(e.project))
        val h3 = back.layers.first { it.id == hand.id }; val c3 = back.layers.first { it.id == clone.id }
        assertSame(h3.drawings[0], c3.drawings[0])
        assertTrue(h3.pool().any { d -> d.name == "poing" && c3.pool().any { it === d } })
        // Détacher : chacun sa copie
        assertTrue(e.detachClone(c2))
        assertFalse(h2.drawings[0] === c2.drawings[0])
        assertNull(c2.cloneOf)
    }

    @Test
    fun curveAndEnvelopeDeformersAreAnimatedByKeys() {
        val d = Deformers.create(Deformer.CURVE, RectF(0f, 40f, 300f, 60f))
        assertEquals("courbe horizontale pour un dessin large", d.rest[1], d.rest[7], 1e-3f)
        assertNull("au repos, pas de déformation", Deformers.at(d, 0))
        val rest = d.rest
        val out = FloatArray(2)
        CurveDeformer(rest, rest).map(150f, 55f, out, 0)
        assertEquals(150f, out[0], 0.01f); assertEquals(55f, out[1], 0.01f)
        // Clé à l'image 10 : les deux poignées centrales montent de 60
        val bent = rest.copyOf().also { it[3] -= 60f; it[5] -= 60f }
        d.keys[0] = rest.copyOf(); d.keys[10] = bent
        val mid = d.pointsAt(5)
        assertEquals("interpolation à mi-chemin", rest[3] - 30f, mid[3], 1e-3f)
        val line = Stroke(ShapeKind.LINE, floatArrayOf(0f, 50f, 300f, 50f), null, Color.BLACK, 4f)
        val f = Deformers.at(d, 10)!!(line)
        val ys = (1 until f.points.size step 2).map { f.points[it] }
        assertTrue("le milieu du trait se soulève (courbe)", ys.minOrNull()!! < 10f)
        assertTrue("les bouts bougent peu (la courbe commence juste avant le dessin)", ys.first() > 40f && ys.last() > 40f)
        // Sur un calque : rendu, enregistrement
        val p = Project("t", 320, 120)
        val l = vector("sourcil", line)
        l.deformer = d
        p.layers.add(l)
        assertTrue("image 10 : le trait est monté", (0 until 320).any { x -> Color.alpha(render(p, 10, Renderer.Options(drawBackground = false)).getPixel(x, 6)) > 0 })
        assertEquals("image 0 : au repos", 0, (0 until 320).count { x -> Color.alpha(render(p, 0, Renderer.Options(drawBackground = false)).getPixel(x, 6)) > 0 })
        val back = ProjectIO.fromJson(ProjectIO.toJson(p)).layers.first { it.id == l.id }.deformer!!
        assertEquals(Deformer.CURVE, back.kind)
        assertEquals(2, back.keys.size)
        assertEquals(bent[3], back.keys.getValue(10)[3], 0.01f)
        // Enveloppe
        val env = Deformers.create(Deformer.ENVELOPE, RectF(0f, 0f, 100f, 100f))
        assertEquals(18, env.rest.size)
        env.keys[0] = env.rest.copyOf().also { it[9] += 40f }
        assertNotNull(Deformers.at(env, 0))
    }

    @Test
    fun editorCreatesAndKeysADeformerWithUndo() {
        val a = activity()
        val e = a.editor
        e.drawingForEdit()!!.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(100f, 300f, 700f, 300f), null, Color.BLACK, 6f))
        assertTrue(e.createDeformer(Deformer.ENVELOPE))
        val df = e.layer!!.deformer!!
        e.setFrame(6)
        e.checkpoint()
        e.moveDeformerPoint(4, df.rest[8], df.rest[9] + 100f)
        assertTrue(df.keys.containsKey(6))
        assertEquals(df.rest[9] + 100f, df.pointsAt(6)[9], 1e-3f)
        assertEquals("avant la première clé : même pose", df.rest[9] + 100f, df.pointsAt(0)[9], 1e-3f)
        assertTrue(e.restDeformerKey())
        assertTrue(df.isRest(df.pointsAt(6)))
        assertTrue(e.deleteDeformerKey())
        e.undo()
        assertTrue(e.layer!!.deformer!!.keys.containsKey(6))
        assertTrue(e.removeDeformer())
        assertNull(e.layer!!.deformer)
    }

    @Test
    fun pivotSnapsToTheCentreOfAJointCircle() {
        val a = activity()
        val e = a.editor
        val p = e.project
        e.drawingForEdit()!!.strokes.add(Stroke(ShapeKind.ELLIPSE, floatArrayOf(900f, 500f, 1000f, 600f), null, Color.BLACK, 4f, fillColor = Color.WHITE))
        e.notifyChanged()
        val cv = findCanvas(a.window.decorView)
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        val vm = com.pixelpro.anim.ui.CanvasView::class.java.getDeclaredField("viewM").apply { isAccessible = true }.get(cv) as android.graphics.Matrix
        val q = floatArrayOf(950f + 30f, 550f - 20f) // à côté du centre
        vm.mapPoints(q)
        e.tool = Tool.TRANSFORM
        e.pivotMode = true
        val t = android.os.SystemClock.uptimeMillis()
        fun ev(act: Int) { val m = android.view.MotionEvent.obtain(t, t + 10, act, q[0], q[1], 0); cv.dispatchTouchEvent(m); m.recycle() }
        ev(android.view.MotionEvent.ACTION_DOWN); ev(android.view.MotionEvent.ACTION_UP)
        val l = e.layer!!
        assertEquals("pivot aimanté au centre du cercle", 950f, l.pivotX!!, 1f)
        assertEquals(550f, l.pivotY!!, 1f)
        assertTrue(p.width > 0)
    }

    @Test
    fun onionSkinCanBeDrawnAsColouredOutlines() {
        val p = Project("t", 200, 120)
        val l = Layer("a")
        l.drawings[0] = Drawing("1", mutableListOf(Stroke(ShapeKind.RECT, floatArrayOf(40f, 20f, 160f, 100f), null, Color.BLACK, 4f, fillColor = Color.BLACK)))
        l.drawings[5] = Drawing("2", mutableListOf())
        p.layers.add(l)
        val opt = Renderer.Options(onion = true, onionLayer = 0, onionPrev = 1, onionNext = 0, drawBackground = false)
        val filled = render(p, 5, opt).getPixel(100, 60)
        assertTrue("pelure pleine : aplat teinté", Color.alpha(filled) > 0)
        opt.onionOutline = true
        val b = render(p, 5, opt)
        assertEquals("pelure en contour : pas d'aplat", 0, Color.alpha(b.getPixel(100, 60)))
        assertTrue("mais le contour est là", Color.alpha(b.getPixel(40, 60)) > 0)
    }

    private fun findCanvas(v: android.view.View): com.pixelpro.anim.ui.CanvasView {
        if (v is com.pixelpro.anim.ui.CanvasView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) runCatching { return findCanvas(v.getChildAt(i)) }
        throw NoSuchElementException()
    }
}
