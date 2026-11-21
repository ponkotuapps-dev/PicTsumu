#!/usr/bin/env python3
"""Exercise actual X11 file drags into the Desktop UI, under an isolated Xvfb."""
import ctypes
import json
import os
from pathlib import Path
import select
import signal
import shutil
import subprocess
import tempfile
import time

from desktop_ui_parent_death import APP, FIXTURE, REPORTS, ROOT


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    if 'DISPLAY' not in os.environ or not APP.is_file():
        raise RuntimeError('run under Xvfb after building the Desktop distributable')
    work = Path(tempfile.mkdtemp(prefix='desktop-drag-drop-', dir=REPORTS))
    trace = REPORTS / (work.name + '.log')
    app_log = REPORTS / (work.name + '-app.log')
    def log(message):
        line = f'{time.strftime("%Y-%m-%dT%H:%M:%S%z")} {message}'
        print(line, flush=True)
        with trace.open('a') as stream:
            stream.write(line + '\n'); stream.flush(); os.fsync(stream.fileno())
    source = work / 'source.png'; shutil.copyfile(FIXTURE, source)
    original = source.read_bytes()
    classes = work / 'classes'; classes.mkdir()
    subprocess.run(['javac', '--release', '17', '-d', str(classes), str(ROOT / 'tests/integration/DesktopDragSource.java')], check=True, timeout=30)
    hold = work / 'hold-renderer'
    held_pid = work / 'held.pid'
    real_renderer = ROOT / 'renderer/target/debug/pictsumu-renderer-cli'
    if not real_renderer.is_file(): raise RuntimeError('build the debug renderer first')
    wrapper = work / 'renderer'
    wrapper.write_text(f"#!/bin/sh\nif [ -f '{hold}' ]; then printf '%s' $$ > '{held_pid}'; trap 'exit 4' TERM; while :; do sleep .1; done; fi\nexec '{real_renderer}' \"$@\"\n")
    wrapper.chmod(0o755)
    env = os.environ.copy(); env['XDG_DATA_HOME'] = str(work / 'data'); env['PICTSUMU_ENGINE_CLI'] = str(wrapper)
    x = ctypes.CDLL('libX11.so.6'); t = ctypes.CDLL('libXtst.so.6')
    x.XOpenDisplay.argtypes = [ctypes.c_char_p]; x.XOpenDisplay.restype = ctypes.c_void_p
    x.XCloseDisplay.argtypes = [ctypes.c_void_p]; x.XFlush.argtypes = [ctypes.c_void_p]
    t.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
    t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    display = x.XOpenDisplay(env['DISPLAY'].encode())
    if not display: raise RuntimeError('cannot connect to Xvfb')
    app = None; helper = None; worker_fd = None; success = False
    project = work / 'data/PicTsumu/project.json'
    try:
        with app_log.open('ab') as output:
            app = subprocess.Popen([str(APP)], cwd='/', env=env, stdout=output, stderr=subprocess.STDOUT)
            log(f'APP_STARTED pid={app.pid}'); time.sleep(4)
            if app.poll() is not None: raise RuntimeError('app exited')
            def drag(kind, files, target=(160, 320)):
                nonlocal helper
                output_path = work / (kind + '-' + str(time.monotonic_ns()) + '.log')
                with output_path.open('w') as helper_output:
                    helper = subprocess.Popen(['java', '-cp', str(classes), 'DesktopDragSource', kind, *map(str, files)],
                                              env=env, stdout=helper_output, stderr=subprocess.STDOUT)
                    deadline = time.monotonic() + 10
                    while time.monotonic() < deadline:
                        if output_path.exists() and 'READY' in output_path.read_text(): break
                        if helper.poll() is not None: raise RuntimeError('drag source failed: ' + output_path.read_text())
                        time.sleep(.05)
                    else: raise RuntimeError('drag source did not start')
                    t.XTestFakeMotionEvent(display, -1, 1000, 230, 0); x.XFlush(display); time.sleep(.2)
                    t.XTestFakeButtonEvent(display, 1, 1, 0); x.XFlush(display); time.sleep(.15)
                    for i in range(1, 61):
                        px = 1000 + (target[0] - 1000) * i // 60
                        py = 230 + (target[1] - 230) * i // 60
                        t.XTestFakeMotionEvent(display, -1, px, py, 0); x.XFlush(display); time.sleep(.015)
                    time.sleep(.3)
                    t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
                    try: helper.wait(timeout=12)
                    except subprocess.TimeoutExpired: raise RuntimeError('drag did not finish: ' + output_path.read_text())
                    result = output_path.read_text(); helper = None
                    log(f'DROP {kind} files={len(files)} result={result.strip()!r}')
                    return result
            def assert_unchanged():
                if source.read_bytes() != original: raise RuntimeError('drag source changed')
                if project.exists() and json.loads(project.read_text())['table']['cells']:
                    raise RuntimeError('rejected drop modified the table')
            def dismiss_rejection(button_x):
                time.sleep(.3)
                t.XTestFakeMotionEvent(display, -1, button_x, 370, 0)
                t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
                time.sleep(.3)
            if 'RESULT false' not in drag('move', [source]): raise RuntimeError('move was not rejected')
            assert_unchanged()
            subprocess.run(['import', '-window', 'root', str(REPORTS / (work.name + '-move.png'))], check=True, timeout=5)
            dismiss_rejection(675)
            if 'RESULT false' not in drag('copy', [source, source]): raise RuntimeError('multiple files were not rejected')
            assert_unchanged()
            subprocess.run(['import', '-window', 'root', str(REPORTS / (work.name + '-multi.png'))], check=True, timeout=5)
            dismiss_rejection(675)
            if 'RESULT false' not in drag('fail', [source]): raise RuntimeError('failing source was not rejected')
            assert_unchanged()
            if 'DesktopImageDrop' not in app_log.read_text():
                raise RuntimeError('transfer failure was not recorded by the target')
            log('TRANSFER_FAILURE_RECORDED')
            subprocess.run(['import', '-window', 'root', str(REPORTS / (work.name + '-transfer.png'))], check=True, timeout=5)
            dismiss_rejection(675)
            if 'RESULT true 1' not in drag('copy', [source]): raise RuntimeError('copy drop was not accepted')
            deadline = time.monotonic() + 15
            saved = None
            while time.monotonic() < deadline:
                if app.poll() is not None: raise RuntimeError('app exited during import')
                if project.exists():
                    saved = json.loads(project.read_text())
                    if saved['table']['cells']: break
                time.sleep(.05)
            if not saved or len(saved['table']['cells']) != 1: raise RuntimeError('drop was not imported')
            cell = saved['table']['cells'][0]
            if (cell['x'], cell['y']) != (0, 0): raise RuntimeError('drop reached the wrong cell')
            managed = Path(cell['imageFile'])
            if managed.read_bytes() != original or source.read_bytes() != original: raise RuntimeError('input or managed copy differs')
            if not managed.with_name(managed.name + '.thum').is_file(): raise RuntimeError('thumbnail missing')
            if 'RESULT false' not in drag('copy', [source]): raise RuntimeError('occupied cell accepted a drop')
            if json.loads(project.read_text())['table']['cells'] != saved['table']['cells']:
                raise RuntimeError('occupied cell drop changed the table')
            if 'RESULT true 1' not in drag('copy', [source], (236, 320)): raise RuntimeError('right add target rejected drop')
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline:
                saved = json.loads(project.read_text())
                if len(saved['table']['cells']) == 2: break
                time.sleep(.05)
            if len(saved['table']['cells']) != 2 or {(c['x'], c['y']) for c in saved['table']['cells']} != {(0, 0), (1, 0)}:
                raise RuntimeError('right add drop reached the wrong cell')
            if source.read_bytes() != original or managed.read_bytes() != original: raise RuntimeError('existing inputs changed')
            for label, target, expected in [
                ('top', (160, 245), {(0, 0), (0, 1), (1, 1)}),
                ('left', (88, 320), {(0, 0), (1, 0), (1, 1), (2, 1)}),
                ('bottom', (160, 493), {(0, 0), (1, 0), (1, 1), (2, 1), (0, 2)}),
            ]:
                if 'RESULT true 1' not in drag('copy', [source], target): raise RuntimeError(f'{label} add target rejected drop')
                deadline = time.monotonic() + 15
                while time.monotonic() < deadline:
                    saved = json.loads(project.read_text())
                    if len(saved['table']['cells']) == len(expected): break
                    time.sleep(.05)
                if {(c['x'], c['y']) for c in saved['table']['cells']} != expected:
                    raise RuntimeError(f'{label} add drop reached the wrong cell')
            if source.read_bytes() != original or managed.read_bytes() != original: raise RuntimeError('existing inputs changed')
            hold.touch()
            if 'RESULT true 1' not in drag('copy', [source], (436, 320)): raise RuntimeError('pending import did not start')
            deadline = time.monotonic() + 10
            while not held_pid.exists() and time.monotonic() < deadline: time.sleep(.05)
            if not held_pid.exists(): raise RuntimeError('held renderer did not start')
            worker_fd = os.pidfd_open(int(held_pid.read_text()))
            if 'RESULT false' not in drag('copy', [source], (436, 320)): raise RuntimeError('drop accepted while import was running')
            t.XTestFakeMotionEvent(display, -1, 670, 400, 0)
            t.XTestFakeButtonEvent(display, 1, 1, 0); t.XTestFakeButtonEvent(display, 1, 0, 0); x.XFlush(display)
            poller = select.poll(); poller.register(worker_fd, select.POLLIN)
            if not poller.poll(10_000): raise RuntimeError('held renderer did not stop after cancel')
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                images = work / 'data/PicTsumu/images'
                if len(list(images.iterdir())) == 10: break  # Five committed copies and their thumbnails.
                time.sleep(.05)
            if len(list(images.iterdir())) != 10: raise RuntimeError('cancelled import was not cleaned up')
            if len(json.loads(project.read_text())['table']['cells']) != 5: raise RuntimeError('cancelled import changed the table')
            log('PASS all add targets; source retained; unsafe and busy drops rejected; cancelled import cleaned up')
            success = True
    finally:
        if worker_fd is not None:
            try: signal.pidfd_send_signal(worker_fd, signal.SIGKILL)
            except ProcessLookupError: pass
            os.close(worker_fd)
        if helper is not None and helper.poll() is None: helper.kill(); helper.wait(timeout=10)
        if app is not None and app.poll() is None: app.kill(); app.wait(timeout=10)
        x.XCloseDisplay(display)
        if success: shutil.rmtree(work)
        else: log(f'FAILED; preserved work={work} app_log={app_log}')


if __name__ == '__main__': main()
