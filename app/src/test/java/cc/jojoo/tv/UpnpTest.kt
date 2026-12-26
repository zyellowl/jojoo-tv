package cc.jojoo.tv

import org.junit.Assert.*
import org.junit.Test
import javax.xml.parsers.DocumentBuilderFactory

class UpnpTest {
    private fun parse(s: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(s.byteInputStream())

    @Test fun namesAndServiceDocuments() {
        val device = parse(deviceXml("xyz"))
        assertEquals("jojoo", device.getElementsByTagName("friendlyName").item(0).textContent)
        for ((service, methods) in actions) {
            val doc = parse(description(service))
            assertEquals(methods.size, doc.getElementsByTagName("action").length)
            val variables = doc.getElementsByTagName("stateVariable")
            val names = (0 until variables.length).map { variables.item(it).firstChild.textContent }
            val references = doc.getElementsByTagName("relatedStateVariable")
            for (i in 0 until references.length) assertTrue(references.item(i).textContent in names)
        }
    }

    @Test fun phoneUriAndMetadataRoundTrip() {
        val uri = "https://example.org/video.mp4?t=1&quality=hd"
        val meta = "<DIDL-Lite>电影 &amp; TV</DIDL-Lite>"
        val parameters = mapOf("InstanceID" to "0", "CurrentURI" to uri, "CurrentURIMetaData" to meta)
        val action = "SetAVTransportURI"
        val request = envelope("""<u:$action xmlns:u="${service(AV)}">${fields(parameters)}</u:$action>""")
        assertEquals(Command(action, parameters), parseSoap(request))
        parse(response(AV,"GetMediaInfo",parameters))
    }

    @Test fun safeInput() {
        for (uri in listOf("file:///sdcard/film","content://provider/a","http://127.0.0.1:8000","ftp://host/f","https://user@host/"))
            assertFalse(playable(uri))
        assertTrue(playable("http://192.168.1.5/film.m3u8"))
        assertTrue(playable("https://cdn.example.org/video?a=1&b=2"))
        assertThrows(IllegalArgumentException::class.java) { parseSoap("<!DOCTYPE a><a/>") }
        assertThrows(IllegalArgumentException::class.java) {
            parseSoap(envelope("<Play/><Stop/>"))
        }
    }

    @Test fun timeAndLiveDuration() {
        assertEquals("00:00:00",duration(Long.MIN_VALUE))
        assertEquals(3661750,parseTime("1:01:01.75"))
        assertEquals("101:02:03",duration(parseTime("101:02:03")))
        listOf("0:61:00","0:00:NaN","01:01:-10","2").forEach {
            assertThrows(IllegalArgumentException::class.java) { parseTime(it) }
        }
    }
}
