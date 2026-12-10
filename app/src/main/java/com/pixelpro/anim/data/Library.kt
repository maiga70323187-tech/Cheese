package com.pixelpro.anim.data

import android.content.Context
import com.pixelpro.anim.model.PoseData
import com.pixelpro.anim.model.Interp
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.model.Transform
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Bibliothèque partagée entre projets : éléments (personnages, accessoires, décors — avec leur rig)
 * et poses (transformations, angles des os et dessins exposés par nom de calque, réutilisables sur des rigs compatibles).
 */
class Library(context: Context) {

    enum class Kind { ELEMENT, POSE }

    data class Item(val file: File, val kind: Kind, val name: String, val category: String, val modified: Long)

    val dir: File = File(context.filesDir, "library").apply { mkdirs() }

    companion object {
        val CATEGORIES = listOf("Personnage", "Accessoire", "Décor", "Effet", "Autre")
    }

    private fun safe(n: String) = n.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().take(50).ifEmpty { "Élément" }

    private fun newFile(prefix: String, name: String): File {
        var f = File(dir, "$prefix-${safe(name)}.json")
        var i = 2
        while (f.exists()) { f = File(dir, "$prefix-${safe(name)} ($i).json"); i++ }
        return f
    }

    fun list(kind: Kind? = null): List<Item> =
        (dir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()).mapNotNull { f ->
            runCatching {
                val o = JSONObject(f.readText())
                Item(f, Kind.valueOf(o.getString("kind")), o.optString("name", f.nameWithoutExtension), o.optString("category", "Autre"), f.lastModified())
            }.getOrNull()
        }.filter { kind == null || it.kind == kind }.sortedWith(compareBy({ it.category }, { it.name.lowercase() }))

    fun saveElement(name: String, category: String, layers: List<Layer>): File {
        val f = newFile("element", name)
        val o = JSONObject().put("kind", Kind.ELEMENT.name).put("name", name).put("category", category)
            .put("layers", JSONArray().apply { layers.forEach { put(ProjectIO.layerToJson(it)) } })
        f.writeText(o.toString())
        return f
    }

    fun loadElement(item: Item): List<Layer> {
        val a = JSONObject(item.file.readText()).getJSONArray("layers")
        return (0 until a.length()).map { ProjectIO.layerFromJson(a.getJSONObject(it)) }
    }

    fun savePose(name: String, pose: Map<String, Transform>): File = savePose(name, PoseData(pose))

    fun savePose(name: String, pose: PoseData): File {
        val f = newFile("pose", name)
        f.writeText(ProjectIO.poseToJson(pose).put("kind", Kind.POSE.name).put("name", name).put("category", "Pose").toString())
        return f
    }

    fun loadPose(item: Item): PoseData = ProjectIO.poseFromJson(JSONObject(item.file.readText()))

    fun delete(item: Item) { item.file.delete() }
}
