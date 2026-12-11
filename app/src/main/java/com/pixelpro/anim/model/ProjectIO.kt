package com.pixelpro.anim.model

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.IdentityHashMap

/**
 * Format de projet ouvert (JSON, extension .ppa).
 * v1 : un dessin par clé. v2 : réserve de dessins par calque + expositions (substitution),
 * hiérarchie, caméra, effets, particules, son, repères. La lecture v1 reste prise en charge.
 */
object ProjectIO {
    const val FORMAT = "pixelpro-anim"
    const val VERSION = 2
    const val EXT = ".ppa"

    private fun r(v: Float): Double = Math.round(v * 1000.0) / 1000.0

    fun toJson(p: Project): String = projectToJson(p).toString()

    fun projectToJson(p: Project): JSONObject {
        val o = JSONObject()
        o.put("format", FORMAT)
        o.put("version", VERSION)
        o.put("name", p.name)
        o.put("width", p.width)
        o.put("height", p.height)
        o.put("fps", p.fps)
        o.put("frameCount", p.frameCount)
        o.put("background", p.background)
        p.characterId?.let { o.put("characterId", it) }
        p.notes?.let { o.put("notes", it) }
        o.put("palette", JSONArray().apply { p.palette.forEach { put(it) } })
        if (p.markers.isNotEmpty()) o.put("markers", JSONArray().apply { p.markers.forEach { (f, l) -> put(JSONArray().put(f).put(l)) } })
        if (p.audioTracks.isNotEmpty()) o.put("tracks", JSONArray().apply {
            p.audioTracks.forEach { a ->
                put(JSONObject().put("name", a.name).put("mime", a.mime).put("data", a.data)
                    .put("duration", a.durationMs).put("offset", a.offsetFrame).put("volume", r(a.volume))
                    .put("peaks", floatsToString(a.peaks, 100f)))
            }
        })
        if (!p.grade.isNeutral) o.put("grade", JSONObject().put("sh", r(p.grade.shadows)).put("mid", r(p.grade.midtones))
            .put("hi", r(p.grade.highlights)).put("con", r(p.grade.contrast)).put("sat", r(p.grade.saturation)).put("temp", r(p.grade.temperature)))
        if (p.poseSliders.isNotEmpty()) o.put("poseSliders", JSONArray().apply {
            p.poseSliders.forEach { ps ->
                put(JSONObject().put("name", ps.name).put("value", r(ps.value))
                    .put("names", JSONArray(ps.names)).put("poses", JSONArray().apply { ps.poses.forEach { put(poseToJson(it)) } }))
            }
        })
        if (p.grains.isNotEmpty()) o.put("grains", JSONObject().apply { p.grains.forEach { (k, b) -> put(k, encodeBitmap(b)) } })
        o.put("layers", JSONArray().apply { p.layers.forEach { put(layerToJson(it)) } })
        return o
    }

