package cc.jojoo.tv

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.*
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/** Single owner for playback. Neither SSDP nor an expiring phone subscription owns the player. */
@androidx.media3.common.util.UnstableApi
internal class Playback(private val context: Context, private val present: () -> Unit) : Player.Listener {
    private var view: PlayerView? = null
    private var render: ((Boolean, String) -> Unit)? = null
    private var engine: ExoPlayer? = null
    private val player get() = checkNotNull(engine)
    private var waiting = false
    private val handler = Handler(Looper.getMainLooper())
    private val http = DefaultHttpDataSource.Factory()
        .setUserAgent("Mozilla/5.0 (Linux; Android TV) jojoo/1.0")
        .setConnectTimeoutMs(8000).setReadTimeoutMs(10000)
        .setAllowCrossProtocolRedirects(true)
    private var nextRealignMs = 0L
    private var realigns = 0
    private fun newPlayer(): ExoPlayer {
        lateinit var instance: ExoPlayer
        val renderers = SyncRenderers(context) {
            handler.post {
                val now = SystemClock.elapsedRealtime()
                if (instance === engine && active && !waiting && !paused && retryAt == 0L &&
                    instance.isPlaying && !instance.isCurrentMediaItemLive && instance.isCurrentMediaItemSeekable &&
                    now >= nextRealignMs && realigns < 2) {
                    // Reset both decoders together at the current position, never
                    // jump to the live edge or change speed to compensate for drift.
                    val here = instance.currentPosition
                    nextRealignMs = now + 60_000
                    realigns++
                    lastProgress = now
                    Log.w("jojoo-sync","Persistent skew, restoring both renderers")
                    // An exact same-millisecond seek can be ignored by Media3.
                    instance.seekTo((here - 1).coerceAtLeast(0))
                }
            }
        }
        instance = ExoPlayer.Builder(context,renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(http))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(18000,50000,1500,3500).build())
            .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000)
            .setAudioAttributes(AudioAttributes.DEFAULT,true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setHandleAudioBecomingNoisy(true)
            .build()
        instance.setVideoFrameMetadataListener(renderers.video)
        return instance
    }
    private var uri = ""
    private var meta = ""
    private var active = false
    private var paused = false
    private var attempts = 0
    private var resumeMs = 0L
    private var live = false
    private var lastProgress = 0L
    private var stableFrom = 0L
    private var retryAt = 0L
    private var failed = false
    private var notice = ""
    private var volume = 100
    private var mute = false
    private var lastState = ""
    private var lastVolume = ""
    private var disposed = false
    var changed: ((String, String) -> Unit)? = null

    private val checkProgress = Runnable { tick() }
    fun attach(surface: PlayerView, display: (Boolean, String) -> Unit) {
        view = surface
        render = display
        surface.controllerAutoShow = false
        surface.setShowNextButton(false)
        surface.setShowPreviousButton(false)
        surface.controllerShowTimeoutMs = 3000
        if (waiting) {
            waiting = false
            prepare()
        }
        refresh()
    }
    fun detach(surface: PlayerView) {
        if (view !== surface) return
        render = null
        if (active || failed) stop()
        view = null
    }
    private fun releasePlayer() {
        view?.player = null
        engine?.removeListener(this)
        engine?.release()
        engine = null
    }
    val showing get() = active || failed
    private val position get() = if (active && !waiting && retryAt == 0L) player.currentPosition.coerceAtLeast(0) else resumeMs
    private val length get() = engine?.duration?.coerceAtLeast(0) ?: 0L
    private val status: String get() = when {
        uri.isEmpty() -> "NO_MEDIA_PRESENT"
        !active -> "STOPPED"
        paused -> "PAUSED_PLAYBACK"
        waiting || retryAt > 0 || player.playbackState == Player.STATE_BUFFERING -> "TRANSITIONING"
        else -> "PLAYING"
    }
    private fun refresh(message: String = notice) {
        notice = message
        render?.invoke(showing, message)
        if (lastState != status) {
            lastState = status
            Log.i("jojoo","$status ${duration(position)}")
            changed?.invoke(AV, eventXml(AV))
        }
        val level = "$volume:$mute"
        if (level != lastVolume) {
            lastVolume = level
            changed?.invoke(RC, eventXml(RC))
        }
    }
    private fun prepare() {
        if (engine == null) {
            engine = newPlayer()
            player.addListener(this)
            player.volume = if (mute) 0f else volume / 100f
            view?.player = player
        }
        val item = MediaItem.Builder().setUri(uri)
        val path = Uri.parse(uri).path.orEmpty().lowercase()
        when {
            ".m3u8" in path || meta.contains("mpegurl",true) -> item.setMimeType(MimeTypes.APPLICATION_M3U8)
            ".mpd" in path || meta.contains("dash+xml",true) -> item.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        retryAt = 0
        lastProgress = SystemClock.elapsedRealtime()
        stableFrom = 0
        active = true
        failed = false
        if (attempts == 0) notice = ""
        nextRealignMs = lastProgress + 5000
        player.setMediaItem(item.build(), if (live) C.TIME_UNSET else resumeMs)
        player.playWhenReady = !paused
        player.prepare()
        refresh()
    }
    private fun retry() {
        if (!active || retryAt > 0) return
        resumeMs = position
        if (++attempts > 10) {
            active = false
            failed = true
            player.stop()
            refresh("播放中断    ·    按确定重试，或从手机重新投屏")
            return
        }
        val wait = minOf(15,1 shl (attempts-1))
        retryAt = SystemClock.elapsedRealtime() + wait * 1000
        player.stop()
        Log.i("jojoo","Retry $attempts in ${wait}s at $resumeMs")
        refresh("网络不稳定    ·    正在从 ${duration(resumeMs)} 重连   $attempts / 10")
    }
    private fun tick() {
        if (disposed) return
        val now = SystemClock.elapsedRealtime()
        if (waiting && now - lastProgress >= 90000) {
            stop()
            return
        }
        if (active && !paused && !waiting) {
            when {
                retryAt > 0 -> if (now >= retryAt) prepare()
                position != resumeMs -> {
                    resumeMs = position
                    lastProgress = now
                    if (stableFrom == 0L) stableFrom = now
                    if (now - stableFrom > 15000) attempts = 0
                }
                now - lastProgress >= 22000 -> retry()
            }
        }
        if (active) handler.postDelayed(checkProgress,1000)
    }
    override fun onPlayerError(error: PlaybackException) {
        Log.w("jojoo",error.errorCodeName)
        if (error.errorCode in 3000..6999) {
            active = false
            failed = true
            refresh("暂时无法播放此格式    ·    请切换清晰度或使用屏幕镜像")
        } else retry()
    }
    override fun onPlaybackStateChanged(playbackState: Int) {
        if (!active) return
        when (playbackState) {
            Player.STATE_IDLE, Player.STATE_BUFFERING -> Unit
            Player.STATE_ENDED -> { stop(); return }
            Player.STATE_READY -> {
                live = player.isCurrentMediaItemLive
                notice = ""
            }
        }
        if (retryAt == 0L) refresh()
    }
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (active && retryAt == 0L && paused == playWhenReady) {
            paused = !playWhenReady
            lastProgress = SystemClock.elapsedRealtime()
            refresh()
        }
    }
    fun stop() {
        active = false
        paused = false
        failed = false
        notice = ""
        retryAt = 0
        resumeMs = 0
        attempts = 0
        realigns = 0
        waiting = false
        handler.removeCallbacks(checkProgress)
        releasePlayer()
        view?.hideController()
        refresh()
    }
    private fun play() {
        if (active && !paused) return
        if (uri.isEmpty()) throw Fault(701,"No media")
        paused = false
        lastProgress = SystemClock.elapsedRealtime()
        if (!active) {
            attempts = 0
            failed = false
            waiting = view == null
            if (waiting) {
                active = true
                present()
            } else prepare()
            handler.removeCallbacks(checkProgress)
            handler.postDelayed(checkProgress,1000)
        } else if (!waiting && retryAt == 0L) player.play()
        view?.hideController()
        refresh()
    }
    private fun pause() {
        if (!active) throw Fault(701,"No media")
        paused = true
        engine?.pause()
        view?.showController()
        refresh()
    }
    fun toggle() = if (!active || paused) play() else pause()
    private fun seek(ms: Long) {
        resumeMs = if (length > 0) ms.coerceIn(0,length) else ms.coerceAtLeast(0)
        lastProgress = SystemClock.elapsedRealtime()
        nextRealignMs = maxOf(nextRealignMs,lastProgress + 5000)
        if (active && !waiting && retryAt == 0L) player.seekTo(resumeMs)
    }
    fun skip(delta: Long) { seek(position + delta); view?.showController() }
    fun release() {
        disposed = true
        changed = null
        handler.removeCallbacksAndMessages(null)
        render = null
        releasePlayer()
        view = null
    }

    // SOAP handlers run on socket threads. Only touch Media3 on its main looper.
    private fun <T> main(block: () -> T): T {
        val task = FutureTask { check(!disposed); block() }
        handler.post(task)
        return try { task.get(3,TimeUnit.SECONDS) }
        catch (e: ExecutionException) { throw e.cause ?: e }
        finally { task.cancel(false) }
    }
    fun state(name: String) = main { eventXml(name) }
    private fun eventXml(name: String): String {
        val payload = if (name == CM) {
            "<e:property><SourceProtocolInfo/></e:property><e:property><SinkProtocolInfo>${escape(sink)}</SinkProtocolInfo></e:property><e:property><CurrentConnectionIDs>0</CurrentConnectionIDs></e:property>"
        } else {
            val ns = if (name == AV) "AVT" else "RCS"
            val inner = if (name == AV)
                """<TransportState val="$status"/><TransportStatus val="${if (failed) "ERROR_OCCURRED" else "OK"}"/><AVTransportURI val="${escape(uri)}"/><CurrentTrackURI val="${escape(uri)}"/><CurrentTrackDuration val="${duration(length)}"/>"""
            else """<Volume channel="Master" val="$volume"/><Mute channel="Master" val="${if (mute) 1 else 0}"/>"""
            val xml = """<Event xmlns="urn:schemas-upnp-org:metadata-1-0/$ns/"><InstanceID val="0">$inner</InstanceID></Event>"""
            "<e:property><LastChange>${escape(xml)}</LastChange></e:property>"
        }
        return XML + """<e:propertyset xmlns:e="urn:schemas-upnp-org:event-1-0">$payload</e:propertyset>"""
    }

    fun control(name: String, c: Command): Map<String,String> = main {
        val result = linkedMapOf<String,String>()
        val count = if (uri.isEmpty()) "0" else "1"
        when (c.action) {
            "SetAVTransportURI" -> {
                val next = c["CurrentURI"]
                if (next.isNotEmpty() && !playable(next)) throw Fault(714,"Unsupported URI")
                if (next != uri || !active) {
                    stop()
                    live = false
                    uri = next
                    lastState = ""
                }
                meta = c.args["CurrentURIMetaData"].orEmpty()
                refresh()
            }
            "Play" -> play()
            "Pause" -> pause()
            "Stop" -> stop()
            "Seek" -> {
                if (c["Unit"] !in setOf("REL_TIME","ABS_TIME")) throw Fault(710,"Seek mode not supported")
                seek(runCatching { parseTime(c["Target"]) }.getOrElse { throw Fault(711,"Illegal seek target") })
            }
            "GetTransportInfo" -> result.putAll(mapOf("CurrentTransportState" to status, "CurrentTransportStatus" to
                (if (failed) "ERROR_OCCURRED" else "OK"), "CurrentSpeed" to "1"))
            "GetMediaInfo" -> result.putAll(mapOf("NrTracks" to count, "MediaDuration" to duration(length),
                "CurrentURI" to uri,"CurrentURIMetaData" to meta,"NextURI" to "", "NextURIMetaData" to "",
                "PlayMedium" to "NETWORK","RecordMedium" to "NOT_IMPLEMENTED","WriteStatus" to "NOT_IMPLEMENTED"))
            "GetPositionInfo" -> result.putAll(mapOf("Track" to count, "TrackDuration" to duration(length),
                "TrackMetaData" to meta, "TrackURI" to uri,"RelTime" to duration(position),"AbsTime" to duration(position),
                "RelCount" to "2147483647","AbsCount" to "2147483647"))
            "GetCurrentTransportActions" -> result["Actions"] = if (active && !paused) "Pause,Stop,Seek" else "Play,Stop,Seek"
            "GetTransportSettings" -> result.putAll(mapOf("PlayMode" to "NORMAL","RecQualityMode" to "NOT_IMPLEMENTED"))
            "GetDeviceCapabilities" -> result.putAll(mapOf("PlayMedia" to "NETWORK","RecMedia" to "NOT_IMPLEMENTED","RecQualityModes" to "NOT_IMPLEMENTED"))
            "GetVolume" -> result["CurrentVolume"] = volume.toString()
            "SetVolume","SetMute" -> {
                if (c.action == "SetVolume") volume = c["DesiredVolume"].toIntOrNull()?.coerceIn(0,100) ?: throw Fault(402,"Invalid volume")
                else mute = c["DesiredMute"].lowercase() in listOf("true","1","yes")
                engine?.volume = if (mute) 0f else volume / 100f
                refresh()
            }
            "GetMute" -> result["CurrentMute"] = if (mute) "1" else "0"
            "ListPresets" -> result["CurrentPresetNameList"] = "FactoryDefaults"
            "GetProtocolInfo" -> result.putAll(mapOf("Source" to "", "Sink" to sink))
            "GetCurrentConnectionIDs" -> result["ConnectionIDs"] = "0"
            "GetCurrentConnectionInfo" -> result.putAll(mapOf("RcsID" to "0","AVTransportID" to "0","ProtocolInfo" to "http-get:*:*:*",
                "PeerConnectionManager" to "", "PeerConnectionID" to "-1","Direction" to "Input","Status" to "OK"))
            else -> throw Fault(401,"Invalid Action")
        }
        result
    }
}
