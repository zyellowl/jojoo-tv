"""Exercise the dedicated jojooTV emulator only. Never send input to a LAN TV."""
import argparse
import asyncio
import pathlib
import subprocess
import sys
import time
from contextlib import contextmanager

from async_upnp_client.aiohttp import AiohttpRequester
from async_upnp_client.client_factory import UpnpFactory
from async_upnp_client.profiles.dlna import DmrDevice, TransportState

SERIAL = "emulator-5562"
PACKAGE = "cc.jojoo.tv"


def adb(*args):
    return subprocess.check_output(["adb", "-s", SERIAL, *args], timeout=12).decode().strip()


def focus():
    return adb("shell", "dumpsys window | grep mCurrentFocus | head -1")


def wait_for(predicate, limit=50):
    deadline = time.monotonic() + limit
    while time.monotonic() < deadline:
        if predicate():
            return
        time.sleep(1)
    raise AssertionError("Timeout waiting for expected receiver state")


@contextmanager
def control_url():
    port = adb("forward", "tcp:0", "tcp:17889")
    try:
        yield f"http://127.0.0.1:{port}/device.xml"
    finally:
        adb("forward", "--remove", f"tcp:{port}")


async def probe(url, fallback):
    dev = await UpnpFactory(AiohttpRequester(timeout=4)).async_create_device(url)
    assert dev.friendly_name == "jojoo"
    controller = DmrDevice(dev, None)
    await controller.async_update()
    assert controller.transport_state in (TransportState.NO_MEDIA_PRESENT, TransportState.STOPPED)
    before = focus()
    assert PACKAGE not in before
    await controller.async_set_transport_uri("http://10.0.2.2:18083/standby.mp4", "standby", "")
    try:
        if fallback:
            await controller.async_play()
        await asyncio.sleep(2)
        await controller.async_update()
        assert focus() == before, "unexpected foreground change"
        expected = TransportState.TRANSITIONING if fallback else TransportState.STOPPED
        assert controller.transport_state == expected, controller.transport_state
        print("Background state and display focus PASS", expected, flush=True)
    finally:
        await controller.async_stop()


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("mode", choices=["boot", "upgrade", "fallback", "play", "standby"])
    cli.add_argument("--fault", action="store_true")
    args = cli.parse_args()
    assert adb("emu", "avd", "name").splitlines()[0] == "jojooTV"
    wait_for(lambda: adb("shell", "getprop", "sys.boot_completed") == "1")
    wait_for(lambda: "isForeground=true" in adb("shell", "dumpsys", "activity", "services", PACKAGE))
    if args.mode in ("boot", "upgrade"):
        reason = "BOOT_COMPLETED" if args.mode == "boot" else "MY_PACKAGE_REPLACED"
        logs = adb("logcat", "-d", "-s", "jojoo:I")
        assert f"Standby started: android.intent.action.{reason}" in logs, logs[-500:]
        print("Received", reason)
    assert PACKAGE not in focus(), focus()
    if args.mode != "play":
        for name in ("Discover", "FindMirror"):
            result = adb("shell", "CLASSPATH=/data/local/tmp/jojoo-discover.dex app_process / " + name)
            assert "jojoo" in result, result
            print(name, "PASS")
    with control_url() as url:
        asyncio.run(probe(url, args.mode == "fallback"))
        if args.mode == "play":
            cmd = [sys.executable, str(pathlib.Path(__file__).with_name("exercise.py")),
                   "--device", url, "--idle", "12"]
            if not args.fault:
                cmd.append("--no-fault")
            subprocess.run(cmd, check=True)
            assert "cc.jojoo.tv.CastActivity" in focus(), focus()
            adb("shell", "input", "keyevent", "KEYCODE_HOME")
            wait_for(lambda: "tvlauncher" in focus())
            time.sleep(2)
            asyncio.run(probe(url, False))
            print("Automatic display and return to standby PASS")
