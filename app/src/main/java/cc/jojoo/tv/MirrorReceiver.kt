package cc.jojoo.tv

import android.content.Context
import android.os.Handler
import android.util.Log
import dev.aquiles.airplayandroidtv.*
import java.net.Inet4Address

/** Keep discovery and transport independent of the decoder and the lifetime of its Surface. */
internal class MirrorReceiver(private val context: Context, private val handler: Handler,
    private val present: () -> Unit) : AirPlayCallback {
    private var discovery: AirPlayNsdService? = null
    private var address: Inet4Address? = null
    private var running = false
    val available get() = running && discovery?.failed == false
    private val hardware by lazy { DeviceIdentity.resolveHardwareAddress(context) }
    private var sink: AirPlayCallback? = null
    private var format: Pair<Int,Int>? = null
    private var size: Pair<Int,Int>? = null
    private var requested = false
    private var replay = false
    private data class Frame(val data: ByteArray,val hevc: Boolean,val time: Long)
    private val queue = ArrayList<Frame>()
    private var bytes = 0
    val pending get() = synchronized(this) { requested && sink == null }
    private val timeout = Runnable { if (pending) restart() }

    fun network(ip: Inet4Address?) {
        if (address != ip || discovery?.failed == true) refreshDiscovery()
        address = ip
        if (ip == null) return
        if (!running) {
            val dm = context.resources.displayMetrics
            running = try {
                // Many Sony TVs already have a receiver listening on port 7000.
                AirPlayBridge.nativeStart(17700,"jojoo",hardware,dm.widthPixels,dm.heightPixels,this)
            } catch (e: LinkageError) {
                Log.w("jojoo","Mirror transport unavailable: ${e.javaClass.simpleName}")
                false
            }
        }
        if (running && discovery == null) {
            discovery = AirPlayNsdService(context.applicationContext,"jojoo",hardware,
                AirPlayBridge.nativeGetPort()).also { it.register() }
        }
    }

    fun refreshDiscovery() {
        discovery?.unregister()
        discovery = null
    }

    private fun restart() {
        val ip = address
        close()
        network(ip)
    }

    fun close() {
        refreshDiscovery()
        if (running) AirPlayBridge.nativeStop()
        running = false
        onDisconnected()
    }

    @Synchronized fun attach(target: AirPlayCallback) {
        if (target === sink) return
        sink = target
        handler.removeCallbacks(timeout)
        replay = true
    }

    fun detach(target: AirPlayCallback) {
        val wasStreaming = synchronized(this) {
            if (sink !== target) return
            sink = null
            requested
        }
        // Stop a user-dismissed session once. Never relaunch the player on the next frame.
        if (wasStreaming) restart()
    }

    @Synchronized override fun onVideoData(data: ByteArray,isH265: Boolean,remoteNtpNs: Long) {
        if (!requested) {
            requested = true
            if (sink == null) {
                handler.post { if (pending) present() }
                handler.postDelayed(timeout,90000)
            }
        }
        val output = sink
        if (output == null) {
            // UxPlay prepends the parameter sets to a new keyframe. Start there
            // instead of replaying the very first seconds after a manual launch.
            if (data.size >= 5 && data[0].toInt() == 0 && data[1].toInt() == 0 &&
                data[2].toInt() == 0 && data[3].toInt() == 1) {
                val first = data[4].toInt()
                if (if (isH265) (first ushr 1) and 63 == 32 else first and 31 == 7) {
                    queue.clear()
                    bytes = 0
                }
            }
            if (queue.size < 120 && data.size <= 4*1024*1024 - bytes) {
                queue.add(Frame(data,isH265,remoteNtpNs))
                bytes += data.size
            }
            return
        }
        if (replay) {
            replay = false
            output.onConnected()
            format?.let { output.onAudioFormat(it.first,it.second) }
            size?.let { output.onVideoSize(it.first,it.second) }
            for (frame in queue) output.onVideoData(frame.data,frame.hevc,frame.time)
            queue.clear()
            bytes = 0
        }
        output.onVideoData(data,isH265,remoteNtpNs)
    }
    @Synchronized override fun onVideoSize(width: Int,height: Int) {
        size = width to height
        if (!replay) sink?.onVideoSize(width,height)
    }
    @Synchronized override fun onAudioFormat(compressionType: Int,samplesPerFrame: Int) {
        format = compressionType to samplesPerFrame
        if (!replay) sink?.onAudioFormat(compressionType,samplesPerFrame)
    }
    @Synchronized override fun onAudioData(data: ByteArray,remoteNtpNs: Long) {
        if (!replay && requested) sink?.onAudioData(data,remoteNtpNs)
    }
    @Synchronized override fun onAudioFlush() { sink?.onAudioFlush() }
    override fun onConnected() = Unit // Discovery probes and /info requests must never steal focus.
    @Synchronized override fun onDisconnected() {
        handler.removeCallbacks(timeout)
        requested = false
        replay = true
        queue.clear()
        bytes = 0
        format = null
        size = null
        sink?.onDisconnected()
    }
}
