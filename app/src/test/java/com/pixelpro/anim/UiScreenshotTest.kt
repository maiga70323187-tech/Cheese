package com.pixelpro.anim

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.pixelpro.anim.ui.CanvasView
import com.pixelpro.anim.ui.TimelineView
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/** Parcours utilisateur simulé + captures d'écran de l'interface (rendu natif Robolectric). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiScreenshotTest {

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun portraitWorkflow() = runWorkflow("ui_portrait.png")

    @Test
    @Config(qualifiers = "w840dp-h400dp-land-xhdpi")
    fun landscapeWorkflow() = runWorkflow("ui_landscape.png")

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun harmonyToolsWorkflow() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        idle()
        val root = a.window.decorView
        val cv = find(root, CanvasView::class.java)!!
        val w = cv.width.toFloat()
        val h = cv.height.toFloat()
        val e = a.editor
        // Premier affichage (sur téléphone, la feuille est toujours affichée avant le premier toucher)
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        // Symétrie verticale, axe déplacé : un visage en miroir
        e.symmetry = 1
        e.symAxisEdit = true
        drag(cv, w * 0.5f, h * 0.5f, w * 0.45f, h * 0.5f)
        e.symAxisEdit = false
        e.brushSize = 10f
        circle(cv, w * 0.33f, h * 0.45f, w * 0.05f)
        drag(cv, w * 0.30f, h * 0.56f, w * 0.40f, h * 0.58f)
        // Opacité à la pression (vitesse du doigt) : trait qui s'éclaircit en allant vite
        e.symmetry = 0
        e.pressureFx = com.pixelpro.anim.model.PressureFx.OPACITY
        e.speedPressure = true
        e.color = 0xFF1F6FEB.toInt()
        drag(cv, w * 0.12f, h * 0.62f, w * 0.88f, h * 0.62f)
        e.symmetry = 1
        e.symAxisEdit = true
        e.notifyChanged()
        // Vue de référence (palette du projet)
        val show = MainActivity::class.java.getDeclaredMethod("showReference", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        show.invoke(a, true)
        find(root, com.pixelpro.anim.ui.ReferenceView::class.java)!!.mode = 1
        idle()
        snapshot(a, "ui_harmony_tools.png")
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun v29Workflow() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        idle()
        val root = a.window.decorView
        val cv = find(root, CanvasView::class.java)!!
        val w = cv.width.toFloat()
        val h = cv.height.toFloat()
        val e = a.editor
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        // 1. Axe de symétrie incliné : une aile en miroir
        e.tool = com.pixelpro.anim.editor.Tool.BRUSH
        e.symmetry = 1
        e.setSymmetryAngle(30f)
        e.brushSize = 9f
        e.color = 0xFF14213D.toInt()
        drag(cv, w * 0.55f, h * 0.45f, w * 0.80f, h * 0.40f)
        drag(cv, w * 0.55f, h * 0.50f, w * 0.85f, h * 0.52f)
        e.color = 0xFF1F6FEB.toInt()
        circle(cv, w * 0.68f, h * 0.47f, w * 0.03f)
        e.symAxisEdit = true
        e.notifyChanged(); idle()
        snapshot(a, "ui_v29_symmetry.png")
        // 2. Pinceau à grain, enveloppe et étalonnage visible dans l'éditeur
        e.symAxisEdit = false; e.symmetry = 0; e.setSymmetryAngle(0f)
        e.layer!!.drawingAt(0)!!.strokes.clear()
        e.brushStyle = com.pixelpro.anim.model.BrushStyle.SCATTER
        e.brushScatter = 0.25f; e.brushStamps = 2; e.brushSize = 110f
        e.brushGrain = "@craie"; e.color = 0xFF2E7D32.toInt()
        drag(cv, w * 0.12f, h * 0.42f, w * 0.88f, h * 0.42f)
        e.brushGrain = "@fusain"; e.color = 0xFF14213D.toInt()
        drag(cv, w * 0.12f, h * 0.49f, w * 0.88f, h * 0.49f)
        e.brushStyle = com.pixelpro.anim.model.BrushStyle.SMOOTH
        val p = e.project
        val d = e.drawingForEdit()!!
        d.strokes.add(com.pixelpro.anim.model.Stroke(com.pixelpro.anim.model.ShapeKind.RECT,
            floatArrayOf(p.width * 0.3f, p.height * 0.62f, p.width * 0.7f, p.height * 0.9f), null, 0xFF14213D.toInt(), 6f, fillColor = 0xFFFFB300.toInt()))
        e.tool = com.pixelpro.anim.editor.Tool.SELECT
        e.setSelection(listOf(d.strokes.size - 1))
        e.beginEnvelope()
        val env = e.envelope!!
        e.moveEnvelopePoint(4, env.points[8], env.points[9] - p.height * 0.12f)
        e.moveEnvelopePoint(1, env.points[2], env.points[3] - p.height * 0.08f)
        p.grade = com.pixelpro.anim.model.ColorGrade(temperature = 0.6f, saturation = 1.2f, contrast = 0.3f)
        e.notifyChanged(); idle()
        snapshot(a, "ui_v29_envelope.png")
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun v30Workflow() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        idle()
        val root = a.window.decorView
        val cv = find(root, CanvasView::class.java)!!
        val e = a.editor
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        val p = e.project
        val W = p.width.toFloat(); val H = p.height.toFloat()
        // Un bras (forme pleine cerclée) plié par un déformeur courbe animé
        val d = e.drawingForEdit()!!
        d.strokes.add(com.pixelpro.anim.model.Stroke(com.pixelpro.anim.model.ShapeKind.RECT,
            floatArrayOf(W * 0.15f, H * 0.46f, W * 0.85f, H * 0.56f), null, 0xFF14213D.toInt(), 6f, fillColor = 0xFFFFB300.toInt()))
        d.strokes.add(com.pixelpro.anim.model.Stroke(com.pixelpro.anim.model.ShapeKind.ELLIPSE,
            floatArrayOf(W * 0.47f, H * 0.47f, W * 0.53f, H * 0.55f), null, 0xFF1F6FEB.toInt(), 5f))
        e.tool = com.pixelpro.anim.editor.Tool.TRANSFORM
        assertTrue(e.createDeformer(com.pixelpro.anim.model.Deformer.CURVE))
        val def = e.layer!!.deformer!!
        e.checkpoint()
        e.moveDeformerPoint(1, def.rest[2], def.rest[3] - H * 0.22f)
        e.moveDeformerPoint(2, def.rest[4], def.rest[5] - H * 0.22f)
        e.onionOutline = true
        e.notifyChanged(); idle()
        snapshot(a, "ui_v30_rig.png")
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun v31Workflow() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        idle()
        val root = a.window.decorView
        val cv = find(root, CanvasView::class.java)!!
        val e = a.editor
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        val p = e.project
        // Modèle à calquer : un personnage simple en couleurs (image de test)
        val m = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        Canvas(m).apply {
            drawColor(android.graphics.Color.WHITE)
            val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            pt.color = 0xFFFF8A65.toInt(); drawCircle(200f, 150f, 90f, pt)
            pt.color = 0xFF26C6DA.toInt(); drawRect(130f, 240f, 270f, 400f, pt)
            pt.color = 0xFF5D1A1A.toInt(); drawArc(110f, 50f, 290f, 200f, 180f, 180f, true, pt)
            pt.color = android.graphics.Color.BLACK; drawCircle(170f, 150f, 10f, pt); drawCircle(230f, 150f, 10f, pt)
        }
        e.addTracingImage(m, com.pixelpro.anim.model.ProjectIO.encodeBitmap(m))
        // Encrage par-dessus (contour du visage)
        val d = e.drawingForEdit()!!
        val r = minOf(p.width, p.height) / 400f
        val ox = (p.width - 400 * r) / 2f; val oy = (p.height - 400 * r) / 2f
        val pts = FloatArray(42) { i -> val k = i / 2; val ang = k / 20.0 * Math.PI * 2; if (i % 2 == 0) (ox + (200 + 90 * cos(ang)) * r).toFloat() else (oy + (150 + 90 * sin(ang)) * r).toFloat() }
        d.strokes.add(com.pixelpro.anim.model.Stroke(com.pixelpro.anim.model.ShapeKind.FREEHAND, pts, null, 0xFF14213D.toInt(), 5f))
        e.notifyChanged(); idle()
        snapshot(a, "ui_v31_tracing.png")
        // Zoom 1 600 % sur l'œil : pixels nets, grille des pixels, crayon pixel
        e.brushStyle = com.pixelpro.anim.model.BrushStyle.PIXEL
        e.brushSize = 1f
        val eye = floatArrayOf(ox + 170 * r, oy + 150 * r)
        d.strokes.add(com.pixelpro.anim.model.Stroke(com.pixelpro.anim.model.ShapeKind.FREEHAND,
            floatArrayOf(kotlin.math.floor(eye[0]) - 7.5f, kotlin.math.floor(eye[1]) + 9.5f, kotlin.math.floor(eye[0]) + 6.5f, kotlin.math.floor(eye[1]) + 4.5f),
            null, 0xFFE53935.toInt(), 1f, style = com.pixelpro.anim.model.BrushStyle.PIXEL))
        e.notifyChanged(); idle()
        cv.zoomTo(1f)
        val vm = CanvasView::class.java.getDeclaredField("viewM").apply { isAccessible = true }.get(cv) as android.graphics.Matrix
        val q = eye.copyOf(); vm.mapPoints(q)
        vm.postTranslate(cv.width / 2f - q[0], cv.height / 2f - q[1])
        cv.zoomTo(16f)
        idle()
        snapshot(a, "ui_v31_pixel.png")
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun v32Workflow() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        idle()
        val e = a.editor
        val cv = find(a.window.decorView, CanvasView::class.java)!!
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        // Image de test : personnage simple en couleurs avec contours fins, sur fond blanc
        val m = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        Canvas(m).apply {
            drawColor(android.graphics.Color.WHITE)
            val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            fun shape(col: Int, f: (android.graphics.Paint) -> Unit) {
                pt.style = android.graphics.Paint.Style.FILL; pt.color = col; f(pt)
                pt.style = android.graphics.Paint.Style.STROKE; pt.strokeWidth = 4f; pt.color = 0xFF3E2723.toInt(); f(pt)
            }
            shape(0xFF26C6DA.toInt()) { drawRoundRect(200f, 330f, 400f, 560f, 40f, 40f, it) }
            shape(0xFFFF8A65.toInt()) { drawCircle(300f, 220f, 120f, it) }
            shape(0xFF5D1A1A.toInt()) { drawArc(170f, 90f, 430f, 260f, 180f, 180f, true, it) }
            shape(android.graphics.Color.WHITE) { drawOval(240f, 200f, 285f, 250f, it); drawOval(315f, 200f, 360f, 250f, it) }
            pt.style = android.graphics.Paint.Style.FILL; pt.color = 0xFF212121.toInt(); drawCircle(265f, 228f, 10f, pt); drawCircle(335f, 228f, 10f, pt)
            pt.style = android.graphics.Paint.Style.STROKE; pt.strokeWidth = 4f; pt.color = 0xFF6D2B12.toInt()
            drawArc(255f, 255f, 345f, 305f, 20f, 140f, false, pt)
        }
        val p = e.project
        val rect = com.pixelpro.anim.engine.Renderer().imageRect(m, p, android.graphics.RectF())
        val strokes = com.pixelpro.anim.engine.AutoTrace.trace(m, rect)
        e.addAutoTraced(m, com.pixelpro.anim.model.ProjectIO.encodeBitmap(m), strokes, keepModel = false)
        idle()
        snapshot(a, "ui_v32_autotrace.png")
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun v34Workflow() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        idle()
        val e = a.editor
        val cv = find(a.window.decorView, CanvasView::class.java)!!
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        val img = com.pixelpro.anim.model.Layer("Image importée", com.pixelpro.anim.model.LayerType.IMAGE)
        img.image = TestCharacters.front()
        img.imageData = com.pixelpro.anim.model.ProjectIO.encodeBitmap(img.image!!)
        e.project.layers.add(img)
        e.selectLayer(e.project.layers.size - 1)
        e.tool = com.pixelpro.anim.editor.Tool.ERASER
        e.eraserColor = true
        e.color = TestCharacters.SHIRT
        e.eraseActiveColor()
        idle()
        snapshot(a, "ui_v34_color_eraser.png")
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun v33Workflow() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        idle()
        val e = a.editor
        val cv = find(a.window.decorView, CanvasView::class.java)!!
        cv.draw(Canvas(Bitmap.createBitmap(cv.width, cv.height, Bitmap.Config.ARGB_8888)))
        val img = TestCharacters.front()
        val res = com.pixelpro.anim.engine.AutoRig.build(img, e.project.width, e.project.height)!!
        e.addRig(res, img, com.pixelpro.anim.model.ProjectIO.encodeBitmap(img), keepModel = false)
        e.selectLayer(e.project.layers.indexOfFirst { it.name == "Avant-bras G" })
        idle()
        snapshot(a, "ui_v33_rig_pose.png")
        e.setFrame(0)
        e.applyRigAnimations(res.root, listOf(com.pixelpro.anim.engine.RigAnimations.Anim.WAVE,
            com.pixelpro.anim.engine.RigAnimations.Anim.BLINK, com.pixelpro.anim.engine.RigAnimations.Anim.TALK))
        e.setFrame(10)
        idle()
        snapshot(a, "ui_v33_rig_anim.png")
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun advancedWorkflow() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss()
        idle()
        val root = a.window.decorView
        val cv = find(root, CanvasView::class.java)!!
        val w = cv.width.toFloat()
        val h = cv.height.toFloat()
        // Rectangle coupé en deux par une ligne, puis peinture de la zone de gauche (multi-traits)
        shape(root, "Rectangle")
        drag(cv, w * 0.15f, h * 0.38f, w * 0.85f, h * 0.62f)
        shape(root, "Ligne")
        drag(cv, w * 0.5f, h * 0.30f, w * 0.5f, h * 0.70f)
        click(root, "Remplir")
        tap(cv, w * 0.3f, h * 0.5f)
        val d = a.editor.layer!!.drawingAt(0)!!
        assertTrue("zone peinte attendue", d.strokes.any { it.kind == com.pixelpro.anim.model.ShapeKind.REGION })
        // Texte
        click(root, "Texte")
        tap(cv, w * 0.2f, h * 0.33f)
        val dlg = ShadowDialog.getLatestDialog() as android.app.AlertDialog
        find(dlg.window!!.decorView, android.widget.EditText::class.java)!!.setText("PixelPro")
        dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertTrue(d.strokes.any { it.text == "PixelPro" })
        // Particules (neige) + caméra
        click(root, "Menu")
        clickInDialog("Particules")
        shadowOf(ShadowDialog.getLatestDialog() as android.app.AlertDialog).clickOnItem(1)
        idle()
        assertTrue(a.editor.project.layers.any { it.type == com.pixelpro.anim.model.LayerType.PARTICLES })
        click(root, "Menu")
        clickInDialog("Caméra")
        assertNotNull(a.editor.project.camera)
        // Sélection au lasso sur le calque de dessin
        a.editor.selectLayer(0)
        click(root, "Sélection")
        val t = SystemClock.uptimeMillis()
        val pts = listOf(0.1f to 0.25f, 0.9f to 0.25f, 0.9f to 0.75f, 0.1f to 0.75f, 0.1f to 0.26f)
        ev(cv, MotionEvent.ACTION_DOWN, w * pts[0].first, h * pts[0].second, t, t)
        var k = 1
        for ((x, y) in pts.drop(1)) for (i in 1..8) {
            val (px, py) = pts[pts.indexOf(x to y) - 1]
            ev(cv, MotionEvent.ACTION_MOVE, w * (px + (x - px) * i / 8f), h * (py + (y - py) * i / 8f), t, t + 16L * k++)
        }
        ev(cv, MotionEvent.ACTION_UP, w * 0.1f, h * 0.26f, t, t + 16L * k)
        idle()
        assertTrue("sélection attendue", a.editor.hasSelection())
        assertNotNull(findText(root, "↔ Miroir"))
        snapshot(a, "ui_advanced.png")
    }

    private fun runWorkflow(shot: String) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowDialog.getLatestDialog()?.dismiss() // aide du premier lancement
        idle()
        val root = a.window.decorView
        val cv = find(root, CanvasView::class.java)
        val tl = find(root, TimelineView::class.java)
        assertNotNull(cv); assertNotNull(tl)
        cv!!

        val w = cv.width.toFloat()
        val h = cv.height.toFloat()
        val cx = w / 2f
        val cy = h / 2f

        // 1. Pinceau : un cercle à main levée (balle)
        circle(cv, cx - w * 0.25f, cy, h * 0.12f)
        // 2. Remplir l'intérieur
        click(root, "Remplir")
        tap(cv, cx - w * 0.25f, cy)
        // 3. Rectangle (sol)
        shape(root, "Rectangle")
        drag(cv, w * 0.12f, h * 0.72f, w * 0.88f, h * 0.80f)
        // 4. Image suivante en duplication puis déplacement de la balle (gomme + redessin)
        click(root, "Dupliquer l'image")
        click(root, "Pinceau")
        circle(cv, cx, cy - h * 0.12f, h * 0.12f)
        click(root, "Dupliquer l'image")
        circle(cv, cx + w * 0.22f, cy, h * 0.12f)
        // 5. Nouveau calque + ligne
        click(root, "Menu")
        clickInDialog("Nouveau calque")
        shape(root, "Ligne")
        drag(cv, w * 0.15f, h * 0.2f, w * 0.85f, h * 0.25f)
        idle()
        snapshot(a, shot)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun <T : View> find(v: View, cls: Class<T>): T? {
        if (cls.isInstance(v)) return cls.cast(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), cls)?.let { return it }
        return null
    }

    private fun findClickable(v: View, prefix: String): View? {
        val t = (v as? TextView)?.text?.toString() ?: ""
        if (v.isClickable && v.visibility == View.VISIBLE && (t.startsWith(prefix) || v.contentDescription?.toString()?.startsWith(prefix) == true)) return v
        if (v is ViewGroup && v.visibility == View.VISIBLE) for (i in 0 until v.childCount) findClickable(v.getChildAt(i), prefix)?.let { return it }
        return null
    }

    /** Choisit une forme : directement dans la pastille si elle est affichée, sinon via le bouton Formes. */
    private fun shape(root: View, name: String) {
        if (findClickable(root, name) == null) click(root, "Formes")
        click(root, name)
    }

    private fun clickInDialog(prefix: String) {
        val d = ShadowDialog.getLatestDialog() ?: error("Aucun panneau ouvert")
        (findClickable(d.window!!.decorView, prefix) ?: error("Entrée introuvable : $prefix")).performClick()
        idle()
    }

    private fun findText(v: View, prefix: String): TextView? {
        if (v is TextView && v.text.toString().startsWith(prefix)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findText(v.getChildAt(i), prefix)?.let { return it }
        return null
    }

    private fun click(root: View, prefix: String) {
        val b = findClickable(root, prefix) ?: error("Bouton introuvable : $prefix")
        b.performClick()
        idle()
    }

    private fun ev(v: View, action: Int, x: Float, y: Float, t0: Long, t: Long) {
        val e = MotionEvent.obtain(t0, t, action, x, y, 0)
        v.dispatchTouchEvent(e)
        e.recycle()
    }

    private fun tap(v: View, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis()
        ev(v, MotionEvent.ACTION_DOWN, x, y, t, t)
        ev(v, MotionEvent.ACTION_UP, x, y, t, t + 40)
        idle()
    }

    private fun drag(v: View, x0: Float, y0: Float, x1: Float, y1: Float) {
        val t = SystemClock.uptimeMillis()
        ev(v, MotionEvent.ACTION_DOWN, x0, y0, t, t)
        for (i in 1..20) {
            val k = i / 20f
            ev(v, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * k, y0 + (y1 - y0) * k, t, t + i * 16L)
        }
        ev(v, MotionEvent.ACTION_UP, x1, y1, t, t + 400)
        idle()
    }

    private fun circle(v: View, cx: Float, cy: Float, r: Float) {
        val t = SystemClock.uptimeMillis()
        ev(v, MotionEvent.ACTION_DOWN, cx + r, cy, t, t)
        for (i in 1..48) {
            val a = 2 * Math.PI * i / 48
            ev(v, MotionEvent.ACTION_MOVE, cx + r * cos(a).toFloat(), cy + r * sin(a).toFloat(), t, t + i * 12L)
        }
        ev(v, MotionEvent.ACTION_UP, cx + r, cy, t, t + 700)
        idle()
    }

    private fun snapshot(a: Activity, name: String) {
        val root = a.window.decorView
        find(root, com.pixelpro.anim.ui.FrameStripView::class.java)?.renderNow()
        val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b))
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
