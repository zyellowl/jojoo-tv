package cc.jojoo.tv

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.*
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.media3.ui.PlayerView
import dev.aquiles.airplayandroidtv.MainActivity

@Suppress("DEPRECATION")
internal fun Activity.immersive() {
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
}

@androidx.media3.common.util.UnstableApi
class CastActivity : Activity() {
    private lateinit var standby: Standby
    private lateinit var video: PlayerView
    private lateinit var message: TextView
    private val link = ReceiverLink(this, { service ->
        service.castPage = this
        service.playback.attach(video) { playing, note ->
            standby.visibility = if (playing) View.GONE else View.VISIBLE
            video.visibility = if (playing) View.VISIBLE else View.GONE
            message.text = note
            message.visibility = if (note.isEmpty()) View.GONE else View.VISIBLE
        }
        if (service.mirror.pending && !service.playback.showing) startActivity(Intent(this,MainActivity::class.java))
    }, { service ->
        service.playback.detach(video)
        if (service.castPage === this) service.castPage = null
    })

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        immersive()
        val root = FrameLayout(this)
        video = PlayerView(this).apply { visibility = View.GONE; setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING) }
        standby = Standby(this)
        message = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 19f
            setTextColor(-1)
            setBackgroundColor(0xe0102c39.toInt())
            setPadding(28,16,28,16)
            visibility = View.GONE
        }
        root.addView(video)
        root.addView(standby)
        root.addView(message, FrameLayout.LayoutParams(-2,-2,Gravity.CENTER))
        setContentView(root)
    }
    internal fun status(address: String, ready: Boolean) {
        standby.address = address
        standby.problem = if (ready) "" else "端口占用，正在重试"
        standby.invalidate()
    }
    override fun onStart() {
        super.onStart()
        link.open()
    }
    override fun onStop() {
        link.close()
        super.onStop()
    }
    private fun settings() {
        val enabled = ReceiverService.enabled(this)
        val items = mutableListOf(if (enabled) "关闭开机自启和后台待命" else "开启开机自启和后台待命")
        if (Build.VERSION.SDK_INT >= 29) {
            items.add("自动显示投屏画面    ·    " + if (Settings.canDrawOverlays(this)) "已允许" else "去授权")
        }
        AlertDialog.Builder(this).setTitle("投屏设置").setItems(items.toTypedArray()) { _, which ->
            if (which == 0) {
                link.service?.setStandby(!enabled)
                standby.invalidate()
            } else {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    Toast.makeText(this,"请在系统的特殊应用权限中允许 jojoo 显示在其他应用上层",Toast.LENGTH_LONG).show()
                }
            }
        }.show()
    }
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val p = link.service?.playback ?: return super.dispatchKeyEvent(event)
        val code = event.keyCode
        val ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
        if (event.action == KeyEvent.ACTION_DOWN && ok && event.repeatCount == 0) {
            if (p.showing) p.toggle() else startActivity(Intent(this,MainActivity::class.java))
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && !p.showing &&
            (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_MENU)) {
            if (event.repeatCount == 0) settings()
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && p.showing) {
            when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_MEDIA_REWIND -> p.skip(-10000)
                KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> p.skip(10000)
                KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_MEDIA_STOP -> p.stop()
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> p.toggle()
                else -> return super.dispatchKeyEvent(event)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