    fun layerToJson(l: Layer): JSONObject {
        val lo = JSONObject()
        lo.put("id", l.id)
        lo.put("name", l.name)
        lo.put("type", l.type.name)
        lo.put("visible", l.visible)
        lo.put("opacity", r(l.opacity))
        lo.put("locked", l.locked)
        l.parentId?.let { lo.put("parent", it) }
        if (l.pivotX != null && l.pivotY != null) lo.put("pivot", JSONArray().put(r(l.pivotX!!)).put(r(l.pivotY!!)))
        if (l.depth != 1f) lo.put("depth", r(l.depth))
        if (l.blend != BlendMode.NORMAL) lo.put("blend", l.blend.name)
        if (l.clip) lo.put("clip", true)
        if (l.clipInvert) lo.put("clipInv", true)
        if (l.rotMin != null && l.rotMax != null) lo.put("rotLim", JSONArray().put(r(l.rotMin!!)).put(r(l.rotMax!!)))
        l.sourceCharacter?.let { lo.put("srcChar", it) }
        if (l.characterRoot) lo.put("charRoot", true)
        l.patchOnto?.let { lo.put("patch", it); if (l.patchLine) lo.put("patchLine", true) }
        if (l.guide) lo.put("guide", true)
        l.syncWith?.let { lo.put("sync", it) }
        l.cloneOf?.let { lo.put("cloneOf", it) }
        l.deformer?.let { d ->
            lo.put("deform", JSONObject().put("k", d.kind).put("rest", floatsToString(d.rest, 100f))
                .put("keys", JSONArray().apply { d.keys.forEach { (f, v) -> put(JSONArray().put(f).put(floatsToString(v, 100f))) } }))
        }
        if (!l.effects.isEmpty) lo.put("fx", fxToJson(l.effects))
        if (l.effectKeys.isNotEmpty()) lo.put("fxKeys", JSONArray().apply { l.effectKeys.forEach { (f, e) -> put(JSONObject().put("f", f).put("fx", fxToJson(e))) } })
        l.particles?.let { lo.put("particles", particlesToJson(it)) }
        l.imageData?.let { lo.put("image", it) }
        l.imageRect?.let { lo.put("imgRect", JSONArray().put(r(it.left)).put(r(it.top)).put(r(it.right)).put(r(it.bottom))) }
        val pool = l.pool()
        val index = IdentityHashMap<Drawing, Int>()
        val pa = JSONArray()
        pool.forEachIndexed { i, d ->
            index[d] = i
            val sa = JSONArray()
            d.strokes.forEach { sa.put(strokeToJson(it)) }
            pa.put(JSONObject().put("n", d.name).put("s", sa).apply { if (d.mark != 0) put("m", d.mark) })
        }
        lo.put("pool", pa)
        lo.put("exposure", JSONArray().apply { l.drawings.forEach { (f, d) -> put(JSONArray().put(f).put(index[d])) } })
        val ta = JSONArray()
        for ((f, t) in l.transforms) {
            val to = JSONObject().put("f", f).put("tx", r(t.tx)).put("ty", r(t.ty)).put("r", r(t.rotation))
                .put("sx", r(t.sx)).put("sy", r(t.sy))
            if (t.alpha != 1f) to.put("a", r(t.alpha))
            if (t.shake != 0f) to.put("sh", r(t.shake))
            if (t.interp != Interp.LINEAR) to.put("i", t.interp.name)
            if (t.interp == Interp.BEZIER) to.put("b", JSONArray().put(r(t.bx1)).put(r(t.by1)).put(r(t.bx2)).put(r(t.by2)))
            ta.put(to)
        }
        lo.put("transforms", ta)
        if (l.bones.isNotEmpty()) {
            lo.put("bones", JSONArray().apply { l.bones.forEach { put(JSONArray().put(it.parent).put(r(it.x)).put(r(it.y)).put(r(it.length)).put(r(it.angle)).put(it.name).put(r(it.minA)).put(r(it.maxA)).put(it.ikLock)) } })
            if (!l.limitsOn) lo.put("limitsOff", true)
            if (l.controllers.isNotEmpty()) lo.put("controllers", JSONArray().apply {
                l.controllers.forEach { c ->
                    put(JSONObject().put("name", c.name).put("t", JSONArray().apply { c.targets.forEach { (k, v) -> put(JSONArray().put(k).put(r(v))) } }))
                }
            })
            lo.put("boneKeys", JSONArray().apply { l.boneKeys.forEach { (f, v) -> put(JSONArray().put(f).put(floatsToString(v, 100f))) } })
        }
        return lo
    }

    private fun fxToJson(e: LayerEffects) = JSONObject().put("blur", r(e.blur)).put("glow", r(e.glow)).put("glowColor", e.glowColor)
        .put("shadow", r(e.shadow)).put("shadowColor", e.shadowColor).put("hue", r(e.hue))
        .put("sat", r(e.saturation)).put("bri", r(e.brightness)).put("con", r(e.contrast))
        .put("wave", r(e.wave)).put("waveL", r(e.waveLength)).put("waveS", r(e.waveSpeed))

    private fun fxFromJson(o: JSONObject) = LayerEffects(
        o.optDouble("blur", 0.0).toFloat(), o.optDouble("glow", 0.0).toFloat(), o.optInt("glowColor", 0xFFFFE082.toInt()),
        o.optDouble("shadow", 0.0).toFloat(), o.optInt("shadowColor", 0x99000000.toInt()), o.optDouble("hue", 0.0).toFloat(),
        o.optDouble("sat", 1.0).toFloat(), o.optDouble("bri", 0.0).toFloat(), o.optDouble("con", 1.0).toFloat(),
        o.optDouble("wave", 0.0).toFloat(), o.optDouble("waveL", 200.0).toFloat(), o.optDouble("waveS", 1.0).toFloat(),
    )

