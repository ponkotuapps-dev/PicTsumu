#!/usr/bin/env python3
"""Save through the Desktop UI and read the file URI from a separate X11 client."""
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
    japanese = '-Duser.language=ja' in os.environ.get('JAVA_TOOL_OPTIONS', '')
    work = Path(tempfile.mkdtemp(prefix='desktop-saved-clipboard-', dir=REPORTS))
    trace = REPORTS / (work.name + '.log')
    def log(message):
        line = time.strftime('%Y-%m-%dT%H:%M:%S%z') + ' ' + message
        print(line, flush=True)
        with trace.open('a') as stream:
            stream.write(line + '\n'); stream.flush(); os.fsync(stream.fileno())
    root = work / 'data/PicTsumu'; images = root / 'images'; images.mkdir(parents=True)
    output_dir = work / 'output'; output_dir.mkdir()
    source = images / '20261116-120000-1'; shutil.copyfile(FIXTURE, source)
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
            click(700, 590); time.sleep(1); screenshot('actions')
            click(590, 380); time.sleep(1); screenshot('copied')
            def status_pixels(stage):
                with Image.open(REPORTS / (work.name + '-' + stage + '.png')) as image:
                    region = image.convert('RGB').crop((192, 333, 470, 352))
                    return sum(1 for r, g, b in region.getdata() if min(r, g, b) > 120)
            if status_pixels('actions') >= 50 or status_pixels('copied') < 100:
                raise RuntimeError('copy success text did not appear inside the saved-result dialog')
            log('COPY_STATUS_VISIBLE')
            text = subprocess.check_output(['xclip', '-selection', 'clipboard', '-o', '-t', 'text/uri-list'], env=env, timeout=10).decode().strip()
            if text != expected.as_uri(): raise RuntimeError(f'clipboard URI mismatch: {text!r}')
            log('PASS separate X11 client received saved file URI')
            expected.unlink()  # The output belongs to this isolated test project.
            click(470 if japanese else 530, 395); time.sleep(2); screenshot('open-failure')
            before_path = REPORTS / (work.name + '-copied.png')
            failure_path = REPORTS / (work.name + '-open-failure.png')
            message_region = (185, 275, 700, 355)
            with Image.open(before_path) as before, Image.open(failure_path) as failure:
                if ImageChops.difference(before.crop(message_region), failure.crop(message_region)).getbbox() is None:
                    raise RuntimeError('opening a missing file did not show an error')
            click(650 if japanese else 675, 390); time.sleep(1); screenshot('retry-ready')
            with Image.open(before_path) as before, Image.open(REPORTS / (work.name + '-retry-ready.png')) as restored:
                if ImageChops.difference(before.crop(message_region), restored.crop(message_region)).getbbox() is not None:
                    raise RuntimeError('saved result dialog did not return after closing the error')
            click(470 if japanese else 530, 395); time.sleep(2); screenshot('open-failure-again')
            with Image.open(failure_path) as failure, Image.open(REPORTS / (work.name + '-open-failure-again.png')) as again:
                if ImageChops.difference(failure.crop(message_region), again.crop(message_region)).getbbox() is not None:
                    raise RuntimeError('retry did not show the same error')
            log('PASS missing image error can be dismissed and retried')
            click(650 if japanese else 675, 390); time.sleep(1)
            click(565 if japanese else 590, 395); time.sleep(2); screenshot('copy-failure')
            click(675, 370); time.sleep(1); screenshot('copy-retry-ready')
            click(565 if japanese else 590, 380); time.sleep(2); screenshot('copy-failure-again')
            copy_error_region = (245, 292, 650, 335)
            with Image.open(REPORTS / (work.name + '-copy-failure.png')) as first, Image.open(REPORTS / (work.name + '-copy-failure-again.png')) as second:
                if ImageChops.difference(first.crop(copy_error_region), second.crop(copy_error_region)).getbbox() is not None:
                    raise RuntimeError('copy retry did not show the same error')
            with Image.open(REPORTS / (work.name + '-copy-retry-ready.png')) as restored, Image.open(REPORTS / (work.name + '-copy-failure.png')) as failure:
                if ImageChops.difference(restored.crop(copy_error_region), failure.crop(copy_error_region)).getbbox() is None:
                    raise RuntimeError('copy error did not close')
            log('PASS missing file copy error can be dismissed and retried')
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
