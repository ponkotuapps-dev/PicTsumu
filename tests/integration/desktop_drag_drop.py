#!/usr/bin/env python3
"""Exercise actual X11 file drags into the Desktop UI, under an isolated Xvfb."""
import ctypes
import json
import os
import re
from pathlib import Path
import select
import signal
import shutil
import subprocess
import tempfile
import time

from desktop_ui_parent_death import FIXTURE, REPORTS, ROOT
from PIL import Image

APP = ROOT / "picTsumu"


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    if 'DISPLAY' not in os.environ or not APP.is_file():
        raise RuntimeError('run under Xvfb after ./gradlew deploy')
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
    wrapper.write_text(f"#!/bin/sh\nif [ -f '{hold}' ] && [ \"$(cat '{hold}')\" = 1 ]; then printf 0 > '{hold}'; elif [ -f '{hold}' ]; then printf '%s' $$ > '{held_pid}'; trap 'exit 4' TERM; while :; do sleep .1; done; fi\nexec '{real_renderer}' \"$@\"\n")
    wrapper.chmod(0o755)
    prefs = work / 'data/PicTsumu/preferences'
    prefs.mkdir(parents=True)
    (prefs / 'prefs-YXBw.json').write_text(json.dumps({'sendUsageStatistics':'false','language':'English','theme':'Light','desktopUiScale':'Scale100'}))
    (prefs / 'prefs-ZGVza3RvcC13aW5kb3c.json').write_text(json.dumps(dict(x='40',y='40',width='800',height='600',maximized='false')))
    env = os.environ.copy(); env['XDG_DATA_HOME'] = str(work / 'data'); env['PICTSUMU_ENGINE_CLI'] = str(wrapper); env['SKIKO_RENDER_API'] = 'SOFTWARE'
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
            app = subprocess.Popen([str(APP)], cwd=ROOT, env=env, stdout=output, stderr=subprocess.STDOUT, start_new_session=True)
            log(f'APP_STARTED pid={app.pid}'); time.sleep(4)
            if app.poll() is not None: raise RuntimeError('app exited')
            def close_app():
                tree = subprocess.check_output(['xwininfo', '-root', '-tree'], text=True, timeout=5)
                wid = int(re.search(r'(0x[0-9a-fA-F]+)\s+"PicTsumu"', tree)[1], 16)
                class ClientMessage(ctypes.Structure):
                    _fields_ = [('type', ctypes.c_int), ('serial', ctypes.c_ulong), ('send_event', ctypes.c_int),
                                ('display', ctypes.c_void_p), ('window', ctypes.c_ulong), ('message_type', ctypes.c_ulong),
                                ('format', ctypes.c_int), ('data', ctypes.c_long * 5)]
                class XEvent(ctypes.Union):
                    _fields_ = [('client', ClientMessage), ('padding', ctypes.c_long * 24)]
                x.XInternAtom.argtypes = [ctypes.c_void_p, ctypes.c_char_p, ctypes.c_int]
                x.XInternAtom.restype = ctypes.c_ulong
                x.XSendEvent.argtypes = [ctypes.c_void_p, ctypes.c_ulong, ctypes.c_int, ctypes.c_long, ctypes.c_void_p]
                event = XEvent()
                event.client.type = 33; event.client.display = display; event.client.window = wid
                event.client.message_type = x.XInternAtom(display, b'WM_PROTOCOLS', 0)
                event.client.format = 32
                event.client.data[0] = x.XInternAtom(display, b'WM_DELETE_WINDOW', 0)
                x.XSendEvent(display, wid, 0, 0, ctypes.byref(event)); x.XFlush(display)
                assert app.wait(timeout=20) == 0
                log(f'APP_EXIT pid={app.pid} code={app.returncode}')

            def drag(kind, files, target=(440, 388)):
                nonlocal helper
                output_path = work / (kind + '-' + str(time.monotonic_ns()) + '.log')
                with output_path.open('w') as helper_output:
                    helper = subprocess.Popen(['java', '-cp', str(classes), 'DesktopDragSource', kind, *map(str, files)],
                                              env=env, stdout=helper_output, stderr=subprocess.STDOUT, start_new_session=True)
                    log(f"HELPER_STARTED pid={helper.pid}")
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
            def click(px, py):
                t.XTestFakeMotionEvent(display, -1, px, py, 0)
                t.XTestFakeButtonEvent(display, 1, 1, 0)
                t.XTestFakeButtonEvent(display, 1, 0, 0)
                x.XFlush(display)
                time.sleep(.4)

            def capture(label):
                subprocess.run(['import', '-window', 'root', str(REPORTS / (work.name + '-' + label + '.png'))], check=True, timeout=5)

            def table():
                return json.loads(project.read_text())['table'] if project.exists() else None

            def wait_table(predicate):
                deadline = time.monotonic() + 15
                while time.monotonic() < deadline:
                    value = table()
                    if value is not None and predicate(value): return value
                    if app.poll() is not None: raise RuntimeError('app exited')
                    time.sleep(.05)
                raise RuntimeError(f'table did not reach expected state: {table()}')

            def assert_source():
                assert source.read_bytes() == original

            # Reject move and broken transfer before accepting any copied data.
            assert 'RESULT false' in drag('move', [source])
            assert table() is None or not table()['cells']
            click(100, 150)  # Dismiss the modal from outside.
            assert 'RESULT false' in drag('fail', [source])
            assert table() is None or not table()['cells']
            assert 'DesktopImageDrop' in app_log.read_text()
            click(100, 150)
            # Existing empty cell: copy a list, preserving transfer order and extending right.
            files = [work / f'input-{i}.png' for i in range(10)]
            for i, file in enumerate(files): Image.new('RGB', (19, 13), (i * 23, 90, 180)).save(file)
            originals = [file.read_bytes() for file in files]
            assert 'RESULT true 1' in drag('copy', files[:3])
            click(667, 418)  # Accept the default wrap width.
            first = wait_table(lambda value: len(value['cells']) == 3)
            assert (first['columns'], first['rows']) == (3, 1)
            assert [(c['x'], c['y']) for c in first['cells']] == [(0, 0), (1, 0), (2, 0)]
            assert_source()
            capture('three')

            # An occupied target asks for confirmation before replacing it.
            assert 'RESULT true 1' in drag('copy', [source], (340, 388))
            capture('replace')
            assert table() == first
            click(465, 362)
            assert table() == first

            # 10 files request wrap width, then the 3 old cells require confirmation.
            assert 'RESULT true 1' in drag('copy', files, (340, 388))
            capture('wrap')
            t.XTestFakeKeyEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
            x.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
            x.XKeysymToKeycode.restype = ctypes.c_uint
            def key(symbol, pressed):
                t.XTestFakeKeyEvent(display, x.XKeysymToKeycode(display, symbol), pressed, 0)
            click(440, 325)
            key(0xff50, 1); key(0xff50, 0); key(0xffff, 1); key(0xffff, 0); x.XFlush(display); time.sleep(.2)
            key(ord('3'), 1); key(ord('3'), 0); x.XFlush(display)
            time.sleep(.4)
            capture('wrap-three')
            click(667, 418)
            capture('replace-many')
            assert table() == first
            click(536, 362)
            result = wait_table(lambda value: len(value['cells']) == 10)
            assert (result['columns'], result['rows']) == (3, 4)
            assert [(c['x'], c['y']) for c in result['cells']] == [(i % 3, i // 3) for i in range(10)]
            assert result['revision'] == first['revision'] + 1
            assert [Path(c['imageFile']).read_bytes() for c in result['cells']] == originals
            assert [file.read_bytes() for file in files] == originals
            assert_source()
            capture('result')
            log('PASS ordered multi-file drop, wrap, overwrite confirmation, source retention')
            # Restart with an occupied and an empty merged cell in an isolated test project.
            close_app()
            result['cells'] = [c for c in result['cells'] if (c['x'], c['y']) != (2, 0)]
            result['merges'] = [
                dict(left=1, top=0, right=2, bottom=0, restore=dict(x=1, y=0)),
                dict(left=1, top=3, right=2, bottom=3, restore=None),
            ]
            project.write_text(json.dumps({'version': 1, 'table': result}))
            app = subprocess.Popen([str(APP)], cwd=ROOT, env=env, stdout=output, stderr=subprocess.STDOUT, start_new_session=True)
            log(f'APP_STARTED pid={app.pid}'); time.sleep(4)
            capture('merged-seed')
            seeded = table()
            # Multiple drop across an occupied merge requires confirmation before copying.
            assert 'RESULT true 1' in drag('copy', files[:2], (340, 250))
            click(667, 418)  # Accept the default wrap width.
            capture('merged-unmerge-cancel')
            assert table() == seeded
            click(100, 150)
            # Drop on the right half of the occupied merged cell, then confirm.
            assert 'RESULT true 1' in drag('copy', [source], (540, 250))
            capture('merged-replace')
            assert table() == seeded
            click(536, 362)
            occupied = wait_table(lambda value: value['revision'] == seeded['revision'] + 1)
            assert occupied['merges'] == seeded['merges']
            assert Path(next(c['imageFile'] for c in occupied['cells'] if (c['x'], c['y']) == (1, 0))).read_bytes() == original
            # Empty merged cell receives the single file without confirmation.
            assert 'RESULT true 1' in drag('copy', [source], (540, 550))
            filled = wait_table(lambda value: value['revision'] == occupied['revision'] + 1)
            assert filled['merges'][1]['restore'] == dict(x=1, y=3)
            assert len(filled['cells']) == len(occupied['cells']) + 1
            assert_source()
            capture('merged-filled')
            log('PASS cancelling merge confirmation and single-file replacement/empty merged placement')

            # Approving unmerge must still allow cancelling the existing-image replacement.
            assert 'RESULT true 1' in drag('copy', files[:2], (340, 250))
            click(667, 418)  # Accept the default wrap width.
            capture('unmerge-confirm')
            click(614, 362)
            capture('unmerge-replace-cancel')
            assert table() == filled
            click(465, 362)
            assert table() == filled

            # Six files require fold input, then merge release confirmation, then overwrite confirmation.
            assert 'RESULT true 1' in drag('copy', files[:6], (340, 250))
            click(440, 325)
            key(0xff50, 1); key(0xff50, 0); key(0xffff, 1); key(0xffff, 0); x.XFlush(display); time.sleep(.2)
            key(ord('3'), 1); key(ord('3'), 0); x.XFlush(display); time.sleep(.4)
            click(667, 418)
            capture('fold-unmerge-confirm')
            assert table() == filled
            click(614, 362)
            capture('fold-unmerge-overwrite')
            assert table() == filled
            click(536, 362)
            unmerged = wait_table(lambda value: value['revision'] == filled['revision'] + 1)
            assert unmerged['merges'] == [filled['merges'][1]]
            assert len(unmerged['cells']) == len(filled['cells']) + 1
            placed = {(c['x'], c['y']): c for c in unmerged['cells']}
            assert [Path(placed[(i % 3, i // 3)]['imageFile']).read_bytes() for i in range(6)] == originals[:6]
            assert all(placed[(c['x'], c['y'])] == c for c in filled['cells'] if c['y'] >= 2)
            assert [file.read_bytes() for file in files] == originals
            capture('fold-unmerge-result')
            log('PASS fold, merge-release confirmation, overwrite confirmation, and exact replacement')

            # The right edge target remains available. Current cells: x=340,440,540; y=250,350,450,550.
            assert 'RESULT true 1' in drag('copy', [source], (614, 250))
            expanded = wait_table(lambda value: value['revision'] == unmerged['revision'] + 1)
            assert expanded['columns'] == 4
            # Keep an import running and verify other drops cannot be accepted.
            hold.write_text('1')  # Complete the first thumbnail; block the second.
            assert 'RESULT true 1' in drag('copy', files[:2], (664, 250))
            click(667, 418)  # Accept the default wrap width.
            deadline = time.monotonic() + 10
            while not held_pid.exists() and time.monotonic() < deadline: time.sleep(.05)
            assert held_pid.exists()
            worker_fd = os.pidfd_open(int(held_pid.read_text()))
            log(f'RENDERER_STARTED pid={held_pid.read_text()}')
            assert 'RESULT false' in drag('copy', [source], (664, 250))
            capture('busy')
            # Closing the app interrupts the second file and retains the first completed image.
            close_app()
            poller = select.poll(); poller.register(worker_fd, select.POLLIN)
            assert poller.poll(10_000)
            partial = table()
            assert partial['revision'] == expanded['revision'] + 1
            assert partial['columns'] == expanded['columns'] + 1
            assert len(partial['cells']) == len(expanded['cells']) + 1
            added = next(c for c in partial['cells'] if (c['x'], c['y']) == (4, 0))
            assert Path(added['imageFile']).read_bytes() == originals[0]
            assert [c for c in partial['cells'] if c != added] == expanded['cells']
            references = {Path(c['imageFile']) for c in partial['cells']}
            expected_files = references | {p.with_name(p.name + '.thum') for p in references}
            assert set((work / 'data/PicTsumu/images').iterdir()) == expected_files
            assert_source()
            log('PASS right edge, busy rejection and close interruption retaining completed image')
            success = True
    finally:
        if worker_fd is not None:
            try: signal.pidfd_send_signal(worker_fd, signal.SIGKILL)
            except ProcessLookupError: pass
            os.close(worker_fd)
        if helper is not None and helper.poll() is None: helper.terminate(); helper.wait(timeout=10)
        if app is not None and app.poll() is None:
            app.terminate()
            try: app.wait(timeout=5)
            except subprocess.TimeoutExpired: os.killpg(app.pid, signal.SIGKILL); app.wait(timeout=10)
            log(f'APP_EXIT pid={app.pid} code={app.returncode}')
        x.XCloseDisplay(display)
        if success: shutil.rmtree(work)
        else: log(f'FAILED; preserved work={work} app_log={app_log}')


if __name__ == '__main__': main()
