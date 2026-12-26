package cc.jojoo.tv

import org.junit.Assert.*
import org.junit.Test

class MediaTimingTest {
    @Test fun hourOfPcmWithRoundingAndJitter() {
        val timeline = PcmTimeline()
        repeat(156_000) {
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
}
