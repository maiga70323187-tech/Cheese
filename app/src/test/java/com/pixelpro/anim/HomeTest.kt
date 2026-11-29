package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.robolectric.RuntimeEnvironment
import com.pixelpro.anim.data.ProjectRepository
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeTest {

    private fun repo() = ProjectRepository(RuntimeEnvironment.getApplication())

    private fun sample(name: String, w: Int, h: Int, color: Int): Project {
        val p = Project.createDefault(name, w, h)
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) / 4f
        p.layers[0].drawings[0]!!.strokes.add(
            Stroke(ShapeKind.ELLIPSE, floatArrayOf(cx - r, cy - r, cx + r, cy + r), null, Color.BLACK, 12f, color)
        )
        p.layers[0].drawings[0]!!.strokes.add(
            Stroke(ShapeKind.RECT, floatArrayOf(w * 0.1f, h * 0.82f, w * 0.9f, h * 0.9f), null, Color.BLACK, 10f, 0xFF6D4C41.toInt())
        )
        return p
    }

    @Test
    fun repositoryCreateRenameDuplicateImportDelete() {
        val r = repo()
        val f1 = r.create(sample("Balle", 1920, 1080, Color.RED))
        val f2 = r.create(sample("Balle", 1920, 1080, Color.BLUE))
        assertEquals("Balle.ppa", f1.name)
        assertEquals("Balle (2).ppa", f2.name)          // pas d'écrasement
        assertTrue(r.thumbFile(f1).exists())             // vignette générée

        val infos = r.list()
        assertEquals(2, infos.size)
        val i1 = infos.first { it.file == f1 }
        assertEquals(1920, i1.width)
        assertEquals(24, i1.frames)

        val renamed = r.rename(f1, "Balle rebondissante")
        assertFalse(f1.exists())
        assertEquals("Balle rebondissante", r.load(renamed).name)

        val copy = r.duplicate(renamed)
        assertEquals("Balle rebondissante copie", r.load(copy).name)

        val imported = r.import(ProjectIO.toJson(sample("Reçu", 1080, 1920, Color.GREEN)).byteInputStream())
        assertEquals(1080, r.info(imported).width)

        try {
            r.import("{\"autre\":1}".byteInputStream())
            error("un fichier invalide doit être refusé")
        } catch (e: IllegalArgumentException) {
            // attendu
        }

        r.delete(copy)
        assertFalse(copy.exists())
        assertFalse(r.thumbFile(copy).exists())
        assertEquals(3, r.list().size)
    }

    @Test
    fun oldProjectWithoutThumbnailIsIndexed() {
        val r = repo()
        val f = File(r.dir, "Ancien.ppa")
        ProjectIO.save(sample("Ancien", 1080, 1080, Color.YELLOW), f) // format v1.0 : pas de vignette
        val info = r.info(f)
        assertFalse(info.broken)
        assertNotNull(info.thumb)
        File(r.dir, "Casse.ppa").writeText("pas du json")
        assertTrue(r.list().first { it.file.name == "Casse.ppa" }.broken)
    }

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun homeScreenPortrait() = homeShot("home_portrait.png", withProjects = true)

    @Test
    @Config(qualifiers = "w840dp-h400dp-land-xhdpi")
    fun homeScreenLandscape() = homeShot("home_landscape.png", withProjects = true)

    @Test
    @Config(qualifiers = "w400dp-h840dp-port-xhdpi")
    fun homeScreenEmpty() = homeShot("home_empty.png", withProjects = false)

    private fun homeShot(name: String, withProjects: Boolean) {
        if (withProjects) {
            val r = repo()
            r.create(sample("Balle rebondissante", 1920, 1080, Color.RED))
            r.create(sample("Spot sensibilisation", 1080, 1920, 0xFF009A44.toInt()))
            r.create(sample("Logo animé", 1080, 1080, 0xFFF5A623.toInt()))
            r.create(sample("Infographie", 1080, 1350, 0xFF1E88E5.toInt()))
            r.create(sample("Générique", 1280, 720, 0xFF8E24AA.toInt()))
        }
        val a = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        // Attendre le chargement en tâche de fond (liste puis vignettes)
        repeat(30) {
            Thread.sleep(50)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val root = a.window.decorView
        val title = findText(root, "Mes projets")
        assertNotNull(title)
        if (withProjects) assertTrue(title!!.text.contains("(5)"))
        else assertNotNull(findText(root, "Aucun projet"))
        val b = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b))
        File("build/screens").apply { mkdirs() }.resolve(name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun findText(v: View, prefix: String): TextView? {
        if (v is TextView && v.text.toString().startsWith(prefix)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findText(v.getChildAt(i), prefix)?.let { return it }
        return null
    }
}
