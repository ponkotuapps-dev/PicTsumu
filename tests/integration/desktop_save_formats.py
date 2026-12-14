#!/usr/bin/env python3
"""Save PNG, JPEG and WebP through the Desktop UI on a 1280x800 Xvfb display."""
import argparse
import ctypes
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import tempfile
import time
from PIL import Image, ImageChops, ImageGrab, ImageStat
from desktop_ui_parent_death import APP, FIXTURE, REPORTS


def wait_for_preview(app, source, work):
    # The 19x13 fixture fills the 300px preview in the centered 800x600 window.
    with Image.open(source) as fixture:
        expected = fixture.convert('RGB')
    deadline = time.monotonic() + 20
    while time.monotonic() < deadline:
        if app.poll() is not None:
            raise RuntimeError(f'app exited before preview: {app.returncode}')
        screen = ImageGrab.grab()
        preview = screen.crop((421, 213, 859, 511)).convert('RGB').resize(expected.size)
        if max(ImageStat.Stat(ImageChops.difference(expected, preview)).mean) < 10:
            screen.save(work / 'preview.png')
            return
        time.sleep(.25)
    raise RuntimeError('preview did not match the input image')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--app', type=Path, default=APP, help='Desktop executable to test')
    executable = parser.parse_args().app.resolve(strict=True)
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    root = Path(tempfile.mkdtemp(prefix='desktop-save-formats-', dir=REPORTS))
    x = ctypes.CDLL('libX11.so.6'); t = ctypes.CDLL('libXtst.so.6')
    x.XOpenDisplay.argtypes = [ctypes.c_char_p]; x.XOpenDisplay.restype = ctypes.c_void_p
    x.XFlush.argtypes = [ctypes.c_void_p]; x.XCloseDisplay.argtypes = [ctypes.c_void_p]
    t.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
    t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    display = x.XOpenDisplay(None)
    if not display: raise RuntimeError('cannot connect to Xvfb')
    def click(px, py):
        t.XTestFakeMotionEvent(display, -1, px, py, 0)
        t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
    try:
        for fmt, suffix in [('PNG', 'png'), ('JPEG', 'jpg'), ('WEBP', 'webp')]:
            work = root / fmt; data = work / 'data/PicTsumu'; images = data / 'images'; images.mkdir(parents=True)
            destination = work / 'output'; destination.mkdir(); source = images / 'source'; shutil.copyfile(FIXTURE, source)
            project = {'version': 1, 'table': {'revision': 0, 'columns': 1, 'rows': 1,
                'cells': [{'x': 0, 'y': 0, 'imageFile': str(source), 'sourceSize': {'width': 19, 'height': 13}}],
                'merges': [], 'output': {'nameTemplate': 'Image', 'format': fmt, 'jpegQuality': 73, 'webpQuality': 64}}}
            (data / 'project.json').write_text(json.dumps(project)); prefs = data / 'preferences'; prefs.mkdir()
            (prefs / 'prefs-YXBw.json').write_text(json.dumps({'desktopOutputFolder': str(destination)}))
            env = os.environ.copy(); env['XDG_DATA_HOME'] = str(work / 'data'); env.pop('PICTSUMU_ENGINE_CLI', None)
            with (work / 'app.log').open('w') as log:
                app = subprocess.Popen([str(executable)], cwd='/', env=env, stdout=log, stderr=subprocess.STDOUT)
                try:
                    print(f'{fmt} START pid={app.pid} time={time.time()}', flush=True)
                    time.sleep(4)
                    click(578, 124)
                    wait_for_preview(app, source, work)
                    click(704, 172)
                    result = destination / f'Image.{suffix}'; end = time.monotonic() + 20
                    while not result.is_file() and time.monotonic() < end:
                        if app.poll() is not None: raise RuntimeError(f'{fmt} app exited')
                        time.sleep(.1)
                    if not result.is_file(): raise RuntimeError(f'{fmt} save timed out; log: {work / "app.log"}')
                    with Image.open(result) as image:
                        image.load()
                        if image.format != fmt or image.size != (19, 13): raise RuntimeError(f'unexpected {image.format} {image.size}')
                        with Image.open(source) as original:
                            mean = ImageStat.Stat(ImageChops.difference(original.convert('RGB'), image.convert('RGB'))).mean
                            if max(mean) > (0 if fmt == 'PNG' else 10):
                                raise RuntimeError(f'{fmt} source difference too large: {mean}')
                    print(f'{fmt} PASS independent decode 19x13, mean difference {mean}', flush=True)
                except Exception:
                    ImageGrab.grab().save(work / 'failure.png')
                    raise
                finally:
                    if app.poll() is None:
                        app.send_signal(signal.SIGINT)
                        try:
                            app.wait(timeout=10)
                        except subprocess.TimeoutExpired:
                            app.kill()
                            app.wait(timeout=10)
                            raise
                if app.returncode not in (0, 130, -signal.SIGINT) or 'Main cleanup completed' not in (work / 'app.log').read_text():
                    raise RuntimeError(f'{fmt} shutdown failed: {app.returncode}')
    finally:
        x.XCloseDisplay(display)
    print(f'Artifacts: {root}', flush=True)


if __name__ == '__main__': main()
