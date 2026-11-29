package com.pixelpro.anim.model

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/** Format de projet ouvert et lisible : JSON (extension .ppa). */
object ProjectIO {
    const val FORMAT = "pixelpro-anim"
    const val VERSION = 1
    const val EXT = ".ppa"

    private fun r(v: Float): Double = Math.round(v * 1000.0) / 1000.0

    fun toJson(p: Project): String {
        val o = JSONObject()
        o.put("format", FORMAT)
        o.put("version", VERSION)
        o.put("name", p.name)
        o.put("width", p.width)
        o.put("height", p.height)
        o.put("fps", p.fps)
        o.put("frameCount", p.frameCount)
        o.put("background", p.background)
        o.put("palette", JSONArray().apply { p.palette.forEach { put(it) } })
        val layers = JSONArray()
        for (l in p.layers) {
            val lo = JSONObject()
            lo.put("name", l.name)
            lo.put("type", l.type.name)
            lo.put("visible", l.visible)
            lo.put("opacity", r(l.opacity))
            lo.put("locked", l.locked)
            l.imageData?.let { lo.put("image", it) }
            val da = JSONArray()
            for ((f, d) in l.drawings) {
                val sa = JSONArray()
                for (s in d.strokes) sa.put(strokeToJson(s))
                da.put(JSONObject().put("f", f).put("s", sa))
            }
            lo.put("drawings", da)
            val ta = JSONArray()
            for ((f, t) in l.transforms) {
                ta.put(
                    JSONObject().put("f", f).put("tx", r(t.tx)).put("ty", r(t.ty))
                        .put("r", r(t.rotation)).put("sx", r(t.sx)).put("sy", r(t.sy))
                        .put("e", t.ease)
                )
            }
            lo.put("transforms", ta)
            layers.put(lo)
        }
        o.put("layers", layers)
        return o.toString()
    }

    private fun strokeToJson(s: Stroke): JSONObject {
        val o = JSONObject()
        o.put("k", s.kind.name)
        o.put("c", s.color)
        o.put("w", r(s.width))
        s.fillColor?.let { o.put("fl", it) }
        o.put("p", floatsToString(s.points, 10f))
        s.pressures?.let { o.put("pr", floatsToString(it, 100f)) }
        return o
    }

    private fun floatsToString(a: FloatArray, scale: Float): String {
        val sb = StringBuilder(a.size * 6)
        for (i in a.indices) {
            if (i > 0) sb.append(',')
            val v = Math.round(a[i] * scale)
            if (scale == 1f) sb.append(v) else sb.append(v / scale.toDouble())
        }
        return sb.toString()
    }

    private fun parseFloats(s: String): FloatArray {
        if (s.isEmpty()) return FloatArray(0)
        val parts = s.split(',')
        return FloatArray(parts.size) { parts[it].toFloat() }
    }

    fun fromJson(text: String): Project {
        val o = JSONObject(text)
        require(o.optString("format") == FORMAT) { "Ce fichier n'est pas un projet PixelPro Anim" }
        val p = Project(
            o.optString("name", "Sans titre"),
            o.optInt("width", 1920),
            o.optInt("height", 1080),
            o.optInt("fps", 12),
            o.optInt("frameCount", 24),
        )
        p.background = o.optInt("background", -1)
        o.optJSONArray("palette")?.let { a -> for (i in 0 until a.length()) p.palette.add(a.getInt(i)) }
        val layers = o.optJSONArray("layers") ?: JSONArray()
        for (i in 0 until layers.length()) {
            val lo = layers.getJSONObject(i)
            val type = runCatching { LayerType.valueOf(lo.optString("type", "VECTOR")) }.getOrDefault(LayerType.VECTOR)
            val l = Layer(lo.optString("name", "Calque"), type)
            l.visible = lo.optBoolean("visible", true)
            l.opacity = lo.optDouble("opacity", 1.0).toFloat()
            l.locked = lo.optBoolean("locked", false)
            if (lo.has("image")) {
                l.imageData = lo.getString("image")
                l.image = decodeBitmap(l.imageData!!)
            }
            val da = lo.optJSONArray("drawings") ?: JSONArray()
            for (j in 0 until da.length()) {
                val dob = da.getJSONObject(j)
                val d = Drawing()
                val sa = dob.optJSONArray("s") ?: JSONArray()
                for (k in 0 until sa.length()) d.strokes.add(strokeFromJson(sa.getJSONObject(k)))
                l.drawings[dob.getInt("f")] = d
            }
            val ta = lo.optJSONArray("transforms") ?: JSONArray()
            for (j in 0 until ta.length()) {
                val t = ta.getJSONObject(j)
                l.transforms[t.getInt("f")] = Transform(
                    t.optDouble("tx", 0.0).toFloat(), t.optDouble("ty", 0.0).toFloat(),
                    t.optDouble("r", 0.0).toFloat(), t.optDouble("sx", 1.0).toFloat(),
                    t.optDouble("sy", 1.0).toFloat(), t.optBoolean("e", false)
                )
            }
            p.layers.add(l)
        }
        if (p.layers.isEmpty()) p.layers.add(Layer("Calque 1").apply { drawings[0] = Drawing() })
        if (p.palette.isEmpty()) p.palette.addAll(Project.DEFAULT_PALETTE)
        p.frameCount = maxOf(1, p.frameCount, p.lastUsedFrame() + 1)
        return p
    }

    private fun strokeFromJson(o: JSONObject): Stroke {
        val kind = runCatching { ShapeKind.valueOf(o.getString("k")) }.getOrDefault(ShapeKind.FREEHAND)
        return Stroke(
            kind,
            parseFloats(o.optString("p", "")),
            if (o.has("pr")) parseFloats(o.getString("pr")) else null,
            o.optInt("c", -0x1000000),
            o.optDouble("w", 4.0).toFloat(),
            if (o.has("fl")) o.getInt("fl") else null,
        )
    }

    fun encodeBitmap(b: Bitmap): String {
        val bos = ByteArrayOutputStream()
        if (b.hasAlpha()) b.compress(Bitmap.CompressFormat.PNG, 100, bos)
        else b.compress(Bitmap.CompressFormat.JPEG, 90, bos)
        return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }

    fun decodeBitmap(s: String): Bitmap? = runCatching {
        val bytes = Base64.decode(s, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()

    fun save(p: Project, file: File) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(toJson(p))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    fun load(file: File): Project = fromJson(file.readText())
}
