#!/usr/bin/env python3
"""Generate, render and independently verify a large EXIF-rotated PNG on Linux.

A durable progress journal and latest status live beside the requested report.
Samples are periodic and may miss short peaks; they do not prevent overload.
"""
import argparse
import datetime
import json
import os
from pathlib import Path
import resource
import signal
import struct
import subprocess
import tempfile
import time
import zlib

ROOT = Path(__file__).resolve().parents[2]
EXIF = b"II*\x00\x08\x00\x00\x00\x01\x00\x12\x01\x03\x00\x01\x00\x00\x00\x06\x00\x00\x00\x00\x00\x00\x00"
SAMPLE_SECONDS = 5.0


def add_guard_args(parser):
    parser.add_argument('--min-available-mib', type=int, default=0,
                        help='stop when system MemAvailable falls below this MiB; 0 disables')
    parser.add_argument('--max-io-full-avg10', type=float, default=0,
                        help='stop when system I/O full pressure avg10 reaches this percent; 0 disables')


def check_guard_options(parser, args):
    if args.min_available_mib < 0 or not 0 <= args.max_io_full_avg10 <= 100:
        parser.error('invalid safety guard threshold')


def system_sample(path):
    """OS-wide memory and filesystem state, not a process memory budget."""
    wanted = {"MemTotal", "MemAvailable", "Cached", "Dirty", "Writeback", "SwapTotal", "SwapFree"}
    try:
        fields = {}
        for line in Path('/proc/meminfo').read_text().splitlines():
            key, value = line.split(':', 1)
            if key in wanted:
                fields[key + '_bytes'] = int(value.split()[0]) * 1024
        fs = os.statvfs(path)
        fields['filesystem_available_bytes'] = fs.f_bavail * fs.f_frsize
        fields['load_average'] = list(os.getloadavg())
        for name in ('memory', 'io'):
            try:
                fields[name + '_pressure'] = Path('/proc/pressure', name).read_text().strip()
            except OSError:
                pass
        try:
            wanted_vm = {'pswpin', 'pswpout', 'pgmajfault'}
            fields['vm_counters'] = {key: int(value) for line in Path('/proc/vmstat').read_text().splitlines()
                                     for key, value in [line.split()] if key in wanted_vm}
        except (OSError, ValueError):
            pass
        return fields
    except (OSError, ValueError, IndexError):
        return None


def proc_counters(pid):
    try:
        path = Path(f'/proc/{pid}')
        status = (path / 'status').read_text()
        rss = next((int(line.split()[1]) * 1024 for line in status.splitlines() if line.startswith('VmRSS:')), 0)
        highwater = next((int(line.split()[1]) * 1024 for line in status.splitlines() if line.startswith('VmHWM:')), 0)
        io = dict(line.split(': ', 1) for line in (path / 'io').read_text().splitlines())
        return {'rss_bytes': rss, 'rss_highwater_bytes': highwater,
                'read_bytes': int(io['read_bytes']), 'write_bytes': int(io['write_bytes']),
                'rchar_bytes': int(io['rchar']), 'wchar_bytes': int(io['wchar'])}
    except (OSError, ValueError, KeyError, IndexError):
        return None


def temporary_bytes(directory, pid=None):
    """Count named work files and unlinked codec files held by the child.

    The latter are sampled through procfs and can disappear between samples.
    Multiple descriptors to the same unlinked inode count only once.
    """
    logical = allocated = 0
    try:
        for path in directory.rglob('*'):
            try:
                if path.is_file() and any(part.startswith(('.pictsumu', 'pictsumu-')) for part in path.relative_to(directory).parts):
                    stat = path.stat()
                    logical += stat.st_size
                    allocated += stat.st_blocks * 512
            except FileNotFoundError:
                pass
    except FileNotFoundError:
        pass
    if pid is not None:
        seen = set()
        try:
            for fd in Path(f'/proc/{pid}/fd').iterdir():
                try:
                    target = os.readlink(fd)
                    suffix = ' (deleted)'
                    if not target.endswith(suffix):
                        continue
                    path = Path(target[:-len(suffix)])
                    if not path.is_relative_to(directory) or not path.name.startswith('pictsumu-'):
                        continue
                    stat = fd.stat()
                    identity = (stat.st_dev, stat.st_ino)
                    if identity not in seen:
                        seen.add(identity)
                        logical += stat.st_size
                        allocated += stat.st_blocks * 512
                except (FileNotFoundError, PermissionError, OSError):
                    pass
        except (FileNotFoundError, PermissionError):
            pass
    return logical, allocated


