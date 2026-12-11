package com.pixelpro.anim.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.pixelpro.anim.data.Library
import com.pixelpro.anim.editor.Editor
import com.pixelpro.anim.editor.Phoneme
import com.pixelpro.anim.editor.Tool
import com.pixelpro.anim.engine.AutoTrace
import com.pixelpro.anim.engine.Renderer
import com.pixelpro.anim.export.AudioTools
import com.pixelpro.anim.model.AudioClip
import com.pixelpro.anim.model.BlendMode
import com.pixelpro.anim.model.BrushStyle
import com.pixelpro.anim.model.Drawing
import com.pixelpro.anim.model.FillType
import com.pixelpro.anim.model.Fonts
import com.pixelpro.anim.model.Interp
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.LayerType
import com.pixelpro.anim.model.ParticlePreset
import com.pixelpro.anim.model.ParticleSettings
import com.pixelpro.anim.model.ShapeKind
import com.pixelpro.anim.model.Stroke
import com.pixelpro.anim.model.Transform
import java.io.File
import java.util.TreeMap
import kotlin.math.roundToInt

/** Ce dont les dialogues ont besoin côté éditeur. */
interface DialogHost {
    val activity: Activity
    val editor: Editor
    fun toast(msg: String)
    fun refreshUi()
    /** Lance la lecture depuis l'image courante. */
    fun play() {}
}

