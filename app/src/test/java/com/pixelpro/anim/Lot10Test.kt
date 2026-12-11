package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.Envelope
import com.pixelpro.anim.engine.Grains
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.export.FileNames
import com.pixelpro.anim.model.BrushStyle
import com.pixelpro.anim.model.ColorGrade
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.ui.Theme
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
import java.text.SimpleDateFormat
import java.util.Locale

/** Lot 10 (v2.9) : axe de symétrie incliné, étalonnage en direct, enveloppe, noms de fichiers, grains de pinceau. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-port-xhdpi")
class Lot10Test {

    private fun activity(): MainActivity {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        return a
    }

    private fun find(v: android.view.View): com.pixelpro.anim.ui.CanvasView {
        if (v is com.pixelpro.anim.ui.CanvasView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) runCatching { return find(v.getChildAt(i)) }
        throw NoSuchElementException()
    }

    @Test
    fun inclinedSymmetryAxisMirrorsAcrossTheTiltedLine() {
        val a = activity()
        val e = a.editor
        val p = e.project
        e.tool = Tool.BRUSH
        e.symmetry = 1
        e.setSymmetryAngle(44.2f)
        assertEquals("aimanté à 45°", 45f, e.symAngle, 0f)
        e.setSymmetryAngle(120f)
        assertEquals("borné à 90°", 90f, e.symAngle, 0f)
        e.setSymmetryAngle(45f)
        val cx = p.width / 2f; val cy = p.height / 2f
        val cv = find(a.window.decorView)
        val s = Stroke(ShapeKind.FREEHAND, floatArrayOf(cx + 100f, cy), null, Color.BLACK, 4f)
        val out = cv.withSymmetry(s)
        assertEquals(2, out.size)
        // Axe vertical incliné de 45° : (100, 0) se reflète en (0, −100)
        assertEquals(cx, out[1].points[0], 0.05f)
        assertEquals(cy - 100f, out[1].points[1], 0.05f)
        // Double : quatre copies, la symétrie centrale ne dépend pas de l'angle
        e.symmetry = 3
        val four = cv.withSymmetry(s)
        assertEquals(4, four.size)
        assertEquals(cx - 100f, four[3].points[0], 0.05f)
        assertEquals(cy, four[3].points[1], 0.05f)
        // Angle nul : comportement d'origine
        e.symmetry = 1; e.setSymmetryAngle(0f)
        assertEquals(cx - 100f, cv.withSymmetry(s)[1].points[0], 0.05f)
    }

    @Test
    fun colourGradeIsShownLiveInTheEditorOnlyOnThePage() {
        val a = activity()
        val e = a.editor
        val p = e.project
        e.drawingForEdit()!!.strokes.add(Stroke(ShapeKind.RECT, floatArrayOf(0f, 0f, p.width.toFloat(), p.height.toFloat()), null,
            0xFFE53935.toInt(), 2f, fillColor = 0xFFE53935.toInt()))
        p.grade = ColorGrade(saturation = 0f)
        e.notifyChanged()
        val cv = find(a.window.decorView)
        fun shot(): Bitmap = Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888).also { cv.draw(Canvas(it)) }
        e.gradePreview = true; e.notifyChanged()
        val g = shot()
        val mid = g.getPixel(cv.width / 2, cv.height / 2)
        assertTrue("feuille désaturée : gris", kotlin.math.abs(Color.red(mid) - Color.green(mid)) < 6 && kotlin.math.abs(Color.red(mid) - Color.blue(mid)) < 6)
        assertEquals("le fond autour de la feuille garde sa couleur", Theme.BG, g.getPixel(2, 2))
        e.gradePreview = false; e.notifyChanged()
        val o = shot().getPixel(cv.width / 2, cv.height / 2)
        assertTrue("couleurs d'origine quand l'aperçu est coupé", Color.red(o) > Color.green(o) + 100)
    }

    @Test
    fun envelopeBendsTheSelectionSmoothlyAndCanBeReset() {
        val env = Envelope(RectF(0f, 0f, 100f, 100f))
        assertTrue(env.isIdentity)
        val o = FloatArray(2)
        env.map(30f, 70f, o, 0)
        assertEquals(30f, o[0], 1e-3f); assertEquals(70f, o[1], 1e-3f)
        env.points[9] = 90f // centre (indice 4) descendu de 40
        env.map(50f, 50f, o, 0)
        assertEquals("le centre suit à 25 %", 60f, o[1], 1e-3f)
        env.map(0f, 0f, o, 0)
        assertEquals("les coins ne bougent pas", 0f, o[1], 1e-3f)
        assertFalse(env.isIdentity)

        val a = activity()
        val e = a.editor
        val d = e.drawingForEdit()!!
        d.strokes.clear()
        d.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(100f, 300f, 500f, 300f), null, Color.BLACK, 4f))
        e.tool = Tool.SELECT
        e.setSelection(listOf(0))
        assertTrue(e.beginEnvelope())
        val ev = e.envelope!!
        e.checkpoint()
        e.moveEnvelopePoint(4, ev.points[8], ev.points[9] + 80f)
        val bent = e.layer!!.drawingAt(e.frame)!!.strokes[0]
        assertEquals("la ligne devient une courbe", ShapeKind.POLYLINE, bent.kind)
        val ys = (1 until bent.points.size step 2).map { bent.points[it] }
        assertEquals("le milieu du trait descend de 25 % du geste", 320f, ys.maxOrNull()!!, 1f)
        assertEquals("les bouts restent en place", 300f, ys.first(), 1f)
        e.resetEnvelope()
        assertEquals(ShapeKind.LINE, e.layer!!.drawingAt(e.frame)!!.strokes[0].kind)
        e.undo()
        assertEquals("annuler revient à la courbe", ShapeKind.POLYLINE, e.layer!!.drawingAt(e.frame)!!.strokes[0].kind)
        assertEquals("annuler quitte l'enveloppe", null, e.envelope)
    }

    @Test
    fun exportFileNamesFollowTheTemplate() {
        val p = Project("Mon film", 1080, 1920, 12, 24)
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE).parse("2026-12-11 14:32:05")!!
        assertEquals("Mon_film_20261211_143205", FileNames.format(FileNames.DEFAULT, p, 1, now))
        assertEquals("Mon_film_9x16_12ips_2s_v007", FileNames.format("{projet}_{format}_{ips}_{duree}_v{num}", p, 7, now))
        assertEquals("20261211_Mon_film", FileNames.format("{date}_{projet}", p, 1, now))
        assertEquals("A_B_C_1x1", FileNames.format("{projet}_{format}", Project("A/B:C", 1080, 1080), 1, now))
        assertEquals("1920x1001", FileNames.ratio(1920, 1001))
        assertEquals("16x9", FileNames.ratio(1920, 1080))
        assertEquals("modèle vide : modèle par défaut", "Mon_film_20261211_143205", FileNames.format("  ", p, 1, now))
    }

    @Test
    fun grainBrushStampsImportedOrBuiltinTextures() {
        for (id in Grains.BUILTIN.keys) {
            val m = Grains.get(id)
            assertNotNull(id, m)
            assertEquals(Grains.SIZE, m!!.width)
            val px = IntArray(Grains.SIZE * Grains.SIZE); m.getPixels(px, 0, Grains.SIZE, 0, 0, Grains.SIZE, Grains.SIZE)
            assertTrue("$id : de l'encre", px.count { Color.alpha(it) > 128 } > 40)
            assertTrue("$id : des trous", px.count { Color.alpha(it) < 20 } > 200)
        }
        // Import : sombre sur clair, ou clair sur sombre, donne le même masque
        fun picture(ink: Int, bg: Int) = Bitmap.createBitmap(200, 120, Bitmap.Config.ARGB_8888).also {
            val c = Canvas(it); c.drawColor(bg)
            c.drawCircle(100f, 60f, 40f, android.graphics.Paint().apply { color = ink })
        }
        for (pic in listOf(picture(Color.BLACK, Color.WHITE), picture(Color.WHITE, Color.BLACK))) {
            val m = Grains.normalize(pic)
            assertTrue("centre encré", Color.alpha(m.getPixel(32, 32)) > 200)
            assertTrue("bord vide", Color.alpha(m.getPixel(1, 1)) < 30)
        }
        // Rendu : le grain remplace l'empreinte ronde
        val pts = FloatArray(40) { if (it % 2 == 0) 20f + it * 4f else 100f }
        val round = Stroke(ShapeKind.FREEHAND, pts, null, Color.BLACK, 24f, style = BrushStyle.SCATTER, scatter = 0.3f, stamps = 3)
        fun render(st: Stroke) = Bitmap.createBitmap(220, 200, Bitmap.Config.ARGB_8888).also { Renderer().drawStroke(Canvas(it), st, null, 1f) }
        val chalk = render(round.copy(grain = "@craie"))
        assertTrue("le grain dépose de l'encre", (0 until 220).count { Color.alpha(chalk.getPixel(it, 100)) > 0 } > 60)
        assertFalse("rendu différent de l'empreinte ronde", chalk.sameAs(render(round)))
        assertTrue("même trait, même rendu", chalk.sameAs(render(round.copy(grain = "@craie"))))
        assertEquals("@craie", ProjectIO.strokeFromJson(ProjectIO.strokeToJson(round.copy(grain = "@craie"))).grain)

        // Grain importé : enregistré dans le projet, retrouvé au chargement, annulable
        val a = activity()
        val e = a.editor
        val id = e.addGrain(Grains.normalize(picture(Color.BLACK, Color.WHITE)))
        assertEquals(id, e.brushGrain)
        assertEquals(BrushStyle.SCATTER, e.brushStyle)
        val back = ProjectIO.fromJson(ProjectIO.toJson(e.project))
        assertTrue(back.grains.containsKey(id))
        assertTrue(Color.alpha(back.grains.getValue(id).getPixel(32, 32)) > 200)
        assertNotNull(Grains.get(id))
        assertTrue(e.project.deepCopy().grains.containsKey(id))
        e.undo()
        assertFalse(e.project.grains.containsKey(id))
    }
}
