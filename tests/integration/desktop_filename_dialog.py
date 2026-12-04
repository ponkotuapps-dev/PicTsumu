#!/usr/bin/env python3
"""Exercise filename validation and cancellation in an isolated Desktop session.

Run under Xvfb after building :appJvm:createDistributable. Test data and
screenshots stay on disk under test-reports; the user's project is not used.
"""
import ctypes
import json
import os
import re
from pathlib import Path
import subprocess
import tempfile
import time

from PIL import Image, ImageChops

from desktop_ui_parent_death import APP, REPORTS, ROOT


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(["stat", "-f", "-c", "%T", str(REPORTS)], text=True).strip() == "tmpfs":
        raise RuntimeError("test-reports must not be on tmpfs")
    if "DISPLAY" not in os.environ or not APP.is_file():
        raise RuntimeError("run under Xvfb after building the Desktop distributable")
    work = Path(tempfile.mkdtemp(prefix="desktop-filename-", dir=REPORTS))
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

    def close_after_click(px, py):
        tree = subprocess.check_output(["xwininfo", "-root", "-tree"], text=True, timeout=10)
        match = re.search(r'(0x[0-9a-fA-F]+)\s+"PicTsumu"', tree)
        if not match:
            raise RuntimeError("could not find PicTsumu window")
        class ClientMessage(ctypes.Structure):
            _fields_ = [("type", ctypes.c_int), ("serial", ctypes.c_ulong), ("send_event", ctypes.c_int),
                        ("display", ctypes.c_void_p), ("window", ctypes.c_ulong), ("message_type", ctypes.c_ulong),
                        ("format", ctypes.c_int), ("data", ctypes.c_long * 5)]
        class XEvent(ctypes.Union):
            _fields_ = [("client", ClientMessage), ("padding", ctypes.c_long * 24)]
        target = int(match.group(1), 16)
        event = XEvent()
        event.client.type = 33
        event.client.window = target
        event.client.message_type = x.XInternAtom(display, b"WM_PROTOCOLS", 0)
        event.client.format = 32
        event.client.data[0] = x.XInternAtom(display, b"WM_DELETE_WINDOW", 0)
        t.XTestFakeMotionEvent(display, -1, px, py, 0)
        t.XTestFakeButtonEvent(display, 1, 1, 0)
        t.XTestFakeButtonEvent(display, 1, 0, 0)
        if x.XSendEvent(display, target, 0, 0, ctypes.byref(event)) == 0:
            raise RuntimeError("could not send close request")
        x.XFlush(display)

    def clear_name():
        click(260, 325)
        key("End")
        for _ in range(64):
            key("BackSpace")

    def stored_name():
        return json.loads(project.read_text())["table"]["output"]["nameTemplate"] if project.exists() else "PicTsumu-${datetime}-${serial}.${ext}"

    env = os.environ.copy()
    env["XDG_DATA_HOME"] = str(work / "data")
    env["PICTSUMU_ENGINE_CLI"] = str(ROOT / "renderer/target/debug/pictsumu-renderer-cli")
    app = None
    try:
        with (work / "app.log").open("w", encoding="utf-8") as output:
            app = subprocess.Popen([str(APP)], cwd="/", env=env, stdout=output, stderr=subprocess.STDOUT)
            log(f"APP_STARTED pid={app.pid}")
            time.sleep(6)
            if app.poll() is not None:
                raise RuntimeError("Desktop app exited before opening")
            click(710, 72)  # Save tab in the 800x600 window.
            def chooser_open(tree):
                return any('"' + title + '"' in tree for title in ("Choose an output folder", "保存先フォルダを選択"))
            for attempt in range(2):
                click(200, 220)  # Output folder row.
                deadline = time.monotonic() + 10
                while time.monotonic() < deadline:
                    tree = subprocess.check_output(["xwininfo", "-root", "-tree"], text=True, timeout=5)
                    if chooser_open(tree):
                        break
                    time.sleep(.1)
                else:
                    raise RuntimeError(f"output folder chooser did not open on attempt {attempt + 1}")
                if attempt == 0:
                    screenshot("output-folder-chooser.png")
                key("Escape")
                deadline = time.monotonic() + 10
                while time.monotonic() < deadline:
                    tree = subprocess.check_output(["xwininfo", "-root", "-tree"], text=True, timeout=5)
                    if not chooser_open(tree):
                        break
                    time.sleep(.1)
                else:
                    raise RuntimeError("output folder chooser did not close")
            log("FOLDER_CHOOSER_CANCELLED_AND_REOPENED")
            click(200, 310)  # File-name row.
            clear_name()
            screenshot("empty.png")
            click(675, 422)  # Disabled OK must keep the dialog open.
            screenshot("after-empty-confirm.png")
            with Image.open(work / "empty.png") as before, Image.open(work / "after-empty-confirm.png") as after:
                title = (175, 230, 700, 290)
                if ImageChops.difference(before.crop(title), after.crop(title)).getbbox() is not None:
                    raise AssertionError("empty-name dialog closed or changed after pressing OK")
            log("EMPTY_CONFIRM_ATTEMPTED")
            if stored_name() != "PicTsumu-${datetime}-${serial}.${ext}":
                raise AssertionError("empty name was committed")
            for char in "temporary":
                key(char)
            click(600, 422)  # Cancel.
            if stored_name() != "PicTsumu-${datetime}-${serial}.${ext}":
                raise AssertionError("cancelled name was committed")
            log("CANCEL_PRESERVED_NAME")
            click(200, 310)
            clear_name()
            for char in "validname":
                key(char)
            screenshot("valid.png")
            click(675, 422)
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline and stored_name() != "validname":
                time.sleep(.1)
            if stored_name() != "validname":
                raise AssertionError("valid name was not committed")
            screenshot("confirmed.png")
            log("VALID_NAME_PERSISTED")
            click(200, 310)
            click(260, 325)
            key("End")
            click(680, 325)  # Open the macro preset list.
            screenshot("macro-list.png")
            click(300, 180)  # First preset (date).
            screenshot("macro-inserted.png")
            click(675, 422)
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline and stored_name() != "validname${date}":
                time.sleep(.1)
            if stored_name() != "validname${date}":
                raise AssertionError(f"macro insertion was not committed: {stored_name()!r}")
            log("MACRO_INSERTION_PERSISTED")
            click(200, 310)
            clear_name()
            for char in "closeimmediately":
                key(char)
            close_after_click(675, 422)
            if app.wait(timeout=15) != 0:
                raise AssertionError("application did not close normally")
            if stored_name() != "closeimmediately":
                raise AssertionError("confirmed name was lost during normal close")
            log("CONFIRMED_NAME_PERSISTED_ON_CLOSE")
    finally:
        if app is not None and app.poll() is None:
            app.terminate()
            try:
                app.wait(timeout=10)
            except subprocess.TimeoutExpired:
                app.kill()
                app.wait()
        x.XCloseDisplay(display)


if __name__ == "__main__":
    main()
