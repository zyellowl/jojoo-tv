"""Measure flash/tone timing on a dedicated Android TV AVD. See SYNC.md."""
import argparse
import asyncio
import functools
import http.server
import io
import pathlib
import subprocess
import tempfile
import threading
import time


def adb(*args):
    return subprocess.check_output(["adb", "-s", "emulator-5562", *args], timeout=15, text=True).strip()


def generate(folder, gaps):
    # Keep a shared 48 kHz AAC timeline. Each deleted group is 6 * 1024 / 48000 = 128 ms.
    def encode(*args):
        subprocess.run(["ffmpeg", "-nostdin", "-v", "error", *args, "-hls_time", "2",
                        "-hls_list_size", "0", "-hls_playlist_type", "vod",
                        "gap.m3u8" if args[0] == "-i" else "mark.m3u8"], cwd=folder, check=True)

    encode("-f", "lavfi", "-i", "color=c=0x112d3a:s=640x360:r=25:d=545,"
           "drawbox=x=220:y=100:w=200:h=160:color=white:t=fill:enable='lt(mod(t,1),0.095)',"
           "drawbox=x=0:y=322:w=640:h=9:color=turquoise:t=fill",
           "-f", "lavfi", "-i", r"aevalsrc=0.025*sin(2*PI*920*t)*lt(mod(t\,1)\,0.095):s=48000:d=545",
           "-c:v", "libx264", "-preset", "veryfast", "-pix_fmt", "yuv420p", "-g", "50",
           "-keyint_min", "50", "-sc_threshold", "0", "-ac", "2", "-c:a", "aac", "-b:a", "96k")
    if gaps:
        encode("-i", "mark.m3u8", "-t", "100", "-c", "copy", "-bsf:a",
               r"noise=drop=between(n\,940\,945)+between(n\,2065\,2070)+between(n\,3190\,3195)")


class Handler(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


async def record(path, gaps):
    from async_upnp_client.aiohttp import AiohttpRequester
    from async_upnp_client.client_factory import UpnpFactory
    from async_upnp_client.profiles.dlna import DmrDevice

    if (adb("emu", "avd", "name").splitlines()[0] != "jojooTV" or
            not any("mCurrentFocus=" in line and "cc.jojoo.tv/cc.jojoo.tv.CastActivity" in line
                    for line in adb("shell", "dumpsys", "window").splitlines())):
        raise RuntimeError("Start the jojooTV test AVD and open the receiver first.")
    if path.exists():
        raise FileExistsError(path)
    port = adb("forward", "tcp:0", "tcp:17889")
    try:
        device = await UpnpFactory(AiohttpRequester(timeout=6)).async_create_device(
            f"http://127.0.0.1:{port}/device.xml")
        controller = DmrDevice(device, None)
        name, seconds = ("gap.m3u8", 95) if gaps else ("mark.m3u8", 375)
        await controller.async_set_transport_uri("http://10.0.2.2:18083/" + name, "AV sync", "")
        await controller.async_play()
        try:
            adb("emu", "screenrecord", "start", "--fps", "30", "--size", "320x180",
                "--time-limit", str(seconds + 30), str(path.resolve()))
            t = time.monotonic()
            while time.monotonic() - t < seconds:
                await asyncio.sleep(5)
                await controller.async_update()
                print(round(time.monotonic() - t, 1), controller.transport_state,
                      controller.media_position, flush=True)
        finally:
            try:
                adb("emu", "screenrecord", "stop")
            finally:
                await controller.async_stop()
    finally:
        adb("forward", "--remove", "tcp:" + port)


def measure(path, gaps):
    import numpy as np

    def pts(stream, fields):
        rows = subprocess.check_output(["ffprobe", "-v", "error", "-select_streams", stream,
                                       "-show_frames", "-show_entries", "frame=" + fields,
                                       "-of", "csv=p=0", path])
        return np.loadtxt(io.BytesIO(rows), delimiter=",")

    def decode(*args):
        return subprocess.check_output(["ffmpeg", "-v", "fatal", "-i", path, *args, "-"])

    def rises(mask):
        return np.flatnonzero(np.diff(mask.astype("i1")) > 0) + 1

    video = pts("v", "pts_time")
    grey = np.frombuffer(decode("-an", "-vf", "crop=40:40:(iw-40)/2:(ih-40)/2,scale=1:1,format=gray",
                                "-fps_mode", "passthrough", "-f", "rawvideo"), dtype=np.uint8)
    flashes = video[rises(grey > 200)]
    audio = pts("a", "pts_time,nb_samples")
    pcm = np.frombuffer(decode("-vn", "-ac", "1", "-f", "f32le"), dtype=np.float32)
    rate = int(subprocess.check_output(["ffprobe", "-v", "error", "-select_streams", "a:0",
                                       "-show_entries", "stream=sample_rate", "-of", "csv=p=0", path]))
    if len(pcm) != audio[:, 1].sum() or len(grey) != len(video):
        raise ValueError("Recording and timestamps have different lengths")
    window = rate // 100
    rms = np.mean(pcm[:len(pcm) // window * window].reshape(-1, window) ** 2, axis=1) ** 0.5
    idx = rises(rms > np.percentile(rms, 96) * 0.45) * window
    # The emulator may omit silent samples. Anchor each burst to its own packet PTS.
    start = np.cumsum(audio[:, 1]) - audio[:, 1]
    frame = np.searchsorted(start, idx, side="right") - 1
    tones = audio[frame, 0] + (idx - start[frame]) / rate
    print(f"{len(flashes)} flashes, {len(tones)} tones")
    minimum = 85 if gaps else 350
    if min(len(flashes), len(tones)) < minimum:
        raise ValueError("Insufficient recorded markers")
    delta = np.array([x - tones[np.argmin(abs(x - tones))] for x in flashes]) * 1000
    print("Video minus audio, median ms", round(np.median(delta), 1))
    if gaps:
        groups = [delta[(flashes >= x) & (flashes < x + 13)] for x in (5, 27, 51, 75)]
    else:
        groups = [delta[:20], delta[-20:]]
    if min(map(len, groups)) < 10:
        raise ValueError("Insufficient markers in a comparison window")
    medians = np.array([np.median(g) for g in groups])
    print("Window medians in ms", medians.round(1))
    change = max(abs(medians - medians[0]))
    print("Largest change from first window in ms", round(change, 1))
    if change >= 60:
        raise SystemExit("Timing changed by at least 60 ms")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("path", type=pathlib.Path, help="AVD WebM recording on the host")
    parser.add_argument("--gaps", action="store_true", help="Inject three 128 ms AAC gaps")
    parser.add_argument("--measure", action="store_true", help="Analyze an existing recording only")
    args = parser.parse_args()
    if args.measure:
        measure(args.path, args.gaps)
    else:
        with tempfile.TemporaryDirectory() as directory:
            generate(directory, args.gaps)
            serve = functools.partial(Handler, directory=directory)
            with http.server.ThreadingHTTPServer(("127.0.0.1", 18083), serve) as server:
                threading.Thread(target=server.serve_forever, daemon=True).start()
                try:
                    asyncio.run(record(args.path, args.gaps))
                finally:
                    server.shutdown()
