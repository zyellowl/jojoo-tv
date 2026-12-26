package cc.jojoo.tv

import android.content.Context
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import java.nio.ByteBuffer
import kotlin.math.abs

/** Audio renderer and frame callbacks execute on the same ExoPlayer playback thread. */
@UnstableApi
internal class SyncRenderers(
    context: Context,
    private val onStable: () -> Unit,
    private val recover: () -> Unit
) : DefaultRenderersFactory(context) {
    private val drift = VideoDrift()
    private val stable = StableSync()
    private var awaitingLock = false
    private var heardUs = C.TIME_UNSET
    private var sampleNs = 0L
    private var speed = 1f
    private var reportNs = 0L
    private var peakUs = 0L
    private var samples = 0
    private var totalUs = 0L

    private fun invalidateClock() {
        heardUs = C.TIME_UNSET
        drift.reset()
        stable.reset()
    }

    val video = VideoFrameMetadataListener { ptsUs, releaseNs, _, _ ->
        val now = System.nanoTime()
        // Compare the media timestamps at the scheduled release time, not the
        // position of the last packet sent to the audio driver or the wall clock.
        if (heardUs != C.TIME_UNSET && now - sampleNs in 0..100_000_000L &&
            releaseNs != C.TIME_UNSET && abs(releaseNs - now) <= 200_000_000L) {
            val audioUs = heardUs + ((releaseNs - sampleNs) / 1000.0 * speed).toLong()
            val skew = ptsUs - audioUs
            if (drift.observe(now, skew)) {
                awaitingLock = true
                recover()
            }
            if (awaitingLock && stable.observe(now, skew)) {
                awaitingLock = false
                stable.reset()
                onStable()
            }
            samples++
            totalUs += abs(skew)
            peakUs = maxOf(peakUs,abs(skew))
            if (reportNs == 0L) reportNs = now
            if (now - reportNs >= 15_000_000_000L) {
                Log.i("jojoo-sync","dlna frames=$samples meanUs=${totalUs / samples} peakUs=$peakUs")
                peakUs = 0
                totalUs = 0
                samples = 0
                reportNs = now
            }
        } else {
            drift.reset()
            stable.reset()
        }
    }

    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
                                enableAudioOutputPlaybackParams: Boolean): AudioSink {
        val sink = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioOutputProvider(ClockedAudioProvider(context))
            .build()
        return object : ForwardingAudioSink(sink) {
            private val timeline = PcmTimeline()
            private var frameBytes = 0
            private var rate = 0
            private var partial: ByteBuffer? = null
            private var offsetUs = C.TIME_UNSET
            private var playing = false

            private fun resetTiming() {
                invalidateClock()
                timeline.reset()
                partial = null
            }

            override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
                super.configure(inputFormat,specifiedBufferSize,outputChannels)
                resetTiming()
                rate = inputFormat.sampleRate
                frameBytes = if (inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW &&
                    Util.isEncodingLinearPcm(inputFormat.pcmEncoding) && inputFormat.channelCount > 0)
                    Util.getPcmFrameSize(inputFormat.pcmEncoding,inputFormat.channelCount) else 0
            }

            override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
                if (partial !== buffer && frameBytes > 0 && buffer.hasRemaining()) {
                    if (timeline.submit(presentationTimeUs,buffer.remaining() / frameBytes,rate)) {
                        // Let Media3 drain pending audio and remap media time at this buffer.
                        super.handleDiscontinuity()
                        invalidateClock()
                        Log.i("jojoo-sync","Realigning PCM timestamps")
                    }
                }
                val consumed = super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
                partial = if (consumed) null else buffer
                return consumed
            }

            override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
                super.setOutputStreamOffsetUs(outputStreamOffsetUs)
                offsetUs = outputStreamOffsetUs
                resetTiming()
            }

            override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
                val position = super.getCurrentPositionUs(sourceEnded)
                if (playing && !sourceEnded && position != AudioSink.CURRENT_POSITION_NOT_SET &&
                    offsetUs != C.TIME_UNSET) {
                    heardUs = position - offsetUs
                    sampleNs = System.nanoTime()
                    speed = playbackParameters.speed
                } else invalidateClock()
                return position
            }

            override fun handleDiscontinuity() { resetTiming(); super.handleDiscontinuity() }
            override fun play() { super.play(); playing = true }
            override fun pause() { playing = false; invalidateClock(); super.pause() }
            override fun flush() { resetTiming(); super.flush() }
            override fun reset() { resetTiming(); playing = false; super.reset() }
        }
    }
}
