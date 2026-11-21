#!/usr/bin/env python3
"""Exercise output layout field editing and persistence.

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
    work = Path(tempfile.mkdtemp(prefix="desktop-layout-fields-", dir=REPORTS))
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
            x.XFlush(display); time.sleep(1); click(120,548); time.sleep(1)
            # Start at the background field, then use Tab; Compose scrolls focused fields into view.
            click(230,155)
            fields = [
                "FF112233", "1", "2", "3", "4", "FF445566",
                "5", "6", "7", "8", "FF778899", "9", "10",
            ]
            for index, value in enumerate(fields):
                if index:
                    key("Tab")
                key("End")
                for _ in range(8):
                    key("BackSpace")
                for char in value:
                    key(char)
                log(f"FIELD_{index}_ENTERED")
            screenshot("layout-fields-entered.png")
            key("Tab")
            key("space")
            screenshot("size-limit-menu.png")
            time.sleep(.5)
            click(250, 260)  # Long edge fixed.
            time.sleep(.5)
            screenshot("size-limit-selected.png")
            click(675,600)  # Empty limit must not be committed.
            if json.loads(project.read_text())["table"]["output"] != {"nameTemplate": "Original"}:
                raise AssertionError("empty limit was committed")
            log("EMPTY_LIMIT_REJECTED")
            key("Tab")
            screenshot("size-limit-focus.png")
            key("1")
            key("6")
            screenshot("size-limit-entered.png")
            click(675,600)
            expected = {
                "backgroundArgb": 0xFF112233,
                "outer": {"left": 1, "top": 2, "right": 3, "bottom": 4},
                "outerFrameArgb": 0xFF445566,
                "innerFrame": {"left": 5, "top": 6, "right": 7, "bottom": 8},
                "innerFrameArgb": 0xFF778899,
                "horizontalGap": 9, "verticalGap": 10,
                "sizeLimit": {"mode": "LONG_FIXED", "value": 16},
            }
            deadline = time.monotonic() + 15
            actual = {}
            while time.monotonic() < deadline:
                actual = json.loads(project.read_text())["table"]["output"]
                if all(actual.get(name) == value for name, value in expected.items()):
                    break
                time.sleep(.1)
            else:
                screenshot("layout-save-failed.png")
                raise AssertionError(f"output layout differs: {actual!r}")
            log("LAYOUT_FIELDS_PERSISTED")
            t.XTestFakeMotionEvent(display, -1, 500, 300, 0)
            for _ in range(12):
                t.XTestFakeButtonEvent(display, 4, 1, 0)
                t.XTestFakeButtonEvent(display, 4, 0, 0)
            x.XFlush(display)
            time.sleep(4)
            screenshot("preview-after.png")
            print("WORK=" + str(work), flush=True)

    finally:
        if app is not None and app.poll() is None:
            app.kill()
            app.wait(timeout=10)
        x.XCloseDisplay(display)

if __name__ == "__main__": main()
