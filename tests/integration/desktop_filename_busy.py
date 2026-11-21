#!/usr/bin/env python3
"""Exercise an open filename dialog while preview work is in progress.

Run under Xvfb after building :appJvm:createDistributable. Test data and
screenshots stay on disk under test-reports; the user's project is not used.
"""
import ctypes
import json
import os
import re
import select
import signal
import shutil
from pathlib import Path
import subprocess
import sys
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

    def clear_name():
        click(260, 325)
        key("End")
        for _ in range(32):
            key("BackSpace")

    def stored_name():
        return json.loads(project.read_text())["table"]["output"]["nameTemplate"] if project.exists() else "PicTsumu"

    data=work / "data/PicTsumu"
    images=data / "images"; images.mkdir(parents=True)
    source=images / "20261116-120000-1"
    shutil.copyfile(ROOT / "tests/fixtures/rgb8-adam7.png", source)
    project.write_text(json.dumps({"version":1,"table":{"revision":0,"columns":1,"rows":1,"cells":[{"x":0,"y":0,"imageFile":str(source),"sourceSize":{"width":19,"height":13}}],"merges":[],"output":{"nameTemplate":"Original"}}}))
    hold=work / "hold"; started=work / "started"; renderer=work / "renderer"
    real=ROOT / "renderer/target/debug/pictsumu-renderer-cli"
    renderer.write_text(f"#!/bin/sh\nif [ -f '{hold}' ]; then printf '%s' $$ > '{started}'; while [ -f '{hold}' ]; do sleep .1; done; fi\nexec '{real}' \"$@\"\n")
    renderer.chmod(0o755)
    env=os.environ.copy(); env["XDG_DATA_HOME"]=str(work / "data"); env["PICTSUMU_ENGINE_CLI"]=str(renderer)
    app=None; worker_fd=None
    try:
        with (work / "app.log").open("w") as output:
            app=subprocess.Popen([str(APP)],cwd="/",env=env,stdout=output,stderr=subprocess.STDOUT)
            time.sleep(5); click(710,72); time.sleep(3)
            if '--folder' in sys.argv:
                click(200, 450)
                tree = subprocess.check_output(["xwininfo", "-root", "-tree"], text=True)
                if '"Choose an output folder"' not in tree: raise RuntimeError('folder chooser did not open')
                screenshot('folder-open.png')
                hold.touch()
                target = int(re.search(r'(0x[0-9a-fA-F]+)\s+"PicTsumu"', tree).group(1), 16)
                x.XResizeWindow.argtypes = [ctypes.c_void_p, ctypes.c_ulong, ctypes.c_uint, ctypes.c_uint]
                x.XResizeWindow(display, target, 850, 700); x.XFlush(display)
                time.sleep(1.5)
                if started.exists(): raise RuntimeError('preview started while folder chooser was open')
                log('FOLDER_CHOOSER_BLOCKED_PREVIEW')
                key('Escape')
                deadline = time.monotonic() + 10
                while not started.exists() and time.monotonic() < deadline: time.sleep(.05)
                if not started.exists(): raise RuntimeError('preview did not start after chooser closed')
                while not started.read_text() and time.monotonic() < deadline: time.sleep(.01)
                worker_fd = os.pidfd_open(int(started.read_text()))
                hold.unlink()
                poller = select.poll(); poller.register(worker_fd, select.POLLIN)
                if not poller.poll(10_000): raise RuntimeError('preview did not finish')
                if stored_name() != 'Original' or not source.is_file(): raise RuntimeError('project or input changed')
                screenshot('folder-after.png')
                log('PASS preview waited for chooser; project and input retained')
                return
            click(200,540); time.sleep(1); clear_name(); [key(c) for c in "draft"]; screenshot("name-dialog.png")
            hold.touch()
            tree=subprocess.check_output(["xwininfo","-root","-tree"],text=True)
            target=int(re.search(r'(0x[0-9a-fA-F]+)\s+"PicTsumu"',tree).group(1),16)
            x.XResizeWindow.argtypes=[ctypes.c_void_p,ctypes.c_ulong,ctypes.c_uint,ctypes.c_uint]
            x.XResizeWindow(display,target,850,700);x.XFlush(display)
            deadline=time.monotonic()+10
            while not started.exists() and time.monotonic()<deadline: time.sleep(.05)
            if not started.exists(): raise RuntimeError("preview did not start")
            while not started.read_text() and time.monotonic()<deadline: time.sleep(.01)
            worker_fd = os.pidfd_open(int(started.read_text()))
            time.sleep(1);screenshot("name-busy.png");click(700,472);screenshot("name-busy-after-click.png")
            if stored_name() != "Original": raise RuntimeError("busy confirmation changed saved name")
            with Image.open(work / "name-busy.png") as before, Image.open(work / "name-busy-after-click.png") as after:
                if ImageChops.difference(before.crop((200,280,750,520)), after.crop((200,280,750,520))).getbbox() is not None:
                    raise RuntimeError("busy confirmation changed the dialog")
            hold.unlink();time.sleep(2);screenshot("name-ready.png");click(700,472)
            deadline=time.monotonic()+10
            while stored_name() != "draft" and time.monotonic()<deadline: time.sleep(.05)
            if stored_name() != "draft": raise RuntimeError("draft was not saved after busy")
            log("PASS busy rejected confirmation; draft saved after preview")
            print("WORK="+str(work),flush=True)
    finally:
        hold.unlink(missing_ok=True)
        cleanup_failed = False
        if worker_fd is not None:
            try: signal.pidfd_send_signal(worker_fd, signal.SIGKILL)
            except ProcessLookupError: pass
            poller=select.poll(); poller.register(worker_fd, select.POLLIN)
            cleanup_failed = not poller.poll(5000)
            os.close(worker_fd)
        if app is not None and app.poll() is None: app.kill();app.wait(timeout=10)
        x.XCloseDisplay(display)
        if cleanup_failed: raise RuntimeError("preview worker did not exit")

if __name__ == "__main__": main()
