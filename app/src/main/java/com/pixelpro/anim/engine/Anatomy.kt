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
            name.startsWith("Jambe") -> -140f to 5f                    // flexion du genou vers l'extérieur (vue de face)
            name.startsWith("Pied") -> -35f to 45f
            name.startsWith("Orteils") -> -30f to 45f
            else -> -180f to 180f
        }
        var (lo, hi) = if (side < 0) -base.second to -base.first else base
        if (lo > hi) { val t = lo; lo = hi; hi = t }
        return min(lo, 0f) to max(hi, 0f)
    }


    /** Contrôleurs de pose par défaut pour un squelette aux noms anatomiques. */
    fun defaultControllers(bones: List<com.pixelpro.anim.model.Bone>): List<com.pixelpro.anim.model.PoseController> {
        val idx = bones.withIndex().associate { it.value.name to it.index }
        fun flex(b: com.pixelpro.anim.model.Bone, k: Float) = (if (kotlin.math.abs(b.minA) > kotlin.math.abs(b.maxA)) b.minA else b.maxA) * k
        val out = ArrayList<com.pixelpro.anim.model.PoseController>()
        for (s in listOf("G", "D")) {
            idx["Bras $s"]?.let { val b = bones[it]; out.add(com.pixelpro.anim.model.PoseController("Lever le bras $s", mapOf(it to (if (s == "G") b.minA else b.maxA) * 0.7f))) }
            idx["Avant-bras $s"]?.let { out.add(com.pixelpro.anim.model.PoseController("Plier le coude $s", mapOf(it to flex(bones[it], 0.8f)))) }
            idx["Jambe $s"]?.let { out.add(com.pixelpro.anim.model.PoseController("Plier le genou $s", mapOf(it to flex(bones[it], 0.6f)))) }
            idx["Cuisse $s"]?.let { val b = bones[it]; out.add(com.pixelpro.anim.model.PoseController("Écarter la jambe $s", mapOf(it to (if (s == "G") b.minA else b.maxA) * 0.6f))) }
        }
        idx["Tête"]?.let { out.add(com.pixelpro.anim.model.PoseController("Pencher la tête", mapOf(it to 25f))) }
        val torso = listOfNotNull(idx["Torse haut"]?.let { it to 15f }, idx["Torse bas"]?.let { it to 10f })
        if (torso.isNotEmpty()) out.add(com.pixelpro.anim.model.PoseController("Pencher le buste", torso.toMap()))
        return out
    }
}
