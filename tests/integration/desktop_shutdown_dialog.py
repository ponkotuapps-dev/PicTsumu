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
    sigint = '--sigint' in sys.argv
    if real and sigint:
        raise RuntimeError("use the controlled renderer for --sigint")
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
    renderer.write_text("#!/usr/bin/python3\nimport os, signal, time\n"
                        "def stop(*args):\n time.sleep(1.5)\n raise SystemExit(4)\n"
                        "signal.signal(signal.SIGTERM, stop)\n"
                        "signal.signal(signal.SIGINT, signal.SIG_IGN)\n"
                        f"open({str(started)!r}, 'w').write(str(os.getpid()))\n"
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
            deadline = time.monotonic() + 20
            while time.monotonic() < deadline:
                if app.poll() is not None:
                    raise RuntimeError('app exited before startup')
                if 'Startup: project ready' in (work / 'app.log').read_text(errors='replace'):
                    break
                time.sleep(.1)
            else:
                raise RuntimeError('project did not load')
            time.sleep(1)
            tree = subprocess.check_output(['xwininfo', '-root', '-tree'], env=env, text=True)
            match = re.search(r'(0x[0-9a-f]+)\s+"PicTsumu"', tree)
            if not match:
                raise RuntimeError('app window was not found')
            window = int(match.group(1), 16)
            geometry = subprocess.check_output(['xwininfo', '-id', hex(window)], env=env, text=True)
            def field(name):
                return int(re.search(rf'{name}:\s*(-?\d+)', geometry).group(1))
            left, top, width = field('Absolute upper-left X'), field('Absolute upper-left Y'), field('Width')
            tab_width = min(width, 500)
            center = left + width // 2
            # Table / Save / Settings / Advanced.
            t.XTestFakeMotionEvent(display, -1, center - tab_width // 8, top + 24, 0)
            t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
            deadline = time.monotonic() + 12
            while time.monotonic() < deadline:
                if app.poll() is not None: raise RuntimeError('app exited before preview')
                if not real and started.exists() and started.read_text().isdigit(): break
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
            if not real:
                worker_pid = int(started.read_text())
                worker_fd = os.pidfd_open(worker_pid)
                print(f'RENDERER_STARTED pid={worker_pid}', flush=True)
            if sigint:
                # Ctrl+C in a console sends SIGINT to the foreground process group.
                # The controlled renderer ignores it until cancellation arrives from the app.
                os.killpg(app.pid, signal.SIGINT)
                print('SIGINT_SENT', flush=True)
                code = app.wait(timeout=30)
                if code not in (0, 130, -signal.SIGINT):
                    raise RuntimeError(f'unexpected app exit code: {code}')
                poller = select.poll()
                poller.register(worker_fd, select.POLLIN)
                if not poller.poll(1000):
                    raise RuntimeError('renderer survives app shutdown')
                actual = (work / 'app.log').read_text(errors='replace')
                stages = [
                    'JVM shutdown hook entered',
                    'Shutdown: renderer closed',
                    'Shutdown: UI operation queue closed',
                    'Shutdown: file actions completed',
                    'Shutdown: releasing input lease',
                    'Window composition disposed',
                    'Compose application returned.',
                    'flush windowPreferences',
                    'await DesktopController shutdown',
                    'close UI telemetry',
                    'Main cleanup completed',
                ]
                position = -1
                for stage in stages:
                    if actual.count(stage) != 1 or actual.find(stage) <= position:
                        raise RuntimeError(f'missing, duplicate or out-of-order shutdown stage: {stage}')
                    position = actual.find(stage)
                if list(project.glob('.preview-*')):
                    raise RuntimeError('preview work was not removed')
                if source.read_bytes() != original:
                    raise RuntimeError('input changed')
                tree = subprocess.check_output(['xwininfo', '-root', '-tree'], env=env, text=True)
                if re.search(r'0x[0-9a-f]+\s+"PicTsumu"', tree):
                    raise RuntimeError('app window survives shutdown')
                log_path = REPORTS / (work.name + '-sigint.log')
                shutil.copyfile(work / 'app.log', log_path)
                print(f'PASS SIGINT code={code} log={log_path}', flush=True)
                success = True
                return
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
            t.XTestFakeMotionEvent(display, -1, center + tab_width // 8, top + 24, 0)
            t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
            t.XTestFakeMotionEvent(display, -1, 900, 700, 0); x.XFlush(display)
            time.sleep(.15)
            after = work / 'after.png'
            subprocess.run(['import', '-window', 'root', str(after)], env=env, check=True, timeout=5)
            with Image.open(screenshot) as before_image, Image.open(after) as after_image:
                tab_bounds = (center - tab_width // 2, top, center + tab_width // 2, top + 48)
                if ImageChops.difference(before_image.crop(tab_bounds), after_image.crop(tab_bounds)).getbbox():
                    raise RuntimeError('tab bar changed while shutdown dialog was visible')
            if real and worker_fd is not None:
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
        if worker_fd is not None and real:
            try: signal.pidfd_send_signal(worker_fd, signal.SIGCONT)
            except ProcessLookupError: pass
        if app is not None and app.poll() is None:
            try:
                os.killpg(app.pid, signal.SIGTERM)
                app.wait(timeout=10)
            except subprocess.TimeoutExpired:
                os.killpg(app.pid, signal.SIGKILL)
                app.wait(timeout=10)
            except ProcessLookupError:
                app.wait(timeout=10)
        if worker_fd is not None:
            try: signal.pidfd_send_signal(worker_fd, signal.SIGTERM)
            except ProcessLookupError: pass
            poller = select.poll()
            poller.register(worker_fd, select.POLLIN)
            if not poller.poll(3000):
                try: signal.pidfd_send_signal(worker_fd, signal.SIGKILL)
                except ProcessLookupError: pass
                if not poller.poll(5000):
                    raise RuntimeError('test renderer could not be reaped')
            os.close(worker_fd)
        x.XCloseDisplay(display)
        signal.signal(signal.SIGTERM, previous_term)
        if success: shutil.rmtree(work)
        else: print(f'FAILED work={work}', flush=True)


if __name__ == '__main__': main()
