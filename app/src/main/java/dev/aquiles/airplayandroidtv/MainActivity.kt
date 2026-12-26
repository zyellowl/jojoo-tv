package dev.aquiles.airplayandroidtv

// Modified for jojoo: TV standby UI and lifecycle, 2026-12-26.
import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.view.*
import android.widget.FrameLayout
import cc.jojoo.tv.*

@androidx.media3.common.util.UnstableApi
class MainActivity : Activity(), SurfaceHolder.Callback, AirPlayCallback {

    private lateinit var surfaceView: SurfaceView
    private lateinit var root: FrameLayout
    private lateinit var overlay: Standby
    private val link = ReceiverLink(this, { service ->
        service.mirrorPage = this
        if (decoder != null) service.mirror.attach(this)
    }, { service ->
        if (service.mirrorPage === this) service.mirrorPage = null
        service.mirror.detach(this)
    })

    @Volatile private var decoder: AirPlayDecoder? = null
    @Volatile private var audioPlayer: AirPlayAudioPlayer? = null
    @Volatile private var streaming = false
    internal fun status(address: String,ready: Boolean) {
        overlay.address = address
        overlay.problem = if (ready || address.isEmpty()) "" else "镜像服务正在重试"
    }
    override fun onStart() {
        super.onStart()
        link.open()
    }
    override fun onStop() {
        link.close()
        streaming = false
        audioPlayer?.release()
        audioPlayer = null
        showWaiting()
        super.onStop()
    }
    private var videoWidth = 0
    private var videoHeight = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        immersive()
        root = FrameLayout(this)
        surfaceView = SurfaceView(this)
        overlay = Standby(this, true)
        root.addView(surfaceView)
        root.addView(overlay)
        setContentView(root)
        surfaceView.holder.addCallback(this)
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyVideoAspectRatio() }
    }

    private fun showConnected() = runOnUiThread { overlay.visibility = View.GONE }

    private fun showWaiting() = runOnUiThread {
        resetVideoAspectRatio()
        overlay.visibility = View.VISIBLE
    }

    private fun setVideoAspectRatio(width: Int, height: Int) {
        videoWidth = width
        videoHeight = height
        applyVideoAspectRatio()
    }

    private fun resetVideoAspectRatio() {
        videoWidth = 0
        videoHeight = 0
        applyVideoAspectRatio()
    }

    private fun applyVideoAspectRatio() {
        val containerWidth = root.width
        val containerHeight = root.height
        if (containerWidth <= 0 || containerHeight <= 0) return

        val layoutParams = surfaceView.layoutParams as FrameLayout.LayoutParams
        if (videoWidth <= 0 || videoHeight <= 0) {
            layoutParams.width = FrameLayout.LayoutParams.MATCH_PARENT
            layoutParams.height = FrameLayout.LayoutParams.MATCH_PARENT
            layoutParams.gravity = Gravity.CENTER
            surfaceView.layoutParams = layoutParams
            return
        }

        val (viewWidth, viewHeight) = AspectRatioLayout.computeFitCenter(
            containerWidth,
            containerHeight,
            videoWidth,
            videoHeight
        )
        layoutParams.width = viewWidth
        layoutParams.height = viewHeight
        layoutParams.gravity = Gravity.CENTER
        surfaceView.layoutParams = layoutParams
        videoLog(
            "layout content=${videoWidth}x$videoHeight view=${viewWidth}x$viewHeight " +
                "container=${containerWidth}x$containerHeight surface=${surfaceDescription()}"
        )
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        decoder = AirPlayDecoder(holder.surface)
        link.service?.mirror?.attach(this)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
        videoLog("surfaceChanged format=$format size=${w}x$h valid=${holder.surface.isValid}")
        applyVideoAspectRatio()
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        link.service?.mirror?.detach(this)
        decoder?.release()
        decoder = null
    }

    override fun onVideoData(data: ByteArray, isH265: Boolean, remoteNtpNs: Long) {
        val d = decoder
        if (d == null) {
            Log.w(TAG, "onVideoData: decoder is null")
            return
        }
        if (!streaming) {
            streaming = true
            showConnected()
        }
        d.onVideoData(data, isH265, remoteNtpNs) { width, height ->
            if (width > 0 && height > 0) {
                runOnUiThread { setVideoAspectRatio(width, height) }
            }
        }
    }

    override fun onVideoSize(width: Int, height: Int) {
        videoLog("AirPlay display size=${width}x$height orientation=${orientation(width, height)}")
        runOnUiThread { setVideoAspectRatio(width, height) }
    }

    override fun onAudioFormat(compressionType: Int, samplesPerFrame: Int) {
        Log.i(TAG, "Audio format ct=$compressionType spf=$samplesPerFrame")
        AvSync.reset()
        audioPlayer?.release()
        audioPlayer = AirPlayAudioPlayer().also {
            it.configure(compressionType, samplesPerFrame)
        }
    }

    override fun onAudioData(data: ByteArray, remoteNtpNs: Long) {
        audioPlayer?.process(data, remoteNtpNs)
    }

    override fun onAudioFlush() {
        audioPlayer?.flush()
    }

    override fun onConnected() {
        Log.i(TAG, "AirPlay client connected")
        AvSync.reset()
        decoder?.onSessionConnected()
    }

    override fun onDisconnected() {
        Log.i(TAG, "AirPlay client disconnected")
        streaming = false
        decoder?.onSessionDisconnected()
        AvSync.reset()
        audioPlayer?.release()
        audioPlayer = null
        showWaiting()
    }

    override fun onDestroy() {
        audioPlayer?.release()
        audioPlayer = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val VIDEO_TAG = "AirPlayVideo"
    }

    private fun surfaceDescription(): String {
        val frame = surfaceView.holder.surfaceFrame
        return "${frame.width()}x${frame.height()},valid=${surfaceView.holder.surface.isValid}"
    }

    private fun orientation(width: Int, height: Int): String = when {
        width < height -> "portrait"
        width > height -> "landscape"
        else -> "square"
    }

    private fun videoLog(message: String) {
        if (BuildConfig.DEBUG) Log.d(VIDEO_TAG, message)
    }
}
