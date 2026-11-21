#!/usr/bin/env python3
"""Linux Desktop picker and import cancellation in an isolated Xvfb session.

Run inside Xvfb with a memory-limited scope after building the distributable.
Only a symlink to a tiny fixture is made in /tmp; project data is on disk.
"""
import ctypes
import json
import os
from pathlib import Path
import select
import shutil
import signal
import subprocess
import sys
import tempfile
import time

from PIL import Image
from desktop_ui_parent_death import APP, FIXTURE, REPORTS, ROOT


def main():
    direct_cancel = '--direct-cancel' in sys.argv
    real_cancel = '--real-cancel' in sys.argv or direct_cancel
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    if 'DISPLAY' not in os.environ or not APP.is_file() or not FIXTURE.is_file():
        raise RuntimeError('run under Xvfb after building the distributable')
    work = Path(tempfile.mkdtemp(prefix='desktop-import-ui-', dir=REPORTS))
    alias = Path('/tmp') / ('pictsumu-' + os.urandom(8).hex())
    alias.mkdir()
    trace = REPORTS / (work.name + '.log')
    app_log = REPORTS / (work.name + '-app.log')
    progress_screen = REPORTS / (work.name + '-progress.png')
    after_screen = REPORTS / (work.name + '-after.png')
    def log(message):
        line = f'{time.strftime("%Y-%m-%dT%H:%M:%S%z")} {message}'
        print(line, flush=True)
        with trace.open('a') as stream:
            stream.write(line + '\n'); stream.flush(); os.fsync(stream.fileno())

    source = work / 'source.png'
    if real_cancel and not direct_cancel:
        Image.new('RGB', (1024, 1024), (25, 100, 175)).save(source)
    else:
        shutil.copyfile(FIXTURE, source)
    original = source.read_bytes()
    (alias / 'source.png').symlink_to(source)
    marker = work / 'renderer.pid'
    renderer = work / 'renderer'
    real_renderer = ROOT / 'renderer/target/debug/pictsumu-renderer-cli'
    if not real_renderer.is_file(): raise RuntimeError('build the debug renderer first')
    status_file = work / 'renderer-status'
    child_file = work / 'renderer-child.pid'
    wrapper_file = work / 'renderer-wrapper.pid'
    if real_cancel and not direct_cancel:
        renderer.write_text(f'''#!/usr/bin/env python3
import os, signal, subprocess, sys
marker = {str(marker)!r}
real = {str(real_renderer)!r}
if os.path.exists(marker): os.execv(real, [real] + sys.argv[1:])
def write_pid(path, pid):
    with open(path + '.tmp', 'w') as f: f.write(str(pid))
    os.replace(path + '.tmp', path)
write_pid({str(wrapper_file)!r}, os.getpid())
child = subprocess.Popen([real] + sys.argv[1:], stdin=sys.stdin.buffer, stdout=subprocess.PIPE)
write_pid({str(child_file)!r}, child.pid)
def cancel(signum, frame):
    try:
        os.kill(child.pid, signal.SIGTERM)
        os.kill(child.pid, signal.SIGCONT)
    except ProcessLookupError: pass
signal.signal(signal.SIGTERM, cancel)
for line in child.stdout:
    if line.startswith(b'PROGRESS ') and not os.path.exists(marker):
        os.kill(child.pid, signal.SIGSTOP)
        with open(marker, 'w') as f: f.write(str(os.getpid()))
    sys.stdout.buffer.write(line); sys.stdout.buffer.flush()
code = child.wait()
with open({str(status_file)!r}, 'w') as f: f.write(str(code))
sys.exit(code if code >= 0 else 128 - code)
''')
    elif not direct_cancel:
        renderer.write_text(f"#!/bin/sh\nif [ -f '{marker}' ]; then exec '{real_renderer}' \"$@\"; fi\nprintf '%s' $$ > '{marker}'\ntrap 'exit 4' TERM\nwhile :; do sleep .1; done\n")
    if not direct_cancel: renderer.chmod(0o755)
    env = os.environ.copy(); env['XDG_DATA_HOME'] = str(work / 'data'); env['PICTSUMU_ENGINE_CLI'] = str(real_renderer if direct_cancel else renderer)
    x = ctypes.CDLL('libX11.so.6'); t = ctypes.CDLL('libXtst.so.6')
    x.XOpenDisplay.argtypes = [ctypes.c_char_p]; x.XOpenDisplay.restype = ctypes.c_void_p
    x.XCloseDisplay.argtypes = [ctypes.c_void_p]; x.XFlush.argtypes = [ctypes.c_void_p]
    x.XStringToKeysym.argtypes = [ctypes.c_char_p]; x.XStringToKeysym.restype = ctypes.c_ulong
    x.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]; x.XKeysymToKeycode.restype = ctypes.c_uint
    t.XTestFakeKeyEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    t.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
    t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    display = x.XOpenDisplay(os.environ['DISPLAY'].encode())
    if not display: raise RuntimeError('cannot connect to Xvfb')
    def click(px, py):
        t.XTestFakeMotionEvent(display, -1, px, py, 0)
        t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
    def key(name):
        code = x.XKeysymToKeycode(display, x.XStringToKeysym(name.encode()))
        if not code: raise RuntimeError(f'no key for {name}')
        t.XTestFakeKeyEvent(display, code, 1, 0); t.XTestFakeKeyEvent(display, code, 0, 0); x.XFlush(display)
    def screenshot(path):
        subprocess.run(['import', '-window', 'root', str(path)], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5)
    app = None; worker_fd = None; child_fd = None; success = False
    try:
        with app_log.open('ab') as output:
            app = subprocess.Popen([str(APP)], cwd='/', env=env, stdout=output, stderr=subprocess.STDOUT)
            log(f'APP_STARTED pid={app.pid}')
            time.sleep(4)
            if app.poll() is not None: raise RuntimeError('app did not start')
            click(160, 320); time.sleep(1)
            for char in str(alias / 'source.png'):
                key({'/': 'slash', '.': 'period', '-': 'minus', '_': 'underscore'}.get(char, char))
            key('Return'); log('IMAGE_SELECTED')
            end = time.monotonic() + 15
            worker = None
            while worker is None and time.monotonic() < end:
                if app.poll() is not None: raise RuntimeError('app exited during import')
                if real_cancel and not direct_cancel:
                    if worker_fd is None and wrapper_file.exists(): worker_fd = os.pidfd_open(int(wrapper_file.read_text()))
                    if child_fd is None and child_file.exists(): child_fd = os.pidfd_open(int(child_file.read_text()))
                    if '--inject-cleanup-failure' in sys.argv and worker_fd is not None and child_fd is not None:
                        log('INJECTED_FAILURE_BEFORE_PROGRESS')
                        raise RuntimeError('injected cleanup verification failure')
                if direct_cancel:
                    for task in Path(f'/proc/{app.pid}/task').iterdir():
                        try:
                            for pid in (task / 'children').read_text().split():
                                args = Path(f'/proc/{pid}/cmdline').read_bytes().split(b'\0')
                                if b'thumbnail' in args and args[0] == os.fsencode(real_renderer): worker = int(pid); break
                        except FileNotFoundError: continue
                        if worker is not None: break
                elif marker.exists(): worker = int(marker.read_text())
                if worker is None: time.sleep(.01)
            if worker is None: raise RuntimeError('thumbnail renderer did not start')
            if worker_fd is None: worker_fd = os.pidfd_open(worker)
            if direct_cancel:
                deadline = time.monotonic() + 5
                while time.monotonic() < deadline:
                    status = Path(f'/proc/{worker}/status').read_text()
                    caught = next(line for line in status.splitlines() if line.startswith('SigCgt:'))
                    if int(caught.split()[1], 16) & (1 << (signal.SIGTERM - 1)): break
                    time.sleep(.001)
                else: raise RuntimeError('renderer did not install SIGTERM handler')
                signal.pidfd_send_signal(worker_fd, signal.SIGSTOP)
            elif real_cancel and child_fd is None: child_fd = os.pidfd_open(int(child_file.read_text()))
            log(f'THUMBNAIL_STARTED pid={worker}')
            time.sleep(.5); screenshot(progress_screen)
            click(670, 396); log('CANCEL_CLICKED')
            if direct_cancel:
                time.sleep(.1)
                signal.pidfd_send_signal(worker_fd, signal.SIGCONT)
            poller = select.poll(); poller.register(worker_fd, select.POLLIN)
            if not poller.poll(10_000): raise RuntimeError('thumbnail renderer did not stop')
            log('THUMBNAIL_EXITED')
            if real_cancel and not direct_cancel and status_file.read_text() != '4':
                raise RuntimeError('real renderer did not report cancellation')
            images = work / 'data/PicTsumu/images'
            end = time.monotonic() + 10
            while images.exists() and list(images.iterdir()) and time.monotonic() < end: time.sleep(.05)
            if images.exists() and list(images.iterdir()): raise RuntimeError('managed import files remain')
            if source.read_bytes() != original: raise RuntimeError('selected image changed')
            project = work / 'data/PicTsumu/project.json'
            if project.exists() and json.loads(project.read_text())['table']['cells']: raise RuntimeError('table changed')
            time.sleep(.5); screenshot(after_screen)
            with Image.open(progress_screen) as before, Image.open(after_screen) as after:
                if before.convert('RGB').getpixel((200, 270)) == after.convert('RGB').getpixel((200, 270)):
                    raise RuntimeError('import dialog or underlying cell menu remained open')
            log(f'PASS source and empty table retained; temporary files removed; screenshots={progress_screen},{after_screen}')
            click(160, 320); time.sleep(1)
            for char in str(alias / 'source.png'):
                key({'/': 'slash', '.': 'period', '-': 'minus', '_': 'underscore'}.get(char, char))
            key('Return'); log('IMAGE_SELECTED_AGAIN')
            end = time.monotonic() + 15
            saved = None
            while time.monotonic() < end:
                if app.poll() is not None: raise RuntimeError('app exited during second import')
                if project.exists():
                    saved = json.loads(project.read_text())
                    if saved['table']['cells']: break
                time.sleep(.1)
            if not saved or not saved['table']['cells']: raise RuntimeError('second import did not update table')
            managed = Path(saved['table']['cells'][0]['imageFile'])
            if managed.read_bytes() != original or not managed.with_name(managed.name + '.thum').is_file():
                raise RuntimeError('successful import did not retain the image and thumbnail')
            if source.read_bytes() != original: raise RuntimeError('selected image changed after successful import')
            log('PASS retry imported image and thumbnail with real renderer')
            success = True
    finally:
        if child_fd is not None:
            try: signal.pidfd_send_signal(child_fd, signal.SIGKILL)
            except ProcessLookupError: pass
            poller = select.poll(); poller.register(child_fd, select.POLLIN)
            if not poller.poll(5000): raise RuntimeError('renderer child did not exit during cleanup')
            log('CHILD_CLEANED')
            os.close(child_fd)
        if worker_fd is not None:
            try: signal.pidfd_send_signal(worker_fd, signal.SIGKILL)
            except ProcessLookupError: pass
            poller = select.poll(); poller.register(worker_fd, select.POLLIN)
            if not poller.poll(5000): raise RuntimeError('renderer wrapper did not exit during cleanup')
            log('WORKER_CLEANED')
            os.close(worker_fd)
        if app is not None and app.poll() is None: app.kill(); app.wait(timeout=10)
        x.XCloseDisplay(display)
        shutil.rmtree(alias)
        if success: shutil.rmtree(work)
        else: log(f'FAILED; preserved work={work} app_log={app_log}')


if __name__ == '__main__': main()
