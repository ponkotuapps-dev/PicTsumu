#!/usr/bin/env python3
"""Check vertical and Shift-wheel scrolling in the packaged Desktop table under Xvfb."""
import argparse
import ctypes
import json
import os
import re
from pathlib import Path
import subprocess
import tempfile
import time

from PIL import Image
from desktop_ui_parent_death import APP, REPORTS


def main():
    REPORTS.mkdir(exist_ok=True)
    if subprocess.check_output(['stat', '-f', '-c', '%T', str(REPORTS)], text=True).strip() == 'tmpfs':
        raise RuntimeError('test-reports must not be on tmpfs')
    if 'DISPLAY' not in os.environ or not APP.is_file():
        raise RuntimeError('run under Xvfb after building the Desktop distributable')
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--shift-wheel', action='store_true', help='test Shift plus vertical wheel')
    parser.add_argument('--keyboard', action='store_true', help='focus the table with Tab and scroll with arrow keys')
    parser.add_argument('--keyboard-vertical', action='store_true', help='test vertical arrow keys')
    parser.add_argument('--selection', action='store_true', help='test selecting and deselecting a cell')
    parser.add_argument('--selection-keyboard', action='store_true', help='deselect a focused cell with the keyboard')
    parser.add_argument('--selection-keyboard-only', action='store_true', help='start selection and toggle a cell using only the keyboard')
    parser.add_argument('--cell-menu-keyboard', action='store_true', help='open and dismiss a cell menu using the keyboard')
    parser.add_argument('--cell-settings-keyboard', action='store_true', help='open cell settings using the keyboard')
    parser.add_argument('--cell-settings-confirm-keyboard', action='store_true', help='save cell settings using the keyboard')
    parser.add_argument('--cell-settings-tab-scroll', action='store_true', help='move focus to a lower cell setting')
    parser.add_argument('--cell-settings-tab-deep', action='store_true', help='open the size limit menu using the keyboard')
    parser.add_argument('--cell-limit-keyboard', action='store_true', help='choose a size limit using the keyboard')
    parser.add_argument('--cell-limit-confirm-keyboard', action='store_true', help='save a size limit using the keyboard')
    parser.add_argument('--narrow', action='store_true', help='resize the window while editing the size limit')
    parser.add_argument('--narrow-start', action='store_true', help='start with a 400x500 window')
    parser.add_argument('--bad-thumbnail', action='store_true', help='test the fallback for a corrupt thumbnail')
    args = parser.parse_args()
    limit_keyboard = args.cell_limit_keyboard or args.cell_limit_confirm_keyboard
    confirm_settings = args.cell_settings_confirm_keyboard or args.cell_limit_confirm_keyboard
    keyboard = args.keyboard or args.keyboard_vertical
    shifted = args.shift_wheel
    horizontal = shifted or args.keyboard
    work = Path(tempfile.mkdtemp(prefix='desktop-wheel-', dir=REPORTS))
    data = work / 'data/PicTsumu'
    images = data / 'images'
    images.mkdir(parents=True)
    source = images / '20261116-000000-1'
    last = images / '20261116-000000-2'
    for path in (source, last):
        Image.new('RGB', (19, 13), (255, 0, 0)).save(path, format='PNG')
        Image.new('RGB', (19, 13), (255, 0, 0)).save(str(path) + '.thum', format='PNG')
    original_sources = {path: path.read_bytes() for path in (source, last)}
    if args.bad_thumbnail:
        Path(str(source) + '.thum').write_bytes(b'invalid thumbnail')
    table = {'revision': 1, 'columns': 12 if horizontal else 1, 'rows': 1 if horizontal else 12,
             'cells': [{'x': 0, 'y': 0, 'imageFile': str(source), 'sourceSize': {'width': 19, 'height': 13}},
                       {'x': 11 if horizontal else 0, 'y': 0 if horizontal else 11, 'imageFile': str(last), 'sourceSize': {'width': 19, 'height': 13}}], 'merges': []}
    (data / 'project.json').write_text(json.dumps({'version': 1, 'table': table}))
    if os.environ.get('PICTSUMU_TEST_THEME'):
        prefs = data / 'preferences'
        prefs.mkdir()
        (prefs / 'prefs-YXBw.json').write_text(json.dumps({'theme': os.environ['PICTSUMU_TEST_THEME']}))
    env = os.environ.copy()
    env['XDG_DATA_HOME'] = str(work / 'data')
    env.pop('PICTSUMU_ENGINE_CLI', None)
    x = ctypes.CDLL('libX11.so.6')
    t = ctypes.CDLL('libXtst.so.6')
    x.XOpenDisplay.argtypes = [ctypes.c_char_p]
    x.XOpenDisplay.restype = ctypes.c_void_p
    x.XCloseDisplay.argtypes = [ctypes.c_void_p]
    x.XFlush.argtypes = [ctypes.c_void_p]
    x.XResizeWindow.argtypes = [ctypes.c_void_p, ctypes.c_ulong, ctypes.c_uint, ctypes.c_uint]
    x.XKeysymToKeycode.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
    x.XKeysymToKeycode.restype = ctypes.c_ubyte
    t.XTestFakeKeyEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    t.XTestFakeMotionEvent.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int, ctypes.c_int, ctypes.c_ulong]
    t.XTestFakeButtonEvent.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_int, ctypes.c_ulong]
    display = x.XOpenDisplay(None)
    if not display:
        raise RuntimeError('cannot connect to Xvfb')
    app = None
    try:
        with (work / 'app.log').open('wb') as output:
            app = subprocess.Popen([str(APP)], cwd='/', env=env, stdout=output, stderr=subprocess.STDOUT)
            print(f'APP_STARTED pid={app.pid} work={work}', flush=True)
            time.sleep(5)
            if app.poll() is not None:
                raise RuntimeError('application exited')
            if args.narrow_start:
                tree = subprocess.check_output(['xwininfo', '-root', '-tree'], env=env, text=True, timeout=10)
                match = re.search(r'(0x[0-9a-fA-F]+)\s+"PicTsumu"', tree)
                if match is None: raise RuntimeError('application window not found')
                x.XResizeWindow(display, int(match.group(1), 16), 400, 500); x.XFlush(display)
                time.sleep(1)
            before, after = work / 'before.png', work / 'after.png'
            if args.cell_menu_keyboard or args.cell_settings_keyboard or confirm_settings or args.cell_settings_tab_scroll or args.cell_settings_tab_deep or limit_keyboard:
                def press(symbol):
                    code = x.XKeysymToKeycode(display, symbol)
                    t.XTestFakeKeyEvent(display, code, 1, 0)
                    t.XTestFakeKeyEvent(display, code, 0, 0)
                    x.XFlush(display); time.sleep(.2)
                for _ in range(9): press(0xff09)  # Tab to the first image cell
                subprocess.run(['import', '-window', 'root', str(before)], check=True, timeout=10)
                if not os.environ.get('PICTSUMU_TEST_NO_SPACE'): press(0x20)
                time.sleep(.5)
                subprocess.run(['import', '-window', 'root', str(after)], check=True, timeout=10)
                from PIL import ImageChops, ImageStat
                dialog_bounds = (100, 120, 400, 500) if args.narrow_start else (200, 230, 700, 500)
                content_bounds = (100, 120, 400, 455) if args.narrow_start else (190, 130, 705, 550)
                with Image.open(before) as a, Image.open(after) as b:
                    delta = sum(ImageStat.Stat(ImageChops.difference(a.crop(dialog_bounds), b.crop(dialog_bounds))).mean)
                    if delta < 15: raise RuntimeError('cell menu did not open')
                if args.cell_settings_keyboard or confirm_settings or args.cell_settings_tab_scroll or args.cell_settings_tab_deep or limit_keyboard:
                    press(0xff09)  # Focus the first menu item, Cell settings.
                    press(0x20)
                    time.sleep(.5)
                    settings = work / 'settings.png'
                    subprocess.run(['import', '-window', 'root', str(settings)], check=True, timeout=10)
                    with Image.open(after) as a, Image.open(settings) as b:
                        delta = sum(ImageStat.Stat(ImageChops.difference(a.crop(dialog_bounds), b.crop(dialog_bounds))).mean)
                        if delta < 10: raise RuntimeError('cell settings did not open')
                    press(0xff09)  # First field, top padding.
                    control = x.XKeysymToKeycode(display, 0xffe3)
                    t.XTestFakeKeyEvent(display, control, 1, 0)
                    press(0x61)  # Ctrl+A
                    t.XTestFakeKeyEvent(display, control, 0, 0); x.XFlush(display)
                    press(0x37)  # 7
                    edited = work / 'settings-edited.png'
                    subprocess.run(['import', '-window', 'root', str(edited)], check=True, timeout=10)
                    with Image.open(settings) as a, Image.open(edited) as b:
                        bounds = (120, 300, 170, 335) if args.narrow_start else (200, 300, 250, 335)
                        delta = sum(ImageStat.Stat(ImageChops.difference(a.crop(bounds), b.crop(bounds))).mean)
                        if delta < 1: raise RuntimeError('top padding did not change')
                    if args.cell_settings_tab_scroll or args.cell_settings_tab_deep or limit_keyboard:
                        for _ in range(3): press(0xff09)  # Bottom, left, then right padding.
                        scrolled = work / 'settings-scrolled.png'
                        subprocess.run(['import', '-window', 'root', str(scrolled)], check=True, timeout=10)
                        with Image.open(edited) as a, Image.open(scrolled) as b:
                            delta = sum(ImageStat.Stat(ImageChops.difference(a.crop(content_bounds), b.crop(content_bounds))).mean)
                            if delta < 5: raise RuntimeError('focus did not scroll the settings')
                        if args.cell_settings_tab_deep or limit_keyboard:
                            press(0xff09)  # Background color.
                            press(0xff09)  # Size limit mode.
                            mode = work / 'settings-mode-focus.png'
                            subprocess.run(['import', '-window', 'root', str(mode)], check=True, timeout=10)
                            press(0x20)
                            menu = work / 'settings-mode-menu.png'
                            subprocess.run(['import', '-window', 'root', str(menu)], check=True, timeout=10)
                            with Image.open(mode) as a, Image.open(menu) as b:
                                delta = sum(ImageStat.Stat(ImageChops.difference(a.crop(content_bounds), b.crop(content_bounds))).mean)
                                if delta < 5: raise RuntimeError('size limit menu did not open')
                            if limit_keyboard:
                                press(0xff54); press(0xff54); press(0x20)  # Choose the second option.
                                chosen = work / 'settings-limit-chosen.png'
                                subprocess.run(['import', '-window', 'root', str(chosen)], check=True, timeout=10)
                                with Image.open(mode) as a, Image.open(chosen) as b:
                                    delta = sum(ImageStat.Stat(ImageChops.difference(a.crop(content_bounds), b.crop(content_bounds))).mean)
                                    if delta < 5: raise RuntimeError('size limit selection did not change')
                                press(0xff09)  # Focus the newly displayed numeric limit.
                                press(0x31); press(0x30)  # 10
                                numeric = work / 'settings-limit-value.png'
                                subprocess.run(['import', '-window', 'root', str(numeric)], check=True, timeout=10)
                                with Image.open(chosen) as a, Image.open(numeric) as b:
                                    delta = sum(ImageStat.Stat(ImageChops.difference(a.crop(content_bounds), b.crop(content_bounds))).mean)
                                    if delta < 5: raise RuntimeError('numeric limit did not appear')
                                if args.narrow:
                                    tree = subprocess.check_output(['xwininfo', '-root', '-tree'], env=env, text=True, timeout=10)
                                    match = re.search(r'(0x[0-9a-fA-F]+)\s+"PicTsumu"', tree)
                                    if match is None: raise RuntimeError('application window not found')
                                    x.XResizeWindow(display, int(match.group(1), 16), 400, 500); x.XFlush(display)
                                    time.sleep(1)
                                    subprocess.run(['import', '-window', 'root', str(work / 'settings-narrow.png')], check=True, timeout=10)
                            else:
                                press(0xff1b)  # Close menu without changing the selection.
                if confirm_settings:
                    if args.cell_limit_confirm_keyboard:
                        press(0xff09); press(0xff09)  # Cancel, then OK.
                    else:
                        shift = x.XKeysymToKeycode(display, 0xffe1)
                        t.XTestFakeKeyEvent(display, shift, 1, 0)
                        press(0xff09)  # Shift+Tab from the first field to OK.
                        t.XTestFakeKeyEvent(display, shift, 0, 0); x.XFlush(display)
                    subprocess.run(['import', '-window', 'root', str(work / 'confirm-focused.png')], check=True, timeout=10)
                    press(0x20)
                else:
                    press(0xff1b)  # Escape
                time.sleep(.5)
                restored = work / 'restored.png'
                subprocess.run(['import', '-window', 'root', str(restored)], check=True, timeout=10)
                if not args.narrow and not args.narrow_start:
                    with Image.open(before) as a, Image.open(restored) as b:
                        delta = sum(ImageStat.Stat(ImageChops.difference(a.crop((200, 230, 700, 500)), b.crop((200, 230, 700, 500)))).mean)
                        if delta > 5: raise RuntimeError('cell menu did not close')
                deadline = time.monotonic() + 10
                while True:
                    saved = json.loads((data / 'project.json').read_text())['table']
                    settings_saved = saved['cells'][0].get('settings', {})
                    if not confirm_settings or (settings_saved.get('padding', {}).get('top') == 7 and
                            (not args.cell_limit_confirm_keyboard or settings_saved.get('sizeLimit') == {'mode': 'LONG_WITHIN', 'value': 10})):
                        break
                    if time.monotonic() >= deadline: raise RuntimeError('edited padding was not persisted')
                    time.sleep(.1)
                if confirm_settings:
                    edited_cell, other_cell = saved['cells']
                    expected_settings = json.loads(json.dumps(other_cell['settings']))
                    expected_settings['padding']['top'] = 7
                    if args.cell_limit_confirm_keyboard: expected_settings['sizeLimit'] = {'mode': 'LONG_WITHIN', 'value': 10}
                    valid_table = (
                        edited_cell['settings'] == expected_settings
                        and other_cell['settings']['padding'] == {'left': 0, 'top': 0, 'right': 0, 'bottom': 0}
                        and [(c['x'], c['y'], c['imageFile'], c['sourceSize']) for c in saved['cells']]
                        == [(c['x'], c['y'], c['imageFile'], c['sourceSize']) for c in table['cells']]
                        and saved['columns'] == table['columns'] and saved['rows'] == table['rows']
                    )
                else:
                    valid_table = saved == table
                if not valid_table or any(not path.is_file() or path.read_bytes() != original for path, original in original_sources.items()):
                    raise RuntimeError('cell menu changed the table or source files')
                if confirm_settings:
                    app.kill(); app.wait(timeout=10)
                    app = subprocess.Popen([str(APP)], cwd='/', env=env, stdout=output, stderr=subprocess.STDOUT)
                    time.sleep(5)
                    if app.poll() is not None: raise RuntimeError('application did not restart')
                    for _ in range(9): press(0xff09)
                    press(0x20); press(0xff09); press(0x20)
                    time.sleep(.5)
                    reopened = work / 'settings-reopened.png'
                    subprocess.run(['import', '-window', 'root', str(reopened)], check=True, timeout=10)
                    with Image.open(edited) as a, Image.open(reopened) as b:
                        difference = sum(ImageStat.Stat(ImageChops.difference(a.crop((208, 310, 214, 321)), b.crop((208, 310, 214, 321)))).mean)
                        if not args.narrow_start and difference > 15: raise RuntimeError('saved top padding did not reappear after restart')
                    if args.cell_limit_confirm_keyboard:
                        for _ in range(7): press(0xff09)  # Reach the restored limit value.
                        limit_reopened = work / 'settings-limit-reopened.png'
                        subprocess.run(['import', '-window', 'root', str(limit_reopened)], check=True, timeout=10)
                        with Image.open(numeric) as a, Image.open(limit_reopened) as b:
                            # Scroll settling may shift the field a few pixels; the
                            # caret can also be at the other end of the value.
                            template = a.crop((211, 498, 221, 512))
                            difference = min(sum(ImageStat.Stat(ImageChops.difference(template, b.crop((211, 498 + dy, 221, 512 + dy)))).mean)
                                             for dy in range(-6, 7))
                            if not args.narrow_start and difference > 25: raise RuntimeError(f'saved limit did not reappear after restart: {difference}')
                result = 'cell settings saved and restored' if confirm_settings else 'cell menu and dismissal'
                print(f'PASS keyboard {result}; screenshots={work}', flush=True)
                return
            if args.bad_thumbnail:
                subprocess.run(['import', '-window', 'root', str(before)], check=True, timeout=10)
                log_text = (work / 'app.log').read_text(errors='replace')
                if 'ThumbnailLoading' not in log_text:
                    raise RuntimeError('thumbnail failure was not logged')
                saved = json.loads((data / 'project.json').read_text())['table']
                if len(saved['cells']) != 2 or not source.is_file() or app.poll() is not None:
                    raise RuntimeError('thumbnail failure changed the table or terminated the app')
                print(f'PASS corrupt thumbnail logged and table retained; screenshot={before}', flush=True)
                return
            if args.selection or args.selection_keyboard or args.selection_keyboard_only:
                def click(px, py):
                    t.XTestFakeMotionEvent(display, -1, px, py, 0)
                    t.XTestFakeButtonEvent(display, 1, 1, 0)
                    t.XTestFakeButtonEvent(display, 1, 0, 0)
                    x.XFlush(display)
                def move_away():
                    t.XTestFakeMotionEvent(display, -1, 500, 500, 0)
                    x.XFlush(display)
                    time.sleep(.4)
                def press(symbol):
                    code = x.XKeysymToKeycode(display, symbol)
                    t.XTestFakeKeyEvent(display, code, 1, 0)
                    t.XTestFakeKeyEvent(display, code, 0, 0)
                    x.XFlush(display); time.sleep(.2)
                if args.selection_keyboard_only:
                    for _ in range(4): press(0xff09)  # Tab to Select cells
                    press(0x20)  # Space starts selection mode
                else:
                    click(780, 135)
                time.sleep(1)
                move_away()
                subprocess.run(['import', '-window', 'root', str(before)], check=True, timeout=10)
                if args.selection_keyboard_only:
                    for _ in range(2): press(0xff09)  # Table, then first cell
                    press(0x20)
                else:
                    click(110, 260)
                time.sleep(1)
                move_away()
                subprocess.run(['import', '-window', 'root', str(after)], check=True, timeout=10)
                if args.selection_keyboard_only:
                    if not os.environ.get('PICTSUMU_TEST_NO_SPACE'): press(0x20)
                    time.sleep(1)
                elif args.selection_keyboard:
                    tab = x.XKeysymToKeycode(display, 0xff09)
                    for _ in range(2):
                        t.XTestFakeKeyEvent(display, tab, 1, 0)
                        t.XTestFakeKeyEvent(display, tab, 0, 0)
                        x.XFlush(display)
                        time.sleep(.2)
                    subprocess.run(['import', '-window', 'root', str(work / 'focused.png')], check=True, timeout=10)
                    code = x.XKeysymToKeycode(display, 0x20)  # Space
                    if not os.environ.get('PICTSUMU_TEST_NO_SPACE'):
                        t.XTestFakeKeyEvent(display, code, 1, 0)
                        t.XTestFakeKeyEvent(display, code, 0, 0)
                    x.XFlush(display)
                    time.sleep(1)
                else:
                    click(110, 260); time.sleep(1)
                move_away()
                restored = work / 'restored.png'
                subprocess.run(['import', '-window', 'root', str(restored)], check=True, timeout=10)
                from PIL import ImageChops, ImageStat
                with Image.open(before) as a, Image.open(after) as b, Image.open(restored) as c:
                    # Compare only the top border: pointer hover legitimately changes
                    # the cell interior after the first click.
                    bounds = (64, 172, 164, 175)
                    if ImageChops.difference(a.crop(bounds), b.crop(bounds)).getbbox() is None:
                        raise RuntimeError('selection did not change the first cell')
                    selected_delta = sum(ImageStat.Stat(ImageChops.difference(a.crop(bounds), b.crop(bounds))).mean)
                    restored_delta = sum(ImageStat.Stat(ImageChops.difference(a.crop(bounds), c.crop(bounds))).mean)
                    if restored_delta >= selected_delta / 2:
                        raise RuntimeError('deselect did not restore the first cell')
                    if args.selection_keyboard_only:
                        focus_delta = sum(ImageStat.Stat(ImageChops.difference(a.crop((70, 176, 158, 179)), c.crop((70, 176, 158, 179)))).mean)
                        if focus_delta < 15:
                            raise RuntimeError('focused cell indicator was not visible after deselection')
                saved = json.loads((data / 'project.json').read_text())['table']
                if len(saved['cells']) != 2 or not source.is_file() or not last.is_file():
                    raise RuntimeError('selection changed the table or source files')
                print(f'PASS selecting and deselecting preserves the table; screenshots={work}', flush=True)
                return
            subprocess.run(['import', '-window', 'root', str(before)], check=True, timeout=10)
            t.XTestFakeMotionEvent(display, -1, 400 if horizontal else 100, 320 if horizontal else 350, 0)
            x.XFlush(display)
            shift_key = x.XKeysymToKeycode(display, 0xFFE1)
            if keyboard:
                def press(symbol):
                    code = x.XKeysymToKeycode(display, symbol)
                    t.XTestFakeKeyEvent(display, code, 1, 0)
                    t.XTestFakeKeyEvent(display, code, 0, 0)
                    x.XFlush(display)
                # Tab through the top-level controls; arrow events are only effective
                # when the table or a descendant owns keyboard focus.
                keyboard_changed = False
                for _ in range(18):
                    press(0xff09)  # Tab
                    time.sleep(.15)
                    subprocess.run(['import', '-window', 'root', str(before)], check=True, timeout=10)
                    if not os.environ.get('PICTSUMU_TEST_NO_ARROWS'):
                        for _ in range(6):
                            press(0xff53 if horizontal else 0xff54)  # Right / Down
                            time.sleep(.08)
                    time.sleep(.3)
                    subprocess.run(['import', '-window', 'root', str(after)], check=True, timeout=10)
                    with Image.open(before) as a, Image.open(after) as b:
                        def red_count(im):
                            return sum(1 for r, g, bl in im.convert('RGB').crop((112, 220, 212, 630)).getdata() if r > 220 and g < 30 and bl < 30)
                        if red_count(a) > 100 and red_count(b) < red_count(a) // 4:
                            keyboard_changed = True
                            break
                if not keyboard_changed:
                    raise RuntimeError('arrow keys did not change the table viewport')
            elif shifted:
                t.XTestFakeKeyEvent(display, shift_key, 1, 0)
            button = 5
            for _ in range(0 if keyboard else 6):
                t.XTestFakeButtonEvent(display, button, 1, 0)
                t.XTestFakeButtonEvent(display, button, 0, 0)
                x.XFlush(display)
                time.sleep(.1)
            if shifted:
                t.XTestFakeKeyEvent(display, shift_key, 0, 0)
                x.XFlush(display)
            time.sleep(1)
            subprocess.run(['import', '-window', 'root', str(after)], check=True, timeout=10)
            def red_pixels(path):
                with Image.open(path) as image:
                    pixels = image.convert('RGB').crop((112, 220, 212, 630)).getdata()
                    return sum(1 for r, g, b in pixels if r > 220 and g < 30 and b < 30)
            before_red, after_red = red_pixels(before), red_pixels(after)
            if before_red < 100 or after_red > before_red // 4:
                raise RuntimeError(f'first cell did not scroll out: red pixels {before_red} -> {after_red}')
            if keyboard:
                for _ in range(8):
                    press(0xff51 if horizontal else 0xff52)  # Left / Up
                    time.sleep(.08)
                time.sleep(.5)
                restored = work / 'restored.png'
                subprocess.run(['import', '-window', 'root', str(restored)], check=True, timeout=10)
                if red_pixels(restored) < before_red // 2:
                    raise RuntimeError('opposite arrow did not restore the first cell')
            print(f'PASS {"horizontal keyboard" if horizontal and keyboard else "vertical keyboard" if keyboard else "horizontal" if horizontal else "vertical"} changed table viewport; screenshots={work}', flush=True)
    finally:
        if app is not None and app.poll() is None:
            app.kill()
            app.wait(timeout=10)
        x.XCloseDisplay(display)


if __name__ == '__main__':
    main()
