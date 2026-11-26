#!/usr/bin/env python3
"""Linux: kill a disposable packaged Desktop app during a real save.

Requires Xvfb, X11/XTest and a freshly built :appJvm:createDistributable.
All generated project and output data is isolated under test-reports on disk.
"""
import ctypes
import json
import os
from pathlib import Path
import select
import shutil
import signal
import subprocess
import sys
import tempfile
import time
from PIL import Image
from PIL import ImageChops

ROOT = Path(__file__).resolve().parents[2]
REPORTS = ROOT / "test-reports"
APP = ROOT / "appJvm/build/compose/binaries/main/app/PicTsumu/bin/PicTsumu"
FIXTURE = ROOT / "tests/fixtures/rgb8-adam7.png"


def main():
    cancel_from_ui = '--cancel' in sys.argv
    REPORTS.mkdir(exist_ok=True)
    kind = subprocess.check_output(["stat", "-f", "-c", "%T", str(REPORTS)], text=True).strip()
    if kind == "tmpfs":
        raise RuntimeError("test-reports must be on disk, not tmpfs")
    if not APP.is_file() or not FIXTURE.is_file():
        raise RuntimeError("build the Desktop distributable and prepare test fixtures first")
    work = Path(tempfile.mkdtemp(prefix="desktop-ui-death-", dir=REPORTS))
    trace = REPORTS / (work.name + ".log")
    app_log = REPORTS / (work.name + "-app.log")

    def log(message):
        line = f"{time.strftime('%Y-%m-%dT%H:%M:%S%z')} {message}"
        print(line, flush=True)
        with trace.open("a", encoding="utf-8") as stream:
            stream.write(line + "\n")
            stream.flush()
            os.fsync(stream.fileno())

    data = work / "data/PicTsumu"
    images = data / "images"
    images.mkdir(parents=True)
    output_dir = work / "output"
    output_dir.mkdir()
    source = images / "20261116-120000-1"
    shutil.copyfile(FIXTURE, source)
    original = source.read_bytes()
    project = {"version": 1, "table": {"revision": 0, "columns": 1, "rows": 1,
        "cells": [{"x": 0, "y": 0, "imageFile": str(source), "sourceSize": {"width": 19, "height": 13}}],
        "merges": [], "output": {"nameTemplate": "UiParentDeath", "sizeLimit": {"mode": "LONG_FIXED", "value": 4096}}}}
    (data / "project.json").write_text(json.dumps(project), encoding="utf-8")
    preferences = data / "preferences"
    preferences.mkdir()
    prefs = {"desktopOutputFolder": str(output_dir)}
    if os.environ.get("PICTSUMU_TEST_THEME"):
        prefs["theme"] = os.environ["PICTSUMU_TEST_THEME"]
    (preferences / "prefs-YXBw.json").write_text(json.dumps(prefs), encoding="utf-8")
    log(f"START work={work}; output bound=4096x2803; filesystem={kind}")

    display_read, display_write = os.pipe()
    xvfb = None
    app = None
    worker_pidfd = None
    success = False
    try:
        xvfb = subprocess.Popen(["Xvfb", "-displayfd", str(display_write), "-screen", "0", "1024x768x24", "-nolisten", "tcp"],
            pass_fds=(display_write,), stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        os.close(display_write)
        display_write = None
        ready, _, _ = select.select([display_read], [], [], 15)
        if not ready:
            raise RuntimeError("Xvfb did not provide a display")
        display = ":" + os.read(display_read, 32).decode().strip()
        env = os.environ.copy()
        env.update(DISPLAY=display, XDG_DATA_HOME=str(work / "data"))
        env.pop("PICTSUMU_ENGINE_CLI", None)
        log(f"DISPLAY_READY {display}")

        x11 = ctypes.CDLL("libX11.so.6")
        xtest = ctypes.CDLL("libXtst.so.6")
        x11.XOpenDisplay.argtypes = [ctypes.c_char_p]
        x11.XOpenDisplay.restype = ctypes.c_void_p
        x11.XFlush.argtypes = [ctypes.c_void_p]
        x11.XCloseDisplay.argtypes = [ctypes.c_void_p]
        xtest.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
        xtest.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
        connection = x11.XOpenDisplay(display.encode())
        if not connection:
            raise RuntimeError("cannot connect to Xvfb")

        def click(x, y):
            xtest.XTestFakeMotionEvent(connection, -1, x, y, 0)
            xtest.XTestFakeButtonEvent(connection, 1, 1, 0)
            xtest.XTestFakeButtonEvent(connection, 1, 0, 0)
            x11.XFlush(connection)

        with app_log.open("ab") as app_output:
            app = subprocess.Popen([str(APP)], cwd="/", env=env, stdout=app_output, stderr=subprocess.STDOUT)
            log(f"APP_STARTED pid={app.pid}")
            time.sleep(3)
            if app.poll() is not None:
                raise RuntimeError("packaged app exited before interaction")
            click(713, 72)  # Save tab in the default 800x600 window.
            log("SAVE_TAB_OPENED; waiting for preview")
            time.sleep(3)

            def children(pid):
                result = set()
                for child_file in Path(f"/proc/{pid}/task").glob("*/children"):
                    try:
                        result.update(map(int, child_file.read_text().split()))
                    except (FileNotFoundError, ProcessLookupError):
                        pass
                return result

            deadline = time.monotonic() + 25
            worker = None
            while time.monotonic() < deadline:
                if app.poll() is not None:
                    raise RuntimeError("app exited before save started")
                click(100, 608)  # Enabled only after preview and destination checks.
                for _ in range(10):
                    for pid in children(app.pid):
                        try:
                            args = Path(f"/proc/{pid}/cmdline").read_bytes().split(b"\0")
                            if (b"--desktop-request-stdin" in args and b"render" in args
                                    and list(data.glob(f".pictsumu-render-{pid}-*.tmp/owner.lock"))):
                                worker = pid
                                break
                        except (FileNotFoundError, ProcessLookupError):
                            pass
                    if worker:
                        break
                    time.sleep(.05)
                if worker:
                    break
            if not worker:
                raise RuntimeError("could not observe the save renderer; inspect the app log")
            worker_pidfd = os.pidfd_open(worker)
            log(f"SAVE_RENDERER_STARTED pid={worker}")
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                stores = list(data.glob(".pictsumu-render-*.tmp/owner.lock"))
                if stores:
                    break
                if app.poll() is not None:
                    raise RuntimeError("app exited before render work was created")
                time.sleep(.01)
            else:
                raise RuntimeError("renderer work directory was not observed")
            log(f"RENDER_WORK_OBSERVED {stores[0].parent.name}; capturing progress")
            time.sleep(.5)
            progress_screenshot = REPORTS / (work.name + "-progress.png")
            subprocess.run(["import", "-window", "root", str(progress_screenshot)], env=env, check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=10)
            log(f"PROGRESS_SCREEN_SAVED {progress_screenshot}")
            if cancel_from_ui:
                click(670, 436)  # Cancel in the progress dialog.
                log("CANCEL_CLICKED; waiting for child")
            else:
                app.kill()
                app.wait(timeout=10)
                log("APP_KILLED; waiting for child")
            poller = select.poll()
            poller.register(worker_pidfd, select.POLLIN)
            if not poller.poll(15_000):
                raise RuntimeError("renderer did not exit after cancellation")
            log("RENDERER_EXITED")
            if cancel_from_ui:
                if app.poll() is not None: raise RuntimeError("app exited after UI cancellation")
                after = REPORTS / (work.name + "-cancelled.png")
                deadline = time.monotonic() + 10
                while time.monotonic() < deadline:
                    subprocess.run(["import", "-window", "root", str(after)], env=env, check=True,
                                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5)
                    with Image.open(progress_screenshot) as before_image, Image.open(after) as after_image:
                        if ImageChops.difference(before_image.crop((180, 220, 310, 270)), after_image.crop((180, 220, 310, 270))).getbbox():
                            break
                    time.sleep(.1)
                else: raise RuntimeError("progress dialog did not close")
                log(f"CANCEL_DIALOG_CLOSED screenshot={after}")
            if list(output_dir.glob("*.png")) or list(output_dir.glob(".pictsumu-output-*.tmp")):
                raise RuntimeError("incomplete output or output staging remains")
            if list(data.glob(".pictsumu-render-*.tmp")):
                raise RuntimeError("renderer tile work remains after cooperative cancellation")
            if source.read_bytes() != original:
                raise RuntimeError("input image changed")
            saved = json.loads((data / "project.json").read_text(encoding="utf-8"))
            if saved["table"]["cells"][0]["imageFile"] != str(source):
                raise RuntimeError("project no longer references its input")
            log("PASS child exited; no incomplete output or tile work; source and project retained")
            requests = [p.name for p in data.glob(".render-*.json")]
            log(f"LEFTOVER_REQUESTS {requests}")
            if requests:
                raise RuntimeError("Desktop left request files after parent death")
            if cancel_from_ui:
                app.kill()
                app.wait(timeout=10)
            app = subprocess.Popen([str(APP)], cwd="/", env=env, stdout=app_output, stderr=subprocess.STDOUT)
            log(f"APP_RESTARTED pid={app.pid}; checking restored preview")
            time.sleep(3)
            if app.poll() is not None:
                raise RuntimeError("app exited after restart")
            click(713, 72)
            screenshot = REPORTS / (work.name + "-restart.png")
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline:
                subprocess.run(["import", "-window", "root", str(screenshot)], env=env, check=True,
                    stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5)
                with Image.open(screenshot) as screen:
                    red, green, blue = screen.convert("RGB").getpixel((450, 200))
                if blue > red + 20 and blue > green + 20:
                    break
                if app.poll() is not None:
                    raise RuntimeError("app exited before restored preview")
                time.sleep(.2)
            else:
                raise RuntimeError(f"restored preview not observed; screenshot={screenshot}")
            log(f"PASS restored project generated preview; screenshot={screenshot}")
            success = True
        x11.XCloseDisplay(connection)
    finally:
        if app is not None and app.poll() is None:
            app.kill()
            app.wait(timeout=10)
        if worker_pidfd is not None:
            try:
                signal.pidfd_send_signal(worker_pidfd, signal.SIGKILL)
            except ProcessLookupError:
                pass
            os.close(worker_pidfd)
        if xvfb is not None:
            xvfb.terminate()
            try:
                xvfb.wait(timeout=10)
            except subprocess.TimeoutExpired:
                xvfb.kill()
                xvfb.wait(timeout=10)
        os.close(display_read)
        if display_write is not None:
            os.close(display_write)
        if success:
            shutil.rmtree(work)
        log("CLEANUP finished" if success else f"FAILED; work retained at {work}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