    private fun particlesToJson(s: ParticleSettings) = JSONObject().put("preset", s.preset.name).put("rate", r(s.rate))
        .put("speed", r(s.speed)).put("angle", r(s.angle)).put("spread", r(s.spread)).put("gravity", r(s.gravity))
        .put("wind", r(s.wind)).put("size", r(s.size)).put("life", r(s.life)).put("color", s.color).put("seed", s.seed)
        .apply { s.spriteLayerId?.let { put("sprite", it) } }

    private fun particlesFromJson(o: JSONObject): ParticleSettings {
        val preset = runCatching { ParticlePreset.valueOf(o.optString("preset")) }.getOrDefault(ParticlePreset.RAIN)
        val d = ParticleSettings.of(preset)
        return ParticleSettings(
            preset, o.optDouble("rate", d.rate.toDouble()).toFloat(), o.optDouble("speed", d.speed.toDouble()).toFloat(),
            o.optDouble("angle", d.angle.toDouble()).toFloat(), o.optDouble("spread", d.spread.toDouble()).toFloat(),
            o.optDouble("gravity", d.gravity.toDouble()).toFloat(), o.optDouble("wind", d.wind.toDouble()).toFloat(),
            o.optDouble("size", d.size.toDouble()).toFloat(), o.optDouble("life", d.life.toDouble()).toFloat(),
            o.optInt("color", d.color), o.optInt("seed", d.seed), o.optString("sprite", "").ifEmpty { null },
        )
    }

    /** Pose (bibliothèque ou curseur de poses) : transformations, os, dessins exposés. */
    fun poseToJson(pose: PoseData): JSONObject {
        val p = JSONObject()
        for ((k, t) in pose.transforms) {
            p.put(k, JSONArray().put(t.tx.toDouble()).put(t.ty.toDouble()).put(t.rotation.toDouble())
                .put(t.sx.toDouble()).put(t.sy.toDouble()).put(t.alpha.toDouble()))
        }
        val o = JSONObject().put("pose", p)
        if (pose.bones.isNotEmpty()) o.put("bones", JSONObject().apply {
            for ((k, a) in pose.bones) put(k, JSONArray().apply { a.forEach { put(it.toDouble()) } })
        })
        if (pose.drawings.isNotEmpty()) o.put("drawings", JSONObject(pose.drawings as Map<*, *>))
        return o
    }

    fun poseFromJson(o: JSONObject): PoseData {
        val p = o.getJSONObject("pose")
        val out = HashMap<String, Transform>()
        for (k in p.keys()) {
            val a = p.getJSONArray(k)
            out[k] = Transform(
                a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(),
                a.getDouble(3).toFloat(), a.getDouble(4).toFloat(), a.optDouble(5, 1.0).toFloat(), 0f, Interp.LINEAR,
            )
        }
        val bones = HashMap<String, FloatArray>()
        o.optJSONObject("bones")?.let { b ->
            for (k in b.keys()) { val a = b.getJSONArray(k); bones[k] = FloatArray(a.length()) { a.getDouble(it).toFloat() } }
        }
        val drawings = HashMap<String, String>()
        o.optJSONObject("drawings")?.let { d -> for (k in d.keys()) drawings[k] = d.getString(k) }
        return PoseData(out, bones, drawings)
    }

    fun strokeToJson(s: Stroke): JSONObject {
        val o = JSONObject()
        o.put("k", s.kind.name)
        o.put("c", s.color)
        o.put("w", r(s.width))
        s.fillColor?.let { o.put("fl", it) }
        o.put("p", floatsToString(s.points, 10f))
        s.pressures?.let { o.put("pr", floatsToString(it, 100f)) }
        if (s.style != BrushStyle.SMOOTH) o.put("st", s.style.name)
        s.text?.let { o.put("t", it) }
        if (s.font != 0) o.put("fo", s.font)
        if (s.angle != 0f) o.put("a", r(s.angle))
        if (s.reveal != 0f) o.put("rv", r(s.reveal))
        if (s.fillType != FillType.SOLID) o.put("ft", s.fillType.name)
        s.fillColor2?.let { o.put("fl2", it) }
        if (s.textAnim != 0) o.put("ta", s.textAnim)
        if (s.art != Art.LINE) o.put("art", s.art)
        if (s.bone >= 0) o.put("bn", s.bone)
        if (s.pressureFx != 0) o.put("pf", s.pressureFx)
        if (s.invisible) o.put("inv", true)
        if (s.style == BrushStyle.SCATTER) { o.put("sc", r(s.scatter)); o.put("sn", s.stamps); s.grain?.let { o.put("gr", it) } }
        return o
    }

