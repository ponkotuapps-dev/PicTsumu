#!/usr/bin/env python3
"""Drag to the right half of an empty merged cell after horizontal scrolling."""
import ctypes
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import time

from desktop_ui_parent_death import APP, FIXTURE, REPORTS, ROOT


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    if 'DISPLAY' not in os.environ or not APP.is_file(): raise RuntimeError('run in Xvfb after building Desktop')
    work = Path(tempfile.mkdtemp(prefix='desktop-drag-scroll-', dir=REPORTS))
    trace = REPORTS / (work.name + '.log'); app_log = REPORTS / (work.name + '-app.log')
    screenshot = REPORTS / (work.name + '-scrolled.png')
    def log(message):
        line = f'{time.strftime("%Y-%m-%dT%H:%M:%S%z")} {message}'
        print(line, flush=True)
        with trace.open('a') as stream:
            stream.write(line + '\n'); stream.flush(); os.fsync(stream.fileno())
    root = work / 'data/PicTsumu'; images = root / 'images'; images.mkdir(parents=True)
    source = work / 'source.png'; shutil.copyfile(FIXTURE, source); original = source.read_bytes()
    first = images / '20261116-000000-1'; last = images / '20261116-000000-2'
    shutil.copyfile(source, first); shutil.copyfile(source, last)
    table = {'revision': 1, 'columns': 13, 'rows': 1,
        'cells': [{'x': 0, 'y': 0, 'imageFile': str(first), 'sourceSize': {'width': 19, 'height': 13}},
                  {'x': 12, 'y': 0, 'imageFile': str(last), 'sourceSize': {'width': 19, 'height': 13}}],
        'merges': [{'left': 6, 'top': 0, 'right': 7, 'bottom': 0, 'restore': None}]}
    project = root / 'project.json'; project.write_text(json.dumps({'version': 1, 'table': table}))
    classes = work / 'classes'; classes.mkdir()
    subprocess.run(['javac', '--release', '17', '-d', str(classes), str(ROOT / 'tests/integration/DesktopDragSource.java')], check=True, timeout=30)
    env = os.environ.copy(); env['XDG_DATA_HOME'] = str(work / 'data'); env.pop('PICTSUMU_ENGINE_CLI', None)
    x = ctypes.CDLL('libX11.so.6'); t = ctypes.CDLL('libXtst.so.6')
    x.XOpenDisplay.argtypes = [ctypes.c_char_p]; x.XOpenDisplay.restype = ctypes.c_void_p
    x.XCloseDisplay.argtypes = [ctypes.c_void_p]; x.XFlush.argtypes = [ctypes.c_void_p]
    t.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
    t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    display = x.XOpenDisplay(env['DISPLAY'].encode())
    if not display: raise RuntimeError('cannot connect to Xvfb')
    app = None; helper = None; success = False
    try:
        with app_log.open('ab') as output:
            app = subprocess.Popen([str(APP)], cwd='/', env=env, stdout=output, stderr=subprocess.STDOUT)
            log(f'APP_STARTED pid={app.pid}'); time.sleep(4)
            if app.poll() is not None: raise RuntimeError('app exited')
            # Scroll the table with a mouse drag; avoid dragging directly over the merged target.
            t.XTestFakeMotionEvent(display, -1, 720, 320, 0); x.XFlush(display); time.sleep(.1)
            t.XTestFakeButtonEvent(display, 1, 1, 0); x.XFlush(display); time.sleep(.1)
            for i in range(1, 41):
                t.XTestFakeMotionEvent(display, -1, 720 - 500 * i // 40, 320, 0); x.XFlush(display); time.sleep(.01)
            t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display); time.sleep(.5)
            subprocess.run(['import', '-window', 'root', str(screenshot)], check=True, timeout=5)
            log(f'SCROLLED screenshot={screenshot}')
            helper_log = work / 'drag-source.log'
            with helper_log.open('w') as output_source:
                helper = subprocess.Popen(['java', '-cp', str(classes), 'DesktopDragSource', 'copy', str(source)],
                                          env=env, stdout=output_source, stderr=subprocess.STDOUT)
                deadline = time.monotonic() + 10
                while time.monotonic() < deadline:
                    if 'READY' in helper_log.read_text(): break
                    if helper.poll() is not None: raise RuntimeError('drag source failed: ' + helper_log.read_text())
                    time.sleep(.05)
                else: raise RuntimeError('drag source did not start')
                t.XTestFakeMotionEvent(display, -1, 1000, 230, 0); x.XFlush(display); time.sleep(.2)
                t.XTestFakeButtonEvent(display, 1, 1, 0); x.XFlush(display); time.sleep(.1)
                for i in range(1, 61):
                    t.XTestFakeMotionEvent(display, -1, 1000 + (360 - 1000) * i // 60, 230 + (320 - 230) * i // 60, 0)
                    x.XFlush(display); time.sleep(.015)
                time.sleep(.2); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
                helper.wait(timeout=12)
            result = helper_log.read_text(); helper = None
            log(f'DROP {result.strip()!r}')
            if 'RESULT true 1' not in result: raise RuntimeError('copy drop was rejected')
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline:
                saved = json.loads(project.read_text())['table']
                if len(saved['cells']) == 3: break
                if app.poll() is not None: raise RuntimeError('app exited')
                time.sleep(.05)
            positions = {(cell['x'], cell['y']) for cell in saved['cells']}
            if positions != {(0, 0), (6, 0), (12, 0)}: raise RuntimeError(f'wrong positions: {positions}')
            if saved['merges'][0]['restore'] != {'x': 6, 'y': 0}: raise RuntimeError('merged representative not recorded')
            inserted = next(cell for cell in saved['cells'] if cell['x'] == 6)
            if Path(inserted['imageFile']).read_bytes() != original or source.read_bytes() != original:
                raise RuntimeError('source or managed copy changed')
            log('PASS scrolled merged cell maps to representative; source and existing cells retained')
            success = True
    finally:
        if helper is not None and helper.poll() is None: helper.kill(); helper.wait(timeout=10)
        if app is not None and app.poll() is None: app.kill(); app.wait(timeout=10)
        x.XCloseDisplay(display)
        if success: shutil.rmtree(work)
        else: log(f'FAILED; preserved work={work} app_log={app_log}')


if __name__ == '__main__': main()
