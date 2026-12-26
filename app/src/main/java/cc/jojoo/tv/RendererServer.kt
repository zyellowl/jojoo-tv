package cc.jojoo.tv

import android.util.Log
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.DataInputStream
import java.net.*
import java.util.UUID
import java.util.concurrent.*
import kotlin.concurrent.thread

internal class RendererServer(
    private val uuid: String,
    private val control: (String, Command) -> Map<String, String>,
    private val state: (String) -> String
) : Closeable {
    private val clients = ThreadPoolExecutor(0, 10, 20, TimeUnit.SECONDS, SynchronousQueue())
    private val notifications = ScheduledThreadPoolExecutor(1)
    private val listeners = ConcurrentHashMap<String, Subscription>()
    private val http = ServerSocket().apply {
        reuseAddress = true
        bind(InetSocketAddress(PORT), 16)
    }
    @Volatile private var discovery: Discovery? = null

    fun start() {
        thread(name = "jojoo-http") {
            while (!http.isClosed) {
                try {
                    val s = http.accept()
                    val ip = s.inetAddress
                    if (!(ip.isSiteLocalAddress || ip.isLoopbackAddress || ip.isLinkLocalAddress)) {
                        s.close()
                        continue
                    }
                    try {
                        clients.execute {
                            s.use { runCatching { handle(it) } }
                        }
                    } catch (_: RejectedExecutionException) { s.close() }
                } catch (_: SocketException) { break }
            }
        }
        notifications.scheduleWithFixedDelay({
            listeners.entries.removeIf { it.value.expired() }
        }, 10, 10, TimeUnit.SECONDS)
    }

    @Synchronized fun network(address: Inet4Address?) {
        if (address == discovery?.address && discovery?.isAlive == true) return
        discovery?.close()
        discovery = address?.let { Discovery(it, uuid).also { d -> d.start() } }
    }

    override fun close() {
        discovery?.close()
        http.close()
        clients.shutdownNow()
        notifications.shutdownNow()
        listeners.clear()
    }

    private fun handle(socket: Socket) {
        socket.soTimeout = 4000
        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
        val out = socket.getOutputStream()
        fun reply(status: String, body: String = "", headers: String = "", head: Boolean = false) {
            val data = body.toByteArray()
            out.write(("HTTP/1.1 $status\r\nServer: $SERVER\r\nConnection: close\r\n" +
                "Content-Type: text/xml; charset=\"utf-8\"\r\nContent-Length: ${data.size}\r\n$headers\r\n").toByteArray())
            if (!head) out.write(data)
            out.flush()
        }
        var budget = 16384
        fun line(): String {
            val buf = StringBuilder()
            while (budget-- > 0) {
                val c = input.readUnsignedByte().toChar()
                if (c == '\n') return buf.toString().trimEnd('\r')
                buf.append(c)
            }
            throw IllegalArgumentException()
        }
        val (method, path) = line().split(" ",limit = 3)
        val headers = mutableMapOf<String,String>()
        while (true) {
            val line = line()
            if (line.isEmpty()) break
            headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
        }
        if ("origin" in headers || "transfer-encoding" in headers) return reply("403 Forbidden")
        val route = path.substringBefore('?')
        val name = route.removePrefix("/").substringBefore('/').removeSuffix(".xml")
        if (method == "GET" || method == "HEAD") {
            val xml = when {
                route == "/device.xml" -> deviceXml(uuid)
                name in actions && route == "/$name.xml" -> description(name)
                else -> return reply("404 Not Found")
            }
            return reply("200 OK",xml,head = method == "HEAD")
        }
        if (name !in actions) return reply("404 Not Found")
        if (route == "/$name/control" && method == "POST") {
            val size = headers["content-length"]?.toIntOrNull() ?: return reply("411 Length Required")
            if (size !in 1..262144) return reply("413 Payload Too Large")
            if (headers["expect"].equals("100-continue",true)) out.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray())
            val bytes = ByteArray(size)
            input.readFully(bytes)
            val cmd = runCatching { parseSoap(String(bytes,Charsets.UTF_8)) }.getOrNull()
                ?: return reply("500 Internal Server Error",errorXml(Fault(402,"Invalid Args")))
            try {
                if (cmd.action !in actions.getValue(name)) throw Fault(401,"Invalid Action")
                if (cmd.args["InstanceID"]?.let { it != "0" } == true) throw Fault(718,"Invalid InstanceID")
                reply("200 OK",response(name, cmd.action, control(name,cmd)), "EXT:\r\n")
            } catch (e: Fault) {
                reply("500 Internal Server Error",errorXml(e))
            } catch (e: Exception) {
                Log.w("jojoo","Control failed: ${e.javaClass.simpleName}")
                reply("500 Internal Server Error",errorXml(Fault(501,"Action Failed")))
            }
            return
        }
        if (route != "/$name/event") return reply("404 Not Found")
        val id = headers["sid"]
        val sub = id?.let { listeners[it] }
        if (id != null && (sub == null || sub.expired() || sub.service != name || sub.ip != socket.inetAddress))
            return reply("412 Precondition Failed")
        when (method) {
            "UNSUBSCRIBE" -> {
                if (id == null) return reply("412 Precondition Failed")
                listeners.remove(id)
                reply("200 OK")
            }
            "SUBSCRIBE" -> {
                val entry = sub ?: run {
                    if (listeners.size >= 32) return reply("503 Service Unavailable")
                    val url = runCatching { URI(headers.getValue("callback").substringAfter('<').substringBefore('>')) }.getOrNull()
                    // Never use a phone's callback to connect to a different host.
                    if (url == null || url.scheme != "http" || url.host != socket.inetAddress.hostAddress ||
                        url.userInfo != null || url.port !in 1..65535) return reply("412 Precondition Failed")
                    Subscription(name, socket.inetAddress, url)
                }
                entry.until = System.nanoTime() + TimeUnit.MINUTES.toNanos(30)
                listeners[entry.id] = entry
                reply("200 OK", headers = "SID: ${entry.id}\r\nTIMEOUT: Second-1800\r\n")
                if (sub == null) notifications.execute { notify(entry, state(name)) }
            }
            else -> reply("405 Method Not Allowed")
        }
    }

    fun changed(name: String, xml: String) {
        if (listeners.isEmpty() || notifications.isShutdown) return
        notifications.execute {
            listeners.values.filter { it.service == name }.forEach { notify(it, xml) }
        }
    }

    private fun notify(entry: Subscription, xml: String) {
        if (entry.expired() || listeners[entry.id] !== entry) return
        val data = xml.toByteArray()
        val path = entry.url.rawPath.ifEmpty { "/" } + (entry.url.rawQuery?.let { "?$it" } ?: "")
        val msg = "NOTIFY $path HTTP/1.1\r\nHOST: ${entry.url.rawAuthority}\r\n" +
            "CONTENT-TYPE: text/xml; charset=\"utf-8\"\r\nCONTENT-LENGTH: ${data.size}\r\n" +
            "NT: upnp:event\r\nNTS: upnp:propchange\r\nSID: ${entry.id}\r\nSEQ: ${entry.seq++}\r\nConnection: close\r\n\r\n"
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(entry.ip,entry.url.port),1000)
                s.soTimeout = 1200
                s.getOutputStream().apply { write(msg.toByteArray()); write(data); flush() }
                check(s.getInputStream().read() != -1)
            }
        }.onSuccess { entry.failures = 0 }.onFailure {
            if (++entry.failures >= 3) listeners.remove(entry.id)
        }
    }

    private class Subscription(val service: String, val ip: InetAddress, val url: URI) {
        val id = "uuid:${UUID.randomUUID()}"
        var seq = 0L
        var failures = 0
        @Volatile var until = 0L
        fun expired() = System.nanoTime() > until
    }
}

