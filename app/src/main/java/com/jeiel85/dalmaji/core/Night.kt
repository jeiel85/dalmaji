package com.jeiel85.dalmaji.core

import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/** A moon in the jar: how full it is ([tier] 0 is the thinnest sliver), where its middle is, and how it moves. Lengths are in widths of the jar, y grows downwards. */
class Moon(val tier: Int, var x: Float, var y: Float, var vx: Float = 0f, var vy: Float = 0f) {
    /** How far it has rolled, in radians. */
    var turn = 0f
    internal var px = x
    internal var py = y
    internal var gone = false
    /** Steps since it came into the jar. */
    internal var age = 0
    /** How much of its size it has: a moon that has just come of two starts as small as they were and fills out in a moment, so that it shoves nothing away. */
    internal var grown = 1f
    val r get() = Night.RADIUS[tier] * grown
}

/** Something that happened in a step, for the screen to show and sound: [MET] two moons became one, [FULL] that one is a full moon, [BURST] two full moons went up as stars, [SWEPT] a cloud took a moon along. */
class Event(val kind: Int, val tier: Int, val x: Float, val y: Float) { companion object { const val MET = 0; const val FULL = 1; const val BURST = 2; const val SWEPT = 3 } }

/**
 * Night [number]: a jar one wide and [TALL] high into which moons are dropped. Two moons that are as full as each other become one that is fuller when they touch;
 * two full moons go up as stars. When moons lie still above the [BRIM] for a while, a cloud takes the upper ones along, so the jar never ends the night.
 * Which moons come is set by the number of the night, the same for everyone. [saved] is an earlier [save].
 */
class Night(val number: Int, saved: String = "") {
    private val all = ArrayList<Moon>()
    val moons: List<Moon> get() = all
    /** How many moons have been dropped; this also tells which come next. */
    var dropped = 0; private set
    /** How many full moons were made. */
    var full = 0; private set
    /** The fullest moon made so far, as a tier. */
    var best = 0; private set
    /** How often the cloud came. */
    var swept = 0; private set
    /** Steps to wait before the next moon may be dropped. */
    private var wait = 0
    private var over = 0

    val next get() = coming(dropped)
    val after get() = coming(dropped + 1)
    val ready get() = wait == 0
    /** Whether nothing moves any more. */
    val still get() = all.all { it.vx * it.vx + it.vy * it.vy < .0004f }

    init { if (!restore(saved)) { all.clear(); dropped = 0; full = 0; best = 0; swept = 0 } }

    /** The tier of the moon that is dropped as the [n]th: one of the four thinnest, thin ones more often. */
    private fun coming(n: Int) = Random(number * 7919L + 53 + n * 104729L).nextInt(10).let { if (it < 4) 0 else if (it < 7) 1 else if (it < 9) 2 else 3 }

    /** Lets the next moon fall from the top at [x] (0 the left wall, 1 the right); false while the one before has not yet got away. */
    fun drop(x: Float): Boolean {
        if (wait > 0 || x.isNaN()) return false
        val tier = next; val r = RADIUS[tier]
        all += Moon(tier, x.coerceIn(r, 1f - r), r)
        dropped++; wait = PAUSE
        return true
    }

