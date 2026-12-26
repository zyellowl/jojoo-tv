package cc.jojoo.tv

import android.content.Context
import android.media.AudioTimestamp
import android.util.Log
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutput
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider

@UnstableApi
internal class ClockedAudioProvider(context: Context) : ForwardingAudioOutputProvider(
    AudioTrackAudioOutputProvider.Builder(context)
        // A few hundred milliseconds of decoder starvation should not empty
        // the PCM queue. Leave passthrough and offload sizing unchanged.
        .setAudioTrackBufferSizeProvider(
            DefaultAudioTrackBufferSizeProvider.Builder()
                .setMinPcmBufferDurationUs(600_000)
                .build()
        )
        .build()
) {
    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
        val output = super.getAudioOutput(config)
        if (output !is AudioTrackAudioOutput || config.isOffload || config.isTunneling ||
            !Util.isEncodingLinearPcm(config.encoding)) return output
        return ClockedAudioOutput(output)
    }
}

/** Same playback thread and AudioTrack as Media3. Only the clock readout is adjusted. */
@UnstableApi
private class ClockedAudioOutput(output: AudioTrackAudioOutput) : ForwardingAudioOutput(output) {
    private val track = output.audioTrack
    private val rate = output.sampleRate
    private val timestamp = AudioTimestamp()
    private val clock = OutputClock()
    private var pollAtUs = 0L
    private var playing = false
    private var normalSpeed = true

    private fun resetClock() {
        clock.reset()
        pollAtUs = 0
    }

    override fun play() {
        super.play()
        playing = true
    }

    override fun pause() {
        playing = false
        clock.pause()
        pollAtUs = 0
        super.pause()
    }

    override fun flush() {
        resetClock()
        super.flush()
    }

    override fun stop() {
        playing = false
        resetClock()
        super.stop()
    }

    override fun setPlaybackParameters(playbackParams: PlaybackParameters) {
        super.setPlaybackParameters(playbackParams)
        normalSpeed = playbackParams.speed == 1f
        resetClock()
    }

    override fun getPositionUs(): Long {
        val baseUs = super.getPositionUs()
        if (!playing || !normalSpeed || baseUs < 0) return baseUs
        val nowUs = System.nanoTime() / 1000
        if (nowUs >= pollAtUs) {
            pollAtUs = nowUs + 100_000
            val active = clock.correcting
            val valid = track.getTimestamp(timestamp)
            clock.sample(nowUs, baseUs, timestamp.nanoTime / 1000,
                if (valid) timestamp.framePosition else 0, rate)
            if (!active && clock.correcting) {
                val delta = timestamp.framePosition * 1_000_000 / rate + nowUs -
                    timestamp.nanoTime / 1000 - baseUs
                Log.i("jojoo-sync", "Following updated PCM output clock deltaUs=$delta")
            }
        }
        return clock.positionUs(nowUs, baseUs)
    }
}