/** Dialogues des fonctions avancées (lots 2 et 3 du cahier des charges). */
class EditorDialogs(private val h: DialogHost) {
    private val a: Activity get() = h.activity
    private val e: Editor get() = h.editor
    private val dp: Float get() = a.resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).roundToInt()
    val library by lazy { Library(a) }

    // ------------------------------------------------------------------ Briques d'interface

    fun box(): Pair<ScrollView, LinearLayout> {
        val b = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(px(22), px(6), px(22), px(6)) }
        return ScrollView(a).apply { addView(b) } to b
    }

    fun label(t: String) = TextView(a).apply { text = t; setTextColor(ACCENT); textSize = 13f; setPadding(0, px(12), 0, px(4)) }

    fun note(t: String) = TextView(a).apply { text = t; setTextColor(DIM); textSize = 11.5f; setPadding(0, px(2), 0, px(4)) }

    /** Curseur entier avec affichage de la valeur (format optionnel). */
    fun slider(label: String, min: Int, max: Int, value: Int, fmt: (Int) -> String = { "$it" }, onChange: (Int) -> Unit): View {
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(0, px(4), 0, px(2)) }
        val tv = TextView(a).apply { setTextColor(TEXT); textSize = 12f; text = "$label : ${fmt(value)}" }
        val sb = SeekBar(a).apply {
            this.max = max - min
            progress = (value - min).coerceIn(0, max - min)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    tv.text = "$label : ${fmt(p + min)}"
                    if (fromUser) onChange(p + min)
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        box.addView(tv)
        box.addView(sb, LinearLayout.LayoutParams(MATCH, WRAP))
        return box
    }

    fun <T> radios(items: List<T>, selected: T, text: (T) -> String, horizontal: Boolean = false, onPick: (T) -> Unit): RadioGroup {
        val g = RadioGroup(a).apply { orientation = if (horizontal) RadioGroup.HORIZONTAL else RadioGroup.VERTICAL }
        items.forEachIndexed { i, it ->
            g.addView(RadioButton(a).apply { id = 5000 + i; this.text = text(it); textSize = 13f })
        }
        g.check(5000 + items.indexOf(selected).coerceAtLeast(0))
        g.setOnCheckedChangeListener { _, id -> items.getOrNull(id - 5000)?.let(onPick) }
        return g
    }

    fun numberField(value: String, signed: Boolean = true, decimal: Boolean = true) = EditText(a).apply {
        setSingleLine()
        inputType = InputType.TYPE_CLASS_NUMBER or (if (signed) InputType.TYPE_NUMBER_FLAG_SIGNED else 0) or
            (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
        setText(value)
    }

    private fun row(vararg v: View) = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        v.forEach { addView(it, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(px(2), px(2), px(2), px(2)) }) }
    }

    private fun button(t: String, onClick: () -> Unit) = Button(a).apply { text = t; isAllCaps = false; setOnClickListener { onClick() } }

    private fun swatch(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = 8 * dp; setStroke(px(1), 0x3314213D) }

    private fun fmtF(v: Float) = if (v == v.roundToInt().toFloat()) v.roundToInt().toString() else String.format(java.util.Locale.US, "%.2f", v)

    /** Sélecteur de couleur générique (teinte, saturation, luminosité, opacité, code hexadécimal). */
    fun pickColor(title: String, initial: Int, withAlpha: Boolean, onPick: (Int) -> Unit) {
        val hsv = FloatArray(3)
        Color.colorToHSV(initial, hsv)
        var alpha = Color.alpha(initial)
        val (scroll, b) = box()
        val preview = View(a)
        b.addView(preview, LinearLayout.LayoutParams(MATCH, px(48)).apply { topMargin = px(8) })
        val hex = EditText(a).apply { setSingleLine(); hint = "#RRGGBB" }
        fun cur() = (Color.HSVToColor(hsv) and 0xFFFFFF) or (alpha shl 24)
        fun upd() { preview.background = swatch(cur()) }
        b.addView(slider("Teinte", 0, 360, hsv[0].roundToInt()) { hsv[0] = it.toFloat(); upd() })
        b.addView(slider("Saturation", 0, 100, (hsv[1] * 100).roundToInt()) { hsv[1] = it / 100f; upd() })
        b.addView(slider("Luminosité", 0, 100, (hsv[2] * 100).roundToInt()) { hsv[2] = it / 100f; upd() })
        if (withAlpha) b.addView(slider("Opacité %", 0, 100, alpha * 100 / 255) { alpha = it * 255 / 100; upd() })
        b.addView(label("Code couleur (charte graphique)"))
        hex.setText(String.format("#%06X", initial and 0xFFFFFF))
        b.addView(hex)
        upd()
        AlertDialog.Builder(a).setTitle(title).setView(scroll)
            .setPositiveButton("OK") { _, _ ->
                val t = hex.text.toString().trim()
                val typed = if (Regex("#?[0-9a-fA-F]{6}").matches(t)) Color.parseColor(if (t.startsWith("#")) t else "#$t") else null
                val c = if (typed != null && (typed and 0xFFFFFF) != (initial and 0xFFFFFF) && (cur() and 0xFFFFFF) == (initial and 0xFFFFFF)) {
                    (typed and 0xFFFFFF) or (alpha shl 24)
                } else cur()
                onPick(c)
            }
            .setNegativeButton("Annuler", null).show()
    }

    /** Ouvre une modification en direct : annuler = revenir à l'état d'avant. */
    private fun live(title: String, view: View, extra: ((AlertDialog.Builder) -> Unit)? = null) {
        e.checkpoint()
        val bld = AlertDialog.Builder(a).setTitle(title).setView(view)
            .setPositiveButton("OK", null)
            .setNegativeButton("Annuler") { _, _ -> e.undo() }
            .setCancelable(false)
        extra?.invoke(bld)
        bld.show()
    }

    // ------------------------------------------------------------------ Texte

    fun showText(lx: Float, ly: Float, editIndex: Int) {
        val d = e.layer?.drawingAt(e.frame)
        val existing = if (editIndex >= 0) d?.strokes?.getOrNull(editIndex) else null
        var font = existing?.font ?: e.textFont
        var size = existing?.width?.roundToInt() ?: e.textSize.roundToInt()
        var reveal = existing?.reveal?.roundToInt() ?: 0
        var anim = existing?.textAnim ?: 0
        val (scroll, b) = box()
        val field = EditText(a).apply {
            setText(existing?.text ?: "")
            hint = "Votre texte (plusieurs lignes possibles)"
            minLines = 2
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        b.addView(field)
        b.addView(label("Police"))
        b.addView(radios(Fonts.NAMES.indices.toList(), font, { Fonts.NAMES[it] }) { font = it })
        b.addView(slider("Taille (px)", 12, 400, size) { size = it })
        b.addView(slider("Apparition lettre par lettre (car./s, 0 = immédiate)", 0, 40, reveal) { reveal = it })
        b.addView(label("Style d'apparition"))
        b.addView(radios(com.pixelpro.anim.model.TextAnims.NAMES.indices.toList(), anim, { com.pixelpro.anim.model.TextAnims.NAMES[it] }) { anim = it })
        b.addView(note("Couleur = couleur active. Animez la position, l'opacité ou l'échelle du calque avec des clés ◆ pour un titre animé."))
        val bld = AlertDialog.Builder(a).setTitle(if (existing != null) "Modifier le texte" else "Nouveau texte").setView(scroll)
            .setPositiveButton("OK") { _, _ ->
                val txt = field.text.toString()
                if (txt.isBlank()) return@setPositiveButton
                e.textFont = font
                e.textSize = size.toFloat()
                e.checkpoint()
                val dd = e.drawingForEdit() ?: return@setPositiveButton
                val col = (e.color and 0xFFFFFF) or ((e.opacity * 255).toInt().coerceIn(1, 255) shl 24)
                if (existing != null && editIndex in dd.strokes.indices) {
                    dd.strokes[editIndex] = existing.copy(text = txt, font = font, width = size.toFloat(), reveal = reveal.toFloat(), color = col, textAnim = anim)
                } else {
                    dd.strokes.add(Stroke(ShapeKind.TEXT, floatArrayOf(lx, ly), null, col, size.toFloat(), text = txt, font = font, reveal = reveal.toFloat(), textAnim = anim))
                }
                e.notifyChanged()
            }
            .setNegativeButton("Annuler", null)
        if (existing != null) bld.setNeutralButton("Supprimer") { _, _ ->
            e.checkpoint(); d?.strokes?.removeAt(editIndex); e.clearSelection(); e.notifyChanged()
        }
        bld.show()
    }

    // ------------------------------------------------------------------ Clé de transformation

    fun showKeyEditor() {
        val l = e.layer ?: return
        val t = l.transformAt(e.frame)
        val (scroll, b) = box()
        val fx = numberField(fmtF(t.tx)); val fy = numberField(fmtF(t.ty)); val fr = numberField(fmtF(t.rotation))
        val fsx = numberField(fmtF(t.sx * 100)); val fsy = numberField(fmtF(t.sy * 100))
        val fa = numberField(fmtF(t.alpha * 100), signed = false); val fsh = numberField(fmtF(t.shake), signed = false)
        fun pair(l1: String, v1: View, l2: String, v2: View) {
            b.addView(row(TextView(a).apply { text = l1; setTextColor(TEXT) }, TextView(a).apply { text = l2; setTextColor(TEXT) }))
            b.addView(row(v1, v2))
        }
        b.addView(note("Valeurs de l'image ${e.frame + 1} du calque « ${l.name} ». Une clé ◆ sera posée."))
        pair("Position X (px)", fx, "Position Y (px)", fy)
        pair("Rotation (°)", fr, "Opacité (%)", fa)
        pair("Échelle X (%)", fsx, "Échelle Y (%)", fsy)
        b.addView(TextView(a).apply { text = "Tremblement (px)"; setTextColor(TEXT) })
        b.addView(fsh)
        var interp = l.transforms[e.frame]?.interp ?: t.interp
        val bz = floatArrayOf(t.bx1, t.by1, t.bx2, t.by2)
        val curve = CurveView(a, bz).apply { visibility = if (interp == Interp.BEZIER) View.VISIBLE else View.GONE }
        b.addView(label("Interpolation vers la clé suivante"))
        b.addView(radios(Interp.values().toList(), interp, { it.label }) {
            interp = it
            curve.visibility = if (it == Interp.BEZIER) View.VISIBLE else View.GONE
        })
        b.addView(curve, LinearLayout.LayoutParams(MATCH, px(220)))
        fun f(v: EditText, d: Float) = v.text.toString().replace(',', '.').toFloatOrNull() ?: d
        AlertDialog.Builder(a).setTitle("Clé de transformation").setView(scroll)
            .setPositiveButton("Poser la clé") { _, _ ->
                e.setTransformValue(Transform(
                    f(fx, t.tx), f(fy, t.ty), f(fr, t.rotation), f(fsx, t.sx * 100) / 100f, f(fsy, t.sy * 100) / 100f,
                    (f(fa, t.alpha * 100) / 100f).coerceIn(0f, 1f), f(fsh, t.shake).coerceAtLeast(0f), interp,
                    bz[0], bz[1], bz[2], bz[3],
                ))
                h.toast("Clé posée sur l'image ${e.frame + 1}")
            }
            .setNegativeButton("Annuler", null).show()
    }

    // ------------------------------------------------------------------ Propriétés du calque

    fun showLayerProperties(i: Int) {
        val l = e.project.layers.getOrNull(i) ?: return
        val (scroll, b) = box()
        e.checkpoint()
        val parentBtn = button("Parent : " + (e.project.layerById(l.parentId)?.name ?: "aucun")) {}
        parentBtn.setOnClickListener {
            val cands = e.project.layers.filter { it !== l && it.type != LayerType.CAMERA && !e.project.isDescendant(it, l) }
            val names = (listOf("Aucun (racine)") + cands.map { it.name }).toTypedArray()
            AlertDialog.Builder(a).setTitle("Parent de « ${l.name} »").setItems(names) { _, w ->
                val p = if (w == 0) null else cands[w - 1]
                l.parentId = p?.id
                parentBtn.text = "Parent : " + (p?.name ?: "aucun")
                e.notifyChanged()
            }.show()
        }
        if (l.type != LayerType.CAMERA) {
            b.addView(label("Hiérarchie (rig cut-out)"))
            b.addView(parentBtn)
            b.addView(note("L'enfant suit tous les mouvements du parent (ex. main → avant-bras → bras → corps). Réglez le pivot avec Transfo. › Pivot."))
            b.addView(button("Remettre le pivot au centre de la scène") { l.pivotX = null; l.pivotY = null; e.notifyChanged() })
            b.addView(label("Caméra"))
            b.addView(slider("Profondeur (parallaxe)", 0, 200, (l.depth * 100).roundToInt(), { "$it %" }) { l.depth = it / 100f; e.notifyChanged() })
            b.addView(note("100 % = suit la caméra ; < 100 % = lointain (bouge moins) ; 0 % = fixe (titres) ; > 100 % = premier plan."))
            b.addView(label("Composition"))
            b.addView(radios(BlendMode.values().toList(), l.blend, { it.label }) { l.blend = it; e.notifyChanged() })
            b.addView(CheckBox(a).apply {
                text = "Masque inversé : caché là où le calque du dessous a du contenu"
                isChecked = l.clipInvert
                setOnCheckedChangeListener { _, c -> l.clipInvert = c; e.notifyChanged() }
            })
            b.addView(CheckBox(a).apply {
                text = "Masque : visible seulement sur le calque du dessous"
                isChecked = l.clip
                setOnCheckedChangeListener { _, c -> l.clip = c; e.notifyChanged() }
            })
            b.addView(label("Effets"))
            fun fx(block: (com.pixelpro.anim.model.LayerEffects) -> com.pixelpro.anim.model.LayerEffects) {
                e.editEffects(l, block)
            }
            val ef = l.effectsAt(e.frame)
            val keyInfo = note(effectKeysText(l))
            b.addView(keyInfo)
            if (l === e.layer) {
                val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(button("◆ Clé d'effets ici") { e.setEffectKey(); keyInfo.text = effectKeysText(l); h.toast("Clé d'effets sur l'image ${e.frame + 1} : réglez les curseurs, puis allez à une autre image") })
                row.addView(button("Suppr. la clé") { if (e.deleteEffectKey()) keyInfo.text = effectKeysText(l) else h.toast("Pas de clé d'effets sur cette image") })
                b.addView(row)
            }
            b.addView(slider("Flou", 0, 60, ef.blur.roundToInt()) { v -> fx { it.copy(blur = v.toFloat()) } })
            b.addView(slider("Lueur / halo", 0, 80, ef.glow.roundToInt()) { v -> fx { it.copy(glow = v.toFloat()) } })
            b.addView(button("Couleur de la lueur…") { pickColor("Couleur de la lueur", l.effectsAt(e.frame).glowColor, false) { c -> fx { it.copy(glowColor = c) } } })
            b.addView(slider("Ombre portée", 0, 60, ef.shadow.roundToInt()) { v -> fx { it.copy(shadow = v.toFloat()) } })
            b.addView(slider("Teinte (°)", -180, 180, ef.hue.roundToInt()) { v -> fx { it.copy(hue = v.toFloat()) } })
            b.addView(slider("Saturation", 0, 200, (ef.saturation * 100).roundToInt(), { "$it %" }) { v -> fx { it.copy(saturation = v / 100f) } })
            b.addView(slider("Luminosité", -100, 100, (ef.brightness * 100).roundToInt()) { v -> fx { it.copy(brightness = v / 100f) } })
            b.addView(slider("Contraste", 0, 200, (ef.contrast * 100).roundToInt(), { "$it %" }) { v -> fx { it.copy(contrast = v / 100f) } })
            b.addView(note("Variante jour / nuit : baissez luminosité et saturation, teinte vers le bleu."))
            b.addView(label("Ondulation (drapeau, eau, herbe)"))
            b.addView(slider("Amplitude (px)", 0, 100, ef.wave.roundToInt()) { v -> fx { it.copy(wave = v.toFloat()) } })
            b.addView(slider("Longueur d'onde (px)", 20, 800, ef.waveLength.roundToInt()) { v -> fx { it.copy(waveLength = v.toFloat()) } })
            b.addView(slider("Vitesse (×0,1 cycle/s)", 0, 50, (ef.waveSpeed * 10).roundToInt()) { v -> fx { it.copy(waveSpeed = v / 10f) } })
        } else {
            b.addView(note("La caméra cadre toute la scène : déplacez-la avec Transfo. (1 doigt), zoomez / pivotez à 2 doigts, posez des clés ◆. Le tremblement se règle dans l'éditeur de clé."))
        }
        e.notifyChanged()
        AlertDialog.Builder(a).setTitle("Propriétés : ${l.name}").setView(scroll)
            .setPositiveButton("OK", null)
            .setNegativeButton("Annuler") { _, _ -> e.undo() }
            .setCancelable(false).show()
    }

    private fun effectKeysText(l: Layer): String =
        if (l.effectKeys.isEmpty()) "Effets fixes. Pour les animer (lueur qui pulse, flou qui arrive…), posez une clé d'effets ici, puis une autre à une autre image."
        else "Effets animés : clés aux images ${l.effectKeys.keys.joinToString(", ") { "${it + 1}" }}. Les curseurs modifient la clé de l'image ${e.frame + 1} (créée au besoin)."

    // ------------------------------------------------------------------ Particules

    fun choosePreset() {
        val presets = ParticlePreset.values()
        AlertDialog.Builder(a).setTitle("Ajouter des particules")
            .setItems(presets.map { it.label }.toTypedArray()) { _, w ->
                e.addParticles(presets[w])
                h.toast("Calque « ${presets[w].label} » ajouté — appui long sur son nom pour le régler")
            }.show()
    }

    fun showParticles(i: Int) {
        val l = e.project.layers.getOrNull(i) ?: return
        var s = l.particles ?: return
        val (scroll, b) = box()
        fun set(n: ParticleSettings) { s = n; l.particles = n; e.notifyChanged() }
        b.addView(label("Type"))
        b.addView(radios(ParticlePreset.values().toList(), s.preset, { it.label }) { set(ParticleSettings.of(it)); h.toast("Valeurs par défaut de « ${it.label} » appliquées (rouvrez pour les ajuster)") })
        b.addView(slider("Débit (particules/s)", 1, 400, s.rate.roundToInt()) { set(s.copy(rate = it.toFloat())) })
        b.addView(slider("Vitesse (px/s)", 0, 3000, s.speed.roundToInt()) { set(s.copy(speed = it.toFloat())) })
        b.addView(slider("Direction (°, 90 = bas)", -180, 180, s.angle.roundToInt()) { set(s.copy(angle = it.toFloat())) })
        b.addView(slider("Dispersion (°)", 0, 180, s.spread.roundToInt()) { set(s.copy(spread = it.toFloat())) })
        b.addView(slider("Gravité", -2000, 2000, s.gravity.roundToInt()) { set(s.copy(gravity = it.toFloat())) })
        b.addView(slider("Vent", -1000, 1000, s.wind.roundToInt()) { set(s.copy(wind = it.toFloat())) })
        b.addView(slider("Taille", 1, 100, s.size.roundToInt()) { set(s.copy(size = it.toFloat())) })
        b.addView(slider("Durée de vie (×0,1 s)", 1, 150, (s.life * 10).roundToInt()) { set(s.copy(life = it / 10f)) })
        b.addView(row(
            button("Couleur…") { pickColor("Couleur des particules", s.color, true) { c -> set(s.copy(color = c)) } },
            button("Varier le tirage") { set(s.copy(seed = s.seed + 1)) },
        ))
        val spriteBtn = button("Sprite : " + (e.project.layerById(s.spriteLayerId)?.name ?: "forme du type")) {}
        spriteBtn.setOnClickListener {
            val cands = e.project.layers.filter { it.type == LayerType.VECTOR }
            AlertDialog.Builder(a).setTitle("Dessin utilisé comme particule")
                .setItems((listOf("Aucun (forme du type)") + cands.map { it.name }).toTypedArray()) { _, w ->
                    val id = if (w == 0) null else cands[w - 1].id
                    set(s.copy(spriteLayerId = id))
                    spriteBtn.text = "Sprite : " + (if (w == 0) "forme du type" else cands[w - 1].name)
                    if (w > 0) h.toast("Pensez à masquer le calque source (👁) s'il ne doit pas apparaître lui-même")
                }.show()
        }
        b.addView(spriteBtn)
        b.addView(note("La simulation est recalculée à chaque image : le rendu est identique en lecture et à l'export. Déplacez l'émetteur avec Transfo."))
        live("Particules : ${l.name}", scroll)
    }

    fun showFollowPath() {
        if (e.motionPath == null) { h.toast("Sélectionnez d'abord un trait (outil Sélection) puis « 〰 Chemin »"); return }
        val (scroll, b) = box()
        val from = numberField("${e.frame + 1}", signed = false, decimal = false)
        val to = numberField("${(e.frame + 2 * e.project.fps).coerceAtMost(e.project.frameCount + 2 * e.project.fps)}", signed = false, decimal = false)
        b.addView(note("Le pivot du calque « ${e.layer?.name} » suivra le chemin, une clé par image."))
        b.addView(row(TextView(a).apply { text = "De l'image"; setTextColor(TEXT) }, TextView(a).apply { text = "à l'image"; setTextColor(TEXT) }))
        b.addView(row(from, to))
        val orient = CheckBox(a).apply { text = "Orienter le calque selon la direction du chemin"; isChecked = true }
        b.addView(orient)
        AlertDialog.Builder(a).setTitle("〰 Animation sur un chemin").setView(scroll)
            .setPositiveButton("Appliquer") { _, _ ->
                val f0 = (from.text.toString().toIntOrNull() ?: 1) - 1
                val f1 = (to.text.toString().toIntOrNull() ?: 1) - 1
                if (e.followPath(minOf(f0, f1).coerceAtLeast(0), maxOf(f0, f1), orient.isChecked)) h.toast("Trajectoire appliquée") else h.toast("Plage invalide ou calque verrouillé")
            }
            .setNegativeButton("Annuler", null).show()
    }

    // ------------------------------------------------------------------ Plages d'images

    fun showSequenceOps() {
        val (scroll, b) = box()
        val last = e.project.frameCount
        val from = numberField("${e.frame + 1}", signed = false, decimal = false)
        val to = numberField("${(e.frame + 6).coerceAtMost(last)}", signed = false, decimal = false)
        b.addView(row(TextView(a).apply { text = "De l'image"; setTextColor(TEXT) }, TextView(a).apply { text = "à l'image"; setTextColor(TEXT) }))
        b.addView(row(from, to))
        val ops = listOf("Répéter (cycle de marche, boucle)", "Inverser l'ordre", "Changer la vitesse", "Décaler (à partir de « De »)",
            "Intervalles automatiques (morphing) entre le dessin de « De » et celui de « À »")
        var op = 0
        b.addView(label("Opération"))
        b.addView(radios(ops.indices.toList(), 0, { ops[it] }) { op = it })
        val param = numberField("2")
        b.addView(TextView(a).apply { text = "Paramètre : nombre de répétitions / facteur de durée (2 = 2× plus lent, 0,5 = 2× plus rapide) / décalage en images (±)"; setTextColor(DIM); textSize = 11.5f })
        b.addView(param)
        val all = CheckBox(a).apply { text = "Appliquer à tous les calques (non verrouillés)" }
        b.addView(all)
        AlertDialog.Builder(a).setTitle("Opérations sur la séquence").setView(scroll)
            .setPositiveButton("Appliquer") { _, _ ->
                val f0 = (from.text.toString().toIntOrNull() ?: 1) - 1
                val f1 = (to.text.toString().toIntOrNull() ?: 1) - 1
                val pv = param.text.toString().replace(',', '.').toFloatOrNull() ?: 1f
                val lo = minOf(f0, f1).coerceAtLeast(0); val hi = maxOf(f0, f1).coerceAtLeast(0)
                when (op) {
                    0 -> { e.repeatRange(lo, hi, pv.roundToInt().coerceIn(1, 100), all.isChecked); h.toast("Plage répétée") }
                    1 -> { e.reverseRange(lo, hi, all.isChecked); h.toast("Plage inversée") }
                    2 -> { e.scaleRange(lo, hi, pv.coerceIn(0.1f, 10f), all.isChecked); h.toast("Vitesse modifiée") }
                    3 -> { e.shiftFrom(lo, pv.roundToInt(), all.isChecked); h.toast("Décalage appliqué") }
                    4 -> {
                        val n = e.morphBetween(lo, hi)
                        h.toast(if (n > 0) "$n intervalle(s) créé(s) — retouchez-les au besoin" else "Il faut deux dessins différents espacés d'au moins 2 images (calque actif)")
                    }
                }
            }
            .setNegativeButton("Annuler", null).show()
    }

    // ------------------------------------------------------------------ Repères

    fun showMarker() {
        val (scroll, b) = box()
        val f = EditText(a).apply { setSingleLine(); setText(e.project.markers[e.frame] ?: ""); hint = "Ex. : Début du dialogue, Plan 2…" }
        b.addView(note("Repère sur l'image ${e.frame + 1}. Laisser vide pour le supprimer."))
        b.addView(f)
        val bld = AlertDialog.Builder(a).setTitle("🚩 Repère temporel").setView(scroll)
            .setPositiveButton("OK") { _, _ -> e.setMarker(f.text.toString()) }
            .setNegativeButton("Annuler", null)
        if (e.project.markers.isNotEmpty()) bld.setNeutralButton("Aller à…") { _, _ ->
            val ks = e.project.markers.keys.toList()
            AlertDialog.Builder(a).setTitle("Repères")
                .setItems(ks.map { "Image ${it + 1} — ${e.project.markers[it]}" }.toTypedArray()) { _, w -> e.setFrame(ks[w]) }.show()
        }
        bld.show()
    }

    // ------------------------------------------------------------------ Substitution et lip-sync

    fun showSubstitution() {
        val l = e.layer ?: return
        if (l.type != LayerType.VECTOR) { h.toast("Choisissez un calque de dessin"); return }
        val pool = l.pool()
        val cur = l.drawingAt(e.frame)
        val items = pool.map { (if (it === cur) "● " else "    ") + (it.name.ifEmpty { "(sans nom)" }) + "  ·  ${it.strokes.size} élément(s)" } +
            listOf("✎  Renommer le dessin actuel…", "＋  Nouveau dessin nommé…")
        AlertDialog.Builder(a).setTitle("Substitution — ${l.name} (image ${e.frame + 1})")
            .setItems(items.toTypedArray()) { _, w ->
                when {
                    w < pool.size -> e.exposeDrawing(pool[w])
                    w == pool.size -> askName("Nom du dessin", cur?.name ?: "") { if (!e.renameCurrentDrawing(it)) h.toast("Aucun dessin exposé ici") }
                    else -> askName("Nom du nouveau dessin", "") { n -> e.exposeDrawing(Drawing(n.ifBlank { l.nextDrawingName() })) }
                }
            }.show()
    }

    private fun askName(title: String, value: String, onOk: (String) -> Unit) {
        val (scroll, b) = box()
        val f = EditText(a).apply { setSingleLine(); setText(value); selectAll() }
        b.addView(f)
        AlertDialog.Builder(a).setTitle(title).setView(scroll)
            .setPositiveButton("OK") { _, _ -> onOk(f.text.toString().trim()) }
            .setNegativeButton("Annuler", null).show()
    }

    fun showLipSync() {
        val l = e.layer ?: return
        if (l.type != LayerType.VECTOR || l.locked) { h.toast("Choisissez le calque « bouche » (calque de dessin non verrouillé)"); return }
        val (scroll, b) = box()
        var step = 2
        val status = TextView(a).apply { setTextColor(TEXT); textSize = 13f }
        fun upd() { status.text = "Calque « ${l.name} » — image ${e.frame + 1} / ${e.project.frameCount}" }
        upd()
        b.addView(status)
        b.addView(note("Chaque bouche est un dessin nommé A, B, C, D, E, F, G ou X. Dessinez-les une fois : toutes leurs expositions se mettent à jour (substitution)."))
        b.addView(radios(listOf(1, 2), step, { "Avancer de $it image(s)" }, horizontal = true) { step = it })
        val grid = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        Phoneme.values().toList().chunked(2).forEach { pair ->
            grid.addView(row(*pair.map { p ->
                button("${p.letter} — ${p.hint}") { e.lipSync(p, step); upd() }.apply { textSize = 11f }
            }.toTypedArray()))
        }
        b.addView(grid)
        b.addView(row(
            button("◁ Image préc.") { e.setFrame(e.frame - 1); upd() },
            button("Image suiv. ▷") { e.setFrame(e.frame + 1); upd() },
        ))
        if (e.project.audio != null) b.addView(button("🤖 Lip-sync automatique d'après le son") {
            val n = e.autoLipSync()
            upd()
            h.toast(if (n > 0) "$n changements de bouche posés (approximation par le volume : ajustez à la main)" else "Son trop faible ou hors de la durée du projet")
        })
        AlertDialog.Builder(a).setTitle("👄 Synchronisation labiale").setView(scroll).setPositiveButton("Fermer", null).show()
    }

    // ------------------------------------------------------------------ Bibliothèque et poses

    fun saveLayerToLibrary(i: Int) {
        val l = e.project.layers.getOrNull(i) ?: return
        val (scroll, b) = box()
        val name = EditText(a).apply { setSingleLine(); setText(l.name) }
        var cat = Library.CATEGORIES[0]
        b.addView(label("Nom"))
        b.addView(name)
        b.addView(label("Catégorie"))
        b.addView(radios(Library.CATEGORIES, cat, { it }) { cat = it })
        val group = e.withDescendants(l)
        if (group.size > 1) b.addView(note("Le rig complet sera enregistré (${group.size} calques : ${group.joinToString { it.name }})."))
        AlertDialog.Builder(a).setTitle("Ajouter à la bibliothèque").setView(scroll)
            .setPositiveButton("Enregistrer") { _, _ ->
                runCatching { library.saveElement(name.text.toString().ifBlank { l.name }, cat, group) }
                    .onSuccess { h.toast("Ajouté à la bibliothèque (${group.size} calque(s))") }
                    .onFailure { h.toast("Échec : ${it.message}") }
            }
            .setNegativeButton("Annuler", null).show()
    }

    /**
     * Curseurs de poses (« master controllers ») : un curseur passe de 2 à 4 poses enregistrées (ex. face, trois-quarts,
     * profil). Transformations et os sont interpolés ; le dessin suit la pose la plus proche. Les curseurs peuvent être
     * enregistrés dans le projet pour être réutilisés à chaque image.
     */
    fun showPoseBlend() {
        val sliders = e.project.poseSliders
        if (sliders.isEmpty()) { newPoseBlend(); return }
        val labels = sliders.map { "🎚 ${it.name} (${it.names.joinToString(" → ")})" } + "➕ Nouveau curseur de poses…"
        AlertDialog.Builder(a).setTitle("Curseurs de poses du projet")
            .setItems(labels.toTypedArray()) { _, w ->
                if (w == sliders.size) newPoseBlend()
                else sliders[w].let { poseBlendSlider(it.names, it.poses, w, it.value) }
            }
            .setNeutralButton("Supprimer…") { _, _ ->
                AlertDialog.Builder(a).setTitle("Supprimer un curseur").setItems(sliders.map { it.name }.toTypedArray()) { _, k ->
                    e.removePoseSlider(k); h.toast("Curseur supprimé")
                }.show()
            }
            .setNegativeButton("Fermer", null).show()
    }

    private fun newPoseBlend() {
        val poses = library.list(Library.Kind.POSE)
        if (poses.size < 2) {
            AlertDialog.Builder(a).setTitle("Mélanger des poses")
                .setMessage("Enregistrez d'abord au moins deux poses du personnage (ex. tête de face, puis de profil) : " +
                    "menu ⋮ › Bibliothèque › « Enregistrer la pose actuelle ».\n\nLe curseur passera ensuite d'une pose à l'autre.")
                .setPositiveButton("OK", null).show()
            return
        }
        val order = ArrayList<Int>()
        val names = poses.map { it.name }.toTypedArray()
        val checked = BooleanArray(poses.size)
        AlertDialog.Builder(a).setTitle("Poses à mélanger, dans l'ordre (2 à 4)")
            .setMultiChoiceItems(names, checked) { _, w, on -> if (on) order.add(w) else order.remove(w) }
            .setPositiveButton("Suivant") { _, _ ->
                if (order.size !in 2..4) { h.toast("Choisissez de 2 à 4 poses"); return@setPositiveButton }
                val data = runCatching { order.map { library.loadPose(poses[it]) } }.getOrElse { h.toast("Pose illisible : ${it.message}"); return@setPositiveButton }
                poseBlendSlider(order.map { names[it] }, data, -1, 0f)
            }
            .setNegativeButton("Annuler", null).show()
    }

    /** @param index curseur enregistré dans le projet, ou -1 pour un mélange ponctuel (proposé à l'enregistrement). */
    private fun poseBlendSlider(names: List<String>, data: List<com.pixelpro.anim.model.PoseData>, index: Int, start: Float) {
        val (scroll, b) = box()
        b.addView(note("Image ${e.frame + 1} : une clé est posée sur chaque calque concerné. Le dessin (bouche, tête…) bascule à mi-chemin."))
        val steps = 100 * (names.size - 1)
        val tv = TextView(a).apply { setTextColor(TEXT); textSize = 13f; setPadding(0, px(10), 0, px(2)) }
        fun describe(v: Float): String {
            val i = kotlin.math.floor(v).toInt().coerceIn(0, names.size - 2)
            val t = v - i
            return if (t < 0.01f) names[i] else if (t > 0.99f) names[i + 1] else "${names[i]} → ${names[i + 1]} : ${(t * 100).roundToInt()} %"
        }
        e.beginPoseBlend()
        var value = start.coerceIn(0f, (names.size - 1).toFloat())
        var applied = 0
        val sb = SeekBar(a).apply {
            max = steps
            progress = (value * 100).roundToInt()
            progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            thumbTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    value = p / 100f
                    tv.text = describe(value)
                    applied = e.blendPoses(data, value)
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        tv.text = describe(value)
        applied = e.blendPoses(data, value)
        b.addView(tv)
        b.addView(sb, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val marks = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        for ((k, n) in names.withIndex()) marks.addView(TextView(a).apply {
            text = n; setTextColor(DIM); textSize = 11f
            gravity = when (k) { 0 -> Gravity.START; names.size - 1 -> Gravity.END; else -> Gravity.CENTER }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        b.addView(marks)
        if (index < 0) b.addView(note("« Garder dans le projet » enregistre ce curseur : menu ⋮ › Curseurs de poses, à chaque image."))
        fun done() {
            if (index >= 0) e.rememberSliderValue(index, value)
            if (applied == 0) h.toast("Aucun calque de ce projet ne porte le nom des calques de ces poses")
            else h.toast("Pose mélangée sur $applied calque(s), image ${e.frame + 1}")
            h.refreshUi()
        }
        val dlg = AlertDialog.Builder(a).setTitle(if (index >= 0) "Curseur : ${e.project.poseSliders[index].name}" else "Mélanger des poses").setView(scroll)
            .setPositiveButton("Poser la clé") { _, _ -> done() }
            .setNegativeButton("Annuler") { _, _ -> e.undo(); h.refreshUi() }
            .setCancelable(false)
        if (index < 0) dlg.setNeutralButton("Garder dans le projet") { _, _ ->
            done()
            askName("Nom du curseur", "Tête ${e.project.poseSliders.size + 1}") { n ->
                e.addPoseSlider(n.ifBlank { "Curseur" }, names, data, value)
                h.toast("Curseur « ${n.ifBlank { "Curseur" }} » enregistré dans le projet")
            }
        }
        dlg.show()
    }

    // ------------------------------------------------------------------ Étalonnage

    /** Étalonnage du film (courbes de couleur), avec aperçu de l'image courante et de la courbe des tons. */
    fun showGrade() {
        val p = e.project
        val before = p.grade
        var g = p.grade
        val (scroll, b) = box()
        val pw = px(260); val ph = (pw * p.height / p.width.toFloat()).roundToInt().coerceAtLeast(1)
        val src = runCatching { com.pixelpro.anim.export.FrameRenderer.render(p.deepCopy().also { it.grade = com.pixelpro.anim.model.ColorGrade() }, e.frame, pw, ph, transparent = false) }.getOrNull()
        val preview = android.widget.ImageView(a).apply { adjustViewBounds = true }
        val curve = object : View(a) {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: android.graphics.Canvas) {
                val w = width.toFloat(); val h = height.toFloat()
                paint.style = android.graphics.Paint.Style.FILL; paint.color = 0xFFF3F6FB.toInt()
                c.drawRect(0f, 0f, w, h, paint)
                paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = dp; paint.color = 0x2214213D
                for (k in 1..3) { c.drawLine(w * k / 4, 0f, w * k / 4, h, paint); c.drawLine(0f, h * k / 4, w, h * k / 4, paint) }
                c.drawLine(0f, h, w, 0f, paint)
                paint.color = ACCENT; paint.strokeWidth = 2.5f * dp
                val path = android.graphics.Path()
                for (i in 0..64) { val x = i / 64f; val y = g.curve(x); if (i == 0) path.moveTo(0f, h * (1 - y)) else path.lineTo(w * x, h * (1 - y)) }
                c.drawPath(path, paint)
            }
        }
        fun refresh() {
            p.grade = g
            src?.let { s -> preview.setImageBitmap(s.copy(android.graphics.Bitmap.Config.ARGB_8888, true).also { g.apply(it) }) }
            curve.invalidate()
        }
        b.addView(preview, LinearLayout.LayoutParams(pw, ph).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = px(6) })
        b.addView(label("Courbe des tons"))
        b.addView(curve, LinearLayout.LayoutParams(px(140), px(100)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        fun pct(v: Float) = (v * 100).roundToInt()
        b.addView(slider("Noirs (ombres)", -100, 100, pct(g.shadows)) { g = g.copy(shadows = it / 100f); refresh() })
        b.addView(slider("Tons moyens", -100, 100, pct(g.midtones)) { g = g.copy(midtones = it / 100f); refresh() })
        b.addView(slider("Hautes lumières", -100, 100, pct(g.highlights)) { g = g.copy(highlights = it / 100f); refresh() })
        b.addView(slider("Contraste (courbe en S)", -100, 100, pct(g.contrast)) { g = g.copy(contrast = it / 100f); refresh() })
        b.addView(label("Couleur"))
        b.addView(slider("Saturation", 0, 200, pct(g.saturation), { "$it %" }) { g = g.copy(saturation = it / 100f); refresh() })
        b.addView(slider("Température (froid ↔ chaud)", -100, 100, pct(g.temperature)) { g = g.copy(temperature = it / 100f); refresh() })
        val live = android.widget.CheckBox(a).apply {
            text = "Voir l'étalonnage dans l'éditeur"; setTextColor(TEXT); isChecked = e.gradePreview
            setOnCheckedChangeListener { _, v -> e.gradePreview = v }
        }
        b.addView(live)
        b.addView(note("Appliqué à tout le film à l'export (vidéo, GIF, images, sprites). Dans l'éditeur, décochez la case pour dessiner avec les couleurs d'origine. " +
            "Exemples : nuit = tons moyens −30, température −40 ; soleil couchant = température +50, saturation 120 %."))
        refresh()
        AlertDialog.Builder(a).setTitle("Étalonnage du film").setView(scroll)
            .setPositiveButton("Appliquer") { _, _ ->
                p.grade = before
                if (g != before) { e.checkpoint(); p.grade = g }
                e.notifyChanged()
                h.toast(if (g.isNeutral) "Étalonnage neutre" else if (e.gradePreview) "Étalonnage appliqué (visible dans l'éditeur et à l'export)" else "Étalonnage appliqué à l'export")
            }
            .setNeutralButton("Neutre") { _, _ ->
                p.grade = before
                if (!before.isNeutral) { e.checkpoint(); p.grade = com.pixelpro.anim.model.ColorGrade(); e.notifyChanged() }
                h.toast("Étalonnage remis à zéro")
            }
            .setNegativeButton("Annuler") { _, _ -> p.grade = before }
            .setCancelable(false).show()
    }

    // ------------------------------------------------------------------ Pinceau texturé

    /** Ouvre le sélecteur d'image pour importer un grain de pinceau (fourni par l'activité). */
    var onPickGrain: (() -> Unit)? = null

    fun showScatterOptions() {
        val (scroll, b) = box()
        b.addView(note("Le trait est fait d'empreintes posées le long du geste, avec un tirage aléatoire fixe pour chaque trait."))
        b.addView(label("Grain des empreintes"))
        val ids = listOf<String?>(null) + com.pixelpro.anim.engine.Grains.BUILTIN.keys + e.project.grains.keys
        val names = ids.mapIndexed { i, id ->
            if (id != null && id !in com.pixelpro.anim.engine.Grains.BUILTIN) "Grain importé ${i - com.pixelpro.anim.engine.Grains.BUILTIN.size}"
            else com.pixelpro.anim.engine.Grains.label(id)
        }
        val group = android.widget.RadioGroup(a)
        ids.forEachIndexed { i, id ->
            group.addView(android.widget.RadioButton(a).apply {
                this.id = 7100 + i; text = names[i]; setTextColor(TEXT); isChecked = id == e.brushGrain
                val m = com.pixelpro.anim.engine.Grains.get(id)
                if (m != null) {
                    val sw = px(26)
                    val d = android.graphics.drawable.BitmapDrawable(a.resources, m).apply {
                        setBounds(0, 0, sw, sw)
                        colorFilter = android.graphics.PorterDuffColorFilter(ACCENT, android.graphics.PorterDuff.Mode.SRC_IN)
                    }
                    setCompoundDrawables(null, null, d, null); compoundDrawablePadding = px(10)
                }
            })
        }
        group.setOnCheckedChangeListener { _, cid -> e.brushGrain = ids.getOrNull(cid - 7100) }
        b.addView(group)
        var dlg: AlertDialog? = null
        if (onPickGrain != null) b.addView(button("Importer une image de grain…") { dlg?.dismiss(); onPickGrain?.invoke() })
        b.addView(note("Une photo de craie, de papier, d'éponge ou de feuillage convient : elle est recadrée au carré, le sombre devient l'encre."))
        b.addView(slider("Empreintes par pas", 1, 12, e.brushStamps) { e.brushStamps = it })
        b.addView(slider("Dispersion (× taille du trait)", 0, 300, (e.brushScatter * 100).roundToInt(), { "${it / 100f}" }) { e.brushScatter = it / 100f })
        b.addView(note("Conseils : craie = 4 empreintes, dispersion 0,4 ; bombe de peinture = 10 empreintes, dispersion 2 ; feuillage = 3 empreintes, dispersion 1,5 avec une grosse taille."))
        dlg = AlertDialog.Builder(a).setTitle("Pinceau texturé").setView(scroll).setPositiveButton("OK") { _, _ -> h.refreshUi() }.show()
    }

    fun showLibrary() {
        val items = library.list()
        val labels = items.map { (if (it.kind == Library.Kind.POSE) "🕺 Pose · " else "📦 ${it.category} · ") + it.name }
        AlertDialog.Builder(a).setTitle("Bibliothèque")
            .setItems((labels + listOf("💾 Enregistrer la pose actuelle…", "🎚 Mélanger des poses (face ↔ profil)…")).toTypedArray()) { _, w ->
                if (w == items.size + 1) { showPoseBlend(); return@setItems }
                if (w == items.size) { askName("Nom de la pose", "Pose ${library.list(Library.Kind.POSE).size + 1}") { n -> library.savePose(n.ifBlank { "Pose" }, e.capturePose()); h.toast("Pose enregistrée") }; return@setItems }
                val it = items[w]
                runCatching {
                    if (it.kind == Library.Kind.ELEMENT) { e.insertLayers(library.loadElement(it)); h.toast("« ${it.name} » inséré") }
                    else { val n = e.applyPose(library.loadPose(it)); h.toast("Pose appliquée à $n calque(s) sur l'image ${e.frame + 1}") }
                }.onFailure { err -> h.toast("Échec : ${err.message}") }
            }
            .setNeutralButton("Supprimer…") { _, _ ->
                if (items.isEmpty()) return@setNeutralButton
                AlertDialog.Builder(a).setTitle("Supprimer de la bibliothèque").setItems(labels.toTypedArray()) { _, w ->
                    library.delete(items[w]); h.toast("Supprimé")
                }.show()
            }
            .setNegativeButton("Fermer", null).show()
        if (items.isEmpty()) h.toast("Bibliothèque vide : appui long sur un calque › « Ajouter à la bibliothèque »")
    }

    // ------------------------------------------------------------------ Outils : options

    fun showBrushStyle() {
        val presets = loadPresets()
        val styles = BrushStyle.values()
        val items = styles.map { (if (it == e.brushStyle) "● " else "    ") + it.label } +
            (0 until presets.length()).map { "⭐ " + presets.getJSONObject(it).getString("name") } +
            listOf("💾 Enregistrer le pinceau actuel…", "🗑 Supprimer un pinceau enregistré…")
        AlertDialog.Builder(a).setTitle("Pinceaux")
            .setItems(items.toTypedArray()) { _, w ->
                when {
                    w < styles.size -> {
                        e.brushStyle = styles[w]
                        if (e.tool == Tool.SELECT && e.hasSelection()) e.styleSelection(style = e.brushStyle)
                        if (e.brushStyle == BrushStyle.SCATTER) showScatterOptions()
                    }
                    w < styles.size + presets.length() -> {
                        val o = presets.getJSONObject(w - styles.size)
                        e.brushStyle = runCatching { BrushStyle.valueOf(o.getString("style")) }.getOrDefault(BrushStyle.SMOOTH)
                        e.brushSize = o.optDouble("size", 8.0).toFloat()
                        e.opacity = o.optDouble("opacity", 1.0).toFloat()
                        e.smoothing = o.optDouble("smoothing", 0.45).toFloat()
                        if (o.has("color")) e.color = o.getInt("color")
                        e.brushScatter = o.optDouble("scatter", e.brushScatter.toDouble()).toFloat()
                        e.brushStamps = o.optInt("stamps", e.brushStamps)
                        e.brushGrain = if (o.has("grain")) o.getString("grain") else null
                        // Grain importé : il voyage avec le pinceau et rejoint le projet ouvert
                        val gid = e.brushGrain
                        if (gid != null && o.has("grainData") && gid !in e.project.grains) {
                            com.pixelpro.anim.model.ProjectIO.decodeBitmap(o.getString("grainData"))?.let { bm ->
                                val m = com.pixelpro.anim.engine.Grains.normalize(bm)
                                e.project.grains[gid] = m
                                com.pixelpro.anim.engine.Grains.register(gid, m)
                            }
                        }
                        h.refreshUi()
                        h.toast("Pinceau « ${o.getString("name")} » chargé")
                    }
                    w == styles.size + presets.length() -> askName("Nom du pinceau", "${e.brushStyle.label} ${e.brushSize.roundToInt()}") { n ->
                        val o = org.json.JSONObject().put("name", n.ifBlank { "Pinceau" }).put("style", e.brushStyle.name)
                            .put("size", e.brushSize.toDouble()).put("opacity", e.opacity.toDouble()).put("smoothing", e.smoothing.toDouble()).put("color", e.color)
                        if (e.brushStyle == BrushStyle.SCATTER) {
                            o.put("scatter", e.brushScatter.toDouble()).put("stamps", e.brushStamps)
                            e.brushGrain?.let { g ->
                                o.put("grain", g)
                                e.project.grains[g]?.let { m -> o.put("grainData", com.pixelpro.anim.model.ProjectIO.encodeBitmap(m)) }
                            }
                        }
                        presets.put(o)
                        brushPrefs.edit().putString("brush_presets", presets.toString()).apply()
                        h.toast(if (e.brushStyle == BrushStyle.SCATTER) "Pinceau enregistré avec sa texture (utilisable dans tous les projets)" else "Pinceau enregistré (taille, opacité, lissage, style et couleur)")
                    }
                    else -> {
                        if (presets.length() == 0) { h.toast("Aucun pinceau enregistré"); return@setItems }
                        AlertDialog.Builder(a).setTitle("Supprimer").setItems((0 until presets.length()).map { presets.getJSONObject(it).getString("name") }.toTypedArray()) { _, k ->
                            presets.remove(k); brushPrefs.edit().putString("brush_presets", presets.toString()).apply(); h.toast("Supprimé")
                        }.show()
                    }
                }
                h.refreshUi()
            }.show()
    }

    fun showFillOptions() {
        val (scroll, b) = box()
        b.addView(label("Remplissage"))
        b.addView(radios(FillType.values().toList(), e.fillType, { it.label }) { e.fillType = it; h.refreshUi() })
        b.addView(button("Couleur 2 du dégradé…") { pickColor("Couleur 2", e.color2, true) { e.color2 = it; h.refreshUi() } })
        b.addView(slider("Fermer les trous jusqu'à (px)", 0, 40, e.fillGap.roundToInt()) { e.fillGap = it.toFloat() })
        b.addView(note("Touchez une zone entourée par un ou plusieurs traits. Touchez une zone déjà peinte pour changer sa couleur."))
        AlertDialog.Builder(a).setTitle("Options du pot de peinture").setView(scroll).setPositiveButton("OK", null).show()
    }

    fun showViewOptions(onReset: () -> Unit) {
        val (scroll, b) = box()
        b.addView(CheckBox(a).apply { text = "Grille (tiers, centre, zones de sécurité titres / action)"; isChecked = e.showGrid; setOnCheckedChangeListener { _, c -> e.showGrid = c; e.notifyChanged() } })
        b.addView(CheckBox(a).apply { text = "Grille des pixels quand on zoome fort (800 % et plus)"; isChecked = e.pixelGrid; setOnCheckedChangeListener { _, c -> e.pixelGrid = c; e.notifyChanged() } })
        b.addView(CheckBox(a).apply { text = "Affichage miroir (vérifier les proportions)"; isChecked = e.mirrorView; setOnCheckedChangeListener { _, c -> e.mirrorView = c; e.notifyChanged() } })
        b.addView(CheckBox(a).apply { text = "Table lumineuse : pelure d'oignon sur tous les calques"; isChecked = e.onionAll; setOnCheckedChangeListener { _, c -> e.onionAll = c; e.notifyChanged() } })
        b.addView(label("Guides de perspective"))
        b.addView(radios(listOf(0, 1, 2), e.perspective, { listOf("Aucun", "1 point de fuite", "2 points de fuite")[it] }, horizontal = true) { e.perspective = it; e.notifyChanged() })
        b.addView(slider("Ligne d'horizon", 0, 100, (e.horizon * 100).roundToInt(), { "$it %" }) { e.horizon = it / 100f; e.notifyChanged() })
        b.addView(slider("Point de fuite 1", -50, 150, (e.vp1 * 100).roundToInt(), { "$it %" }) { e.vp1 = it / 100f; e.notifyChanged() })
        b.addView(slider("Point de fuite 2", -50, 150, (e.vp2 * 100).roundToInt(), { "$it %" }) { e.vp2 = it / 100f; e.notifyChanged() })
        b.addView(CheckBox(a).apply { text = "Outil Ligne aimanté vers les points de fuite / horizontales / verticales"; isChecked = e.perspectiveSnap; setOnCheckedChangeListener { _, c -> e.perspectiveSnap = c } })
        b.addView(note("Rotation de la vue : tournez avec deux doigts (alignement automatique à 0°, 90°…)."))
        b.addView(button("Recadrer et remettre la vue droite") { onReset() })
        AlertDialog.Builder(a).setTitle("Affichage").setView(scroll).setPositiveButton("OK", null).show()
    }

    fun showSharedPalette() {
        val prefs = a.getSharedPreferences("pixelpro_anim", Activity.MODE_PRIVATE)
        AlertDialog.Builder(a).setTitle("Palette partagée entre projets")
            .setItems(arrayOf("💾 Enregistrer la palette de ce projet comme palette partagée", "📥 Charger la palette partagée dans ce projet")) { _, w ->
                if (w == 0) {
                    prefs.edit().putString("shared_palette", e.project.palette.joinToString(",")).apply()
                    h.toast("Palette partagée enregistrée (${e.project.palette.size} couleurs)")
                } else {
                    val s = prefs.getString("shared_palette", null)
                    if (s.isNullOrEmpty()) { h.toast("Aucune palette partagée enregistrée"); return@setItems }
                    e.checkpoint()
                    e.project.palette.clear()
                    e.project.palette.addAll(s.split(',').mapNotNull { it.toIntOrNull() })
                    e.notifyChanged()
                    h.toast("Palette partagée chargée")
                }
            }.show()
    }

    // ------------------------------------------------------------------ Vectorisation

    /**
     * Calque automatique : l'application redessine l'image en vectoriel (aplats + contours).
     * `existing` = calque image déjà présent ; sinon nouvelle image (`enc` = données encodées).
     * `onManual` (nouvelle image) : propose aussi le papier calque à dessiner soi-même.
     */
    fun autoTrace(bmp: android.graphics.Bitmap, enc: String?, existing: Layer?, onManual: (() -> Unit)? = null) {
        var mode = AutoTrace.Mode.COLORS_LINES
        var manual = false
        var detail = 1
        var width = 3
        var thr = 110
        val (scroll, b) = box()
        b.addView(note("L'application redessine l'image toute seule en dessin vectoriel : aplats de couleur et contours, modifiables et animables. Idéal : personnage sur fond clair et uni."))
        b.addView(label("Résultat"))
        val choices: List<Any> = AutoTrace.Mode.values().toList() + (if (onManual != null) listOf<Any>("manuel") else emptyList())
        b.addView(radios(choices, mode as Any, { if (it is AutoTrace.Mode) it.label else "Papier calque seulement (je dessine moi-même)" }) {
            if (it is AutoTrace.Mode) { mode = it; manual = false } else manual = true
        })
        b.addView(label("Niveau de détail"))
        b.addView(radios(listOf(0, 1, 2), 1, { listOf("Simple", "Normal", "Fin")[it] }, horizontal = true) { detail = it })
        b.addView(slider("Épaisseur des contours", 1, 12, width) { width = it })
        b.addView(slider("Seuil de noir (mode traits sombres)", 30, 220, thr) { thr = it })
        val useColor = CheckBox(a).apply { text = "Contours dans la couleur active (sinon noir)" }
        val removeBg = CheckBox(a).apply { text = "Retirer le fond uni"; isChecked = true }
        val keep = CheckBox(a).apply { text = "Garder l'image dessous (estompée, jamais exportée)"; isChecked = true }
        b.addView(useColor); b.addView(removeBg); b.addView(keep)
        AlertDialog.Builder(a).setTitle("🪄 Calque automatique").setView(scroll)
            .setPositiveButton("Calquer") { _, _ ->
                if (manual) { onManual?.invoke(); return@setPositiveButton }
                h.toast("Calque automatique en cours…")
                val p = e.project
                val rect = if (existing != null) Renderer().layerImageRect(existing, bmp, p, RectF()) else Renderer().imageRect(bmp, p, RectF())
                val st = AutoTrace.Settings(mode, detail, width.toFloat(),
                    if (useColor.isChecked) e.color or (0xFF shl 24) else 0xFF1B1B24.toInt(), thr, removeBg.isChecked)
                val keepModel = keep.isChecked
                Thread {
                    val strokes = runCatching { AutoTrace.trace(bmp, rect, st) }.getOrNull()
                    a.runOnUiThread {
                        if (strokes.isNullOrEmpty()) { h.toast("Rien à calquer : essayez un autre mode ou plus de détail"); return@runOnUiThread }
                        if (existing != null) e.autoTraceLayer(existing, strokes, keepModel)
                        else if (enc != null) e.addAutoTraced(bmp, enc, strokes, keepModel)
                        h.toast("Calque terminé : ${strokes.size} formes vectorielles sur « ${e.layer?.name} »")
                    }
                }.start()
            }
            .setNegativeButton("Annuler", null).show()
    }

    // ------------------------------------------------------------------ Gomme couleur

    /** Tolérance de la gomme couleur : 0 = couleur exacte, plus haut = nuances proches aussi. */
    fun showColorTolerance() {
        var t = e.colorTolerance
        val (scroll, b) = box()
        b.addView(note("0 : seulement la couleur exacte. 30 à 60 : la couleur et ses nuances proches (conseillé pour une photo ou une image JPEG). " +
            "Plus haut : des couleurs de plus en plus différentes sont aussi effacées."))
        b.addView(slider("Tolérance", 0, 160, t) { t = it })
        AlertDialog.Builder(a).setTitle("🧽 Gomme couleur").setView(scroll)
            .setPositiveButton("OK") { _, _ -> e.colorTolerance = t; e.notifyChanged() }
            .setNegativeButton("Annuler", null).show()
    }

    // ------------------------------------------------------------------ Rig automatique

    /** Personnage animable depuis une image : découpage, articulations, yeux, bouche — tout automatique. */
    fun autoRig(bmp: android.graphics.Bitmap, enc: String?, existing: Layer? = null) {
        var detail = 1
        var width = 3
        val (scroll, b) = box()
        b.addView(note("L'application découpe votre personnage en membres articulés (tête, cou, torse, bassin, bras, avant-bras, mains, " +
            "cuisses, jambes, pieds), place les articulations au bon endroit, ajoute des yeux qui clignent et une bouche qui parle. " +
            "Vous n'avez rien à régler."))
        b.addView(label("Pour un bon résultat"))
        b.addView(note("• Personnage entier, debout, de face (ou de trois-quarts)\n• Bras un peu écartés du corps\n• Fond clair et uni (blanc idéalement)"))
        val name = EditText(a).apply { setSingleLine(); setText("Personnage"); hint = "Nom du personnage" }
        b.addView(label("Nom")); b.addView(name)
        b.addView(label("Niveau de détail"))
        b.addView(radios(listOf(0, 1, 2), 1, { listOf("Simple", "Normal", "Fin")[it] }, horizontal = true) { detail = it })
        b.addView(slider("Épaisseur des contours", 1, 12, width) { width = it })
        val keep = CheckBox(a).apply { text = "Garder l'image d'origine dessous (estompée, masquée, jamais exportée)"; isChecked = true }
        b.addView(keep)
        AlertDialog.Builder(a).setTitle("🧍 Personnage animable (rig automatique)").setView(scroll)
            .setPositiveButton("Créer mon personnage") { _, _ ->
                h.toast("Création du personnage… (quelques secondes)")
                val p = e.project
                val opt = com.pixelpro.anim.engine.AutoRig.Options(detail, width.toFloat())
                val nm = name.text.toString().trim().ifEmpty { "Personnage" }
                val keepModel = keep.isChecked
                val data = enc ?: existing?.imageData
                Thread {
                    val res = runCatching { com.pixelpro.anim.engine.AutoRig.build(bmp, p.width, p.height, opt, nm) }.getOrNull()
                    a.runOnUiThread {
                        if (res == null) {
                            AlertDialog.Builder(a).setTitle("Personnage non reconnu")
                                .setMessage("Je n'ai pas réussi à séparer le personnage du fond.\n\nEssayez avec une image où le personnage est entier, " +
                                    "debout, sur un fond clair et uni (blanc), bras un peu écartés.")
                                .setPositiveButton("OK", null).show()
                            return@runOnUiThread
                        }
                        if (existing != null) { existing.visible = false; existing.guide = true; existing.locked = true }
                        e.addRig(res, bmp, data, keepModel)
                        showRigReady(res)
                    }
                }.start()
            }
            .setNegativeButton("Annuler", null).show()
    }

    /** Écran « Votre personnage est prêt » : ce qui a été trouvé et comment l'animer. */
    fun showRigReady(res: com.pixelpro.anim.engine.AutoRig.Result) {
        val msg = StringBuilder()
        msg.append("Trouvé : ").append(res.found.joinToString(", ")).append(".\n")
        for (n in res.notes) msg.append("\n⚠ ").append(n)
        msg.append("\n\nPour le faire bouger, deux façons :\n\n")
        msg.append("1. Animation toute faite : saluer, marcher, sauter, cligner des yeux, parler, danser…\n\n")
        msg.append("2. À la main (mode « Poser », déjà activé) : touchez un bras, une jambe ou la tête et glissez — le membre " +
            "pivote autour de son articulation (points bleus) et la clé est posée. Changez d'image dans la timeline, " +
            "posez une autre attitude : l'application calcule les images entre les deux.\n\n")
        msg.append("Pour déplacer tout le personnage : outil Transfo. › « Déplacer », calque « ${res.root.name} ».")
        AlertDialog.Builder(a).setTitle("✅ Votre personnage est prêt")
            .setMessage(msg.toString())
            .setPositiveButton("Animations toutes faites…") { _, _ -> showRigAnimations(res.root) }
            .setNeutralButton("Exemple : il salue") { _, _ ->
                val anims = listOf(com.pixelpro.anim.engine.RigAnimations.Anim.WAVE, com.pixelpro.anim.engine.RigAnimations.Anim.BLINK,
                    com.pixelpro.anim.engine.RigAnimations.Anim.TALK)
                val members = com.pixelpro.anim.engine.RigAnimations.members(e.project, res.root)
                val ok = com.pixelpro.anim.engine.RigAnimations.available(members)
                e.applyRigAnimations(res.root, anims.filter { it in ok })
                h.toast("Animation posée : lecture…")
                h.play()
            }
            .setNegativeButton("Je le pose moi-même", null).show()
    }

    /** Animations prêtes à l'emploi pour le personnage (cocher une ou plusieurs : elles se jouent ensemble). */
    fun showRigAnimations(root0: Layer? = null) {
        val roots = e.characterRoots()
        val root = root0 ?: roots.firstOrNull()
        val members = com.pixelpro.anim.engine.RigAnimations.members(e.project, root)
        val list = com.pixelpro.anim.engine.RigAnimations.available(members)
        if (list.isEmpty() || members.none { it.name == "Torse" || it.name == "Tête" }) {
            AlertDialog.Builder(a).setTitle("Animations toutes faites")
                .setMessage("Aucun personnage animable dans ce projet.\n\nCréez-en un : Menu ⋮ › « Personnage animable depuis une image ».")
                .setPositiveButton("OK", null).show()
            return
        }
        val checked = BooleanArray(list.size)
        val names = list.map { "${it.icon}  ${it.label} — ${it.hint}" }.toTypedArray()
        val who = if (root != null) " · ${root.name.removePrefix("🧍 ")}" else ""
        AlertDialog.Builder(a).setTitle("🎬 Animations toutes faites$who")
            .setMultiChoiceItems(names, checked) { _, i, v -> checked[i] = v }
            .setPositiveButton("Appliquer") { _, _ ->
                val sel = list.filterIndexed { i, _ -> checked[i] }
                if (sel.isEmpty()) { h.toast("Cochez au moins une animation (plusieurs se combinent : saluer + parler + cligner…)"); return@setPositiveButton }
                val start = e.frame
                val end = e.applyRigAnimations(root, sel)
                h.toast("Animation posée des images ${start + 1} à ${end + 1} : lecture…")
                h.play()
            }
            .setNeutralButton("Remettre au repos") { _, _ ->
                e.resetRig(root)
                h.toast("Personnage remis au repos (clés supprimées) — annulable")
            }
            .setNegativeButton("Fermer", null).show()
    }

    // ------------------------------------------------------------------ Son

    /** Piste à remplacer au prochain import (-1 = nouvelle piste). */
    var pendingReplace = -1

    /** Gestion des pistes son (voix, musique, bruitages). */
    fun showAudio(onImport: () -> Unit) {
        val tracks = e.project.audioTracks
        if (tracks.isEmpty()) { pendingReplace = -1; onImport(); return }
        val items = tracks.mapIndexed { i, t -> (if (i == 0) "🎙 " else "🎵 ") + "${t.name} · ${t.durationMs / 1000f} s · ${(t.volume * 100).roundToInt()} %" } +
            listOf("＋  Ajouter une piste (musique, bruitage…)", "🎵  Exporter le mixage en WAV")
        AlertDialog.Builder(a).setTitle("🔊 Pistes son (la 1re sert au lip-sync)")
            .setItems(items.toTypedArray()) { _, w ->
                when {
                    w < tracks.size -> showTrack(w, onImport)
                    w == tracks.size -> { pendingReplace = -1; onImport() }
                    else -> h.toast("Menu › Exporter le son en WAV")
                }
            }.setNegativeButton("Fermer", null).show()
    }

    fun showTrack(i: Int, onImport: () -> Unit) {
        val clip = e.project.audioTracks.getOrNull(i) ?: return
        val (scroll, b) = box()
        e.checkpoint()
        val c = e.project.audioTracks[i]
        b.addView(note("${clip.name} · ${clip.durationMs / 1000f} s"))
        b.addView(slider("Décalage (images)", -e.project.fps * 20, e.project.fps * 20, c.offsetFrame) { c.offsetFrame = it; e.notifyChanged() })
        b.addView(slider("Volume", 0, 200, (c.volume * 100).roundToInt(), { "$it %" }) { c.volume = it / 100f })
        b.addView(row(
            button("Remplacer…") { pendingReplace = i; onImport() },
            button("Supprimer la piste") { e.project.audioTracks.removeAt(i); e.notifyChanged(); h.toast("Piste retirée") },
        ))
        b.addView(note("Toutes les pistes sont lues ensemble et mixées dans l'export MP4 / WAV."))
        AlertDialog.Builder(a).setTitle("Piste ${i + 1}").setView(scroll)
            .setPositiveButton("OK", null)
            .setNegativeButton("Annuler") { _, _ -> e.undo() }
            .setCancelable(false).show()
    }

    /** Import d'un fichier audio (thread de fond) : analyse de la forme d'onde puis ajout (ou remplacement) de piste. */
    fun importAudio(uri: Uri, displayName: String) {
        h.toast("Analyse du son…")
        val replace = pendingReplace
        pendingReplace = -1
        Thread {
            try {
                val bytes = a.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Fichier illisible")
                if (bytes.size > 25 * 1024 * 1024) error("Fichier trop lourd (25 Mo maximum)")
                val tmp = File(a.cacheDir, "audio_import")
                tmp.writeBytes(bytes)
                val an = AudioTools.analyze(tmp)
                val mime = a.contentResolver.getType(uri) ?: "audio/mpeg"
                val clip = AudioClip(displayName, mime, android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP), an.durationMs, an.peaks)
                a.runOnUiThread {
                    if (replace in e.project.audioTracks.indices) {
                        e.checkpoint(); e.project.audioTracks[replace] = clip; e.notifyChanged()
                    } else e.addAudioTrack(clip)
                    h.toast("Son ajouté (${an.durationMs / 1000} s) — appui long sur la piste dans la timeline pour la régler")
                }
            } catch (ex: Exception) {
                a.runOnUiThread {
                    AlertDialog.Builder(a).setTitle("Import du son impossible").setMessage(ex.message ?: ex.toString()).setPositiveButton("OK", null).show()
                }
            }
        }.start()
    }

    // ------------------------------------------------------------------ Rig : contrôleurs, limites, rapport

    fun showControllers() {
        val l = e.layer ?: return
        if (l.bones.isEmpty()) { h.toast("Ce calque n'a pas de squelette"); return }
        val (scroll, b) = box()
        b.addView(note("Chaque curseur pilote plusieurs os et pose une clé sur l'image ${e.frame + 1}. Les limites anatomiques restent appliquées."))
        e.checkpoint()
        l.controllers.forEachIndexed { i, c ->
            val cur = c.targets.entries.firstOrNull()?.let { (bi, t) -> if (t != 0f) (l.boneAnglesAt(e.frame).getOrElse(bi) { 0f } / t).coerceIn(0f, 1f) else 0f } ?: 0f
            b.addView(slider(c.name, 0, 100, (cur * 100).roundToInt(), { "$it %" }) { v -> e.applyController(i, v / 100f) })
        }
        b.addView(button("＋ Créer un contrôleur à partir de la pose actuelle") {
            askName("Nom du contrôleur", "Pose ${l.controllers.size + 1}") { n -> if (e.controllerFromPose(n.ifBlank { "Pose" })) h.toast("Contrôleur créé") else h.toast("Posez d'abord des os (pose différente du repos)") }
        })
        AlertDialog.Builder(a).setTitle("🎚 Contrôleurs de pose — ${l.name}").setView(scroll)
            .setPositiveButton("OK", null)
            .setNegativeButton("Annuler") { _, _ -> e.undo() }
            .setCancelable(false).show()
    }

    fun showLimits() {
        val l = e.layer ?: return
        if (l.bones.isEmpty()) { h.toast("Ce calque n'a pas de squelette"); return }
        val (scroll, b) = box()
        e.checkpoint()
        b.addView(CheckBox(a).apply {
            text = "Limites anatomiques actives"
            isChecked = l.limitsOn
            setOnCheckedChangeListener { _, c -> l.limitsOn = c; e.notifyChanged() }
        })
        b.addView(button("↺ Rétablir les limites anatomiques par défaut") {
            for (i in l.bones.indices) {
                val bn = l.bones[i]
                val (lo, hi) = com.pixelpro.anim.engine.Anatomy.limitsFor(bn.name, bn.angle)
                l.bones[i] = bn.copy(minA = lo, maxA = hi)
            }
            h.toast("Limites rétablies (rouvrez pour voir les valeurs)")
        })
        b.addView(note("Angles relatifs à la pose de repos. Exemple : coude 0° → 150° de flexion, jamais à l'envers."))
        for (i in l.bones.indices) {
            val bn = l.bones[i]
            b.addView(label(bn.name.ifEmpty { "Os ${i + 1}" }))
            b.addView(slider("Minimum", -180, 0, bn.minA.roundToInt(), { "$it°" }) { v -> l.bones[i] = l.bones[i].copy(minA = v.toFloat()) })
            b.addView(slider("Maximum", 0, 180, bn.maxA.roundToInt(), { "$it°" }) { v -> l.bones[i] = l.bones[i].copy(maxA = v.toFloat()) })
        }
        AlertDialog.Builder(a).setTitle("📏 Limites anatomiques — ${l.name}").setView(scroll)
            .setPositiveButton("OK") { _, _ ->
                // Les clés existantes sont ramenées dans les nouvelles limites
                for (k in l.boneKeys.keys.toList()) l.boneKeys[k] = l.clampAngles(l.boneKeys[k]!!)
                e.notifyChanged()
            }
            .setNegativeButton("Annuler") { _, _ -> e.undo() }
            .setCancelable(false).show()
    }

    // ------------------------------------------------------------------ Pinceaux personnalisés

    private val brushPrefs get() = a.getSharedPreferences("pixelpro_anim", Activity.MODE_PRIVATE)

    private fun loadPresets(): org.json.JSONArray = runCatching { org.json.JSONArray(brushPrefs.getString("brush_presets", "[]")) }.getOrDefault(org.json.JSONArray())

    /** Éditeur de courbe d'accélération : deux poignées déplaçables (comme une « Function View » simplifiée). */
    @android.annotation.SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    class CurveView(ctx: android.content.Context, private val v: FloatArray) : View(ctx) {
        private val d = ctx.resources.displayMetrics.density
        private val grid = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0x2214213D; style = android.graphics.Paint.Style.STROKE; strokeWidth = d }
        private val curve = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT; style = android.graphics.Paint.Style.STROKE; strokeWidth = 3 * d }
        private val handle = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F6FEB.toInt() }
        private var drag = -1
        private val pad get() = 18 * d
        private fun sx(x: Float) = pad + x * (width - 2 * pad)
        private fun sy(y: Float) = height - pad - y * (height - 2 * pad) * 0.8f - (height - 2 * pad) * 0.1f
        override fun onDraw(c: android.graphics.Canvas) {
            c.drawColor(0xFFF3F6FB.toInt())
            c.drawRect(sx(0f), sy(1f), sx(1f), sy(0f), grid)
            val path = android.graphics.Path()
            path.moveTo(sx(0f), sy(0f))
            for (i in 1..40) { val t = i / 40f; path.lineTo(sx(t), sy(com.pixelpro.anim.model.cubicBezier(v[0], v[1], v[2], v[3], t))) }
            c.drawPath(path, curve)
            c.drawLine(sx(0f), sy(0f), sx(v[0]), sy(v[1]), grid)
            c.drawLine(sx(1f), sy(1f), sx(v[2]), sy(v[3]), grid)
            c.drawCircle(sx(v[0]), sy(v[1]), 9 * d, handle)
            c.drawCircle(sx(v[2]), sy(v[3]), 9 * d, handle)
        }
        override fun onTouchEvent(ev: android.view.MotionEvent): Boolean {
            parent?.requestDisallowInterceptTouchEvent(true)
            val x = ((ev.x - pad) / (width - 2 * pad)).coerceIn(0f, 1f)
            val y = ((height - pad - ev.y - (height - 2 * pad) * 0.1f) / ((height - 2 * pad) * 0.8f)).coerceIn(-0.5f, 1.5f)
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> drag = if (kotlin.math.hypot(ev.x - sx(v[0]), ev.y - sy(v[1])) < kotlin.math.hypot(ev.x - sx(v[2]), ev.y - sy(v[3]))) 0 else 2
                android.view.MotionEvent.ACTION_MOVE -> if (drag >= 0) { v[drag] = x; v[drag + 1] = y; invalidate() }
                else -> drag = -1
            }
            return true
        }
    }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val ACCENT = 0xFF1F6FEB.toInt()
        private const val TEXT = 0xFF172033.toInt()
        private const val DIM = 0xFF6B7689.toInt()
    }
}
