package com.pixelpro.anim.export

import com.pixelpro.anim.model.Project
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Noms des fichiers exportés à partir d'un modèle, par exemple « {projet}_{date}_{heure} ».
 * Balises : {projet} {date} {heure} {format} {ips} {duree} {num}.
 */
object FileNames {
    const val DEFAULT = "{projet}_{date}_{heure}"

    val TAGS = linkedMapOf(
        "{projet}" to "nom du projet",
        "{date}" to "date (20261211)",
        "{heure}" to "heure (143205)",
        "{format}" to "format (16x9, 9x16, 1x1 ou 1920x1080)",
        "{ips}" to "cadence (12ips)",
        "{duree}" to "durée en secondes (2s)",
        "{num}" to "numéro d'export du projet (001, 002…)",
    )

    /** Modèles proposés : libellé → modèle. */
    val PRESETS = linkedMapOf(
        "Projet + date et heure (par défaut)" to DEFAULT,
        "Projet + format + date" to "{projet}_{format}_{date}",
        "Projet + version numérotée" to "{projet}_v{num}",
        "Date d'abord (classement chronologique)" to "{date}_{projet}",
    )

    fun ratio(w: Int, h: Int): String {
        fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
        val g = gcd(w, h).coerceAtLeast(1)
        val a = w / g; val b = h / g
        return if (a <= 32 && b <= 32) "${a}x$b" else "${w}x$h"
    }

    /** Nom de fichier (sans extension) ; caractères interdits remplacés, jamais vide. */
    fun format(template: String, p: Project, num: Int = 1, now: Date = Date()): String {
        val t = template.ifBlank { DEFAULT }
        var s = t
            .replace("{projet}", p.name.trim().ifEmpty { "Sans titre" })
            .replace("{date}", SimpleDateFormat("yyyyMMdd", Locale.FRANCE).format(now))
            .replace("{heure}", SimpleDateFormat("HHmmss", Locale.FRANCE).format(now))
            .replace("{format}", ratio(p.width, p.height))
            .replace("{ips}", "${p.fps}ips")
            .replace("{duree}", "${(p.frameCount + p.fps - 1) / p.fps.coerceAtLeast(1)}s")
            .replace("{num}", "%03d".format(num))
        s = s.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").replace(' ', '_').trim('_', '.').take(80)
        return s.ifEmpty { "export" }
    }
}
