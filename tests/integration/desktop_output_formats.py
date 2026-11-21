#!/usr/bin/env python3
"""Exercise output format and quality editing and persistence.

Run under Xvfb after building :appJvm:createDistributable. Test data and
screenshots stay on disk under test-reports; the user's project is not used.
"""
import ctypes
import json
import os
import re
import shutil
from pathlib import Path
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
    work = Path(tempfile.mkdtemp(prefix="desktop-formats-", dir=REPORTS))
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

    data=work / "data/PicTsumu"
    images=data / "images"; images.mkdir(parents=True)
    source=images / "20261116-120000-1"
    shutil.copyfile(ROOT / "tests/fixtures/rgb8-adam7.png", source)
    project.write_text(json.dumps({"version":1,"table":{"revision":0,"columns":1,"rows":1,"cells":[{"x":0,"y":0,"imageFile":str(source),"sourceSize":{"width":19,"height":13}}],"merges":[],"output":{"nameTemplate":"Original"}}}))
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
            def wait_output(name, value):
                deadline = time.monotonic() + 10
                while time.monotonic() < deadline:
                    actual = json.loads(project.read_text())["table"]["output"]
                    if actual.get(name) == value:
                        return
                    time.sleep(.1)
                screenshot("setting-failed.png")
                raise AssertionError(f"{name} expected {value!r}, got {actual!r}")

            def quality(value):
                click(130, 450)
                key("End")
                for _ in range(3):
                    key("BackSpace")
                for char in value:
                    key(char)
                time.sleep(.5)

            quality("7")
            wait_output("pngCompressionLevel", 7)
            log("PNG_COMPRESSION_PERSISTED")
            click(160, 390)
            wait_output("format", "JPEG")
            quality("73")
            wait_output("jpegQuality", 73)
            screenshot("jpeg-quality.png")
            log("JPEG_QUALITY_PERSISTED")
            click(235, 408)
            wait_output("format", "WEBP")
            quality("64")
            wait_output("webpQuality", 64)
            screenshot("webp-quality.png")
            log("WEBP_QUALITY_PERSISTED")
            quality("101")
            wait_output("webpQuality", 10)
            time.sleep(1)
            if json.loads(project.read_text())["table"]["output"]["webpQuality"] != 10:
                raise AssertionError("out-of-range quality was persisted")
            screenshot("webp-quality-invalid.png")
            log("WEBP_OUT_OF_RANGE_NOT_PERSISTED")
            quality("64")
            wait_output("webpQuality", 64)
            click(95, 408)
            wait_output("format", "PNG")
            wait_output("pngCompressionLevel", 7)
            log("PNG_COMPRESSION_RESTORED")
            print("WORK=" + str(work), flush=True)

    finally:
        if app is not None and app.poll() is None:
            app.kill()
            app.wait(timeout=10)
        x.XCloseDisplay(display)

if __name__ == "__main__": main()
