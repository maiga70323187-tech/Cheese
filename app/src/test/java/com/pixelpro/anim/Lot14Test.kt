package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.AutoRig
import com.pixelpro.anim.engine.AutoTrace
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.engine.RigAnimations
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.Transform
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
import kotlin.math.abs

/** Lot 14 : rig automatique depuis une image, animations toutes faites, mode Poser. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h840dp-port-xhdpi")
class Lot14Test {

    private fun render(p: Project, frame: Int = 0): Bitmap =
        Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888).also { Renderer().renderFrame(Canvas(it), p, frame, Renderer.Options()) }

    private fun rigProject(): Pair<Project, AutoRig.Result> {
        val res = AutoRig.build(TestCharacters.front(), 1080, 1920)!!
        val p = Project("t", 1080, 1920)
        p.layers.addAll(res.layers)
        return p to res
    }

    private fun Project.named(n: String) = layers.first { it.name == n }

    @Test
    fun detectsEveryBodyPartWithJointsInAnatomicalOrder() {
        val pr = AutoTrace.preset(1)
        val a = AutoTrace.analyse(TestCharacters.front(), pr.res, pr.k, pr.minArea, true)
        val b = AutoRig.detect(a)!!
        for (k in 0 until AutoRig.PARTS) assertTrue("partie ${AutoRig.NAMES[k]}", b.has(k))
        val pv = b.pivot
        val cx = (b.bbox[0] + b.bbox[2]) / 2f
        // Haut → bas : tête, cou, épaules, taille, hanches, genoux, chevilles
        assertTrue(pv[AutoRig.HEAD]!!.y < pv[AutoRig.NECK]!!.y)
        assertTrue(pv[AutoRig.NECK]!!.y <= pv[AutoRig.ARM_G]!!.y + 0.03f * a.h)
        assertTrue(pv[AutoRig.ARM_G]!!.y < pv[AutoRig.TORSO]!!.y)
        assertTrue(pv[AutoRig.TORSO]!!.y < pv[AutoRig.THIGH_G]!!.y)
        assertTrue(pv[AutoRig.THIGH_G]!!.y < pv[AutoRig.SHIN_G]!!.y)
        assertTrue(pv[AutoRig.SHIN_G]!!.y < pv[AutoRig.FOOT_G]!!.y)
        // Bras : épaule → coude → poignet, en s'éloignant du centre ; D à gauche de l'écran, G à droite
        assertTrue(pv[AutoRig.ARM_D]!!.x < cx && pv[AutoRig.ARM_G]!!.x > cx)
        assertTrue(pv[AutoRig.FORE_G]!!.x > pv[AutoRig.ARM_G]!!.x && pv[AutoRig.FORE_G]!!.y > pv[AutoRig.ARM_G]!!.y)
        assertTrue(pv[AutoRig.HAND_G]!!.y > pv[AutoRig.FORE_G]!!.y)
        assertTrue(pv[AutoRig.FORE_D]!!.x < pv[AutoRig.ARM_D]!!.x)
        assertTrue(pv[AutoRig.THIGH_D]!!.x < cx && pv[AutoRig.THIGH_G]!!.x > cx)
        // Visage : deux yeux à la même hauteur, une bouche sous les yeux
        assertEquals(2, b.eyes.size)
        assertEquals((b.eyes[0][1] + b.eyes[0][3]) / 2f, (b.eyes[1][1] + b.eyes[1][3]) / 2f, 0.02f * a.h)
        assertNotNull(b.mouth)
        assertTrue(b.mouth!![1] > b.eyes[0][3])
        assertTrue(b.notes.isEmpty())
    }

    @Test
    fun buildsAHierarchyWithPivotsLimitsAndTheSameLookAtRest() {
        val (p, res) = rigProject()
        val names = res.layers.map { it.name }
        for (n in AutoRig.NAMES) assertTrue(n, n in names)
        assertTrue("Yeux" in names && "Bouche" in names)
        assertTrue(res.root.characterRoot)
        assertSame(res.root, res.layers.first())
        // Chaîne main → avant-bras → bras → torse → bassin → racine
        fun parent(n: String) = p.layerById(p.named(n).parentId)!!.name
        assertEquals("Avant-bras G", parent("Main G"))
        assertEquals("Bras G", parent("Avant-bras G"))
        assertEquals("Torse", parent("Bras G"))
        assertEquals("Bassin", parent("Torse"))
        assertEquals("Bassin", parent("Cuisse D"))
        assertEquals("Cou", parent("Tête"))
        assertEquals("Tête", parent("Bouche"))
        assertSame(res.root, p.layerById(p.named("Bassin").parentId))
        // Limites anatomiques : le bras G peut se lever (rotation négative), l'avant-bras plie dans un seul sens
        val arm = p.named("Bras G")
        assertTrue(arm.rotMin!! <= -140f && arm.rotMax!! >= 0f)
        val fore = p.named("Avant-bras G")
        assertTrue(fore.rotMin!! < -100f && fore.rotMax!! <= 10f)
        // Bras et jambes devant / derrière : jambes avant le torse, bras G au premier plan
        assertTrue(names.indexOf("Cuisse G") < names.indexOf("Torse"))
        assertTrue(names.indexOf("Bras G") > names.indexOf("Tête"))
        // Bouche : 8 formes, yeux : ouverts / fermés
        assertTrue(p.named("Bouche").pool().map { it.name }.containsAll(listOf("A", "B", "C", "D", "E", "F", "G", "X")))
        assertTrue(p.named("Yeux").pool().any { it.name == "fermés" })

        // Au repos, le personnage riggé ressemble à l'image d'origine (même silhouette)
        val rest = render(p)
        val img = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        Canvas(img).apply {
            drawColor(Color.WHITE)
            val src = TestCharacters.front()
            drawBitmap(src, null, res.imageRect, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        }
        var diff = 0; var fg = 0
        for (y in 0 until 1920 step 4) for (x in 0 until 1080 step 4) {
            val a = rest.getPixel(x, y); val b = img.getPixel(x, y)
            val bgA = Color.alpha(a) < 128 || (Color.red(a) > 240 && Color.green(a) > 240 && Color.blue(a) > 240)
            val bgB = Color.red(b) > 240 && Color.green(b) > 240 && Color.blue(b) > 240
            if (!bgB) fg++
            if (bgA != bgB) diff++
        }
        assertTrue("silhouette fidèle : $diff / $fg", diff < fg * 0.06f)
    }

    @Test
    fun aRotatedArmLeavesNoHoleAtTheShoulder() {
        val (p, _) = rigProject()
        val arm = p.named("Bras G")
        arm.transforms[1] = arm.clampRotation(Transform(rotation = -60f))
        p.frameCount = 2
        val bmp = render(p, 1)
        // Le pivot de l'épaule (et un petit disque autour) reste couvert : pas de trou à l'articulation
        val px = arm.pivotX!!.toInt(); val py = arm.pivotY!!.toInt()
        var holes = 0
        for (dy in -12..12 step 4) for (dx in -12..12 step 4) {
            val c = bmp.getPixel(px + dx, py + dy)
            if (Color.alpha(c) < 128 || (Color.red(c) > 245 && Color.green(c) > 245 && Color.blue(c) > 245)) holes++
        }
        assertEquals(0, holes)
        // Le bras a bien bougé : la main n'est plus au même endroit
        val m = Matrix(); p.worldMatrix(p.named("Main G"), 1, m)
        val q = floatArrayOf(p.named("Main G").pivotX!!, p.named("Main G").pivotY!!); m.mapPoints(q)
        assertTrue(abs(q[1] - p.named("Main G").pivotY!!) > 50f)
    }

    @Test
    fun readyAnimationsKeyTheRightMembersWithinLimits() {
        val (p, res) = rigProject()
        val members = RigAnimations.members(p, res.root)
        val list = RigAnimations.available(members)
        assertEquals(RigAnimations.Anim.values().toList(), list)
        for (a in list) {
            val end = RigAnimations.apply(p, members, a, 0)
            assertTrue(end >= 23)
        }
        assertTrue(p.frameCount >= 25)
        // Toutes les clés respectent les limites anatomiques
        for (l in members) for (t in l.transforms.values) {
            l.rotMin?.let { assertTrue("${l.name} ${t.rotation}", t.rotation >= it - 1e-3f) }
            l.rotMax?.let { assertTrue("${l.name} ${t.rotation}", t.rotation <= it + 1e-3f) }
        }
        // Clignement : yeux fermés vers l'image 10 ; parler : la bouche change de forme
        val eyes = p.named("Yeux")
        assertEquals("fermés", eyes.drawingAt(10)!!.name)
        assertEquals("ouverts", eyes.drawingAt(0)!!.name)
        val mouth = p.named("Bouche")
        assertTrue((0..20).map { mouth.drawingAt(it)!!.name }.toSet().size >= 4)
        // Saluer (appliqué avant Danser, même membres) : vérifier à part
        val (p2, r2) = rigProject()
        RigAnimations.apply(p2, RigAnimations.members(p2, r2.root), RigAnimations.Anim.WAVE, 0)
        assertTrue(p2.named("Bras G").transformAt(12).rotation < -90f)
        assertEquals(0f, p2.named("Bras G").transformAt(24).rotation, 1e-3f)
        // Remise au repos
        RigAnimations.reset(members)
        assertTrue(members.all { it.transforms.isEmpty() })
        assertEquals(1, eyes.drawings.size)
    }

    @Test
    fun editorAddsTheRigPoseModeRotatesALimbAndUndoWorks() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        val e = a.editor
        val p = e.project
        val before = p.layers.size
        val res = AutoRig.build(TestCharacters.front(), p.width, p.height)!!
        e.addRig(res, TestCharacters.front(), "data", keepModel = false)
        assertEquals(before + res.layers.size + 1, p.layers.size)
        val guide = p.layers[0]
        assertTrue(guide.guide && guide.locked && !guide.visible)
        assertEquals(Tool.TRANSFORM, e.tool)
        assertTrue(e.poseMode)
        assertSame(res.root, e.characterRoots().first())

        // Geste « Poser » : toucher la main G puis tourner autour de l'épaule
        val cv = find(a.window.decorView)
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        val vm = com.pixelpro.anim.ui.CanvasView::class.java.getDeclaredField("viewM").apply { isAccessible = true }.get(cv) as Matrix
        val fore = p.named("Avant-bras G")
        val sh = floatArrayOf(fore.pivotX!!, fore.pivotY!!)
        val wr = floatArrayOf(p.named("Main G").pivotX!!, p.named("Main G").pivotY!!)
        // Point au milieu de l'avant-bras (sur le dessin)
        val q = floatArrayOf((sh[0] + wr[0]) / 2, (sh[1] + wr[1]) / 2)
        vm.mapPoints(q); vm.mapPoints(sh)
        // Glisser en tournant de ~40° autour du coude (sens anti-horaire à l'écran = négatif)
        val ang = Math.toRadians(-40.0)
        val dx = q[0] - sh[0]; val dy = q[1] - sh[1]
        val q2 = floatArrayOf(sh[0] + (dx * Math.cos(ang) - dy * Math.sin(ang)).toFloat(), sh[1] + (dx * Math.sin(ang) + dy * Math.cos(ang)).toFloat())
        val t = android.os.SystemClock.uptimeMillis()
        fun ev(act: Int, x: Float, y: Float) { val m = android.view.MotionEvent.obtain(t, t + 10, act, x, y, 0); cv.dispatchTouchEvent(m); m.recycle() }
        ev(android.view.MotionEvent.ACTION_DOWN, q[0], q[1])
        for (k in 1..8) {
            val f = k / 8f
            ev(android.view.MotionEvent.ACTION_MOVE, q[0] + (q2[0] - q[0]) * f, q[1] + (q2[1] - q[1]) * f)
        }
        ev(android.view.MotionEvent.ACTION_UP, q2[0], q2[1])
        assertSame("le membre touché est sélectionné", fore, e.layer)
        val rot = fore.transformAt(e.frame).rotation
        assertTrue("rotation $rot", rot < -15f && rot >= fore.rotMin!!)
        // Limite : on ne peut pas plier le coude à l'envers
        e.poseRotate(fore, 90f)
        assertEquals(fore.rotMax!!, fore.transformAt(e.frame).rotation, 1e-3f)

        // Animations depuis l'éditeur, puis annulation
        val end = e.applyRigAnimations(res.root, listOf(RigAnimations.Anim.WAVE, RigAnimations.Anim.BLINK))
        assertTrue(end >= 23 && p.frameCount > end)
        e.undo()
        assertNull(e.project.layers.firstOrNull { it.name == "Yeux" }?.drawings?.get(10))
        e.undo(); e.undo()
        e.undo()
        assertEquals(before, e.project.layers.size)
    }

    @Test
    fun savesAndReloadsTheRig() {
        val (p, _) = rigProject()
        val q = ProjectIO.fromJson(ProjectIO.toJson(p))
        assertEquals(p.layers.map { it.name }, q.layers.map { it.name })
        val a = q.layers.first { it.name == "Bras G" }
        assertEquals(p.named("Bras G").pivotX!!, a.pivotX!!, 0.5f)
        assertEquals(p.named("Bras G").rotMin!!, a.rotMin!!, 0.01f)
        assertTrue(q.layers.first { it.name == "Bouche" }.pool().size >= 8)
        assertFalse(q.layers.first { it.name == "Yeux" }.pool().none { it.name == "fermés" })
    }

    @Test
    fun aPhotoWithoutPlainBackgroundIsRefused() {
        val b = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        val r = java.util.Random(3)
        for (y in 0 until 400) for (x in 0 until 300) b.setPixel(x, y, Color.rgb(r.nextInt(256), r.nextInt(256), r.nextInt(256)))
        assertNull(AutoRig.build(b, 1080, 1920))
    }

    private fun find(v: android.view.View): com.pixelpro.anim.ui.CanvasView {
        if (v is com.pixelpro.anim.ui.CanvasView) return v
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) runCatching { return find(v.getChildAt(i)) }
        throw NoSuchElementException()
    }
}
