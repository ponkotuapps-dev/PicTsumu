#!/usr/bin/env python3
"""Verify saving remains possible after a failed image import."""
import ctypes
import json
import os
from pathlib import Path
import select
import secrets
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
    work = Path(tempfile.mkdtemp(prefix='desktop-import-failure-save-', dir=REPORTS))
    trace = REPORTS / (work.name + '.log')
    def log(message):
        line = time.strftime('%Y-%m-%dT%H:%M:%S%z') + ' ' + message
        print(line, flush=True)
        with trace.open('a') as stream:
            stream.write(line + '\n'); stream.flush(); os.fsync(stream.fileno())
    root = work / 'data/PicTsumu'; images = root / 'images'; images.mkdir(parents=True)
    output_dir = work / 'output'; output_dir.mkdir()
    source = images / '20261116-120000-1'; shutil.copyfile(FIXTURE, source)
    # XTest のキー入力ではシフト付きのアンダースコアを扱わないため、
    # ランダム部分もそのまま入力できる文字だけにする。
    bad = Path('/tmp') / ('pictsumu-bad-' + secrets.token_hex(8))
    bad.mkdir(mode=0o700)
    (bad / 'bad.png').write_bytes(b'not a png')
    (root / 'project.json').write_text(json.dumps({'version': 1, 'table': {'revision': 0, 'columns': 1, 'rows': 1,
        'cells': [{'x': 0, 'y': 0, 'imageFile': str(source), 'sourceSize': {'width': 19, 'height': 13}}],
        'merges': [], 'output': {'nameTemplate': 'Image share'}}}))
    prefs = root / 'preferences'; prefs.mkdir()
    (prefs / 'prefs-YXBw.json').write_text(json.dumps({'desktopOutputFolder': str(output_dir)}))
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
        x.XStringToKeysym.argtypes = [ctypes.c_char_p]; x.XStringToKeysym.restype = ctypes.c_ulong
        x.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]; x.XKeysymToKeycode.restype = ctypes.c_uint
        t.XTestFakeKeyEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
        t.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
        t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
        display = x.XOpenDisplay(display_name.encode())
        if not display: raise RuntimeError('cannot connect to Xvfb')
        def click(px, py):
            t.XTestFakeMotionEvent(display, -1, px, py, 0)
            t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
        def key(name):
            code = x.XKeysymToKeycode(display, x.XStringToKeysym(name.encode()))
            if not code: raise RuntimeError(f'no key for {name}')
            t.XTestFakeKeyEvent(display, code, 1, 0); t.XTestFakeKeyEvent(display, code, 0, 0); x.XFlush(display)
        def screenshot(stage):
            subprocess.run(['import', '-window', 'root', str(REPORTS / (work.name + '-' + stage + '.png'))], env=env, check=True, timeout=10)
        with (REPORTS / (work.name + '-app.log')).open('ab') as output:
            app = subprocess.Popen([str(APP)], cwd='/', env=env, stdout=output, stderr=subprocess.STDOUT)
            log(f'APP_STARTED pid={app.pid}')
            time.sleep(4); screenshot('table'); click(236, 320); time.sleep(1)
            for char in str(bad / 'bad.png'):
                key({'/': 'slash', '.': 'period', '-': 'minus', '_': 'underscore'}.get(char, char))
            key('Return'); log('INVALID_IMAGE_SELECTED'); time.sleep(3); screenshot('error')
            if 'unknown image format' not in (REPORTS / (work.name + '-app.log')).read_text():
                raise RuntimeError('invalid image did not reach renderer failure')
            log('IMPORT_FAILURE_CONFIRMED')
            saved_table = json.loads((root / 'project.json').read_text())['table']
            if len(saved_table['cells']) != 1 or not source.is_file(): raise RuntimeError('failed import changed table')
            log('ORIGINAL_TABLE_RETAINED')
            click(675, 390); time.sleep(1); click(713, 72); time.sleep(3); click(100, 608)
            expected = output_dir / 'Image share.png'
            deadline = time.monotonic() + 20
            while not expected.is_file() and time.monotonic() < deadline: time.sleep(.1)
            if not expected.is_file(): raise RuntimeError('save did not complete')
            with Image.open(expected) as image:
                image.load()
                if image.format != 'PNG' or image.size != (19, 13):
                    raise RuntimeError(f'unexpected saved image: {image.format} {image.size}')
                if image.convert('RGBA').getchannel('A').getextrema() != (255, 255):
                    raise RuntimeError('saved image unexpectedly contains transparency')
                with Image.open(source) as original:
                    difference = ImageChops.difference(image.convert('RGB'), original.convert('RGB'))
                    if difference.getbbox() is not None:
                        raise RuntimeError(f'saved image pixels differ: {difference.getbbox()}')
            log('IMAGE_DECODED PNG 19x13')
            log('IMAGE_PIXELS_MATCH source')
            time.sleep(1); screenshot('saved'); log('IMAGE_SAVED')
            click(700, 590); time.sleep(1); screenshot('actions')
            click(590, 380); time.sleep(1); screenshot('copied')
            text = subprocess.check_output(['xclip', '-selection', 'clipboard', '-o', '-t', 'text/uri-list'], env=env, timeout=10).decode().strip()
            if text != expected.as_uri(): raise RuntimeError(f'clipboard URI mismatch: {text!r}')
            log('PASS separate X11 client received saved file URI')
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
        shutil.rmtree(bad)
        if success: shutil.rmtree(work)
        else: log(f'FAILED; preserved work={work}')


if __name__ == '__main__': main()
