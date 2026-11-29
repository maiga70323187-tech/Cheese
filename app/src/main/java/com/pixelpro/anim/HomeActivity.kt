package com.pixelpro.anim

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.pixelpro.anim.data.ProjectInfo
import com.pixelpro.anim.data.ProjectRepository
import com.pixelpro.anim.export.MediaSaver
import com.pixelpro.anim.ui.ProjectDialogs
import com.pixelpro.anim.ui.ProjectSettings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** Page d'accueil : mes projets (vignettes), création, import et gestion des projets. */
class HomeActivity : Activity() {

    private lateinit var repo: ProjectRepository
    private var projects: List<ProjectInfo> = emptyList()
    private var loading = true
    private var toast: Toast? = null
    private val dp: Float get() = resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = ProjectRepository(this)
        render()
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        render()
    }

    private fun reload() {
        Thread {
            val list = runCatching { repo.list() }.getOrDefault(emptyList())
            runOnUiThread {
                projects = list
                loading = false
                render()
            }
        }.start()
    }

    // ------------------------------------------------------------------ Navigation

    private fun open(f: File) {
        startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_FILE, f.absolutePath))
    }

    private fun createAndOpen(s: ProjectSettings) {
        val f = repo.create(s.newProject())
        open(f)
    }

    private fun quickCreate(fmt: ProjectDialogs.Format) {
        createAndOpen(ProjectSettings(ProjectDialogs.defaultName(), fmt.w, fmt.h, 12, 24, 0xFFFFFFFF.toInt()))
    }

    // ------------------------------------------------------------------ Interface

    private fun rounded(color: Int, r: Float = 12f) = GradientDrawable().apply { setColor(color); cornerRadius = r * dp }

    private fun text(t: String, size: Float, color: Int = TEXT, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }


    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(px(16), px(16), px(16), px(8))
        }

        // En-tête
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            background = rounded(PANEL, 14f)
        }, LinearLayout.LayoutParams(px(56), px(56)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(12), 0, 0, 0) }
        titles.addView(text("PixelPro Anim", 22f, TEXT, true))
        titles.addView(text("Studio d'animation 2D", 13f, TEXT_DIM))
        header.addView(titles, LinearLayout.LayoutParams(0, WRAP, 1f))
        header.addView(text("ⓘ  Aide", 13f, TEXT_DIM).apply {
            background = rounded(PANEL2, 16f)
            setPadding(px(12), px(7), px(12), px(7))
            setOnClickListener { showAbout() }
        })
        root.addView(header)

        // Actions principales
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(16), 0, px(4)) }
        actions.addView(text("＋  Nouveau projet", 15f, 0xFF15161A.toInt(), true).apply {
            gravity = Gravity.CENTER
            background = rounded(ACCENT)
            setPadding(px(12), px(14), px(12), px(14))
            setOnClickListener { ProjectDialogs.show(this@HomeActivity, null) { createAndOpen(it) } }
        }, LinearLayout.LayoutParams(0, WRAP, 1.3f).apply { rightMargin = px(8) })
        actions.addView(text("⤓  Importer", 14f, TEXT).apply {
            gravity = Gravity.CENTER
            background = rounded(PANEL2)
            setPadding(px(12), px(14), px(12), px(14))
            setOnClickListener { pickProjectFile() }
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        root.addView(actions)

        // Démarrage rapide
        root.addView(text("Démarrage rapide", 12f, TEXT_DIM).apply { setPadding(0, px(10), 0, px(4)) })
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (f in ProjectDialogs.FORMATS) {
            chips.addView(text(chipIcon(f) + "  " + f.short, 13f).apply {
                background = rounded(PANEL2, 18f)
                setPadding(px(14), px(8), px(14), px(8))
                setOnClickListener { quickCreate(f) }
            }, LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = px(8) })
        }
        root.addView(HorizontalScrollView(this).apply { addView(chips); isHorizontalScrollBarEnabled = false })

        // Liste des projets
        val count = if (loading) "" else "  (${projects.size})"
        root.addView(text("Mes projets$count", 16f, TEXT, true).apply { setPadding(0, px(18), 0, px(8)) })

        val content: View = when {
            loading -> text("Chargement…", 14f, TEXT_DIM).apply { gravity = Gravity.CENTER; setPadding(0, px(40), 0, 0) }
            projects.isEmpty() -> emptyState()
            else -> grid()
        }
        root.addView(content, LinearLayout.LayoutParams(MATCH, WRAP))
        // Toute la page défile d'un bloc (indispensable en paysage sur téléphone)
        setContentView(ScrollView(this).apply {
            setBackgroundColor(BG)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(root)
        })
    }

    private fun chipIcon(f: ProjectDialogs.Format) = when {
        f.h > f.w -> "▯"
        f.h == f.w -> "□"
        else -> "▭"
    }

    private fun emptyState(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(px(24), px(36), px(24), 0)
        addView(text("🎬", 48f).apply { gravity = Gravity.CENTER })
        addView(text("Aucun projet pour l'instant", 16f, TEXT, true).apply { gravity = Gravity.CENTER; setPadding(0, px(12), 0, px(6)) })
        addView(text(
            "Touchez « Nouveau projet » ou choisissez un format de démarrage rapide (Reels, YouTube…). " +
                "Vos projets apparaîtront ici avec un aperçu.", 13f, TEXT_DIM
        ).apply { gravity = Gravity.CENTER })
    }

    private fun grid(): View {
        val widthDp = resources.configuration.screenWidthDp
        val cols = max(2, widthDp / 190)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        projects.chunked(cols).forEach { rowItems ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (i in 0 until cols) {
                val item = rowItems.getOrNull(i)
                val v = if (item != null) card(item) else View(this)
                row.addView(v, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(px(4), px(4), px(4), px(4)) })
            }
            list.addView(row)
        }
        return list
    }

    private fun card(info: ProjectInfo): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(PANEL)
            setPadding(px(8), px(8), px(8), px(10))
            isClickable = true
            setOnClickListener { if (info.broken) showOptions(info) else open(info.file) }
            setOnLongClickListener { showOptions(info); true }
        }
        val thumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = rounded(0xFF0E0F13.toInt(), 8f)
            contentDescription = info.name
        }
        card.addView(thumb, LinearLayout.LayoutParams(MATCH, px(112)))
        info.thumb?.let { tf ->
            Thread {
                val b = runCatching { BitmapFactory.decodeFile(tf.absolutePath) }.getOrNull()
                if (b != null) runOnUiThread { thumb.setImageBitmap(b) }
            }.start()
        }
        val nameRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(8), 0, 0) }
        nameRow.addView(text(info.name, 14f, TEXT, true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        nameRow.addView(text("⋮", 18f, TEXT_DIM).apply {
            setPadding(px(10), 0, px(4), 0)
            setOnClickListener { showOptions(info) }
        })
        card.addView(nameRow)
        val details = if (info.broken) "⚠️ Fichier illisible" else {
            val ratio = ProjectDialogs.ratioLabel(info.width, info.height)
            val secs = if (info.fps > 0) info.frames / info.fps.toFloat() else 0f
            String.format(Locale.FRANCE, "%s%s · %d img · %.1f s", if (ratio.isNotEmpty()) "$ratio · " else "", "${info.width}×${info.height}", info.frames, secs)
        }
        card.addView(text(details, 11f, TEXT_DIM).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, px(2), 0, 0) })
        card.addView(text("Modifié " + dateLabel(info.modified), 11f, TEXT_DIM).apply { setPadding(0, px(1), 0, 0) })
        return card
    }

    private fun dateLabel(t: Long): String {
        val now = System.currentTimeMillis()
        val day = SimpleDateFormat("yyyyMMdd", Locale.FRANCE)
        val hm = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(t))
        return when (day.format(Date(t))) {
            day.format(Date(now)) -> "aujourd'hui à $hm"
            day.format(Date(now - 86_400_000L)) -> "hier à $hm"
            else -> "le " + SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date(t))
        }
    }

    // ------------------------------------------------------------------ Gestion d'un projet

    private fun showOptions(info: ProjectInfo) {
        val items = arrayOf("▶  Ouvrir", "✏️  Renommer", "⧉  Dupliquer", "📤  Exporter / partager (.ppa)", "🗑  Supprimer")
        AlertDialog.Builder(this)
            .setTitle(info.name)
            .setItems(items) { _, w ->
                when (w) {
                    0 -> open(info.file)
                    1 -> rename(info)
                    2 -> runSafely("Duplication impossible") { repo.duplicate(info.file); toast("Copie créée") }
                    3 -> share(info)
                    4 -> confirmDelete(info)
                }
            }
            .show()
    }

    private fun rename(info: ProjectInfo) {
        val e = EditText(this).apply { setSingleLine(); setText(info.name); selectAll() }
        val box = LinearLayout(this).apply { setPadding(px(22), px(8), px(22), 0); addView(e, LinearLayout.LayoutParams(MATCH, WRAP)) }
        AlertDialog.Builder(this)
            .setTitle("Renommer le projet")
            .setView(box)
            .setPositiveButton("Renommer") { _, _ ->
                val n = e.text.toString().trim()
                if (n.isNotEmpty() && n != info.name) runSafely("Renommage impossible") { repo.rename(info.file, n) }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun confirmDelete(info: ProjectInfo) {
        AlertDialog.Builder(this)
            .setTitle("Supprimer « ${info.name} » ?")
            .setMessage("Le projet et tous ses dessins seront définitivement effacés. Pensez à l'exporter (.ppa) si vous voulez en garder une copie.")
            .setPositiveButton("Supprimer") { _, _ ->
                repo.delete(info.file)
                if (getSharedPreferences("pixelpro_anim", MODE_PRIVATE).getString("last", null) == info.file.name) {
                    getSharedPreferences("pixelpro_anim", MODE_PRIVATE).edit().remove("last").apply()
                }
                toast("Projet supprimé")
                reload()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun share(info: ProjectInfo) {
        Thread {
            try {
                val saved = MediaSaver.saveDownload(this, info.file, info.file.name)
                runOnUiThread {
                    val b = AlertDialog.Builder(this)
                        .setTitle("Projet exporté ✅")
                        .setMessage("Copie enregistrée dans : ${saved.location}\n\nCe fichier .ppa peut être envoyé (WhatsApp, e-mail, clé USB) puis importé sur un autre téléphone avec « Importer ».")
                        .setNegativeButton("OK", null)
                    saved.uri?.let { uri ->
                        b.setPositiveButton("Partager") { _, _ ->
                            val i = Intent(Intent.ACTION_SEND).apply {
                                type = "application/octet-stream"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            try { startActivity(Intent.createChooser(i, "Partager le projet")) } catch (e: ActivityNotFoundException) { toast("Aucune application de partage") }
                        }
                    }
                    b.show()
                }
            } catch (e: Exception) {
                runOnUiThread { alert("Export impossible", e.message ?: e.toString()) }
            }
        }.start()
    }

    private fun runSafely(errTitle: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            alert(errTitle, e.message ?: e.toString())
        }
        reload()
    }

    // ------------------------------------------------------------------ Import .ppa

    private fun pickProjectFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, REQ_IMPORT)
        } catch (e: ActivityNotFoundException) {
            toast("Aucun gestionnaire de fichiers disponible")
        }
    }

    @Deprecated("API Activity classique")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK || uri == null) return
        Thread {
            try {
                val f = contentResolver.openInputStream(uri)?.use { repo.import(it) } ?: error("Fichier illisible")
                runOnUiThread { toast("Projet importé : ${f.nameWithoutExtension}"); reload() }
            } catch (e: Exception) {
                runOnUiThread {
                    alert("Import impossible", "Ce fichier n'est pas un projet PixelPro Anim (.ppa) valide.\n\n${e.message ?: ""}")
                }
            }
        }.start()
    }

    // ------------------------------------------------------------------ Divers

    private fun toast(m: String) {
        toast?.cancel()
        toast = Toast.makeText(this, m, Toast.LENGTH_SHORT).also { it.show() }
    }

    private fun alert(t: String, m: String) {
        AlertDialog.Builder(this).setTitle(t).setMessage(m).setPositiveButton("OK", null).show()
    }

    private fun showAbout() {
        alert(
            "PixelPro Anim ${BuildConfigCompat.versionName(this)}",
            "Studio d'animation 2D vectorielle pour Android, conçu pour les formations PixelPro.\n\n" +
                "• Touchez un projet pour l'ouvrir, appui long ou ⋮ pour le renommer, le dupliquer, l'exporter ou le supprimer.\n" +
                "• Les projets sont enregistrés automatiquement sur le téléphone.\n" +
                "• Pour sauvegarder ou transférer un projet : ⋮ › Exporter (.ppa), puis « Importer » sur l'autre appareil."
        )
    }

    companion object {
        private const val REQ_IMPORT = 51
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val BG = 0xFF121318.toInt()
        private const val PANEL = 0xFF1B1C21.toInt()
        private const val PANEL2 = 0xFF2A2C33.toInt()
        private const val ACCENT = 0xFFF5A623.toInt()
        private const val TEXT = 0xFFE8E8E8.toInt()
        private const val TEXT_DIM = 0xFF9AA0AA.toInt()
    }
}
