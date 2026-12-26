"""Exercise this Mac's dedicated jojooTV test AVD with a synthetic H.264 pattern."""
import io
import pathlib
import re
import select
import signal
import socket
import struct
import threading
from contextlib import contextmanager, ExitStack
import subprocess
import sys
import tempfile
import time

from PIL import Image


def adb(*args):
    return subprocess.check_output(["adb", "-s", "emulator-5562", *args], timeout=10)


def focus():
    return next((line for line in adb("shell", "dumpsys", "window").splitlines()
                 if b"mCurrentFocus=" in line), b"")


def screen():
    assert b"cc.jojoo.tv/dev.aquiles.airplayandroidtv.MainActivity" in focus()
    return Image.open(io.BytesIO(adb("exec-out", "screencap", "-p"))).convert("L")


@contextmanager
def test_audio(enabled):
    """Some AVDs route emu redir to a different virtual NIC than the TV uses."""
    if not enabled:
        yield
        return
    with ExitStack() as stack:
        ports = {}
        for port in (17103, 17104):
            sock = stack.enter_context(socket.socket(socket.AF_INET, socket.SOCK_DGRAM))
            sock.bind(("127.0.0.1", port))
            ports[sock] = port
        pipe = stack.enter_context(subprocess.Popen(
            ["adb", "-s", "emulator-5562", "shell", "-T",
             "CLASSPATH=/data/local/tmp/jojoo-avprobe.dex app_process / AudioProbe"],
            stdin=subprocess.PIPE))
        stop = threading.Event()

        def forward():
            while not stop.is_set() and pipe.poll() is None:
                for sock in select.select(list(ports), [], [], 0.2)[0]:
                    buf = sock.recv(4096)
                    pipe.stdin.write(struct.pack("!HH", ports[sock], len(buf)) + buf)
                    pipe.stdin.flush()

        worker = threading.Thread(target=forward, daemon=True)
        worker.start()
        try:
            yield
        finally:
            stop.set()
            worker.join(timeout=2)
            if pipe.poll() is None:
                pipe.stdin.write(b"\0\0")
                pipe.stdin.close()


def audio_reports():
    log = adb("logcat", "-d", "-s", "jojoo-sync:I")
    return sum(int(n) > 441_000 for n in re.findall(rb"mirror written=(\d+)", log))


def exercise(sender, port, directory, background, audio):
    time.sleep(2)
    standby = None if background else screen().tobytes()
    for session in (1, 2):
        print(f"第 {session} 次镜像连接，正在检查棋盘格画面…", flush=True)
        initial = audio_reports() if audio else 0
        # The sender only receives the loopback ADB port and synthetic test data.
        client = subprocess.Popen([
            sender, "-test", *([] if audio else ["-no-audio"]), "-target", "127.0.0.1", "-port", port,
            "-s", "1280x720@24", "-video-codec", "h264", "-creds", "test.json"
        ], cwd=directory, stdin=subprocess.DEVNULL)
        try:
            deadline = time.monotonic() + 20
            bright = dark = False
            while time.monotonic() < deadline:
                time.sleep(0.32)
                if client.poll() is not None:
                    raise RuntimeError("发送端提前退出")
                if b"cc.jojoo.tv/dev.aquiles.airplayandroidtv.MainActivity" not in focus():
                    continue
                image = screen()
                assert image.size == (1280, 720)
                delta = image.getpixel((16, 16)) - image.getpixel((48, 16))
                bright |= delta > 80
                dark |= delta < -80
                if bright and dark:
                    time.sleep(17 if audio else 2)
                    if audio:
                        assert audio_reports() > initial, "未检测到新的持续音频输出"
                    break
            assert bright and dark, "未检测到明暗反转"
        finally:
            if client.poll() is None:
                client.send_signal(signal.SIGINT)
                try:
                    client.wait(timeout=6)
                except subprocess.TimeoutExpired:
                    client.kill()
                    client.wait()
        for _ in range(12):
            time.sleep(0.5)
            image = screen()
            if standby is None and image.getpixel((83, 66)) > 140 and image.getpixel((400, 30)) < 90:
                standby = image.tobytes()
            if image.tobytes() == standby:
                break
        else:
            raise AssertionError("发送端结束后未回到镜像等待页")


if __name__ == "__main__":
    background = "--background" in sys.argv
    audio = "--audio" in sys.argv
    expected = b"tvlauncher" if background else b"cc.jojoo.tv/cc.jojoo.tv.CastActivity"
    if (adb("emu", "avd", "name").splitlines()[0] != b"jojooTV"
            or expected not in focus()):
        raise SystemExit("请先启动专用 jojooTV 模拟器并进入视频投屏等待页。")
    binary = pathlib.Path(sys.argv[1]).resolve(strict=True)
    adb("forward", "--no-rebind", "tcp:17101", "tcp:17101")
    try:
        control = adb("forward", "tcp:0", "tcp:17700").decode().strip()
        try:
            if not background:
                adb("shell", "input", "keyevent", "KEYCODE_DPAD_CENTER")
            with tempfile.TemporaryDirectory() as temp, test_audio(audio):
                exercise(binary, control, temp, background, audio)
        finally:
            adb("forward", "--remove", f"tcp:{control}")
            if b"cc.jojoo.tv/dev.aquiles.airplayandroidtv.MainActivity" in focus():
                adb("shell", "input", "keyevent", "KEYCODE_BACK")
    finally:
        adb("forward", "--remove", "tcp:17101")
    print("镜像播放、断开、再次连接通过。")
