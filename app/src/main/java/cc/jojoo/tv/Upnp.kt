package cc.jojoo.tv

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.net.URI
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

internal const val AV = "AVTransport"
internal const val RC = "RenderingControl"
internal const val CM = "ConnectionManager"
internal const val RENDERER = "urn:schemas-upnp-org:device:MediaRenderer:1"
internal const val SERVER = "Android/12 UPnP/1.0 jojoo/1.0"
internal const val PORT = 17889
internal const val XML = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
internal val sink = listOf("video/mp4", "video/mpeg", "video/x-matroska", "video/x-flv",
    "application/vnd.apple.mpegurl", "application/x-mpegURL", "application/dash+xml",
    "video/mp2t", "audio/mpeg", "audio/mp4", "video/*", "audio/*", "*/*")
    .joinToString(",") { "http-get:*:$it:*" }
internal fun service(name: String) = "urn:schemas-upnp-org:service:$name:1"
internal fun escape(s: String) = s.replace("&","&amp;").replace("<","&lt;")
    .replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;")
internal fun fields(map: Map<String, String>) = map.entries.joinToString("") { (k,v) -> "<$k>${escape(v)}</$k>" }

internal fun duration(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT,"%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
}
internal fun parseTime(text: String): Long {
    val parts = text.split(':')
    require(parts.size == 3)
    val h = parts[0].toInt()
    val m = parts[1].toInt()
    val s = parts[2].toDouble()
    require(h in 0..99999 && m in 0..59 && s >= 0 && s < 60)
    return (h * 3600L + m * 60L) * 1000 + (s * 1000).toLong()
}
internal fun playable(url: String) = runCatching {
    val uri = URI(url)
    uri.scheme?.lowercase() in setOf("http","https") && !uri.host.isNullOrEmpty() &&
        uri.userInfo == null && !uri.host.equals("localhost",true) &&
        !uri.host.startsWith("127.") && uri.host !in setOf("0.0.0.0", "[::1]", "[::]", "169.254.169.254")
}.getOrDefault(false)

internal class Fault(val code: Int, val reason: String) : Exception(reason)
internal data class Command(val action: String, val args: Map<String, String>) {
    operator fun get(name: String) = args[name] ?: throw Fault(402,"Invalid Args")
}

// Only collect direct children of the SOAP action. Metadata stays opaque.
internal fun parseSoap(xml: String): Command {
    require(!xml.contains("<!DOCTYPE", true) && !xml.contains("<!ENTITY", true))
    val args = mutableMapOf<String, String>()
    var depth = 0
    var body = -1
    var action = ""
    val value = StringBuilder()
    val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser()
    parser.parse(InputSource(StringReader(xml)), object : DefaultHandler() {
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
        override fun startElement(uri: String, local: String, q: String, attrs: Attributes) {
            depth++
            when {
                depth == 2 && local == "Body" -> body = depth
                body == 2 && depth == 3 -> {
                    require(action.isEmpty())
                    action = local
                }
                depth == 4 -> value.setLength(0)
                depth > 4 -> throw IllegalArgumentException("Expected text")
            }
        }
        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (depth == 4) value.append(ch, start, length)
        }
        override fun endElement(uri: String, local: String, q: String) {
            if (depth == 4 && body == 2) args[local] = value.toString().trim()
            if (depth == 2) body = -1
            depth--
        }
    })
    require(action.isNotEmpty())
    return Command(action,args)
}
internal fun envelope(body: String) = XML +
    """<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>$body</s:Body></s:Envelope>"""
internal fun response(name: String, action: String, values: Map<String, String>) =
    envelope("""<u:${action}Response xmlns:u="${service(name)}">${fields(values)}</u:${action}Response>""")
internal fun errorXml(e: Fault) = envelope("""<s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring><detail><UPnPError xmlns="urn:schemas-upnp-org:control-1-0"><errorCode>${e.code}</errorCode><errorDescription>${escape(e.reason)}</errorDescription></UPnPError></detail></s:Fault>""")

// Input and output argument lists also generate the service descriptions.
internal val actions = mapOf(
    AV to mapOf(
        "SetAVTransportURI" to ("InstanceID CurrentURI CurrentURIMetaData" to ""),
        "Play" to ("InstanceID Speed" to ""),
        "Pause" to ("InstanceID" to ""),
        "Stop" to ("InstanceID" to ""),
        "Seek" to ("InstanceID Unit Target" to ""),
        "GetTransportInfo" to ("InstanceID" to "CurrentTransportState CurrentTransportStatus CurrentSpeed"),
        "GetPositionInfo" to ("InstanceID" to "Track TrackDuration TrackMetaData TrackURI RelTime AbsTime RelCount AbsCount"),
        "GetMediaInfo" to ("InstanceID" to "NrTracks MediaDuration CurrentURI CurrentURIMetaData NextURI NextURIMetaData PlayMedium RecordMedium WriteStatus"),
        "GetTransportSettings" to ("InstanceID" to "PlayMode RecQualityMode"),
        "GetDeviceCapabilities" to ("InstanceID" to "PlayMedia RecMedia RecQualityModes"),
        "GetCurrentTransportActions" to ("InstanceID" to "Actions")
    ),
    RC to mapOf(
        "SetVolume" to ("InstanceID Channel DesiredVolume" to ""),
        "GetVolume" to ("InstanceID Channel" to "CurrentVolume"),
        "SetMute" to ("InstanceID Channel DesiredMute" to ""),
        "GetMute" to ("InstanceID Channel" to "CurrentMute"),
        "ListPresets" to ("InstanceID" to "CurrentPresetNameList")
    ),
    CM to mapOf(
        "GetProtocolInfo" to ("" to "Source Sink"),
        "GetCurrentConnectionIDs" to ("" to "ConnectionIDs"),
        "GetCurrentConnectionInfo" to ("ConnectionID" to "RcsID AVTransportID ProtocolInfo PeerConnectionManager PeerConnectionID Direction Status")
    )
)
private const val SPEC = "<specVersion><major>1</major><minor>0</minor></specVersion>"
internal fun deviceXml(uuid: String) = XML + """
<root xmlns="urn:schemas-upnp-org:device-1-0" xmlns:dlna="urn:schemas-dlna-org:device-1-0">
$SPEC<device><deviceType>$RENDERER</deviceType><friendlyName>jojoo</friendlyName>
<manufacturer>jojoo</manufacturer><modelDescription>Android TV media renderer</modelDescription>
<modelName>jojoo</modelName><modelNumber>1</modelNumber><UDN>uuid:$uuid</UDN>
<dlna:X_DLNADOC>DMR-1.50</dlna:X_DLNADOC><serviceList>
${actions.keys.joinToString("") { """<service><serviceType>${service(it)}</serviceType><serviceId>urn:upnp-org:serviceId:$it</serviceId><SCPDURL>/$it.xml</SCPDURL><controlURL>/$it/control</controlURL><eventSubURL>/$it/event</eventSubURL></service>""" }}
</serviceList></device></root>"""