internal class Discovery(val address: Inet4Address, uuid: String) : Thread("jojoo-ssdp"), Closeable {
    @Volatile private var socket: MulticastSocket? = null
    @Volatile private var closed = false
    private val root = "uuid:$uuid"
    private val targets = listOf(root, "upnp:rootdevice", RENDERER) + actions.keys.map { service(it) }
    private val group = InetSocketAddress("239.255.255.250",1900)
    private val common = "CACHE-CONTROL: max-age=1800\r\nLOCATION: http://${address.hostAddress}:$PORT/device.xml\r\nSERVER: $SERVER\r\n"
    private fun usn(target: String) = if (target == root) root else "$root::$target"

    private fun send(text: String, to: SocketAddress) {
        val data = text.toByteArray()
        socket?.send(DatagramPacket(data,data.size,to))
    }
    private fun advertise(alive: Boolean) {
        val fields = if (alive) common + "NTS: ssdp:alive" else "NTS: ssdp:byebye"
        for (t in targets) send("NOTIFY * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n${fields}\r\nNT: $t\r\nUSN: ${usn(t)}\r\n\r\n",group)
    }
    override fun run() {
        try {
            val net = NetworkInterface.getByInetAddress(address) ?: return
            MulticastSocket(null).use { udp ->
                socket = udp
                udp.reuseAddress = true
                udp.bind(InetSocketAddress(1900))
                udp.networkInterface = net
                udp.timeToLive = 2
                udp.joinGroup(group,net)
                udp.soTimeout = 1200
                Log.i("jojoo","SSDP joined on ${net.name}")
                var announceAt = 0L
                val buf = ByteArray(8192)
                while (!closed) {
                    if (System.nanoTime() >= announceAt) {
                        advertise(true)
                        announceAt = System.nanoTime() + TimeUnit.MINUTES.toNanos(5)
                    }
                    val p = DatagramPacket(buf,buf.size)
                    try { udp.receive(p) } catch (_: SocketTimeoutException) { continue }
                    if (!p.address.isSiteLocalAddress && !p.address.isLoopbackAddress) continue
                    val request = String(buf,0,p.length,Charsets.US_ASCII)
                    if (!request.startsWith("M-SEARCH ",true) || !request.contains("ssdp:discover",true)) continue
                    val st = request.lineSequence().firstOrNull { it.startsWith("ST:",true) }?.substringAfter(':')?.trim() ?: continue
                    targets.filter { it.equals(st,true) || st.equals("ssdp:all",true) }.forEach {
                        send("HTTP/1.1 200 OK\r\n${common}EXT:\r\nST: $it\r\nUSN: ${usn(it)}\r\n\r\n",p.socketAddress)
                    }
                }
                runCatching { advertise(false) }
            }
        } catch (e: Exception) {
            if (!closed) Log.w("jojoo","SSDP error: ${e.javaClass.simpleName}")
        }
    }
    override fun close() {
        closed = true
        socket?.let { udp -> thread { runCatching { advertise(false) }; udp.close() } }
    }
}
