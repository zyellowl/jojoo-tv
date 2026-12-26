package dev.aquiles.airplayandroidtv

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

class AvSyncTest {
    @Before fun reset() = AvSync.reset()

    @Test fun tracksAnHourOfClockMismatchAndNoisyHeadReadings() {
        repeat(180_000) {
            val now = 2_000_000_000L + it * 20_000_000L
            val remote = 1_700_000_000_000_000_000L + it * 20_004_000L
            val output = now + 85_000_000L
            val jitter = ((it % 5) - 2) * 2_000_000L
            AvSync.audio(remote, output + jitter, now)
            assertTrue(abs(AvSync.mapToLocalPlaybackNs(remote, now) - output) < 5_000_000L)
        }
    }

    @Test fun missingTimestampsSilenceAndNewSessionsStayBounded() {
        val now = 8_000_000_000L
        assertEquals(now, AvSync.mapToLocalPlaybackNs(0, now))
        AvSync.audio(now, now + 125_000_000, now)
        assertEquals(now + 125_000_000, AvSync.mapToLocalPlaybackNs(now, now))
        assertEquals(now + 60_000_000, AvSync.mapToLocalPlaybackNs(9_000_000, now))
        assertEquals(now + 1_060_000_000, AvSync.mapToLocalPlaybackNs(10_000_000, now + 1_000_000_000))
        AvSync.reset()
        assertEquals(now + 60_000_000, AvSync.mapToLocalPlaybackNs(now, now))
    }

    @Test fun partialWritesResumeAtFirstUnwrittenSample() {
        val pcm = PendingPcm(48000, 4)
        val accepted = mutableListOf<Pair<Long, Long>>()
        val data = ByteArray(3840) { it.toByte() }
        assertTrue(pcm.offer(data, 2_000_000_000))
        val positions = mutableListOf<Int>()
        for (size in listOf(0, 1920, 0, 1920)) {
            assertTrue(pcm.drain({ bytes, start, left ->
                assertSame(data, bytes)
                assertEquals(data.size, start + left)
                positions += start
                size
            }) { time, frame -> accepted += time to frame })
        }
        assertEquals(listOf(0, 0, 1920, 1920), positions)
        assertEquals(listOf(2_000_000_000L to 0L, 2_010_000_000L to 480L), accepted)
        assertEquals(960L, pcm.writtenFrames)
        pcm.reset()
        assertEquals(0L, pcm.writtenFrames)
        assertFalse(pcm.offer(ByteArray(38404), 0))
        assertTrue(pcm.offer(data, 0))
        assertFalse(pcm.drain({ _, _, _ -> -6 }) { _, _ -> fail() })
    }
}
