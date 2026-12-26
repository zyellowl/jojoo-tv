"""Verify DLNA event delivery, subscription renewal and rejection of cross-host callbacks.
Run adb reverse tcp:18085 tcp:18085, adb forward tcp:17889 tcp:17889 before this test.
"""
from http.client import HTTPConnection
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from queue import Queue
from threading import Thread
from xml.etree import ElementTree as ET

events = Queue()


class Subscriber(BaseHTTPRequestHandler):
    def do_NOTIFY(self):
        body = self.rfile.read(int(self.headers["Content-Length"]))
        events.put((self.headers["SID"], self.headers["SEQ"], body))
        self.send_response(200)
        self.end_headers()


def request(method, status, **headers):
    with_connection = HTTPConnection("127.0.0.1", 17889, timeout=4)
    try:
        with_connection.request(method, "/AVTransport/event", headers=headers)
        result = with_connection.getresponse()
        assert result.status == status, result.status
        return result.getheader("SID")
    finally:
        with_connection.close()


with ThreadingHTTPServer(("127.0.0.1", 18085), Subscriber) as server:
    Thread(target=server.serve_forever, daemon=True).start()
    request("SUBSCRIBE", 412, NT="upnp:event", CALLBACK="<http://192.0.2.1:18085/other>")
    sid = request("SUBSCRIBE", 200, NT="upnp:event", CALLBACK="<http://127.0.0.1:18085/status>")
    received, seq, body = events.get(timeout=5)
    assert received == sid and seq == "0"
    state = ET.fromstring(ET.fromstring(body).find(".//LastChange").text)
    print(state.find(".//{*}TransportState").attrib["val"])
    assert request("SUBSCRIBE", 200, SID=sid) == sid
    request("UNSUBSCRIBE", 200, SID=sid)
    request("SUBSCRIBE", 412, SID=sid)
    print("GENA PASS")
    server.shutdown()
