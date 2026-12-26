package cc.jojoo.tv

import android.app.*
import android.content.*
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import android.os.*
import android.provider.Settings
import android.util.Log
import androidx.media3.common.util.UnstableApi
import dev.aquiles.airplayandroidtv.MainActivity
import dev.aquiles.airplayandroidtv.R
import java.net.Inet4Address
import java.util.UUID

internal fun Context.lan(): Inet4Address? {
    val cm = getSystemService(ConnectivityManager::class.java)
    return cm.getLinkProperties(cm.activeNetwork)?.linkAddresses?.map { it.address }
        ?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isSiteLocalAddress }
}

@UnstableApi
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ReceiverService.start(context, intent.action.orEmpty())
        }
    }
}

/** A started service keeps the listeners alive. Binding only attaches the current display. */
@UnstableApi
class ReceiverService : Service() {
    companion object {
        private const val CHANNEL = "receiver"
        private const val ID = 101
        fun enabled(context: Context) =
            context.getSharedPreferences("renderer", MODE_PRIVATE).getBoolean("standby", true)
        fun start(context: Context, reason: String) {
            if (!enabled(context)) return
            try {
                context.startForegroundService(Intent(context,ReceiverService::class.java).setAction(reason))
            } catch (e: RuntimeException) {
                Log.w("jojoo","Standby start deferred: ${e.javaClass.simpleName}")
            }
        }
    }

    inner class LocalBinder : Binder() { val service get() = this@ReceiverService }
    private val binder = LocalBinder()
    private val handler = Handler(Looper.getMainLooper())
    private var server: RendererServer? = null
    private var multicast: WifiManager.MulticastLock? = null
    private val identity by lazy {
        val prefs = getSharedPreferences("renderer", MODE_PRIVATE)
        prefs.getString("id",null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("id",it).apply() }
    }
    internal val playback by lazy { Playback(this) { present(false) } }
    internal val mirror by lazy { MirrorReceiver(this, handler) { present(true) } }
    internal var castPage: CastActivity? = null
    internal var mirrorPage: MainActivity? = null
    private var running = false
    private var registered = false
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshNetwork()
        override fun onLost(network: Network) = refreshNetwork()
        override fun onLinkPropertiesChanged(network: Network, properties: android.net.LinkProperties) = refreshNetwork()
    }
    private val wake = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON) {
                server?.network(null)
                mirror.refreshDiscovery()
                refreshNetwork()
            }
        }
    }
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL,"投屏待命",NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
        )
        if (enabled(this)) foreground()
        running = true
        registered = runCatching {
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network,handler)
        }.isSuccess
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(wake,filter,RECEIVER_NOT_EXPORTED)
        else registerReceiver(wake,filter)
        refreshNetwork()
    }

    private fun foreground() {
        val open = PendingIntent.getActivity(this,0,Intent(this,CastActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(this,CHANNEL)
            .setSmallIcon(R.drawable.icon).setContentTitle("jojoo · 投屏待命")
            .setContentText("视频投屏和屏幕镜像已开启，按遥控器下键可管理待命")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setLocalOnly(true).build()
        startForeground(ID,notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!enabled(this)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        foreground()
        Log.i("jojoo","Standby started: ${intent?.action ?: "restart"}")
        refreshNetwork()
        return START_STICKY
    }

    override fun onBind(intent: Intent) = binder

    internal fun setStandby(value: Boolean) {
        getSharedPreferences("renderer",MODE_PRIVATE).edit().putBoolean("standby",value).apply()
        if (value) start(this,"settings")
        else {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf() // while a page is bound, foreground-only casting still works
        }
        refreshNetwork()
    }

    private fun present(isMirror: Boolean) {
        if (!running || !getSystemService(PowerManager::class.java).isInteractive) return
        if (isMirror && mirrorPage != null || !isMirror && castPage != null) return
        if (castPage == null && mirrorPage == null &&
            (!enabled(this) || Build.VERSION.SDK_INT >= 29 && !Settings.canDrawOverlays(this))) {
            Log.i("jojoo","Waiting for user to open jojoo")
            return
        }
        val target = if (isMirror) MainActivity::class.java else CastActivity::class.java
        try {
            startActivity(Intent(this,target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } catch (e: RuntimeException) {
            Log.w("jojoo","Open manually: ${e.javaClass.simpleName}")
        }
    }

    private val checkNetwork = Runnable { refreshNetwork() }
    internal fun refreshNetwork() {
        if (!running) return
        handler.removeCallbacks(checkNetwork)
        val ip = lan()
        if (ip != null && multicast == null) {
            multicast = runCatching {
                applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock("jojoo:ssdp")
                    ?.apply { setReferenceCounted(false); acquire() }
            }.getOrNull()
        } else if (ip == null) {
            multicast?.takeIf { it.isHeld }?.release()
            multicast = null
        }
        if (server == null) {
            try {
                val receiver = RendererServer(identity,playback::control,playback::state)
                server = receiver
                playback.changed = receiver::changed
                receiver.start()
            } catch (_: java.io.IOException) { Log.w("jojoo","Retrying DLNA listener") }
        }
        server?.network(ip)
        mirror.network(ip)
        castPage?.status(ip?.hostAddress.orEmpty(),server != null)
        mirrorPage?.status(ip?.hostAddress.orEmpty(),mirror.available)
        handler.postDelayed(checkNetwork, if (ip == null || server == null || !mirror.available) 6000 else 30000)
    }

    override fun onDestroy() {
        running = false
        if (registered) getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        unregisterReceiver(wake)
        server?.close()
        playback.release()
        mirror.close()
        multicast?.takeIf { it.isHeld }?.release()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}

@UnstableApi
internal class ReceiverLink(private val page: Activity, private val attach: (ReceiverService) -> Unit,
    private val detach: (ReceiverService) -> Unit) : ServiceConnection {
    private var bound = false
    var service: ReceiverService? = null
        private set
    fun open() {
        ReceiverService.start(page,"open")
        bound = page.bindService(Intent(page,ReceiverService::class.java),this,Context.BIND_AUTO_CREATE)
    }
    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        if (!bound) return
        val receiver = (binder as ReceiverService.LocalBinder).service
        service = receiver
        attach(receiver)
        receiver.refreshNetwork()
    }
    override fun onServiceDisconnected(name: ComponentName) { service = null }
    fun close() {
        service?.let(detach)
        service = null
        if (bound) page.unbindService(this)
        bound = false
    }
}
