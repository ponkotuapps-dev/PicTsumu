#!/usr/bin/env python3
"""Linux: verify preview recovery around an abruptly terminated Desktop app.

Uses a disposable packaged app and Xvfb, with all files on the test-reports disk.
Run under a memory-limited scope; never use on a real project directory.
"""
import ctypes
import json
import os
from pathlib import Path
import select
import shutil
import signal
import subprocess
import tempfile
import time

from desktop_ui_parent_death import APP, REPORTS, ROOT


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    work = Path(tempfile.mkdtemp(prefix='desktop-preview-death-', dir=REPORTS))
    trace = REPORTS / (work.name + '.log')
    app_log = REPORTS / (work.name + '-app.log')
    def log(message):
        line = f'{time.strftime("%Y-%m-%dT%H:%M:%S%z")} {message}'
        print(line, flush=True)
        with trace.open('a') as stream:
            stream.write(line + '\n'); stream.flush(); os.fsync(stream.fileno())

    root = work / 'data/PicTsumu'
    images = root / 'images'
    images.mkdir(parents=True)
    source = images / '20261116-120000-1'
    # A bounded progressive image keeps the real decoder alive long enough to observe its locks.
    fixture = ROOT / 'appAndroid/src/androidTest/assets/progressive-cancel.jpg'
    shutil.copyfile(fixture, source)
    original = source.read_bytes()
    project = {'version': 1, 'table': {'revision': 0, 'columns': 1, 'rows': 1,
        'cells': [{'x': 0, 'y': 0, 'imageFile': str(source), 'sourceSize': {'width': 4096, 'height': 4096}}],
        'merges': [], 'output': {'nameTemplate': 'PreviewDeath'}}}
    (root / 'project.json').write_text(json.dumps(project))
    read_fd, write_fd = os.pipe()
    xvfb = None
    app = None
    worker_fd = None
    connection = None
    success = False
    try:
        xvfb = subprocess.Popen(['Xvfb', '-displayfd', str(write_fd), '-screen', '0', '1024x768x24', '-nolisten', 'tcp'],
                                pass_fds=(write_fd,), stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        os.close(write_fd); write_fd = None
        if not select.select([read_fd], [], [], 15)[0]: raise RuntimeError('Xvfb did not start')
        display = ':' + os.read(read_fd, 32).decode().strip()
        env = os.environ.copy()
        env.update(DISPLAY=display, XDG_DATA_HOME=str(work / 'data'))
        env.pop('PICTSUMU_ENGINE_CLI', None)
        x11 = ctypes.CDLL('libX11.so.6'); xtest = ctypes.CDLL('libXtst.so.6')
        x11.XOpenDisplay.argtypes = [ctypes.c_char_p]; x11.XOpenDisplay.restype = ctypes.c_void_p
        x11.XFlush.argtypes = [ctypes.c_void_p]; x11.XCloseDisplay.argtypes = [ctypes.c_void_p]
        xtest.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
        xtest.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
        connection = x11.XOpenDisplay(display.encode())
        if not connection: raise RuntimeError('cannot connect to Xvfb')
        def click(x, y):
            xtest.XTestFakeMotionEvent(connection, -1, x, y, 0)
            xtest.XTestFakeButtonEvent(connection, 1, 1, 0); xtest.XTestFakeButtonEvent(connection, 1, 0, 0)
            x11.XFlush(connection)
        def children(pid):
            result = set()
            for path in Path(f'/proc/{pid}/task').glob('*/children'):
                try: result.update(map(int, path.read_text().split()))
                except (FileNotFoundError, ProcessLookupError): pass
            return result
        def has_lock(pid, marker):
            try:
                inode = str(marker.stat().st_ino)
                return any(len(fields := line.split()) >= 6 and fields[1] == 'POSIX' and fields[4] == str(pid)
                           and fields[5].rsplit(':', 1)[-1] == inode for line in Path('/proc/locks').read_text().splitlines())
            except FileNotFoundError: return False
        def start(output):
            return subprocess.Popen([str(APP)], cwd='/', env=env, stdout=output, stderr=subprocess.STDOUT)
        with app_log.open('ab') as output:
            app = start(output); log(f'APP_STARTED pid={app.pid}')
            time.sleep(3)
            click(713, 72); log('SAVE_TAB_OPENED')
            deadline = time.monotonic() + 20
            selected = None
            while time.monotonic() < deadline and selected is None:
                if app.poll() is not None: raise RuntimeError('app exited before preview')
                for pid in children(app.pid):
                    try:
                        args = Path(f'/proc/{pid}/cmdline').read_bytes().split(b'\0')
                        if b'--desktop-preview-lock' not in args: continue
                        marker = Path(os.fsdecode(args[args.index(b'--desktop-preview-lock') + 1]))
                        fd = os.pidfd_open(pid)
                        if has_lock(pid, marker):
                            signal.pidfd_send_signal(fd, signal.SIGSTOP)
                            if has_lock(pid, marker): selected = (pid, fd, marker.parent); break
                            signal.pidfd_send_signal(fd, signal.SIGCONT)
                        os.close(fd)
                    except (FileNotFoundError, ProcessLookupError, IndexError): pass
                time.sleep(.001)
            if selected is None:
                subprocess.run(['import', '-window', 'root', str(REPORTS / (work.name + '-timeout.png'))],
                               env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=10)
                raise RuntimeError('could not observe preview renderer holding its lock')
            pid, worker_fd, preview = selected
            input_marker = root / '.input-owners.lock'
            if not has_lock(pid, input_marker): raise RuntimeError('renderer does not hold input lock')
            orphan = images / '20261116-120000-2'
            partial = images / '.import-interrupted.tmp'
            orphan.write_bytes(b'orphan'); partial.write_bytes(b'interrupted')
            log(f'PREVIEW_LOCKED pid={pid} directory={preview.name}; stopping parent')
            app.kill(); app.wait(timeout=10); app = None
            app = start(output); log(f'APP_RESTARTED pid={app.pid}; worker remains stopped')
            time.sleep(4)
            if app.poll() is not None: raise RuntimeError('second app exited')
            if not preview.is_dir(): raise RuntimeError('live renderer preview was removed')
            if not orphan.exists() or not partial.exists(): raise RuntimeError('input recovery ran while renderer still held its lock')
            log('PASS live renderer preview and managed inputs retained')
            signal.pidfd_send_signal(worker_fd, signal.SIGKILL)
            poll = select.poll(); poll.register(worker_fd, select.POLLIN)
            if not poll.poll(10_000): raise RuntimeError('renderer did not exit')
            log('RENDERER_KILLED')
            app.kill(); app.wait(timeout=10); app = start(output)
            log(f'APP_RESTARTED_AGAIN pid={app.pid}')
            deadline = time.monotonic() + 15
            while (preview.exists() or orphan.exists() or partial.exists()) and time.monotonic() < deadline:
                if app.poll() is not None: raise RuntimeError('third app exited')
                time.sleep(.1)
            if preview.exists(): raise RuntimeError('abandoned preview was not recovered')
            if orphan.exists() or partial.exists(): raise RuntimeError('abandoned inputs were not recovered')
            if source.read_bytes() != original: raise RuntimeError('source changed')
            log('PASS abandoned preview and managed inputs recovered; source retained')
            success = True
    finally:
        if worker_fd is not None:
            try: signal.pidfd_send_signal(worker_fd, signal.SIGKILL)
            except ProcessLookupError: pass
            os.close(worker_fd)
        if app is not None and app.poll() is None:
            app.kill(); app.wait(timeout=10)
        if connection is not None: x11.XCloseDisplay(connection)
        if xvfb is not None:
            xvfb.terminate()
            try: xvfb.wait(timeout=10)
            except subprocess.TimeoutExpired: xvfb.kill(); xvfb.wait(timeout=10)
        os.close(read_fd)
        if write_fd is not None: os.close(write_fd)
        if success: shutil.rmtree(work)
        else: log(f'FAILED; preserved work={work} app_log={app_log}')


if __name__ == '__main__': main()
