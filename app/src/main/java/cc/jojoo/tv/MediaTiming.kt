package cc.jojoo.tv

import kotlin.math.abs

/** Compare PCM time with its source timestamps, independent of network arrival times. */
internal class PcmTimeline {
    private var originUs = Long.MIN_VALUE
    private var frames = 0L
    private var side = 0
    private var count = 0
    private var offFrames = 0L

    fun reset() {
        originUs = Long.MIN_VALUE
        frames = 0
        count = 0
        offFrames = 0
        side = 0
    }

    // Called once per decoded PCM buffer, even when the output only accepts part of it.
    fun submit(ptsUs: Long, frameCount: Int, rate: Int): Boolean {
        if (rate <= 0 || frameCount <= 0 || ptsUs < 0) return false
        if (originUs == Long.MIN_VALUE) originUs = ptsUs
        val errorUs = ptsUs - originUs - frames * 1_000_000L / rate
        val direction = when {
            errorUs >= 45_000 -> 1
            errorUs <= -45_000 -> -1
            else -> 0
        }
        if (direction != side || direction == 0) offFrames = 0
        if (direction != 0) offFrames += frameCount
        count = if (direction == 0) 0 else if (side == direction) count + 1 else 1
        side = direction
        // Media3 already handles large discontinuities. Follow its new epoch too.
        // Catch gradual drift within roughly one 24 fps frame. Give smaller
        // offsets 250 ms of *decoded audio*, independent of packet sizes.
        val persistent = count >= 5 && (abs(errorUs) >= 65_000 || offFrames * 4 >= rate)
        val rebase = abs(errorUs) > 200_000 || persistent
        if (rebase) {
            originUs = ptsUs
            frames = 0
            offFrames = 0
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


/** Evidence of actual lock, independent of how many seconds the player ran. */
internal class StableSync {
    private var sinceNs = Long.MIN_VALUE
    private var lastNs = 0L

    fun reset() {
        sinceNs = Long.MIN_VALUE
    }

    fun observe(nowNs: Long, skewUs: Long): Boolean {
        if (skewUs !in -75_000L..75_000L) {
            reset()
            return false
        }
        if (sinceNs == Long.MIN_VALUE || nowNs - lastNs !in 0L..500_000_000L) sinceNs = nowNs
        lastNs = nowNs
        return nowNs - sinceNs >= 15_000_000_000L
    }
}

/** Main-thread guard. A successful recovery makes later episodes eligible again. */
internal class RecoveryWindow {
    private var nextMs = 0L
    private var attempts = 0

    fun defer(nowMs: Long) {
        nextMs = maxOf(nextMs, nowMs + 5_000)
    }

    fun tryRecover(nowMs: Long): Boolean {
        if (attempts >= 2 || nowMs < nextMs) return false
        attempts++
        nextMs = nowMs + 60_000
        return true
    }

    fun stable() {
        attempts = 0
    }

    fun reset() {
        attempts = 0
        nextMs = 0
    }
}

/**
 * Cross-check Media3's extrapolated playout clock against a fresh PCM output
 * timestamp. Once the clocks agree, three advancing samples must agree on
 * a new origin before we temporarily follow it. No edits to the audio itself.
 */
internal class OutputClock {
    private var lastStampUs = Long.MIN_VALUE
    private var lastOriginUs = 0L
    private var lastDeltaUs = 0L
    private var confirmedUs = 0L
    private var stableSamples = 0
    private var aligned = false
    private var correctionOriginUs: Long? = null
    private var lastPositionUs = 0L
    val correcting get() = correctionOriginUs != null

    fun reset() {
        aligned = false
        pause()
    }

    // AudioTrack.pause() keeps the same PCM timeline. Discard every old
    // reading, retaining only the fact that this track previously agreed.
    fun pause() {
        lastStampUs = Long.MIN_VALUE
        stableSamples = 0
        correctionOriginUs = null
        lastPositionUs = 0
    }

    fun sample(nowUs: Long, baseUs: Long, stampUs: Long, frames: Long, rate: Int) {
        if (rate <= 0 || frames !in 1..0xffff_ffffL ||
            stampUs <= lastStampUs || nowUs - stampUs !in -50_000..250_000L) {
            stableSamples = 0
            return
        }
        val originUs = frames * 1_000_000L / rate - stampUs
        val deltaUs = originUs + nowUs - baseUs
        if (abs(deltaUs) > 600_000) {
            stableSamples = 0
            return
        }
        if (stableSamples == 0 || stampUs - lastStampUs > 300_000 ||
            abs(originUs - lastOriginUs) > 20_000 || abs(deltaUs - lastDeltaUs) > 20_000) {
            stableSamples = 0
        }
        lastStampUs = stampUs
        lastOriginUs = originUs
        lastDeltaUs = deltaUs
        stableSamples++
        if (abs(deltaUs) <= 20_000) {
            correctionOriginUs = null
            if (stableSamples >= 3) aligned = true
        } else if (aligned && stableSamples >= 3 &&
            (abs(deltaUs) >= 65_000 || correcting)) {
            correctionOriginUs = originUs
            confirmedUs = nowUs
        }
    }

    fun positionUs(nowUs: Long, baseUs: Long): Long {
        if (correcting && nowUs - confirmedUs > 500_000) correctionOriginUs = null
        // While Media3 catches up, hold an early picture instead of rewinding.
        val position = correctionOriginUs?.let { nowUs + it } ?: baseUs
        lastPositionUs = maxOf(lastPositionUs, position)
        return lastPositionUs
    }
}
