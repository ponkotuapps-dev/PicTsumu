#!/usr/bin/env python3
"""Verify transparency and black/white artwork in the Desktop preview."""
import ctypes
import json
import os
from pathlib import Path
import select
import shutil
import subprocess
import tempfile
import time
from PIL import Image, ImageChops

from desktop_ui_parent_death import APP, FIXTURE, REPORTS


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    work = Path(tempfile.mkdtemp(prefix='desktop-preview-checker-', dir=REPORTS))
    trace = REPORTS / (work.name + '.log')
    def log(message):
        line = time.strftime('%Y-%m-%dT%H:%M:%S%z') + ' ' + message
        print(line, flush=True)
        with trace.open('a') as stream:
            stream.write(line + '\n'); stream.flush(); os.fsync(stream.fileno())
    root = work / 'data/PicTsumu'; images = root / 'images'; images.mkdir(parents=True)
    output_dir = work / 'output'; output_dir.mkdir()
    source = images / '20261116-120000-1'
    pattern = Image.new('RGBA', (60, 40), (0, 0, 0, 0))
    for y in range(20, 40):
        for x in range(60): pattern.putpixel((x, y), (0, 0, 0, 255) if x < 30 else (255, 255, 255, 255))
    pattern.save(source, format='PNG')
    (root / 'project.json').write_text(json.dumps({'version': 1, 'table': {'revision': 0, 'columns': 1, 'rows': 1,
        'cells': [{'x': 0, 'y': 0, 'imageFile': str(source), 'sourceSize': {'width': 60, 'height': 40}}],
        'merges': [], 'output': {'nameTemplate': 'Image share', 'format': 'JPEG'}}}))
    prefs = root / 'preferences'; prefs.mkdir()
    (prefs / 'prefs-YXBw.json').write_text(json.dumps({'desktopOutputFolder': str(output_dir), 'theme': 'Light'}))
    reader, writer = os.pipe(); xvfb = app = display = None; success = False
    try:
        xvfb = subprocess.Popen(['Xvfb', '-displayfd', str(writer), '-screen', '0', '1024x768x24', '-nolisten', 'tcp'],
                                pass_fds=(writer,), stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        os.close(writer); writer = None
        if not select.select([reader], [], [], 15)[0]: raise RuntimeError('Xvfb did not start')
        display_name = ':' + os.read(reader, 32).decode().strip()
        env = os.environ.copy(); env.update(DISPLAY=display_name, XDG_DATA_HOME=str(work / 'data')); env.pop('PICTSUMU_ENGINE_CLI', None)
        x = ctypes.CDLL('libX11.so.6'); t = ctypes.CDLL('libXtst.so.6')
        x.XOpenDisplay.argtypes = [ctypes.c_char_p]; x.XOpenDisplay.restype = ctypes.c_void_p
        x.XFlush.argtypes = [ctypes.c_void_p]; x.XCloseDisplay.argtypes = [ctypes.c_void_p]
        t.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
        t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
        display = x.XOpenDisplay(display_name.encode())
        if not display: raise RuntimeError('cannot connect to Xvfb')
        def click(px, py):
            t.XTestFakeMotionEvent(display, -1, px, py, 0)
            t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
        def screenshot(stage):
            subprocess.run(['import', '-window', 'root', str(REPORTS / (work.name + '-' + stage + '.png'))], env=env, check=True, timeout=10)
        with (REPORTS / (work.name + '-app.log')).open('ab') as output:
            app = subprocess.Popen([str(APP)], cwd='/', env=env, stdout=output, stderr=subprocess.STDOUT)
            log(f'APP_STARTED pid={app.pid}')
            time.sleep(4); click(713, 72); time.sleep(5)
            screenshot('preview')
            shot = REPORTS / (work.name + '-preview.png')
            with Image.open(shot) as image:
                rgb = image.convert('RGB')
                # The fitted 60x40 image occupies x=313..583, y=152..332.
                top = rgb.crop((325, 160, 570, 230))
                colors = top.getcolors(top.width * top.height)
                counts = {color: count for count, color in colors}
                if counts.get((139, 139, 139), 0) < 300 or counts.get((208, 208, 208), 0) < 300:
                    raise RuntimeError(f'checker missing in transparent image region: {counts}')
                if rgb.getpixel((350, 290)) != (0, 0, 0): raise RuntimeError('black artwork missing')
                if rgb.getpixel((540, 290)) != (255, 255, 255): raise RuntimeError('white artwork missing')
            log('PASS JPEG preview: checker through transparency, black and white visible')
            success = True
    finally:
        if app is not None and app.poll() is None: app.kill(); app.wait(timeout=10)
        if display is not None: x.XCloseDisplay(display)
        if xvfb is not None:
            xvfb.terminate()
            try: xvfb.wait(timeout=10)
            except subprocess.TimeoutExpired: xvfb.kill(); xvfb.wait(timeout=10)
        os.close(reader)
        if writer is not None: os.close(writer)
        if success: shutil.rmtree(work)
        else: log(f'FAILED; preserved work={work}')


if __name__ == '__main__': main()
