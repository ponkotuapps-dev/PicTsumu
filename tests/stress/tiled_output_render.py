#!/usr/bin/env python3
"""Render many small image commands and verify every output pixel row by row."""
import argparse
import json
import os
from pathlib import Path
import resource
import signal
import subprocess
import tempfile
import time

from rotated_png_render import Journal, ROOT, SAMPLE_SECONDS, add_guard_args, check_guard_options, wait_monitored


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--renderer', type=Path, required=True)
    parser.add_argument('--tile-size', type=int, required=True)
    parser.add_argument('--columns', type=int, required=True)
    parser.add_argument('--rows', type=int, required=True)
    parser.add_argument('--memory-limit-mib', type=int, default=0)
    parser.add_argument('--parent', type=Path, default=Path(tempfile.gettempdir()))
    parser.add_argument('--report', type=Path, required=True)
    add_guard_args(parser)
    args = parser.parse_args()
    check_guard_options(parser, args)
    if not (0 < args.tile_size <= 1000000 and args.columns > 0 and args.rows > 0
            and args.columns * args.rows <= 100000 and args.memory_limit_mib >= 0):
        parser.error('invalid tile dimensions or command count')
    args.width, args.height = args.tile_size * args.columns, args.tile_size * args.rows
    if args.width > 1000000 or args.height > 1000000:
        parser.error('output dimensions exceed test limits')
    args.renderer = args.renderer.resolve(strict=True)
    args.parent = args.parent.resolve(strict=True)
    args.report = args.report.resolve()
    args.base_png = None
    logdir = args.report.with_name(args.report.name + '.logs')
    logdir.mkdir()
    journal = Journal(logdir, args)
    journal.metadata.update({'tile_size': args.tile_size, 'columns': args.columns, 'rows': args.rows})
    def stop(_signal, _frame):
        raise KeyboardInterrupt('SIGTERM')
    signal.signal(signal.SIGTERM, stop)
    try:
        with tempfile.TemporaryDirectory(prefix='pictsumu-tiled-qa-', dir=args.parent) as temp:
            work = Path(temp)
            journal.work = work
            journal.stage('compile')
            generator, verifier, decoder = work / 'generate', work / 'verify', work / 'decode'
            with (logdir / 'compile.log').open('wb') as log:
                for command in [
                    ['cc', '-O2', '-o', generator, ROOT / 'tests/stress/generate_coordinate_png.c', '-lpng'],
                    ['cc', '-O2', '-o', verifier, ROOT / 'tests/stress/verify_tiled_ppm.c'],
                    ['cc', '-O2', '-o', decoder, ROOT / 'tests/stress/png_to_ppm_rows.c', '-lpng'],
                ]:
                    subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, check=True)
            source, output, request = work / 'tile.png', work / 'output.png', work / 'request.json'
            journal.stage('generate')
            progress = logdir / 'generate.stderr.log'
            with progress.open('wb') as stderr:
                process = subprocess.Popen([generator, source, str(args.tile_size), str(args.tile_size)], stderr=stderr)
                if wait_monitored(process, progress, journal):
                    raise RuntimeError(f'input generation failed; see {progress}')
            journal.stage('prepare_request')
            commands = []
            for y in range(args.rows):
                for x in range(args.columns):
                    left, top = x * args.tile_size, y * args.tile_size
                    commands.append({'type': 'image', 'filePath': str(source), 'left': left, 'top': top,
                                     'right': left + args.tile_size, 'bottom': top + args.tile_size})
            request.write_text(json.dumps({'version': 1, 'output': {'filePath': str(output), 'format': 'png', 'compressionLevel': 1},
                                           'workDir': str(work), 'drawCommands': commands}, separators=(',', ':')))
            def limit():
                if args.memory_limit_mib:
                    size = args.memory_limit_mib * 1024 * 1024
                    resource.setrlimit(resource.RLIMIT_AS, (size, size))
            journal.stage('render')
            started = time.monotonic()
            progress = logdir / 'render.stdout.log'
            with progress.open('wb') as stdout, (logdir / 'render.stderr.log').open('wb') as stderr:
                process = subprocess.Popen([args.renderer, 'render', request], stdout=stdout, stderr=stderr, preexec_fn=limit)
                if wait_monitored(process, progress, journal):
                    raise RuntimeError(f'renderer exit {process.returncode}; see {logdir / "render.stderr.log"}')
            render_seconds = time.monotonic() - started
            journal.stage('verify')
            progress = logdir / 'verify.stderr.log'
            with progress.open('wb') as stderr, (logdir / 'verify.stdout.log').open('wb') as stdout, (logdir / 'decoder.stderr.log').open('wb') as decoder_error:
                decoded = subprocess.Popen([decoder, output], stdout=subprocess.PIPE, stderr=decoder_error)
                assert decoded.stdout is not None
                try:
                    checked = subprocess.Popen([verifier, str(args.tile_size), str(args.columns), str(args.rows)],
                                               stdin=decoded.stdout, stdout=stdout, stderr=stderr)
                except BaseException:
                    decoded.terminate()
                    decoded.wait()
                    raise
                decoded.stdout.close()
                verification_status = wait_monitored(checked, progress, journal, auxiliary=decoded)
                decode_status = decoded.wait()
            if decode_status or verification_status:
                raise RuntimeError(f'verification failed; see {progress} and {logdir / "decoder.stderr.log"}')
            journal.stage('write_report')
            report = {'kernel': os.uname().release, 'machine': os.uname().machine, 'renderer': str(args.renderer),
                      'tile_size': args.tile_size, 'columns': args.columns, 'rows': args.rows,
                      'width': args.width, 'height': args.height, 'rgba_bytes': args.width * args.height * 4,
                      'memory_limit_mib': args.memory_limit_mib, 'render_seconds': render_seconds,
                      'total_seconds': time.monotonic() - journal.start, 'sampled_render_peaks': journal.render_peaks,
                      'sample_interval_seconds': SAMPLE_SECONDS, 'peak_sample_interval_seconds': 1.0, 'source_png_bytes': source.stat().st_size,
                      'output_png_bytes': output.stat().st_size, 'verification': (logdir / 'verify.stdout.log').read_text().strip(),
                      'log_directory': str(logdir)}
            temporary = args.report.with_name(args.report.name + '.tmp')
            with temporary.open('w') as file:
                json.dump(report, file, indent=2)
                file.write('\n')
                file.flush()
                os.fsync(file.fileno())
            os.replace(temporary, args.report)
        journal.work = None
        journal.stage('complete')
        journal.write('completed', extra={'outcome': 'success'}, force=True)
        print(json.dumps(report))
    except BaseException as error:
        journal.write('interrupted' if isinstance(error, KeyboardInterrupt) else 'failed',
                      extra={'outcome': 'interrupted' if isinstance(error, KeyboardInterrupt) else 'failed',
                             'error': str(error)}, force=True)
        raise
    finally:
        journal.close()


if __name__ == '__main__':
    main()
