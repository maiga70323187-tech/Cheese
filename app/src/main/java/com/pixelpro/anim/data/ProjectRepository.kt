package com.pixelpro.anim.data

import android.content.Context
import android.graphics.Bitmap
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Résumé d'un projet pour la page d'accueil (sans charger tous les dessins). */
data class ProjectInfo(
    val file: File,
    val name: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val frames: Int,
    val layers: Int,
    val modified: Long,
    val thumb: File?,
    val broken: Boolean = false,
)

/**
 * Stockage des projets dans l'espace privé de l'application :
 *   projects/<nom>.ppa            projet (JSON)
 *   projects/.thumbs/<nom>.png    vignette (image 1)
 *   projects/.thumbs/<nom>.json   métadonnées pour un affichage rapide de la liste
 */
class ProjectRepository(context: Context, folder: String = "projects") {

    val dir: File = File(context.filesDir, folder).apply { mkdirs() }

    /** Fiche personnage portant cet identifiant (bibliothèque de personnages). */
    fun findCharacter(id: String): File? = dir.listFiles { f -> f.name.endsWith(ProjectIO.EXT) }
        ?.firstOrNull { f -> runCatching { org.json.JSONObject(f.readText()).optString("characterId") == id }.getOrDefault(false) }
    private val side: File = File(dir, ".thumbs").apply { mkdirs() }

    fun safeName(n: String) =
        n.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().take(60).ifEmpty { "Sans titre" }

    fun thumbFile(f: File) = File(side, f.nameWithoutExtension + ".png")
    private fun metaFile(f: File) = File(side, f.nameWithoutExtension + ".json")

    /** Fichier libre pour ce nom (« Nom (2) » si déjà pris). `except` = fichier courant autorisé. */
    fun uniqueFile(name: String, except: File? = null): File {
        val base = safeName(name)
        var f = File(dir, base + ProjectIO.EXT)
        var i = 2
        while (f.exists() && f != except) {
            f = File(dir, "$base ($i)${ProjectIO.EXT}")
            i++
        }
        return f
    }

    fun create(p: Project): File {
        val f = uniqueFile(p.name)
        p.name = f.nameWithoutExtension
        save(p, f)
        return f
    }

    fun save(p: Project, f: File) {
        ProjectIO.save(p, f)
        writeSidecars(p, f)
    }

    fun load(f: File): Project = ProjectIO.load(f)

    private fun writeSidecars(p: Project, f: File) {
        runCatching {
            val b = renderThumb(p)
            thumbFile(f).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
            b.recycle()
        }
        runCatching {
            val o = JSONObject()
                .put("name", p.name).put("width", p.width).put("height", p.height)
                .put("fps", p.fps).put("frames", p.frameCount).put("layers", p.layers.size)
            metaFile(f).writeText(o.toString())
        }
    }

    fun renderThumb(p: Project, maxSide: Int = 480): Bitmap {
        val s = maxSide / max(p.width, p.height).toFloat()
        val w = (p.width * s).roundToInt().coerceAtLeast(1)
        val h = (p.height * s).roundToInt().coerceAtLeast(1)
        return FrameRenderer.render(p, 0, w, h, transparent = false)
    }

    /** Liste des projets, du plus récent au plus ancien. À appeler hors du fil principal. */
    fun list(): List<ProjectInfo> {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(ProjectIO.EXT) } ?: return emptyList()
        return files.sortedByDescending { it.lastModified() }.map { info(it) }
    }

    fun info(f: File): ProjectInfo {
        val meta = metaFile(f)
        if (!meta.exists() || meta.lastModified() < f.lastModified() || !thumbFile(f).exists()) {
            // Projet ancien ou modifié ailleurs : régénérer vignette et métadonnées
            try {
                writeSidecars(load(f), f)
            } catch (e: Exception) {
                return ProjectInfo(f, f.nameWithoutExtension, 0, 0, 0, 0, 0, f.lastModified(), null, broken = true)
            }
        }
        return try {
            val o = JSONObject(meta.readText())
            ProjectInfo(
                f, o.optString("name", f.nameWithoutExtension), o.optInt("width"), o.optInt("height"),
                o.optInt("fps"), o.optInt("frames"), o.optInt("layers"), f.lastModified(),
                thumbFile(f).takeIf { it.exists() },
            )
        } catch (e: Exception) {
            ProjectInfo(f, f.nameWithoutExtension, 0, 0, 0, 0, 0, f.lastModified(), null, broken = true)
        }
    }

    fun delete(f: File) {
        f.delete()
        thumbFile(f).delete()
        metaFile(f).delete()
    }

    fun rename(f: File, newName: String): File {
        val p = load(f)
        val nf = uniqueFile(newName, except = f)
        p.name = nf.nameWithoutExtension
        save(p, nf)
        if (nf != f) delete(f)
        return nf
    }

    fun duplicate(f: File): File {
        val p = load(f)
        p.name = p.name + " copie"
        return create(p)
    }

    /** Importe un fichier .ppa (sauvegarde, envoi WhatsApp…) après validation du format. */
    fun import(input: InputStream): File {
        val p = ProjectIO.fromJson(input.bufferedReader().readText())
        return create(p)
    }
}