class Journal:
    def __init__(self, directory, args):
        self.directory = directory
        self.start = time.monotonic()
        self.phase = 'setup'
        self.progress = None
        self.work = None
        self.peaks = {'rss_bytes': 0, 'rss_highwater_bytes': 0, 'auxiliary_rss_bytes': 0,
                      'auxiliary_rss_highwater_bytes': 0, 'combined_rss_bytes': 0,
                      'temporary_logical_bytes': 0, 'temporary_allocated_bytes': 0,
                      'read_bytes': 0, 'write_bytes': 0, 'rchar_bytes': 0, 'wchar_bytes': 0}
        self.render_peaks = dict(self.peaks)
        self.metadata = {'width': args.width, 'height': args.height, 'memory_limit_mib': args.memory_limit_mib,
                         'renderer': str(args.renderer), 'base_png': str(args.base_png) if args.base_png else None,
                         'parent': str(args.parent), 'report': str(args.report), 'pid': os.getpid()}
        self.min_available_mib = getattr(args, 'min_available_mib', 0)
        self.max_io_full_avg10 = getattr(args, 'max_io_full_avg10', 0)
        self.metadata['min_available_mib'] = self.min_available_mib
        self.metadata['max_io_full_avg10'] = self.max_io_full_avg10
        self.log = (directory / 'events.jsonl').open('a', encoding='utf-8')
        self.write('started', force=True)

    def write(self, event, *, process=None, extra=None, force=False):
        now = time.monotonic()
        proc = proc_counters(process.pid) if process is not None else None
        auxiliary_pid = extra.get('auxiliary_pid') if extra else None
        auxiliary = proc_counters(auxiliary_pid) if auxiliary_pid is not None else None
        logical, allocated = temporary_bytes(self.work, process.pid if process else None) if self.work else (0, 0)
        self.peaks['temporary_logical_bytes'] = max(self.peaks['temporary_logical_bytes'], logical)
        self.peaks['temporary_allocated_bytes'] = max(self.peaks['temporary_allocated_bytes'], allocated)
        if proc:
            for key in ('rss_bytes', 'rss_highwater_bytes', 'read_bytes', 'write_bytes', 'rchar_bytes', 'wchar_bytes'):
                self.peaks[key] = max(self.peaks[key], proc[key])
        if auxiliary:
            self.peaks['auxiliary_rss_bytes'] = max(self.peaks['auxiliary_rss_bytes'], auxiliary['rss_bytes'])
            self.peaks['auxiliary_rss_highwater_bytes'] = max(self.peaks['auxiliary_rss_highwater_bytes'], auxiliary['rss_highwater_bytes'])
        combined = (proc['rss_bytes'] if proc else 0) + (auxiliary['rss_bytes'] if auxiliary else 0)
        self.peaks['combined_rss_bytes'] = max(self.peaks['combined_rss_bytes'], combined)
        if self.phase == 'render':
            self.render_peaks['temporary_logical_bytes'] = max(self.render_peaks['temporary_logical_bytes'], logical)
            self.render_peaks['temporary_allocated_bytes'] = max(self.render_peaks['temporary_allocated_bytes'], allocated)
            if proc:
                for key in ('rss_bytes', 'rss_highwater_bytes', 'read_bytes', 'write_bytes', 'rchar_bytes', 'wchar_bytes'):
                    self.render_peaks[key] = max(self.render_peaks[key], proc[key])
            if auxiliary:
                for key in ('rss_bytes', 'rss_highwater_bytes'):
                    self.render_peaks['auxiliary_' + key] = max(self.render_peaks['auxiliary_' + key], auxiliary[key])
            self.render_peaks['combined_rss_bytes'] = max(self.render_peaks['combined_rss_bytes'], combined)
        if not force and now - getattr(self, 'last_sample', 0) < SAMPLE_SECONDS:
            return
        self.last_sample = now
        state = {'timestamp_utc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
                 'elapsed_seconds': round(now - self.start, 2), 'event': event, 'phase': self.phase,
                 'progress': self.progress, 'work_directory': str(self.work) if self.work else None,
                 'child_pid': process.pid if process is not None else None, 'child_process': proc,
                 'auxiliary_process': auxiliary,
                 'temporary_logical_bytes': logical, 'temporary_allocated_bytes': allocated,
                 'sampled_peaks': dict(self.peaks), 'system': system_sample(self.work or self.directory),
                 'metadata': self.metadata}
        if extra:
            state.update(extra)
        # Persist child logs before recording a status that refers to them.
        for path in self.directory.glob('*.log'):
            with path.open('rb') as child_log:
                os.fsync(child_log.fileno())
        line = json.dumps(state, ensure_ascii=False)
        self.log.write(line + '\n')
        self.log.flush()
        os.fsync(self.log.fileno())
        temporary = self.directory / 'status.json.tmp'
        with temporary.open('w', encoding='utf-8') as out:
            out.write(json.dumps(state, ensure_ascii=False, indent=2) + '\n')
            out.flush()
            os.fsync(out.fileno())
        os.replace(temporary, self.directory / 'status.json')
        directory_fd = os.open(self.directory, os.O_RDONLY | os.O_DIRECTORY)
        try:
            os.fsync(directory_fd)
        finally:
            os.close(directory_fd)
        print(f"{state['timestamp_utc']} {self.phase} {self.progress or ''} {event}", flush=True)

    def stage(self, phase, **extra):
        self.phase = phase
        self.progress = None
        self.write('phase_started', extra=extra, force=True)

    def check_guard(self, process=None):
        if not self.min_available_mib and not self.max_io_full_avg10:
            return
        state = system_sample(self.work or self.directory)
        reason = None
        if state is None:
            reason = 'system resource state unavailable'
        elif self.min_available_mib and state.get('MemAvailable_bytes', 0) < self.min_available_mib * 1024 * 1024:
            reason = 'available memory below threshold'
        elif self.max_io_full_avg10:
            try:
                full = next(line for line in state['io_pressure'].splitlines() if line.startswith('full '))
                pressure = float(next(part.split('=', 1)[1] for part in full.split() if part.startswith('avg10=')))
                if pressure >= self.max_io_full_avg10:
                    reason = f'I/O full pressure avg10 {pressure} reached threshold'
            except (KeyError, StopIteration, ValueError):
                reason = 'system I/O pressure unavailable'
        if reason:
            self.write('guard_triggered', process=process, extra={'guard_reason': reason}, force=True)
            raise RuntimeError(reason)

    def close(self):
        self.log.close()


