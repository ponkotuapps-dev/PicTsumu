#!/usr/bin/env python3
"""Exercise Desktop temporary-work cleanup via an isolated X11 session."""
import ctypes
import os
from pathlib import Path
import select
import shutil
import subprocess
import tempfile
import time

from desktop_ui_parent_death import APP, REPORTS


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    work = Path(tempfile.mkdtemp(prefix='desktop-work-ui-', dir=REPORTS))
    trace = REPORTS / (work.name + '.log')
    def log(message):
        line = time.strftime('%Y-%m-%dT%H:%M:%S%z') + ' ' + message
        print(line, flush=True)
        with trace.open('a') as f:
            f.write(line + '\n'); f.flush(); os.fsync(f.fileno())
    reader, writer = os.pipe(); xvfb = app = display = None; success = False
    try:
        xvfb = subprocess.Popen(['Xvfb', '-displayfd', str(writer), '-screen', '0', '1024x768x24', '-nolisten', 'tcp'],
                                pass_fds=(writer,), stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        os.close(writer); writer = None
        if not select.select([reader], [], [], 15)[0]: raise RuntimeError('Xvfb did not start')
        display_name = ':' + os.read(reader, 32).decode().strip()
        env = os.environ.copy(); env.update(DISPLAY=display_name, XDG_DATA_HOME=str(work / 'data'), LANG='en_US.UTF-8'); env.pop('PICTSUMU_ENGINE_CLI', None)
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
            log(f'APP_STARTED pid={app.pid}'); time.sleep(5)
            images = work / 'data/PicTsumu/images'; images.mkdir(parents=True, exist_ok=True)
            leftover = images / '.import-interrupted.tmp'; leftover.write_bytes(b'partial')
            keep = images / 'unrelated'; keep.write_bytes(b'keep')
            click(180, 72); time.sleep(2); screenshot('settings'); log('SETTINGS_OPENED')
            t.XTestFakeMotionEvent(display, -1, 700, 570, 0)
            for _ in range(5):
                t.XTestFakeButtonEvent(display, 5, 1, 0); t.XTestFakeButtonEvent(display, 5, 0, 0)
            x.XFlush(display); time.sleep(1); screenshot('scrolled'); log('SCROLLED')
            click(230, 608); time.sleep(1); screenshot('dialog'); log('DIALOG_OPENED')
            click(396, 370); time.sleep(.5)
            if leftover.read_bytes() != b'partial': raise RuntimeError('cancel changed the temporary file')
            log('CANCEL_PRESERVED')
            click(230, 608); time.sleep(.5); click(530, 370)
            deadline = time.monotonic() + 10
            while leftover.exists() and time.monotonic() < deadline: time.sleep(.1)
            if leftover.exists() or keep.read_bytes() != b'keep': raise RuntimeError('cleanup result incorrect')
            time.sleep(.5); screenshot('completed'); log('PASS cleanup removed recognized work and preserved unrelated file')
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
