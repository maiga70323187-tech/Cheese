package com.pixelpro.anim.engine

import com.pixelpro.anim.model.Interp
import com.pixelpro.anim.model.Layer
import com.pixelpro.anim.model.Project
import com.pixelpro.anim.model.Transform
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Animations prêtes à l'emploi pour un personnage riggé (rig automatique ou pantin) :
 * on reconnaît les membres par leur nom (Bras G, Cuisse D, Tête, Yeux, Bouche…) et on pose des clés.
 * Les clés sont relatives à la pose de départ ; elles respectent les limites anatomiques.
 */
object RigAnimations {

    enum class Anim(val icon: String, val label: String, val hint: String, val frames: Int) {
        WAVE("👋", "Saluer", "Lève le bras et fait coucou", 24),
        WALK("🚶", "Marcher sur place", "Pas alternés, bras qui balancent, corps qui rebondit", 24),
        JUMP("🦘", "Sauter", "Élan, saut bras en l'air, réception amortie", 24),
        BREATHE("😌", "Respirer", "Pose de repos vivante : le torse se gonfle doucement", 24),
        BLINK("😉", "Cligner des yeux", "Un clignement naturel", 24),
        NOD("🙂", "Hocher la tête (oui)", "Deux hochements de tête", 24),
        TILT("🤔", "Pencher la tête", "La tête penche d'un côté puis revient", 24),
        TALK("🗣", "Parler", "La bouche enchaîne des formes de parole (bla-bla)", 24),
        DANCE("💃", "Danser", "Balancement du corps, bras en l'air", 24),
    }

    /** Membres d'un personnage : la racine et tous ses descendants, sinon tout le projet (pantin). */
    fun members(p: Project, root: Layer?): List<Layer> {
        if (root == null) return p.layers.toList()
        return p.layers.filter { it === root || p.isDescendant(it, root) }
    }

    /** Animations possibles pour ces membres (selon les parties présentes). */
    fun available(layers: List<Layer>): List<Anim> {
        fun has(n: String) = layers.any { it.name == n }
        return Anim.values().filter { a ->
            when (a) {
                Anim.WAVE -> has("Bras G") || has("Bras D")
                Anim.WALK -> has("Cuisse G") && has("Cuisse D")
                Anim.JUMP -> true
                Anim.BREATHE -> has("Torse")
                Anim.BLINK -> layers.any { it.name == "Yeux" && it.pool().any { d -> d.name == "fermés" } }
                Anim.NOD, Anim.TILT -> has("Tête")
                Anim.TALK -> layers.any { it.name == "Bouche" && it.pool().size >= 4 }
                Anim.DANCE -> has("Torse") && (has("Bras G") || has("Bras D"))
            }
        }
    }

    /** Durée de l'animation en images pour la cadence du projet. */
    fun length(a: Anim, fps: Int) = (a.frames * fps / 12f).roundToInt().coerceAtLeast(2)

