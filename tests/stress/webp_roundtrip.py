#!/usr/bin/env python3
"""Measure overlapping WebP decode and encode; verify lossless pixels."""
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
    parser.add_argument('--size', type=int, required=True)
    parser.add_argument('--noise', action='store_true', help='use high-entropy RGB pixels')
    parser.add_argument('--memory-limit-mib', type=int, default=0)
    parser.add_argument('--parent', type=Path, default=Path(tempfile.gettempdir()))
    parser.add_argument('--report', type=Path, required=True)
    add_guard_args(parser)
    args = parser.parse_args()
    check_guard_options(parser, args)
    if not (0 < args.size <= 16383 and args.memory_limit_mib >= 0):
        parser.error('invalid WebP size or memory limit')
    args.renderer = args.renderer.resolve(strict=True)
    args.parent = args.parent.resolve(strict=True)
    args.report = args.report.resolve()
    args.width = args.height = args.size
    args.base_png = None
    logdir = args.report.with_name(args.report.name + '.logs')
    logdir.mkdir()
    journal = Journal(logdir, args)
    journal.metadata['test'] = 'lossless WebP decode and encode overlap'
    journal.metadata['pattern'] = 'noise' if args.noise else 'coordinates'
    def stop(_signal, _frame):
        raise KeyboardInterrupt('SIGTERM')
    signal.signal(signal.SIGTERM, stop)
    try:
        with tempfile.TemporaryDirectory(prefix='pictsumu-webp-qa-', dir=args.parent) as temp:
            work = Path(temp)
            journal.work = work
            journal.stage('compile')
            generator, verifier, decoder = work / 'generate', work / 'verify', work / 'decode'
            with (logdir / 'compile.log').open('wb') as log:
                for command in [
                    ['cc', '-O2', '-o', generator, ROOT / 'tests/stress/generate_coordinate_png.c', '-lpng'],
                    ['cc', '-O2', '-o', verifier, ROOT / 'tests/stress/verify_tiled_ppm.c'],
                    ['cc', '-O2', '-o', decoder, ROOT / 'tests/stress/webp_to_ppm.c', '-lwebp'],
                ]:
                    subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, check=True)
            png, first, output, request = work / 'input.png', work / 'input.webp', work / 'output.webp', work / 'request.json'
            journal.stage('generate')
            progress = logdir / 'generate.stderr.log'
            with progress.open('wb') as stderr:
                command = [generator, png, str(args.size), str(args.size)]
                if args.noise:
                    command.append('--noise')
                process = subprocess.Popen(command, stderr=stderr)
                if wait_monitored(process, progress, journal):
                    raise RuntimeError(f'input generation failed; see {progress}')
            def limit():
                if args.memory_limit_mib:
                    size = args.memory_limit_mib * 1024 * 1024
                    resource.setrlimit(resource.RLIMIT_AS, (size, size))
            def render(source, destination, phase):
                request.write_text(json.dumps({'version': 1, 'output': {'filePath': str(destination), 'format': 'webp', 'quality': 100},
                    'workDir': str(work), 'drawCommands': [{'type': 'image', 'filePath': str(source),
                    'left': 0, 'top': 0, 'right': args.size, 'bottom': args.size}]}))
                journal.stage(phase)
                progress = logdir / f'{phase}.stdout.log'
                started = time.monotonic()
                with progress.open('wb') as stdout, (logdir / f'{phase}.stderr.log').open('wb') as stderr:
                    process = subprocess.Popen([args.renderer, 'render', request], stdout=stdout, stderr=stderr, preexec_fn=limit)
                    if wait_monitored(process, progress, journal):
                        raise RuntimeError(f'{phase} exited {process.returncode}; see {logdir / (phase + ".stderr.log")}')
                return time.monotonic() - started
            render(png, first, 'prepare_webp')
            elapsed = render(first, output, 'render')
            journal.stage('verify')
            progress = logdir / 'verify.stderr.log'
            with progress.open('wb') as stderr, (logdir / 'verify.stdout.log').open('wb') as stdout, (logdir / 'decoder.stderr.log').open('wb') as decoder_error:
                decoded = subprocess.Popen([decoder, output], stdout=subprocess.PIPE, stderr=decoder_error)
                assert decoded.stdout is not None
                try:
                    command = [verifier, str(args.size), '1', '1']
                    if args.noise:
                        command.append('--noise')
                    checked = subprocess.Popen(command, stdin=decoded.stdout, stdout=stdout, stderr=stderr)
                except BaseException:
                    decoded.terminate()
                    decoded.wait()
                    raise
                decoded.stdout.close()
                status = wait_monitored(checked, progress, journal, auxiliary=decoded)
                decode_status = decoded.wait()
            if status or decode_status:
                raise RuntimeError(f'pixel verification failed; see {progress} and {logdir / "decoder.stderr.log"}')
            journal.stage('write_report')
            report = {'kernel': os.uname().release, 'machine': os.uname().machine, 'size': args.size,
                'pattern': 'noise' if args.noise else 'coordinates',
                'rgba_bytes': args.size * args.size * 4, 'memory_limit_mib': args.memory_limit_mib,
                'input_webp_bytes': first.stat().st_size, 'output_webp_bytes': output.stat().st_size,
                'render_seconds': elapsed, 'sample_interval_seconds': SAMPLE_SECONDS, 'peak_sample_interval_seconds': 1.0,
                'sampled_render_peaks': journal.render_peaks, 'sampled_all_phase_peaks': journal.peaks,
                'verification': (logdir / 'verify.stdout.log').read_text().strip(),
                'log_directory': str(logdir)}
            temporary = args.report.with_name(args.report.name + '.tmp')
            with temporary.open('w') as out:
                json.dump(report, out, indent=2)
                out.write('\n')
                out.flush()
                os.fsync(out.fileno())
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
