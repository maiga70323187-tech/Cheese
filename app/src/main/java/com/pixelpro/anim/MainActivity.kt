package com.pixelpro.anim

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.export.MediaSaver
import com.pixelpro.anim.export.VideoExporter
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.ui.CanvasView
import com.pixelpro.anim.ui.TimelineView
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : Activity(), CanvasView.Host, TimelineView.Host {

    private lateinit var editor: Editor
    private var canvasView: CanvasView? = null
    private var timeline: TimelineView? = null
    private val toolButtons = HashMap<Tool, TextView>()
    private var frameLabel: TextView? = null
    private var playBtn: TextView? = null
    private var onionBtn: TextView? = null
    private var colorSwatch: View? = null
    private var paletteBox: LinearLayout? = null
    private var paletteColumns = 0
    private var paletteKey = 0
    private var timelineVisible = true
    private var currentToast: Toast? = null
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("pixelpro_anim", MODE_PRIVATE) }
    private val dp: Float get() = resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).roundToInt()

    // ------------------------------------------------------------------ Cycle de vie

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        editor = Editor(loadInitialProject())
        restorePrefs()
        buildUi()
        if (!prefs.getBoolean("helpShown", false)) {
            prefs.edit().putBoolean("helpShown", true).apply()
            showHelp()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buildUi()
    }

    override fun onPause() {
        super.onPause()
        stopPlayback()
        saveCurrent(silent = true)
        savePrefs()
    }

    private fun restorePrefs() {
        editor.brushSize = prefs.getFloat("brushSize", 8f)
        editor.opacity = prefs.getFloat("opacity", 1f)
        editor.smoothing = prefs.getFloat("smoothing", 0.45f)
        editor.color = prefs.getInt("color", Color.BLACK)
        editor.onion = prefs.getBoolean("onion", true)
        editor.onionPrev = prefs.getInt("onionPrev", 2)
        editor.onionNext = prefs.getInt("onionNext", 1)
        editor.stylusOnly = prefs.getBoolean("stylusOnly", false)
        timelineVisible = prefs.getBoolean("timelineVisible", true)
    }

    private fun savePrefs() {
        prefs.edit()
            .putFloat("brushSize", editor.brushSize)
            .putFloat("opacity", editor.opacity)
            .putFloat("smoothing", editor.smoothing)
            .putInt("color", editor.color)
            .putBoolean("onion", editor.onion)
            .putInt("onionPrev", editor.onionPrev)
            .putInt("onionNext", editor.onionNext)
            .putBoolean("stylusOnly", editor.stylusOnly)
            .putBoolean("timelineVisible", timelineVisible)
            .apply()
    }

    // ------------------------------------------------------------------ Stockage

    private fun projectsDir() = File(filesDir, "projects").apply { mkdirs() }

    private fun safeName(n: String) =
        n.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().take(60).ifEmpty { "Sans titre" }

    private fun fileFor(p: Project) = File(projectsDir(), safeName(p.name) + ProjectIO.EXT)

    private fun loadInitialProject(): Project {
        val last = prefs.getString("last", null)
        if (last != null) {
            val f = File(projectsDir(), last)
            if (f.exists()) {
                try {
                    return ProjectIO.load(f)
                } catch (e: Exception) {
                    toast("Projet précédent illisible : ${e.message}")
                }
            }
        }
        return Project.createDefault("Mon animation")
    }

    private fun saveCurrent(silent: Boolean) {
        try {
            val f = fileFor(editor.project)
            ProjectIO.save(editor.project, f)
            prefs.edit().putString("last", f.name).apply()
            if (!silent) toast("Projet enregistré : ${editor.project.name}")
        } catch (e: Exception) {
            toast("Échec de l'enregistrement : ${e.message}")
        }
    }

    // ------------------------------------------------------------------ Interface

    private fun buildUi() {
        stopPlayback()
        editor.clearListeners()
        toolButtons.clear()
        paletteKey = 0
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val cv = CanvasView(this, editor).also { it.host = this }
        val tl = TimelineView(this, editor).also { it.host = this }
        canvasView = cv
        timeline = tl
        val root = if (landscape) buildLandscape(cv, tl) else buildPortrait(cv, tl)
        tl.visibility = if (timelineVisible) View.VISIBLE else View.GONE
        setContentView(root)
        editor.addListener { refreshUi() }
        refreshUi()
    }

    private fun buildPortrait(cv: CanvasView, tl: TimelineView): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        root.addView(toolBar(false), LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(optionsBar(false), LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(cv, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(actionBar(), LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(tl, LinearLayout.LayoutParams(MATCH, px(150)))
        return root
    }

    private fun buildLandscape(cv: CanvasView, tl: TimelineView): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(BG) }
        root.addView(toolBar(true), LinearLayout.LayoutParams(WRAP, MATCH))
        val center = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        center.addView(cv, LinearLayout.LayoutParams(MATCH, 0, 1f))
        center.addView(actionBar(), LinearLayout.LayoutParams(MATCH, WRAP))
        center.addView(tl, LinearLayout.LayoutParams(MATCH, px(120)))
        root.addView(center, LinearLayout.LayoutParams(0, MATCH, 1f))
        root.addView(optionsBar(true), LinearLayout.LayoutParams(px(160), MATCH))
        return root
    }

    private fun rounded(color: Int, radius: Float = 8f) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius * dp
    }

    private fun swatchDrawable(color: Int, big: Boolean) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = (if (big) 10f else 6f) * dp
        setStroke(px(if (big) 2 else 1), if (big) ACCENT else 0x55FFFFFF)
    }

    private fun margins(m: Int = 2, w: Int = WRAP, h: Int = WRAP) =
        LinearLayout.LayoutParams(w, h).apply { setMargins(px(m), px(m), px(m), px(m)) }

    private fun btn(label: String, sizeSp: Float = 12f, hint: String? = null, onLong: (() -> Unit)? = null, onClick: () -> Unit) =
        TextView(this).apply {
            text = label
            setTextColor(TEXT)
            textSize = sizeSp
            gravity = Gravity.CENTER
            setPadding(px(8), px(5), px(8), px(5))
            background = rounded(PANEL2)
            minWidth = px(44)
            minHeight = px(40)
            isClickable = true
            hint?.let { tooltipText = it }
            setOnClickListener { onClick() }
            onLong?.let { l -> setOnLongClickListener { l(); true } }
        }

    private fun toolBar(vertical: Boolean): View {
        val ll = LinearLayout(this).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            setPadding(px(3), px(3), px(3), px(3))
        }
        ll.addView(btn("☰\nMenu", 10.5f, "Projet, import, export, aide") { showMenu() }.apply {
            background = rounded(0xFF3A3020.toInt())
        }, margins())
        for (t in Tool.values()) {
            val b = btn("${t.icon}\n${t.label}", 10.5f, t.hint) { selectTool(t) }
            b.minWidth = px(60)
            toolButtons[t] = b
            ll.addView(b, margins())
        }
        ll.addView(btn("↶\nAnnuler", 10.5f, "Annuler la dernière action") { if (!editor.undo()) toast("Rien à annuler") }, margins())
        ll.addView(btn("↷\nRétablir", 10.5f, "Rétablir") { if (!editor.redo()) toast("Rien à rétablir") }, margins())
        return if (vertical) {
            ScrollView(this).apply { addView(ll); setBackgroundColor(PANEL); isVerticalScrollBarEnabled = false }
        } else {
            HorizontalScrollView(this).apply { addView(ll); setBackgroundColor(PANEL); isHorizontalScrollBarEnabled = false }
        }
    }

    private fun optionsBar(vertical: Boolean): View {
        val ll = LinearLayout(this).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            setPadding(px(6), px(4), px(6), px(4))
            gravity = if (vertical) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL
        }
        val sw = View(this).apply {
            setOnClickListener { showColorDialog() }
            tooltipText = "Couleur active (toucher pour modifier)"
        }
        colorSwatch = sw
        ll.addView(sw, margins(3, px(if (vertical) 120 else 40), px(40)))
        val pal = LinearLayout(this).apply { orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL }
        paletteBox = pal
        paletteColumns = if (vertical) 4 else 0
        val sw2 = if (vertical) MATCH else px(110)
        val size = slider("Taille", 1, 120, editor.brushSize.roundToInt(), sw2) { editor.brushSize = it.toFloat() }
        val opac = slider("Opacité %", 5, 100, (editor.opacity * 100).roundToInt(), sw2) { editor.opacity = it / 100f }
        val smooth = slider("Lissage %", 0, 100, (editor.smoothing * 100).roundToInt(), sw2) { editor.smoothing = it / 100f }
        if (vertical) {
            ll.addView(pal); ll.addView(size); ll.addView(opac); ll.addView(smooth)
        } else {
            // Portrait : réglages du pinceau visibles d'emblée, palette ensuite
            ll.addView(size); ll.addView(opac); ll.addView(pal); ll.addView(smooth)
        }
        return if (vertical) {
            ScrollView(this).apply { addView(ll); setBackgroundColor(PANEL) }
        } else {
            HorizontalScrollView(this).apply { addView(ll); setBackgroundColor(PANEL); isHorizontalScrollBarEnabled = false }
        }
    }

    private fun rebuildPalette() {
        val box = paletteBox ?: return
        box.removeAllViews()
        val colors = editor.project.palette.toList()
        fun swatch(c: Int) = View(this).apply {
            background = swatchDrawable(c, false)
            setOnClickListener { setColor(c) }
            setOnLongClickListener { confirmRemoveColor(c); true }
        }
        val add = btn("＋", 14f, "Ajouter une couleur à la palette") { showColorDialog() }
        if (paletteColumns == 0) {
            for (c in colors) box.addView(swatch(c), margins(2, px(28), px(28)))
            box.addView(add, margins(2, px(36), px(32)))
        } else {
            var row: LinearLayout? = null
            colors.forEachIndexed { i, c ->
                if (i % paletteColumns == 0) {
                    row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    box.addView(row)
                }
                row?.addView(swatch(c), margins(2, px(30), px(30)))
            }
            box.addView(add, margins(2, MATCH, px(34)))
        }
    }

    private fun confirmRemoveColor(c: Int) {
        AlertDialog.Builder(this)
            .setTitle("Retirer cette couleur de la palette ?")
            .setPositiveButton("Retirer") { _, _ ->
                editor.project.palette.remove(c)
                refreshUi()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun slider(label: String, min: Int, max: Int, value: Int, width: Int, onChange: (Int) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(6), px(2), px(6), px(2))
        }
        val tv = TextView(this).apply { setTextColor(TEXT_DIM); textSize = 10.5f; text = "$label : $value" }
        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    val v = p + min
                    tv.text = "$label : $v"
                    if (fromUser) onChange(v)
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        box.addView(tv)
        box.addView(sb, LinearLayout.LayoutParams(MATCH, WRAP))
        box.layoutParams = LinearLayout.LayoutParams(width, WRAP)
        return box
    }

    private fun actionBar(): View {
        val ll = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(3), px(3), px(3), px(3))
            gravity = Gravity.CENTER_VERTICAL
        }
        fun add(v: View) = ll.addView(v, margins())
        add(btn("⏮", 14f, "Première image") { editor.setFrame(0) })
        add(btn("◁", 14f, "Image précédente") { editor.setFrame(editor.frame - 1) })
        playBtn = btn("▶", 14f, "Lecture / pause") { togglePlay() }.also { add(it) }
        add(btn("▷", 14f, "Image suivante") { editor.setFrame(editor.frame + 1) })
        add(btn("⏭", 14f, "Dernière image") { editor.setFrame(editor.project.frameCount - 1) })
        frameLabel = TextView(this).apply {
            setTextColor(TEXT); textSize = 11f; gravity = Gravity.CENTER
            minWidth = px(78)
        }.also { add(it) }
        add(btn("＋ Vide", 12f, "Nouveau dessin vierge (sur l'image suivante si un dessin commence ici)") {
            if (!editor.newDrawing(false)) notEditable()
        })
        add(btn("⧉ Dupliquer", 12f, "Copie du dessin exposé, pour le retoucher image par image") {
            if (!editor.newDrawing(true)) notEditable()
        })
        add(btn("✕ Dessin", 12f, "Supprime le dessin qui commence sur cette image") {
            if (!editor.deleteDrawingKey()) toast("Aucun dessin ne commence sur cette image (●)")
        })
        add(btn("⇥ +1", 12f, "Allonger l'exposition d'une image") { if (!editor.extendExposure()) notEditable() })
        add(btn("⇤ −1", 12f, "Raccourcir l'exposition d'une image") { if (!editor.reduceExposure()) notEditable() })
        add(btn("◆ Clé", 12f, "Poser une clé de transformation (appui long : accélération/décélération)", onLong = {
            when (editor.toggleEase()) {
                true -> toast("Accélération / décélération activée sur cette clé")
                false -> toast("Mouvement linéaire sur cette clé")
                null -> toast("Posez d'abord une clé ◆ sur cette image")
            }
        }) {
            if (editor.setTransformKey()) toast("Clé posée sur l'image ${editor.frame + 1}") else notEditable()
        })
        add(btn("◇ Clé", 12f, "Supprimer la clé de transformation de cette image") {
            if (!editor.deleteTransformKey()) toast("Pas de clé de transformation sur cette image (◆)")
        })
        onionBtn = btn("🧅 Pelure", 12f, "Pelure d'oignon : voir les dessins précédents (rouge) et suivants (vert)") {
            editor.onion = !editor.onion
            editor.notifyChanged()
        }.also { add(it) }
        add(btn("＋1 s", 12f, "Ajouter une seconde à la durée") {
            editor.addFrames(editor.project.fps)
            toast("Durée : ${editor.project.frameCount} images")
        })
        add(btn("＋ Calque", 12f, "Nouveau calque de dessin au-dessus du calque actif") { editor.addLayer() })
        add(btn("▤ Timeline", 12f, "Afficher / masquer la timeline") {
            timelineVisible = !timelineVisible
            timeline?.visibility = if (timelineVisible) View.VISIBLE else View.GONE
        })
        return HorizontalScrollView(this).apply {
            addView(ll)
            setBackgroundColor(PANEL)
            isHorizontalScrollBarEnabled = false
        }
    }

    private fun refreshUi() {
        for ((t, b) in toolButtons) {
            val sel = t == editor.tool
            b.background = rounded(if (sel) ACCENT else PANEL2)
            b.setTextColor(if (sel) 0xFF15161A.toInt() else TEXT)
        }
        val p = editor.project
        frameLabel?.text = String.format(
            Locale.FRANCE, "Image %d/%d\n%.2f s", editor.frame + 1, p.frameCount, editor.frame / p.fps.toFloat()
        )
        playBtn?.text = if (editor.playing) "⏸" else "▶"
        onionBtn?.background = rounded(if (editor.onion) 0xFF5A4A2A.toInt() else PANEL2)
        colorSwatch?.background = swatchDrawable(editor.color, true)
        val key = System.identityHashCode(p) * 31 + p.palette.hashCode()
        if (key != paletteKey) {
            paletteKey = key
            rebuildPalette()
        }
    }

    private fun selectTool(t: Tool) {
        editor.tool = t
        editor.notifyChanged()
        toast(t.hint)
    }

    private fun setColor(c: Int) {
        editor.color = c or (0xFF shl 24)
        refreshUi()
    }

    private fun notEditable() {
        val l = editor.layer
        toast(
            when {
                l == null -> "Aucun calque sélectionné"
                l.locked -> "Calque verrouillé 🔒 (appui long sur son nom dans la timeline)"
                l.type == LayerType.IMAGE -> "Action impossible sur un calque image"
                else -> "Action impossible"
            }
        )
    }

    // ------------------------------------------------------------------ Lecture

    private val tick = object : Runnable {
        override fun run() {
            if (!editor.playing) return
            val n = editor.frame + 1
            editor.setFrame(if (n >= editor.project.frameCount) 0 else n)
            handler.postDelayed(this, 1000L / editor.project.fps.coerceAtLeast(1))
        }
    }

    private fun togglePlay() {
        if (editor.playing) stopPlayback() else startPlayback()
    }

    private fun startPlayback() {
        if (editor.project.frameCount < 2) {
            toast("Ajoutez des images pour lancer la lecture")
            return
        }
        editor.playing = true
        editor.notifyChanged()
        handler.postDelayed(tick, 1000L / editor.project.fps.coerceAtLeast(1))
    }

    override fun stopPlayback() {
        if (!editor.playing) return
        editor.playing = false
        handler.removeCallbacks(tick)
        editor.notifyChanged()
    }

    // ------------------------------------------------------------------ Hôtes des vues

    override fun toast(msg: String) {
        currentToast?.cancel()
        currentToast = Toast.makeText(this, msg, Toast.LENGTH_SHORT).also { it.show() }
    }

    override fun onColorPicked(color: Int) {
        setColor(color)
        editor.tool = Tool.BRUSH
        editor.notifyChanged()
        toast("Couleur prélevée — retour au pinceau")
    }

    override fun onLayerLongPress(index: Int) = showLayerDialog(index)

    // ------------------------------------------------------------------ Menus et dialogues

    private fun showMenu() {
        stopPlayback()
        val items = arrayOf(
            "📄  Nouveau projet…",
            "📂  Ouvrir un projet…",
            "💾  Enregistrer",
            "💾  Enregistrer sous…",
            "⚙️  Paramètres du projet…",
            "🖼  Importer une image (référence / rotoscopie)…",
            "🎬  Exporter en vidéo MP4…",
            "🗂  Exporter en séquence PNG…",
            "📸  Exporter l'image courante (PNG)",
            "🧅  Options d'affichage et de saisie…",
            "🔍  Recadrer la vue",
            "❓  Aide et gestes",
            "ℹ️  À propos",
        )
        AlertDialog.Builder(this)
            .setTitle(editor.project.name)
            .setItems(items) { _, w ->
                when (w) {
                    0 -> showProjectSettings(isNew = true)
                    1 -> showOpenDialog()
                    2 -> saveCurrent(silent = false)
                    3 -> showSaveAs()
                    4 -> showProjectSettings(isNew = false)
                    5 -> pickImage()
                    6 -> showExportVideo()
                    7 -> showExportPng()
                    8 -> exportCurrentFrame()
                    9 -> showOptions()
                    10 -> canvasView?.resetView()
                    11 -> showHelp()
                    12 -> showAbout()
                }
            }
            .show()
    }

    private fun label(t: String) = TextView(this).apply {
        text = t
        setTextColor(ACCENT)
        textSize = 13f
        setPadding(0, px(12), 0, px(4))
    }

    private fun dialogBox(): Pair<ScrollView, LinearLayout> {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(22), px(8), px(22), px(8))
        }
        return ScrollView(this).apply { addView(box) } to box
    }

    private data class Fmt(val label: String, val w: Int, val h: Int)

    private fun showProjectSettings(isNew: Boolean) {
        val p = editor.project
        val (scroll, box) = dialogBox()
        var nameEdit: EditText? = null
        if (isNew) {
            box.addView(label("Nom du projet"))
            nameEdit = EditText(this).apply {
                setSingleLine()
                setText("Animation " + SimpleDateFormat("dd-MM HH'h'mm", Locale.FRANCE).format(Date()))
            }
            box.addView(nameEdit)
        }
        val formats = listOf(
            Fmt("Paysage 16:9 · 1920×1080 (YouTube, TV)", 1920, 1080),
            Fmt("Vertical 9:16 · 1080×1920 (Reels, TikTok, Statut)", 1080, 1920),
            Fmt("Carré 1:1 · 1080×1080", 1080, 1080),
            Fmt("Portrait 4:5 · 1080×1350 (Facebook, Instagram)", 1080, 1350),
            Fmt("HD 720p · 1280×720 (léger)", 1280, 720),
        )
        box.addView(label("Format"))
        val rgFormat = RadioGroup(this)
        formats.forEachIndexed { i, f -> rgFormat.addView(RadioButton(this).apply { id = 1000 + i; text = f.label }) }
        val cur = formats.indexOfFirst { it.w == p.width && it.h == p.height }
        if (!isNew && cur < 0) rgFormat.addView(RadioButton(this).apply { id = 1999; text = "Actuel · ${p.width}×${p.height}" })
        rgFormat.check(if (isNew) 1000 else if (cur >= 0) 1000 + cur else 1999)
        box.addView(rgFormat)

        val fpsList = listOf(8, 12, 24, 25, 30)
        box.addView(label("Cadence (images par seconde)"))
        val rgFps = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        fpsList.forEachIndexed { i, f -> rgFps.addView(RadioButton(this).apply { id = 2000 + i; text = "$f  " }) }
        val curFps = fpsList.indexOf(if (isNew) 12 else p.fps)
        rgFps.check(2000 + (if (curFps >= 0) curFps else 1))
        box.addView(rgFps)
        box.addView(TextView(this).apply {
            setTextColor(TEXT_DIM); textSize = 11f
            text = "12 i/s = animation « en deux » classique, fluide et économe en dessins. 24/25 i/s = cinéma / TV."
        })

        box.addView(label("Durée (nombre d'images)"))
        val framesEdit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((if (isNew) 24 else p.frameCount).toString())
        }
        box.addView(framesEdit)

        val bgs = listOf(
            "Blanc" to Color.WHITE,
            "Noir" to Color.BLACK,
            "Gris clair" to 0xFFE0E0E0.toInt(),
            "Vert d'incrustation (chroma key)" to 0xFF00B140.toInt(),
            "Bleu d'incrustation (chroma key)" to 0xFF0047BB.toInt(),
        )
        box.addView(label("Couleur de fond"))
        val rgBg = RadioGroup(this)
        bgs.forEachIndexed { i, b -> rgBg.addView(RadioButton(this).apply { id = 3000 + i; text = b.first }) }
        val curBg = bgs.indexOfFirst { it.second == p.background }
        rgBg.check(3000 + (if (isNew || curBg < 0) 0 else curBg))
        box.addView(rgBg)

        AlertDialog.Builder(this)
            .setTitle(if (isNew) "Nouveau projet" else "Paramètres du projet")
            .setView(scroll)
            .setPositiveButton(if (isNew) "Créer" else "Appliquer") { _, _ ->
                val fi = rgFormat.checkedRadioButtonId
                val (w, h) = if (fi in 1000 until 1000 + formats.size) formats[fi - 1000].let { it.w to it.h } else p.width to p.height
                val fps = fpsList.getOrElse(rgFps.checkedRadioButtonId - 2000) { 12 }
                val frames = framesEdit.text.toString().toIntOrNull()?.coerceIn(1, 20000) ?: 24
                val bg = bgs.getOrElse(rgBg.checkedRadioButtonId - 3000) { bgs[0] }.second
                if (isNew) {
                    saveCurrent(silent = true)
                    val name = safeName(nameEdit?.text?.toString() ?: "Sans titre")
                    val np = Project.createDefault(name, w, h, fps)
                    np.frameCount = frames
                    np.background = bg
                    if (fileFor(np).exists()) np.name = name + " " + System.currentTimeMillis() % 10000
                    editor.setProject(np)
                    saveCurrent(silent = true)
                    canvasView?.resetView()
                    toast("Projet « ${np.name} » créé")
                } else {
                    editor.checkpoint()
                    p.width = w
                    p.height = h
                    p.fps = fps
                    val minFrames = p.lastUsedFrame() + 1
                    p.frameCount = max(frames, minFrames)
                    p.background = bg
                    if (frames < minFrames) toast("Durée ajustée à $minFrames images pour conserver vos dessins")
                    editor.setFrame(editor.frame)
                    editor.notifyChanged()
                    canvasView?.resetView()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showOpenDialog() {
        val files = projectsDir().listFiles { f -> f.name.endsWith(ProjectIO.EXT) }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) {
            toast("Aucun projet enregistré")
            return
        }
        val df = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)
        val names = files.map { "${it.nameWithoutExtension}  ·  ${df.format(Date(it.lastModified()))}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Ouvrir un projet")
            .setItems(names) { _, i -> openFile(files[i]) }
            .setNeutralButton("Supprimer…") { _, _ -> showDeleteDialog(files, names) }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun openFile(f: File) {
        saveCurrent(silent = true)
        try {
            val p = ProjectIO.load(f)
            editor.setProject(p)
            prefs.edit().putString("last", f.name).apply()
            canvasView?.resetView()
            toast("Projet ouvert : ${p.name}")
        } catch (e: Exception) {
            alert("Ouverture impossible", e.message ?: e.toString())
        }
    }

    private fun showDeleteDialog(files: List<File>, names: Array<String>) {
        AlertDialog.Builder(this)
            .setTitle("Supprimer un projet")
            .setItems(names) { _, i ->
                val f = files[i]
                if (f == fileFor(editor.project)) {
                    toast("Impossible de supprimer le projet ouvert")
                    return@setItems
                }
                AlertDialog.Builder(this)
                    .setTitle("Supprimer « ${f.nameWithoutExtension} » ?")
                    .setMessage("Cette action est définitive.")
                    .setPositiveButton("Supprimer") { _, _ -> f.delete(); toast("Projet supprimé") }
                    .setNegativeButton("Annuler", null)
                    .show()
            }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun showSaveAs() {
        val e = EditText(this).apply { setSingleLine(); setText(editor.project.name) }
        val (scroll, box) = dialogBox()
        box.addView(label("Nouveau nom"))
        box.addView(e)
        AlertDialog.Builder(this)
            .setTitle("Enregistrer sous")
            .setView(scroll)
            .setPositiveButton("Enregistrer") { _, _ ->
                editor.project.name = safeName(e.text.toString())
                saveCurrent(silent = false)
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showOptions() {
        val (scroll, box) = dialogBox()
        val onion = CheckBox(this).apply { text = "Pelure d'oignon activée"; isChecked = editor.onion }
        box.addView(onion)
        var prev = editor.onionPrev
        var next = editor.onionNext
        box.addView(slider("Dessins précédents (rouge)", 0, 5, prev, MATCH) { prev = it })
        box.addView(slider("Dessins suivants (vert)", 0, 5, next, MATCH) { next = it })
        val stylus = CheckBox(this).apply {
            text = "Stylet uniquement : le doigt déplace la vue (anti-paume)"
            isChecked = editor.stylusOnly
        }
        box.addView(stylus)
        AlertDialog.Builder(this)
            .setTitle("Options")
            .setView(scroll)
            .setPositiveButton("OK") { _, _ ->
                editor.onion = onion.isChecked
                editor.onionPrev = prev
                editor.onionNext = next
                editor.stylusOnly = stylus.isChecked
                savePrefs()
                editor.notifyChanged()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showColorDialog() {
        val hsv = FloatArray(3)
        Color.colorToHSV(editor.color, hsv)
        val (scroll, box) = dialogBox()
        val preview = View(this)
        box.addView(preview, LinearLayout.LayoutParams(MATCH, px(52)).apply { topMargin = px(8) })
        val hex = EditText(this).apply { setSingleLine(); hint = "#RRGGBB" }
        var updating = false
        val bars = ArrayList<SeekBar>()
        fun upd() {
            val c = Color.HSVToColor(hsv)
            preview.background = rounded(c)
            updating = true
            hex.setText(String.format("#%06X", c and 0xFFFFFF))
            bars.getOrNull(0)?.progress = hsv[0].roundToInt()
            bars.getOrNull(1)?.progress = (hsv[1] * 100).roundToInt()
            bars.getOrNull(2)?.progress = (hsv[2] * 100).roundToInt()
            updating = false
        }
        fun bar(name: String, max: Int, v: Int, set: (Int) -> Unit) {
            val s = slider(name, 0, max, v, MATCH) { if (!updating) { set(it); upd() } }
            bars.add((s as LinearLayout).getChildAt(1) as SeekBar)
            box.addView(s)
        }
        bar("Teinte", 360, hsv[0].roundToInt()) { hsv[0] = it.toFloat() }
        bar("Saturation", 100, (hsv[1] * 100).roundToInt()) { hsv[1] = it / 100f }
        bar("Luminosité", 100, (hsv[2] * 100).roundToInt()) { hsv[2] = it / 100f }
        box.addView(label("Code couleur (charte graphique)"))
        box.addView(hex)
        hex.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (updating) return
                val t = s?.toString()?.trim() ?: return
                if (Regex("#?[0-9a-fA-F]{6}").matches(t)) {
                    val c = Color.parseColor(if (t.startsWith("#")) t else "#$t")
                    Color.colorToHSV(c, hsv)
                    preview.background = rounded(c)
                    updating = true
                    bars[0].progress = hsv[0].roundToInt()
                    bars[1].progress = (hsv[1] * 100).roundToInt()
                    bars[2].progress = (hsv[2] * 100).roundToInt()
                    updating = false
                }
            }
        })
        upd()
        AlertDialog.Builder(this)
            .setTitle("Couleur")
            .setView(scroll)
            .setPositiveButton("Choisir") { _, _ -> setColor(Color.HSVToColor(hsv)) }
            .setNeutralButton("Ajouter à la palette") { _, _ ->
                val c = Color.HSVToColor(hsv)
                setColor(c)
                if (!editor.project.palette.contains(c)) editor.project.palette.add(c)
                refreshUi()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showLayerDialog(i: Int) {
        val l = editor.project.layers.getOrNull(i) ?: return
        val items = arrayOf(
            "✏️  Renommer",
            "🌓  Opacité (${(l.opacity * 100).roundToInt()} %)",
            "⧉  Dupliquer le calque",
            "⬆️  Monter (passer devant)",
            "⬇️  Descendre (passer derrière)",
            if (l.locked) "🔓  Déverrouiller" else "🔒  Verrouiller",
            "↺  Réinitialiser les transformations",
            "🗑  Supprimer le calque",
        )
        AlertDialog.Builder(this)
            .setTitle(l.name)
            .setItems(items) { _, w ->
                when (w) {
                    0 -> showRenameLayer(i)
                    1 -> showLayerOpacity(i)
                    2 -> editor.duplicateLayer(i)
                    3 -> if (!editor.moveLayer(i, 1)) toast("Déjà au premier plan")
                    4 -> if (!editor.moveLayer(i, -1)) toast("Déjà à l'arrière-plan")
                    5 -> editor.toggleLock(i)
                    6 -> editor.resetTransforms(i)
                    7 -> AlertDialog.Builder(this)
                        .setTitle("Supprimer « ${l.name} » ?")
                        .setPositiveButton("Supprimer") { _, _ ->
                            if (!editor.deleteLayer(i)) toast("Il faut garder au moins un calque")
                        }
                        .setNegativeButton("Annuler", null)
                        .show()
                }
            }
            .show()
    }

    private fun showRenameLayer(i: Int) {
        val l = editor.project.layers.getOrNull(i) ?: return
        val e = EditText(this).apply { setSingleLine(); setText(l.name) }
        val (scroll, box) = dialogBox()
        box.addView(e)
        AlertDialog.Builder(this)
            .setTitle("Renommer le calque")
            .setView(scroll)
            .setPositiveButton("OK") { _, _ -> editor.renameLayer(i, e.text.toString().trim()) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showLayerOpacity(i: Int) {
        val l = editor.project.layers.getOrNull(i) ?: return
        editor.checkpoint()
        val (scroll, box) = dialogBox()
        box.addView(slider("Opacité %", 0, 100, (l.opacity * 100).roundToInt(), MATCH) {
            l.opacity = it / 100f
            editor.notifyChanged()
        })
        AlertDialog.Builder(this)
            .setTitle("Opacité de « ${l.name} »")
            .setView(scroll)
            .setPositiveButton("OK", null)
            .setNegativeButton("Annuler") { _, _ -> editor.undo() }
            .setCancelable(false)
            .show()
    }

    private fun alert(title: String, msg: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show()
    }

    private fun showHelp() {
        alert(
            "Aide — prise en main",
            """
            GESTES SUR LA ZONE DE DESSIN
            • 1 doigt / stylet : utiliser l'outil actif
            • 2 doigts : zoomer et déplacer la vue (Menu › Recadrer pour revenir)
            • Outil Transformer : 1 doigt = déplacer le calque ; 2 doigts = pivoter / agrandir. Une clé ◆ est posée automatiquement sur l'image courante.

            TIMELINE (feuille d'exposition)
            • ● début d'un dessin · ○ dessin vide · ─ dessin maintenu (exposé)
            • ◆ clé de transformation (violet = accélération/décélération)
            • Toucher une case : choisir l'image et le calque. Glisser sur les numéros : parcourir l'animation.
            • 👁 afficher/masquer · 🔒 verrouiller · appui long sur le nom : options du calque.

            ANIMER IMAGE PAR IMAGE
            1. Dessinez sur l'image 1.
            2. « ⧉ Dupliquer » (pour retoucher) ou « ＋ Vide » (pour redessiner) : passe à l'image suivante.
            3. La pelure d'oignon 🧅 montre le dessin précédent en rouge et le suivant en vert.
            4. « ⇥ +1 » / « ⇤ −1 » allongent ou raccourcissent la durée d'un dessin (animer « en deux » = chaque dessin tient 2 images).

            ANIMER PAR CLÉS (cut-out)
            Mettez chaque élément sur son calque, posez une clé ◆ au début, allez plus loin dans la timeline et déplacez le calque avec Transformer : le mouvement est interpolé entre les clés.

            EXPORT
            Menu › Exporter en vidéo MP4 (Films/PixelProAnim) ou en séquence PNG, avec fond transparent pour l'incrustation dans un logiciel de montage.
            """.trimIndent()
        )
    }

    private fun showAbout() {
        alert(
            "PixelPro Anim ${BuildConfigCompat.versionName(this)}",
            "Studio d'animation 2D vectorielle pour Android, conçu pour les formations PixelPro.\n\n" +
                "Application originale inspirée des principes des logiciels d'animation 2D professionnels " +
                "(feuille d'exposition, pegs à clés interpolées, pelure d'oignon, palettes, séparation trait/remplissage). " +
                "Elle ne contient aucun code, ressource ni format propriétaire de logiciel tiers.\n\n" +
                "Projets enregistrés en interne au format ouvert .ppa (JSON)."
        )
    }

    // ------------------------------------------------------------------ Import d'image

    private fun pickImage() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent.createChooser(i, "Choisir une image"), REQ_IMAGE)
        } catch (e: ActivityNotFoundException) {
            toast("Aucune application de galerie disponible")
        }
    }

    @Deprecated("API Activity classique")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQ_IMAGE || resultCode != RESULT_OK || uri == null) return
        toast("Import de l'image…")
        Thread {
            try {
                val bmp = decodeSampled(uri, 2048)
                val enc = ProjectIO.encodeBitmap(bmp)
                runOnUiThread {
                    editor.addImageLayer(bmp, enc, "Référence ${editor.project.layers.count { it.type == LayerType.IMAGE } + 1}")
                    toast("Image ajoutée en arrière-plan (opacité 60 %, modifiable)")
                }
            } catch (e: Exception) {
                runOnUiThread { alert("Import impossible", e.message ?: e.toString()) }
            }
        }.start()
    }

    private fun decodeSampled(uri: Uri, maxDim: Int): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0 || o.outHeight <= 0) throw IOException("Format d'image non reconnu")
        var s = 1
        while (max(o.outWidth, o.outHeight) / s > maxDim * 2) s *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = s }
        val b = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
            ?: throw IOException("Image illisible")
        val m = max(b.width, b.height)
        if (m <= maxDim) return b
        val k = maxDim / m.toFloat()
        return Bitmap.createScaledBitmap(b, (b.width * k).roundToInt(), (b.height * k).roundToInt(), true)
    }

    // ------------------------------------------------------------------ Export

    private fun stamp(name: String) =
        safeName(name).replace(' ', '_') + "_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.FRANCE).format(Date())

    private fun dims(p: Project, maxLong: Int, align: Int): Pair<Int, Int> {
        val s = min(1f, maxLong / max(p.width, p.height).toFloat())
        val w = max(align, ((p.width * s) / align).roundToInt() * align)
        val h = max(align, ((p.height * s) / align).roundToInt() * align)
        return w to h
    }

    private class Progress(val dialog: AlertDialog, val bar: ProgressBar, val text: TextView)

    private fun progressDialog(title: String, max: Int): Progress {
        val (scroll, box) = dialogBox()
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { this.max = max }
        val tv = TextView(this).apply { setTextColor(TEXT); text = "Préparation…" }
        box.addView(tv)
        box.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
        val d = AlertDialog.Builder(this).setTitle(title).setView(scroll).setCancelable(false).show()
        return Progress(d, bar, tv)
    }

    private fun showResult(title: String, msg: String, uri: Uri?, mime: String) {
        val b = AlertDialog.Builder(this).setTitle(title).setMessage(msg).setNegativeButton("OK", null)
        if (uri != null) {
            b.setPositiveButton("Partager") { _, _ ->
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    startActivity(Intent.createChooser(share, "Partager"))
                } catch (e: ActivityNotFoundException) {
                    toast("Aucune application de partage")
                }
            }
        }
        b.show()
    }

    private fun showExportVideo() {
        val p = editor.project
        AlertDialog.Builder(this)
            .setTitle("Exporter en MP4 · ${p.frameCount} images · ${p.fps} i/s")
            .setItems(arrayOf("720p (rapide, léger pour WhatsApp)", "1080p (haute qualité)")) { _, i ->
                exportVideo(if (i == 0) 1280 else 1920)
            }
            .show()
    }

    private fun exportVideo(maxLong: Int) {
        stopPlayback()
        saveCurrent(silent = true)
        val snap = editor.project.deepCopy()
        val pr = progressDialog("Export vidéo…", snap.frameCount)
        Thread {
            try {
                val out = File(cacheDir, "export.mp4")
                var lastErr: Exception? = null
                var ok = false
                for (align in intArrayOf(2, 16)) {
                    val (w, h) = dims(snap, maxLong, align)
                    try {
                        VideoExporter.export(snap, out, w, h) { i, n ->
                            runOnUiThread { pr.bar.progress = i; pr.text.text = "Image $i / $n  (${w}×${h})" }
                        }
                        ok = true
                        break
                    } catch (e: Exception) {
                        lastErr = e
                    }
                }
                if (!ok) throw lastErr ?: IOException("Échec de l'encodage")
                runOnUiThread { pr.text.text = "Enregistrement dans la galerie…" }
                val saved = MediaSaver.saveVideo(this, out, stamp(snap.name) + ".mp4")
                out.delete()
                runOnUiThread {
                    pr.dialog.dismiss()
                    showResult("Vidéo exportée ✅", "Enregistrée dans : ${saved.location}", saved.uri, "video/mp4")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    pr.dialog.dismiss()
                    alert(
                        "Échec de l'export vidéo",
                        (e.message ?: e.toString()) + "\n\nEssayez l'export 720p ou la séquence PNG."
                    )
                }
            }
        }.start()
    }

    private fun showExportPng() {
        AlertDialog.Builder(this)
            .setTitle("Exporter en séquence PNG")
            .setItems(arrayOf("Avec le fond du projet", "Fond transparent (incrustation dans CapCut, Premiere…)")) { _, i ->
                exportPngSequence(transparent = i == 1)
            }
            .show()
    }

    private fun exportPngSequence(transparent: Boolean) {
        stopPlayback()
        saveCurrent(silent = true)
        val snap = editor.project.deepCopy()
        val pr = progressDialog("Export PNG…", snap.frameCount)
        Thread {
            try {
                val folder = stamp(snap.name)
                val r = Renderer()
                var bmp: Bitmap? = null
                var saved: MediaSaver.Saved? = null
                for (f in 0 until snap.frameCount) {
                    bmp = FrameRenderer.render(snap, f, snap.width, snap.height, transparent, r, bmp)
                    saved = MediaSaver.savePng(this, bmp, folder, String.format(Locale.US, "%s_%04d.png", folder, f + 1))
                    runOnUiThread { pr.bar.progress = f + 1; pr.text.text = "Image ${f + 1} / ${snap.frameCount}" }
                }
                bmp?.recycle()
                runOnUiThread {
                    pr.dialog.dismiss()
                    alert("Séquence exportée ✅", "${snap.frameCount} images PNG dans : ${saved?.location}")
                }
            } catch (e: Exception) {
                runOnUiThread { pr.dialog.dismiss(); alert("Échec de l'export", e.message ?: e.toString()) }
            }
        }.start()
    }

    private fun exportCurrentFrame() {
        val snap = editor.project.deepCopy()
        val frame = editor.frame
        Thread {
            try {
                val bmp = FrameRenderer.render(snap, frame, snap.width, snap.height, transparent = false)
                val saved = MediaSaver.savePng(this, bmp, "", stamp(snap.name) + "_img${frame + 1}.png")
                bmp.recycle()
                runOnUiThread { showResult("Image exportée ✅", "Enregistrée dans : ${saved.location}", saved.uri, "image/png") }
            } catch (e: Exception) {
                runOnUiThread { alert("Échec de l'export", e.message ?: e.toString()) }
            }
        }.start()
    }

    companion object {
        private const val REQ_IMAGE = 41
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

/** Lecture du nom de version sans dépendre de la génération de BuildConfig. */
object BuildConfigCompat {
    fun versionName(a: Activity): String = runCatching {
        a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: ""
    }.getOrDefault("")
}