    /** Moves everything on by one step of [STEP] seconds and tells what happened. */
    fun step(): List<Event> {
        val events = ArrayList<Event>()
        if (wait > 0) wait--
        for (m in all) {
            m.age++; if (m.grown < 1f) m.grown = minOf(1f, m.grown + GROWTH)
            m.vy += GRAVITY * STEP; m.px = m.x; m.py = m.y; m.x += m.vx * STEP; m.y += m.vy * STEP
        }
        repeat(ROUNDS) {
            for (i in all.indices) for (j in i + 1 until all.size) {
                val a = all[i]; val b = all[j]
                val dx = b.x - a.x; val dy = b.y - a.y; val reach = a.r + b.r
                val d2 = dx * dx + dy * dy
                if (d2 >= reach * reach) continue
                val d = sqrt(d2); val nx = if (d > 1e-6f) dx / d else 0f; val ny = if (d > 1e-6f) dy / d else -1f
                // The heavier of the two gives way less; a moon weighs as its face.
                val wa = b.r * b.r / (a.r * a.r + b.r * b.r); val push = reach - d
                a.x -= nx * push * wa; a.y -= ny * push * wa; b.x += nx * push * (1 - wa); b.y += ny * push * (1 - wa)
            }
            // Walls, floor, and the mouth of the jar: what is pressed upwards stays in, so that nothing is ever out of sight.
            for (m in all) { m.x = m.x.coerceIn(m.r, 1f - m.r); m.y = m.y.coerceIn(m.r, TALL - m.r) }
        }
        for (m in all) {
            m.vx = (m.x - m.px) / STEP * DRAG; m.vy = (m.y - m.py) / STEP * DRAG
            // Moons pressed into each other part gently: no shove is faster than a fall through the whole jar.
            val speed = sqrt(m.vx * m.vx + m.vy * m.vy); if (speed > FASTEST) { m.vx *= FASTEST / speed; m.vy *= FASTEST / speed }
            // On the floor a moon rolls out; anywhere it turns as it goes sideways.
            if (m.y >= TALL - m.r - 1e-4f) m.vx *= .96f
            m.turn += (m.x - m.px) / m.r
        }
        // Moons that are as full as each other and touch become one, each moon once in a step.
        for (i in all.indices) for (j in i + 1 until all.size) {
            val a = all[i]; val b = all[j]
            if (a.gone || b.gone || a.tier != b.tier) continue
            val dx = b.x - a.x; val dy = b.y - a.y; val reach = (a.r + b.r) * 1.01f
            if (dx * dx + dy * dy > reach * reach) continue
            a.gone = true; b.gone = true
            val x = (a.x + b.x) / 2; val y = (a.y + b.y) / 2
            if (a.tier == TOP) events += Event(Event.BURST, TOP, x, y)
            else {
                val tier = a.tier + 1; val r = RADIUS[tier]
                all += Moon(tier, x.coerceIn(r, 1f - r), y.coerceAtMost(TALL - r), (a.vx + b.vx) / 2, (a.vy + b.vy) / 2).also { it.turn = a.turn; it.age = minOf(a.age, b.age); it.grown = RADIUS[a.tier] / r }
                if (tier > best) best = tier
                if (tier == TOP) { full++; events += Event(Event.FULL, tier, x, y) } else events += Event(Event.MET, tier, x, y)
            }
        }
        all.removeAll { it.gone }
        // Moons that lie still above the brim call the cloud; one that has just been let go, or is only falling past, does not.
        over = if (all.any { it.age > PAUSE && it.y - it.r < BRIM && it.vx * it.vx + it.vy * it.vy < .01f }) over + 1 else 0
        if (over > PATIENCE) {
            over = 0; swept++
            for (m in all) if (m.y - m.r < BRIM + REACH) { m.gone = true; events += Event(Event.SWEPT, m.tier, m.x, m.y) }
            all.removeAll { it.gone }
        }
        return events
    }

    /** The night as a line of text: what was counted, then every moon with its tier and place. Moons are kept as lying still. */
    val save get() = "$dropped;$full;$best;$swept" + all.joinToString("") { ";${it.tier},${(it.x * 10000).roundToInt()},${(it.y * 10000).roundToInt()}" }

    private fun restore(saved: String): Boolean {
        if (saved.isEmpty()) return true
        val parts = saved.split(";"); if (parts.size < 4) return false
        val counts = parts.take(4).map { it.toIntOrNull() ?: return false }
        if (counts.any { it < 0 } || counts[2] > TOP || parts.size - 4 > MOST) return false
        for (p in parts.drop(4)) {
            val v = p.split(",").map { it.toIntOrNull() ?: return false }
            if (v.size != 3 || v[0] !in 0..TOP) return false
            val x = v[1] / 10000f; val y = v[2] / 10000f; val r = RADIUS[v[0]]
            // A moon that was still filling out when the night was kept lies nearer a wall than a whole one can: it is moved in, not turned away.
            if (x < 0f || x > 1f || y < 0f || y > TALL) return false
            all += Moon(v[0], x.coerceIn(r, 1f - r), y.coerceIn(r, TALL - r)).also { it.age = PAUSE + 1 }
        }
        dropped = counts[0]; full = counts[1]; best = counts[2]; swept = counts[3]
        return true
    }

    companion object {
        /** How high the jar is, in widths. */
        const val TALL = 1.45f
        /** The tier of a full moon. */
        const val TOP = 8
        /** How big a moon of each tier is. */
        val RADIUS = floatArrayOf(.052f, .066f, .083f, .102f, .124f, .149f, .177f, .208f, .242f)
        /** Moons that stay above this line call the cloud, which takes along all that reach above [BRIM] + [REACH]. */
        const val BRIM = .2f
        const val REACH = .3f
        const val STEP = 1f / 120
        private const val GRAVITY = 3.2f
        private const val DRAG = .992f
        private const val FASTEST = 2.4f
        /** A moon made of two fills out in about a fifth of a second. */
        private const val GROWTH = .01f
        private const val ROUNDS = 8
        /** Steps between two drops, and steps the cloud waits. */
        const val PAUSE = 54
        const val PATIENCE = 300
        /** A save with more moons than could ever lie in the jar is not a save of this game. */
        private const val MOST = 400
    }
}
