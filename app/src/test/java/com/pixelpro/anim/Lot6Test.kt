package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.pixelpro.anim.data.ProjectRepository
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.editor.Phoneme
import com.pixelpro.anim.engine.Eraser
import com.pixelpro.anim.engine.Puppet
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.Transform
import com.pixelpro.anim.ui.CanvasView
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File

/** Lot 6 : gomme précise, pantin articulé, bibliothèque de personnages réutilisables. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Lot6Test {

    private fun save(b: Bitmap, n: String) = File("build/screens").apply { mkdirs() }.resolve(n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    // ------------------------------------------------------------------ Gomme

    @Test
    fun preciseEraserCutsLinesKeepsPressure() {
        val s = Stroke(ShapeKind.FREEHAND, floatArrayOf(0f, 50f, 100f, 50f, 200f, 50f), floatArrayOf(0.2f, 0.6f, 1f), Color.BLACK, 4f)
        val res = Eraser.eraseLine(s, 100f, 50f, 10f)!!
        assertEquals(2, res.size)
        assertTrue(res[0].points.last() < 95f || res[0].points[res[0].points.size - 2] < 95f)
        assertTrue(res[1].points[0] > 105f)
        assertEquals(res[0].pointCount, res[0].pressures!!.size)
        assertNull(Eraser.eraseLine(s, 100f, 90f, 10f))                      // non touché
        assertEquals(0, Eraser.eraseLine(Stroke(ShapeKind.LINE, floatArrayOf(0f, 0f, 5f, 0f), null, Color.BLACK, 2f), 2f, 0f, 20f)!!.size)
        // Forme remplie : le remplissage devient une zone, le contour est coupé
        val rect = Stroke(ShapeKind.RECT, floatArrayOf(0f, 0f, 100f, 100f), null, Color.BLACK, 4f, Color.RED)
        val r2 = Eraser.eraseLine(rect, 50f, 0f, 8f)!!
        assertEquals(ShapeKind.REGION, r2[0].kind)
        assertEquals(Color.RED, r2[0].fillColor)
        assertTrue(r2.drop(1).all { it.kind == ShapeKind.POLYLINE && it.fillColor == null })
    }

    @Test
    fun preciseEraserHolesRegions() {
        val region = Stroke(ShapeKind.REGION, floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f), null, 0, 0f, Color.BLUE)
        val holed = Eraser.eraseRegion(region, floatArrayOf(50f, 20f, 50f, 80f), 8f)!!.single()
        assertTrue(holed.containsPoint(20f, 50f))
        assertFalse(holed.containsPoint(50f, 50f))
        assertTrue(Eraser.eraseRegion(region, floatArrayOf(50f, 50f), 200f)!!.isEmpty())   // tout effacé
        assertNull(Eraser.eraseRegion(region, floatArrayOf(300f, 300f), 5f))                // non touché
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun eraserInEditorErasesOnlyUnderTheFinger() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        val cv = find(a.window.decorView, CanvasView::class.java)!!
        val w = cv.width.toFloat(); val h = cv.height.toFloat()
        drag(cv, w * 0.15f, h * 0.5f, w * 0.85f, h * 0.5f)                  // un trait
        click(a.window.decorView, "Gomme")
        drag(cv, w * 0.5f, h * 0.42f, w * 0.5f, h * 0.58f)                  // gomme verticale au milieu
        val d = a.editor.layer!!.drawingAt(0)!!
        assertEquals("le trait est coupé en deux, pas supprimé", 2, d.strokes.size)
        assertNotNull(findText(a.window.decorView, "Gomme : précise"))
        a.editor.undo()
        assertEquals(1, a.editor.layer!!.drawingAt(0)!!.strokes.size)
    }

    // ------------------------------------------------------------------ Pantin

    @Test
    fun puppetTemplateHierarchyLimitsAndMouths() {
        val p = Puppet.newCharacterProject("Awa")
        val by = p.layers.associateBy { it.name }
        for (n in listOf("Bassin", "Torse", "Cou", "Tête", "Bouche", "Bras G", "Avant-bras G", "Main G", "Bras D", "Cuisse D", "Jambe D", "Pied D")) assertTrue("partie manquante $n", n in by)
        assertEquals(by["Avant-bras G"]!!.id, by["Main G"]!!.parentId)
        assertEquals(by["Bras G"]!!.id, by["Avant-bras G"]!!.parentId)
        assertEquals(by["Tête"]!!.id, by["Bouche"]!!.parentId)
        assertTrue(p.isDescendant(by["Main G"]!!, by["Bassin"]!!))
        val el = by["Avant-bras G"]!!
        assertEquals(-150f, el.rotMin!!, 0.01f); assertEquals(5f, el.rotMax!!, 0.01f)
        assertEquals(5f, el.clampRotation(Transform(rotation = 60f)).rotation, 0.01f)        // pas à l'envers
        assertEquals(-150f, el.clampRotation(Transform(rotation = -170f)).rotation, 0.01f)
        assertEquals(150f, by["Avant-bras D"]!!.rotMax!!, 0.01f)                              // symétrique
        // Bouches en réserve, sans images fantômes
        assertEquals(8, by["Bouche"]!!.pool().size)
        assertEquals(24, p.frameCount)
        val q = ProjectIO.fromJson(ProjectIO.toJson(p))
        assertEquals(8, q.layers.first { it.name == "Bouche" }.pool().size)
        assertEquals(24, q.frameCount)
        assertEquals(p.characterId, q.characterId)
        // Lip-sync sur le pantin : la bouche « D » de la réserve est exposée
        val e = Editor(q)
        e.selectLayer(q.layers.indexOfFirst { it.name == "Bouche" })
        e.lipSync(Phoneme.D, 2)
        assertEquals("D", q.layers.first { it.name == "Bouche" }.drawingAt(0)!!.name)
        // Rotation par clé : limitée
        e.selectLayer(q.layers.indexOfFirst { it.name == "Avant-bras G" })
        e.setTransformValue(Transform(rotation = -400f))
        assertEquals(-150f, e.layer!!.transformAt(0).rotation, 0.01f)
        val bmp = FrameRenderer.render(p, 0, 540, 960, transparent = false)
        save(bmp, "puppet.png")
    }

    // ------------------------------------------------------------------ Bibliothèque de personnages

    @Test
    fun characterLibraryInsertAndUpdateAcrossProjects() {
        val ctx = RuntimeEnvironment.getApplication()
        val chars = ProjectRepository(ctx, "characters")
        val ch = Puppet.newCharacterProject("Awa")
        val chFile = chars.create(ch)
        assertEquals(chFile, chars.findCharacter(ch.characterId!!))
        // Projet 16:9 : le personnage (fiche 9:16) est mis à l'échelle et centré
        val e = Editor(Project.createDefault("Film", 1920, 1080))
        val root = e.insertCharacter(chars.load(chFile), "Awa")
        assertTrue(root.characterRoot)
        val parts = e.project.layers.filter { it.sourceCharacter == ch.characterId && !it.characterRoot }
        assertEquals(ch.layers.size, parts.size)
        assertTrue(parts.all { e.project.isDescendant(it, root) })
        val k = 1080f / 1920f
        val hand = parts.first { it.name == "Main G" }
        val srcHand = ch.layers.first { it.name == "Main G" }
        val m = Matrix()
        val pt = floatArrayOf(srcHand.pivotX!!, srcHand.pivotY!!)
        e.project.layerMatrix(hand, 0, m).mapPoints(pt)
        assertEquals(k * (srcHand.pivotX!! - 540f) + 960f, pt[0], 0.5f)
        assertEquals(k * (srcHand.pivotY!! - 960f) + 540f, pt[1], 0.5f)
        // Animer dans le projet
        hand.transforms[5] = Transform(rotation = 30f)
        // Modifier la fiche : nouveau trait sur la tête, limite plus stricte, nouvelle partie « Chapeau »
        val ch2 = chars.load(chFile)
        val tete2 = ch2.layers.first { it.name == "Tête" }
        tete2.drawings[0]!!.strokes.add(Stroke(ShapeKind.RECT, floatArrayOf(500f, 100f, 580f, 140f), null, Color.BLACK, 3f, Color.YELLOW))
        ch2.layers.first { it.name == "Main G" }.apply { rotMin = -20f; rotMax = 20f }
        ch2.layers.add(Layer("Chapeau").also { it.parentId = tete2.id; it.drawings[0] = Drawing("1", mutableListOf(Stroke(ShapeKind.ELLIPSE, floatArrayOf(480f, 40f, 600f, 90f), null, Color.BLACK, 3f, Color.RED))) })
        chars.save(ch2, chFile)
        val (up, add) = e.updateCharacter(chars.load(chars.findCharacter(ch.characterId!!)!!))
        assertEquals(ch.layers.size, up)
        assertEquals(1, add)
        val tete = e.project.layers.first { it.name == "Tête" && it.sourceCharacter == ch.characterId }
        assertTrue(tete.drawingAt(0)!!.strokes.any { it.fillColor == Color.YELLOW })
        val hat = e.project.layers.first { it.name == "Chapeau" }
        assertEquals(tete.id, hat.parentId)
        assertEquals(20f, hand.transforms[5]!!.rotation, 0.01f)   // animation conservée, ramenée dans la nouvelle limite
        // Un autre projet utilise le même personnage
        val e2 = Editor(Project.createDefault("Spot", 1080, 1920))
        e2.insertCharacter(chars.load(chFile), "Awa")
        assertTrue(e2.project.layers.any { it.name == "Chapeau" })
        val out = FrameRenderer.render(e.project, 0, 960, 540, transparent = false)
        save(out, "character_in_project.png")
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun homeShowsCharacters() {
        val ctx = RuntimeEnvironment.getApplication()
        ProjectRepository(ctx, "characters").create(Puppet.newCharacterProject("Awa"))
        ProjectRepository(ctx, "characters").create(Puppet.newCharacterProject("Moussa"))
        val a = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        repeat(40) { Thread.sleep(50); shadowOf(Looper.getMainLooper()).idle() }
        val root = a.window.decorView
        assertNotNull(findText(root, "🧍 Mes personnages  (5)"))   // 3 stickmen fournis + 2 créés
        val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b))
        save(b, "home_characters.png")
    }

    // ------------------------------------------------------------------ Outils de test

    private fun <T : View> find(v: View, cls: Class<T>): T? {
        if (cls.isInstance(v)) return cls.cast(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), cls)?.let { return it }
        return null
    }

    private fun findText(v: View, prefix: String): TextView? {
        if (v is TextView && v.text.toString().startsWith(prefix)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findText(v.getChildAt(i), prefix)?.let { return it }
        return null
    }

    private fun findClickable(v: View, prefix: String): View? {
        val t = (v as? TextView)?.text?.toString() ?: ""
        if (v.isClickable && (t.startsWith(prefix) || v.contentDescription?.toString()?.startsWith(prefix) == true)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findClickable(v.getChildAt(i), prefix)?.let { return it }
        return null
    }

    private fun click(root: View, prefix: String) {
        (findClickable(root, prefix) ?: error("Bouton introuvable : $prefix")).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun drag(v: View, x0: Float, y0: Float, x1: Float, y1: Float) {
        val t = SystemClock.uptimeMillis()
        fun ev(a: Int, x: Float, y: Float, tt: Long) { val e = MotionEvent.obtain(t, tt, a, x, y, 0); v.dispatchTouchEvent(e); e.recycle() }
        ev(MotionEvent.ACTION_DOWN, x0, y0, t)
        for (i in 1..20) ev(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 20f, y0 + (y1 - y0) * i / 20f, t + i * 16L)
        ev(MotionEvent.ACTION_UP, x1, y1, t + 400)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Suppress("unused")
    private fun same(a: Any, b: Any) = assertSame(a, b)
}