    private fun floatsToString(a: FloatArray, scale: Float): String {
        val sb = StringBuilder(a.size * 6)
        for (i in a.indices) {
            if (i > 0) sb.append(',')
            if (a[i].isNaN()) { sb.append("N"); continue }
            sb.append(Math.round(a[i] * scale) / scale.toDouble())
        }
        return sb.toString()
    }

    private fun parseFloats(s: String): FloatArray {
        if (s.isEmpty()) return FloatArray(0)
        val parts = s.split(',')
        return FloatArray(parts.size) { if (parts[it] == "N") Float.NaN else parts[it].toFloat() }
    }

    fun fromJson(text: String): Project {
        val o = JSONObject(text)
        require(o.optString("format") == FORMAT) { "Ce fichier n'est pas un projet PixelPro Anim" }
        val p = Project(
            o.optString("name", "Sans titre"), o.optInt("width", 1920), o.optInt("height", 1080),
            o.optInt("fps", 12), o.optInt("frameCount", 24),
        )
        p.background = o.optInt("background", -1)
        p.characterId = o.optString("characterId", "").ifEmpty { null }
        p.notes = o.optString("notes", "").ifEmpty { null }
        o.optJSONArray("palette")?.let { a -> for (i in 0 until a.length()) p.palette.add(a.getInt(i)) }
        o.optJSONArray("markers")?.let { a ->
            for (i in 0 until a.length()) { val m = a.getJSONArray(i); p.markers[m.getInt(0)] = m.getString(1) }
        }
        fun clip(a: JSONObject) = AudioClip(
            a.optString("name", "Son"), a.optString("mime", "audio/mpeg"), a.getString("data"),
            a.optLong("duration", 0), parseFloats(a.optString("peaks", "")),
            a.optInt("offset", 0), a.optDouble("volume", 1.0).toFloat(),
        )
        o.optJSONObject("audio")?.let { p.audioTracks.add(clip(it)) }
        o.optJSONArray("tracks")?.let { t -> for (i in 0 until t.length()) p.audioTracks.add(clip(t.getJSONObject(i))) }
        o.optJSONObject("grade")?.let { g ->
            p.grade = ColorGrade(g.optDouble("sh", 0.0).toFloat(), g.optDouble("mid", 0.0).toFloat(), g.optDouble("hi", 0.0).toFloat(),
                g.optDouble("con", 0.0).toFloat(), g.optDouble("sat", 1.0).toFloat(), g.optDouble("temp", 0.0).toFloat())
        }
        o.optJSONArray("poseSliders")?.let { a ->
            for (i in 0 until a.length()) runCatching {
                val ps = a.getJSONObject(i)
                val n = ps.getJSONArray("names"); val po = ps.getJSONArray("poses")
                p.poseSliders.add(PoseSlider(ps.getString("name"), (0 until n.length()).map { n.getString(it) },
                    (0 until po.length()).map { poseFromJson(po.getJSONObject(it)) }, ps.optDouble("value", 0.0).toFloat()))
            }
        }
        o.optJSONObject("grains")?.let { g ->
            for (k in g.keys()) decodeBitmap(g.getString(k))?.let { b ->
                val m = com.pixelpro.anim.engine.Grains.normalize(b)
                p.grains[k] = m
                com.pixelpro.anim.engine.Grains.register(k, m)
            }
        }
        val layers = o.optJSONArray("layers") ?: JSONArray()
        for (i in 0 until layers.length()) p.layers.add(layerFromJson(layers.getJSONObject(i)))
        linkClones(p)
        if (p.layers.none { it.type != LayerType.CAMERA }) p.layers.add(0, Layer("Calque 1").apply { drawings[0] = Drawing("1") })
        if (p.palette.isEmpty()) p.palette.addAll(Project.DEFAULT_PALETTE)
        p.frameCount = maxOf(1, p.frameCount, p.lastUsedFrame() + 1)
        return p
    }

