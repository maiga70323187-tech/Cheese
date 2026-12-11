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
    private lateinit var charRepo: ProjectRepository
    private var characters: List<ProjectInfo> = emptyList()
    private var projects: List<ProjectInfo> = emptyList()
    private var loading = true
    private var toast: Toast? = null
    private val dp: Float get() = resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = ProjectRepository(this)
        charRepo = ProjectRepository(this, "characters")
        render()
        if (savedInstanceState == null) showWhatsNew()
    }

    /** Après chaque mise à jour : fenêtre « Nouveautés » (une seule fois par version), preuve que la nouvelle version est installée. */
    private fun showWhatsNew() {
        val prefs = getSharedPreferences("pixelpro_anim", MODE_PRIVATE)
        val v = BuildConfigCompat.versionName(this)
        if (v.isEmpty() || prefs.getString("whatsNewSeen", "") == v) return
        prefs.edit().putString("whatsNewSeen", v).apply()
        AlertDialog.Builder(this).setTitle("Nouveautés de la version $v")
            .setMessage(WHATS_NEW)
            .setPositiveButton("OK", null).show()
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
            val prefs = getSharedPreferences("pixelpro_anim", MODE_PRIVATE)
            if (!prefs.getBoolean("stickpack_v1", false)) {
                // Premier lancement : installer les 3 personnages fournis (déjà riggés)
                runCatching { com.pixelpro.anim.engine.StickmanPack.install(this, charRepo) }
                prefs.edit().putBoolean("stickpack_v1", true).apply()
            }
            val list = runCatching { repo.list() }.getOrDefault(emptyList())
            val chars = runCatching { charRepo.list() }.getOrDefault(emptyList())
            runOnUiThread {
                projects = list
                characters = chars
                loading = false
                render()
            }
        }.start()
    }

    // ------------------------------------------------------------------ Navigation

    private fun open(f: File, character: Boolean = false, startImage: Boolean = false) {
        startActivity(Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_FILE, f.absolutePath)
            .putExtra(MainActivity.EXTRA_CHARACTER, character)
            .putExtra(MainActivity.EXTRA_START_IMAGE, startImage))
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
    private fun outlined(color: Int, r: Float = 12f) = GradientDrawable().apply { setColor(color); cornerRadius = r * dp; setStroke(px(1), 0x2214213D) }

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

        // En-tête : logo, nom, aide
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            background = rounded(PANEL, 12f)
        }, LinearLayout.LayoutParams(px(42), px(42)))
        header.addView(text("PixelPro Anim", 19f, TEXT, true).apply { setPadding(px(12), 0, 0, 0) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        header.addView(ImageView(this).apply {
            setImageDrawable(com.pixelpro.anim.ui.Icons.IconDrawable("help", TEXT_DIM, px(22)))
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = "Aide"
            isClickable = true
            setOnClickListener { showAbout() }
        }, LinearLayout.LayoutParams(px(42), px(42)))
        root.addView(header)

        // Démarrage rapide
        root.addView(text("Démarrage rapide", 12f, TEXT_DIM).apply { setPadding(0, px(14), 0, px(6)) })
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (f in ProjectDialogs.FORMATS) {
            chips.addView(text(f.short, 13f).apply {
                setCompoundDrawablesWithIntrinsicBounds(icon(chipIcon(f), TEXT, 18), null, null, null)
                compoundDrawablePadding = px(7)
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(PANEL2, 18f)
                setPadding(px(14), px(8), px(14), px(8))
                setOnClickListener { quickCreate(f) }
            }, LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = px(8) })
        }
        root.addView(HorizontalScrollView(this).apply { addView(chips); isHorizontalScrollBarEnabled = false })

        // Personnages
        root.addView(text("Mes personnages" + if (loading) "" else "  (${characters.size})", 16f, TEXT, true).apply {
            setCompoundDrawablesWithIntrinsicBounds(icon("user", ACCENT, 20), null, null, null)
            compoundDrawablePadding = px(8)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(18), 0, px(4))
        })
        root.addView(text("Créez, riggez et réutilisez vos personnages dans tous vos projets (Menu › Insérer un personnage).", 12f, TEXT_DIM).apply { setPadding(0, 0, 0, px(6)) })
        val charRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        charRow.addView(text("Nouveau\npersonnage", 13f, 0xFFFFFFFF.toInt(), true).apply {
            setCompoundDrawablesWithIntrinsicBounds(null, icon("plus", 0xFFFFFFFF.toInt(), 30), null, null)
            compoundDrawablePadding = px(8)
            gravity = Gravity.CENTER
            background = rounded(ACCENT)
            setOnClickListener { newCharacter() }
        }, LinearLayout.LayoutParams(px(110), px(150)).apply { rightMargin = px(8) })
        for (c in characters) charRow.addView(characterCard(c), LinearLayout.LayoutParams(px(110), px(150)).apply { rightMargin = px(8) })
        root.addView(HorizontalScrollView(this).apply { addView(charRow); isHorizontalScrollBarEnabled = false })

        // Liste des projets
        val count = if (loading) "" else "  (${projects.size})"
        root.addView(text("Mes projets$count", 16f, TEXT, true).apply {
            setCompoundDrawablesWithIntrinsicBounds(icon("film", ACCENT, 20), null, null, null)
            compoundDrawablePadding = px(8)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(18), 0, px(8))
        })

        val content: View = when {
            loading -> text("Chargement…", 14f, TEXT_DIM).apply { gravity = Gravity.CENTER; setPadding(0, px(40), 0, 0) }
            projects.isEmpty() -> emptyState()
            else -> grid()
        }
        root.addView(content, LinearLayout.LayoutParams(MATCH, WRAP))
        // Toute la page défile d'un bloc (indispensable en paysage sur téléphone) ; barre d'actions fixe en bas
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        page.addView(ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(root)
        }, LinearLayout.LayoutParams(MATCH, 0, 1f))
        page.addView(bottomBar(), LinearLayout.LayoutParams(MATCH, px(64)))
        setContentView(page)
    }

    /** Barre du bas : accueil · grand bouton « + » (nouveau projet) · importer. */
    private fun bottomBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFFFFFFFF.toInt()); elevation = 8 * dp
        }
        fun navItem(icon: String, label: String, color: Int, onClick: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            contentDescription = label
            setOnClickListener { onClick() }
            addView(ImageView(this@HomeActivity).apply { setImageDrawable(com.pixelpro.anim.ui.Icons.IconDrawable(icon, color, px(22))) }, LinearLayout.LayoutParams(px(24), px(24)))
            addView(text(label, 10.5f, color).apply { gravity = Gravity.CENTER })
        }
        bar.addView(navItem("home", "Accueil", ACCENT) { }, LinearLayout.LayoutParams(0, MATCH, 1f))
        bar.addView(ImageView(this).apply {
            setImageDrawable(icon("plus", 0xFFFFFFFF.toInt(), 26, 2.4f))
            scaleType = ImageView.ScaleType.CENTER
            background = rounded(ACCENT, 24f)
            elevation = 3 * dp
            contentDescription = "Nouveau projet"
            isClickable = true
            setOnClickListener { ProjectDialogs.show(this@HomeActivity, null) { createAndOpen(it) } }
        }, LinearLayout.LayoutParams(px(84), px(42)))
        bar.addView(navItem("export", "Importer", TEXT_DIM) { pickProjectFile() }.apply {
            (getChildAt(0) as ImageView).rotation = 180f
        }, LinearLayout.LayoutParams(0, MATCH, 1f))
        return bar
    }

    private fun chipIcon(f: ProjectDialogs.Format) = when {
        f.h > f.w -> "fmt_tall"
        f.h == f.w -> "fmt_square"
        else -> "fmt_wide"
    }

    private fun icon(name: String, color: Int, sizeDp: Int, stroke: Float = 1.9f) =
        com.pixelpro.anim.ui.Icons.IconDrawable(name, color, px(sizeDp), stroke).apply { setBounds(0, 0, px(sizeDp), px(sizeDp)) }

    private fun emptyState(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(px(24), px(36), px(24), 0)
        addView(ImageView(this@HomeActivity).apply {
            setImageDrawable(icon("film", ACCENT, 44))
            scaleType = ImageView.ScaleType.CENTER
            background = rounded(PANEL2, 28f)
        }, LinearLayout.LayoutParams(px(88), px(88)))
        addView(text("Aucun projet pour l'instant", 16f, TEXT, true).apply { gravity = Gravity.CENTER; setPadding(0, px(12), 0, px(6)) })
        addView(text(
            "Touchez le bouton « + » en bas ou choisissez un format de démarrage rapide (Reels, YouTube…). " +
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
            setPadding(px(2), px(2), px(2), px(8))
            isClickable = true
            setOnClickListener { if (info.broken) showOptions(info) else open(info.file) }
            setOnLongClickListener { showOptions(info); true }
        }
        val frame = android.widget.FrameLayout(this).apply { background = outlined(0xFFFFFFFF.toInt(), 12f); clipToOutline = true }
        val thumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = info.name
        }
        frame.addView(thumb, android.widget.FrameLayout.LayoutParams(MATCH, MATCH))
        info.thumb?.let { tf ->
            Thread {
                val b = runCatching { BitmapFactory.decodeFile(tf.absolutePath) }.getOrNull()
                if (b != null) runOnUiThread { thumb.setImageBitmap(b) }
            }.start()
        }
        // Badges : durée et cadence (bas droite), menu (haut droite)
        val badges = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        if (!info.broken) {
            val secs = if (info.fps > 0) (info.frames / info.fps.toFloat()).roundToInt() else 0
            badges.addView(badge(String.format(Locale.FRANCE, "%d:%02d", secs / 60, secs % 60)))
            badges.addView(badge("${info.fps} i/s"))
        } else badges.addView(badge("illisible").apply {
            setCompoundDrawablesWithIntrinsicBounds(icon("warning", 0xFFFFFFFF.toInt(), 12), null, null, null)
            compoundDrawablePadding = px(3)
        })
        frame.addView(badges, android.widget.FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, px(6), px(6)) })
        frame.addView(ImageView(this).apply {
            setImageDrawable(icon("more", 0xFF14213D.toInt(), 18))
            scaleType = ImageView.ScaleType.CENTER
            background = rounded(0xCCFFFFFF.toInt(), 14f)
            contentDescription = "Options du projet"
            setOnClickListener { showOptions(info) }
        }, android.widget.FrameLayout.LayoutParams(px(28), px(28), Gravity.TOP or Gravity.END).apply { setMargins(0, px(6), px(6), 0) })
        card.addView(frame, LinearLayout.LayoutParams(MATCH, px(118)))
        card.addView(text(info.name, 13.5f, TEXT, true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, px(7), 0, 0)
        })
        val ratio = ProjectDialogs.ratioLabel(info.width, info.height)
        card.addView(text((if (ratio.isNotEmpty()) "$ratio · " else "") + dateLabel(info.modified), 10.5f, TEXT_DIM).apply {
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        return card
    }

    private fun badge(t: String) = text(t, 9.5f, 0xFFFFFFFF.toInt(), true).apply {
        background = rounded(0xCC17181C.toInt(), 6f)
        setPadding(px(6), px(2), px(6), px(2))
        layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = px(4) }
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

    // ------------------------------------------------------------------ Personnages

    private fun characterCard(info: ProjectInfo): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = outlined(PANEL)
            setPadding(px(6), px(6), px(6), px(6))
            isClickable = true
            setOnClickListener { open(info.file, character = true) }
            setOnLongClickListener { characterOptions(info); true }
        }
        val thumb = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; background = rounded(0xFFFFFFFF.toInt(), 8f) }
        card.addView(thumb, LinearLayout.LayoutParams(MATCH, 0, 1f))
        info.thumb?.let { tf -> Thread { BitmapFactory.decodeFile(tf.absolutePath)?.let { b -> runOnUiThread { thumb.setImageBitmap(b) } } }.start() }
        card.addView(text(info.name, 12f, TEXT, true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, px(4), 0, 0) })
        return card
    }

    private fun newCharacter() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(22), px(8), px(22), 0) }
        val name = EditText(this).apply { setSingleLine(); setText("Personnage ${characters.size + 1}"); selectAll() }
        box.addView(name, LinearLayout.LayoutParams(MATCH, WRAP))
        val bases = listOf(
            "Pantin articulé à redessiner (recommandé) : tête, bouche A–X, torse, bras, mains, jambes, pieds, déjà reliés avec pivots et limites",
            "Vierge : je dessine et je rigge moi-même",
            "À partir d'une image (PNG transparent) : puis j'ajoute les os",
            "Les 3 stickmen fournis, déjà riggés (Stickman, Stickwoman, Stickman RIG 2)",
        )
        val rg = android.widget.RadioGroup(this)
        bases.forEachIndexed { i, t -> rg.addView(android.widget.RadioButton(this).apply { id = 7000 + i; text = t; textSize = 13f }) }
        rg.check(7000)
        box.addView(rg)
        AlertDialog.Builder(this)
            .setTitle("Nouveau personnage")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Créer") { _, _ ->
                if (rg.checkedRadioButtonId == 7003) {
                    val added = runCatching { com.pixelpro.anim.engine.StickmanPack.install(this, charRepo) }.getOrDefault(0)
                    toast(if (added > 0) "$added stickman(s) ajouté(s)" else "Les 3 stickmen sont déjà dans « Mes personnages »")
                    reload()
                    return@setPositiveButton
                }
                val n = name.text.toString().trim().ifEmpty { "Personnage" }
                val p = when (rg.checkedRadioButtonId - 7000) {
                    0 -> com.pixelpro.anim.engine.Puppet.newCharacterProject(n)
                    else -> com.pixelpro.anim.model.Project.createDefault(n, 1080, 1920).also { it.layers[0].name = "Corps"; it.characterId = java.util.UUID.randomUUID().toString() }
                }
                val f = charRepo.create(p)
                open(f, character = true, startImage = rg.checkedRadioButtonId == 7002)
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun characterOptions(info: ProjectInfo) {
        com.pixelpro.anim.ui.Sheet(this, info.name, "Personnage")
            .item("bone", "Ouvrir / modifier le rig") { open(info.file, character = true) }
            .item("pencil", "Renommer") { rename(info, charRepo) }
            .item("copy", "Dupliquer", "Nouveau personnage indépendant") {
                runSafely("Duplication impossible") {
                    val f = charRepo.duplicate(info.file)
                    val p = charRepo.load(f)
                    p.characterId = java.util.UUID.randomUUID().toString()
                    charRepo.save(p, f)
                    toast("Copie créée")
                }
            }
            .item("export", "Exporter / partager (.ppa)") { share(info) }
            .item("info", "Origine et licence") {
                alert("Origine et licence", runCatching { charRepo.load(info.file).notes }.getOrNull() ?: "Personnage créé dans PixelPro Anim.")
            }
            .item("trash", "Supprimer") { confirmDelete(info, charRepo) }
            .show()
    }

    // ------------------------------------------------------------------ Gestion d'un projet

    private fun showOptions(info: ProjectInfo) {
        com.pixelpro.anim.ui.Sheet(this, info.name)
            .item("play", "Ouvrir") { open(info.file) }
            .item("pencil", "Renommer") { rename(info) }
            .item("copy", "Dupliquer") { runSafely("Duplication impossible") { repo.duplicate(info.file); toast("Copie créée") } }
            .item("export", "Exporter / partager (.ppa)") { share(info) }
            .item("trash", "Supprimer") { confirmDelete(info) }
            .show()
    }

    private fun rename(info: ProjectInfo, r: ProjectRepository = repo) {
        val e = EditText(this).apply { setSingleLine(); setText(info.name); selectAll() }
        val box = LinearLayout(this).apply { setPadding(px(22), px(8), px(22), 0); addView(e, LinearLayout.LayoutParams(MATCH, WRAP)) }
        AlertDialog.Builder(this)
            .setTitle("Renommer le projet")
            .setView(box)
            .setPositiveButton("Renommer") { _, _ ->
                val n = e.text.toString().trim()
                if (n.isNotEmpty() && n != info.name) runSafely("Renommage impossible") { r.rename(info.file, n) }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun confirmDelete(info: ProjectInfo, r: ProjectRepository = repo) {
        AlertDialog.Builder(this)
            .setTitle("Supprimer « ${info.name} » ?")
            .setMessage("Le projet et tous ses dessins seront définitivement effacés. Pensez à l'exporter (.ppa) si vous voulez en garder une copie.")
            .setPositiveButton("Supprimer") { _, _ ->
                r.delete(info.file)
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
                val text = contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } ?: error("Fichier illisible")
                val imported = com.pixelpro.anim.model.ProjectIO.fromJson(text)
                val f = (if (imported.characterId != null) charRepo else repo).create(imported)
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
        const val WHATS_NEW =
            "• Gomme couleur : outil Gomme, puis « Gomme couleur » dans la barre du bas. Touchez une couleur : tous les pixels de cette couleur " +
                "sont effacés, dans toute l'image ou seulement dans la zone touchée. Réglez la « Tolérance » pour effacer aussi les nuances proches " +
                "(utile pour retirer un fond de photo). Marche sur une image importée et sur un dessin. Annulable.\n\n" +
                "• Personnage animable depuis une image (rig automatique) : dans un projet, menu ⋮ (en haut à droite) › " +
                "« Personnage animable depuis une image ». Choisissez la photo de votre personnage (entier, debout, bras un peu écartés, fond uni) : " +
                "l'application le découpe en membres articulés (tête, cou, torse, bassin, bras, avant-bras, mains, cuisses, jambes, pieds), " +
                "place les articulations, ajoute des yeux qui clignent et une bouche qui parle. Rien à régler.\n\n" +
                "• Animations toutes faites : saluer, marcher, sauter, respirer, cligner, hocher ou pencher la tête, parler, danser. " +
                "Cochez-en plusieurs : elles se jouent ensemble.\n\n" +
                "• Mode « Poser » (outil Transfo.) : touchez un bras, une jambe ou la tête et glissez, le membre pivote autour de son articulation, " +
                "sans jamais se tordre à l'envers. La clé est posée toute seule.\n\n" +
                "• Calque automatique plus propre : contours lissés, moins de marches d'escalier."
        private const val REQ_IMPORT = 51
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val BG = 0xFFF5F8FD.toInt()
        private const val PANEL = 0xFFFFFFFF.toInt()
        private const val PANEL2 = 0xFFE6EEFB.toInt()
        private const val ACCENT = 0xFF1F6FEB.toInt()
        private const val TEXT = 0xFF14213D.toInt()
        private const val TEXT_DIM = 0xFF6B7689.toInt()
    }
}
