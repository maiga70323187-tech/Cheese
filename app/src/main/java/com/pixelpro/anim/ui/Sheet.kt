package com.pixelpro.anim.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import kotlin.math.roundToInt

/** Couleurs et formes de la direction artistique « PixelPro » (sombre, plat, un seul accent). */
object Theme {
    const val BG = 0xFFE8EEF7.toInt()          // fond bleuté autour de la feuille blanche
    const val BAR = 0xFFFFFFFF.toInt()         // barres blanches
    const val CHIP = 0xFFEEF3FB.toInt()        // boutons neutres
    const val SHEET = 0xFFFFFFFF.toInt()       // panneaux bas
    const val LINE = 0x1A14213D
    const val ACCENT = 0xFF1F6FEB.toInt()      // bleu PixelPro
    const val ACCENT_SOFT = 0xFFDCE8FD.toInt() // bleu très clair (sélections, surlignages)
    const val NAVY = 0xFF14213D.toInt()        // bleu nuit (titres)
    const val ON_ACCENT = 0xFFFFFFFF.toInt()
    const val TEXT = 0xFF172033.toInt()
    const val TEXT_DIM = 0xFF6B7689.toInt()
    const val ICON = 0xFF33405A.toInt()
    const val RIPPLE = 0x221F6FEB

    fun round(color: Int, radiusPx: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radiusPx }
    fun pill(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = 999f }
    fun circle(color: Int, strokePx: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        if (strokePx > 0) setStroke(strokePx, strokeColor)
    }
}

/**
 * Panneau qui monte du bas de l'écran (menu ⋮, actions d'image, outils supplémentaires, exports).
 * Lignes avec icône, interrupteurs, et un grand bouton d'action en bas.
 */
class Sheet(private val a: Activity, title: String? = null, subtitle: String? = null) {
    private val dp = a.resources.displayMetrics.density
    private fun px(v: Float) = (v * dp).roundToInt()
    val dialog = Dialog(a)
    val body = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    private val root = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Theme.SHEET)
            cornerRadii = floatArrayOf(20 * dp, 20 * dp, 20 * dp, 20 * dp, 0f, 0f, 0f, 0f)
        }
        setPadding(0, px(8f), 0, px(12f))
    }

    init {
        // Poignée
        root.addView(View(a).apply { background = Theme.pill(0x3314213D) }, LinearLayout.LayoutParams(px(38f), px(4f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = px(8f)
        })
        if (title != null) root.addView(TextView(a).apply {
            text = title; setTextColor(Theme.NAVY); textSize = 16f; paint.isFakeBoldText = true
            setPadding(px(20f), px(4f), px(20f), if (subtitle == null) px(8f) else 0)
        })
        if (subtitle != null) root.addView(TextView(a).apply {
            text = subtitle; setTextColor(Theme.TEXT_DIM); textSize = 12f
            setPadding(px(20f), px(2f), px(20f), px(8f))
        })
        root.addView(ScrollView(a).apply { addView(body); isVerticalScrollBarEnabled = false },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    /** Ligne d'action : icône + libellé (+ précision grise). */
    fun item(icon: String, label: String, hint: String? = null, close: Boolean = true, action: () -> Unit): Sheet {
        val row = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(20f), px(11f), px(20f), px(11f))
            isClickable = true
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Theme.RIPPLE), null, ColorDrawable(Color.WHITE))
            contentDescription = label
            setOnClickListener { if (close) dialog.dismiss(); action() }
        }
        row.addView(ImageView(a).apply { setImageDrawable(Icons.IconDrawable(icon, Theme.ICON, px(22f))) }, LinearLayout.LayoutParams(px(22f), px(22f)))
        val texts = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16f), 0, 0, 0) }
        texts.addView(TextView(a).apply { text = label; setTextColor(Theme.TEXT); textSize = 14.5f })
        if (hint != null) texts.addView(TextView(a).apply { text = hint; setTextColor(Theme.TEXT_DIM); textSize = 11.5f })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        body.addView(row)
        return this
    }

    /** Ligne avec interrupteur (ex. pelure d'oignon, grille). */
    fun toggle(icon: String, label: String, checked: Boolean, extra: Pair<String, () -> Unit>? = null, onChange: (Boolean) -> Unit): Sheet {
        val row = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(20f), px(6f), px(14f), px(6f))
        }
        row.addView(ImageView(a).apply { setImageDrawable(Icons.IconDrawable(icon, Theme.ICON, px(22f))) }, LinearLayout.LayoutParams(px(22f), px(22f)))
        row.addView(TextView(a).apply { text = label; setTextColor(Theme.TEXT); textSize = 14.5f; setPadding(px(16f), 0, 0, 0) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (extra != null) row.addView(TextView(a).apply {
            text = extra.first; setTextColor(Theme.ACCENT); textSize = 12.5f
            setPadding(px(10f), px(8f), px(10f), px(8f))
            isClickable = true
            setOnClickListener { dialog.dismiss(); extra.second() }
        })
        @Suppress("DEPRECATION")
        val sw = Switch(a).apply {
            isChecked = checked
            contentDescription = label
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }
        row.addView(sw)
        body.addView(row)
        return this
    }

    fun section(title: String): Sheet {
        body.addView(TextView(a).apply {
            text = title.uppercase(); setTextColor(Theme.TEXT_DIM); textSize = 11f; letterSpacing = 0.08f
            setPadding(px(20f), px(14f), px(20f), px(4f))
        })
        return this
    }

    fun view(v: View, lp: LinearLayout.LayoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)): Sheet {
        body.addView(v, lp)
        return this
    }

    /** Grand bouton d'action (couleur d'accent) fixé en bas du panneau. */
    fun primary(label: String, action: () -> Unit): Sheet {
        root.addView(TextView(a).apply {
            text = label.uppercase(); setTextColor(Theme.ON_ACCENT); textSize = 13.5f; paint.isFakeBoldText = true
            letterSpacing = 0.05f
            gravity = Gravity.CENTER
            background = Theme.pill(Theme.ACCENT)
            isClickable = true
            setOnClickListener { dialog.dismiss(); action() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48f)).apply {
            setMargins(px(20f), px(10f), px(20f), px(4f))
        })
        return this
    }

    fun show(): Sheet {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            val dm = a.resources.displayMetrics
            val w = if (dm.widthPixels > dm.heightPixels) (dm.widthPixels * 0.62f).roundToInt() else ViewGroup.LayoutParams.MATCH_PARENT
            setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
            attributes = attributes.apply { dimAmount = 0.45f }
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        // Hauteur maximale : 80 % de l'écran
        root.post {
            val max = (a.resources.displayMetrics.heightPixels * 0.8f).roundToInt()
            if (root.height > max) dialog.window?.setLayout(dialog.window!!.attributes.width, max)
        }
        dialog.show()
        return this
    }
}
