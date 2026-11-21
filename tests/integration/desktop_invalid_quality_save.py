#!/usr/bin/env python3
"""Verify invalid quality disables saving when a destination is selected.

Run under Xvfb after building :appJvm:createDistributable. Test data and
screenshots stay on disk under test-reports; the user's project is not used.
"""
import ctypes
import json
import os
import re
import shutil
from pathlib import Path
from PIL import Image
import subprocess
import tempfile
import time


from desktop_ui_parent_death import APP, REPORTS, ROOT


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(["stat", "-f", "-c", "%T", str(REPORTS)], text=True).strip() == "tmpfs":
        raise RuntimeError("test-reports must not be on tmpfs")
    if "DISPLAY" not in os.environ or not APP.is_file():
        raise RuntimeError("run under Xvfb after building the Desktop distributable")
    work = Path(tempfile.mkdtemp(prefix="desktop-quality-save-", dir=REPORTS))
    trace = work / "progress.log"
    project = work / "data/PicTsumu/project.json"

    def log(text):
        line = f'{time.strftime("%Y-%m-%dT%H:%M:%S%z")} {text}'
        print(line, flush=True)
        with trace.open("a", encoding="utf-8") as stream:
            stream.write(line + "\n")
            stream.flush()
            os.fsync(stream.fileno())

    x = ctypes.CDLL("libX11.so.6")
    t = ctypes.CDLL("libXtst.so.6")
    x.XOpenDisplay.argtypes = [ctypes.c_char_p]
    x.XOpenDisplay.restype = ctypes.c_void_p
    x.XCloseDisplay.argtypes = [ctypes.c_void_p]
    x.XFlush.argtypes = [ctypes.c_void_p]
    x.XStringToKeysym.argtypes = [ctypes.c_char_p]
    x.XStringToKeysym.restype = ctypes.c_ulong
    x.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
    x.XKeysymToKeycode.restype = ctypes.c_ubyte
    x.XInternAtom.argtypes = [ctypes.c_void_p, ctypes.c_char_p, ctypes.c_int]
    x.XInternAtom.restype = ctypes.c_ulong
    x.XSendEvent.argtypes = [ctypes.c_void_p, ctypes.c_ulong, ctypes.c_int, ctypes.c_long, ctypes.c_void_p]
    t.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
    t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    t.XTestFakeKeyEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    display = x.XOpenDisplay(None)
    if not display:
        raise RuntimeError("cannot open X display")

    def click(px, py):
        t.XTestFakeMotionEvent(display, -1, px, py, 0)
        t.XTestFakeButtonEvent(display, 1, 1, 0)
        t.XTestFakeButtonEvent(display, 1, 0, 0)
        x.XFlush(display)
        time.sleep(.4)

    def key(name):
        code = x.XKeysymToKeycode(display, x.XStringToKeysym(name.encode()))
        if not code:
            raise RuntimeError(f"no key for {name}")
        t.XTestFakeKeyEvent(display, code, 1, 0)
        x.XFlush(display)
        time.sleep(.04)
        t.XTestFakeKeyEvent(display, code, 0, 0)
        x.XFlush(display)
        time.sleep(.04)

    def screenshot(name):
        subprocess.run(["import", "-window", "root", str(work / name)], check=True, timeout=10)

    image_format = os.environ.get("PICTSUMU_TEST_FORMAT", "WEBP")
    formats = {
        "PNG": ("pngCompressionLevel", 7, "10", "png"),
        "JPEG": ("jpegQuality", 73, "0", "jpg"),
        "WEBP": ("webpQuality", 64, "101", "webp"),
    }
    field, valid, invalid, extension = formats[image_format]
    data=work / "data/PicTsumu"
    images=data / "images"; images.mkdir(parents=True)
    output_dir = work / "output"
    output_dir.mkdir()
    preferences = data / "preferences"
    preferences.mkdir()
    (preferences / "prefs-YXBw.json").write_text(json.dumps({"desktopOutputFolder": str(output_dir)}))
    source=images / "20261116-120000-1"
    shutil.copyfile(ROOT / "tests/fixtures/rgb8-adam7.png", source)
    project.write_text(json.dumps({"version":1,"table":{"revision":0,"columns":1,"rows":1,"cells":[{"x":0,"y":0,"imageFile":str(source),"sourceSize":{"width":19,"height":13}}],"merges":[],"output":{"nameTemplate":"Original", "format":image_format, field:valid}}}))
    env = os.environ.copy()
    env["XDG_DATA_HOME"] = str(work / "data")
    env["PICTSUMU_ENGINE_CLI"] = str(ROOT / "renderer/target/debug/pictsumu-renderer-cli")
    app = None
    try:
        with (work / "app.log").open("w") as output:
            app=subprocess.Popen([str(APP)],cwd="/",env=env,stdout=output,stderr=subprocess.STDOUT)
            time.sleep(5); click(710,72); time.sleep(3)
            screenshot("preview-before.png")
            t.XTestFakeMotionEvent(display,-1,500,500,0)
            for _ in range(8): t.XTestFakeButtonEvent(display,5,1,0); t.XTestFakeButtonEvent(display,5,0,0)
            x.XFlush(display); time.sleep(1)
            screenshot("save-ready.png")
            click(130, 450)
            key("End")
            for _ in range(3):
                key("BackSpace")
            for char in invalid:
                key(char)
            time.sleep(1)
            screenshot("save-invalid.png")
            click(100, 608)
            time.sleep(2)
            if list(output_dir.iterdir()):
                raise AssertionError("invalid quality produced a file")
            log("INVALID_QUALITY_NO_OUTPUT")
            click(130, 450)
            key("End")
            for _ in range(3):
                key("BackSpace")
            for char in str(valid):
                key(char)
            time.sleep(1)
            screenshot("save-valid-again.png")
            # Compare an interior button pixel with its surrounding surface and
            # check that the invalid state differs from both enabled states.
            def pixel(name, position):
                with Image.open(work / name) as shot:
                    return shot.convert("RGB").getpixel(position)
            def distance(a, b):
                return sum(abs(x - y) for x, y in zip(a, b))
            ready = pixel("save-ready.png", (72, 608))
            invalid_button = pixel("save-invalid.png", (72, 608))
            restored = pixel("save-valid-again.png", (72, 608))
            surface = pixel("save-ready.png", (50, 608))
            if distance(ready, surface) < 50 or distance(ready, invalid_button) < 50 or distance(ready, restored) > 15:
                raise AssertionError(f"unexpected save button states: {ready}, {invalid_button}, {restored}, surface={surface}")
            log("SAVE_BUTTON_STATES_VERIFIED")
            click(100, 608)
            saved = output_dir / f"Original.{extension}"
            deadline = time.monotonic() + 15
            while not saved.is_file() and time.monotonic() < deadline:
                time.sleep(.1)
            if not saved.is_file():
                screenshot("save-valid-failed.png")
                raise AssertionError("valid quality did not produce an output")
            with Image.open(saved) as result:
                if result.format != image_format or result.size != (19, 13):
                    raise AssertionError(f"unexpected output: {result.format} {result.size}")
            log(f"VALID_QUALITY_SAVED_{image_format}")
            print("WORK=" + str(work), flush=True)

    finally:
        if app is not None and app.poll() is None:
            app.kill()
            app.wait(timeout=10)
        x.XCloseDisplay(display)

if __name__ == "__main__": main()
