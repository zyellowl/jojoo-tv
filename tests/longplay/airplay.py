"""Run the test sender against the dedicated jojooTV emulator."""

import argparse
import pathlib
import signal
import subprocess as sp
import sys
import tempfile
import time

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
from mirror import adb, focus, test_audio


def check_receiver(client):
    if (
        client.poll() is not None
        or b"cc.jojoo.tv/dev.aquiles.airplayandroidtv.MainActivity" not in focus()
    ):
        raise RuntimeError("Mirror interrupted")


def run(sender, out, seconds, light, sampled):
    if (
        adb("emu", "avd", "name").splitlines()[0] != b"jojooTV"
        or b"cc.jojoo.tv/cc.jojoo.tv.CastActivity" not in focus()
    ):
        raise RuntimeError("Use the dedicated jojooTV AVD in the foreground")
    out.mkdir()
    adb("forward", "--no-rebind", "tcp:17101", "tcp:17101")
    port = adb("forward", "tcp:0", "tcp:17700").decode().strip()
    pid = adb("shell", "pidof", "cc.jojoo.tv").decode().strip()
    log = sp.Popen(
        [
            "adb",
            "-s",
            "emulator-5562",
            "logcat",
            "--pid=" + pid,
            "-T",
            "1",
            "-s",
            "jojoo-sync:I",
            "AirPlayAudioPlayer:W",
            "AirPlayJNI:I",
            "AndroidRuntime:E",
        ],
        stdout=(out / "receiver.log").open("w"),
    )
    try:
        adb("shell", "input", "keyevent", "KEYCODE_DPAD_CENTER")
        time.sleep(1)
        with test_audio(True), tempfile.TemporaryDirectory() as temp:
            client = sp.Popen(
                [
                    str(sender),
                    "-test",
                    "-target",
                    "127.0.0.1",
                    "-port",
                    port,
                    "-s",
                    "640x360@25",
                    "-video-codec",
                    "h264",
                    "-creds",
                    "test.json",
                ],
                cwd=temp,
                stdin=sp.DEVNULL,
                stdout=sp.DEVNULL,
                stderr=(out / "sender.log").open("w"),
            )
            t = time.monotonic()
            try:
                time.sleep(3)
                check_receiver(client)
                # Keep one session playing. On slower hosts only encode the
                # opening, ten-minute checkpoints, 28–34 min and the end.
                windows = (
                    [(3, 123), (603, 723), (1203, 1323), (1680, 2040), (2340, 2520)]
                    if sampled
                    else [(3, seconds)]
                )
                for lo, hi in windows:
                    while time.monotonic() - t < lo:
                        time.sleep(min(5, max(0.01, lo - (time.monotonic() - t))))
                        check_receiver(client)
                    while time.monotonic() - t < hi:
                        start = int(time.monotonic() - t)
                        span = min(180, hi - start)
                        if span < 4:
                            break
                        file = out / f"{start:05d}.webm"
                        result = adb(
                            "emu",
                            "screenrecord",
                            "start",
                            "--fps",
                            "24" if light else "30",
                            "--size",
                            "160x90" if light else "320x180",
                            "--time-limit",
                            str(span + 10),
                            str(file),
                        )
                        if b"OK" not in result:
                            raise RuntimeError(result)
                        print("start", start, time.ctime(), str(file.name), flush=True)
                        try:
                            while time.monotonic() - t < start + span:
                                time.sleep(
                                    min(
                                        5,
                                        max(
                                            0.01, start + span - (time.monotonic() - t)
                                        ),
                                    )
                                )
                                check_receiver(client)
                        finally:
                            adb("emu", "screenrecord", "stop")
                        print("closed", file.name, flush=True)
                        time.sleep(0.3)
                print("total", round(time.monotonic() - t, 2), flush=True)
            finally:
                if client.poll() is None:
                    client.send_signal(signal.SIGINT)
                try:
                    client.wait(timeout=8)
                except sp.TimeoutExpired:
                    client.kill()
                    client.wait()
    finally:
        log.terminate()
        log.wait()
        adb("forward", "--remove", "tcp:" + port)
        adb("forward", "--remove", "tcp:17101")
        if b"cc.jojoo.tv/dev.aquiles.airplayandroidtv.MainActivity" in focus():
            adb("shell", "input", "keyevent", "KEYCODE_BACK")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("sender", type=pathlib.Path)
    parser.add_argument("output", type=pathlib.Path)
    parser.add_argument("--seconds", type=int, default=2520)
    parser.add_argument(
        "--light", action="store_true", help="Record at 160x90 and 24 fps"
    )
    parser.add_argument(
        "--sampled",
        action="store_true",
        help="Play for 42 minutes with recording windows",
    )
    args = parser.parse_args()
    if args.sampled and args.seconds != 2520:
        parser.error("--sampled requires the default 2520-second session")
    run(
        args.sender.resolve(strict=True),
        args.output,
        args.seconds,
        args.light,
        args.sampled,
    )
