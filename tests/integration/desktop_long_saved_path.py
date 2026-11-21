#!/usr/bin/env python3
"""Save to a long path and scroll the saved-result dialog under Xvfb."""
import ctypes
import json
import os
import re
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
    japanese = '-Duser.language=ja' in os.environ.get('JAVA_TOOL_OPTIONS', '')
    work = Path(tempfile.mkdtemp(prefix='desktop-saved-clipboard-', dir=REPORTS))
    trace = REPORTS / (work.name + '.log')
    def log(message):
        line = time.strftime('%Y-%m-%dT%H:%M:%S%z') + ' ' + message
        print(line, flush=True)
        with trace.open('a') as stream:
            stream.write(line + '\n'); stream.flush(); os.fsync(stream.fileno())
    root = work / 'data/PicTsumu'; images = root / 'images'; images.mkdir(parents=True)
    output_dir = work / 'output'
    for i in range(16): output_dir = output_dir / (str(i) + 'x' * 120)
    output_dir.mkdir(parents=True)
    source = images / '20261116-120000-1'; shutil.copyfile(FIXTURE, source)
    (root / 'project.json').write_text(json.dumps({'version': 1, 'table': {'revision': 0, 'columns': 1, 'rows': 1,
        'cells': [{'x': 0, 'y': 0, 'imageFile': str(source), 'sourceSize': {'width': 19, 'height': 13}}],
        'merges': [], 'output': {'nameTemplate': 'Image share'}}}))
    prefs = root / 'preferences'; prefs.mkdir()
    (prefs / 'prefs-YXBw.json').write_text(json.dumps({'desktopOutputFolder': str(output_dir), 'theme': os.environ.get('PICTSUMU_TEST_THEME', 'System')}))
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
        x.XResizeWindow.argtypes = [ctypes.c_void_p, ctypes.c_ulong, ctypes.c_uint, ctypes.c_uint]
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
            time.sleep(4); click(713, 72); time.sleep(3); click(100, 608)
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
            with Image.open(REPORTS / (work.name + '-saved.png')) as image:
                image = image.convert('RGB')
                if image.getpixel((150, 400)) == image.getpixel((150, 550)):
                    raise RuntimeError('save snackbar covers the middle of the window')
            log('PASS long save snackbar remains bounded')
            click(680 if japanese else 700, 570 if japanese else 590); time.sleep(1); screenshot('actions')
            t.XTestFakeMotionEvent(display, -1, 400, 300, 0); x.XFlush(display)
            for _ in range(8):
                t.XTestFakeButtonEvent(display, 5, 1, 0); t.XTestFakeButtonEvent(display, 5, 0, 0); x.XFlush(display); time.sleep(.1)
            time.sleep(1); screenshot('long-scrolled')
            with Image.open(REPORTS / (work.name + '-actions.png')) as before, Image.open(REPORTS / (work.name + '-long-scrolled.png')) as after:
                if ImageChops.difference(before.crop((185, 190, 700, 430)), after.crop((185, 190, 700, 430))).getbbox() is None:
                    raise RuntimeError('long path did not scroll')
            log('PASS long saved path scrolled')
            expected.unlink()  # This output belongs to the isolated test project.
            click(470 if japanese else 530, 480); time.sleep(2); screenshot('long-error')
            log('LONG_ERROR_REQUESTED')
            t.XTestFakeMotionEvent(display, -1, 400, 300, 0); x.XFlush(display)
            for _ in range(12):
                t.XTestFakeButtonEvent(display, 5, 1, 0); t.XTestFakeButtonEvent(display, 5, 0, 0); x.XFlush(display); time.sleep(.1)
            time.sleep(1); screenshot('long-error-scrolled')
            with Image.open(REPORTS / (work.name + '-long-error.png')) as before, Image.open(REPORTS / (work.name + '-long-error-scrolled.png')) as after:
                if ImageChops.difference(before.crop((190, 115, 700, 510)), after.crop((190, 115, 700, 510))).getbbox() is None:
                    raise RuntimeError('long error did not scroll')
            log('PASS long error scrolled')
            tree = subprocess.check_output(['xwininfo', '-root', '-tree'], env=env, text=True, timeout=10)
            match = re.search(r'(0x[0-9a-fA-F]+)\s+"PicTsumu"', tree)
            if match is None: raise RuntimeError('application window not found')
            x.XResizeWindow(display, int(match.group(1), 16), 400, 500); x.XFlush(display)
            time.sleep(1); screenshot('narrow-error')
            t.XTestFakeMotionEvent(display, -1, 250, 300, 0); x.XFlush(display)
            for _ in range(8):
                t.XTestFakeButtonEvent(display, 5, 1, 0); t.XTestFakeButtonEvent(display, 5, 0, 0); x.XFlush(display); time.sleep(.1)
            time.sleep(1); screenshot('narrow-error-scrolled')
            with Image.open(REPORTS / (work.name + '-narrow-error.png')) as before, Image.open(REPORTS / (work.name + '-narrow-error-scrolled.png')) as after:
                if ImageChops.difference(before.crop((110, 75, 380, 450)), after.crop((110, 75, 380, 450))).getbbox() is None:
                    raise RuntimeError('long error did not scroll in narrow window')
            click(350, 500); time.sleep(1); screenshot('narrow-result-restored')
            with Image.open(REPORTS / (work.name + '-narrow-error-scrolled.png')) as error, Image.open(REPORTS / (work.name + '-narrow-result-restored.png')) as restored:
                if ImageChops.difference(error.crop((110, 75, 380, 450)), restored.crop((110, 75, 380, 450))).getbbox() is None:
                    raise RuntimeError('narrow error dialog did not close')
            log('PASS narrow error scroll and close')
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