    fun layerFromJson(lo: JSONObject): Layer {
        val type = runCatching { LayerType.valueOf(lo.optString("type", "VECTOR")) }.getOrDefault(LayerType.VECTOR)
        val l = Layer(lo.optString("name", "Calque"), type, lo.optString("id", "").ifEmpty { Layer.newId() })
        l.visible = lo.optBoolean("visible", true)
        l.opacity = lo.optDouble("opacity", 1.0).toFloat()
        l.locked = lo.optBoolean("locked", false)
        l.guide = lo.optBoolean("guide", false)
        l.parentId = lo.optString("parent", "").ifEmpty { null }
        lo.optJSONArray("pivot")?.let { l.pivotX = it.getDouble(0).toFloat(); l.pivotY = it.getDouble(1).toFloat() }
        l.depth = lo.optDouble("depth", 1.0).toFloat()
        l.blend = runCatching { BlendMode.valueOf(lo.optString("blend", "NORMAL")) }.getOrDefault(BlendMode.NORMAL)
        l.clip = lo.optBoolean("clip", false)
        l.clipInvert = lo.optBoolean("clipInv", false)
        lo.optJSONArray("rotLim")?.let { l.rotMin = it.getDouble(0).toFloat(); l.rotMax = it.getDouble(1).toFloat() }
        l.sourceCharacter = lo.optString("srcChar", "").ifEmpty { null }
        l.characterRoot = lo.optBoolean("charRoot", false)
        l.patchOnto = lo.optString("patch", "").ifEmpty { null }
        l.patchLine = lo.optBoolean("patchLine", false)
        l.syncWith = lo.optString("sync", "").ifEmpty { null }
        l.cloneOf = lo.optString("cloneOf", "").ifEmpty { null }
        lo.optJSONObject("deform")?.let { d ->
            val k = d.optInt("k", Deformer.ENVELOPE)
            val rest = parseFloats(d.getString("rest"))
            if (rest.size == (if (k == Deformer.ENVELOPE) 18 else 8)) {
                val df = Deformer(k, rest)
                d.optJSONArray("keys")?.let { a -> for (i in 0 until a.length()) { val e = a.getJSONArray(i); val v = parseFloats(e.getString(1)); if (v.size == rest.size) df.keys[e.getInt(0)] = v } }
                l.deformer = df
            }
        }
        lo.optJSONObject("fx")?.let { l.effects = fxFromJson(it) }
        lo.optJSONArray("fxKeys")?.let { a -> for (i in 0 until a.length()) { val k = a.getJSONObject(i); l.effectKeys[k.getInt("f")] = fxFromJson(k.getJSONObject("fx")) } }
        lo.optJSONObject("particles")?.let { l.particles = particlesFromJson(it) }
        lo.optJSONArray("imgRect")?.let { a ->
            l.imageRect = android.graphics.RectF(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getDouble(3).toFloat())
        }
        if (lo.has("image")) {
            l.imageData = lo.getString("image")
            l.image = decodeBitmap(l.imageData!!)
        }
        if (lo.has("pool")) {
            val pa = lo.getJSONArray("pool")
            val pool = (0 until pa.length()).map { j ->
                val dob = pa.getJSONObject(j)
                val d = Drawing(dob.optString("n", ""))
                d.mark = dob.optInt("m", 0)
                val sa = dob.optJSONArray("s") ?: JSONArray()
                for (k in 0 until sa.length()) d.strokes.add(strokeFromJson(sa.getJSONObject(k)))
                d
            }
            val ex = lo.optJSONArray("exposure") ?: JSONArray()
            for (j in 0 until ex.length()) {
                val e = ex.getJSONArray(j)
                pool.getOrNull(e.getInt(1))?.let { l.drawings[e.getInt(0)] = it }
            }
            val used = java.util.IdentityHashMap<Drawing, Boolean>().also { m -> l.drawings.values.forEach { m[it] = true } }
            l.reserve = pool.filter { !used.containsKey(it) }.toMutableList()
        } else {
            // Format v1 : un dessin par clé
            val da = lo.optJSONArray("drawings") ?: JSONArray()
            for (j in 0 until da.length()) {
                val dob = da.getJSONObject(j)
                val d = Drawing("${j + 1}")
                val sa = dob.optJSONArray("s") ?: JSONArray()
                for (k in 0 until sa.length()) d.strokes.add(strokeFromJson(sa.getJSONObject(k)))
                l.drawings[dob.getInt("f")] = d
            }
        }
        lo.optJSONArray("bones")?.let { ba ->
            for (j in 0 until ba.length()) {
                val b = ba.getJSONArray(j)
                l.bones.add(Bone(b.getInt(0), b.getDouble(1).toFloat(), b.getDouble(2).toFloat(), b.getDouble(3).toFloat(), b.getDouble(4).toFloat(),
                    b.optString(5, ""), b.optDouble(6, -180.0).toFloat(), b.optDouble(7, 180.0).toFloat(), b.optBoolean(8, false)))
            }
        }
        l.limitsOn = !lo.optBoolean("limitsOff", false)
        lo.optJSONArray("controllers")?.let { ca ->
            for (j in 0 until ca.length()) {
                val c = ca.getJSONObject(j)
                val t = c.getJSONArray("t")
                l.controllers.add(PoseController(c.getString("name"), (0 until t.length()).associate { k -> t.getJSONArray(k).getInt(0) to t.getJSONArray(k).getDouble(1).toFloat() }))
            }
        }
        lo.optJSONArray("boneKeys")?.let { ka ->
            for (j in 0 until ka.length()) { val k = ka.getJSONArray(j); l.boneKeys[k.getInt(0)] = parseFloats(k.getString(1)) }
        }
        val ta = lo.optJSONArray("transforms") ?: JSONArray()
        for (j in 0 until ta.length()) {
            val t = ta.getJSONObject(j)
            val interp = when {
                t.has("i") -> runCatching { Interp.valueOf(t.getString("i")) }.getOrDefault(Interp.LINEAR)
                t.optBoolean("e", false) -> Interp.EASE
                else -> Interp.LINEAR
            }
            l.transforms[t.getInt("f")] = Transform(
                t.optDouble("tx", 0.0).toFloat(), t.optDouble("ty", 0.0).toFloat(), t.optDouble("r", 0.0).toFloat(),
                t.optDouble("sx", 1.0).toFloat(), t.optDouble("sy", 1.0).toFloat(), t.optDouble("a", 1.0).toFloat(),
                t.optDouble("sh", 0.0).toFloat(), interp,
                t.optJSONArray("b")?.optDouble(0, 0.25)?.toFloat() ?: 0.25f, t.optJSONArray("b")?.optDouble(1, 0.1)?.toFloat() ?: 0.1f,
                t.optJSONArray("b")?.optDouble(2, 0.25)?.toFloat() ?: 0.25f, t.optJSONArray("b")?.optDouble(3, 1.0)?.toFloat() ?: 1f,
            )
        }
        return l
    }

