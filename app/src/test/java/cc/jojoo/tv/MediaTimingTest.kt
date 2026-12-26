package cc.jojoo.tv

import org.junit.Assert.*
import org.junit.Test

class MediaTimingTest {
    @Test fun threeHoursOfPcmWithRoundingAndJitter() {
        val timeline = PcmTimeline()
        repeat(466_000) {
            val pts = 1_000_000L + it * 1024_000_000L / 44100 + (it % 3) * 4000
            assertFalse(timeline.submit(pts, 1024, 44100))
        }
    }

    @Test fun rebaseOncePerPersistentGapInEitherDirection() {
        for (gap in listOf(128_000, -128_000)) {
            val timeline = PcmTimeline()
            repeat(100) {
                val pts = 1_000_000L + it * 10_000L + if (it >= 30) gap else 0
                assertEquals(it == 34, timeline.submit(pts, 480, 48000))
            }
        }
    }

    @Test fun ignoreSingleSpikesSeeksAndNativeDiscontinuities() {
        val timeline = PcmTimeline()
        repeat(100) {
            if (it == 30) timeline.reset()
            val pts = it * 10_000L + when {
                it == 5 -> 90_000
                it >= 60 -> 5_000_000
                it >= 30 -> 120_000
                else -> 0
            }
            assertFalse(timeline.submit(pts, 480, 48000))
        }
    }

    @Test fun onlyContinuousSameDirectionVideoSkewTriggersRecovery() {
        val drift = VideoDrift()
        repeat(100) {
            assertFalse(drift.observe(it * 100_000_000L, if (it % 2 == 0) 180_000 else -180_000))
        }
        repeat(20) { assertFalse(drift.observe(11_000_000_000L + it * 100_000_000L, 180_000)) }
        repeat(26) {
            assertEquals(it == 25, drift.observe(15_000_000_000L + it * 100_000_000L, 180_000))
        }
        drift.reset()
        repeat(100) { assertFalse(drift.observe(20_000_000_000L + it * 100_000_000L, 80_000)) }
    }

    @Test fun threeHoursOfGradualDriftInBothDirections() {
        for (ppm in listOf(-200, 200)) {
            val timeline = PcmTimeline()
            var last = 0L
            var corrections = 0
            repeat(1_080_000) {
                val elapsed = it * 10_000L
                val skew = elapsed * ppm / 1_000_000L
                assertTrue(kotlin.math.abs(skew - last) < 46_000L)
                if (timeline.submit(elapsed + skew, 480, 48000)) {
                    corrections++
                    last = skew
                }
            }
            assertTrue(corrections in 46..48)
        }
    }

    @Test fun recoveryRearmsAfterLockAndKeepsCooldownAcrossRetry() {
        val gate = RecoveryWindow()
        val stable = StableSync()
        for (minute in listOf(30, 60, 90, 120, 150, 179)) {
            val start = minute * 60_000L
            assertTrue(gate.tryRecover(start))
            gate.defer(start + 100)
            assertFalse(gate.tryRecover(start + 10_000))
            assertTrue(gate.tryRecover(start + 60_000))
            assertFalse(gate.tryRecover(start + 120_000))
            stable.reset()
            val now = (start + 120_000) * 1_000_000L
            repeat(151) {
                assertEquals(it == 150, stable.observe(now + it * 100_000_000L, 30_000))
            }
            gate.stable()
        }
        gate.reset()
        gate.defer(0)
        assertFalse(gate.tryRecover(4999))
        assertTrue(gate.tryRecover(5000))
    }

    @Test fun noFalseRearmAcrossMissingOrUnstableSamples() {
        val stable = StableSync()
        repeat(300) {
            val t = it * 100_000_000L + if (it > 150) 5_000_000_000L else 0L
            assertFalse(stable.observe(t, if (it == 100) 80_000 else 10_000))
        }
    }
}
