#!/usr/bin/env python3
"""Generate, render and verify a progressive JPEG with bounded-memory tools.

Run only after checking disk space and applying an external memory/I/O limit.
The generated input reuses the production coefficient backing store; the PNG
output is decoded separately and every pixel checked against the test pattern.
"""
import argparse
import json
import os
from pathlib import Path
import resource
import signal
import subprocess
import tempfile
import time

from rotated_png_render import EXIF, ROOT, Journal, SAMPLE_SECONDS, add_guard_args, check_guard_options, wait_monitored


class MetadataOnlyDone(Exception):
    """Internal control flow after the metadata-only report is written."""


def add_orientation(source, dest, journal):
    payload = b'Exif\0\0' + EXIF
    total = source.stat().st_size
    with source.open('rb') as src, dest.open('wb') as out:
        if src.read(2) != b'\xff\xd8':
            raise ValueError('expected JPEG SOI')
        out.write(b'\xff\xd8\xff\xe1' + (len(payload) + 2).to_bytes(2, 'big') + payload)
        while data := src.read(1024 * 1024):
            journal.check_guard()
            out.write(data)
            journal.progress = {'unit': 'bytes', 'completed': src.tell(), 'total': total}
            journal.write('sample')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--renderer', type=Path, required=True)
    parser.add_argument('--width', type=int, required=True)
    parser.add_argument('--height', type=int, required=True)
    parser.add_argument('--memory-limit-mib', type=int, default=0)
    parser.add_argument('--noise', action='store_true', help='use deterministic coordinate noise with JPEG tolerance 3')
    parser.add_argument('--profile-metadata', action='store_true', help='measure JPEG metadata scanning separately with a test-only Rust binary')
    parser.add_argument('--metadata-only', action='store_true', help='generate the input and measure only the metadata scan')
    parser.add_argument('--parent', type=Path, default=Path(tempfile.gettempdir()))
    parser.add_argument('--report', type=Path, required=True)
    add_guard_args(parser)
    args = parser.parse_args()
    check_guard_options(parser, args)
    if not (0 < args.width <= 65000 and 0 < args.height <= 65000 and args.memory_limit_mib >= 0):
        parser.error('invalid dimensions or memory limit')
    if args.metadata_only and not args.profile_metadata:
        parser.error('--metadata-only requires --profile-metadata')
    args.renderer = args.renderer.resolve(strict=True)
    args.parent = args.parent.resolve(strict=True)
    args.report = args.report.resolve()
    args.base_png = None  # Journal metadata is shared with the PNG stress runner.
    logdir = args.report.with_name(args.report.name + '.logs')
    logdir.mkdir()
    journal = Journal(logdir, args)
    journal.metadata['input_format'] = 'progressive JPEG'
    journal.metadata['pattern'] = 'noise' if args.noise else 'block-gray'
    def stop(_signal, _frame):
        raise KeyboardInterrupt('SIGTERM')
    signal.signal(signal.SIGTERM, stop)
    try:
        with tempfile.TemporaryDirectory(prefix='pictsumu-jpeg-qa-', dir=args.parent) as temp:
            work = Path(temp)
            journal.work = work
            journal.stage('compile')
            generator, verifier, decoder = work / 'generate', work / 'verify', work / 'decode'
            with (logdir / 'compile.log').open('wb') as log:
                subprocess.run(['cc', '-O2', '-I', ROOT / 'renderer/core/src/work', '-o', generator,
                                ROOT / 'tests/stress/generate_progressive_jpeg.c',
                                ROOT / 'renderer/core/src/codecs/work_file.c', '-ljpeg'], stdout=log, stderr=subprocess.STDOUT, check=True)
                subprocess.run(['cc', '-O2', '-o', verifier, ROOT / 'tests/stress/verify_rotated_pattern_ppm.c'],
                               stdout=log, stderr=subprocess.STDOUT, check=True)
                subprocess.run(['cc', '-O2', '-o', decoder, ROOT / 'tests/stress/png_to_ppm_rows.c', '-lpng'],
                               stdout=log, stderr=subprocess.STDOUT, check=True)
            profile_binary = None
            if args.profile_metadata:
                journal.stage('compile_metadata_profiler')
                with (logdir / 'metadata-build.log').open('wb') as err:
                    built = subprocess.run(['cargo', 'test', '-p', 'pictsumu-renderer-core', '--lib', '--release',
                                            '--no-run', '--message-format=json'], cwd=ROOT / 'renderer',
                                           stdout=subprocess.PIPE, stderr=err, check=True)
                artifacts = [json.loads(line) for line in built.stdout.splitlines()]
                profile_binary = next(item['executable'] for item in artifacts
                                      if item.get('reason') == 'compiler-artifact'
                                      and item.get('target', {}).get('name') == 'pictsumu_renderer_core'
                                      and item.get('profile', {}).get('test') and item.get('executable'))
            base, source, output = work / 'base.jpg', work / 'input.jpg', work / 'output.png'
            journal.stage('generate')
            progress = logdir / 'generate.stderr.log'
            with progress.open('wb') as err:
                command = [generator, base, str(args.width), str(args.height), work]
                if args.noise:
                    command.append('--noise')
                process = subprocess.Popen(command, stderr=err)
                if wait_monitored(process, progress, journal):
                    raise RuntimeError(f'JPEG generation failed; see {progress}')
            journal.stage('add_orientation')
            add_orientation(base, source, journal)
            base.unlink()
            def limit():
                if args.memory_limit_mib:
                    size = args.memory_limit_mib * 1024 * 1024
                    resource.setrlimit(resource.RLIMIT_AS, (size, size))
            metadata_profile = None
            if profile_binary:
                journal.stage('metadata_scan')
                profile_output = logdir / 'metadata-scan.stdout.log'
                environment = dict(os.environ, PICTSUMU_PROFILE_JPEG=str(source))
                with profile_output.open('wb') as stdout, (logdir / 'metadata-scan.stderr.log').open('wb') as stderr:
                    process = subprocess.Popen([profile_binary, '--exact', 'codecs::color::jpeg_scan_tests::profile_jpeg_metadata_scan',
                                                '--ignored', '--nocapture'], stdout=stdout, stderr=stderr,
                                               env=environment, preexec_fn=limit)
                    if wait_monitored(process, profile_output, journal):
                        raise RuntimeError(f'metadata profiler failed; see {profile_output}')
                metadata_profile = next(json.loads(line.split('METADATA_PROFILE ', 1)[1])
                                        for line in profile_output.read_text().splitlines()
                                        if 'METADATA_PROFILE ' in line)
                if metadata_profile['input_bytes'] != source.stat().st_size:
                    raise RuntimeError('metadata profiler input size differs')
            if args.metadata_only:
                journal.stage('write_report')
                report = {'scope': 'metadata_scan_only', 'kernel': os.uname().release, 'machine': os.uname().machine,
                          'memory_limit_mib': args.memory_limit_mib, 'sample_interval_seconds': SAMPLE_SECONDS,
                          'input_width': args.width, 'input_height': args.height,
                          'pattern': 'noise' if args.noise else 'block-gray', 'orientation': 6,
                          'metadata_scan_profile': metadata_profile, 'verification': 'not performed',
                          'log_directory': str(logdir)}
                report_temp = args.report.with_name(args.report.name + '.tmp')
                with report_temp.open('w') as out:
                    json.dump(report, out, indent=2)
                    out.write('\n')
                    out.flush()
                    os.fsync(out.fileno())
                os.replace(report_temp, args.report)
                # The temporary directory is removed on leaving the with block.
            else:
                report = None
            if args.metadata_only:
                raise MetadataOnlyDone()
            request = work / 'request.json'
            request.write_text(json.dumps({'version': 1, 'output': {'filePath': str(output), 'format': 'png', 'compressionLevel': 1},
                'workDir': str(work), 'drawCommands': [{'type': 'image', 'filePath': str(source), 'left': 0, 'top': 0,
                    'right': args.height, 'bottom': args.width}]}))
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
                    checked = subprocess.Popen([verifier, str(args.width), str(args.height), '--noise' if args.noise else '--block-gray'],
                                               stdin=decoded.stdout, stdout=stdout, stderr=stderr)
                except BaseException:
                    decoded.terminate()
                    decoded.wait()
                    raise
                decoded.stdout.close()
                checked_status = wait_monitored(checked, progress, journal, auxiliary=decoded)
                decode_status = decoded.wait()
            if decode_status or checked_status:
                raise RuntimeError(f'verification failed; see {progress} and {logdir / "decoder.stderr.log"}')
            max_error = next(int(line.split()[1]) for line in progress.read_text().splitlines()
                             if line.startswith('MAX_COMPONENT_ERROR '))
            journal.stage('write_report')
            report = {'kernel': os.uname().release, 'machine': os.uname().machine, 'renderer': str(args.renderer),
                'input_width': args.width, 'input_height': args.height, 'input_format': 'progressive JPEG',
                'pattern': 'noise' if args.noise else 'block-gray', 'pixel_tolerance': 3 if args.noise else 0,
                'max_component_error': max_error, 'orientation': 6,
                'memory_limit_mib': args.memory_limit_mib, 'render_seconds': render_seconds,
                'total_seconds': time.monotonic() - journal.start, 'sampled_render_peaks': journal.render_peaks,
                'sample_interval_seconds': SAMPLE_SECONDS, 'peak_sample_interval_seconds': 1.0, 'input_jpeg_bytes': source.stat().st_size,
                'output_png_bytes': output.stat().st_size, 'verification': (logdir / 'verify.stdout.log').read_text().strip(),
                'log_directory': str(logdir), 'metadata_scan_profile': metadata_profile}
            report_temp = args.report.with_name(args.report.name + '.tmp')
            with report_temp.open('w') as out:
                json.dump(report, out, indent=2)
                out.write('\n')
                out.flush()
                os.fsync(out.fileno())
            os.replace(report_temp, args.report)
        journal.work = None
        journal.stage('complete')
        journal.write('completed', extra={'outcome': 'success'}, force=True)
        print(json.dumps(report))
    except MetadataOnlyDone:
        journal.work = None
        journal.stage('complete')
        journal.write('completed', extra={'outcome': 'metadata_scan_only'}, force=True)
        print(json.dumps(report))
    except BaseException as error:
        journal.write('interrupted' if isinstance(error, KeyboardInterrupt) else 'failed',
                      extra={'outcome': 'interrupted' if isinstance(error, KeyboardInterrupt) else 'failed', 'error': str(error)}, force=True)
        raise
    finally:
        journal.close()


if __name__ == '__main__':
    main()
