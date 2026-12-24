package com.jeiel85.dalmaji

import com.jeiel85.dalmaji.core.Event
import com.jeiel85.dalmaji.core.Moon
import com.jeiel85.dalmaji.core.Night
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class CoreTest {
    private val floor = Night.TALL
    private fun r(tier: Int) = Night.RADIUS[tier]
    /** A night whose next moon is of tier [next], with [moons] (tier, x, y) lying in the jar. */
    private fun night(next: Int, vararg moons: Triple<Int, Float, Float>, counts: String = "0;0;0"): Night {
        val n = (0..400).first { Night(1, "$it;0;0;0").next == next }
        return Night(1, "$n;$counts" + moons.joinToString("") { ";${it.first},${(it.second * 10000).toInt()},${(it.third * 10000).toInt()}" })
    }
    private fun Night.run(steps: Int): List<Event> = ArrayList<Event>().also { all -> repeat(steps) { all += step() } }
    private fun Night.sound() {
        for (m in moons) {
            assertFalse(m.x.isNaN() || m.y.isNaN())
            assertTrue("x ${m.x} of tier ${m.tier}", m.x >= m.r - .001f && m.x <= 1f - m.r + .001f); assertTrue("y ${m.y}", m.y <= floor - m.r + .001f && m.y >= m.r - .001f)
        }
    }
    /** How far the two moons that lie deepest in each other do, as a part of the smaller one's radius. */
    private fun Night.deepest() = moons.indices.maxOfOrNull { i -> (i + 1 until moons.size).maxOfOrNull { j ->
        val a = moons[i]; val b = moons[j]; (a.r + b.r - sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y))) / minOf(a.r, b.r) } ?: 0f } ?: 0f
    private fun weight(tier: Int) = 1L shl tier

    @Test fun `a moon let go falls to the floor of the jar and lies still there`() {
        val n = Night(1); val tier = n.next
        assertTrue(n.ready); assertTrue(n.drop(.5f)); assertFalse(n.ready); assertFalse(n.drop(.5f)); assertEquals(1, n.dropped)
        assertEquals(r(tier), n.moons[0].y, 1e-6f)
        n.run(20); assertTrue(n.moons[0].y > r(tier) + .005f); assertFalse(n.still)
        n.run(700)
        assertEquals(1, n.moons.size); assertEquals(floor - r(tier), n.moons[0].y, .002f); assertEquals(.5f, n.moons[0].x, .002f); assertTrue(n.still); assertTrue(n.ready)
        // Let go beside the jar, it comes down along the wall; a place that is no number lets nothing go.
        assertTrue(n.drop(-3f)); assertEquals(r(n.moons[1].tier), n.moons[1].x, 1e-6f); assertFalse(n.drop(Float.NaN))
        n.run(Night.PAUSE); assertFalse(n.drop(Float.NaN)); assertTrue(n.drop(9f)); assertEquals(1f - n.moons.last().r, n.moons.last().x, 1e-6f)
    }

    @Test fun `two moons as full as each other become one that is fuller, where they met`() {
        val n = night(2, Triple(2, .4f, floor - r(2)))
        n.drop(.4f); val events = n.run(600)
        assertEquals(listOf(Event.MET), events.map { it.kind }); assertEquals(3, events[0].tier); assertEquals(.4f, events[0].x, .01f)
        assertEquals(1, n.moons.size); assertEquals(3, n.moons[0].tier); assertEquals(3, n.best); assertEquals(0, n.full)
        assertEquals(floor - r(3), n.moons[0].y, .003f); assertEquals(.4f, n.moons[0].x, .02f); assertTrue(n.still)
        // The new moon starts as small as the two were and fills out in a moment, so that it shoves nothing away.
        val m = night(2, Triple(2, .4f, floor - r(2))); m.drop(.4f)
        while (m.moons.size == 2) m.step()
        assertEquals(r(2), m.moons[0].r, .003f); m.run(40); assertEquals(r(3), m.moons[0].r, 1e-6f)
    }

    @Test fun `moons that are not as full as each other only lie against each other`() {
        val n = night(1, Triple(2, .3f, floor - r(2)), Triple(3, .62f, floor - r(3)), Triple(0, .9f, floor - r(0)))
        n.drop(.45f); val events = n.run(900)
        assertTrue(events.isEmpty()); assertEquals(listOf(0, 1, 2, 3), n.moons.map { it.tier }.sorted())
        n.sound(); assertTrue("deepest ${n.deepest()}", n.deepest() < .04f); assertTrue(n.still)
        // The one that was let go lies on the two it fell between, or on the floor beside them; it is not hanging in the air.
        val fell = n.moons.first { it.tier == 1 }
        assertTrue(fell.y > floor - .3f)
    }

    @Test fun `one meeting can lead to the next`() {
        // A sliver lies beside a moon one fuller; a second sliver on the first makes a moon that is at once as full as its neighbour.
        val n = night(0, Triple(1, .478f, floor - r(1)), Triple(0, .6f, floor - r(0)))
        n.run(200); assertEquals(2, n.moons.size)
        n.drop(.6f); val events = n.run(700)
        assertEquals(listOf(Event.MET, Event.MET), events.map { it.kind }); assertEquals(listOf(1, 2), events.map { it.tier })
        assertEquals(1, n.moons.size); assertEquals(2, n.moons[0].tier); assertEquals(2, n.best); n.sound()
    }

    @Test fun `the fullest meeting makes a full moon, and two full moons go up as stars`() {
        val top = Night.TOP
        val n = night(0, Triple(top - 1, .5f, floor - r(top - 1)), Triple(top - 1, .5f, .5f))
        val made = n.run(600)
        assertEquals(listOf(Event.FULL), made.map { it.kind }); assertEquals(1, n.full); assertEquals(top, n.best); assertEquals(listOf(top), n.moons.map { it.tier })
        val two = night(0, Triple(top, .5f, floor - r(top)), Triple(top, .5f, .4f), counts = "2;$top;0")
        val burst = two.run(600)
        assertEquals(listOf(Event.BURST), burst.map { it.kind }); assertTrue(two.moons.isEmpty()); assertEquals(2, two.full); assertEquals(top, two.best)
    }

    @Test fun `no moon is lost or made of nothing, and the cloud takes the upper moons when the jar stays too full`() {
        val random = kotlin.random.Random(11); val n = Night(3)
        var let = 0L; var away = 0L; var clouds = 0; var worst = 0f
        repeat(420) {
            while (!n.ready) for (e in n.step()) if (e.kind == Event.SWEPT) away += weight(e.tier) else if (e.kind == Event.BURST) away += 2 * weight(Night.TOP)
            let += weight(n.next); assertTrue(n.drop(random.nextFloat()))
            repeat(70) {
                val before = n.swept; val events = n.step()
                for (e in events) if (e.kind == Event.SWEPT) away += weight(e.tier) else if (e.kind == Event.BURST) away += 2 * weight(Night.TOP)
                if (n.swept > before) {
                    clouds++
                    // The cloud takes every moon that reaches above its line and no other.
                    assertTrue(events.filter { it.kind == Event.SWEPT }.all { it.y - r(it.tier) < Night.BRIM + Night.REACH })
                    assertTrue(n.moons.all { it.y - it.r >= Night.BRIM + Night.REACH })
                }
            }
            n.sound(); assertEquals(let, away + n.moons.sumOf { weight(it.tier) }); assertTrue(n.moons.size < 90)
            // However full the jar, its save is one that comes back.
            assertEquals(n.moons.size, Night(3, n.save).moons.size)
            worst = maxOf(worst, n.deepest())
        }
        assertTrue("the cloud never came", clouds > 0); assertEquals(clouds, n.swept); assertEquals(420, n.dropped)
        // Pressed together in a full jar the moons give a little, but they never lie in each other.
        assertTrue("deepest $worst", worst < .35f)
    }

    @Test fun `a night is the same every time, and its moons come thin`() {
        fun play(number: Int): Night { val n = Night(number); val random = kotlin.random.Random(4); repeat(60) { while (!n.ready) n.step(); n.drop(random.nextFloat()); n.run(40) }; return n }
        assertEquals(play(5).save, play(5).save); assertNotEquals(play(5).save, play(6).save)
        val coming = (0 until 300).map { Night(2, "$it;0;0;0").next }
        assertEquals(setOf(0, 1, 2, 3), coming.toSet()); assertTrue(coming.count { it == 0 } > coming.count { it == 3 } * 2)
        assertEquals(Night(2, "7;0;0;0").after, Night(2, "8;0;0;0").next)
        assertNotEquals((0 until 40).map { Night(1, "$it;0;0;0").next }, (0 until 40).map { Night(2, "$it;0;0;0").next })
    }

    @Test fun `a night comes back from its save with every moon in place, and a save that is not one starts a new night`() {
        val n = Night(4); val random = kotlin.random.Random(9)
        repeat(45) { while (!n.ready) n.step(); n.drop(random.nextFloat()); n.run(60) }
        n.run(600); assertTrue(n.moons.size > 3)
        val back = Night(4, n.save)
        assertEquals(n.save, back.save); assertEquals(n.dropped, back.dropped); assertEquals(n.next, back.next); assertEquals(n.best, back.best); assertTrue(back.still)
        // Laid back as they lay, the moons stay about where they are.
        val before = back.moons.map { it.x to it.y }; val events = back.run(300)
        assertTrue(events.none { it.kind == Event.SWEPT })
        if (events.isEmpty()) back.moons.zip(before).forEach { (m, was) -> assertTrue(abs(m.x - was.first) < .03f && abs(m.y - was.second) < .03f) }
        for (bad in listOf("x", "1;2", "1;2;3", "-1;0;0;0", "0;0;9;0", "0;0;0;0;9,5000,5000", "0;0;0;0;0,99999,5000", "0;0;0;0;0,-1,5000", "0;0;0;0;0,5000", "0;0;0;0;0,5000,99999", "0;0;0;0;0,5000,-1", "0;0;0;0;a,b,c", "0;0;0;0;")) {
            val fresh = Night(4, bad); assertEquals("save $bad", 0, fresh.dropped); assertTrue(fresh.moons.isEmpty()); assertEquals(0, fresh.full)
        }
        assertEquals("3;1;8;2", Night(4, "3;1;8;2").save)
        // A moon kept while it lay nearer the floor or a wall than a whole one can is moved in, and the night is not lost.
        val low = Night(4, "5;0;2;0;2,100,14400"); assertEquals(1, low.moons.size); assertEquals(r(2), low.moons[0].x, 1e-5f); assertEquals(floor - r(2), low.moons[0].y, 1e-5f); assertEquals(5, low.dropped)
    }
}
