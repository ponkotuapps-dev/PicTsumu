#!/usr/bin/env python3
"""Stop an actual test-owned foreground save and verify recovery on the next launch."""
import argparse
import re
import signal
import subprocess
import time
from pathlib import Path

PACKAGE = 'dev.ponkotuapps.picTsumu.appAndroid'
RUNNER = PACKAGE + '.test/androidx.test.runner.AndroidJUnitRunner'
ROOT = 'cache/real-process-recovery'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--report', required=True, type=Path)
    parser.add_argument('--background-seconds', type=int, default=0, help='check progress after pressing Home')
    parser.add_argument('--screen-off-seconds', type=int, default=0, help='check progress with display asleep, then wake')
    args = parser.parse_args()
    if min(args.background_seconds, args.screen_off_seconds) < 0 or args.background_seconds + args.screen_off_seconds > 35:
        parser.error("background and screen-off duration must be between 0 and 35 seconds combined")
    args.report.mkdir(parents=True, exist_ok=False)
    adb = ['adb', '-s', args.serial]
    def shell(command, **kwargs):
        return subprocess.run(adb + ['shell', command], check=True, timeout=30, **kwargs)
    def pref(command):
        return shell('run-as ' + PACKAGE + ' ' + command, capture_output=True, text=True).stdout.strip()
    def pidof():
        return shell('pidof ' + PACKAGE + ' || true', capture_output=True, text=True).stdout.split()
    def stop(_sig, _frame):
        raise KeyboardInterrupt('terminated')
    signal.signal(signal.SIGTERM, stop)
    if pidof():
        raise RuntimeError('stop the target app before the test')
    if pref('sh -c "test ! -e ' + ROOT + ' && echo absent"') != 'absent':
        raise RuntimeError('existing recovery test directory')
    current = None
    work = None
    owned = False
    def launch(phase, log):
        process = subprocess.Popen(adb + ['shell', 'am', 'instrument', '-w', '-r', '-e', 'processRecovery', phase, '-e', 'class', PACKAGE + '.RealProcessRecoveryTest', RUNNER], stdout=log, stderr=subprocess.STDOUT)
        print(f'{phase}: host pid={process.pid}, started={time.time()}', flush=True)
        return process
    try:
        with (args.report / 'start.log').open('wb') as log:
            current = launch('start', log)
            owned = True
            deadline = time.monotonic() + 60
            marker = []
            while current.poll() is None and time.monotonic() < deadline:
                marker = pref('sh -c "cat ' + ROOT + '/ready 2>/dev/null || true"').splitlines()
                if len(marker) == 3:
                    break
                time.sleep(.2)
            if len(marker) != 3:
                raise RuntimeError('save did not start')
            pid, work, name = marker
            if not pid.isdecimal() or not re.fullmatch(r'save-[0-9]+', work) or not re.fullmatch(r'PicTsumu-process-recovery-[0-9]+', name) or pid not in pidof():
                raise RuntimeError('invalid or stale marker')
            services = shell('dumpsys activity services ' + PACKAGE, capture_output=True, text=True).stdout
            (args.report / 'foreground-service.txt').write_text(services)
            if 'AndroidSaveService' not in services or 'isForeground=true' not in services:
                raise RuntimeError('save foreground service is not active')
            def progress():
                for _ in range(10):
                    fields = pref('sh -c "cat ' + ROOT + '/progress 2>/dev/null || true"').split()
                    if len(fields) == 2 and all(f.isdecimal() for f in fields):
                        return int(fields[0])
                    time.sleep(.1)
                raise RuntimeError('save progress sample unavailable')
            def observe(label, seconds):
                before = progress()
                records = []
                end = time.monotonic() + seconds
                while time.monotonic() < end:
                    if pid not in pidof():
                        raise RuntimeError('save process stopped during ' + label)
                    records.append([time.time(), progress()])
                    time.sleep(.5)
                after = progress()
                (args.report / (label + '.txt')).write_text(f'before={before} after={after}\n' + '\n'.join(str(r) for r in records))
                if after <= before:
                    raise RuntimeError('save progress did not advance during ' + label)
            if args.background_seconds or args.screen_off_seconds:
                shell('input keyevent KEYCODE_HOME')
                for _ in range(10):
                    focus = shell('dumpsys window | grep mCurrentFocus', capture_output=True, text=True).stdout
                    if PACKAGE not in focus:
                        break
                    time.sleep(.3)
                (args.report / 'background-focus.txt').write_text(focus)
                if PACKAGE in focus:
                    raise RuntimeError('app did not leave foreground')
            if args.background_seconds:
                observe('background', args.background_seconds)
            if args.screen_off_seconds:
                try:
                    shell('input keyevent KEYCODE_SLEEP')
                    for _ in range(10):
                        power = shell('dumpsys power | grep -E "mWakefulness=|Display Power"', capture_output=True, text=True).stdout
                        if 'mWakefulness=Asleep' in power or 'mWakefulness=Dozing' in power:
                            break
                        time.sleep(.3)
                    (args.report / 'screen-off-power.txt').write_text(power)
                    if 'mWakefulness=Asleep' not in power and 'mWakefulness=Dozing' not in power:
                        raise RuntimeError('device display did not sleep')
                    observe('screen-off', args.screen_off_seconds)
                finally:
                    shell('input keyevent KEYCODE_WAKEUP')
            print(f'force-stopping test-owned device pid={pid} with work={work}', flush=True)
            (args.report / 'interrupted.txt').write_text('\n'.join(marker) + '\n')
            shell('am force-stop ' + PACKAGE)
            current.wait(timeout=15)
            if pidof():
                raise RuntimeError('target process did not stop')
            if pref('sh -c "test -d cache/' + work + ' && echo present"') != 'present':
                raise RuntimeError('interrupted work not present')
        with (args.report / 'verify.log').open('wb') as log:
            current = launch('verify', log)
            status = current.wait(timeout=120)
        text = (args.report / 'verify.log').read_text(errors='replace')
        if status or 'INSTRUMENTATION_STATUS_CODE: 0' not in text or 'INSTRUMENTATION_STATUS_CODE: -2' in text or 'INSTRUMENTATION_CODE: -1' not in text:
            raise RuntimeError('recovery test failed')
        if pidof():
            raise RuntimeError('test process remains after instrumentation')
        print('Verified real force-stop and restart recovery.', flush=True)
    finally:
        if current is not None and current.poll() is None:
            shell('am force-stop ' + PACKAGE)
            try: current.wait(timeout=10)
            except subprocess.TimeoutExpired: current.terminate(); current.wait(timeout=10)
        if owned:
            # Remove only the marker-confirmed, test-owned directory on failure.
            if work is not None and re.fullmatch(r'save-[0-9]+', work):
                shell('run-as ' + PACKAGE + ' rm -rf cache/' + work)
            shell('run-as ' + PACKAGE + ' rm -rf ' + ROOT)


if __name__ == '__main__':
    main()
