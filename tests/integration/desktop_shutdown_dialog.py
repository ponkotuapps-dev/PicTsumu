#!/usr/bin/env python3
"""Check the actual Desktop shutdown dialog while a small preview is stopping."""
import ctypes
import json
import os
import re
import select
import signal
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from PIL import Image, ImageChops

from desktop_ui_parent_death import APP, FIXTURE, REPORTS, ROOT


class ClientData(ctypes.Union):
    _fields_ = [('l', ctypes.c_long * 5), ('pad', ctypes.c_byte * 20)]


class ClientMessage(ctypes.Structure):
    _fields_ = [('type', ctypes.c_int), ('serial', ctypes.c_ulong), ('send_event', ctypes.c_int),
                ('display', ctypes.c_void_p), ('window', ctypes.c_ulong), ('message_type', ctypes.c_ulong),
                ('format', ctypes.c_int), ('data', ClientData)]


class XEvent(ctypes.Union):
    _fields_ = [('client', ClientMessage), ('pad', ctypes.c_long * 24)]


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    work = Path(tempfile.mkdtemp(prefix='desktop-shutdown-', dir=REPORTS))
    real = '--real' in sys.argv
    project = work / 'data/PicTsumu'
    images = project / 'images'
    images.mkdir(parents=True)
    source = images / '20261116-120000-1'
    shutil.copyfile(ROOT / 'appAndroid/src/androidTest/assets/progressive-cancel.jpg' if real else FIXTURE, source)
    width, height = (4096, 4096) if real else (19, 13)
    original = source.read_bytes()
    (project / 'project.json').write_text(json.dumps({'version': 1, 'table': {
        'revision': 0, 'columns': 1, 'rows': 1,
        'cells': [{'x': 0, 'y': 0, 'imageFile': str(source), 'sourceSize': {'width': width, 'height': height}}],
        'merges': [], 'output': {'nameTemplate': 'ShutdownTest'}}}))
    if os.environ.get('PICTSUMU_TEST_THEME'):
        preferences = project / 'preferences'
        preferences.mkdir()
        (preferences / 'prefs-YXBw.json').write_text(json.dumps({'theme': os.environ['PICTSUMU_TEST_THEME']}))
    started = work / 'started'
    renderer = work / 'renderer'
    renderer.write_text("#!/usr/bin/python3\nimport signal, time\n"
                        "def stop(*args):\n time.sleep(1.5)\n raise SystemExit(4)\n"
                        "signal.signal(signal.SIGTERM, stop)\n"
                        f"open({str(started)!r}, 'w').close()\n"
                        "while True: time.sleep(.1)\n")
    renderer.chmod(0o755)
    env = os.environ.copy()
    env.update(XDG_DATA_HOME=str(work / 'data'))
    if real: env.pop('PICTSUMU_ENGINE_CLI', None)
    else: env['PICTSUMU_ENGINE_CLI'] = str(renderer)
    x = ctypes.CDLL('libX11.so.6')
    t = ctypes.CDLL('libXtst.so.6')
    x.XOpenDisplay.argtypes = [ctypes.c_char_p]; x.XOpenDisplay.restype = ctypes.c_void_p
    x.XInternAtom.argtypes = [ctypes.c_void_p, ctypes.c_char_p, ctypes.c_int]; x.XInternAtom.restype = ctypes.c_ulong
    x.XSendEvent.argtypes = [ctypes.c_void_p, ctypes.c_ulong, ctypes.c_int, ctypes.c_long, ctypes.POINTER(XEvent)]
    x.XFlush.argtypes = [ctypes.c_void_p]; x.XCloseDisplay.argtypes = [ctypes.c_void_p]
    t.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
    t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    display = x.XOpenDisplay(env['DISPLAY'].encode())
    if not display: raise RuntimeError('cannot connect to Xvfb')
    app = None
    worker_fd = None
    success = False
    previous_term = signal.getsignal(signal.SIGTERM)
    def terminate(_signum, _frame):
        raise SystemExit('test terminated')
    signal.signal(signal.SIGTERM, terminate)
    try:
        with (work / 'app.log').open('wb') as log:
            app = subprocess.Popen([str(APP)], cwd='/', env=env, stdout=log, stderr=subprocess.STDOUT,
                                   start_new_session=True)
            print(f'APP_STARTED pid={app.pid}', flush=True)
            time.sleep(3)
            t.XTestFakeMotionEvent(display, -1, 713, 72, 0)
            t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
            deadline = time.monotonic() + 12
            while time.monotonic() < deadline:
                if app.poll() is not None: raise RuntimeError('app exited before preview')
                if not real and started.exists(): break
                if real:
                    for child_list in Path(f'/proc/{app.pid}/task').glob('*/children'):
                        try: children = child_list.read_text().split()
                        except FileNotFoundError: continue
                        for child in children:
                            try:
                                args = Path(f'/proc/{child}/cmdline').read_bytes().split(b'\0')
                                if b'--desktop-preview-lock' not in args: continue
                                marker = Path(os.fsdecode(args[args.index(b'--desktop-preview-lock') + 1]))
                                inode = str(marker.stat().st_ino)
                                if not any(len(fields := line.split()) >= 6 and fields[1] == 'POSIX' and fields[4] == child
                                           and fields[5].rsplit(':', 1)[-1] == inode for line in Path('/proc/locks').read_text().splitlines()): continue
                                worker_fd = os.pidfd_open(int(child))
                                signal.pidfd_send_signal(worker_fd, signal.SIGSTOP)
                                break
                            except (FileNotFoundError, ProcessLookupError, IndexError): pass
                        if worker_fd is not None: break
                    if worker_fd is not None: break
                time.sleep(.001 if real else .05)
            if (real and worker_fd is None) or (not real and not started.exists()): raise RuntimeError('preview did not start')
            print('PREVIEW_STARTED', flush=True)
            tree = subprocess.check_output(['xwininfo', '-root', '-tree'], env=env, text=True)
            match = re.search(r'(0x[0-9a-f]+)\s+"PicTsumu"', tree)
            if not match: raise RuntimeError('app window was not found')
            window = int(match.group(1), 16)
            event = XEvent()
            event.client.type = 33; event.client.display = display; event.client.window = window
            event.client.message_type = x.XInternAtom(display, b'WM_PROTOCOLS', 0)
            event.client.format = 32; event.client.data.l[0] = x.XInternAtom(display, b'WM_DELETE_WINDOW', 0)
            x.XSendEvent(display, window, 0, 0, ctypes.byref(event)); x.XFlush(display)
            print('CLOSE_REQUESTED', flush=True)
            time.sleep(.5)
            if app.poll() is not None: raise RuntimeError('app exited before renderer stopped')
            screenshot = REPORTS / (work.name + '.png')
            t.XTestFakeMotionEvent(display, -1, 900, 700, 0); x.XFlush(display)
            subprocess.run(['import', '-window', 'root', str(screenshot)], env=env, check=True, timeout=5)
            t.XTestFakeMotionEvent(display, -1, 160, 72, 0)
            t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
            t.XTestFakeMotionEvent(display, -1, 900, 700, 0); x.XFlush(display)
            time.sleep(.15)
            after = work / 'after.png'
            subprocess.run(['import', '-window', 'root', str(after)], env=env, check=True, timeout=5)
            with Image.open(screenshot) as before_image, Image.open(after) as after_image:
                if ImageChops.difference(before_image.crop((48, 50, 846, 100)), after_image.crop((48, 50, 846, 100))).getbbox():
                    raise RuntimeError('tab bar changed while shutdown dialog was visible')
            if worker_fd is not None:
                signal.pidfd_send_signal(worker_fd, signal.SIGCONT)
                print('PREVIEW_RESUMED', flush=True)
            if app.wait(timeout=10) != 0: raise RuntimeError('app did not exit cleanly')
            if worker_fd is not None:
                poller = select.poll(); poller.register(worker_fd, select.POLLIN)
                if not poller.poll(1000): raise RuntimeError('preview renderer is still running')
                if list(project.glob('.preview-*')): raise RuntimeError('preview work was not removed')
            if source.read_bytes() != original: raise RuntimeError('input changed')
            print(f'PASS screenshot={screenshot}', flush=True)
            success = True
    finally:
        if worker_fd is not None:
            try: signal.pidfd_send_signal(worker_fd, signal.SIGKILL)
            except ProcessLookupError: pass
            os.close(worker_fd)
        if app is not None:
            try:
                # The private session contains the app and any still-running test renderer.
                os.killpg(app.pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
        if app is not None and app.poll() is None:
            app.wait(timeout=10)
        x.XCloseDisplay(display)
        signal.signal(signal.SIGTERM, previous_term)
        if success: shutil.rmtree(work)
        else: print(f'FAILED work={work}', flush=True)


if __name__ == '__main__': main()
