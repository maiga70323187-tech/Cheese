package com.pixelpro.anim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.pixelpro.anim.data.Library
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.editor.Phoneme
import com.pixelpro.anim.engine.RegionFill
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.export.GifEncoder
import com.pixelpro.anim.model.AudioClip
import com.pixelpro.anim.model.BlendMode
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.ParticlePreset
import com.pixelpro.anim.model.ParticleSettings
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.Transform
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs

/** Fonctions des lots 2 et 3 du cahier des charges. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdvancedTest {

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, w: Float = 4f) =
        Stroke(ShapeKind.LINE, floatArrayOf(x0, y0, x1, y1), null, Color.BLACK, w)

    private fun rect(x0: Float, y0: Float, x1: Float, y1: Float, fill: Int? = null) =
        Stroke(ShapeKind.RECT, floatArrayOf(x0, y0, x1, y1), null, Color.BLACK, 4f, fill)

    private fun near(expected: Int, actual: Int, tol: Int = 40) =
        abs(Color.red(expected) - Color.red(actual)) < tol && abs(Color.green(expected) - Color.green(actual)) < tol &&
            abs(Color.blue(expected) - Color.blue(actual)) < tol

    private fun save(b: Bitmap, name: String) {
        File("build/screens").apply { mkdirs() }.resolve(name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---- 11 / 14 / 24 : substitution de dessins

    @Test
    fun substitutionIsSharedAndSurvivesSaveAndUndo() {
        val e = Editor(Project.createDefault())
        val l = e.layer!!
        val a = Drawing("A", mutableListOf(rect(0f, 0f, 10f, 10f)))
        l.drawings[0] = a
        e.setFrame(5)
        e.exposeDrawing(a)
        assertSame(l.drawings[0], l.drawings[5])
        // Modifier « A » modifie toutes ses expositions
        e.drawingForEdit()!!.strokes.add(rect(20f, 20f, 30f, 30f))
        assertEquals(2, l.drawings[0]!!.strokes.size)
        // Copie profonde (annulation) : le partage est conservé
        val c = e.project.deepCopy().layers[0]
        assertSame(c.drawings[0], c.drawings[5])
        // Fichier : réserve + expositions
        val q = ProjectIO.fromJson(ProjectIO.toJson(e.project)).layers[0]
        assertSame(q.drawings[0], q.drawings[5])
        assertEquals("A", q.drawings[0]!!.name)
        assertEquals(1, q.pool().size)
    }

    @Test
    fun readsVersion1Files() {
        val v1 = """{"format":"pixelpro-anim","version":1,"name":"Ancien","width":800,"height":600,"fps":12,"frameCount":10,
            "layers":[{"name":"L","type":"VECTOR","drawings":[{"f":0,"s":[{"k":"RECT","c":-16777216,"w":4,"p":"0,0,10,10"}]},{"f":4,"s":[]}],
            "transforms":[{"f":0,"tx":0,"ty":0,"r":0,"sx":1,"sy":1,"e":true}]}]}"""
        val p = ProjectIO.fromJson(v1)
        assertEquals(setOf(0, 4), p.layers[0].drawings.keys)
        assertEquals(com.pixelpro.anim.model.Interp.EASE, p.layers[0].transforms[0]!!.interp)
    }

    @Test
    fun lipSyncManualAndAutomatic() {
        val e = Editor(Project.createDefault(fps = 10))
        e.lipSync(Phoneme.D, 2)
        e.lipSync(Phoneme.A, 2)
        e.lipSync(Phoneme.D, 2)
        val l = e.layer!!
        assertSame(l.drawings[0], l.drawings[4])  // même bouche « D » réutilisée
        assertEquals("A", l.drawings[2]!!.name)
        assertEquals(6, e.frame)
        // Son synthétique : silence 0,5 s puis fort 0,5 s puis silence
        val peaks = FloatArray(150) { i -> if (i in 50 until 100) 0.9f else 0f }
        e.project.audio = AudioClip("voix", "audio/wav", "", 1500, peaks)
        val n = e.autoLipSync()
        assertTrue(n >= 2)
        assertEquals("X", l.drawingAt(1)!!.name)
        assertEquals("E", l.drawingAt(7)!!.name)
        assertEquals("X", l.drawingAt(14)!!.name)
    }

    // ---- 11 : hiérarchie, pivots ; 18 : caméra et parallaxe

    @Test
    fun hierarchyPivotAndCameraParallax() {
        val p = Project.createDefault("H", 200, 100)
        val body = p.layers[0]
        val arm = Layer("Bras").also { p.layers.add(it) }
        arm.parentId = body.id
        body.transforms[0] = Transform(tx = 30f)
        val m = Matrix()
        val pt = floatArrayOf(10f, 10f)
        p.layerMatrix(arm, 0, m).mapPoints(pt)
        assertEquals(40f, pt[0], 0.01f)       // l'enfant suit le parent

        arm.pivotX = 0f; arm.pivotY = 0f
        arm.transforms[0] = Transform(rotation = 90f)
        val q = floatArrayOf(10f, 0f)
        p.layerMatrix(arm, 0, m).mapPoints(q)
        assertEquals(30f, q[0], 0.01f)        // rotation autour du pivot (0,0) puis +30 du parent
        assertEquals(10f, q[1], 0.01f)

        val cam = Layer("Caméra", LayerType.CAMERA).also { p.layers.add(it) }
        cam.transforms[0] = Transform(tx = -100f)
        val far = Layer("Fond").also { it.depth = 0.5f; p.layers.add(0, it) }
        val ui = Layer("Titre").also { it.depth = 0f; p.layers.add(it) }
        val a = floatArrayOf(0f, 0f); p.layerMatrix(far, 0, m).mapPoints(a)
        val b = floatArrayOf(0f, 0f); p.layerMatrix(ui, 0, m).mapPoints(b)
        val c = floatArrayOf(0f, 0f); p.layerMatrix(body, 0, m).mapPoints(c)
        assertEquals(-50f, a[0], 0.01f)       // fond : moitié du travelling
        assertEquals(0f, b[0], 0.01f)         // titre fixe
        assertEquals(-70f, c[0], 0.01f)       // calque normal : travelling complet (+30 de sa clé)
        assertTrue(p.isDescendant(arm, body))
        assertFalse(p.isDescendant(body, arm))
    }

    @Test
    fun shakeAndOpacityAreAnimated() {
        val l = Layer("A")
        l.transforms[0] = Transform(alpha = 0f)
        l.transforms[10] = Transform(alpha = 1f)
        assertEquals(0.5f, l.transformAt(5).alpha, 0.001f)
        val p = Project.createDefault("S", 100, 100)
        p.layers[0].transforms[0] = Transform(shake = 10f)
        val m = Matrix()
        val positions = (0 until 6).map { f -> floatArrayOf(0f, 0f).also { p.layerMatrix(p.layers[0], f, m).mapPoints(it) }[0] }
        assertTrue(positions.toSet().size > 2)
        assertTrue(positions.all { abs(it) <= 10.01f })
    }

    // ---- 12 : déformation par os ; 14 : intervalles par morphing

    @Test
    fun boneDeformationAndRoundTrip() {
        val e = Editor(Project.createDefault("B", 400, 300))
        val l = e.layer!!
        l.drawings[0]!!.strokes.add(Stroke(ShapeKind.FREEHAND, floatArrayOf(0f, 50f, 100f, 50f, 200f, 50f), null, Color.BLACK, 6f))
        assertTrue(e.addBone(com.pixelpro.anim.model.Bone(-1, 0f, 50f, 100f, 0f)))
        assertTrue(e.addBone(com.pixelpro.anim.model.Bone(0, 100f, 50f, 100f, 0f)))
        l.boneKeys[0] = floatArrayOf(0f, 90f)          // l'avant-bras se plie de 90°
        val def = com.pixelpro.anim.engine.BoneDeformer(l.bones, l.boneAnglesAt(0))
        val tip = FloatArray(2).also { def.map(200f, 50f, it, 0) }
        assertEquals(100f, tip[0], 3f)
        assertEquals(150f, tip[1], 3f)
        val root = FloatArray(2).also { def.map(10f, 50f, it, 0) }
        assertEquals(10f, root[0], 1f)
        assertEquals(50f, root[1], 1f)
        l.boneKeys[10] = floatArrayOf(0f, 0f)
        assertEquals(45f, l.boneAnglesAt(5)[1], 0.01f)   // interpolation entre clés d'os
        val bmp = FrameRenderer.render(e.project, 0, 400, 300, transparent = true)
        assertTrue((bmp.getPixel(100, 140) ushr 24) > 100)  // le trait plié passe par (100, 140)
        val q = ProjectIO.fromJson(ProjectIO.toJson(e.project)).layers[0]
        assertEquals(2, q.bones.size)
        assertEquals(0, q.bones[1].parent)
        assertEquals(90f, q.boneKeys[0]!![1], 0.01f)
    }

    @Test
    fun morphInBetweens() {
        val e = Editor(Project.createDefault())
        val l = e.layer!!
        l.drawings[0] = Drawing("A", mutableListOf(rect(0f, 0f, 10f, 10f, fill = Color.RED)))
        l.drawings[4] = Drawing("B", mutableListOf(rect(100f, 0f, 110f, 10f, fill = Color.BLUE)))
        assertEquals(3, e.morphBetween(0, 4))
        val mid = l.drawings[2]!!.strokes[0]
        assertEquals(55f, mid.bounds().centerX(), 1f)
        assertTrue(near(Color.rgb(128, 0, 128), mid.fillColor!!, 20))
        val pa = com.pixelpro.anim.engine.Morph.resample(floatArrayOf(0f, 0f, 10f, 0f), 5)
        assertEquals(5f, pa[4], 0.01f)
    }

    // ---- 21 : pot de peinture multi-traits avec fermeture des trous

    @Test
    fun regionFillAcrossSeveralStrokesWithGapClosing() {
        // Carré fait de 4 traits séparés, avec un trou de 6 px dans le coin
        val strokes = listOf(
            line(0f, 0f, 100f, 0f), line(100f, 0f, 100f, 100f),
            line(100f, 100f, 0f, 100f), line(0f, 100f, 0f, 6f),
        )
        val ok = RegionFill.fill(strokes, 50f, 50f, gap = 10f)
        assertNull(ok.failure)
        val region = Stroke(ShapeKind.REGION, ok.points!!, null, 0, 0f, Color.RED)
        assertTrue(region.containsPoint(50f, 50f))
        assertTrue(region.containsPoint(5f, 95f))
        assertFalse(region.containsPoint(150f, 50f))
        // Sans fermeture des trous, la zone fuit
        assertEquals(RegionFill.Failure.OPEN, RegionFill.fill(strokes, 50f, 50f, gap = 0f).failure)
        // Toucher le trait lui-même
        assertEquals(RegionFill.Failure.ON_LINE, RegionFill.fill(strokes, 50f, 0f, gap = 10f).failure)
        // Zone avec un trou (œil) : règle pair-impair
        val face = strokes + listOf(Stroke(ShapeKind.ELLIPSE, floatArrayOf(40f, 40f, 60f, 60f), null, Color.BLACK, 3f))
        val r2 = RegionFill.fill(face, 20f, 20f, gap = 10f)
        val reg2 = Stroke(ShapeKind.REGION, r2.points!!, null, 0, 0f, Color.RED)
        assertTrue(reg2.containsPoint(20f, 80f))
        assertFalse(reg2.containsPoint(50f, 50f))
    }

    @Test
    fun vectorizeScannedDrawing() {
        val bmp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        Canvas(bmp).drawRect(50f, 25f, 150f, 75f, Paint().apply { color = Color.BLACK })
        val pts = RegionFill.vectorize(bmp, 110, RectF(0f, 0f, 400f, 200f))
        assertNotNull(pts)
        val s = Stroke(ShapeKind.REGION, pts!!, null, 0, 0f, Color.BLACK)
        assertTrue(s.containsPoint(200f, 100f))   // centre du rectangle (échelle ×2)
        assertFalse(s.containsPoint(20f, 20f))
    }

    // ---- 20 : sélection, transformation, presse-papiers

    @Test
    fun selectionTransformCopyPasteAndOrder() {
        val e = Editor(Project.createDefault())
        val d = e.drawingForEdit()!!
        d.strokes.add(rect(0f, 0f, 10f, 10f))
        d.strokes.add(line(0f, 0f, 5f, 5f))
        e.setSelection(listOf(0))
        e.checkpoint()
        e.transformSelection(Matrix().apply { setTranslate(100f, 0f) })
        assertEquals(100f, d.strokes[0].bounds().centerX() - 5f, 0.5f)
        e.transformSelection(Matrix().apply { setRotate(45f, 105f, 5f) })
        assertEquals(ShapeKind.POLYLINE, d.strokes[0].kind) // rectangle pivoté → polyligne
        assertEquals(1, e.copySelection())
        assertTrue(e.paste(10f))
        assertEquals(3, d.strokes.size)
        e.setSelection(listOf(2))
        e.orderSelection(false)
        assertEquals(setOf(0), e.selection)
        assertTrue(e.deleteSelection())
        assertEquals(2, d.strokes.size)
        assertTrue(e.undo())
        assertEquals(3, e.layer!!.drawingAt(0)!!.strokes.size)
    }

    @Test
    fun replaceColorEverywhere() {
        val e = Editor(Project.createDefault())
        e.drawingForEdit()!!.strokes.add(rect(0f, 0f, 10f, 10f, fill = Color.RED))
        e.drawingForEdit()!!.strokes.add(Stroke(ShapeKind.LINE, floatArrayOf(0f, 0f, 1f, 1f), null, Color.RED, 2f))
        assertEquals(2, e.replaceColor(Color.RED, Color.BLUE))
        val s = e.layer!!.drawingAt(0)!!.strokes
        assertEquals(Color.BLUE, s[0].fillColor)
        assertEquals(Color.BLUE, s[1].color)
    }

    // ---- 13 / 23 : opérations sur la séquence

    @Test
    fun sequenceRepeatReverseSpeed() {
        val e = Editor(Project.createDefault())
        val l = e.layer!!
        val a = l.drawings[0]!!; a.name = "a"
        val b = Drawing("b"); l.drawings[2] = b
        val c = Drawing("c"); l.drawings[4] = c   // cycle 0-3 : a a b b, puis c
        e.repeatRange(0, 3, 2, all = false)
        assertEquals(listOf("a", "a", "b", "b", "a", "a", "b", "b", "a", "a", "b", "b", "c"), (0..12).map { l.drawingAt(it)!!.name })
        e.reverseRange(0, 3, all = false)
        assertEquals(listOf("b", "b", "a", "a", "a"), (0..4).map { l.drawingAt(it)!!.name })
        val e2 = Editor(Project.createDefault())
        val l2 = e2.layer!!
        l2.drawings[2] = Drawing("x")
        e2.scaleRange(0, 3, 2f, all = false)            // 2× plus lent
        assertEquals(listOf("1", "1", "1", "1", "x", "x", "x", "x"), (0..7).map { l2.drawingAt(it)!!.name })
    }

    // ---- 15 / 16 : fusion, masque, effets ; 17 : particules ; 19 : styles et texte

    @Test
    fun blendClipEffectsParticlesTextRendering() {
        val p = Project.createDefault("FX", 200, 100)
        val base = p.layers[0]
        base.drawings[0]!!.strokes.add(rect(20f, 20f, 100f, 80f, fill = Color.rgb(255, 255, 0)))
        // Calque masqué (clip) : un grand rectangle rouge, visible uniquement sur le jaune
        val clipL = Layer("Ombre").also { it.clip = true; it.drawings[0] = Drawing("1", mutableListOf(rect(0f, 0f, 200f, 100f, fill = Color.RED))); p.layers.add(it) }
        var bmp = FrameRenderer.render(p, 0, 200, 100, transparent = false)
        assertTrue(near(Color.RED, bmp.getPixel(60, 50)))
        assertTrue(near(Color.WHITE, bmp.getPixel(150, 50)))      // hors du calque du dessous : invisible
        // Mode produit : jaune × cyan = vert
        clipL.clip = false
        clipL.drawings[0] = Drawing("1", mutableListOf(rect(40f, 0f, 80f, 100f, fill = Color.CYAN)))
        clipL.blend = BlendMode.MULTIPLY
        bmp = FrameRenderer.render(p, 0, 200, 100, transparent = false)
        assertTrue("produit attendu vert, obtenu #%08X".format(bmp.getPixel(60, 50)), near(Color.GREEN, bmp.getPixel(60, 50), 60))
        // Effet de couleur : saturation 0 → gris
        clipL.visible = false
        base.effects = base.effects.copy(saturation = 0f)
        bmp = FrameRenderer.render(p, 0, 200, 100, transparent = false)
        val g = bmp.getPixel(60, 50)
        assertTrue(abs(Color.red(g) - Color.blue(g)) < 12)
        // Ombre portée
        base.effects = com.pixelpro.anim.model.LayerEffects(shadow = 12f)
        bmp = FrameRenderer.render(p, 0, 200, 100, transparent = false)
        assertTrue(Color.red(bmp.getPixel(108, 86)) < 230)        // ombre décalée en bas à droite
        save(bmp, "fx_shadow.png")
        // Particules déterministes
        val rain = Layer("Pluie", LayerType.PARTICLES).also { it.particles = ParticleSettings.of(ParticlePreset.SNOW).copy(rate = 200f, size = 4f); p.layers.add(it) }
        val f1 = FrameRenderer.render(p, 7, 200, 100, transparent = true)
        val f2 = FrameRenderer.render(p, 7, 200, 100, transparent = true)
        val px1 = IntArray(200 * 100).also { f1.getPixels(it, 0, 200, 0, 0, 200, 100) }
        val px2 = IntArray(200 * 100).also { f2.getPixels(it, 0, 200, 0, 0, 200, 100) }
        assertArrayEquals(px1, px2)
        rain.visible = true
        // Texte avec apparition lettre par lettre
        val t = Project.createDefault("T", 400, 100)
        t.layers[0].drawings[0]!!.strokes.add(Stroke(ShapeKind.TEXT, floatArrayOf(10f, 10f), null, Color.BLACK, 60f, text = "BONJOUR", font = 1, reveal = 12f))
        val t0 = FrameRenderer.render(t, 0, 400, 100, transparent = true)
        val t12 = FrameRenderer.render(t, 12, 400, 100, transparent = true)
        assertEquals(0, countInk(t0))
        assertTrue(countInk(t12) > 300)
        save(t12, "text_reveal.png")
    }

    private fun countInk(b: Bitmap): Int {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px.count { (it ushr 24) > 100 }
    }

    // ---- 30 : GIF animé

    @Test
    fun gifEncoderProducesReadableAnimation() {
        val w = 64; val h = 48
        val out = ByteArrayOutputStream()
        val g = GifEncoder(out, w, h, 8)
        val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE)
        for (c in colors) {
            val px = IntArray(w * h) { i -> if ((i % w) < w / 2) c else Color.WHITE }
            g.addFrame(px, transparent = false)
        }
        g.finish()
        val bytes = out.toByteArray()
        assertEquals("GIF89a", String(bytes, 0, 6, Charsets.US_ASCII))
        val frames = decodeGif(bytes)
        assertEquals(3, frames.size)
        for ((i, c) in colors.withIndex()) {
            val img = frames[i]
            assertEquals(w * h, img.size)
            assertTrue(near(c, img[5 * w + 5]))
            assertTrue(near(Color.WHITE, img[5 * w + w - 5]))
        }
    }

    /** Décodeur GIF minimal et indépendant (vérifie le flux LZW de l'encodeur). */
    private fun decodeGif(b: ByteArray): List<IntArray> {
        var pos = 6
        fun u8() = b[pos++].toInt() and 0xFF
        fun u16() = u8() or (u8() shl 8)
        val w = u16(); val h = u16()
        val packed = u8(); u8(); u8()
        if (packed and 0x80 != 0) pos += 3 * (1 shl ((packed and 7) + 1))
        val frames = ArrayList<IntArray>()
        while (pos < b.size) {
            when (u8()) {
                0x21 -> { u8(); while (true) { val n = u8(); if (n == 0) break; pos += n } }
                0x2C -> {
                    u16(); u16(); val iw = u16(); val ih = u16()
                    val p2 = u8()
                    val pal = IntArray(1 shl ((p2 and 7) + 1)) { (0xFF shl 24) or (u8() shl 16) or (u8() shl 8) or u8() }
                    val minCode = u8()
                    val data = ByteArrayOutputStream()
                    while (true) { val n = u8(); if (n == 0) break; data.write(b, pos, n); pos += n }
                    val idx = lzwDecode(data.toByteArray(), minCode, iw * ih)
                    frames.add(IntArray(iw * ih) { pal[idx[it]] })
                    assertEquals(w, iw); assertEquals(h, ih)
                }
                0x3B -> return frames
                else -> error("bloc GIF inattendu")
            }
        }
        return frames
    }

    private fun lzwDecode(d: ByteArray, minCode: Int, n: Int): IntArray {
        val out = IntArray(n)
        var op = 0
        val clear = 1 shl minCode
        val eoi = clear + 1
        var size = minCode + 1
        val prefix = IntArray(4096); val suffix = IntArray(4096); val first = IntArray(4096)
        for (i in 0 until clear) { prefix[i] = -1; suffix[i] = i; first[i] = i }
        var next = eoi + 1
        var old = -1
        var bitPos = 0
        val stack = IntArray(4096)
        fun read(): Int {
            var v = 0
            for (k in 0 until size) {
                val byte = d[(bitPos + k) / 8].toInt() and 0xFF
                if ((byte shr ((bitPos + k) % 8)) and 1 == 1) v = v or (1 shl k)
            }
            bitPos += size
            return v
        }
        while (op < n && (bitPos + size) <= d.size * 8) {
            val code = read()
            if (code == clear) { size = minCode + 1; next = eoi + 1; old = -1; continue }
            if (code == eoi) break
            var cur = code
            var sp = 0
            if (code >= next) { stack[sp++] = first[old]; cur = old }
            while (cur >= 0 && sp < 4096) { stack[sp++] = suffix[cur]; cur = prefix[cur] }
            val f = stack[sp - 1]
            while (sp > 0 && op < n) out[op++] = stack[--sp]
            if (old >= 0 && next < 4096) {
                prefix[next] = old; suffix[next] = f; first[next] = first[old]
                next++
                if (next == (1 shl size) && size < 12) size++
            }
            old = code
        }
        assertEquals("pixels décodés", n, op)
        return out
    }

    // ---- 29 : bibliothèque d'éléments et de poses

    @Test
    fun libraryElementsWithRigAndPoses() {
        val lib = Library(RuntimeEnvironment.getApplication())
        val e = Editor(Project.createDefault())
        val body = e.layer!!.also { it.name = "Corps" }
        val arm = Layer("Bras").also { it.parentId = body.id; e.project.layers.add(it) }
        arm.transforms[0] = Transform(rotation = 30f)
        lib.saveElement("Héros", "Personnage", e.withDescendants(body))
        val item = lib.list(Library.Kind.ELEMENT).single()
        assertEquals("Personnage", item.category)
        e.insertLayers(lib.loadElement(item))
        assertEquals(4, e.project.layers.size)
        val newBody = e.project.layers[1]
        val newArm = e.project.layers[2]
        assertEquals(newBody.id, newArm.parentId)               // parenté recréée
        assertFalse(newBody.id == body.id)                      // nouveaux identifiants
        lib.savePose("Salut", mapOf("Bras" to Transform(rotation = -45f)))
        val n = e.applyPose(lib.loadPose(lib.list(Library.Kind.POSE).single()))
        assertEquals(2, n)                                      // les deux bras (original + inséré)
        assertEquals(-45f, arm.transformAt(0).rotation, 0.01f)
    }

    // ---- 32 : format complet (aller-retour de toutes les nouvelles propriétés)

    @Test
    fun fullRoundTripOfAdvancedProperties() {
        val p = Project.createDefault("RT", 640, 360)
        val l = p.layers[0]
        l.pivotX = 12f; l.pivotY = 34f; l.depth = 0.4f; l.blend = BlendMode.SCREEN; l.clip = true
        l.effects = l.effects.copy(glow = 8f, hue = 30f)
        l.drawings[0]!!.strokes.add(Stroke(ShapeKind.TEXT, floatArrayOf(1f, 2f), null, Color.RED, 50f, text = "Titre\nLigne 2", font = 3, angle = 15f, reveal = 5f))
        l.drawings[0]!!.strokes.add(Stroke(ShapeKind.REGION, floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, Float.NaN, Float.NaN, 2f, 2f, 4f, 2f, 4f, 4f), null, 0, 0f, Color.GREEN,
            fillType = com.pixelpro.anim.model.FillType.RADIAL, fillColor2 = Color.BLUE))
        l.drawings[0]!!.strokes.add(rect(0f, 0f, 5f, 5f).copy(style = com.pixelpro.anim.model.BrushStyle.PENCIL))
        val child = Layer("Enfant").also { it.parentId = l.id; p.layers.add(it) }
        p.layers.add(Layer("Neige", LayerType.PARTICLES).also { it.particles = ParticleSettings.of(ParticlePreset.SNOW) })
        p.layers.add(Layer("Caméra", LayerType.CAMERA).also { it.transforms[3] = Transform(sx = 1.5f, shake = 4f) })
        p.markers[3] = "Plan 2"
        p.audio = AudioClip("voix.m4a", "audio/mp4", "AAAA", 2000, floatArrayOf(0f, 0.5f, 1f), offsetFrame = 2, volume = 0.8f)
        val q = ProjectIO.fromJson(ProjectIO.toJson(p))
        val ql = q.layers[0]
        assertEquals(12f, ql.pivotX!!, 0.01f)
        assertEquals(0.4f, ql.depth, 0.001f)
        assertEquals(BlendMode.SCREEN, ql.blend)
        assertTrue(ql.clip)
        assertEquals(8f, ql.effects.glow, 0.01f)
        val txt = ql.drawings[0]!!.strokes.first { it.kind == ShapeKind.TEXT }
        assertEquals("Titre\nLigne 2", txt.text)
        assertEquals(15f, txt.angle, 0.01f)
        val reg = ql.drawings[0]!!.strokes.first { it.kind == ShapeKind.REGION }
        assertTrue(reg.points[6].isNaN())
        assertEquals(com.pixelpro.anim.model.FillType.RADIAL, reg.fillType)
        assertEquals(com.pixelpro.anim.model.BrushStyle.PENCIL, ql.drawings[0]!!.strokes.last().style)
        assertEquals(ql.id, q.layers[1].parentId)
        assertEquals(ParticlePreset.SNOW, q.layers[2].particles!!.preset)
        assertEquals(4f, q.camera!!.transforms[3]!!.shake, 0.01f)
        assertEquals("Plan 2", q.markers[3])
        assertEquals(2, q.audio!!.offsetFrame)
        assertEquals(1f, q.audio!!.peaks[2], 0.01f)
        assertNotNull(child)
    }
}
