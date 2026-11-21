#!/usr/bin/env python3
"""Small end-to-end checks of the stress test's durable progress journal."""
import json
import argparse
import os
from pathlib import Path
import shutil
import signal
import subprocess
import tempfile
import time
import unittest
from unittest import mock

from rotated_png_render import Journal, temporary_bytes, wait_monitored

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / 'tests/stress/rotated_png_render.py'


class UnlinkedWorkFileTest(unittest.TestCase):
    def test_guard_records_pressure_and_stops_both_children(self):
        with tempfile.TemporaryDirectory(prefix='pictsumu-journal-guard-') as temp:
            root = Path(temp)
            args = argparse.Namespace(width=1, height=1, memory_limit_mib=0, renderer='test', base_png=None,
                                      parent=root, report=root / 'report.json', min_available_mib=0,
                                      max_io_full_avg10=5.0)
            journal = Journal(root, args)
            progress = root / 'progress.log'
            progress.write_text('')
            child = subprocess.Popen(['sleep', '30'])
            auxiliary = subprocess.Popen(['sleep', '30'])
            sample = {'MemAvailable_bytes': 4 * 1024**3, 'io_pressure': 'some avg10=0.00\nfull avg10=5.00'}
            try:
                with mock.patch('rotated_png_render.system_sample', return_value=sample):
                    with self.assertRaisesRegex(RuntimeError, 'I/O full pressure'):
                        wait_monitored(child, progress, journal, auxiliary=auxiliary)
                self.assertIsNotNone(child.poll())
                self.assertIsNotNone(auxiliary.poll())
                state = json.loads((root / 'status.json').read_text())
                self.assertEqual(state['event'], 'guard_triggered')
                self.assertIn('5.0', state['guard_reason'])
            finally:
                for process in (child, auxiliary):
                    if process.poll() is None:
                        process.kill()
                        process.wait()
                journal.close()

    def test_guard_stops_when_available_memory_is_low(self):
        with tempfile.TemporaryDirectory(prefix='pictsumu-journal-memory-') as temp:
            root = Path(temp)
            args = argparse.Namespace(width=1, height=1, memory_limit_mib=0, renderer='test', base_png=None,
                                      parent=root, report=root / 'report.json', min_available_mib=1024,
                                      max_io_full_avg10=0)
            journal = Journal(root, args)
            try:
                with mock.patch('rotated_png_render.system_sample', return_value={'MemAvailable_bytes': 1023 * 1024**2}):
                    with self.assertRaisesRegex(RuntimeError, 'available memory'):
                        journal.check_guard()
                state = json.loads((root / 'status.json').read_text())
                self.assertEqual(state['event'], 'guard_triggered')
            finally:
                journal.close()

    def test_auxiliary_process_memory_is_recorded(self):
        with tempfile.TemporaryDirectory(prefix='pictsumu-journal-aux-') as temp:
            root = Path(temp)
            args = argparse.Namespace(width=1, height=1, memory_limit_mib=0, renderer='test', base_png=None,
                                      parent=root, report=root / 'report.json')
            journal = Journal(root, args)
            child = subprocess.Popen(['sleep', '10'])
            try:
                journal.write('sample', process=argparse.Namespace(pid=os.getpid()),
                              extra={'auxiliary_pid': child.pid}, force=True)
                saved = json.loads((root / 'status.json').read_text())
                self.assertIsNotNone(saved['auxiliary_process'])
                self.assertGreater(saved['sampled_peaks']['auxiliary_rss_highwater_bytes'], 0)
                self.assertGreaterEqual(saved['sampled_peaks']['combined_rss_bytes'],
                                        saved['child_process']['rss_bytes'])
            finally:
                child.terminate()
                child.wait()
                journal.close()

    def test_open_unlinked_codec_file_is_counted_once(self):
        with tempfile.TemporaryDirectory(prefix='pictsumu-journal-fd-') as temp:
            work = Path(temp)
            file = work / 'pictsumu-coefficients'
            with file.open('w+b') as stream:
                stream.write(b'x' * 8192)
                stream.flush()
                os.fsync(stream.fileno())
                stat = os.fstat(stream.fileno())
                os.unlink(file)
                duplicate = os.dup(stream.fileno())
                try:
                    self.assertEqual(temporary_bytes(work, os.getpid()), (stat.st_size, stat.st_blocks * 512))
                    self.assertEqual(temporary_bytes(work), (0, 0))
                finally:
                    os.close(duplicate)

    def test_peak_is_sampled_between_durable_log_updates(self):
        with tempfile.TemporaryDirectory(prefix='pictsumu-journal-peak-') as temp:
            root = Path(temp)
            args = argparse.Namespace(width=1, height=1, memory_limit_mib=0, renderer='test', base_png=None,
                                      parent=root, report=root / 'report.json')
            journal = Journal(root, args)
            try:
                before = json.loads((root / 'status.json').read_text())
                journal.phase = 'render'
                journal.write('sample', process=argparse.Namespace(pid=os.getpid()))
                after = json.loads((root / 'status.json').read_text())
                self.assertEqual(after, before)
                self.assertGreater(journal.render_peaks['rss_bytes'], 0)
                self.assertGreaterEqual(journal.render_peaks['rss_highwater_bytes'], journal.render_peaks['rss_bytes'])
                self.assertEqual(journal.render_peaks['combined_rss_bytes'], journal.render_peaks['rss_bytes'])
                journal.write('process_exited', force=True)
                saved = json.loads((root / 'status.json').read_text())
                self.assertGreater(saved['sampled_peaks']['rss_bytes'], 0)
            finally:
                journal.close()


class JournalTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix='pictsumu-journal-test-')
        self.directory = Path(self.temp.name)
        self.report = self.directory / 'report.json'
        self.logs = self.directory / 'report.json.logs'
        self.renderer = self.directory / 'renderer'
        self.renderer.write_text('#!/usr/bin/env python3\nimport time\nprint("PROGRESS 7 100", flush=True)\ntime.sleep(60)\n')
        self.renderer.chmod(0o755)
        self.process = subprocess.Popen(['python3', str(SCRIPT), '--renderer', str(self.renderer),
                                         '--width', '16', '--height', '16', '--parent', str(self.directory),
                                         '--report', str(self.report)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        self.child_pid = None
        self.work = None

    def wait_for_progress(self):
        deadline = time.monotonic() + 30
        while time.monotonic() < deadline:
            if self.process.poll() is not None:
                self.fail(f'stress test exited early: {self.process.returncode}')
            try:
                state = json.loads((self.logs / 'status.json').read_text())
                if state['phase'] == 'render' and state['progress'] == {'unit': 'rows', 'completed': 7, 'total': 100}:
                    self.child_pid = state['child_pid']
                    self.work = Path(state['work_directory'])
                    return state
            except (OSError, ValueError):
                pass
            time.sleep(.1)
        self.fail('render progress was not persisted')

    def tearDown(self):
        if self.process.poll() is None:
            self.process.kill()
            self.process.wait()
        if self.child_pid is not None:
            try:
                os.kill(self.child_pid, signal.SIGTERM)
            except ProcessLookupError:
                pass
        if self.work and self.work.exists():
            shutil.rmtree(self.work)
        self.temp.cleanup()

    def test_progress_survives_ungraceful_exit(self):
        state = self.wait_for_progress()
        self.process.kill()
        self.process.wait(timeout=10)
        recovered = json.loads((self.logs / 'status.json').read_text())
        self.assertEqual(recovered['progress'], state['progress'])
        self.assertEqual(recovered['phase'], 'render')
        self.assertGreater(recovered['system']['MemAvailable_bytes'], 0)
        self.assertIn('rchar_bytes', recovered['sampled_peaks'])
        self.assertIn('wchar_bytes', recovered['sampled_peaks'])
        self.assertIn('io_pressure', recovered['system'])
        self.assertFalse(self.report.exists())
        self.assertIn('PROGRESS 7 100', (self.logs / 'render.stdout.log').read_text())
        self.assertTrue((self.logs / 'events.jsonl').read_text().splitlines())

    def test_sigterm_records_interruption_and_cleans_up(self):
        self.wait_for_progress()
        self.process.terminate()
        self.process.wait(timeout=15)
        state = json.loads((self.logs / 'status.json').read_text())
        self.assertEqual(state['outcome'], 'interrupted')
        self.assertEqual(state['phase'], 'render')
        self.assertFalse(self.work.exists())
        self.assertFalse(self.report.exists())
        self.child_pid = None  # The parent waited for its child.


class CompletedRunTest(unittest.TestCase):
    def test_small_image_records_every_phase(self):
        renderer = ROOT / 'renderer/target/release/pictsumu-renderer-cli'
        if not renderer.exists():
            self.skipTest('release renderer is not built')
        with tempfile.TemporaryDirectory(prefix='pictsumu-journal-success-') as temp:
            report = Path(temp) / 'result.json'
            subprocess.run(['python3', str(SCRIPT), '--renderer', str(renderer), '--width', '16', '--height', '19',
                            '--parent', temp, '--report', str(report)], check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            logdir = Path(str(report) + '.logs')
            events = [json.loads(line) for line in (logdir / 'events.jsonl').read_text().splitlines()]
            phases = {event['phase'] for event in events}
            self.assertTrue({'generate', 'add_orientation', 'render', 'verify', 'complete'} <= phases)
            self.assertEqual(events[-1]['outcome'], 'success')
            self.assertEqual(json.loads(report.read_text())['verification'], 'verified 19x16 clockwise pixels')
            self.assertIn('sampled_rchar_bytes', json.loads(report.read_text()))
            for phase, rows in [('generate', 19), ('render', 16), ('verify', 16)]:
                self.assertTrue(any(e['phase'] == phase and e['event'] == 'process_exited'
                                    and e['progress']['completed'] == rows for e in events))

    def test_small_adam7_image_records_passes_and_verifies(self):
        renderer = ROOT / 'renderer/target/release/pictsumu-renderer-cli'
        if not renderer.exists():
            self.skipTest('release renderer is not built')
        with tempfile.TemporaryDirectory(prefix='pictsumu-adam7-journal-test-') as temp:
            report = Path(temp) / 'result.json'
            subprocess.run(['python3', str(SCRIPT), '--renderer', str(renderer), '--width', '17', '--height', '19',
                            '--adam7', '--parent', temp, '--report', str(report)], check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            result = json.loads(report.read_text())
            self.assertEqual(result['input_interlace'], 'Adam7')
            self.assertEqual(result['verification'], 'verified 19x17 clockwise pixels')
            events = [json.loads(line) for line in Path(str(report) + '.logs/events.jsonl').read_text().splitlines()]
            self.assertTrue(any(event['phase'] == 'generate' and event['event'] == 'process_exited'
                                and event['progress'] == {'unit': 'rows', 'completed': 133, 'total': 133}
                                for event in events))


if __name__ == '__main__':
    unittest.main()