def add_orientation(source, dest, width, height, journal, require_adam7=False):
    chunk = b'eXIf' + EXIF
    total = source.stat().st_size
    with source.open('rb') as src, dest.open('wb') as out:
        header = src.read(33)
        if len(header) != 33 or header[:8] != b'\x89PNG\r\n\x1a\n' or header[12:16] != b'IHDR':
            raise ValueError('invalid PNG header')
        if struct.unpack('>II', header[16:24]) != (width, height):
            raise ValueError('input PNG dimensions do not match arguments')
        if require_adam7 and header[28] != 1:
            raise ValueError('input PNG is not Adam7 interlaced')
        journal.metadata['input_interlace'] = 'Adam7' if header[28] == 1 else 'none'
        out.write(header)
        out.write(struct.pack('>I', len(EXIF)) + chunk + struct.pack('>I', zlib.crc32(chunk)))
        while data := src.read(1024 * 1024):
            journal.check_guard()
            out.write(data)
            journal.progress = {'unit': 'bytes', 'completed': src.tell(), 'total': total}
            journal.write('sample')


def tail_progress(path, offset, pending, journal):
    with path.open('rb') as stream:
        stream.seek(offset)
        data = stream.read(1024 * 1024)
        offset = stream.tell()
    parts = (pending + data).split(b'\n')
    for line in parts[:-1]:
        fields = line.split()
        if len(fields) == 3 and fields[0] == b'PROGRESS':
            try:
                journal.progress = {'unit': 'rows', 'completed': int(fields[1]), 'total': int(fields[2])}
            except ValueError:
                pass
    return offset, parts[-1][-256:]


