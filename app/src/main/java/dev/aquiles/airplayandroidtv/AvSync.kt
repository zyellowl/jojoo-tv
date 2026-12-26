package dev.aquiles.airplayandroidtv

import kotlin.math.abs

/** jojoo: map sender NTP to the monotonic output clock, including driver backlog. */
object AvSync {
    private var videoOffset: Long? = null
    private var audioOffset: Long? = null
    private var sampledAt = 0L
    private var candidate = 0L
    private var candidateCount = 0
    private var candidateNs = 0L

    @Synchronized
    fun audio(remoteNs: Long, audibleNs: Long, now: Long) {
        if (remoteNs <= 0 || audibleNs - now !in -50_000_000L..600_000_000L) return
        val measured = audibleNs - remoteNs
        val previous = audioOffset
        // Filter head quantization continuously. One bad driver timestamp must
        // not jump the picture. Several consistent readings confirm a new epoch.
        audioOffset = when {
            previous == null || now - sampledAt !in 0..500_000_000L -> measured
            abs(measured - previous) <= 75_000_000L ->
                previous + ((measured - previous) / 8).coerceIn(-3_000_000L, 3_000_000L)
            else -> {
                if (now - candidateNs !in 0..100_000_000L || abs(measured - candidate) > 35_000_000L) {
                    candidateCount = 0
                }
                candidateNs = now
                candidate = measured
                if (++candidateCount < 4) return
                measured
            }
        }
        candidateCount = 0
        sampledAt = now
    }

    @Synchronized
    fun mapToLocalPlaybackNs(remoteNs: Long, now: Long = System.nanoTime()): Long {
        if (remoteNs <= 0) return now
        val offset = audioOffset
        if (offset != null && now - sampledAt in 0..500_000_000L) {
            val target = remoteNs + offset
            if (target - now in -500_000_000L..600_000_000L) {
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
        candidateCount = 0
        candidateNs = 0
    }
}

/** Project the time of the first frame in the accepted write. Some TV drivers
 * keep returning old timestamps, or briefly report the previous track after a flush.
 * Use the playback head if the timestamp would imply an impossible queue length. */
internal fun outputTimeNs(
    now: Long, written: Long, rate: Int, stampNs: Long?, stampFrames: Long,
    playbackHead: () -> Int
): Long? {
    if (rate <= 0) return null
    if (stampNs != null && now - stampNs in -50_000_000L..250_000_000L &&
        stampFrames in 0..written && written - stampFrames <= rate) {
        val output = stampNs + (written - stampFrames) * 1_000_000_000L / rate
        if (output - now in -50_000_000L..600_000_000L) return output
    }
    // AudioTrack exposes the low 32 bits. Modular subtraction also covers
    // drivers that pass through the signed boundary during a long stream.
    val queued = (written - playbackHead().toLong()) and 0xffff_ffffL
    if (queued * 10 > rate * 6L) return null
    return now + queued * 1_000_000_000L / rate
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
