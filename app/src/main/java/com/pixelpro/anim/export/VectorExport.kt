package com.pixelpro.anim.export

import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.pixelpro.anim.engine.BoneDeformer
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.engine.WaveDeformer
import com.pixelpro.anim.model.FillType
import com.pixelpro.anim.model.Fonts
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/** Export SVG vectoriel d'une image (impression, PAO, sites web). */
object SvgExporter {

    private fun n(v: Float) = String.format(Locale.US, "%.2f", v)
    private fun hex(c: Int) = String.format("#%06X", c and 0xFFFFFF)
    private fun op(c: Int) = String.format(Locale.US, "%.3f", Color.alpha(c) / 255f)
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun export(p: Project, frame: Int): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="${p.width}" height="${p.height}" viewBox="0 0 ${p.width} ${p.height}">""").append('\n')
        sb.append("<!-- ${esc(p.name)} — image ${frame + 1} — PixelPro Anim -->\n")
        val defs = StringBuilder()
        var gid = 0
        sb.append("""<rect width="100%" height="100%" fill="${hex(p.background)}"/>""").append('\n')
        val m = Matrix()
        val v = FloatArray(9)
        for (l in p.layers) {
            if (!l.visible || l.guide || l.type == LayerType.CAMERA) continue
            if (l.type == LayerType.PARTICLES) { sb.append("<!-- particules « ${esc(l.name)} » non exportées en SVG -->\n"); continue }
            p.layerMatrix(l, frame, m)
            m.getValues(v)
            val t = l.transformAt(frame)
            sb.append("""<g id="${esc(l.name)}" opacity="${n(l.opacity * t.alpha)}" transform="matrix(${n(v[Matrix.MSCALE_X])} ${n(v[Matrix.MSKEW_Y])} ${n(v[Matrix.MSKEW_X])} ${n(v[Matrix.MSCALE_Y])} ${n(v[Matrix.MTRANS_X])} ${n(v[Matrix.MTRANS_Y])})">""").append('\n')
            when (l.type) {
                LayerType.IMAGE -> l.image?.let { b ->
                    val r = Renderer().layerImageRect(l, b, p, RectF())
                    val data = l.imageData ?: ProjectIO.encodeBitmap(b)
                    val mime = if (b.hasAlpha()) "image/png" else "image/jpeg"
                    sb.append("""<image x="${n(r.left)}" y="${n(r.top)}" width="${n(r.width())}" height="${n(r.height())}" xlink:href="data:$mime;base64,$data"/>""").append('\n')
                }
                else -> {
                    val d = l.drawingAt(frame)
                    if (d != null) {
                        val bones = if (l.bones.isNotEmpty() && l.boneKeys.isNotEmpty()) BoneDeformer(l.bones, l.boneAnglesAt(frame)) else null
                        val wave = if (l.effects.wave > 0f) WaveDeformer(l.effects.wave, l.effects.waveLength, l.effects.waveSpeed, frame / p.fps.toFloat()) else null
                        for (s0 in d.strokes) {
                            var s = bones?.apply(s0) ?: s0
                            if (wave != null) s = wave.apply(s)
                            sb.append(element(s, defs) { "g${gid++}" })
                        }
                    }
                }
            }
            sb.append("</g>\n")
        }
        if (defs.isNotEmpty()) sb.insert(sb.indexOf("<rect"), "<defs>\n$defs</defs>\n")
        sb.append("</svg>\n")
        return sb.toString()
    }

    private fun pathData(s: Stroke): String {
        val p = s.points
        val sb = StringBuilder()
        when (s.kind) {
            ShapeKind.FREEHAND -> {
                val k = s.pointCount
                if (k == 0) return ""
                sb.append("M${n(p[0])} ${n(p[1])}")
                if (k == 1) sb.append(" L${n(p[0] + 0.01f)} ${n(p[1])}")
                for (i in 1 until k - 1) sb.append(" Q${n(p[2 * i])} ${n(p[2 * i + 1])} ${n((p[2 * i] + p[2 * i + 2]) / 2)} ${n((p[2 * i + 1] + p[2 * i + 3]) / 2)}")
                if (k > 1) sb.append(" L${n(p[2 * k - 2])} ${n(p[2 * k - 1])}")
            }
            ShapeKind.REGION -> {
                var start = true
                var i = 0
                while (i + 1 < p.size) {
                    if (p[i].isNaN()) { sb.append(" Z"); start = true } else { sb.append(if (start) " M" else " L").append("${n(p[i])} ${n(p[i + 1])}"); start = false }
                    i += 2
                }
                sb.append(" Z")
            }
            else -> {
                var i = 0
                while (i + 1 < p.size) { sb.append(if (i == 0) "M" else " L").append("${n(p[i])} ${n(p[i + 1])}"); i += 2 }
            }
        }
        return sb.toString().trim()
    }

    private fun fillAttr(s: Stroke, defs: StringBuilder, id: () -> String): String {
        val fc = s.fillColor ?: return "none"
        val c2 = s.fillColor2
        if (c2 != null && (s.fillType == FillType.LINEAR || s.fillType == FillType.RADIAL)) {
            val gid = id()
            val tag = if (s.fillType == FillType.LINEAR) "linearGradient" else "radialGradient"
            val dir = if (s.fillType == FillType.LINEAR) """ x1="0" y1="0" x2="0" y2="1"""" else ""
            defs.append("""<$tag id="$gid"$dir><stop offset="0" stop-color="${hex(fc)}" stop-opacity="${op(fc)}"/><stop offset="1" stop-color="${hex(c2)}" stop-opacity="${op(c2)}"/></$tag>""").append('\n')
            return "url(#$gid)"
        }
        return hex(fc)
    }

    private fun element(s: Stroke, defs: StringBuilder, id: () -> String): String {
        val strokeAttr = if (s.hasLine && !s.invisible) """ stroke="${hex(s.color)}" stroke-opacity="${op(s.color)}" stroke-width="${n(s.width)}" stroke-linecap="round" stroke-linejoin="round"""" else ""
        val fill = fillAttr(s, defs, id)
        val fillOp = s.fillColor?.let { """ fill-opacity="${op(it)}"""" } ?: ""
        return when (s.kind) {
            ShapeKind.TEXT -> {
                val tp = Paint().apply { typeface = Fonts.typeface(s.font); textSize = s.width }
                val family = if (s.font in 2..3) "serif" else if (s.font == 5) "monospace" else "sans-serif"
                val weight = if (s.font == 1 || s.font == 3) "bold" else "normal"
                val sb = StringBuilder("""<text font-family="$family" font-weight="$weight" font-size="${n(s.width)}" fill="${hex(s.color)}" fill-opacity="${op(s.color)}" transform="rotate(${n(s.angle)} ${n(s.points[0])} ${n(s.points[1])})">""")
                var y = s.points[1] - tp.ascent()
                for (ln in s.textLines()) {
                    sb.append("""<tspan x="${n(s.points[0])}" y="${n(y)}">${esc(ln)}</tspan>""")
                    y += tp.fontSpacing
                }
                sb.append("</text>\n").toString()
            }
            ShapeKind.RECT -> {
                val r = RectF(min(s.points[0], s.points[2]), min(s.points[1], s.points[3]), max(s.points[0], s.points[2]), max(s.points[1], s.points[3]))
                """<rect x="${n(r.left)}" y="${n(r.top)}" width="${n(r.width())}" height="${n(r.height())}" fill="$fill"$fillOp$strokeAttr/>""" + "\n"
            }
            ShapeKind.ELLIPSE -> {
                val cx = (s.points[0] + s.points[2]) / 2; val cy = (s.points[1] + s.points[3]) / 2
                val rx = kotlin.math.abs(s.points[2] - s.points[0]) / 2; val ry = kotlin.math.abs(s.points[3] - s.points[1]) / 2
                """<ellipse cx="${n(cx)}" cy="${n(cy)}" rx="${n(rx)}" ry="${n(ry)}" fill="$fill"$fillOp$strokeAttr/>""" + "\n"
            }
            ShapeKind.REGION -> """<path d="${pathData(s)}" fill="$fill"$fillOp fill-rule="evenodd"/>""" + "\n"
            else -> {
                val d = pathData(s)
                val fillPart = if (s.fillColor != null) """<path d="$d Z" fill="$fill"$fillOp/>""" + "\n" else ""
                fillPart + """<path d="$d" fill="none"$strokeAttr/>""" + "\n"
            }
        }
    }
}

/** Storyboard PDF : planches des images clés (6 par page A4 paysage), avec numéros, temps et repères. */
object StoryboardPdf {

    /** Images clés : début de dessin ou clé de transformation sur un calque, repères, première image. */
    fun keyFrames(p: Project): List<Int> {
        val s = sortedSetOf(0)
        for (l in p.layers) { s.addAll(l.drawings.keys); s.addAll(l.transforms.keys); s.addAll(l.boneKeys.keys) }
        s.addAll(p.markers.keys)
        return s.filter { it < p.frameCount }
    }

    /**
     * Génère le PDF sans dépendre de PdfDocument (écriture PDF 1.4 directe : images JPEG + texte Helvetica),
     * pour un résultat identique sur tous les téléphones.
     */
    fun export(p: Project, frames: List<Int>, out: File) {
        val pw = 842f; val ph = 595f
        val cols = 3; val rows = 2
        val margin = 28f
        val cellW = (pw - margin * 2) / cols
        val cellH = (ph - margin * 2 - 24f) / rows
        val per = cols * rows
        val pages = max(1, (frames.size + per - 1) / per)
        val r = Renderer()
        val pdf = PdfWriter()
        val font = pdf.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>".toByteArray())
        val fontBold = pdf.add("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>".toByteArray())
        val pagesId = pdf.reserve()
        val pageIds = ArrayList<Int>()
        for (pg in 0 until pages) {
            val content = StringBuilder()
            val xobj = StringBuilder()
            content.append("BT /F2 13 Tf ${n(margin)} ${n(ph - margin - 6f)} Td (${pdfText("${p.name} — storyboard (${p.width}×${p.height}, ${p.fps} i/s) — planche ${pg + 1}/$pages")}) Tj ET\n")
            for (k in 0 until per) {
                val idx = pg * per + k
                if (idx >= frames.size) break
                val f = frames[idx]
                val boxW = cellW - 12f
                val boxH = cellH - 26f
                val s = min(boxW / p.width, boxH / p.height)
                val w = p.width * s; val h = p.height * s
                val x = margin + (k % cols) * cellW + (boxW - w) / 2f
                val yTop = margin + 24f + (k / cols) * cellH
                val y = ph - yTop - h
                // Rendu de l'image (×2 pour la netteté à l'impression)
                val bw = max(1, (w * 2).toInt()); val bh = max(1, (h * 2).toInt())
                val bmp = FrameRenderer.render(p, f, bw, bh, transparent = false, r = r)
                val jpg = java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
                bmp.recycle()
                val img = pdf.add(("<< /Type /XObject /Subtype /Image /Width $bw /Height $bh /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpg.size} >>\nstream\n").toByteArray() + jpg + "\nendstream".toByteArray(), raw = true)
                xobj.append("/Im$idx $img 0 R ")
                content.append("q ${n(w)} 0 0 ${n(h)} ${n(x)} ${n(y)} cm /Im$idx Do Q\n")
                content.append("0.5 G 0.8 w ${n(x)} ${n(y)} ${n(w)} ${n(h)} re S\n")
                val marker = p.markers[f]
                val cap = String.format(Locale.FRANCE, "Image %d · %.2f s%s", f + 1, f / p.fps.toFloat(), if (marker != null) " · $marker" else "")
                content.append("BT /F1 9 Tf 0.25 g ${n(x)} ${n(y - 12f)} Td (${pdfText(cap)}) Tj ET\n")
            }
            val bytes = content.toString().toByteArray(Charsets.ISO_8859_1)
            val cid = pdf.add(("<< /Length ${bytes.size} >>\nstream\n").toByteArray() + bytes + "\nendstream".toByteArray(), raw = true)
            pageIds.add(pdf.add(("<< /Type /Page /Parent $pagesId 0 R /MediaBox [0 0 ${n(pw)} ${n(ph)}] /Contents $cid 0 R " +
                "/Resources << /Font << /F1 $font 0 R /F2 $fontBold 0 R >> /XObject << $xobj>> >> >>").toByteArray()))
        }
        pdf.set(pagesId, "<< /Type /Pages /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] /Count ${pageIds.size} >>".toByteArray())
        val catalog = pdf.add("<< /Type /Catalog /Pages $pagesId 0 R >>".toByteArray())
        out.outputStream().use { pdf.write(it, catalog) }
    }

    private fun n(v: Float) = String.format(Locale.US, "%.2f", v)

    /** Texte PDF en WinAnsi (accents français), parenthèses et antislash échappés. */
    private fun pdfText(t: String): String {
        val sb = StringBuilder()
        for (ch in t.replace('×', 'x').replace('—', '-').replace('·', '-')) {
            when (ch) {
                '(', ')', '\\' -> sb.append('\\').append(ch)
                else -> sb.append(if (ch.code in 32..255) ch else '?')
            }
        }
        return sb.toString()
    }

    /** Écrivain PDF minimal (objets numérotés + table xref). */
    private class PdfWriter {
        private val objs = ArrayList<ByteArray?>()
        fun reserve(): Int { objs.add(null); return objs.size }
        fun set(id: Int, body: ByteArray) { objs[id - 1] = wrap(id, body) }
        fun add(body: ByteArray, raw: Boolean = false): Int { objs.add(null); val id = objs.size; objs[id - 1] = wrap(id, body); return id }
        private fun wrap(id: Int, body: ByteArray) = "$id 0 obj\n".toByteArray() + body + "\nendobj\n".toByteArray()
        fun write(o: java.io.OutputStream, root: Int) {
            val head = "%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n".toByteArray(Charsets.ISO_8859_1)
            o.write(head)
            var off = head.size.toLong()
            val offsets = LongArray(objs.size)
            for ((i, b) in objs.withIndex()) { offsets[i] = off; o.write(b!!); off += b.size }
            val sb = StringBuilder("xref\n0 ${objs.size + 1}\n0000000000 65535 f \n")
            for (x in offsets) sb.append(String.format(Locale.US, "%010d 00000 n \n", x))
            sb.append("trailer\n<< /Size ${objs.size + 1} /Root $root 0 R >>\nstartxref\n$off\n%%EOF\n")
            o.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        }
    }
}
