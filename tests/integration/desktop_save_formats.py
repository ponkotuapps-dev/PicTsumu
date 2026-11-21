#!/usr/bin/env python3
"""Save JPEG and WebP through an isolated Desktop UI and decode the results."""
import ctypes
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import time
from PIL import Image, ImageChops, ImageStat
from desktop_ui_parent_death import APP, FIXTURE, REPORTS


def main():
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
        for fmt, suffix in [('JPEG', 'jpg'), ('WEBP', 'webp')]:
            work = root / fmt; data = work / 'data/PicTsumu'; images = data / 'images'; images.mkdir(parents=True)
            destination = work / 'output'; destination.mkdir(); source = images / 'source'; shutil.copyfile(FIXTURE, source)
            project = {'version': 1, 'table': {'revision': 0, 'columns': 1, 'rows': 1,
                'cells': [{'x': 0, 'y': 0, 'imageFile': str(source), 'sourceSize': {'width': 19, 'height': 13}}],
                'merges': [], 'output': {'nameTemplate': 'Image', 'format': fmt, 'jpegQuality': 73, 'webpQuality': 64}}}
            (data / 'project.json').write_text(json.dumps(project)); prefs = data / 'preferences'; prefs.mkdir()
            (prefs / 'prefs-YXBw.json').write_text(json.dumps({'desktopOutputFolder': str(destination)}))
            env = os.environ.copy(); env['XDG_DATA_HOME'] = str(work / 'data'); env.pop('PICTSUMU_ENGINE_CLI', None)
            with (work / 'app.log').open('w') as log:
                app = subprocess.Popen([str(APP)], cwd='/', env=env, stdout=log, stderr=subprocess.STDOUT)
                try:
                    print(f'{fmt} START pid={app.pid}', flush=True)
                    time.sleep(4); click(713, 72); time.sleep(3); click(100, 608)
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
                            if max(mean) > 10: raise RuntimeError(f'{fmt} source difference too large: {mean}')
                    print(f'{fmt} PASS independent decode 19x13, mean difference {mean}', flush=True)
                finally:
                    if app.poll() is None: app.kill(); app.wait(timeout=10)
    finally:
        x.XCloseDisplay(display)
    print(f'Artifacts: {root}', flush=True)


if __name__ == '__main__': main()
