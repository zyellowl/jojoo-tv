package cc.jojoo.tv

import kotlin.math.abs

/** Compare PCM time with its source timestamps, independent of network arrival times. */
internal class PcmTimeline {
    private var originUs = Long.MIN_VALUE
    private var frames = 0L
    private var side = 0
    private var count = 0

    fun reset() {
        originUs = Long.MIN_VALUE
        frames = 0
        count = 0
        side = 0
    }

    // Called once per decoded PCM buffer, even when the output only accepts part of it.
    fun submit(ptsUs: Long, frameCount: Int, rate: Int): Boolean {
        if (rate <= 0 || frameCount <= 0 || ptsUs < 0) return false
        if (originUs == Long.MIN_VALUE) originUs = ptsUs
        val errorUs = ptsUs - originUs - frames * 1_000_000 / rate
        val direction = when {
            errorUs >= 65_000 -> 1
            errorUs <= -65_000 -> -1
            else -> 0
        }
        count = if (direction == 0) 0 else if (side == direction) count + 1 else 1
        side = direction
        // Media3 already handles large discontinuities. Follow its new epoch too.
        val rebase = abs(errorUs) > 200_000 || count >= 5
        if (rebase) {
            originUs = ptsUs
            frames = 0
            count = 0
        }
        frames += frameCount
        return rebase && abs(errorUs) <= 200_000
    }
}

/** Only act on sustained same-direction skew. A dropped frame or a seek is not drift. */
internal class VideoDrift {
    private var firstNs = 0L
    private var lastNs = 0L
    private var side = 0
    private var samples = 0

    fun reset() {
        firstNs = 0
        lastNs = 0
        samples = 0
        side = 0
    }

    fun observe(nowNs: Long, skewUs: Long): Boolean {
        if (abs(skewUs) < 150_000 || abs(skewUs) > 3_000_000) {
            reset()
            return false
        }
        val direction = if (skewUs > 0) 1 else -1
        if (side != direction || nowNs - lastNs !in 0..500_000_000L) {
            firstNs = nowNs
            samples = 0
            side = direction
        }
        lastNs = nowNs
        samples++
        if (samples < 12 || nowNs - firstNs < 2_500_000_000L) return false
        reset()
        return true
    }
}
