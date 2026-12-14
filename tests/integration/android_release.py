"""Drive the installed release APK via its public share intent and accessibility UI."""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from contextlib import suppress
from pathlib import Path

from PIL import Image, ImageChops, ImageStat

APP = "dev.ponkotuapps.picTsumu.appAndroid"
FIXTURE = Path(__file__).resolve().parents[1] / "fixtures/rgb8-adam7.png"


class Device:
    def __init__(self, target, report):
        self.target = target
        self.report = report

    def adb(self, *args):
        return subprocess.check_output([*self.target, *args], timeout=45, text=True).strip()

    def shell(self, *args):
        return self.adb("shell", *args)

    def screen(self, name):
        path = self.report / name
        path.write_bytes(subprocess.check_output([*self.target, "exec-out", "screencap", "-p"], timeout=15))
        with Image.open(path) as screen:
            return screen.convert("RGB")

    def wait(self, label, *, attribute="text", package=APP):
        deadline = time.monotonic() + 30
        while time.monotonic() < deadline:
            xml = self.adb("exec-out", "uiautomator", "dump", "/dev/tty")
            if "</hierarchy>" not in xml:
                time.sleep(.5)
                continue
            xml = xml[:xml.index("</hierarchy>") + len("</hierarchy>")]
            (self.report / "last-ui.xml").write_text(xml)
            for node in ET.fromstring(xml).iter("node"):
                if node.get("package") == package and re.fullmatch(label, node.get(attribute, "")):
                    return node
        raise RuntimeError(f"Timed out waiting for {package} {attribute}={label}")

    @staticmethod
    def bounds(node):
        return [int(x) for x in re.findall(r"-?\d+", node.get("bounds"))]

    def tap(self, node):
        left, top, right, bottom = self.bounds(node)
        self.shell("input", "tap", str((left + right) // 2), str((top + bottom) // 2))

    def install_and_import(self, apk, version):
        self.shell("input", "keyevent", "KEYCODE_WAKEUP")
        self.shell("wm", "dismiss-keyguard")
        self.adb("install", apk)
        info = self.shell("dumpsys", "package", APP)
        if not re.search(rf"\bversionCode={re.escape(version)}\b", info) or "primaryCpuAbi=arm64-v8a" not in info:
            raise ValueError("Installed APK version or ABI mismatch")
        self.adb("push", FIXTURE, "/sdcard/Pictures/fixture.png")
        self.shell("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
                   "-d", "file:///sdcard/Pictures/fixture.png")
        uri = "content://media/external/images/media"
        for _ in range(30):
            rows = self.shell("content", "query", "--uri", uri, "--projection", "_id:_display_name")
            match = re.search(r"_id=(\d+), _display_name=fixture\.png", rows)
            if match:
                break
            time.sleep(.5)
        else:
            raise RuntimeError("MediaStore did not index fixture.png")
        self.shell("pm", "grant", APP, "android.permission.READ_MEDIA_IMAGES")
        self.shell("am", "start", "-W", "-n", APP + "/.MainActivity", "-a", "android.intent.action.SEND",
                   "-t", "image/png", "--grant-read-uri-permission", "--eu", "android.intent.extra.STREAM",
                   f"{uri}/{match[1]}")
        self.tap(self.wait(r"Row 1, column 1\. Place image", attribute="content-desc"))
        self.tap(self.wait("Save", attribute="content-desc"))
        preview = self.wait("Output preview", attribute="content-desc")
        left, top, right, bottom = self.bounds(preview)
        with Image.open(FIXTURE) as source:
            scale = min((right - left) / source.width, (bottom - top) / source.height)
            x, y = (left + right) / 2, (top + bottom) / 2
            dx, dy = source.width * scale / 2, source.height * scale / 2
            box = (x - dx, y - dy, x + dx, y + dy)
            actual = self.screen("preview.png").crop(box).resize(source.size)
            compare(source, actual, 10)
        print("Android ARM64 import and preview OK", flush=True)

    def save(self, fmt, previous):
        if previous:
            self.tap(self.wait(previous))
            self.tap(self.wait(fmt))
        self.wait(fmt)
        self.tap(self.wait("Save"))
        if not previous:
            self.tap(self.wait("Continue"))
            self.tap(self.wait("Allow", package="com.google.android.permissioncontroller"))
        saved = self.wait(r"Saved: Pictures/PicTsumu-[\w.-]+").get("text").removeprefix("Saved: ")
        path = self.report / Path(saved).name
        self.adb("pull", "/sdcard/" + saved, path)
        with Image.open(FIXTURE) as original, Image.open(path) as actual:
            if actual.format != fmt or actual.size != original.size:
                raise ValueError(f"Unexpected {actual.format} {actual.size} for {fmt}")
            compare(original, actual, 0 if fmt == "PNG" else 10)
        self.tap(self.wait("Close"))
        print(f"Android {fmt} save and decode OK", flush=True)


def compare(source, actual, tolerance):
    diff = ImageChops.difference(source.convert("RGB"), actual.convert("RGB"))
    mean = ImageStat.Stat(diff).mean
    if max(mean) > tolerance:
        raise ValueError(f"Unexpected pixel difference: {mean}")


if __name__ == "__main__":
    apk, version, directory, *target = sys.argv[1:]
    if len(target) != 3 or target[1] != "-t" or not target[2].isdigit():
        raise ValueError("An explicit emulator transport ID is required")
    device = Device(target, Path(directory))
    if device.shell("getprop", "ro.kernel.qemu") != "1":
        raise ValueError("The release test requires an emulator")
    try:
        device.install_and_import(apk, version)
        device.save("JPEG", None)
        device.save("PNG", "JPEG")
        device.save("WEBP", "PNG")
    except Exception:
        with suppress(OSError, subprocess.SubprocessError):
            device.screen("failure.png")
        raise
