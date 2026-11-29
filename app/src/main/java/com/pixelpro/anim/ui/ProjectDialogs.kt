package com.pixelpro.anim.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import com.pixelpro.anim.model.Project
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Réglages saisis dans le dialogue « Nouveau projet » / « Paramètres du projet ». */
data class ProjectSettings(
    val name: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val frames: Int,
    val background: Int,
) {
    fun newProject(): Project = Project.createDefault(name, width, height, fps).also {
        it.frameCount = frames
        it.background = background
    }
}

object ProjectDialogs {

    data class Format(val label: String, val short: String, val w: Int, val h: Int)

    val FORMATS = listOf(
        Format("Paysage 16:9 · 1920×1080 (YouTube, TV)", "YouTube 16:9", 1920, 1080),
        Format("Vertical 9:16 · 1080×1920 (Reels, TikTok, Statut)", "Reels 9:16", 1080, 1920),
        Format("Carré 1:1 · 1080×1080", "Carré 1:1", 1080, 1080),
        Format("Portrait 4:5 · 1080×1350 (Facebook, Instagram)", "Post 4:5", 1080, 1350),
        Format("HD 720p · 1280×720 (léger)", "HD 720p", 1280, 720),
        Format("4K UHD 16:9 · 3840×2160 (export selon l'appareil)", "4K", 3840, 2160),
    )
    val FPS = listOf(8, 12, 24, 25, 30)
    val BACKGROUNDS = listOf(
        "Blanc" to Color.WHITE,
        "Noir" to Color.BLACK,
        "Gris clair" to 0xFFE0E0E0.toInt(),
        "Vert d'incrustation (chroma key)" to 0xFF00B140.toInt(),
        "Bleu d'incrustation (chroma key)" to 0xFF0047BB.toInt(),
    )

    fun defaultName(): String =
        "Animation " + SimpleDateFormat("dd-MM HH'h'mm", Locale.FRANCE).format(Date())

    /** Nom lisible du rapport d'image (16:9, 9:16…) ou chaîne vide. */
    fun ratioLabel(w: Int, h: Int): String {
        if (w <= 0 || h <= 0) return ""
        val r = w.toFloat() / h
        return listOf(16f / 9 to "16:9", 9f / 16 to "9:16", 1f to "1:1", 4f / 5 to "4:5", 4f / 3 to "4:3")
            .firstOrNull { kotlin.math.abs(it.first - r) < 0.02f }?.second ?: ""
    }

    /**
     * @param existing null = création d'un nouveau projet (avec saisie du nom).
     */
    fun show(a: Activity, existing: Project?, onDone: (ProjectSettings) -> Unit) {
        val isNew = existing == null
        val dp = a.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).roundToInt()
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(22), px(8), px(22), px(8))
        }
        val scroll = ScrollView(a).apply { addView(box) }
        fun label(t: String) = TextView(a).apply {
            text = t; setTextColor(0xFFF5A623.toInt()); textSize = 13f; setPadding(0, px(12), 0, px(4))
        }

        var nameEdit: EditText? = null
        if (isNew) {
            box.addView(label("Nom du projet"))
            nameEdit = EditText(a).apply { setSingleLine(); setText(defaultName()); selectAll() }
            box.addView(nameEdit)
        }

        box.addView(label("Format"))
        val rgFormat = RadioGroup(a)
        FORMATS.forEachIndexed { i, f -> rgFormat.addView(RadioButton(a).apply { id = 1000 + i; text = f.label }) }
        val cur = existing?.let { p -> FORMATS.indexOfFirst { it.w == p.width && it.h == p.height } } ?: 0
        if (existing != null && cur < 0) {
            rgFormat.addView(RadioButton(a).apply { id = 1999; text = "Actuel · ${existing.width}×${existing.height}" })
        }
        rgFormat.check(if (cur >= 0) 1000 + cur else 1999)
        box.addView(rgFormat)

        box.addView(label("Cadence (images par seconde)"))
        val rgFps = RadioGroup(a).apply { orientation = RadioGroup.HORIZONTAL }
        FPS.forEachIndexed { i, f -> rgFps.addView(RadioButton(a).apply { id = 2000 + i; text = "$f  " }) }
        val curFps = FPS.indexOf(existing?.fps ?: 12)
        rgFps.check(2000 + (if (curFps >= 0) curFps else 1))
        box.addView(rgFps)
        box.addView(TextView(a).apply {
            setTextColor(0xFF9AA0AA.toInt()); textSize = 11f
            text = "12 i/s = animation « en deux » classique, fluide et économe en dessins. 24/25 i/s = cinéma / TV."
        })

        box.addView(label("Durée (nombre d'images)"))
        val framesEdit = EditText(a).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((existing?.frameCount ?: 24).toString())
        }
        box.addView(framesEdit)

        box.addView(label("Couleur de fond"))
        val rgBg = RadioGroup(a)
        BACKGROUNDS.forEachIndexed { i, b -> rgBg.addView(RadioButton(a).apply { id = 3000 + i; text = b.first }) }
        val curBg = existing?.let { p -> BACKGROUNDS.indexOfFirst { it.second == p.background } } ?: 0
        rgBg.check(3000 + (if (curBg >= 0) curBg else 0))
        box.addView(rgBg)

        AlertDialog.Builder(a)
            .setTitle(if (isNew) "Nouveau projet" else "Paramètres du projet")
            .setView(scroll)
            .setPositiveButton(if (isNew) "Créer" else "Appliquer") { _, _ ->
                val fi = rgFormat.checkedRadioButtonId
                val (w, h) = if (fi in 1000 until 1000 + FORMATS.size) FORMATS[fi - 1000].let { it.w to it.h }
                else (existing?.width ?: 1920) to (existing?.height ?: 1080)
                onDone(
                    ProjectSettings(
                        name = nameEdit?.text?.toString()?.trim()?.ifEmpty { null } ?: existing?.name ?: defaultName(),
                        width = w,
                        height = h,
                        fps = FPS.getOrElse(rgFps.checkedRadioButtonId - 2000) { 12 },
                        frames = framesEdit.text.toString().toIntOrNull()?.coerceIn(1, 20000) ?: 24,
                        background = BACKGROUNDS.getOrElse(rgBg.checkedRadioButtonId - 3000) { BACKGROUNDS[0] }.second,
                    )
                )
            }
            .setNegativeButton("Annuler", null)
            .show()
    }
}
