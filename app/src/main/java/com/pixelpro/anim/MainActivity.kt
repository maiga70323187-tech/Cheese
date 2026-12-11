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
import android.widget.ImageView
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
import com.pixelpro.anim.export.FileNames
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
import com.pixelpro.anim.ui.ColorWheelView
import com.pixelpro.anim.ui.EditorDialogs
import com.pixelpro.anim.ui.FrameStripView
import com.pixelpro.anim.ui.Icons
import com.pixelpro.anim.ui.Sheet
import com.pixelpro.anim.ui.Theme
import com.pixelpro.anim.ui.ProjectDialogs
import com.pixelpro.anim.ui.ReferenceView
import com.pixelpro.anim.ui.TimelineView
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : Activity(), CanvasView.Host, TimelineView.Host, FrameStripView.Host, DialogHost {

    override lateinit var editor: Editor
    override val activity: Activity get() = this
    private val dialogs by lazy { EditorDialogs(this).also { it.onPickGrain = { pickGrain() } } }
    private var contextBar: LinearLayout? = null
    private var contextScroll: View? = null
    /** Vue de référence flottante (modèle couleur toujours visible). */
    private var referenceView: ReferenceView? = null
    private var refVisible = false
    private var refMode = 0
    private var refImage: Bitmap? = null
    private val refFile by lazy { java.io.File(java.io.File(filesDir, "reference").apply { mkdirs() }, "modele.png") }
    private var contextKey = ""
    private var fullscreen = false
    private val uiBars = ArrayList<View>()
    private val iconViews = HashMap<String, ImageView>()
    private var player: android.media.MediaPlayer? = null
    private var canvasView: CanvasView? = null
    private var timeline: TimelineView? = null
    private var strip: FrameStripView? = null
    private var optionsPanel: View? = null
    private var optionsVisible = false
    private var frameLabel: TextView? = null
    private var colorDot: View? = null
    private var sizeDot: View? = null
    private var timelineVisible = false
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
        editor.pressureFx = prefs.getInt("pressureFx", 0).coerceIn(0, 2)
        editor.speedPressure = prefs.getBoolean("speedPressure", false)
        editor.gradePreview = prefs.getBoolean("gradePreview", true)
        editor.onionOutline = prefs.getBoolean("onionOutline", false)
        editor.pixelGrid = prefs.getBoolean("pixelGrid", true)
        timelineVisible = prefs.getBoolean("timelineVisible2", false)
        refVisible = prefs.getBoolean("refVisible", false)
        refMode = prefs.getInt("refMode", 0)
        if (refImage == null && refFile.exists()) refImage = runCatching { BitmapFactory.decodeFile(refFile.path) }.getOrNull()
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
            .putInt("pressureFx", editor.pressureFx)
            .putBoolean("speedPressure", editor.speedPressure)
            .putBoolean("gradePreview", editor.gradePreview)
            .putBoolean("onionOutline", editor.onionOutline)
            .putBoolean("pixelGrid", editor.pixelGrid)
            .putBoolean("timelineVisible2", timelineVisible)
            .putBoolean("refVisible", refVisible)
            .putInt("refMode", refMode)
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
    //
    // Direction artistique « carnet à feuilleter » : fond sombre et plat, icônes au trait, un seul accent.
    //  ┌ barre du haut : retour · annuler · rétablir ······ dupliquer l'image · pelure · ⋮
    //  ├ outils : pinceau · gomme · lasso · remplir · texte · formes · plus ··· taille · couleur
    //  ├ feuille (+ pastille flottante d'options de l'outil)
    //  ├ (timeline pro des calques, sur demande)
    //  ├ transport : son ··· ⏮ ◀ ▶ ▶ ⏭ ··· n° d'image · calques · plein écran
    //  └ bande d'images (miniatures numérotées, « + »)

    private val shapeTools = listOf(Tool.LINE, Tool.POLYLINE, Tool.RECT, Tool.ELLIPSE)
    private val extraTools = listOf(Tool.CUTTER, Tool.TRANSFORM, Tool.BONE, Tool.PICKER, Tool.STAMP)
    private var lastShape = Tool.RECT

    private fun toolIcon(t: Tool) = when (t) {
        Tool.SELECT -> "lasso"; Tool.BRUSH -> "brush"; Tool.ERASER -> "eraser"; Tool.LINE -> "line"
        Tool.POLYLINE -> "polyline"; Tool.RECT -> "rect"; Tool.ELLIPSE -> "ellipse"; Tool.TEXT -> "text"
        Tool.FILL -> "fill"; Tool.PICKER -> "picker"; Tool.TRANSFORM -> "transform"; Tool.STAMP -> "stamp"
        Tool.BONE -> "bone"; Tool.CUTTER -> "cut"
    }

    private fun buildUi() {
        stopPlayback()
        editor.clearListeners()
        iconViews.clear()
        uiBars.clear()
        contextKey = ""
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val cv = CanvasView(this, editor).also { it.host = this }
        val tl = TimelineView(this, editor).also { it.host = this }
        val fs = FrameStripView(this, editor).also { it.host = this }
        canvasView = cv
        timeline = tl
        strip = fs
        val root = if (landscape) buildLandscape(cv, tl, fs) else buildPortrait(cv, tl, fs)
        tl.visibility = if (timelineVisible) View.VISIBLE else View.GONE
        applyFullscreen()
        setContentView(root)
        editor.addListener { refreshUi() }
        refreshUi()
    }

    private fun buildPortrait(cv: CanvasView, tl: TimelineView, fs: FrameStripView): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.BAR) }
        val top = topBar()
        val tools = toolBar(vertical = false)
        uiBars.add(top); uiBars.add(tools)
        root.addView(top, LinearLayout.LayoutParams(MATCH, px(48)))
        root.addView(tools, LinearLayout.LayoutParams(MATCH, px(54)))
        root.addView(divider())
        root.addView(optionsPanelView(), LinearLayout.LayoutParams(MATCH, WRAP))
        root.addView(canvasArea(cv), LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(divider())
        root.addView(tl, LinearLayout.LayoutParams(MATCH, px(150)))
        root.addView(transportBar(), LinearLayout.LayoutParams(MATCH, px(44)))
        root.addView(fs, LinearLayout.LayoutParams(MATCH, px(68)))
        return root
    }

    private fun buildLandscape(cv: CanvasView, tl: TimelineView, fs: FrameStripView): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.BAR) }
        val top = topBar()
        uiBars.add(top)
        root.addView(top, LinearLayout.LayoutParams(MATCH, px(44)))
        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val rail = toolBar(vertical = true)
        uiBars.add(rail)
        body.addView(rail, LinearLayout.LayoutParams(px(56), MATCH))
        val center = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        center.addView(optionsPanelView(), LinearLayout.LayoutParams(MATCH, WRAP))
        center.addView(canvasArea(cv), LinearLayout.LayoutParams(MATCH, 0, 1f))
        center.addView(tl, LinearLayout.LayoutParams(MATCH, px(112)))
        body.addView(center, LinearLayout.LayoutParams(0, MATCH, 1f))
        root.addView(body, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(transportBar(), LinearLayout.LayoutParams(MATCH, px(40)))
        root.addView(fs, LinearLayout.LayoutParams(MATCH, px(58)))
        return root
    }

    /** Bouton icône (sans texte) ; le nom sert d'info-bulle et d'accessibilité. */
    private fun iconBtn(id: String, icon: String, desc: String, sizeDp: Int = 40, onLong: (() -> Unit)? = null, onClick: () -> Unit) =
        ImageView(this).apply {
            setImageDrawable(Icons.IconDrawable(icon, Theme.ICON, px(22)))
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = desc
            tooltipText = desc
            isClickable = true
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Theme.RIPPLE), null, Theme.round(Color.WHITE, 10 * dp))
            setOnClickListener { onClick() }
            onLong?.let { l -> setOnLongClickListener { l(); true } }
            layoutParams = LinearLayout.LayoutParams(px(sizeDp), px(sizeDp)).apply { setMargins(px(2), px(2), px(2), px(2)) }
            iconViews[id] = this
        }

    /** État visuel d'un bouton icône : actif (fond accent), allumé (icône accent) ou neutre. */
    private fun styleIcon(id: String, selected: Boolean, lit: Boolean = false, icon: String? = null) {
        val v = iconViews[id] ?: return
        val dr = v.drawable as? Icons.IconDrawable
        val name = icon ?: dr?.name ?: return
        val color = when { selected -> Theme.ON_ACCENT; lit -> Theme.ACCENT; else -> Theme.ICON }
        if (dr == null || dr.name != name || dr.color != color) v.setImageDrawable(Icons.IconDrawable(name, color, px(22)))
        v.background = if (selected) Theme.round(Theme.ACCENT, 10 * dp)
        else android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Theme.RIPPLE), null, Theme.round(Color.WHITE, 10 * dp))
    }

    private fun divider() = View(this).apply { setBackgroundColor(Theme.LINE); layoutParams = LinearLayout.LayoutParams(MATCH, px(1)) }

    private fun spacer() = View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }

    private fun topBar(): View {
        val ll = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(4), 0, px(4), 0)
            setBackgroundColor(Theme.BAR)
        }
        ll.addView(iconBtn("home", "back", "Accueil — mes projets") { goHome() })
        ll.addView(TextView(this).apply {
            text = (if (isCharacter) "🧍 " else "") + editor.project.name
            setTextColor(Theme.TEXT_DIM); textSize = 12.5f
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(px(2), 0, px(6), 0)
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            isClickable = true
            setOnClickListener { showProjectSettings() }
        })
        ll.addView(iconBtn("undo", "undo", "Annuler") { if (!editor.undo()) toast("Rien à annuler") })
        ll.addView(iconBtn("redo", "redo", "Rétablir") { if (!editor.redo()) toast("Rien à rétablir") })
        ll.addView(iconBtn("dup", "copy", "Dupliquer l'image", onLong = { showFrameSheet(editor.frame) }) {
            if (editor.newDrawing(true)) toast("Image ${editor.frame + 1} : copie du dessin, à retoucher") else notEditable()
        })
        ll.addView(iconBtn("onion", "onion", "Pelure d'oignon (appui long : réglages)", onLong = { showOptions() }) {
            editor.onion = !editor.onion
            editor.notifyChanged()
            toast(if (editor.onion) "Pelure d'oignon activée" else "Pelure d'oignon désactivée")
        })
        ll.addView(iconBtn("menu", "more", "Menu") { showMenu() })
        return ll
    }

    private fun toolBar(vertical: Boolean): View {
        val ll = LinearLayout(this).apply {
            orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(px(2), px(2), px(2), px(2))
        }
        for (t in listOf(Tool.BRUSH, Tool.ERASER, Tool.SELECT, Tool.FILL, Tool.TEXT)) {
            ll.addView(iconBtn("tool:${t.name}", toolIcon(t), t.label, 39) { onToolButton(t) })
        }
        ll.addView(iconBtn("shapes", toolIcon(lastShape), "Formes", 39) {
            if (editor.tool in shapeTools) toggleOptions() else selectTool(lastShape)
        })
        ll.addView(iconBtn("extra", "wand", "Plus d'outils", 39) { showExtraTools() })
        ll.addView(View(this), if (vertical) LinearLayout.LayoutParams(1, px(8)) else LinearLayout.LayoutParams(px(4), 1))
        val size = object : View(this) {
            private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: android.graphics.Canvas) {
                val r = min(width, height) / 2f - px(3)
                p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = dp; p.color = 0x5514213D
                c.drawCircle(width / 2f, height / 2f, r, p)
                p.style = android.graphics.Paint.Style.FILL; p.color = Theme.ICON
                val k = (kotlin.math.sqrt(editor.brushSize / 120f)).coerceIn(0.08f, 1f)
                c.drawCircle(width / 2f, height / 2f, max(dp * 1.5f, r * k * 0.92f), p)
            }
        }.apply {
            contentDescription = "Taille et opacité"
            tooltipText = "Taille, opacité, lissage"
            isClickable = true
            setOnClickListener { toggleOptions() }
        }
        sizeDot = size
        ll.addView(size, LinearLayout.LayoutParams(px(34), px(34)).apply { setMargins(px(2), px(2), px(2), px(2)) })
        val col = View(this).apply {
            contentDescription = "Couleur"
            tooltipText = "Couleur active"
            isClickable = true
            setOnClickListener { showColorDialog() }
        }
        colorDot = col
        ll.addView(col, LinearLayout.LayoutParams(px(30), px(30)).apply { setMargins(px(4), px(4), px(4), px(4)) })
        return if (vertical) ScrollView(this).apply { addView(ll); isVerticalScrollBarEnabled = false; setBackgroundColor(Theme.BAR) }
        else HorizontalScrollView(this).apply {
            addView(ll, android.widget.FrameLayout.LayoutParams(WRAP, MATCH))
            isFillViewport = true
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Theme.BAR)
            ll.layoutParams = android.widget.FrameLayout.LayoutParams(MATCH, MATCH)
        }
    }

    /** Toucher l'outil actif ouvre ses réglages ; un autre outil le sélectionne. */
    private fun onToolButton(t: Tool) {
        if (editor.tool == t) toggleOptions() else selectTool(t)
    }

    private fun toggleOptions() {
        optionsVisible = !optionsVisible
        optionsPanel?.visibility = if (optionsVisible && !fullscreen) View.VISIBLE else View.GONE
    }

    private fun optionsPanelView(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(12), px(4), px(12), px(8))
            setBackgroundColor(Theme.SHEET)
            visibility = if (optionsVisible) View.VISIBLE else View.GONE
        }
        box.addView(slider("Taille", 1, 120, editor.brushSize.roundToInt(), MATCH) { editor.brushSize = it.toFloat(); sizeDot?.invalidate() })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(slider("Opacité %", 5, 100, (editor.opacity * 100).roundToInt(), 0) { editor.opacity = it / 100f },
            LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(slider("Lissage %", 0, 100, (editor.smoothing * 100).roundToInt(), 0) { editor.smoothing = it / 100f },
            LinearLayout.LayoutParams(0, WRAP, 1f))
        box.addView(row)
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(4), 0, 0) }
        chips.addView(chip("brush", "Style du pinceau") { dialogs.showBrushStyle() })
        chips.addView(chip("fill", "Remplissage") { dialogs.showFillOptions() })
        chips.addView(chip("close", "Fermer") { toggleOptions() })
        box.addView(HorizontalScrollView(this).apply { addView(chips); isHorizontalScrollBarEnabled = false })
        optionsPanel = box
        return box
    }

    /** Feuille de dessin + pastille flottante d'options de l'outil. */
    private fun canvasArea(cv: CanvasView): View {
        val frame = android.widget.FrameLayout(this)
        frame.addView(cv, android.widget.FrameLayout.LayoutParams(MATCH, MATCH))
        // Pastille de zoom : niveau courant ; toucher = 100 % (pixel pour pixel), 800 %, ajuster…
        val zoomChip = TextView(this).apply {
            textSize = 12f
            setTextColor(Theme.TEXT)
            background = Theme.pill(0xE6FFFFFF.toInt())
            elevation = 3 * dp
            setPadding(px(10), px(4), px(10), px(4))
            text = "100 %"
            contentDescription = "Niveau de zoom"
            setOnClickListener { showZoomMenu() }
        }
        frame.addView(zoomChip, android.widget.FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.START).apply {
            setMargins(px(10), px(10), 0, 0)
        })
        cv.onZoomChanged = { z -> zoomChip.text = zoomLabel(z) }
        val ll = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(6), px(4), px(6), px(4))
        }
        contextBar = ll
        val sc = HorizontalScrollView(this).apply {
            addView(ll)
            isHorizontalScrollBarEnabled = false
            background = Theme.pill(0xF7FFFFFF.toInt())
            elevation = 6 * dp
            visibility = View.GONE
        }
        contextScroll = sc
        frame.addView(sc, android.widget.FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            setMargins(px(10), 0, px(10), px(10))
        })
        val ref = ReferenceView(this).apply {
            image = refImage
            mode = refMode
            palette = editor.project.palette.toList()
            visibility = if (refVisible) View.VISIBLE else View.GONE
            host = object : ReferenceView.Host {
                override fun onReferencePick(color: Int) {
                    if ((editor.color or (0xFF shl 24)) != color) { setColor(color); toast("Couleur prise dans la référence") }
                }
                override fun onReferenceChooseImage() = pickReferenceImage()
                override fun onReferenceClose() = showReference(false)
                override fun onReferenceChanged() { refMode = mode; savePrefs() }
            }
        }
        referenceView = ref
        frame.addView(ref, android.widget.FrameLayout.LayoutParams(px(150), px(180), Gravity.TOP or Gravity.END).apply {
            setMargins(0, px(10), px(10), 0)
        })
        return frame
    }

    private fun transportBar(): View {
        val ll = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(4), 0, px(4), 0)
            setBackgroundColor(Theme.BAR)
        }
        ll.addView(iconBtn("sound", "music", "Son : voix, musique, bruitages", 38) { dialogs.showAudio { pickAudio() } })
        ll.addView(spacer())
        ll.addView(iconBtn("first", "first", "Première image", 38) { editor.setFrame(0) })
        ll.addView(iconBtn("prev", "prev", "Image précédente", 38) { editor.setFrame(editor.frame - 1) })
        ll.addView(iconBtn("play", "play", "Lecture / pause", 38) { togglePlay() })
        ll.addView(iconBtn("next", "next", "Image suivante", 38) { editor.setFrame(editor.frame + 1) })
        ll.addView(iconBtn("last", "last", "Dernière image", 38) { editor.setFrame(editor.project.frameCount - 1) })
        ll.addView(spacer())
        frameLabel = TextView(this).apply {
            setTextColor(Theme.TEXT_DIM); textSize = 11.5f; gravity = Gravity.CENTER
            minWidth = px(54)
            isClickable = true
            setOnClickListener { showFrameSheet(editor.frame) }
        }.also { ll.addView(it) }
        ll.addView(iconBtn("layers", "layers", "Calques et timeline", 38) { toggleTimeline() })
        ll.addView(iconBtn("full", "fullscreen", "Plein écran", 38) { fullscreen = !fullscreen; applyFullscreen() })
        return ll
    }

    private fun toggleTimeline() {
        timelineVisible = !timelineVisible
        timeline?.visibility = if (timelineVisible) View.VISIBLE else View.GONE
        refreshUi()
        if (timelineVisible) toast("Calques et timeline : appui long sur un calque pour ses propriétés")
    }

    private fun applyFullscreen() {
        uiBars.forEach { it.visibility = if (fullscreen) View.GONE else View.VISIBLE }
        optionsPanel?.visibility = if (optionsVisible && !fullscreen) View.VISIBLE else View.GONE
        contextKey = ""
        refreshContext()
        styleIcon("full", false, fullscreen)
    }

    /** Pastille d'option (texte, avec icône facultative). */
    private fun chip(icon: String?, label: String, selected: Boolean = false, hint: String? = null, onClick: () -> Unit) =
        TextView(this).apply {
            text = label
            setTextColor(if (selected) Theme.ON_ACCENT else Theme.TEXT)
            textSize = 12f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(10), px(7), px(12), px(7))
            background = if (selected) Theme.pill(Theme.ACCENT) else Theme.pill(0x00000000)
            if (icon != null) {
                setCompoundDrawablesWithIntrinsicBounds(Icons.IconDrawable(icon, if (selected) Theme.ON_ACCENT else Theme.ICON, px(18), 2f), null, null, null)
                compoundDrawablePadding = px(6)
            }
            contentDescription = label
            isClickable = true
            hint?.let { tooltipText = it }
            setOnClickListener { onClick() }
        }

    /** Options propres à l'outil actif (sélection, styles, remplissage, pivot…), dans la pastille flottante. */
    private fun refreshContext() {
        val key = "${editor.eraserWhole}|${editor.boneAdjust}|${editor.currentArt}|${editor.layer?.bones?.size}|${editor.pointEdit}|${editor.boneIK}|${editor.motionPath != null}|${editor.selection.size}|${editor.boneAnimate}|${editor.tool}|${editor.hasSelection()}|${editor.clipboard.size}|${editor.brushStyle}|${editor.fillType}|" +
            "${editor.fillGap}|${editor.pivotMode}|${editor.layer?.type}|${editor.color2}|$fullscreen|${editor.symmetry}|${editor.fillMode}|${editor.symAxisEdit}|${editor.pressureFx}|${editor.speedPressure}|${editor.invisibleLine}|${editor.symAngle}|${editor.envelope != null}|${editor.brushGrain}|${editor.layer?.deformer != null}"
        if (key == contextKey) return
        contextKey = key
        val bar = contextBar ?: return
        bar.removeAllViews()
        fun add(label: String, hint: String? = null, icon: String? = null, selected: Boolean = false, onClick: () -> Unit) =
            bar.addView(chip(icon, label, selected, hint, onClick))
        fun selM(block: (Matrix, RectF) -> Unit) {
            val b = editor.selectionBounds() ?: return
            editor.checkpoint()
            val m = Matrix()
            block(m, b)
            editor.transformSelection(m)
        }
        if (editor.tool in shapeTools) {
            for (t in shapeTools) add(t.label, t.hint, toolIcon(t), editor.tool == t) { selectTool(t) }
        }
        when (editor.tool) {
            Tool.SELECT -> {
                add("Tout") { editor.selectAll() }
                if (editor.hasSelection()) {
                    add("Copier", icon = "copy") { toast("${editor.copySelection()} élément(s) copié(s)") }
                    add("Couper") { editor.cutSelection() }
                    add("Dupliquer") { editor.duplicateSelection() }
                    add("Suppr.", icon = "trash") { editor.deleteSelection() }
                    add("↔ Miroir") { selM { m, b -> m.setScale(-1f, 1f, b.centerX(), b.centerY()) } }
                    add("↕ Miroir") { selM { m, b -> m.setScale(1f, -1f, b.centerX(), b.centerY()) } }
                    add("⟳ 90°") { selM { m, b -> m.setRotate(90f, b.centerX(), b.centerY()) } }
                    add("⤒ Devant") { editor.orderSelection(true) }
                    add("⤓ Derrière") { editor.orderSelection(false) }
                    add("Couleur du trait", icon = "brush") { editor.styleSelection(color = editor.color or (0xFF shl 24)) }
                    add("Remplir", icon = "fill") { editor.styleSelection(fill = editor.color or (0xFF shl 24)) }
                    add("Sans remplissage") { editor.styleSelection(removeFill = true) }
                    add("Épaisseur ${editor.brushSize.roundToInt()}") { editor.styleSelection(width = editor.brushSize) }
                    add("Style") { dialogs.showBrushStyle() }
                    add("Enveloppe", "Déformer la sélection avec une grille de 9 poignées", "grid", editor.envelope != null) {
                        if (editor.envelope != null) { editor.endEnvelope(); toast("Enveloppe terminée") }
                        else if (editor.beginEnvelope()) { editor.pointEdit = false; toast("Tirez les 9 poignées : coins, milieux des bords, centre") }
                    }
                    if (editor.envelope != null) add("Remettre à plat") { editor.resetEnvelope() }
                    if (editor.selection.size == 1) add("Points", "Modifier le tracé point par point", selected = editor.pointEdit) {
                        editor.pointEdit = !editor.pointEdit
                        editor.notifyChanged()
                    }
                    add("〰 Chemin", "Utiliser ce trait comme trajectoire pour un calque") {
                        if (editor.motionPathFromSelection()) toast("Chemin mémorisé : choisissez le calque à animer, outil Transformer › « Suivre le chemin »")
                        else toast("Choisissez un trait (pas un texte ni une zone peinte)")
                    }
                    add("Désélectionner", icon = "close") { editor.clearSelection(); editor.notifyChanged() }
                }
                if (editor.clipboard.isNotEmpty()) add("Coller (${editor.clipboard.size})") { if (!editor.paste()) notEditable() }
            }
            Tool.BRUSH, Tool.LINE, Tool.RECT, Tool.ELLIPSE, Tool.POLYLINE -> {
                if (editor.tool == Tool.BRUSH) {
                    add(editor.brushStyle.label, "Style du trait et pinceaux enregistrés", "brush") { dialogs.showBrushStyle() }
                    if (editor.brushStyle == com.pixelpro.anim.model.BrushStyle.SCATTER) add("Texture : ${com.pixelpro.anim.engine.Grains.label(editor.brushGrain)}", "Grain, empreintes par pas et dispersion", "sparkle") { dialogs.showScatterOptions() }
                    add("Pression : ${com.pixelpro.anim.model.PressureFx.NAMES[editor.pressureFx]}", "Ce que la pression du stylet fait varier", "pressure") {
                        editor.pressureFx = (editor.pressureFx + 1) % 3
                        savePrefs(); editor.notifyChanged()
                        toast("La pression fait varier : ${com.pixelpro.anim.model.PressureFx.NAMES[editor.pressureFx].lowercase()}")
                    }
                    add("Vitesse du doigt", "Sans stylet : un geste rapide donne un trait plus fin et plus léger", selected = editor.speedPressure) {
                        editor.speedPressure = !editor.speedPressure
                        savePrefs(); editor.notifyChanged()
                        toast(if (editor.speedPressure) "Au doigt, la vitesse remplace la pression : allez vite pour affiner le trait" else "Vitesse du doigt désactivée")
                    }
                }
                add("Trait invisible", "Ferme une zone de couleur sans apparaître dans le film (repère pointillé)", "eye", editor.invisibleLine) {
                    editor.invisibleLine = !editor.invisibleLine
                    editor.notifyChanged()
                    toast(if (editor.invisibleLine) "Traits invisibles : ils ferment les zones à peindre mais n'apparaissent pas au film" else "Traits visibles")
                }
                add("Couche : ${com.pixelpro.anim.model.Art.NAMES[editor.currentArt]}", "Trait / Couleur (sous les traits) / Dessus / Dessous", "layers") {
                    editor.currentArt = (editor.currentArt + 1) % 4
                    editor.notifyChanged()
                    toast("Nouveaux traits sur la couche « ${com.pixelpro.anim.model.Art.NAMES[editor.currentArt]} »")
                }
                add("Symétrie : ${com.pixelpro.anim.editor.SYMMETRY_NAMES[editor.symmetry]}", "Dessin en miroir : non → verticale → horizontale → double", "flip", editor.symmetry != 0) {
                    editor.symmetry = (editor.symmetry + 1) % 4
                    if (editor.symmetry == 0) editor.symAxisEdit = false
                    editor.notifyChanged()
                    toast(if (editor.symmetry == 0) "Symétrie désactivée" else "Symétrie ${com.pixelpro.anim.editor.SYMMETRY_NAMES[editor.symmetry]} : « Déplacer l'axe » pour le placer ailleurs")
                }
                if (editor.symmetry != 0) {
                    add(if (editor.symAxisEdit) "Verrouiller l'axe" else "Déplacer l'axe", "Glissez sur la feuille pour placer l'axe, puis verrouillez-le", "axis", editor.symAxisEdit) {
                        editor.symAxisEdit = !editor.symAxisEdit
                        editor.notifyChanged()
                        toast(if (editor.symAxisEdit) "Glissez sur la feuille pour placer l'axe (aimanté au centre)" else "Axe verrouillé : vous pouvez dessiner")
                    }
                    add("Centrer l'axe") { editor.setSymmetryAxis(0.5f, 0.5f) }
                    add("Inclinaison : ${editor.symAngle.roundToInt()}°", "Faire pivoter l'axe (ou glisser la poignée ronde en mode « Déplacer l'axe »)", "axis", editor.symAngle != 0f) { showSymAngle() }
                }
                if (editor.tool == Tool.POLYLINE) {
                    add("Terminer", icon = "check") { if (canvasView?.finishPolyline() != true) toast("Posez au moins deux points") }
                }
            }
            Tool.FILL -> {
                for (m in com.pixelpro.anim.editor.FillMode.values()) add(m.label, m.hint, selected = editor.fillMode == m) {
                    editor.fillMode = m; editor.notifyChanged(); toast(m.hint)
                }
                add(editor.fillType.label, icon = "fill") { dialogs.showFillOptions() }
                if (editor.fillType != com.pixelpro.anim.model.FillType.SOLID) add("Couleur 2") {
                    dialogs.pickColor("Couleur 2 du dégradé", editor.color2, true) { editor.color2 = it; refreshUi() }
                }
                add("Fermer les trous : ${editor.fillGap.roundToInt()} px") { dialogs.showFillOptions() }
            }
            Tool.BONE -> {
                add("Créer", "Tracez un os ; partez du bout d'un os pour l'enchaîner", selected = !editor.boneAnimate && !editor.boneAdjust) {
                    editor.boneAdjust = false; editor.boneAnimate = false; editor.notifyChanged()
                    toast("Créer : tracez un os ; partez du bout d'un os pour l'enchaîner")
                }
                add("Animer", "Faites pivoter un os, la clé est posée sur l'image courante", selected = editor.boneAnimate && !editor.boneAdjust) {
                    editor.boneAdjust = false; editor.boneAnimate = true; editor.notifyChanged()
                    toast("Animer : faites pivoter un os, la clé est posée sur l'image courante")
                }
                add("Ajuster", "Replacer les articulations sur le dessin", selected = editor.boneAdjust) {
                    editor.boneAdjust = true; editor.boneAnimate = false; editor.notifyChanged()
                    toast("Ajuster : glissez une articulation (rond) pour la replacer sur le dessin")
                }
                if (editor.boneAnimate) add("IK", "Cinématique inverse : tirer l'extrémité entraîne la chaîne", selected = editor.boneIK) {
                    editor.boneIK = !editor.boneIK
                    editor.notifyChanged()
                }
                if ((editor.layer?.bones?.size ?: 0) > 0) {
                    add("Contrôleurs") { dialogs.showControllers() }
                    add("Limites") { dialogs.showLimits() }
                }
                add("Clé d'os", icon = "key") { if (!editor.setBoneKey()) toast("Aucun os sur ce calque") }
                add("Suppr. clé") { if (!editor.deleteBoneKey()) toast("Pas de clé d'os sur cette image") }
                add("Tous les os", icon = "trash") { if (!editor.clearBones()) toast("Aucun os sur ce calque") }
            }
            Tool.ERASER -> {
                add("Gomme : précise", "Efface seulement ce qui est sous la gomme", selected = !editor.eraserWhole && !editor.eraserColor) {
                    editor.eraserWhole = false; editor.eraserColor = false; editor.notifyChanged()
                }
                add("Élément entier", "Supprime tout le trait touché", selected = editor.eraserWhole && !editor.eraserColor) {
                    editor.eraserWhole = true; editor.eraserColor = false; editor.notifyChanged()
                }
                add("Gomme couleur", "Touchez une couleur : tous ses pixels sont effacés", selected = editor.eraserColor) {
                    editor.eraserColor = true; editor.notifyChanged()
                    toast("Touchez la couleur à effacer (image importée ou dessin) — annulable")
                }
                if (editor.eraserColor) {
                    add("Toute l'image", "Efface cette couleur partout", selected = editor.colorEverywhere) {
                        editor.colorEverywhere = true; editor.notifyChanged()
                    }
                    add("Zone touchée", "Efface seulement la zone de cette couleur sous le doigt", selected = !editor.colorEverywhere) {
                        editor.colorEverywhere = false; editor.notifyChanged()
                    }
                    add("Tolérance : ${editor.colorTolerance}", "Plus haut = efface aussi les nuances proches") { dialogs.showColorTolerance() }
                    add("Effacer la couleur active", "Efface la couleur du pinceau dans tout le calque") { toast(editor.eraseActiveColor()) }
                }
            }
            Tool.STAMP -> add(if (editor.clipboard.isEmpty()) "Presse-papiers vide : copiez des traits (Lasso)" else "Touchez pour poser ${editor.clipboard.size} élément(s)") {}
            Tool.TEXT -> add("Touchez la feuille pour écrire · ${com.pixelpro.anim.model.Fonts.NAMES[editor.textFont]}") {}
            Tool.TRANSFORM -> {
                if (editor.layer?.type != LayerType.CAMERA) {
                    if (editor.project.layers.any { it.characterRoot || (it.parentId != null && it.rotMin != null) }) {
                        add("Poser", "Toucher un membre et glisser : il pivote autour de son articulation", selected = editor.poseMode) {
                            editor.poseMode = true; editor.pivotMode = false; editor.notifyChanged()
                            toast("Touchez un bras, une jambe ou la tête et glissez : la clé est posée sur cette image")
                        }
                        add("Animations…", "Animations toutes faites (saluer, marcher, sauter…)", "play") { dialogs.showRigAnimations() }
                    }
                    add("Déplacer", selected = !editor.pivotMode && !editor.poseMode) { editor.pivotMode = false; editor.poseMode = false; editor.notifyChanged() }
                    add("Pivot", "Placer l'articulation du calque", selected = editor.pivotMode) {
                        editor.poseMode = false
                        editor.pivotMode = true
                        editor.notifyChanged()
                        toast("Touchez la scène pour placer le pivot (articulation)")
                    }
                }
                add("Clé", "Poser une clé de transformation sur cette image", "key") {
                    if (editor.setTransformKey()) toast("Clé posée sur l'image ${editor.frame + 1}") else notEditable()
                }
                add("Éditer la clé…") { dialogs.showKeyEditor() }
                add("Suppr. clé") { if (!editor.deleteTransformKey()) toast("Pas de clé de transformation sur cette image (◆)") }
                if (editor.layer?.type == LayerType.VECTOR) {
                    val df = editor.layer?.deformer
                    if (df == null) {
                        add("Enveloppe animée", "Grille de 9 poignées pour déformer le calque dans le temps", "grid") {
                            if (editor.createDeformer(com.pixelpro.anim.model.Deformer.ENVELOPE)) toast("Tirez les poignées vertes : chaque geste pose une clé sur l'image") else notEditable()
                        }
                        add("Courbe animée", "Plier le calque le long d'une courbe (sourcil, bras, queue)", "axis") {
                            if (editor.createDeformer(com.pixelpro.anim.model.Deformer.CURVE)) toast("Tirez les 4 poignées vertes de la courbe : chaque geste pose une clé") else notEditable()
                        }
                    } else {
                        add("Déformeur : repos ici", "Clé de repos sur cette image") { editor.restDeformerKey() }
                        add("Suppr. clé du déformeur") { if (!editor.deleteDeformerKey()) toast("Pas de clé de déformation sur cette image (poignées pleines = clé)") }
                        add("Retirer le déformeur", icon = "trash") { editor.removeDeformer(); toast("Déformeur retiré") }
                    }
                }
                if (editor.motionPath != null) add("〰 Suivre le chemin…") { dialogs.showFollowPath() }
                add("Caméra", icon = "camera") { cameraAction() }
            }
            Tool.PICKER -> add("Touchez un trait pour prélever sa couleur", icon = "picker") {}
            Tool.CUTTER -> add("Touchez ou balayez un bout qui dépasse : coupé au croisement", icon = "cut") {}
        }
        contextScroll?.visibility = if (bar.childCount > 0 && !fullscreen) View.VISIBLE else View.GONE
    }

    private fun showReference(on: Boolean) {
        refVisible = on
        referenceView?.let {
            it.palette = editor.project.palette.toList()
            it.visibility = if (on) View.VISIBLE else View.GONE
        }
        savePrefs()
        if (on && refImage == null && refMode == 0) toast("Vue de référence : touchez l'icône image pour choisir un modèle, puis touchez-le pour prendre ses couleurs")
    }

    private fun pickReferenceImage() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent.createChooser(i, "Choisir un modèle de référence"), REQ_REFERENCE)
        } catch (e: ActivityNotFoundException) {
            toast("Aucune application de galerie disponible")
        }
    }

    private fun cameraAction() {
        if (editor.ensureCamera()) toast("Caméra ajoutée : outil Transformer pour cadrer, Clé pour animer, profondeur des calques pour la parallaxe")
        else toast("Calque caméra sélectionné")
        if (editor.tool != Tool.TRANSFORM) selectTool(Tool.TRANSFORM)
    }

    /** Outils moins fréquents : transformer, os, pipette, tampon. */
    private fun showExtraTools() {
        val s = Sheet(this, "Plus d'outils")
        for (t in extraTools) s.item(toolIcon(t), t.label, t.hint) { selectTool(t) }
        s.item("reference", if (refVisible) "Masquer la vue de référence" else "Vue de référence", "Modèle toujours visible ; touchez-le pour prendre une couleur") { showReference(!refVisible) }
        s.show()
    }

    private fun rounded(color: Int, radius: Float = 8f) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius * dp
    }

    private fun margins(m: Int = 2, w: Int = WRAP, h: Int = WRAP) =
        LinearLayout.LayoutParams(w, h).apply { setMargins(px(m), px(m), px(m), px(m)) }

    private fun slider(label: String, min: Int, max: Int, value: Int, width: Int, onChange: (Int) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(6), px(2), px(6), px(2))
        }
        val tv = TextView(this).apply { setTextColor(TEXT_DIM); textSize = 10.5f; text = "$label : $value" }
        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            progressTintList = android.content.res.ColorStateList.valueOf(Theme.ACCENT)
            thumbTintList = android.content.res.ColorStateList.valueOf(Theme.ACCENT)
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

    override fun refreshUi() {
        val t = editor.tool
        for (pt in listOf(Tool.BRUSH, Tool.ERASER, Tool.SELECT, Tool.FILL, Tool.TEXT)) styleIcon("tool:${pt.name}", pt == t)
        if (t in shapeTools) lastShape = t
        styleIcon("shapes", t in shapeTools, icon = toolIcon(lastShape))
        styleIcon("extra", t in extraTools, icon = if (t in extraTools) toolIcon(t) else "wand")
        styleIcon("onion", false, editor.onion)
        styleIcon("layers", false, timelineVisible)
        styleIcon("full", false, fullscreen)
        styleIcon("play", false, editor.playing, if (editor.playing) "pause" else "play")
        styleIcon("sound", false, editor.project.audioTracks.isNotEmpty())
        val p = editor.project
        frameLabel?.text = String.format(Locale.FRANCE, "%d / %d", editor.frame + 1, p.frameCount)
        colorDot?.background = Theme.circle(editor.color or (0xFF shl 24), px(2), Theme.ACCENT_SOFT)
        sizeDot?.invalidate()
        refreshContext()
    }

    private fun selectTool(t: Tool) {
        if (editor.tool == Tool.POLYLINE && t != Tool.POLYLINE) canvasView?.finishPolyline()
        if (t != Tool.TRANSFORM) editor.pivotMode = false
        editor.tool = t
        editor.notifyChanged()
        toast(t.label + " — " + t.hint)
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
                l.locked -> "Calque verrouillé 🔒 (bouton Calques › appui long sur son nom)"
                l.type == LayerType.IMAGE -> "Action impossible sur un calque image"
                else -> "Action impossible"
            }
        )
    }

    // ------------------------------------------------------------------ Bande d'images

    override fun onAddFrame() {
        if (editor.appendFrame()) toast("Image ${editor.frame + 1} ajoutée") else notEditable()
    }

    override fun onFrameLongPress(frame: Int) = showFrameSheet(frame)

    /** Actions sur une image (appui long sur une miniature, ou sur le numéro d'image). */
    private fun showFrameSheet(frame: Int) {
        editor.setFrame(frame)
        val l = editor.layer
        val starts = l?.drawings?.containsKey(frame) == true
        Sheet(this, "Image ${frame + 1}", "Calque « ${l?.name ?: "—"} »" + if (starts) " · un dessin commence ici" else " · maintien du dessin précédent")
            .item("copy", "Dupliquer", "Copie du dessin sur l'image suivante, pour le retoucher") { if (!editor.newDrawing(true)) notEditable() }
            .item("plus", "Nouvelle image vide", "Dessin vierge sur l'image suivante") { if (!editor.newDrawing(false)) notEditable() }
            .item("trash", "Supprimer le dessin", "Le dessin qui commence sur cette image") {
                if (!editor.deleteDrawingKey()) toast("Aucun dessin ne commence sur cette image")
            }
            .item("timer", "Allonger (+1 image)", "Le dessin reste affiché une image de plus") { if (!editor.extendExposure()) notEditable() }
            .item("timer", "Raccourcir (−1 image)") { if (!editor.reduceExposure()) notEditable() }
            .item("flip", "Feuilleter", "Précédent → actuel → suivant" + if (editor.onionMarks != 0) " (dessins marqués)" else "") { flip() }
            .section("Marquer le dessin" + (l?.drawingAt(frame)?.mark?.takeIf { it != 0 }?.let { " (actuel : ${com.pixelpro.anim.model.Marks.NAMES[it]})" } ?: ""))
            .item("key", "Clé", "Dessin principal de l'action") { if (!editor.setMark(1)) notEditable() }
            .item("key", "Extrême (breakdown)", "Dessin de passage entre deux clés") { if (!editor.setMark(2)) notEditable() }
            .item("key", "Intervalle", "Dessin intermédiaire") { if (!editor.setMark(3)) notEditable() }
            .item("close", "Sans marqueur") { if (!editor.setMark(0)) notEditable() }
            .section("Animation")
            .item("key", "Poser une clé de transformation", "Appui long dans l'outil Transformer : valeurs précises") {
                if (editor.setTransformKey()) toast("Clé posée sur l'image ${frame + 1}") else notEditable()
            }
            .item("key", "Supprimer la clé de transformation") { if (!editor.deleteTransformKey()) toast("Pas de clé de transformation sur cette image") }
            .item("swap", "Substituer le dessin", "Exposer un autre dessin du calque") { dialogs.showSubstitution() }
            .item("mouth", "Lip-sync", "Bouches A à X, manuel ou automatique") { dialogs.showLipSync() }
            .item("timer", "Séquence…", "Répéter, inverser, accélérer, décaler, intervalles") { dialogs.showSequenceOps() }
            .item("flag", "Repère sur cette image") { dialogs.showMarker() }
            .item("plus", "Ajouter une seconde", "${editor.project.fps} images de plus à la fin") {
                editor.addFrames(editor.project.fps)
                toast("Durée : ${editor.project.frameCount} images")
            }
            .show()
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
        fun ok(f: Int) = com.pixelpro.anim.model.Marks.accepts(editor.onionMarks, l.drawings[f]?.mark ?: 0)
        var prev = key?.let { l.drawings.lowerKey(it) }
        while (prev != null && !ok(prev)) prev = l.drawings.lowerKey(prev)
        var next = l.drawings.higherKey(cur)
        while (next != null && !ok(next)) next = l.drawings.higherKey(next)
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

    override fun play() { if (!editor.playing) startPlayback() }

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
        val p = editor.project
        Sheet(this, (if (isCharacter) "🧍 " else "") + p.name, "${p.width} × ${p.height} · ${p.fps} images/s · ${p.frameCount} images")
            .item("gear", "Paramètres du projet", "Format, cadence, durée, fond") { showProjectSettings() }
            .toggle("onion", "Pelure d'oignon", editor.onion, "Régler" to { showOptions() }) { editor.onion = it; editor.notifyChanged() }
            .toggle("grid", "Grille", editor.showGrid, "Plus" to { dialogs.showViewOptions { canvasView?.resetView() } }) {
                editor.showGrid = it; editor.notifyChanged()
            }
            .toggle("brush", "Stylet uniquement (anti-paume)", editor.stylusOnly) { editor.stylusOnly = it; savePrefs() }
            .section("Calques et personnages")
            .item("user", "Personnage animable depuis une image", "Rig automatique : membres articulés, yeux, bouche — prêt à animer") { pickImage(REQ_RIG) }
            .item("play", "Animations toutes faites…", "Saluer, marcher, sauter, cligner, parler, danser") { dialogs.showRigAnimations() }
            .item("layers", if (timelineVisible) "Masquer les calques et la timeline" else "Afficher les calques et la timeline", "Feuille d'exposition, clés, sons") { toggleTimeline() }
            .item("plus", "Nouveau calque de dessin") { editor.addLayer(); toast("Calque ajouté au-dessus du calque actif") }
            .item("user", "Insérer un personnage…", "Depuis « Mes personnages »") { showInsertCharacter() }
            .item("swap", "Mettre à jour les personnages du projet") { updateCharacters() }
            .item("book", "Bibliothèque : éléments et poses…") { dialogs.showLibrary() }
            .item("blend", if (editor.project.poseSliders.isEmpty()) "Mélanger des poses…" else "Curseurs de poses (${editor.project.poseSliders.size})…",
                "Tête de face ↔ trois-quarts ↔ profil, avec un curseur") { dialogs.showPoseBlend() }
            .section("Importer")
            .item("wand", "Calquer une image (automatique)", "L'application redessine l'image en vectoriel : couleurs et contours") { pickImage(REQ_TRACE) }
            .item("image", "Ajouter une image", "Référence, décor, rotoscopie") { pickImage() }
            .item("sound", "Son : voix, musique, bruitages…") { dialogs.showAudio { pickAudio() } }
            .section("Mise en scène")
            .item("camera", "Caméra", "Cadrage, zoom, travelling, tremblement, parallaxe") { cameraAction() }
            .item("sparkle", "Particules", "Pluie, neige, étincelles, fumée, feu…") { dialogs.choosePreset() }
            .item("mouth", "Lip-sync") { dialogs.showLipSync() }
            .item("timer", "Séquence…", "Répéter, inverser, vitesse, intervalles") { dialogs.showSequenceOps() }
            .item("grade", "Étalonnage du film…", "Courbes de couleur : nuit, coucher de soleil, contraste") { dialogs.showGrade() }
            .section("Affichage")
            .item("grid", "Grille, perspective, miroir, table lumineuse…") { dialogs.showViewOptions { canvasView?.resetView() } }
            .toggle("reference", "Vue de référence", refVisible) { showReference(it) }
            .apply { if (!editor.project.grade.isNeutral) toggle("grade", "Étalonnage visible dans l'éditeur", editor.gradePreview) { editor.gradePreview = it; savePrefs(); editor.notifyChanged() } }
            .item("palette", "Palette partagée entre projets…") { dialogs.showSharedPalette() }
            .section("Projet")
            .item("save", "Enregistrer") { saveCurrent(silent = false) }
            .item("save", "Enregistrer sous…") { showSaveAs() }
            .item("home", "Accueil — mes projets") { goHome() }
            .section("Aide")
            .item("help", "Aide et gestes") { showHelp() }
            .item("keyboard", "Raccourcis clavier") { showShortcuts() }
            .item("info", "À propos") { showAbout() }
            .primary("Exporter le film") { showExportSheet() }
            .show()
    }

    private fun showExportSheet() {
        Sheet(this, "Exporter", "Les fichiers sont enregistrés dans la galerie ou dans Téléchargements")
            .item("grade", if (editor.project.grade.isNeutral) "Étalonnage avant export…" else "Étalonnage : actif (modifier…)", "Courbes de couleur appliquées à tout le film") { dialogs.showGrade() }
            .item("pencil", "Noms des fichiers…", "Modèle : " + exportTemplate() + " → " + FileNames.format(exportTemplate(), editor.project, exportCount(editor.project.name) + 1)) { showFileNames() }
            .item("film", "Vidéo MP4 (avec le son)", "Réseaux sociaux, YouTube, WhatsApp") { showExportVideo() }
            .item("film", "GIF animé") { showExportGif() }
            .item("image", "Image courante (PNG)") { exportCurrentFrame() }
            .item("image", "Séquence PNG", "Fond transparent possible") { showExportPng() }
            .item("image", "Séquence JPEG") { exportPngSequence(transparent = false, jpeg = true) }
            .item("grid", "Planche de sprites (jeux)") { exportSpriteSheet() }
            .item("export", "Image courante en SVG (vectoriel)") { exportSvg() }
            .item("book", "Storyboard PDF") { showExportPdf() }
            .item("sound", "Son mixé en WAV") { exportWav() }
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
        box.addView(label("Pelure et feuilletage : quels dessins ?"))
        val marks = android.widget.RadioGroup(this)
        listOf("Tous les dessins", "Seulement les clés", "Clés et extrêmes").forEachIndexed { i, t ->
            marks.addView(android.widget.RadioButton(this).apply { id = 9100 + i; text = t })
        }
        marks.check(9100 + editor.onionMarks)
        box.addView(marks)
        val outline = CheckBox(this).apply { text = "Pelure en contour (traits seuls, plus lisible)"; isChecked = editor.onionOutline }
        box.addView(outline)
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
                editor.onionMarks = (marks.checkedRadioButtonId - 9100).coerceIn(0, 2)
                editor.onionOutline = outline.isChecked
                editor.stylusOnly = stylus.isChecked
                savePrefs()
                editor.notifyChanged()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    /** Couleur : roue chromatique, code hexadécimal (charte graphique) et palette du projet. */
    private fun showColorDialog() {
        val sheet = Sheet(this, "Couleur")
        val preview = View(this)
        val hex = EditText(this).apply {
            setSingleLine(); hint = "#RRGGBB"; setTextColor(Theme.TEXT); setHintTextColor(Theme.TEXT_DIM); textSize = 14f
            background = Theme.round(Theme.CHIP, 8 * dp); setPadding(px(10), px(6), px(10), px(6))
        }
        var updating = false
        lateinit var wheel: ColorWheelView
        fun show(c: Int) {
            preview.background = Theme.round(c, 10 * dp)
            updating = true
            hex.setText(String.format("#%06X", c and 0xFFFFFF))
            updating = false
        }
        wheel = ColorWheelView(this, editor.color) { show(it) }
        sheet.view(wheel, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(px(16), px(4), px(16), px(8)) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(20), 0, px(20), 0) }
        row.addView(View(this).apply { background = Theme.round(editor.color, 10 * dp); tooltipText = "Couleur actuelle" }, LinearLayout.LayoutParams(px(36), px(36)))
        row.addView(preview, LinearLayout.LayoutParams(px(36), px(36)).apply { setMargins(px(6), 0, px(12), 0) })
        row.addView(hex, LinearLayout.LayoutParams(0, WRAP, 1f))
        sheet.view(row)
        hex.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (updating) return
                val t = s?.toString()?.trim() ?: return
                if (Regex("#?[0-9a-fA-F]{6}").matches(t)) {
                    val c = Color.parseColor(if (t.startsWith("#")) t else "#$t")
                    wheel.set(c)
                    preview.background = Theme.round(c, 10 * dp)
                }
            }
        })
        show(editor.color)
        sheet.section("Palette du projet (appui long : options)")
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16), 0, px(16), px(4)) }
        val perRow = 8
        val colors = editor.project.palette.toList()
        var line: LinearLayout? = null
        for ((i, c) in (colors + listOf(0)).withIndex()) {
            if (i % perRow == 0) { line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; grid.addView(line) }
            val v = if (i == colors.size) TextView(this).apply {
                text = "+"; textSize = 18f; setTextColor(Theme.TEXT); gravity = Gravity.CENTER
                background = Theme.circle(Theme.CHIP)
                contentDescription = "Ajouter à la palette"
                setOnClickListener {
                    val n = wheel.color
                    if (!editor.project.palette.contains(n)) editor.project.palette.add(n)
                    setColor(n)
                    sheet.dialog.dismiss()
                    toast("Couleur ajoutée à la palette")
                }
            } else View(this).apply {
                background = Theme.circle(c, if (c == editor.color) px(3) else px(1), if (c == editor.color) Theme.ACCENT else 0x3314213D)
                contentDescription = String.format("Couleur #%06X", c and 0xFFFFFF)
                setOnClickListener { setColor(c); sheet.dialog.dismiss() }
                setOnLongClickListener { sheet.dialog.dismiss(); paletteOptions(c); true }
            }
            line?.addView(v, LinearLayout.LayoutParams(0, px(34), 1f).apply { setMargins(px(4), px(4), px(4), px(4)) })
        }
        // Cases vides pour garder des pastilles rondes sur la dernière ligne
        val rest = (perRow - (colors.size + 1) % perRow) % perRow
        repeat(rest) { line?.addView(View(this), LinearLayout.LayoutParams(0, px(34), 1f).apply { setMargins(px(4), px(4), px(4), px(4)) }) }
        sheet.view(grid)
        sheet.primary("Choisir cette couleur") { setColor(wheel.color) }
        sheet.show()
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

    private fun showLayerDialog(i: Int) {
        val l = editor.project.layers.getOrNull(i) ?: return
        val actions = ArrayList<Pair<String, () -> Unit>>()
        actions += "⚙️  Propriétés : parent, profondeur, fusion, masque, effets…" to { dialogs.showLayerProperties(i) }
        if (l.type == LayerType.PARTICLES) actions += "✨  Réglages des particules…" to { dialogs.showParticles(i) }
        if (l.type == LayerType.IMAGE && l.image != null) actions += "🪄  Calque automatique (vectoriser l'image)…" to { l.image?.let { dialogs.autoTrace(it, null, l) } }
        if (l.type == LayerType.IMAGE && l.image != null) actions += "🧍  Personnage animable (rig automatique)…" to { l.image?.let { dialogs.autoRig(it, null, l) } }
        if (editor.characterRootOf(l) != null) actions += "🎬  Animations toutes faites…" to { dialogs.showRigAnimations(editor.characterRootOf(l)) }
        actions += "✏️  Renommer" to { showRenameLayer(i) }
        actions += "🌓  Opacité (${(l.opacity * 100).roundToInt()} %)" to { showLayerOpacity(i) }
        if (l.type != LayerType.CAMERA) actions += (if (l.guide) "📄  Papier calque : non exporté ✓ (rendre exportable)" else "📄  Papier calque (visible ici, jamais exporté)") to {
            editor.setGuide(l, !l.guide)
            toast(if (l.guide) "« ${l.name} » ne sera pas exporté" else "« ${l.name} » sera exporté")
        }
        if (l.type != LayerType.CAMERA) actions += "⧉  Dupliquer le calque" to { editor.duplicateLayer(i) }
        if (l.type == LayerType.VECTOR) {
            if (l.cloneSource == null) actions += "🔗  Cloner (dessins partagés : mains gauche/droite)" to {
                if (editor.cloneLayer(i)) toast("Clone créé : un dessin ajouté ou modifié vaut pour les deux calques ; placez-le avec l'outil Transformer")
            } else actions += "🔗  Détacher le clone (source : ${l.cloneSource?.name})" to { if (editor.detachClone(l)) toast("Le calque a maintenant sa propre copie des dessins") }
            actions += "🔄  Synchroniser avec un calque…" + (editor.project.layerById(l.syncWith)?.let { " (${it.name})" } ?: "") to { showSyncLayer(l) }
            actions += "🩹  Raccord automatique…" + (editor.project.layerById(l.patchOnto)?.let { " (sur ${it.name})" } ?: "") to { showPatch(l) }
        }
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

    private fun otherDrawingLayers(l: com.pixelpro.anim.model.Layer) =
        editor.project.layers.filter { it !== l && it.type == LayerType.VECTOR }

    /** Synchronisation (mâchoire ↔ bouche) : même dessin par nom, image par image. */
    private fun showSyncLayer(l: com.pixelpro.anim.model.Layer) {
        val others = otherDrawingLayers(l)
        val names = listOf("Aucun (désynchroniser)") + others.map { it.name }
        val cur = others.indexOfFirst { it.id == l.syncWith } + 1
        AlertDialog.Builder(this).setTitle("Synchroniser « ${l.name} » avec…")
            .setSingleChoiceItems(names.toTypedArray(), cur) { d, w ->
                d.dismiss()
                val m = others.getOrNull(w - 1)
                val n = editor.syncLayer(l, m)
                toast(if (m == null) "Calque désynchronisé" else "Synchronisé sur « ${m.name} »" + (if (n > 0) " : $n dessins créés (même nom), retouchez-les image par image" else ""))
            }
            .setNegativeButton("Annuler", null).show()
    }

    /** Raccord automatique : couleur de ce calque par-dessus un autre (articulation), ou trait isolé. */
    private fun showPatch(l: com.pixelpro.anim.model.Layer) {
        val others = otherDrawingLayers(l)
        val (scroll, box) = dialogBox()
        box.addView(TextView(this).apply {
            setTextColor(TEXT_DIM); textSize = 12.5f
            text = "Couleur : les aplats de « ${l.name} » sont redessinés juste au-dessus du calque choisi et masquent son trait à la jointure (articulations rondes).\n" +
                "Trait seul : seul le trait de « ${l.name} » repasse au-dessus (ex. contour des yeux par-dessus les pupilles)."
        })
        val kind = android.widget.RadioGroup(this).apply {
            addView(android.widget.RadioButton(this@MainActivity).apply { id = 9301; text = "Couleur (raccord d'articulation)" })
            addView(android.widget.RadioButton(this@MainActivity).apply { id = 9302; text = "Trait seul (trait isolé)" })
            check(if (l.patchLine) 9302 else 9301)
        }
        box.addView(kind)
        box.addView(label("Par-dessus le calque"))
        val group = android.widget.RadioGroup(this)
        group.addView(android.widget.RadioButton(this).apply { id = 9400; text = "Aucun (pas de raccord)" })
        others.forEachIndexed { k, o -> group.addView(android.widget.RadioButton(this).apply { id = 9401 + k; text = o.name }) }
        group.check(9401 + others.indexOfFirst { it.id == l.patchOnto }.let { if (it < 0) -1 else it })
        box.addView(group)
        AlertDialog.Builder(this).setTitle("Raccord automatique").setView(scroll)
            .setPositiveButton("OK") { _, _ ->
                val t = others.getOrNull(group.checkedRadioButtonId - 9401)
                editor.setPatch(l, t, kind.checkedRadioButtonId == 9302)
                toast(if (t == null) "Raccord retiré" else "Raccord posé sur « ${t.name} »")
            }
            .setNegativeButton("Annuler", null).show()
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
            L'ÉCRAN
            • En haut : retour, annuler / rétablir, dupliquer l'image, pelure d'oignon, menu ⋮
            • Outils : pinceau, gomme, lasso, remplir, texte, formes, « plus » (transformer, os, pipette, tampon) ; à droite la taille du trait et la couleur
            • Touchez l'outil actif (ou le rond de taille) pour ses réglages : taille, opacité, lissage, style
            • La pastille flottante au bas de la feuille propose les options de l'outil
            • En bas : son, lecture, numéro d'image, calques, plein écran, puis la bande d'images

            GESTES
            • 1 doigt / stylet : outil actif · 2 doigts : zoom, déplacement et rotation de la vue
            • Bande d'images : toucher = aller à l'image · glisser = défiler · appui long = actions (dupliquer, vider, allonger, clés, lip-sync…) · « + » = nouvelle image

            ANIMER IMAGE PAR IMAGE
            1. Dessinez sur l'image 1   2. Touchez « + » (ou Dupliquer l'image)   3. Redessinez en vous aidant de la pelure d'oignon (rouge = avant, vert = après)   4. ▶ Lecture

            ANIMER EN CUT-OUT (PRO)
            • Bouton Calques : feuille d'exposition, un calque par membre, appui long = propriétés (parent, pivot, profondeur, fusion, masque, effets)
            • Outil Transformer : déplacer / pivoter, Clé, Éditer la clé (interpolation, courbes) ; outil Os : squelette, IK, contrôleurs, limites
            • 🧍 Personnages : créez-les et riggez-les depuis l'accueil, puis Menu ⋮ › Insérer un personnage

            EXPORT
            Menu ⋮ › Exporter le film : MP4 avec le son, GIF, PNG / JPEG, sprites, SVG, storyboard PDF, WAV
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

    private fun pickImage(req: Int = REQ_IMAGE) {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent.createChooser(i, when (req) { REQ_TRACE -> "Choisir l'image à calquer"; REQ_RIG -> "Choisir l'image du personnage"; else -> "Choisir une image" }), req)
        } catch (e: ActivityNotFoundException) {
            toast("Aucune application de galerie disponible")
        }
    }

    private fun pickGrain() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent.createChooser(i, "Choisir une image de grain"), REQ_GRAIN)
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
        if (requestCode == REQ_GRAIN && resultCode == RESULT_OK && uri != null) {
            Thread {
                val m = runCatching { com.pixelpro.anim.engine.Grains.normalize(decodeSampled(uri, 512)) }.getOrNull()
                runOnUiThread {
                    if (m == null) { toast("Image illisible"); return@runOnUiThread }
                    editor.addGrain(m)
                    refreshUi()
                    toast("Grain importé et choisi pour le pinceau texturé")
                    dialogs.showScatterOptions()
                }
            }.start()
            return
        }
        if (requestCode == REQ_REFERENCE && resultCode == RESULT_OK && uri != null) {
            Thread {
                val bmp = runCatching { decodeSampled(uri, 1024) }.getOrNull()
                if (bmp != null) runCatching { refFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                runOnUiThread {
                    if (bmp == null) { toast("Image illisible"); return@runOnUiThread }
                    refImage = bmp
                    refMode = 0
                    referenceView?.let { it.image = bmp; it.mode = 0 }
                    showReference(true)
                    toast("Modèle en place : touchez-le pour prendre une couleur")
                }
            }.start()
            return
        }
        if (requestCode == REQ_TRACE && resultCode == RESULT_OK && uri != null) {
            toast("Lecture de l'image…")
            Thread {
                try {
                    val bmp = decodeSampled(uri, 2048)
                    val enc = ProjectIO.encodeBitmap(bmp)
                    runOnUiThread { dialogs.autoTrace(bmp, enc, null) { startTracing(bmp, enc) } }
                } catch (e: Exception) {
                    runOnUiThread { alert("Import impossible", e.message ?: e.toString()) }
                }
            }.start()
            return
        }
        if (requestCode == REQ_RIG && resultCode == RESULT_OK && uri != null) {
            toast("Lecture de l'image…")
            Thread {
                try {
                    val bmp = decodeSampled(uri, 2048)
                    val enc = ProjectIO.encodeBitmap(bmp)
                    runOnUiThread { dialogs.autoRig(bmp, enc) }
                } catch (e: Exception) {
                    runOnUiThread { alert("Import impossible", e.message ?: e.toString()) }
                }
            }.start()
            return
        }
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

    private fun zoomLabel(z: Float): String {
        val pc = z * 100f
        return if (pc < 10f) String.format(java.util.Locale.FRANCE, "%.1f %%", pc) else "${pc.roundToInt()} %"
    }

    /** Niveaux de zoom exacts : de l'écran entier jusqu'au pixel (6 400 %). */
    private fun showZoomMenu() {
        val cv = canvasView ?: return
        val levels = listOf(1f, 2f, 4f, 8f, 16f, 32f, 64f)
        val items = listOf("Ajuster à l'écran") + levels.map { z ->
            when (z) {
                1f -> "100 % : 1 pixel de l'image = 1 pixel de l'écran"
                8f -> "800 % : grille des pixels"
                64f -> "6 400 % (maximum)"
                else -> zoomLabel(z)
            }
        }
        AlertDialog.Builder(this).setTitle("Zoom (actuel : ${zoomLabel(cv.zoomLevel())})")
            .setItems(items.toTypedArray()) { _, w -> if (w == 0) cv.resetView() else cv.zoomTo(levels[w - 1]) }
            .setNegativeButton("Fermer", null).show()
    }

    /** Papier calque : modèle estompé et verrouillé en dessous, calque d'encrage au-dessus, réglage immédiat de l'opacité. */
    private fun startTracing(bmp: Bitmap, enc: String) {
        val ink = editor.addTracingImage(bmp, enc)
        val img = editor.project.layers.first()
        refreshUi()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(8), px(20), 0) }
        box.addView(TextView(this).apply {
            text = "Le modèle est posé sous le calque « ${ink.name} », verrouillé et estompé. Dessinez par-dessus avec le pinceau.\n\n" +
                "Il reste visible pendant le travail mais n'apparaît pas dans les exports (vidéo, GIF, images, SVG)."
            setTextColor(Theme.TEXT)
        })
        box.addView(slider("Visibilité du modèle %", 5, 100, (img.opacity * 100).roundToInt(), MATCH) {
            img.opacity = it / 100f; editor.notifyChanged()
        })
        AlertDialog.Builder(this).setTitle("Papier calque prêt")
            .setView(box)
            .setPositiveButton("Dessiner", null)
            .setNeutralButton("Crayon pixel") { _, _ ->
                editor.brushStyle = com.pixelpro.anim.model.BrushStyle.PIXEL
                if (editor.brushSize > 4f) editor.brushSize = 1f
                editor.notifyChanged(); refreshUi()
                toast("Crayon pixel : zoomez à deux doigts pour travailler au pixel près")
            }
            .show()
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

    private fun exportTemplate(): String = prefs.getString("exportTemplate", FileNames.DEFAULT) ?: FileNames.DEFAULT
    private fun exportCount(name: String) = prefs.getInt("exportNum:$name", 0)

    /** Nom d'un export (sans extension) selon le modèle choisi ; {num} avance à chaque export du projet. */
    private fun stamp(name: String): String {
        val n = exportCount(name) + 1
        prefs.edit().putInt("exportNum:$name", n).apply()
        val p = editor.project
        val probe = if (p.name == name) p else Project(name, p.width, p.height, p.fps, p.frameCount)
        return FileNames.format(exportTemplate(), probe, n)
    }

    private fun showFileNames() {
        val (scroll, box) = dialogBox()
        val input = EditText(this).apply { setText(exportTemplate()); setSingleLine(); setTextColor(TEXT) }
        val preview = TextView(this).apply { setTextColor(ACCENT); textSize = 13f; setPadding(0, px(6), 0, px(6)) }
        fun upd() { preview.text = "Exemple : " + FileNames.format(input.text.toString(), editor.project, exportCount(editor.project.name) + 1) + ".mp4" }
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) = upd()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        box.addView(label("Modèles"))
        for ((lab, t) in FileNames.PRESETS) box.addView(android.widget.Button(this).apply { text = lab; isAllCaps = false; setOnClickListener { input.setText(t); input.setSelection(t.length) } })
        box.addView(label("Modèle personnalisé"))
        box.addView(input)
        box.addView(preview)
        box.addView(label("Balises (toucher pour insérer)"))
        for ((tag, what) in FileNames.TAGS) box.addView(TextView(this).apply {
            text = "$tag  —  $what"; setTextColor(TEXT); textSize = 13f; setPadding(0, px(6), 0, px(6))
            setOnClickListener { val i = input.selectionStart.coerceAtLeast(0); input.text.insert(i, tag) }
        })
        upd()
        AlertDialog.Builder(this).setTitle("Noms des fichiers exportés").setView(scroll)
            .setPositiveButton("Enregistrer") { _, _ ->
                prefs.edit().putString("exportTemplate", input.text.toString().ifBlank { FileNames.DEFAULT }).apply()
                toast("Prochain export : " + FileNames.format(exportTemplate(), editor.project, exportCount(editor.project.name) + 1))
            }
            .setNeutralButton("Remettre à zéro le n°") { _, _ -> prefs.edit().remove("exportNum:${editor.project.name}").apply(); toast("Numérotation de ce projet remise à 001") }
            .setNegativeButton("Annuler", null).show()
    }

    private fun showSymAngle() {
        val (scroll, box) = dialogBox()
        val tv = TextView(this).apply { setTextColor(TEXT); textSize = 14f }
        val sb = SeekBar(this).apply { max = 180; progress = (editor.symAngle + 90f).roundToInt() }
        fun upd() { tv.text = "Inclinaison de l'axe : ${editor.symAngle.roundToInt()}°" }
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, user: Boolean) { if (user) { editor.setSymmetryAngle(v - 90f); upd() } }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) { sb.progress = (editor.symAngle + 90f).roundToInt() }
        })
        box.addView(tv); box.addView(sb)
        val row = LinearLayout(this)
        for (v in listOf(-45, 0, 45, 90)) row.addView(android.widget.Button(this).apply {
            text = "$v°"; isAllCaps = false
            setOnClickListener { editor.setSymmetryAngle(v.toFloat()); sb.progress = v + 90; upd() }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(row)
        box.addView(TextView(this).apply { setTextColor(TEXT_DIM); textSize = 12f; text = "Aimanté à 0° et ±45°. En mode « Déplacer l'axe », la poignée ronde au bout de l'axe le fait pivoter au doigt." })
        upd()
        AlertDialog.Builder(this).setTitle("Incliner l'axe de symétrie").setView(scroll).setPositiveButton("OK") { _, _ -> refreshUi() }.show()
    }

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
            T texte · G remplir · I pipette · Q transformer · J os · S tampon · X couper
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
            android.view.KeyEvent.KEYCODE_S to Tool.STAMP, android.view.KeyEvent.KEYCODE_X to Tool.CUTTER,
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
        private const val REQ_REFERENCE = 43
        private const val REQ_GRAIN = 44
        private const val REQ_TRACE = 46
        private const val REQ_RIG = 47
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val BG = Theme.BG
        private const val PANEL = Theme.BAR
        private const val PANEL2 = Theme.CHIP
        private const val ACCENT = Theme.ACCENT
        private const val TEXT = Theme.TEXT
        private const val TEXT_DIM = Theme.TEXT_DIM
    }
}

/** Lecture du nom de version sans dépendre de la génération de BuildConfig. */
object BuildConfigCompat {
    fun versionName(a: Activity): String = runCatching {
        a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: ""
    }.getOrDefault("")
}
