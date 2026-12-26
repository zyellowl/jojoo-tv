package cc.jojoo.tv

import org.junit.Assert.*
import org.junit.Test

class OutputClockTest {
    private val clock = OutputClock()
    private val origin = 100_000_000L

    private fun read(base: Long, offset: Long = 0, age: Long = 20_000L): Long {
        val now = origin + base
        val frames = (base + offset - age) * 48_000 / 1_000_000
        clock.sample(now, base, now - age, frames, 48_000)
        return clock.positionUs(now, base)
    }

    private fun lock() {
        repeat(5) { read(1_000_000L + it * 100_000) }
        assertFalse(clock.correcting)
    }

    @Test fun outputStallsBetweenSlowTimestampPolls() {
        lock()
        val start = 1_945_000_000L
        // The device reports 280 ms of additional latency for ten seconds.
        var previous = read(start - 100_000)
        for (i in 0..99) {
            val base = start + i * 100_000
            val out = read(base, -280_000)
            assertTrue(out >= previous)
            assertEquals(i >= 2, clock.correcting)
            if (i >= 4) assertEquals(base - 280_000, out)
            previous = out
        }
        // Media3's next poll has caught up. No second correction.
        val now = origin + start + 10_000_000
        val base = start + 10_000_000 - 280_000
        clock.sample(now, base, now, base * 48_000 / 1_000_000, 48_000)
        assertEquals(base, clock.positionUs(now, base))
        assertFalse(clock.correcting)
    }

    @Test fun ignoresUnconfirmedJumpsAndInvalidClocks() {
        lock()
        val start = 10_800_000_000L
        for (i in 0..19) {
            val t = start + i * 100_000L
            val out = when (i % 5) {
                0, 1 -> read(t, 250_000)
                2 -> read(t, 250_000, 500_000)
                3 -> read(t, -100_000)
                else -> read(t, 700_000)
            }
            assertEquals(t, out)
            assertFalse(clock.correcting)
        }
    }

    @Test fun needsInitialAgreementAndReleasesMissingClock() {
        repeat(8) { read(100_000_000L + it * 100_000, -180_000) }
        assertFalse(clock.correcting)
        clock.reset()
        lock()
        repeat(6) { read(2_000_000L + it * 100_000, 180_000) }
        assertTrue(clock.correcting)
        assertEquals(2_730_000, clock.positionUs(origin + 2_550_000, 2_550_000))
        assertEquals(3_100_000, clock.positionUs(origin + 3_100_000, 3_100_000))
        assertFalse(clock.correcting)
        clock.reset()
        assertEquals(1000, clock.positionUs(origin + 1000, 1000))
    }

    @Test fun threeHoursWithRepeatedDelaysAndSmallJitter() {
        repeat(108_000) { i ->
            val time = (i + 1) * 100_000L
            val phase = i % 18_000
            val delay = if (phase in 17_880..17_979) -250_000 else 0
            val out = read(time, delay + (i % 5 - 2) * 1_000L)
            if (phase in 17_885..17_979 || delay == 0) {
                assertEquals(time + delay.toDouble(), out.toDouble(), 2_100.0)
            }
        }
    }

    @Test fun pauseKeepsCalibrationButNeverUsesOldSamplesOrDelay() {
        lock()
        repeat(5) { read(2_000_000L + it * 100_000, -180_000) }
        assertTrue(clock.correcting)
        clock.pause()
        assertFalse(clock.correcting)
        repeat(3) {
            read(2_500_000L + it * 100_000, -250_000)
            assertEquals(it == 2, clock.correcting)
        }
        clock.reset()
        repeat(5) { read(1_000_000L + it * 100_000, -250_000) }
        assertFalse(clock.correcting)
    }
}