def wait_monitored(process, progress_file, journal, auxiliary=None):
    offset, pending = 0, b''
    try:
        journal.write('process_started', process=process,
                      extra={'auxiliary_pid': auxiliary.pid if auxiliary else None}, force=True)
        while process.poll() is None:
            journal.check_guard(process)
            offset, pending = tail_progress(progress_file, offset, pending, journal)
            journal.write('sample', process=process,
                          extra={'auxiliary_pid': auxiliary.pid if auxiliary else None})
            time.sleep(1)
        while offset < progress_file.stat().st_size:
            offset, pending = tail_progress(progress_file, offset, pending, journal)
        journal.write('process_exited', process=process, extra={'exit_code': process.returncode}, force=True)
        return process.returncode
    except BaseException:
        for child in (process, auxiliary):
            if child is not None and child.poll() is None:
                child.terminate()
        for child in (process, auxiliary):
            if child is not None:
                try:
                    child.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    child.kill()
                    child.wait()
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--renderer', type=Path, required=True)
    parser.add_argument('--width', type=int, required=True)
    parser.add_argument('--height', type=int, required=True)
    parser.add_argument('--memory-limit-mib', type=int, default=0, help='renderer RLIMIT_AS in MiB; 0 leaves it unchanged')
    parser.add_argument('--base-png', type=Path, help='existing unrotated coordinate-pattern image')
    parser.add_argument('--adam7', action='store_true', help='generate or require an Adam7-interlaced input')
    parser.add_argument('--parent', type=Path, default=Path(tempfile.gettempdir()))
    parser.add_argument('--report', type=Path, required=True)
    add_guard_args(parser)
    args = parser.parse_args()
    check_guard_options(parser, args)
    if not (0 < args.width <= 1_000_000 and 0 < args.height <= 1_000_000 and args.memory_limit_mib >= 0):
        parser.error('invalid dimensions or memory limit')
    args.renderer = args.renderer.resolve(strict=True)
    args.parent = args.parent.resolve(strict=True)
    args.report = args.report.resolve()
    logdir = args.report.with_name(args.report.name + '.logs')
    logdir.mkdir()  # Never silently overwrite a previous run's recovery information.
    journal = Journal(logdir, args)
    def stop(_signal, _frame):
        raise KeyboardInterrupt('SIGTERM')
    signal.signal(signal.SIGTERM, stop)
    try:
        with tempfile.TemporaryDirectory(prefix='pictsumu-qa-', dir=args.parent) as temp:
            work = Path(temp)
            journal.work = work
            journal.stage('compile')
            generator, verifier, decoder_exe = work / 'generate', work / 'verify', work / 'png_to_ppm_rows'
            with (logdir / 'compile.log').open('wb') as compiler_log:
                subprocess.run(['cc', '-O2', '-o', generator, ROOT / 'tests/stress/generate_coordinate_png.c', '-lpng'],
                               stdout=compiler_log, stderr=subprocess.STDOUT, check=True)
                subprocess.run(['cc', '-O2', '-o', verifier, ROOT / 'tests/stress/verify_rotated_pattern_ppm.c'],
                               stdout=compiler_log, stderr=subprocess.STDOUT, check=True)
                subprocess.run(['cc', '-O2', '-o', decoder_exe, ROOT / 'tests/stress/png_to_ppm_rows.c', '-lpng'],
                               stdout=compiler_log, stderr=subprocess.STDOUT, check=True)
            base, source, output = work / 'base.png', work / 'input.png', work / 'output.png'
            if args.base_png:
                base = args.base_png.resolve(strict=True)
                journal.stage('use_existing_input', base_png=str(base))
            else:
                journal.stage('generate')
                progress = logdir / 'generate.stderr.log'
                with progress.open('wb') as stderr:
                    command = [generator, base, str(args.width), str(args.height)]
                    if args.adam7:
                        command.append('--adam7')
                    process = subprocess.Popen(command, stderr=stderr)
                    if wait_monitored(process, progress, journal):
                        raise RuntimeError(f'input generation failed; see {progress}')
            journal.stage('add_orientation')
            add_orientation(base, source, args.width, args.height, journal, args.adam7)
            if not args.base_png:
                base.unlink()
            request = work / 'request.json'
            request.write_text(json.dumps({'version': 1, 'output': {'filePath': str(output), 'format': 'png', 'compressionLevel': 1},
                'workDir': str(work), 'drawCommands': [{'type': 'image', 'filePath': str(source), 'left': 0, 'top': 0,
                    'right': args.height, 'bottom': args.width}]}))
            def limit():
                if args.memory_limit_mib:
                    size = args.memory_limit_mib * 1024 * 1024
                    resource.setrlimit(resource.RLIMIT_AS, (size, size))
            journal.stage('render')
            render_start = time.monotonic()
            progress = logdir / 'render.stdout.log'
            with progress.open('wb') as stdout, (logdir / 'render.stderr.log').open('wb') as stderr:
                process = subprocess.Popen([args.renderer, 'render', request], stdout=stdout, stderr=stderr, preexec_fn=limit)
                if wait_monitored(process, progress, journal):
                    raise RuntimeError(f'renderer exit {process.returncode}; see {logdir / "render.stderr.log"}')
            render_seconds = time.monotonic() - render_start
            journal.stage('verify')
            progress = logdir / 'verify.stderr.log'
            with progress.open('wb') as stderr, (logdir / 'verify.stdout.log').open('wb') as stdout, (logdir / 'decoder.stderr.log').open('wb') as decoder_error:
                decoder = subprocess.Popen([decoder_exe, output], stdout=subprocess.PIPE, stderr=decoder_error)
                assert decoder.stdout is not None
                try:
                    verifier_process = subprocess.Popen([verifier, str(args.width), str(args.height), '--wide-coordinates'],
                                                        stdin=decoder.stdout, stdout=stdout, stderr=stderr)
                except BaseException:
                    decoder.terminate()
                    decoder.wait()
                    raise
                decoder.stdout.close()
                verification_status = wait_monitored(verifier_process, progress, journal, auxiliary=decoder)
                decode_status = decoder.wait()
            if decode_status or verification_status:
                raise RuntimeError(f'verification failed; see {progress} and {logdir / "decoder.stderr.log"}')
            verification = (logdir / 'verify.stdout.log').read_text().strip()
            journal.stage('write_report')
            report = {'kernel': os.uname().release, 'machine': os.uname().machine, 'renderer': str(args.renderer),
                'used_existing_base': bool(args.base_png), 'input_width': args.width, 'input_height': args.height,
                'input_interlace': journal.metadata['input_interlace'], 'orientation': 6,
                'rgba_bytes': args.width * args.height * 4, 'memory_limit_mib': args.memory_limit_mib,
                'render_seconds': render_seconds, 'total_seconds': time.monotonic() - journal.start,
                'sampled_peak_rss_bytes': journal.render_peaks['rss_bytes'],
                'observed_rss_highwater_bytes': journal.render_peaks['rss_highwater_bytes'],
                'sampled_peak_temporary_logical_bytes': journal.render_peaks['temporary_logical_bytes'],
                'sampled_peak_temporary_allocated_bytes': journal.render_peaks['temporary_allocated_bytes'],
                'sampled_read_bytes': journal.render_peaks['read_bytes'], 'sampled_write_bytes': journal.render_peaks['write_bytes'],
                'sampled_rchar_bytes': journal.render_peaks['rchar_bytes'], 'sampled_wchar_bytes': journal.render_peaks['wchar_bytes'],
                'sample_interval_seconds': SAMPLE_SECONDS, 'peak_sample_interval_seconds': 1.0, 'input_png_bytes': source.stat().st_size,
                'output_png_bytes': output.stat().st_size, 'verification': verification, 'log_directory': str(logdir)}
            report_temp = args.report.with_name(args.report.name + '.tmp')
            with report_temp.open('w') as report_file:
                json.dump(report, report_file, indent=2)
                report_file.write('\n')
                report_file.flush()
                os.fsync(report_file.fileno())
            os.replace(report_temp, args.report)
        journal.work = None
        journal.stage('complete')
        journal.write('completed', extra={'outcome': 'success'}, force=True)
        print(json.dumps(report, ensure_ascii=False))
    except BaseException as error:
        journal.write('interrupted' if isinstance(error, KeyboardInterrupt) else 'failed',
                      extra={'outcome': 'interrupted' if isinstance(error, KeyboardInterrupt) else 'failed',
                             'error': str(error)}, force=True)
        raise
    finally:
        journal.close()


if __name__ == '__main__':
    main()