internal fun description(name: String): String {
    val vars = mutableSetOf<String>()
    val states = mapOf(
        "InstanceID" to "A_ARG_TYPE_InstanceID","CurrentURI" to "AVTransportURI",
        "CurrentURIMetaData" to "AVTransportURIMetaData","NextURI" to "NextAVTransportURI",
        "NextURIMetaData" to "NextAVTransportURIMetaData","Unit" to "A_ARG_TYPE_SeekMode",
        "Target" to "A_ARG_TYPE_SeekTarget","CurrentTransportState" to "TransportState",
        "CurrentTransportStatus" to "TransportStatus","Speed" to "TransportPlaySpeed","CurrentSpeed" to "TransportPlaySpeed",
        "Track" to "CurrentTrack","TrackDuration" to "CurrentTrackDuration","TrackMetaData" to "CurrentTrackMetaData",
        "TrackURI" to "CurrentTrackURI","RelTime" to "RelativeTimePosition","AbsTime" to "AbsoluteTimePosition",
        "RelCount" to "RelativeCounterPosition","AbsCount" to "AbsoluteCounterPosition",
        "NrTracks" to "NumberOfTracks","MediaDuration" to "CurrentMediaDuration","PlayMedium" to "PlaybackStorageMedium",
        "RecordMedium" to "RecordStorageMedium","WriteStatus" to "RecordMediumWriteStatus",
        "PlayMedia" to "PossiblePlaybackStorageMedia","RecMedia" to "PossibleRecordStorageMedia",
        "RecQualityModes" to "PossibleRecordQualityModes","PlayMode" to "CurrentPlayMode",
        "RecQualityMode" to "CurrentRecordQualityMode","Actions" to "CurrentTransportActions",
        "Channel" to "A_ARG_TYPE_Channel","CurrentMute" to "Mute","DesiredMute" to "Mute",
        "CurrentVolume" to "Volume","DesiredVolume" to "Volume","CurrentPresetNameList" to "PresetNameList",
        "Source" to "SourceProtocolInfo","Sink" to "SinkProtocolInfo","ConnectionIDs" to "CurrentConnectionIDs",
        "ConnectionID" to "A_ARG_TYPE_ConnectionID","PeerConnectionID" to "A_ARG_TYPE_ConnectionID",
        "AVTransportID" to "A_ARG_TYPE_AVTransportID","RcsID" to "A_ARG_TYPE_RcsID",
        "ProtocolInfo" to "A_ARG_TYPE_ProtocolInfo","PeerConnectionManager" to "A_ARG_TYPE_ConnectionManager",
        "Direction" to "A_ARG_TYPE_Direction","Status" to "A_ARG_TYPE_ConnectionStatus"
    )
    fun args(direction: String, names: String) = names.split(' ').filter { it.isNotEmpty() }.joinToString("") {
        val variable = states.getValue(it)
        vars.add(variable)
        "<argument><name>$it</name><direction>$direction</direction><relatedStateVariable>$variable</relatedStateVariable></argument>"
    }
    val list = actions.getValue(name).entries.joinToString("") { (action, pair) ->
        "<action><name>$action</name><argumentList>${args("in",pair.first)}${args("out",pair.second)}</argumentList></action>"
    }
    val events = if (name == CM) setOf("SourceProtocolInfo","SinkProtocolInfo","CurrentConnectionIDs") else setOf("LastChange")
    val state = (vars + events).joinToString("") {
        val type = when (it) {
            "A_ARG_TYPE_InstanceID","NumberOfTracks","CurrentTrack" -> "ui4"
            "Volume" -> "ui2"
            "Mute" -> "boolean"
            "RelativeCounterPosition","AbsoluteCounterPosition","A_ARG_TYPE_AVTransportID","A_ARG_TYPE_RcsID","A_ARG_TYPE_ConnectionID" -> "i4"
            else -> "string"
        }
        val range = if (it == "Volume") "<allowedValueRange><minimum>0</minimum><maximum>100</maximum><step>1</step></allowedValueRange>" else ""
        """<stateVariable sendEvents="${if (it in events) "yes" else "no"}"><name>$it</name><dataType>$type</dataType>$range</stateVariable>"""
    }
    return XML + """<scpd xmlns="urn:schemas-upnp-org:service-1-0">$SPEC<actionList>$list</actionList><serviceStateTable>$state</serviceStateTable></scpd>"""
}
