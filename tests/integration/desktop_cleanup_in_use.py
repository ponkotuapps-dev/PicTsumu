#!/usr/bin/env python3
"""Exercise Desktop's deferred image cleanup with a real child and UI in Xvfb."""
import ctypes
import json
import os
from pathlib import Path
import select
import shutil
import subprocess
import tempfile
import time

from desktop_ui_parent_death import APP, FIXTURE, REPORTS, ROOT


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    work = Path(tempfile.mkdtemp(prefix='desktop-cleanup-in-use-', dir=REPORTS))
    trace = REPORTS / (work.name + '.log')
    def log(message):
        line = time.strftime('%Y-%m-%dT%H:%M:%S%z') + ' ' + message
        print(line, flush=True)
        with trace.open('a') as output:
            output.write(line + '\n'); output.flush(); os.fsync(output.fileno())
    root = work / 'data/PicTsumu'
    images = root / 'images'; images.mkdir(parents=True)
    source = images / '20261116-120000-1'; shutil.copyfile(FIXTURE, source)
    thumb = images / (source.name + '.thum'); shutil.copyfile(FIXTURE, thumb)
    (root / 'project.json').write_text(json.dumps({'version': 1, 'table': {'revision': 0, 'columns': 1, 'rows': 1,
        'cells': [{'x': 0, 'y': 0, 'imageFile': str(source), 'sourceSize': {'width': 19, 'height': 13}}],
        'merges': [], 'output': {'nameTemplate': 'Cleanup'}}}))
    marker = root / '.input-owners.lock'; marker.write_bytes(b'PicTsumu Desktop inputs v1\n')
    reader, writer = os.pipe(); xvfb = app = worker = display = None
    success = False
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
        if not display: raise RuntimeError('XOpenDisplay failed')
        def click(px, py):
            t.XTestFakeMotionEvent(display, -1, px, py, 0)
            t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
        def screenshot(stage):
            subprocess.run(['import', '-window', 'root', str(REPORTS / (work.name + '-' + stage + '.png'))],
                           env=env, check=True, timeout=10)
        cli = ROOT / 'renderer/target/debug/pictsumu-renderer-cli'
        worker = subprocess.Popen([str(cli), '--desktop-parent-pipe', '--desktop-request-stdin', '--desktop-input-lock', str(marker), 'thumbnail', '-'],
                                  stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        inode = str(marker.stat().st_ino)
        def worker_has_lock():
            return any(len(fields := line.split()) >= 6 and fields[1] == 'POSIX' and fields[4] == str(worker.pid)
                       and fields[5].rsplit(':', 1)[-1] == inode for line in Path('/proc/locks').read_text().splitlines())
        deadline = time.monotonic() + 10
        while not worker_has_lock():
            if worker.poll() is not None or time.monotonic() >= deadline: raise RuntimeError('worker did not acquire input lock')
            time.sleep(.02)
        log(f'WORKER_LOCKED pid={worker.pid}')
        with (REPORTS / (work.name + '-app.log')).open('ab') as output:
            app = subprocess.Popen([str(APP)], cwd='/', env=env, stdout=output, stderr=subprocess.STDOUT)
            log(f'APP_STARTED pid={app.pid}')
            time.sleep(4)
            if app.poll() is not None: raise RuntimeError('app exited')
            screenshot('initial')
            click(110, 185); time.sleep(1); screenshot('confirmation')
            log('RESET_DIALOG_OPENED')
            click(654, 380); time.sleep(2); screenshot('after-confirm')
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                table = json.loads((root / 'project.json').read_text())['table']
                if not table['cells']: break
                time.sleep(.1)
            else: raise RuntimeError('table was not reset')
            if not source.exists() or not thumb.exists(): raise RuntimeError('in-use images were removed')
            log('PASS table reset; images retained while worker is running')
            worker.stdin.close()
            if worker.wait(timeout=10) == 0: raise RuntimeError('truncated request unexpectedly succeeded')
            deadline = time.monotonic() + 15
            while (source.exists() or thumb.exists()) and time.monotonic() < deadline: time.sleep(.1)
            if source.exists() or thumb.exists(): raise RuntimeError('deferred images were not removed')
            log('PASS deferred images removed after worker exit')
            success = True
    finally:
        if worker is not None and worker.poll() is None: worker.kill(); worker.wait(timeout=10)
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
