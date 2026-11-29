package com.pixelpro.anim.engine

import kotlin.math.max
import kotlin.math.min

/**
 * Limites anatomiques de rotation par articulation (degrés, repère écran, sens horaire positif),
 * définies pour le côté G du personnage (à droite de l'écran, vue de face) puis symétrisées pour D.
 * Utilisées pour les os et pour les calques des pantins (cut-out).
 */
object Anatomy {
    private val FINGERS = listOf("Pouce", "Index", "Majeur", "Annulaire", "Auriculaire")

    private fun norm(a: Float): Float { var d = a; while (d > 180f) d -= 360f; while (d <= -180f) d += 360f; return d }

    /**
     * Limites (min, max) relatives au repos, en degrés (repère écran, y vers le bas, sens horaire positif).
     * Les valeurs sont définies pour le côté G (à droite de l'écran) puis symétrisées pour D.
     */
    fun limitsFor(name: String, restAngle: Float): Pair<Float, Float> {
        val side = when { name.endsWith(" G") -> 1; name.endsWith(" D") -> -1; else -> 0 }
        val rest = if (side < 0) norm(180f - restAngle) else norm(restAngle)
        fun abs2rel(lo: Float, hi: Float) = (lo - rest) to (hi - rest)
        val base: Pair<Float, Float> = when {
            name.startsWith("Bassin") -> -30f to 30f
            name.startsWith("Torse") -> -35f to 35f
            name.startsWith("Cou") -> -40f to 40f
            name.startsWith("Tête") -> -35f to 35f
            name.startsWith("Mâchoire") -> -12f to 12f
            name.startsWith("Sourcil") -> -15f to 15f
            name.startsWith("Mèche") -> -40f to 40f
            name.startsWith("Cheveux") -> -35f to 35f
            name.startsWith("Clavicule") -> -25f to 20f
            name.startsWith("Bras") -> abs2rel(-115f, 100f)          // de bras levé au-dessus de la tête à bras le long du corps
            name.startsWith("Avant-bras") -> -150f to 5f              // flexion du coude jusqu'à 150°, pas d'hyperextension
            name.startsWith("Main") -> -70f to 70f
            name.startsWith("Pouce") -> -45f to 45f
            FINGERS.any { name.startsWith(it) } -> -95f to 10f        // phalanges : flexion vers la paume
            name.startsWith("Cuisse") -> abs2rel(20f, 115f)           // écart de jambe ≈ 70°, pas de croisement excessif
            name.startsWith("Jambe") -> -5f to 140f                    // flexion du genou
            name.startsWith("Pied") -> -35f to 45f
            name.startsWith("Orteils") -> -30f to 45f
            else -> -180f to 180f
        }
        var (lo, hi) = if (side < 0) -base.second to -base.first else base
        if (lo > hi) { val t = lo; lo = hi; hi = t }
        return min(lo, 0f) to max(hi, 0f)
    }

}
