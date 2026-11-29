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
        click(root, "🪣")
        tap(cv, cx - w * 0.25f, cy)
        // 3. Rectangle (sol)
        click(root, "▭")
        drag(cv, w * 0.12f, h * 0.72f, w * 0.88f, h * 0.80f)
        // 4. Image suivante en duplication puis déplacement de la balle (gomme + redessin)
        click(root, "⧉")
        click(root, "✏️")
        circle(cv, cx, cy - h * 0.12f, h * 0.12f)
        click(root, "⧉")
        circle(cv, cx + w * 0.22f, cy, h * 0.12f)
        // 5. Nouveau calque + ligne
        click(root, "＋ Calque")
        click(root, "╱")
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

    private fun findText(v: View, prefix: String): TextView? {
        if (v is TextView && v.text.toString().startsWith(prefix)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findText(v.getChildAt(i), prefix)?.let { return it }
        return null
    }

    private fun click(root: View, prefix: String) {
        val b = findText(root, prefix) ?: error("Bouton introuvable : $prefix")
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
        val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b))
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
