"""On a dedicated Android TV AVD, play a generated three-hour movie and record successive windows."""

import argparse
import asyncio
import contextlib
import datetime
import functools
import http.server
import pathlib
import re
import subprocess
import threading
import time

from async_upnp_client.aiohttp import AiohttpRequester
from async_upnp_client.client_factory import UpnpFactory
from async_upnp_client.profiles.dlna import DmrDevice


def adb(*cmd):
    return subprocess.check_output(
        ["adb", "-s", "emulator-5562", *cmd], text=True, timeout=15
    ).strip()


def check_tv():
    if adb("emu", "avd", "name").splitlines()[0] != "jojooTV" or not any(
        "mCurrentFocus=" in line and "cc.jojoo.tv/cc.jojoo.tv.CastActivity" in line
        for line in adb("shell", "dumpsys", "window").splitlines()
    ):
        raise RuntimeError("Use the dedicated jojooTV AVD with jojoo in the foreground")


class Source(http.server.SimpleHTTPRequestHandler):
    def send_head(self):
        if not re.fullmatch(r"/movie(?:[0-9]+\.ts|\.m3u8)", self.path):
            self.send_error(404)
            return
        return super().send_head()

    def log_message(self, *args):
        pass


async def run(device, seconds, folder, spot, light):
    d = DmrDevice(device, None)
    if device.friendly_name != "jojoo":
        raise RuntimeError("Unexpected renderer")
    await d.async_set_transport_uri("http://10.0.2.2:18086/movie.m3u8", "A/V test", "")
    await d.async_play()
    try:
        start = time.monotonic()
        await asyncio.sleep(5)
        await d.async_update()
        print("Source length", d.media_duration, flush=True)
        if not d.media_duration or d.media_duration < 10799:
            raise RuntimeError("Missing long video")
        if spot:
            # Exercise positions beyond both signed and unsigned 32-bit microseconds.
            points = [1788, 2136, 3580, 5370, 7160, 8920, 10660]
        while True:
            if spot:
                if not points:
                    break
                key = points.pop(0)
                await d.async_seek_rel_time(datetime.timedelta(seconds=key))
                await asyncio.sleep(3)
                span = 36
            else:
                key = round(time.monotonic() - start)
                span = min(seconds - key, 180)
                if span < 5:
                    break
            check_tv()
            path = folder / f"{key:05d}.webm"
            print("record", path.name, flush=True)
            status = adb(
                "emu",
                "screenrecord",
                "start",
                "--fps",
                "24" if light else "30",
                "--size",
                "160x90" if light else "320x180",
                "--time-limit",
                str(span + 15),
                str(path.resolve()),
            )
            if "OK" not in status:
                raise RuntimeError(status)
            end = time.monotonic() + span
            try:
                while time.monotonic() < end:
                    await asyncio.sleep(max(0.01, min(10, end - time.monotonic())))
                    await d.async_update()
                    print(
                        round(time.monotonic() - start, 1),
                        d.transport_state,
                        d.media_position,
                        flush=True,
                    )
                    if (
                        not d.media_position
                        or abs(
                            d.media_position - (key + span - (end - time.monotonic()))
                        )
                        > 20
                    ):
                        raise RuntimeError("Unexpected playback position")
                    check_tv()
            finally:
                adb("emu", "screenrecord", "stop")
            print("closed", path.name, flush=True)
            await asyncio.sleep(0.25)
        print("total", round(time.monotonic() - start, 2), flush=True)
    finally:
        await d.async_stop()


async def main(args):
    check_tv()
    args.output.mkdir()
    port = adb("forward", "tcp:0", "tcp:17889")
    pid = adb("shell", "pidof", "cc.jojoo.tv")
    log = await asyncio.create_subprocess_exec(
        "adb",
        "-s",
        "emulator-5562",
        "logcat",
        "--pid=" + pid,
        "-T",
        "1",
        "-s",
        "jojoo-sync:I",
        "jojoo:I",
        "AndroidRuntime:E",
        stdout=(args.output / "receiver.log").open("w"),
    )
    try:
        device = await UpnpFactory(AiohttpRequester(timeout=8)).async_create_device(
            "http://127.0.0.1:" + port + "/device.xml"
        )
        serve = functools.partial(Source, directory=str(args.stream))
        with http.server.ThreadingHTTPServer(("127.0.0.1", 18086), serve) as server:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            try:
                await run(device, args.seconds, args.output, args.spot, args.light)
            finally:
                server.shutdown()
    finally:
        with contextlib.suppress(ProcessLookupError):
            log.terminate()
        await log.wait()
        with contextlib.suppress(subprocess.CalledProcessError):
            adb("forward", "--remove", "tcp:" + port)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stream", type=pathlib.Path)
    parser.add_argument("output", type=pathlib.Path)
    parser.add_argument("--seconds", type=int, default=2520)
    parser.add_argument("--spot", action="store_true")
    parser.add_argument(
        "--light", action="store_true", help="Record at 160x90 and 24 fps"
    )
    args = parser.parse_args()
    if not 30 <= args.seconds <= 10780:
        parser.error("Use 30 to 10780 seconds")
    if not (args.stream / "movie.m3u8").is_file():
        raise SystemExit("Generate a stream first")
    asyncio.run(main(args))
