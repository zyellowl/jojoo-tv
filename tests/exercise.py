"""Drive an installed jojoo APK with an independent DLNA client and real HLS.

With ffmpeg and async-upnp-client installed, see README for adb forward.
All sources are generated locally. Nothing binds to the LAN.
"""
import argparse
import asyncio
import datetime
import http.server
import pathlib
import subprocess
import tempfile
import threading
import time
from functools import partial

from async_upnp_client.aiohttp import AiohttpRequester
from async_upnp_client.client_factory import UpnpFactory
from async_upnp_client.profiles.dlna import DmrDevice, TransportState

disabled = threading.Event()
start = time.monotonic()
errors = 0
segments = set()


def report(*items):
    print(f"{time.monotonic() - start:7.1f}s", *items, flush=True)


class Source(http.server.SimpleHTTPRequestHandler):
    def do_GET(self):
        global errors
        if disabled.is_set():
            errors += 1
            return self.send_error(503, "Temporary outage")
        if self.path.endswith(".ts"):
            segments.add(self.path)
        super().do_GET()

    def log_message(self, *args):
        pass


def generate(path, video_only=False):
    def run(*args):
        subprocess.run(["ffmpeg", "-nostdin", "-loglevel", "error", "-y", *args], cwd=path, check=True)
    run("-f", "lavfi", "-i", "testsrc2=size=640x360:rate=24", "-f", "lavfi", "-i",
        "anullsrc=channel_layout=stereo:sample_rate=44100", "-t", "24", "-pix_fmt", "yuv420p",
        "-c:v", "libx264", "-preset", "veryfast", "-profile:v", "main", "-g", "48", "-keyint_min",
        "48", "-sc_threshold", "0", "-b:v", "650k", "-c:a", "aac", "-movflags", "faststart", "probe.mp4")
    mapping = ["-map", "0:v:0"] if video_only else []
    run("-stream_loop", "40", "-i", "probe.mp4", "-t", "900", *mapping, "-c", "copy", "-hls_time", "2",
        "-hls_list_size", "0", "-hls_playlist_type", "vod", "probe.m3u8")


async def main():
    device = await UpnpFactory(AiohttpRequester()).async_create_device(args.device)
    assert device.friendly_name == "jojoo"
    dmr = DmrDevice(device, None)
    report(device.friendly_name, "services", len(device.services))

    avt = device.service("urn:schemas-upnp-org:service:AVTransport:1")

    async def read():
        await dmr.async_update()
        # DmrDevice skips the position poll during TRANSITIONING. Ask directly so a
        # reconnect cannot pass on the controller's cached playback position.
        position = await avt.action("GetPositionInfo").async_call(InstanceID=0)
        hour, minute, second = map(int, position["RelTime"].split(":"))
        report(dmr.transport_state, position["RelTime"], "of", position["TrackDuration"],
               "segments", len(segments), "503s", errors)
        return hour * 3600 + minute * 60 + second

    async def play(file):
        await dmr.async_set_transport_uri(f"http://10.0.2.2:18083/{file}", "jojoo · 本地测试", "")
        await dmr.async_play()
        # First boot can still be initializing the video decoder. Require actual
        # clock progress before starting either the remote or the idle measurement.
        for _ in range(6):
            await asyncio.sleep(2)
            if await read() >= 2 and dmr.transport_state == TransportState.PLAYING:
                return
        raise AssertionError(f"{file} did not start")

    await play("probe.mp4")
    await dmr.async_pause()
    paused = await read()
    await asyncio.sleep(3)
    assert await read() == paused and dmr.transport_state == TransportState.PAUSED_PLAYBACK
    await dmr.async_seek_rel_time(datetime.timedelta(seconds=12))
    await dmr.async_play()
    await asyncio.sleep(3)
    assert 13 <= await read() <= 17
    await dmr.async_set_volume_level(.35)
    await dmr.async_mute_volume(True)
    await read()
    assert dmr.is_volume_muted and abs(dmr.volume_level - .35) < .01
    await dmr.async_mute_volume(False)
    await dmr.async_stop()
    await read()
    assert dmr.transport_state == TransportState.STOPPED
    report("MP4 and remote control PASS")

    await play("probe.m3u8")
    before = await read()
    report("controller idle for", args.idle, "seconds")
    await asyncio.sleep(args.idle)
    pos = await read()
    assert pos > before and len(segments) > 3 and dmr.transport_state == TransportState.PLAYING
    clock_error = args.idle - (pos - before)
    report("unattended playback advanced", pos - before, "s; clock difference", clock_error, "s")
    if not args.no_fault:
        disabled.set()
        report("source offline")
        # Drain the normal buffer, then wait for a dropout and a reconnect attempt.
        await asyncio.sleep(65)
        stalled = await read()
        assert errors and stalled > pos
        await asyncio.sleep(5)
        assert abs((await read()) - stalled) <= 1
        disabled.clear()
        report("source restored, no Play or Seek sent")
        for _ in range(12):
            await asyncio.sleep(3)
            current = await read()
            assert current >= stalled - 2, "restarted from the beginning"
            if current >= stalled + 4 and dmr.transport_state == TransportState.PLAYING:
                break
        else:
            raise AssertionError("no automatic recovery")
        report("recovery PASS")
    await dmr.async_stop()
    await read()
    assert dmr.transport_state == TransportState.STOPPED
    # Still test recovery when the emulator clock is slow. Fail the run at
    # the end if playback progress differs from elapsed time by over 4s.
    assert abs(clock_error) <= 4, f"playback timing off by {clock_error}s"
    report("PASS")


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("--idle", type=int, default=300, choices=range(5, 701), metavar="5..700")
    cli.add_argument("--device", default="http://127.0.0.1:17889/device.xml")
    source = cli.add_mutually_exclusive_group()
    source.add_argument("--media", type=pathlib.Path)
    source.add_argument("--video-only", action="store_true", help="exclude the audio track from generated HLS")
    cli.add_argument("--no-fault", action="store_true")
    args = cli.parse_args()
    with tempfile.TemporaryDirectory() as temp:
        path = args.media or pathlib.Path(temp)
        if not args.media:
            generate(path, args.video_only)
        with http.server.ThreadingHTTPServer(("127.0.0.1", 18083), partial(Source, directory=str(path))) as server:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            try:
                asyncio.run(main())
            finally:
                server.shutdown()
