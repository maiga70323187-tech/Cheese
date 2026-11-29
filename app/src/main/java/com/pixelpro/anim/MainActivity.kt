package com.pixelpro.anim

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.export.AudioTools
import com.pixelpro.anim.export.FrameRenderer
import com.pixelpro.anim.export.GifEncoder
import com.pixelpro.anim.export.MediaSaver
import com.pixelpro.anim.export.VideoExporter
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.ProjectIO
import com.pixelpro.anim.data.ProjectRepository
import com.pixelpro.anim.ui.CanvasView
import com.pixelpro.anim.ui.DialogHost
import com.pixelpro.anim.ui.EditorDialogs
import com.pixelpro.anim.ui.ProjectDialogs
import com.pixelpro.anim.ui.TimelineView
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : Activity(), CanvasView.Host, TimelineView.Host, DialogHost {

    override lateinit var editor: Editor
    override val activity: Activity get() = this
    private val dialogs by lazy { EditorDialogs(this) }
    private var contextBar: LinearLayout? = null
    private var contextScroll: View? = null
    private var contextKey = ""
    private var fullscreen = false
    private val topBars = ArrayList<View>()
    private var player: android.media.MediaPlayer? = null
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
        if (isCharacter && intent?.getBooleanExtra(EXTRA_START_IMAGE, false) == true) {
            intent.removeExtra(EXTRA_START_IMAGE)
            pickImage()
        }
        if (!prefs.getBoolean("helpShown", false)) {
            prefs.edit().putBoolean("helpShown", true).apply()
            showHelp()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buildUi()
    }

    @Deprecated("Retour système : enregistre puis revient à l'accueil")
    override fun onBackPressed() = goHome()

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

    /** Fiche personnage ouverte depuis « Mes personnages » (enregistrée dans la bibliothèque de personnages). */
    private val isCharacter: Boolean get() = intent?.getBooleanExtra(EXTRA_CHARACTER, false) == true
    private val repo by lazy { ProjectRepository(this, if (isCharacter) "characters" else "projects") }
    private val charRepo by lazy { ProjectRepository(this, "characters") }
    private lateinit var currentFile: File

    /** Projet transmis par la page d'accueil, sinon dernier projet ouvert, sinon nouveau projet. */
    private fun loadInitialProject(): Project {
        val candidates = listOfNotNull(
            intent?.getStringExtra(EXTRA_FILE)?.let { File(it) },
            if (isCharacter) null else prefs.getString("last", null)?.let { File(repo.dir, it) },
        )
        for (f in candidates) {
            if (!f.exists()) continue
            try {
                val p = repo.load(f)
                currentFile = f
                return p
            } catch (e: Exception) {
                toast("Projet illisible : ${e.message}")
            }
        }
        val p = Project.createDefault("Mon animation")
        currentFile = repo.uniqueFile(p.name)
        p.name = currentFile.nameWithoutExtension
        return p
    }

    private fun saveCurrent(silent: Boolean) {
        try {
            repo.save(editor.project, currentFile)
            if (!isCharacter) prefs.edit().putString("last", currentFile.name).apply()
            if (!silent) toast("Projet enregistré : ${editor.project.name}")
        } catch (e: Exception) {
            toast("Échec de l'enregistrement : ${e.message}")
        }
    }

    private fun goHome() {
        stopPlayback()
        saveCurrent(silent = true)
        if (isTaskRoot) startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }

    // ------------------------------------------------------------------ Interface

    private fun buildUi() {
        stopPlayback()
        editor.clearListeners()
        toolButtons.clear()
        topBars.clear()
        paletteKey = 0
        contextKey = ""
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val cv = CanvasView(this, editor).also { it.host = this }
        val tl = TimelineView(this, editor).also { it.host = this }
        canvasView = cv
        timeline = tl
        val root = if (landscape) buildLandscape(cv, tl) else buildPortrait(cv, tl)
        tl.visibility = if (timelineVisible) View.VISIBLE else View.GONE
        topBars.forEach { it.visibility = if (fullscreen) View.GONE else View.VISIBLE }
        setContentView(root)
        editor.addListener { refreshUi() }
        refreshUi()
    }

    private fun buildPortrait(cv: CanvasView, tl: TimelineView): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        val tb = toolBar(false)
        val ob = optionsBar(false)
        topBars.add(tb); topBars.add(ob)
        root.addView(tb, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(ob, LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(contextBarView(), LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(cv, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(actionBar(), LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(tl, LinearLayout.LayoutParams(MATCH, px(150)))
        return root
    }

    private fun buildLandscape(cv: CanvasView, tl: TimelineView): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(BG) }
        val tb = toolBar(true)
        topBars.add(tb)
        root.addView(tb, LinearLayout.LayoutParams(WRAP, MATCH))
        val center = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        center.addView(contextBarView(), LinearLayout.LayoutParams(MATCH, WRAP))
        center.addView(cv, LinearLayout.LayoutParams(MATCH, 0, 1f))
        center.addView(actionBar(), LinearLayout.LayoutParams(MATCH, WRAP))
        center.addView(tl, LinearLayout.LayoutParams(MATCH, px(120)))
        root.addView(center, LinearLayout.LayoutParams(0, MATCH, 1f))
        val ob = optionsBar(true)
        topBars.add(ob)
        root.addView(ob, LinearLayout.LayoutParams(px(160), MATCH))
        return root
    }

    private fun contextBarView(): View {
        val ll = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(3), px(2), px(3), px(2))
            gravity = Gravity.CENTER_VERTICAL
        }
        contextBar = ll
        return HorizontalScrollView(this).apply {
            addView(ll)
            setBackgroundColor(0xFF17181D.toInt())
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            contextScroll = this
        }
    }

    /** Options propres à l'outil actif (sélection, styles, remplissage, pivot…). */
    private fun refreshContext() {
        val key = "${editor.eraserWhole}|${editor.boneAdjust}|${editor.currentArt}|${editor.layer?.bones?.size}|${editor.pointEdit}|${editor.boneIK}|${editor.motionPath != null}|${editor.selection.size}|${editor.boneAnimate}|${editor.tool}|${editor.hasSelection()}|${editor.clipboard.size}|${editor.brushStyle}|${editor.fillType}|" +
            "${editor.fillGap}|${editor.pivotMode}|${editor.layer?.type}|${editor.color2}"
        if (key == contextKey) return
        contextKey = key
        val bar = contextBar ?: return
        bar.removeAllViews()
        fun add(label: String, hint: String? = null, onClick: () -> Unit) = bar.addView(btn(label, 11.5f, hint, onClick = onClick).apply { minHeight = px(34) }, margins(1))
        fun selM(block: (Matrix, RectF) -> Unit) {
            val b = editor.selectionBounds() ?: return
            editor.checkpoint()
            val m = Matrix()
            block(m, b)
            editor.transformSelection(m)
        }
        when (editor.tool) {
            Tool.SELECT -> {
                add("Tout") { editor.selectAll() }
                if (editor.hasSelection()) {
                    add("Copier") { toast("${editor.copySelection()} élément(s) copié(s)") }
                    add("Couper") { editor.cutSelection() }
                    add("Dupliquer") { editor.duplicateSelection() }
                    add("🗑 Suppr.") { editor.deleteSelection() }
                    add("↔ Miroir") { selM { m, b -> m.setScale(-1f, 1f, b.centerX(), b.centerY()) } }
                    add("↕ Miroir") { selM { m, b -> m.setScale(1f, -1f, b.centerX(), b.centerY()) } }
                    add("⟳ 90°") { selM { m, b -> m.setRotate(90f, b.centerX(), b.centerY()) } }
                    add("⤒ Devant") { editor.orderSelection(true) }
                    add("⤓ Derrière") { editor.orderSelection(false) }
                    add("🎨 Couleur trait") { editor.styleSelection(color = editor.color or (0xFF shl 24)) }
                    add("🪣 Remplir") { editor.styleSelection(fill = editor.color or (0xFF shl 24)) }
                    add("Sans remplissage") { editor.styleSelection(removeFill = true) }
                    add("Épaisseur ${editor.brushSize.roundToInt()}") { editor.styleSelection(width = editor.brushSize) }
                    add("🖌 Style") { dialogs.showBrushStyle() }
                    if (editor.selection.size == 1) add(if (editor.pointEdit) "✎ Points : oui" else "✎ Points", "Modifier le tracé point par point") {
                        editor.pointEdit = !editor.pointEdit
                        editor.notifyChanged()
                    }
                    add("〰 Chemin", "Utiliser ce trait comme trajectoire pour un calque") {
                        if (editor.motionPathFromSelection()) toast("Chemin mémorisé : choisissez le calque à animer, outil Transfo. › « Suivre le chemin »")
                        else toast("Choisissez un trait (pas un texte ni une zone peinte)")
                    }
                    add("Désélectionner") { editor.clearSelection(); editor.notifyChanged() }
                }
                if (editor.clipboard.isNotEmpty()) add("Coller (${editor.clipboard.size})") { if (!editor.paste()) notEditable() }
            }
            Tool.BRUSH, Tool.LINE, Tool.RECT, Tool.ELLIPSE, Tool.POLYLINE -> {
                add("🖌 ${editor.brushStyle.label}", "Style du trait et pinceaux enregistrés") { dialogs.showBrushStyle() }
                add("Couche : ${com.pixelpro.anim.model.Art.NAMES[editor.currentArt]}", "Trait / Couleur (sous les traits) / Dessus / Dessous") {
                    editor.currentArt = (editor.currentArt + 1) % 4
                    editor.notifyChanged()
                    toast("Nouveaux traits sur la couche « ${com.pixelpro.anim.model.Art.NAMES[editor.currentArt]} »")
                }
                if (editor.tool == Tool.POLYLINE) {
                    add("✓ Terminer") { if (canvasView?.finishPolyline() != true) toast("Posez au moins deux points") }
                }
            }
            Tool.FILL -> {
                add("🪣 ${editor.fillType.label}") { dialogs.showFillOptions() }
                if (editor.fillType != com.pixelpro.anim.model.FillType.SOLID) add("Couleur 2") {
                    dialogs.pickColor("Couleur 2 du dégradé", editor.color2, true) { editor.color2 = it; refreshUi() }
                }
                add("Fermer les trous : ${editor.fillGap.roundToInt()} px") { dialogs.showFillOptions() }
            }
            Tool.BONE -> {
                val modeName = when { editor.boneAdjust -> "Mode : ✋ Ajuster"; editor.boneAnimate -> "Mode : 🎬 Animer"; else -> "Mode : ＋ Créer" }
                add(modeName, "Créer → Animer → Ajuster les articulations") {
                    when {
                        editor.boneAdjust -> { editor.boneAdjust = false; editor.boneAnimate = false; toast("Créer : tracez un os ; partez du bout d'un os pour l'enchaîner") }
                        editor.boneAnimate -> { editor.boneAnimate = false; editor.boneAdjust = true; toast("Ajuster : glissez une articulation (rond) pour la replacer sur le dessin") }
                        else -> { editor.boneAnimate = true; toast("Animer : faites pivoter un os, la clé est posée sur l'image courante") }
                    }
                    editor.notifyChanged()
                }
                if ((editor.layer?.bones?.size ?: 0) > 0) {
                    add("🎚 Contrôleurs") { dialogs.showControllers() }
                    add("📏 Limites") { dialogs.showLimits() }
                }
                if (editor.boneAnimate) add(if (editor.boneIK) "IK : oui (tirer l'extrémité)" else "IK : non (rotation directe)", "Cinématique inverse") {
                    editor.boneIK = !editor.boneIK
                    editor.notifyChanged()
                }
                add("◆ Clé d'os") { if (!editor.setBoneKey()) toast("Aucun os sur ce calque") }
                add("◇ Clé d'os") { if (!editor.deleteBoneKey()) toast("Pas de clé d'os sur cette image") }
                add("🗑 Tous les os") { if (!editor.clearBones()) toast("Aucun os sur ce calque") }
            }
            Tool.ERASER -> add(if (editor.eraserWhole) "Gomme : élément entier" else "Gomme : précise (sous la gomme)", "Précise : efface seulement ce qui est sous la gomme") {
                editor.eraserWhole = !editor.eraserWhole
                editor.notifyChanged()
            }
            Tool.STAMP -> add(if (editor.clipboard.isEmpty()) "Presse-papiers vide : copiez des traits (Sélection)" else "Touchez pour poser ${editor.clipboard.size} élément(s)") {}
            Tool.TEXT -> add("Touchez la scène pour écrire · ${com.pixelpro.anim.model.Fonts.NAMES[editor.textFont]}") {}
            Tool.TRANSFORM -> {
                if (editor.layer?.type != LayerType.CAMERA) {
                    add(if (editor.pivotMode) "Mode : ✛ Pivot" else "Mode : ✥ Déplacer", "Basculer entre déplacer le calque et placer son pivot") {
                        editor.pivotMode = !editor.pivotMode
                        editor.notifyChanged()
                        toast(if (editor.pivotMode) "Touchez la scène pour placer le pivot (articulation)" else "Mode déplacement")
                    }
                }
                add("◆ Éditer la clé…") { dialogs.showKeyEditor() }
                if (editor.motionPath != null) add("〰 Suivre le chemin…") { dialogs.showFollowPath() }
                add("🎥 Caméra") { cameraAction() }
            }
            else -> {}
        }
        contextScroll?.visibility = if (bar.childCount > 0 && !fullscreen) View.VISIBLE else View.GONE
    }

    private fun cameraAction() {
        if (editor.ensureCamera()) toast("Caméra ajoutée : Transfo. pour cadrer, ◆ pour animer, profondeur des calques pour la parallaxe")
        else toast("Calque caméra sélectionné")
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
            setOnLongClickListener { paletteOptions(c); true }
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

    private fun paletteOptions(c: Int) {
        AlertDialog.Builder(this)
            .setTitle(String.format("Couleur #%06X", c and 0xFFFFFF))
            .setItems(arrayOf("🔁  Remplacer partout par la couleur active", "🗑  Retirer de la palette", "🎨  Palette partagée entre projets…")) { _, w ->
                when (w) {
                    0 -> toast("${editor.replaceColor(c, editor.color or (0xFF shl 24))} élément(s) recoloré(s) dans tout le projet")
                    1 -> confirmRemoveColor(c)
                    2 -> dialogs.showSharedPalette()
                }
            }.show()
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
        add(btn("◆ Clé", 12f, "Poser une clé de transformation (appui long : valeurs précises et interpolation)", onLong = {
            dialogs.showKeyEditor()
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
        add(btn("⇄ Feuilleter", 12f, "Feuilletage rapide : dessin précédent → actuel → suivant") { flip() })
        add(btn("🚩 Repère", 12f, "Repère temporel sur cette image") { dialogs.showMarker() })
        add(btn("🔁 Substituer", 12f, "Exposer un autre dessin du calque (bibliothèque de dessins)") { dialogs.showSubstitution() })
        add(btn("👄 Lip-sync", 12f, "Synchronisation labiale : bouches A à X") { dialogs.showLipSync() })
        add(btn("⏱ Séquence", 12f, "Répéter, inverser, accélérer, décaler une plage d'images") { dialogs.showSequenceOps() })
        add(btn("🎥 Caméra", 12f, "Caméra virtuelle : cadrage, zoom, travelling, tremblement, parallaxe") { cameraAction() })
        add(btn("✨ Particules", 12f, "Pluie, neige, étincelles, fumée, feu…") { dialogs.choosePreset() })
        add(btn("⛶ Plein écran", 12f, "Masquer / afficher les barres d'outils") {
            fullscreen = !fullscreen
            topBars.forEach { it.visibility = if (fullscreen) View.GONE else View.VISIBLE }
            contextKey = ""
            refreshContext()
        })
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

    override fun refreshUi() {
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
        refreshContext()
    }

    private fun selectTool(t: Tool) {
        if (editor.tool == Tool.POLYLINE && t != Tool.POLYLINE) canvasView?.finishPolyline()
        if (t != Tool.TRANSFORM) editor.pivotMode = false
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
            if (n >= editor.project.frameCount) { editor.setFrame(0); startAudio() } else editor.setFrame(n)
            handler.postDelayed(this, 1000L / editor.project.fps.coerceAtLeast(1))
        }
    }

    /** Feuilletage (« flipping ») autour de l'image courante, comme on feuillette des feuilles de papier. */
    private fun flip() {
        val l = editor.layer ?: return
        val cur = editor.frame
        val key = l.keyAt(cur)
        val prev = key?.let { l.drawings.lowerKey(it) }
        val next = l.drawings.higherKey(cur)
        val seq = listOfNotNull(prev, cur, next, cur, prev, cur, next, cur)
        if (seq.size < 3) { toast("Pas de dessin voisin à feuilleter sur ce calque"); return }
        stopPlayback()
        seq.forEachIndexed { i, f -> handler.postDelayed({ editor.setFrame(f) }, i * 180L) }
        handler.postDelayed({ editor.setFrame(cur) }, seq.size * 180L)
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
        startAudio()
        handler.postDelayed(tick, 1000L / editor.project.fps.coerceAtLeast(1))
    }

    private val players = ArrayList<android.media.MediaPlayer>()
    private val delayedStarts = ArrayList<Runnable>()

    private fun clipFile(i: Int, clip: com.pixelpro.anim.model.AudioClip): File {
        val f = File(cacheDir, "play_${i}_" + (clip.data.length.toLong() * 31 + clip.name.hashCode()) + ".bin")
        if (!f.exists()) {
            cacheDir.listFiles { x -> x.name.startsWith("play_${i}_") }?.forEach { it.delete() }
            f.writeBytes(android.util.Base64.decode(clip.data, android.util.Base64.DEFAULT))
        }
        return f
    }

    /** Lecture de toutes les pistes son, synchronisées sur l'image courante. */
    private fun startAudio() {
        stopAudio()
        for ((i, clip) in editor.project.audioTracks.withIndex()) {
            try {
                val mp = android.media.MediaPlayer()
                mp.setDataSource(clipFile(i, clip).absolutePath)
                mp.prepare()
                mp.setVolume(clip.volume.coerceAtMost(1f), clip.volume.coerceAtMost(1f))
                val ms = ((editor.frame - clip.offsetFrame) * 1000L / editor.project.fps).toInt()
                players.add(mp)
                if (ms >= 0) {
                    if (ms < mp.duration) { mp.seekTo(ms); mp.start() }
                } else {
                    val r = Runnable { runCatching { mp.start() } }
                    delayedStarts.add(r)
                    handler.postDelayed(r, -ms.toLong())
                }
            } catch (e: Exception) {
                toast("Lecture de « ${clip.name} » impossible : ${e.message}")
            }
        }
    }

    private fun stopAudio() {
        delayedStarts.forEach { handler.removeCallbacks(it) }
        delayedStarts.clear()
        players.forEach { runCatching { it.stop() }; it.release() }
        players.clear()
    }

    /** Pistes décodées pour l'export (mixage). */
    private fun decodedTracks(p: Project): List<AudioTools.TrackIn> = p.audioTracks.mapIndexed { i, clip ->
        val f = File(cacheDir, "mix_$i.bin")
        f.writeBytes(android.util.Base64.decode(clip.data, android.util.Base64.DEFAULT))
        val pcm = AudioTools.decodePcm(f)
        f.delete()
        AudioTools.TrackIn(pcm, clip.offsetFrame * 1_000_000L / p.fps, clip.volume)
    }

    override fun stopPlayback() {
        if (!editor.playing) return
        editor.playing = false
        handler.removeCallbacks(tick)
        stopAudio()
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

    override fun onTextRequest(localX: Float, localY: Float, editIndex: Int) = dialogs.showText(localX, localY, editIndex)

    override fun onAudioLongPress(track: Int) = dialogs.showTrack(track) { pickAudio() }

    // ------------------------------------------------------------------ Menus et dialogues

    private fun showMenu() {
        stopPlayback()
        val items = listOf<Pair<String, () -> Unit>>(
            "🏠  Accueil — mes projets" to { goHome() },
            "🧍  Insérer un personnage de ma bibliothèque…" to { showInsertCharacter() },
            "🔄  Mettre à jour les personnages de ce projet" to { updateCharacters() },
            "💾  Enregistrer" to { saveCurrent(silent = false) },
            "💾  Enregistrer sous…" to { showSaveAs() },
            "⚙️  Paramètres du projet…" to { showProjectSettings() },
            "🖼  Importer une image (référence / rotoscopie)…" to { pickImage() },
            "🔊  Son : importer / régler (voix, musique)…" to { dialogs.showAudio { pickAudio() } },
            "📚  Bibliothèque : éléments et poses…" to { dialogs.showLibrary() },
            "🎬  Exporter en vidéo MP4 (avec le son)…" to { showExportVideo() },
            "🎞  Exporter en GIF animé…" to { showExportGif() },
            "🗂  Exporter en séquence PNG…" to { showExportPng() },
            "🖼  Exporter en séquence JPEG" to { exportPngSequence(transparent = false, jpeg = true) },
            "🧩  Exporter une planche de sprites (jeux)…" to { exportSpriteSheet() },
            "📐  Exporter l'image courante en SVG (vectoriel)" to { exportSvg() },
            "📄  Exporter un storyboard PDF…" to { showExportPdf() },
            "🎵  Exporter le son en WAV" to { exportWav() },
            "📸  Exporter l'image courante (PNG)" to { exportCurrentFrame() },
            "🧅  Options de saisie (pelure, stylet)…" to { showOptions() },
            "🧭  Affichage : grille, perspective, miroir, table lumineuse…" to { dialogs.showViewOptions { canvasView?.resetView() } },
            "🎨  Palette partagée entre projets…" to { dialogs.showSharedPalette() },
            "⌨️  Raccourcis clavier" to { showShortcuts() },
            "❓  Aide et gestes" to { showHelp() },
            "ℹ️  À propos" to { showAbout() },
        )
        AlertDialog.Builder(this)
            .setTitle(if (isCharacter) "🧍 Personnage : ${editor.project.name}" else editor.project.name)
            .setItems(items.map { it.first }.toTypedArray()) { _, w -> items[w].second() }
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

    private fun showProjectSettings() {
        val p = editor.project
        ProjectDialogs.show(this, p) { s ->
            editor.checkpoint()
            p.width = s.width
            p.height = s.height
            p.fps = s.fps
            val minFrames = p.lastUsedFrame() + 1
            p.frameCount = max(s.frames, minFrames)
            p.background = s.background
            if (s.frames < minFrames) toast("Durée ajustée à $minFrames images pour conserver vos dessins")
            editor.setFrame(editor.frame)
            editor.notifyChanged()
            canvasView?.resetView()
        }
    }

    /** Enregistre une copie sous un nouveau nom ; la suite du travail se fait dans la copie. */
    private fun showSaveAs() {
        val e = EditText(this).apply { setSingleLine(); setText(editor.project.name) }
        val (scroll, box) = dialogBox()
        box.addView(label("Nouveau nom"))
        box.addView(e)
        AlertDialog.Builder(this)
            .setTitle("Enregistrer sous")
            .setView(scroll)
            .setPositiveButton("Enregistrer") { _, _ ->
                val name = e.text.toString().trim()
                if (name.isEmpty() || name == editor.project.name) {
                    saveCurrent(silent = false)
                    return@setPositiveButton
                }
                saveCurrent(silent = true)
                currentFile = repo.uniqueFile(name)
                editor.project.name = currentFile.nameWithoutExtension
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
        val actions = ArrayList<Pair<String, () -> Unit>>()
        actions += "⚙️  Propriétés : parent, profondeur, fusion, masque, effets…" to { dialogs.showLayerProperties(i) }
        if (l.type == LayerType.PARTICLES) actions += "✨  Réglages des particules…" to { dialogs.showParticles(i) }
        if (l.type == LayerType.IMAGE) actions += "🖊  Vectoriser le dessin numérisé…" to { dialogs.vectorize(i) }
        actions += "✏️  Renommer" to { showRenameLayer(i) }
        actions += "🌓  Opacité (${(l.opacity * 100).roundToInt()} %)" to { showLayerOpacity(i) }
        if (l.type != LayerType.CAMERA) actions += "⧉  Dupliquer le calque" to { editor.duplicateLayer(i) }
        if (l.type != LayerType.CAMERA) actions += "📚  Ajouter à la bibliothèque (avec son rig)…" to { dialogs.saveLayerToLibrary(i) }
        actions += "⬆️  Monter (passer devant)" to { if (!editor.moveLayer(i, 1)) toast("Déjà au premier plan") }
        actions += "⬇️  Descendre (passer derrière)" to { if (!editor.moveLayer(i, -1)) toast("Déjà à l'arrière-plan") }
        actions += (if (l.locked) "🔓  Déverrouiller" else "🔒  Verrouiller") to { editor.toggleLock(i) }
        actions += "↺  Réinitialiser les transformations" to { editor.resetTransforms(i) }
        actions += "🗑  Supprimer le calque" to {
            AlertDialog.Builder(this)
                .setTitle("Supprimer « ${l.name} » ?")
                .setPositiveButton("Supprimer") { _, _ ->
                    if (!editor.deleteLayer(i)) toast("Il faut garder au moins un calque de dessin")
                }
                .setNegativeButton("Annuler", null)
                .show()
        }
        AlertDialog.Builder(this)
            .setTitle(l.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, w -> actions[w].second() }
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
            GESTES
            • 1 doigt / stylet : outil actif · 2 doigts : zoom, déplacement et rotation de la vue
            • Barre sous les outils : options de l'outil actif (style, sélection, pivot, os…)

            OUTILS
            ⬚ Sélection : touchez un trait ou entourez-en plusieurs ; poignées : coins = taille, rond = rotation. Copier/coller, miroir, ordre, couleur…
            ✏️ Pinceau (styles lisse, crayon, marqueur, aérographe) · ╱ Ligne · ⌇ Polyligne · ▭ ◯ Formes · T Texte (apparition lettre par lettre)
            🪣 Remplir : peint la zone fermée par un ou plusieurs traits (trous fermés), dégradés possibles ; toucher une zone peinte change sa couleur
            ✥ Transfo. : déplacer / pivoter / agrandir le calque ou la caméra ; mode Pivot pour placer l'articulation ; trajectoire affichée
            🦴 Os : créez un squelette (Créer), animez-le (Animer, IK), replacez les articulations (Ajuster) ; 🎚 contrôleurs, 📏 limites anatomiques
            🧍 Personnages : créez-les depuis l'accueil (pantin type à redessiner), riggez-les, puis Menu › Insérer un personnage dans n'importe quel projet

            TIMELINE
            ● dessin · A/B… dessin substitué · ─ maintien · ◆ clé (bleu linéaire, violet lissé, rouge maintien) · 🚩 repère · 🔊 son
            Appui long sur un calque : propriétés (parent, profondeur, fusion, masque, effets), bibliothèque, vectorisation…

            ANIMER
            • Image par image : ⧉ Dupliquer / ＋ Vide, pelure d'oignon 🧅, ⇥/⇤ exposition, ⏱ Séquence (répéter, inverser, vitesse, intervalles par morphing)
            • Cut-out : un calque par membre, parent → enfant, pivots, clés ◆ (appui long = valeurs précises et interpolation), poses en bibliothèque
            • Parole : 🔊 importer la voix, 👄 Lip-sync (bouches A à X, manuel ou automatique), 🔁 Substituer
            • Mise en scène : 🎥 Caméra (cadrage, zoom, tremblement) + profondeur des calques (parallaxe), ✨ Particules

            EXPORT
            MP4 avec le son · GIF animé · séquence PNG (transparente) · planche de sprites + JSON · image unique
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

    private fun pickAudio() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "audio/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent.createChooser(i, "Choisir un son (voix, musique)"), REQ_AUDIO)
        } catch (e: ActivityNotFoundException) {
            toast("Aucune application de fichiers audio disponible")
        }
    }

    private fun displayName(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull() ?: "Son"

    @Deprecated("API Activity classique")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode == REQ_AUDIO && resultCode == RESULT_OK && uri != null) {
            dialogs.importAudio(uri, displayName(uri))
            return
        }
        if (requestCode != REQ_IMAGE || resultCode != RESULT_OK || uri == null) return
        toast("Import de l'image…")
        Thread {
            try {
                val bmp = decodeSampled(uri, 2048)
                val enc = ProjectIO.encodeBitmap(bmp)
                runOnUiThread {
                    editor.addImageLayer(bmp, enc, if (isCharacter) "Corps (image)" else "Référence ${editor.project.layers.count { it.type == LayerType.IMAGE } + 1}")
                    if (isCharacter) {
                        editor.layer?.let { l -> editor.project.layers.firstOrNull { it.type == LayerType.IMAGE && it.image === bmp }?.let { it.opacity = 1f; editor.selectLayer(editor.project.layers.indexOf(it)) } }
                        editor.tool = Tool.BONE
                        editor.notifyChanged()
                        toast("Image ajoutée : tracez les os avec l'outil Os (mode Créer), puis réglez les limites 📏")
                        return@runOnUiThread
                    }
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
        repo.safeName(name).replace(' ', '_') + "_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.FRANCE).format(Date())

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
            .setItems(arrayOf("720p (rapide, léger pour WhatsApp)", "1080p (haute qualité)", "Résolution du projet (${p.width}×${p.height}, jusqu'à 4K selon l'appareil)")) { _, i ->
                exportVideo(when (i) { 0 -> 1280; 1 -> 1920; else -> max(p.width, p.height) })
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
                var final = out
                var audioNote = ""
                if (snap.audioTracks.isNotEmpty()) {
                    runOnUiThread { pr.text.text = "Mixage de ${snap.audioTracks.size} piste(s) son…" }
                    try {
                        val withAudio = File(cacheDir, "export_av.mp4")
                        AudioTools.muxTracks(out, decodedTracks(snap), withAudio, snap.frameCount * 1_000_000L / snap.fps)
                        final = withAudio
                        audioNote = "\nSon intégré ✅ (${snap.audioTracks.size} piste(s) mixée(s))"
                    } catch (e: Exception) {
                        audioNote = "\n⚠️ Son non intégré (${e.message}) : vidéo muette exportée."
                    }
                }
                runOnUiThread { pr.text.text = "Enregistrement dans la galerie…" }
                val saved = MediaSaver.saveVideo(this, final, stamp(snap.name) + ".mp4")
                out.delete()
                final.delete()
                runOnUiThread {
                    pr.dialog.dismiss()
                    showResult("Vidéo exportée ✅", "Enregistrée dans : ${saved.location}$audioNote", saved.uri, "video/mp4")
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

    private fun exportPngSequence(transparent: Boolean, jpeg: Boolean = false) {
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
                    saved = MediaSaver.savePng(this, bmp, folder, String.format(Locale.US, if (jpeg) "%s_%04d.jpg" else "%s_%04d.png", folder, f + 1), jpeg)
                    runOnUiThread { pr.bar.progress = f + 1; pr.text.text = "Image ${f + 1} / ${snap.frameCount}" }
                }
                bmp?.recycle()
                runOnUiThread {
                    pr.dialog.dismiss()
                    alert("Séquence exportée ✅", "${snap.frameCount} images ${if (jpeg) "JPEG" else "PNG"} dans : ${saved?.location}")
                }
            } catch (e: Exception) {
                runOnUiThread { pr.dialog.dismiss(); alert("Échec de l'export", e.message ?: e.toString()) }
            }
        }.start()
    }

    private fun showExportGif() {
        AlertDialog.Builder(this)
            .setTitle("Exporter en GIF animé")
            .setItems(arrayOf("Petit (320 px) — messageries", "Moyen (480 px)", "Grand (720 px)", "Moyen, fond transparent")) { _, i ->
                exportGif(intArrayOf(320, 480, 720, 480)[i], transparent = i == 3)
            }.show()
    }

    private fun exportGif(maxLong: Int, transparent: Boolean) {
        stopPlayback()
        saveCurrent(silent = true)
        val snap = editor.project.deepCopy()
        val pr = progressDialog("Export GIF…", snap.frameCount)
        Thread {
            try {
                val (w, h) = dims(snap, maxLong, 2)
                val out = File(cacheDir, "export.gif")
                val r = Renderer()
                var bmp: Bitmap? = null
                val px = IntArray(w * h)
                out.outputStream().buffered().use { os ->
                    val g = GifEncoder(os, w, h, (100f / snap.fps).roundToInt().coerceAtLeast(2))
                    for (f in 0 until snap.frameCount) {
                        bmp = FrameRenderer.render(snap, f, w, h, transparent, r, bmp)
                        bmp!!.getPixels(px, 0, w, 0, 0, w, h)
                        g.addFrame(px, transparent)
                        runOnUiThread { pr.bar.progress = f + 1; pr.text.text = "Image ${f + 1} / ${snap.frameCount}" }
                    }
                    g.finish()
                }
                bmp?.recycle()
                val saved = MediaSaver.saveToPictures(this, out, stamp(snap.name) + ".gif", "image/gif")
                out.delete()
                runOnUiThread { pr.dialog.dismiss(); showResult("GIF exporté ✅", "Enregistré dans : ${saved.location}", saved.uri, "image/gif") }
            } catch (e: Exception) {
                runOnUiThread { pr.dialog.dismiss(); alert("Échec de l'export GIF", e.message ?: e.toString()) }
            }
        }.start()
    }

    /** Planche de sprites PNG transparente + description JSON (moteurs de jeu). */
    private fun exportSpriteSheet() {
        stopPlayback()
        val snap = editor.project.deepCopy()
        val pr = progressDialog("Planche de sprites…", snap.frameCount)
        Thread {
            try {
                val n = snap.frameCount
                val cols = kotlin.math.ceil(kotlin.math.sqrt(n.toDouble())).toInt()
                val rowsN = (n + cols - 1) / cols
                val (cw, ch) = dims(snap, 256, 2)
                val sheet = Bitmap.createBitmap(cw * cols, ch * rowsN, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(sheet)
                val r = Renderer()
                var bmp: Bitmap? = null
                val frames = org.json.JSONArray()
                for (f in 0 until n) {
                    bmp = FrameRenderer.render(snap, f, cw, ch, transparent = true, r = r, reuse = bmp)
                    val x = (f % cols) * cw
                    val y = (f / cols) * ch
                    canvas.drawBitmap(bmp!!, x.toFloat(), y.toFloat(), null)
                    frames.put(org.json.JSONObject().put("index", f).put("x", x).put("y", y).put("w", cw).put("h", ch))
                    runOnUiThread { pr.bar.progress = f + 1 }
                }
                bmp?.recycle()
                val base = stamp(snap.name) + "_sprites"
                val saved = MediaSaver.savePng(this, sheet, "", "$base.png")
                sheet.recycle()
                val meta = org.json.JSONObject().put("image", "$base.png").put("fps", snap.fps).put("frameWidth", cw)
                    .put("frameHeight", ch).put("columns", cols).put("rows", rowsN).put("frames", frames)
                val jf = File(cacheDir, "$base.json")
                jf.writeText(meta.toString(2))
                val savedJson = MediaSaver.saveDownload(this, jf, "$base.json")
                jf.delete()
                runOnUiThread {
                    pr.dialog.dismiss()
                    showResult("Planche exportée ✅", "Image : ${saved.location}\nDescription : ${savedJson.location}\n$n images de ${cw}×${ch} px, $cols colonnes.", saved.uri, "image/png")
                }
            } catch (e: Exception) {
                runOnUiThread { pr.dialog.dismiss(); alert("Échec de l'export", e.message ?: e.toString()) }
            }
        }.start()
    }

    private fun exportSvg() {
        val snap = editor.project.deepCopy()
        val frame = editor.frame
        Thread {
            try {
                val f = File(cacheDir, stamp(snap.name) + "_img${frame + 1}.svg")
                f.writeText(com.pixelpro.anim.export.SvgExporter.export(snap, frame))
                val saved = MediaSaver.saveDownload(this, f, f.name, "image/svg+xml")
                f.delete()
                runOnUiThread { showResult("SVG exporté ✅", "Enregistré dans : ${saved.location}\n(Les particules et effets ne sont pas exportés en vectoriel.)", saved.uri, "image/svg+xml") }
            } catch (e: Exception) {
                runOnUiThread { alert("Échec de l'export SVG", e.message ?: e.toString()) }
            }
        }.start()
    }

    private fun showExportPdf() {
        val keys = com.pixelpro.anim.export.StoryboardPdf.keyFrames(editor.project)
        AlertDialog.Builder(this)
            .setTitle("Storyboard PDF (6 images par page)")
            .setItems(arrayOf("Images clés uniquement (${keys.size})", "Toutes les images (${editor.project.frameCount})", "Une image sur ${editor.project.fps / 2} (rythme)")) { _, i ->
                val p = editor.project
                val frames = when (i) {
                    0 -> keys
                    1 -> (0 until p.frameCount).toList()
                    else -> (0 until p.frameCount step max(1, p.fps / 2)).toList()
                }
                exportPdf(frames)
            }.show()
    }

    private fun exportPdf(frames: List<Int>) {
        val snap = editor.project.deepCopy()
        val pr = progressDialog("Storyboard PDF…", 1)
        Thread {
            try {
                val f = File(cacheDir, stamp(snap.name) + "_storyboard.pdf")
                com.pixelpro.anim.export.StoryboardPdf.export(snap, frames, f)
                val saved = MediaSaver.saveDownload(this, f, f.name, "application/pdf")
                f.delete()
                runOnUiThread { pr.dialog.dismiss(); showResult("Storyboard exporté ✅", "${frames.size} images · ${saved.location}", saved.uri, "application/pdf") }
            } catch (e: Exception) {
                runOnUiThread { pr.dialog.dismiss(); alert("Échec du storyboard", e.message ?: e.toString()) }
            }
        }.start()
    }

    private fun exportWav() {
        if (editor.project.audioTracks.isEmpty()) { toast("Aucun son dans ce projet"); return }
        val snap = editor.project.deepCopy()
        val name = stamp(snap.name) + ".wav"
        Thread {
            try {
                val out = File(cacheDir, name)
                val maxEnd = snap.audioTracks.maxOf { it.offsetFrame * 1_000_000L / snap.fps + it.durationMs * 1000L }
                AudioTools.exportMixWav(decodedTracks(snap), max(maxEnd, snap.frameCount * 1_000_000L / snap.fps), out)
                val saved = MediaSaver.saveDownload(this, out, name, "audio/wav")
                out.delete()
                runOnUiThread { showResult("Son exporté ✅", "Enregistré dans : ${saved.location}", saved.uri, "audio/wav") }
            } catch (e: Exception) {
                runOnUiThread { alert("Échec de l'export WAV", e.message ?: e.toString()) }
            }
        }.start()
    }

    private fun showInsertCharacter() {
        Thread {
            val list = runCatching { charRepo.list() }.getOrDefault(emptyList())
                .filter { !isCharacter || it.file != currentFile }
            runOnUiThread {
                if (list.isEmpty()) { alert("Aucun personnage", "Créez d'abord un personnage depuis l'accueil (section « Mes personnages »)."); return@runOnUiThread }
                AlertDialog.Builder(this).setTitle("Insérer un personnage")
                    .setItems(list.map { "🧍 ${it.name}" }.toTypedArray()) { _, w ->
                        try {
                            val ch = charRepo.load(list[w].file)
                            editor.insertCharacter(ch, list[w].name)
                            toast("« ${list[w].name} » inséré : déplacez-le avec Transfo. sur son calque 🧍, animez ses parties")
                        } catch (e: Exception) {
                            alert("Insertion impossible", e.message ?: e.toString())
                        }
                    }.show()
            }
        }.start()
    }

    private fun updateCharacters() {
        val ids = editor.charactersInProject()
        if (ids.isEmpty()) { toast("Aucun personnage de la bibliothèque dans ce projet"); return }
        var up = 0; var add = 0; var missing = 0
        for (id in ids) {
            val f = charRepo.findCharacter(id)
            if (f == null) { missing++; continue }
            val (u, a) = editor.updateCharacter(charRepo.load(f))
            up += u; add += a
        }
        alert("Personnages mis à jour", "$up partie(s) mise(s) à jour, $add ajoutée(s)" + (if (missing > 0) "\n$missing personnage(s) introuvable(s) dans la bibliothèque" else "") +
            "\nL'animation du projet (clés, poses, bouches) est conservée.")
    }

    private fun showShortcuts() {
        alert(
            "Raccourcis clavier (tablette, Chromebook)",
            """
            Ctrl+Z annuler · Ctrl+Y / Ctrl+Maj+Z rétablir · Ctrl+S enregistrer
            Ctrl+C / X / V copier, couper, coller · Ctrl+A tout sélectionner · Suppr effacer la sélection
            Espace lecture/pause · ← → image précédente/suivante · ↑ ↓ calque au-dessus/au-dessous
            V sélection · B pinceau · E gomme · L ligne · P polyligne · R rectangle · O ellipse
            T texte · G remplir · I pipette · Q transformer · J os · S tampon
            K clé · N nouveau dessin vide · D dupliquer le dessin · F feuilleter · Échap désélectionner
            """.trimIndent()
        )
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val ctrl = event.isCtrlPressed
        val tool = mapOf(
            android.view.KeyEvent.KEYCODE_V to Tool.SELECT, android.view.KeyEvent.KEYCODE_B to Tool.BRUSH,
            android.view.KeyEvent.KEYCODE_E to Tool.ERASER, android.view.KeyEvent.KEYCODE_L to Tool.LINE,
            android.view.KeyEvent.KEYCODE_P to Tool.POLYLINE, android.view.KeyEvent.KEYCODE_R to Tool.RECT,
            android.view.KeyEvent.KEYCODE_O to Tool.ELLIPSE, android.view.KeyEvent.KEYCODE_T to Tool.TEXT,
            android.view.KeyEvent.KEYCODE_G to Tool.FILL, android.view.KeyEvent.KEYCODE_I to Tool.PICKER,
            android.view.KeyEvent.KEYCODE_Q to Tool.TRANSFORM, android.view.KeyEvent.KEYCODE_J to Tool.BONE,
            android.view.KeyEvent.KEYCODE_S to Tool.STAMP,
        )
        val handled = when {
            ctrl && keyCode == android.view.KeyEvent.KEYCODE_Z && event.isShiftPressed -> { editor.redo(); true }
            ctrl && keyCode == android.view.KeyEvent.KEYCODE_Z -> { editor.undo(); true }
            ctrl && keyCode == android.view.KeyEvent.KEYCODE_Y -> { editor.redo(); true }
            ctrl && keyCode == android.view.KeyEvent.KEYCODE_S -> { saveCurrent(silent = false); true }
            ctrl && keyCode == android.view.KeyEvent.KEYCODE_C -> { toast("${editor.copySelection()} élément(s) copié(s)"); refreshUi(); true }
            ctrl && keyCode == android.view.KeyEvent.KEYCODE_X -> { editor.cutSelection(); true }
            ctrl && keyCode == android.view.KeyEvent.KEYCODE_V -> { editor.paste(); true }
            ctrl && keyCode == android.view.KeyEvent.KEYCODE_A -> { editor.selectAll(); true }
            ctrl -> false
            keyCode == android.view.KeyEvent.KEYCODE_SPACE -> { togglePlay(); true }
            keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { editor.setFrame(editor.frame - 1); true }
            keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { editor.setFrame(editor.frame + 1); true }
            keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP -> { editor.selectLayer(editor.layerIndex + 1); true }
            keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN -> { editor.selectLayer(editor.layerIndex - 1); true }
            keyCode == android.view.KeyEvent.KEYCODE_FORWARD_DEL || keyCode == android.view.KeyEvent.KEYCODE_DEL -> editor.deleteSelection()
            keyCode == android.view.KeyEvent.KEYCODE_ESCAPE -> { editor.clearSelection(); editor.notifyChanged(); true }
            keyCode == android.view.KeyEvent.KEYCODE_K -> { editor.setTransformKey(); true }
            keyCode == android.view.KeyEvent.KEYCODE_N -> { editor.newDrawing(false); true }
            keyCode == android.view.KeyEvent.KEYCODE_D -> { editor.newDrawing(true); true }
            keyCode == android.view.KeyEvent.KEYCODE_F -> { flip(); true }
            tool.containsKey(keyCode) -> { selectTool(tool.getValue(keyCode)); true }
            else -> false
        }
        return handled || super.onKeyDown(keyCode, event)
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
        const val EXTRA_FILE = "project_file"
        const val EXTRA_CHARACTER = "is_character"
        const val EXTRA_START_IMAGE = "start_image"
        private const val REQ_IMAGE = 41
        private const val REQ_AUDIO = 42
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
