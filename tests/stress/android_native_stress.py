#!/usr/bin/env python3
"""Exercise the installed debug JNI on one explicitly selected Android device."""
import argparse
import csv
import json
import shlex
import shutil
import struct
import zlib
import signal
import subprocess
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = 'dev.ponkotuapps.picTsumu.appAndroid'
RUNNER = PACKAGE + '.test/androidx.test.runner.AndroidJUnitRunner'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--report', required=True, type=Path)
    parser.add_argument('--tile', type=int, default=1024)
    parser.add_argument('--width', type=int, help='source width for a single rectangular image')
    parser.add_argument('--height', type=int, help='source height for a single rectangular image')
    parser.add_argument('--rotate', action='store_true', help='add Exif orientation 6 (single source only)')
    parser.add_argument('--adam7', action='store_true', help='generate Adam7 PNG source')
    parser.add_argument('--noise', action='store_true', help='use deterministic incompressible pixel pattern')
    parser.add_argument('--webp', action='store_true', help='encode a lossless WebP input on the host, then render WebP to WebP over JNI')
    parser.add_argument('--host-renderer', type=Path, default=ROOT / 'renderer/target/release/pictsumu-renderer-cli')
    parser.add_argument('--progressive', action='store_true', help='generate progressive grayscale JPEG (requires --rotate)')
    parser.add_argument('--foreground', action='store_true', help='measure actual Activity and Foreground Service with PNG output')
    parser.add_argument('--distinct-inputs', action='store_true', help='use a separate managed file for every drawing command')
    parser.add_argument('--columns', type=int, default=4)
    parser.add_argument('--rows', type=int, default=10)
    parser.add_argument('--memory-mb', type=int)
    parser.add_argument('--timeout', type=int, default=1800)
    args = parser.parse_args()
    if min(args.tile, args.columns, args.rows, args.timeout) <= 0 or args.columns * args.rows > 1000:
        parser.error('positive dimensions and at most 1000 tiles required')
    if (args.width is None) != (args.height is None):
        parser.error('specify both width and height')
    if args.width is not None and (min(args.width, args.height) <= 0 or (args.columns, args.rows) != (1, 1)):
        parser.error('rectangular dimensions require positive width/height and --columns 1 --rows 1')
    if args.rotate and (args.columns, args.rows) != (1, 1):
        parser.error('rotation requires a single image')
    if args.noise and args.width is not None and not args.rotate:
        parser.error('noise without rotation requires square tiles')
    if args.foreground and (args.webp or args.rotate or args.adam7 or args.progressive):
        parser.error('foreground measurement requires unrotated PNG input and output')
    if args.webp and (args.rotate or args.adam7 or args.progressive or (args.columns, args.rows) != (1, 1)):
        parser.error('WebP roundtrip requires a single unrotated PNG source')
    if args.progressive and (args.adam7 or not args.rotate):
        parser.error('progressive JPEG requires --rotate and cannot use --adam7')
    src_width, src_height = args.width or args.tile, args.height or args.tile
    tile_width, tile_height = (src_height, src_width) if args.rotate else (src_width, src_height)
    if args.memory_mb is not None and args.memory_mb <= 0:
        parser.error('positive memory limit required')
    report = args.report.resolve()
    report.mkdir(parents=True, exist_ok=False)
    adb = ['adb', '-s', args.serial]
    def logged_run(command, timeout, output=None):
        with subprocess.Popen(command, start_new_session=True, stdout=output, stderr=subprocess.STDOUT if output else None) as child:
            with (report / 'processes.tsv').open('a') as journal:
                journal.write(f'{child.pid}\t{time.time()}\t{command[0]}\n')
            try:
                status = child.wait(timeout=timeout)
                if status:
                    raise subprocess.CalledProcessError(status, command)
            finally:
                if child.poll() is None:
                    import os
                    os.killpg(child.pid, signal.SIGTERM)
                    try:
                        child.wait(timeout=5)
                    except subprocess.TimeoutExpired:
                        os.killpg(child.pid, signal.SIGKILL)
                        child.wait()
    def remote(command, **kwargs):
        return subprocess.run(adb + ['shell', '-T', command], check=True, timeout=60, **kwargs)
    def private(command, **kwargs):
        return remote('run-as ' + PACKAGE + ' sh -c ' + shlex.quote(command), **kwargs)
    def stop(_sig, _frame):
        raise KeyboardInterrupt('terminated')
    signal.signal(signal.SIGTERM, stop)
    process = None
    pid = None
    owned = False
    try:
        # An existing directory or app process is not ours to destroy.
        if remote('pidof ' + PACKAGE + ' || true', capture_output=True).stdout.strip():
            raise RuntimeError('stop the app before the test')
        private('mkdir cache/native-stress')
        owned = True
        work = private('cd cache/native-stress && pwd', capture_output=True, text=True).stdout.strip()
        with tempfile.TemporaryDirectory(prefix='pictsumu-android-stress-') as tmp:
            tmp = Path(tmp)
            generator, decoder, verifier = [tmp / name for name in ('generate', 'decode', 'verify')]
            verifier_source = 'verify_rotated_pattern_ppm.c' if args.rotate else 'verify_tiled_ppm.c'
            decoder_source, decoder_libs = ('webp_to_ppm.c', ['-lwebp']) if args.webp else ('png_to_ppm_rows.c', ['-lpng'])
            for binary, source, libs in [(decoder, decoder_source, decoder_libs), (verifier, verifier_source, [])]:
                logged_run(['cc', '-O2', '-o', binary, ROOT / 'tests/stress' / source, *libs], 60)
            suffix = 'jpg' if args.progressive else 'png'
            base = tmp / ('base.' + suffix)
            if args.progressive:
                logged_run(['cc', '-O2', '-I', ROOT / 'renderer/core/src/work', '-o', generator,
                    ROOT / 'tests/stress/generate_progressive_jpeg.c', ROOT / 'renderer/core/src/codecs/work_file.c', '-ljpeg'], 60)
                command = [generator, base, str(src_width), str(src_height), tmp] + (['--noise'] if args.noise else [])
            else:
                logged_run(['cc', '-O2', '-o', generator, ROOT / 'tests/stress/generate_coordinate_png.c', '-lpng'], 60)
                command = [generator, base, str(src_width), str(src_height)] + (['--adam7'] if args.adam7 else []) + (['--noise'] if args.noise else [])
            logged_run(command, args.timeout)
            source = base
            if args.webp:
                source = tmp / 'input.webp'
                host_request = tmp / 'host-request.json'
                host_request.write_text(json.dumps({'version': 1, 'output': {'filePath': str(source), 'format': 'webp', 'quality': 100}, 'workDir': str(tmp), 'drawCommands': [{'type': 'image', 'filePath': str(base), 'left': 0, 'top': 0, 'right': src_width, 'bottom': src_height}]}))
                with (report / 'host-webp-render.log').open('wb') as out:
                    logged_run([args.host_renderer.resolve(strict=True), 'render', host_request], args.timeout, out)
                suffix = 'webp'
            if args.rotate:
                from rotated_png_render import EXIF
                source = tmp / ('oriented.' + suffix)
                with base.open('rb') as inp, source.open('wb') as out:
                    if args.progressive:
                        assert inp.read(2) == b'\xff\xd8'
                        payload = b'Exif\0\0' + EXIF
                        out.write(b'\xff\xd8\xff\xe1' + (len(payload) + 2).to_bytes(2, 'big') + payload)
                    else:
                        header = inp.read(33)
                        assert header[:8] == b'\x89PNG\r\n\x1a\n' and header[12:16] == b'IHDR'
                        chunk = b'eXIf' + EXIF
                        out.write(header + struct.pack('>I', len(EXIF)) + chunk + struct.pack('>I', zlib.crc32(chunk)))
                    shutil.copyfileobj(inp, out, 1024 * 1024)
            with source.open('rb') as stream:
                private('cat > cache/native-stress/tile.' + suffix, stdin=stream)
            if args.distinct_inputs:
                private('mkdir cache/native-stress/inputs')
                private('for n in $(seq 0 ' + str(args.columns * args.rows - 1) + '); do cp cache/native-stress/tile.' + suffix + ' cache/native-stress/inputs/$n.' + suffix + ' || exit; done')
            commands = []
            for y in range(args.rows):
                for x in range(args.columns):
                    input_path = work + '/inputs/' + str(y * args.columns + x) + '.' + suffix if args.distinct_inputs else work + '/tile.' + suffix
                    commands.append({'type': 'image', 'filePath': input_path, 'left': x * tile_width, 'top': y * tile_height, 'right': (x + 1) * tile_width, 'bottom': (y + 1) * tile_height})
            output_name = 'output.webp' if args.webp else 'output.png'
            output_config = {'filePath': work + '/' + output_name, 'format': 'webp', 'quality': 100} if args.webp else {'filePath': work + '/' + output_name, 'format': 'png', 'compressionLevel': 1}
            request = {'version': 1, 'output': output_config, 'workDir': work, 'drawCommands': commands}
            private('cat > cache/native-stress/request.json', input=json.dumps(request).encode())
            with (report / 'instrument.log').open('wb') as log:
                test_arg = 'foregroundStress' if args.foreground else 'nativeStress'
                test_class = 'ForegroundResourceTest' if args.foreground else 'NativeStressTest'
                process = subprocess.Popen(adb + ['shell', 'am', 'instrument', '-w', '-r', '-e', test_arg, 'true', '-e', 'class', PACKAGE + '.' + test_class, RUNNER], stdout=log, stderr=subprocess.STDOUT)
                print(f'host pid={process.pid}, started={time.time()}', flush=True)
                deadline = time.monotonic() + 60
                while time.monotonic() < deadline and process.poll() is None:
                    ready = private('cat cache/native-stress/ready 2>/dev/null || true', capture_output=True, text=True).stdout.strip()
                    if ready.isdecimal():
                        pid = int(ready)
                        break
                    time.sleep(.25)
                if pid is None:
                    raise RuntimeError('instrumentation did not become ready')
                print(f'device pid={pid}', flush=True)
                if args.memory_mb:
                    with (report / 'memory-limiter.log').open('wb') as limit_log:
                        remote(f'am memory-limiter manual {pid} {args.memory_mb}MB', stdout=limit_log, stderr=subprocess.STDOUT)
                        remote('am memory-limiter status', stdout=limit_log, stderr=subprocess.STDOUT)
                    with (report / 'process-budget.log').open('wb') as budget_log:
                        remote('dumpsys activity processes ' + PACKAGE, stdout=budget_log, stderr=subprocess.STDOUT)
                started = time.monotonic()
                private('touch cache/native-stress/start')
                status = process.wait(timeout=args.timeout)
                elapsed = time.monotonic() - started
            instrument = (report / 'instrument.log').read_text(errors='replace')
            if status or 'OK (1 test)' not in instrument:
                raise RuntimeError('instrumentation did not pass; see instrument.log')
            for name in ('samples.tsv', 'renderer.log', 'cgroup.txt', output_name):
                with (report / name).open('wb') as stream:
                    private('cat cache/native-stress/' + name, stdout=stream)
            with (report / 'verification.log').open('wb') as log:
                decoded = subprocess.Popen([decoder, report / output_name, '--opaque'], stdout=subprocess.PIPE, stderr=log)
                print(f'decoder pid={decoded.pid}, started={time.time()}', flush=True)
                try:
                    verify_args = [str(src_width), str(src_height), '--noise' if args.noise else '--block-gray' if args.progressive else '--wide-coordinates'] if args.rotate else [str(src_width), str(args.columns), str(args.rows)] + (['--noise'] if args.noise else ['--tile-height', str(src_height)])
                    check = subprocess.Popen([verifier, *verify_args], stdin=decoded.stdout, stdout=log, stderr=log)
                    print(f'verifier pid={check.pid}, started={time.time()}', flush=True)
                    try:
                        decoded.stdout.close()
                        if check.wait(timeout=args.timeout) or decoded.wait(timeout=60):
                            raise RuntimeError('pixel verification failed')
                    finally:
                        if check.poll() is None:
                            check.terminate()
                            try: check.wait(timeout=5)
                            except subprocess.TimeoutExpired: check.kill(); check.wait()
                finally:
                    if decoded.poll() is None:
                        decoded.terminate()
                        try: decoded.wait(timeout=5)
                        except subprocess.TimeoutExpired: decoded.kill(); decoded.wait()
            with (report / 'samples.tsv').open() as stream:
                samples = list(csv.DictReader(stream, delimiter='\t'))
            fields = ['pss_kib', 'native_pss_kib', 'rss_kib', 'rss_hwm_kib', 'native_heap_bytes', 'work_bytes', 'work_allocated_bytes', 'unlinked_bytes', 'unlinked_allocated_bytes', 'fd_count', 'read_bytes', 'write_bytes']
            summary = {'width': tile_width * args.columns, 'height': tile_height * args.rows, 'rgba_bytes': tile_width * tile_height * args.columns * args.rows * 4, 'source_width': src_width, 'source_height': src_height, 'source_format': 'WebP' if args.webp else 'progressive JPEG' if args.progressive else 'Adam7 PNG' if args.adam7 else 'PNG', 'orientation': 6 if args.rotate else 1, 'pattern': 'noise' if args.noise else 'coordinate', 'output_format': 'WebP' if args.webp else 'PNG', 'input_count': args.columns * args.rows if args.distinct_inputs else 1, 'draw_command_count': args.columns * args.rows, 'foreground': args.foreground, 'seconds': elapsed, 'memory_limit_mb': args.memory_mb, 'samples': len(samples), 'baseline': samples[0], 'peak': {f: max(int(s[f]) for s in samples if s.get(f, '').isdigit()) for f in fields if any(s.get(f, '').isdigit() for s in samples)}, 'output_bytes': (report / output_name).stat().st_size}
            (report / 'summary.json').write_text(json.dumps(summary, indent=2) + '\n')
            print(json.dumps(summary, indent=2), flush=True)
            (report / output_name).unlink()
    finally:
        if process is not None and process.poll() is None:
            # Only this test's freshly started instrumentation owns the target app.
            remote('am force-stop ' + PACKAGE)
            try: process.wait(timeout=10)
            except subprocess.TimeoutExpired: process.terminate(); process.wait(timeout=10)
        if pid is not None and args.memory_mb:
            with (report / 'memory-limiter-events.log').open('w') as event_log:
                logs = subprocess.run(adb + ['logcat', '-d', '-s', 'MemoryLimiter:I', 'ActivityManager:I', '*:S'], capture_output=True, text=True, timeout=30, check=True).stdout
                for line in logs.splitlines():
                    if f'pid={pid} ' in line or f'process {pid}' in line or f'Killing {pid}:' in line:
                        event_log.write(line + '\n')
            # Restore the constraint only if this PID is still the same app.
            current = remote('pidof ' + PACKAGE + ' || true', capture_output=True, text=True).stdout.split()
            if str(pid) in current:
                remote(f'am memory-limiter manual {pid} none')
        if owned:
            for name in ('samples.tsv', 'renderer.log', 'cgroup.txt'):
                path = report / name
                if not path.exists():
                    with path.open('wb') as stream:
                        private('cat cache/native-stress/' + name + ' 2>/dev/null || true', stdout=stream)
            private('rm -rf cache/native-stress')


if __name__ == '__main__':
    main()