    /**
     * Pose les clés de l'animation à partir de l'image `start` (les clés existantes de ces membres
     * dans l'intervalle sont remplacées). @return la dernière image utilisée.
     */
    fun apply(p: Project, layers: List<Layer>, a: Anim, start: Int): Int {
        val k = p.fps / 12f
        fun f(n: Int) = start + (n * k).roundToInt()
        val end = f(a.frames)
        fun L(n: String) = layers.firstOrNull { it.name == n && !it.locked }
        val root = layers.firstOrNull { it.characterRoot } ?: L("Bassin")
        // Taille du personnage (pour les sauts, rebonds) : étendue des pivots
        val ys = layers.mapNotNull { it.pivotY }
        val size = if (ys.size >= 2) (ys.max() - ys.min()) * 1.15f else p.height * 0.6f

        val touched = HashSet<Layer>()
        fun clear(l: Layer) { if (touched.add(l)) l.transforms.subMap(start, true, end, true).clear() }
        val base = HashMap<Layer, Transform>()
        fun b(l: Layer) = base.getOrPut(l) { l.transformAt(start) }
        /** Clé relative à la pose de départ. */
        fun key(l: Layer?, n: Int, rot: Float = 0f, dx: Float = 0f, dy: Float = 0f, sx: Float = 1f, sy: Float = 1f, interp: Interp = Interp.EASE) {
            l ?: return
            val t0 = b(l)
            clear(l)
            l.transforms[f(n)] = l.clampRotation(t0.copy(
                rotation = t0.rotation + rot, tx = t0.tx + dx, ty = t0.ty + dy, sx = t0.sx * sx, sy = t0.sy * sy, interp = interp,
            ))
        }
        // Côté qui salue : G (à droite de l'écran) si présent, sinon D (rotations en miroir)
        val sideG = L("Bras G") != null
        val sg = if (sideG) 1f else -1f
        val sfx = if (sideG) "G" else "D"
        when (a) {
            Anim.WAVE -> {
                val arm = L("Bras $sfx"); val fore = L("Avant-bras $sfx"); val hand = L("Main $sfx")
                // Bras sur le côté, avant-bras dressé qui balance (la main ne passe pas devant le visage)
                for ((n, r) in listOf(0 to 0f, 5 to -110f, 19 to -110f, 24 to 0f)) key(arm, n, r * sg)
                for ((n, r) in listOf(0 to 0f, 5 to -25f, 8 to -45f, 11 to -8f, 14 to -45f, 17 to -8f, 19 to -25f, 24 to 0f)) key(fore, n, r * sg)
                for ((n, r) in listOf(0 to 0f, 5 to 10f, 8 to -15f, 11 to 15f, 14 to -15f, 17 to 15f, 24 to 0f)) key(hand, n, r * sg)
                key(L("Tête"), 0); key(L("Tête"), 8, 5f * sg); key(L("Tête"), 20, 5f * sg); key(L("Tête"), 24)
            }
            Anim.WALK -> {
                val lift = 0.14f
                for (c in 0..1) {
                    val o = c * 12
                    key(L("Cuisse D"), o); key(L("Cuisse D"), o + 3, sy = 1f - lift); key(L("Cuisse D"), o + 6)
                    key(L("Cuisse G"), o + 6); key(L("Cuisse G"), o + 9, sy = 1f - lift); key(L("Cuisse G"), o + 12)
                    key(L("Pied D"), o + 3, rot = 12f); key(L("Pied D"), o + 6)
                    key(L("Pied G"), o + 9, rot = -12f); key(L("Pied G"), o + 12)
                    // Bras opposés à la jambe qui se lève
                    key(L("Bras G"), o, 0f); key(L("Bras G"), o + 3, -10f); key(L("Bras G"), o + 9, 8f); key(L("Bras G"), o + 12, 0f)
                    key(L("Bras D"), o, 0f); key(L("Bras D"), o + 3, -8f); key(L("Bras D"), o + 9, 10f); key(L("Bras D"), o + 12, 0f)
                    key(L("Torse"), o); key(L("Torse"), o + 3, 2.5f); key(L("Torse"), o + 9, -2.5f); key(L("Torse"), o + 12)
                    key(L("Bassin"), o); key(L("Bassin"), o + 3, dy = -size * 0.012f); key(L("Bassin"), o + 6)
                    key(L("Bassin"), o + 9, dy = -size * 0.012f); key(L("Bassin"), o + 12)
                }
            }
            Anim.JUMP -> {
                val r = root
                key(r, 0); key(r, 4, sx = 1.04f, sy = 0.88f); key(r, 7, dy = -size * 0.18f, sx = 0.96f, sy = 1.06f, interp = Interp.EASE_OUT)
                key(r, 10, dy = -size * 0.24f, interp = Interp.EASE_IN); key(r, 14, sx = 1.06f, sy = 0.88f); key(r, 18); key(r, 24)
                // s = sens « vers l'extérieur » : G (à droite de l'écran) tourne en négatif, D en positif
                for ((side, s) in listOf("G" to -1f, "D" to 1f)) {
                    val arm = L("Bras $side")
                    key(arm, 0); key(arm, 4, -20f * s); key(arm, 9, 110f * s); key(arm, 14, 10f * s); key(arm, 18); key(arm, 24)
                    val th = L("Cuisse $side"); val sh = L("Jambe $side")
                    key(th, 0); key(th, 9, 12f * s); key(th, 13); key(th, 24)
                    key(sh, 0); key(sh, 9, 25f * s); key(sh, 13); key(sh, 24)
                }
            }
            Anim.BREATHE -> {
                val t = L("Torse")
                key(t, 0); key(t, 12, sy = 1.03f, sx = 1.01f); key(t, 24)
                key(L("Bras G"), 0); key(L("Bras G"), 12, -2f); key(L("Bras G"), 24)
                key(L("Bras D"), 0); key(L("Bras D"), 12, 2f); key(L("Bras D"), 24)
                key(L("Tête"), 0); key(L("Tête"), 12, 1.5f); key(L("Tête"), 24)
            }
            Anim.BLINK -> {
                val eyes = layers.firstOrNull { it.name == "Yeux" } ?: return start
                val open = eyes.pool().firstOrNull { it.name == "ouverts" } ?: eyes.drawingAt(start) ?: return start
                val closed = eyes.pool().firstOrNull { it.name == "fermés" } ?: return start
                eyes.drawings.subMap(start, true, end, true).clear()
                eyes.drawings[start] = open
                eyes.drawings[f(10)] = closed
                eyes.drawings[f(10) + max(2, (2 * k).roundToInt())] = open
                eyes.drawings.putIfAbsent(end, open)
            }
            Anim.NOD -> {
                val h = L("Tête")
                for (c in 0..1) { key(h, c * 10); key(h, c * 10 + 4, dy = size * 0.012f, sy = 0.95f) }
                key(h, 20); key(h, 24)
            }
            Anim.TILT -> {
                val h = L("Tête")
                key(h, 0); key(h, 6, 14f); key(h, 18, 14f); key(h, 24)
                key(L("Cou"), 0); key(L("Cou"), 6, 4f); key(L("Cou"), 18, 4f); key(L("Cou"), 24)
            }
            Anim.TALK -> {
                val m = layers.firstOrNull { it.name == "Bouche" } ?: return start
                val pool = m.pool()
                fun d(n: String) = pool.firstOrNull { it.name == n }
                val rest = d("X") ?: m.drawingAt(start) ?: return start
                m.drawings.subMap(start, true, end, true).clear()
                val seq = listOf("C", "D", "B", "E", "A", "D", "C", "F", "D", "B", "X")
                val step = max(2, (2 * k).roundToInt())
                var fr = start
                for (n in seq) { m.drawings[fr] = d(n) ?: rest; fr += step }
                m.drawings[minOf(fr, end)] = rest
            }
            Anim.DANCE -> {
                val t = L("Torse"); val bs = L("Bassin")
                for (c in 0..1) {
                    val o = c * 12
                    key(bs, o); key(bs, o + 3, 6f, dy = -size * 0.01f); key(bs, o + 6); key(bs, o + 9, -6f, dy = -size * 0.01f); key(bs, o + 12)
                    key(t, o); key(t, o + 3, -8f); key(t, o + 6); key(t, o + 9, 8f); key(t, o + 12)
                    key(L("Bras G"), o, -130f); key(L("Bras G"), o + 6, -100f); key(L("Bras G"), o + 12, -130f)
                    key(L("Bras D"), o, 130f); key(L("Bras D"), o + 6, 100f); key(L("Bras D"), o + 12, 130f)
                    key(L("Avant-bras G"), o, -20f); key(L("Avant-bras G"), o + 6, -50f); key(L("Avant-bras G"), o + 12, -20f)
                    key(L("Avant-bras D"), o, 20f); key(L("Avant-bras D"), o + 6, 50f); key(L("Avant-bras D"), o + 12, 20f)
                    key(L("Tête"), o); key(L("Tête"), o + 3, 6f); key(L("Tête"), o + 9, -6f); key(L("Tête"), o + 12)
                }
                for (n in listOf("Bras G", "Bras D", "Avant-bras G", "Avant-bras D")) key(L(n), 24)
            }
        }
        if (end >= p.frameCount) p.frameCount = end + 1
        return end
    }

    /** Remet le personnage au repos : supprime clés de transformation et expositions des membres. */
    fun reset(layers: List<Layer>) {
        for (l in layers) {
            if (l.locked) continue
            l.transforms.clear()
            if (l.name == "Yeux" || l.name == "Bouche") {
                val first = l.drawings.firstEntry()?.value
                l.drawings.clear()
                if (first != null) l.drawings[0] = first
            }
        }
    }
}