    fun strokeFromJson(o: JSONObject): Stroke {
        val kind = runCatching { ShapeKind.valueOf(o.getString("k")) }.getOrDefault(ShapeKind.FREEHAND)
        return Stroke(
            kind,
            parseFloats(o.optString("p", "")),
            if (o.has("pr")) parseFloats(o.getString("pr")) else null,
            o.optInt("c", -0x1000000),
            o.optDouble("w", 4.0).toFloat(),
            if (o.has("fl")) o.getInt("fl") else null,
            runCatching { BrushStyle.valueOf(o.optString("st", "SMOOTH")) }.getOrDefault(BrushStyle.SMOOTH),
            if (o.has("t")) o.getString("t") else null,
            o.optInt("fo", 0),
            o.optDouble("a", 0.0).toFloat(),
            o.optDouble("rv", 0.0).toFloat(),
            runCatching { FillType.valueOf(o.optString("ft", "SOLID")) }.getOrDefault(FillType.SOLID),
            if (o.has("fl2")) o.getInt("fl2") else null,
            o.optInt("ta", 0),
            o.optInt("art", if (kind == ShapeKind.REGION) Art.COLOUR else Art.LINE),
            o.optInt("bn", -1),
            o.optInt("pf", 0),
            o.optBoolean("inv", false),
            o.optDouble("sc", 0.6).toFloat(),
            o.optInt("sn", 3),
            if (o.has("gr")) o.getString("gr") else null,
        )
    }

    /**
     * Calques clonés : le fichier garde une copie autonome de la bibliothèque (lisible même sans la source),
     * puis chaque dessin est remplacé par celui de la source au même rang : le partage est rétabli.
     */
    fun linkClones(p: Project) {
        val parsed = p.layers.associateWith { it.pool() }
        p.relinkClones()
        for (l in p.layers) {
            val src = l.cloneSource ?: continue
            val sp = src.pool()
            val own = parsed.getValue(l)
            val map = java.util.IdentityHashMap<Drawing, Drawing>()
            own.forEachIndexed { i, d -> sp.getOrNull(i)?.let { map[d] = it } }
            for (k in l.drawings.keys.toList()) map[l.drawings[k]]?.let { l.drawings[k] = it }
            l.reserve = l.reserve.filter { it !in map }.toMutableList()
            l.reserve.forEach { if (src.reserve.none { r -> r === it }) src.reserve.add(it) }
            l.reserve.clear()
        }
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
