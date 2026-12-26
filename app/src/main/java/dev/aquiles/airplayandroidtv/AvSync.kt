package dev.aquiles.airplayandroidtv

import kotlin.math.abs

/** jojoo: map sender NTP to the monotonic output clock, including driver backlog. */
object AvSync {
    private var videoOffset: Long? = null
    private var audioOffset: Long? = null
    private var sampledAt = 0L

    @Synchronized
    fun audio(remoteNs: Long, audibleNs: Long, now: Long) {
        if (remoteNs <= 0 || audibleNs - now !in -50_000_000L..600_000_000L) return
        val measured = audibleNs - remoteNs
        val previous = audioOffset
        // Follow slow clock drift without transferring playback-head quantization
        // to every frame. A new epoch replaces the old estimate immediately.
        audioOffset = if (previous == null || now - sampledAt !in 0..500_000_000L ||
            abs(measured - previous) > 250_000_000L) measured
        else previous + ((measured - previous) / 8).coerceIn(-3_000_000L, 3_000_000L)
        sampledAt = now
    }

    @Synchronized
    fun mapToLocalPlaybackNs(remoteNs: Long, now: Long = System.nanoTime()): Long {
        if (remoteNs <= 0) return now
        val offset = audioOffset
        if (offset != null && now - sampledAt in 0..500_000_000L) {
            val target = remoteNs + offset
            if (target - now in -500_000_000L..350_000_000L) {
                videoOffset = offset
                return target
            }
        }
        // Video-only sessions, missing audio or unrelated sender time bases.
        val target = videoOffset?.let { remoteNs + it }
        if (target != null && target - now in -100_000_000L..180_000_000L) return target
        videoOffset = now + 60_000_000L - remoteNs
        return now + 60_000_000L
    }

    @Synchronized
    fun reset() {
        videoOffset = null
        audioOffset = null
        sampledAt = 0L
    }
}

/** Preserve unwritten PCM across non-blocking calls on the shared receiver thread. */
internal class PendingPcm(val rate: Int, val frameBytes: Int) {
    private class Chunk(val data: ByteArray, val timeNs: Long, var start: Int = 0)
    private val queue = ArrayDeque<Chunk>()
    private var bytes = 0
    var writtenFrames = 0L
        private set

    fun reset() {
        queue.clear()
        bytes = 0
        writtenFrames = 0L
    }

    fun offer(data: ByteArray, timeNs: Long): Boolean {
        if (bytes + data.size > rate * frameBytes / 5) return false
        queue.addLast(Chunk(data, timeNs))
        bytes += data.size
        return true
    }

    fun drain(write: (ByteArray, Int, Int) -> Int, accepted: (Long, Long) -> Unit): Boolean {
        while (queue.isNotEmpty()) {
            val chunk = queue.first()
            val remaining = chunk.data.size - chunk.start
            val n = write(chunk.data, chunk.start, remaining)
            if (n == 0) break
            if (n !in 1..remaining || n % frameBytes != 0) return false
            if (chunk.timeNs > 0) {
                accepted(chunk.timeNs + (chunk.start / frameBytes) * 1_000_000_000L / rate, writtenFrames)
            }
            writtenFrames += n / frameBytes
            bytes -= n
            chunk.start += n
            if (n < remaining) break
            queue.removeFirst()
        }
        return true
    }
}
