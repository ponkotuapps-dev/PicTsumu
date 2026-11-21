#!/usr/bin/env python3
"""Exercise the progressive JPEG stress runner with a small image."""
import json
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class ProgressiveJpegRunTest(unittest.TestCase):
    def test_noise_checker_rejects_changed_pixel(self):
        # Source coordinate (0, 0), computed independently from the generator.
        value = 0x31415926
        value ^= value >> 16
        value = (value * 0x7feb352d) & 0xffffffff
        value ^= value >> 15
        gray = value >> 24
        with tempfile.TemporaryDirectory(prefix='pictsumu-noise-checker-') as temp:
            verifier = Path(temp) / 'verify'
            subprocess.run(['cc', '-O2', '-o', str(verifier),
                            str(ROOT / 'tests/stress/verify_rotated_pattern_ppm.c')], check=True)
            prefix = b'P6\n1 1\n255\n'
            for delta, accepted in [(0, True), (3, True), (4, False)]:
                sample = bytes([gray + delta, gray, gray])
                result = subprocess.run([str(verifier), '1', '1', '--noise'], input=prefix + sample,
                                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                self.assertEqual(result.returncode == 0, accepted)

    def test_small_progressive_jpeg_rotates_and_verifies(self):
        renderer = ROOT / 'renderer/target/release/pictsumu-renderer-cli'
        if not renderer.exists():
            self.skipTest('release renderer is not built')
        with tempfile.TemporaryDirectory(prefix='pictsumu-jpeg-journal-test-') as temp:
            report = Path(temp) / 'result.json'
            subprocess.run(['python3', str(ROOT / 'tests/stress/progressive_jpeg_render.py'),
                            '--renderer', str(renderer), '--width', '128', '--height', '96',
                            '--memory-limit-mib', '128', '--parent', temp, '--report', str(report)],
                           check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            result = json.loads(report.read_text())
            self.assertEqual(result['input_format'], 'progressive JPEG')
            self.assertEqual(result['verification'], 'verified 96x128 clockwise pixels')
            logs = Path(str(report) + '.logs')
            events = [json.loads(line) for line in (logs / 'events.jsonl').read_text().splitlines()]
            self.assertEqual(events[-1]['outcome'], 'success')
            self.assertTrue({'generate', 'add_orientation', 'render', 'verify', 'complete'} <=
                            {event['phase'] for event in events})

    def test_noise_progressive_jpeg_rotates_with_explicit_tolerance(self):
        renderer = ROOT / 'renderer/target/release/pictsumu-renderer-cli'
        if not renderer.exists():
            self.skipTest('release renderer is not built')
        with tempfile.TemporaryDirectory(prefix='pictsumu-jpeg-noise-test-') as temp:
            report = Path(temp) / 'result.json'
            subprocess.run(['python3', str(ROOT / 'tests/stress/progressive_jpeg_render.py'),
                            '--renderer', str(renderer), '--width', '129', '--height', '97', '--noise', '--profile-metadata',
                            '--memory-limit-mib', '128', '--parent', temp, '--report', str(report)],
                           check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            result = json.loads(report.read_text())
            self.assertEqual(result['pattern'], 'noise')
            self.assertEqual(result['pixel_tolerance'], 3)
            self.assertLessEqual(result['max_component_error'], 3)
            self.assertGreaterEqual(result['metadata_scan_profile']['rchar_bytes'], result['input_jpeg_bytes'])
            self.assertFalse(result['metadata_scan_profile']['gain_map'])
            self.assertEqual(result['verification'], 'verified 97x129 clockwise pixels')

    def test_metadata_only_is_not_reported_as_render_verification(self):
        renderer = ROOT / 'renderer/target/release/pictsumu-renderer-cli'
        if not renderer.exists():
            self.skipTest('release renderer is not built')
        with tempfile.TemporaryDirectory(prefix='pictsumu-jpeg-scan-test-') as temp:
            report = Path(temp) / 'result.json'
            subprocess.run(['python3', str(ROOT / 'tests/stress/progressive_jpeg_render.py'),
                            '--renderer', str(renderer), '--width', '129', '--height', '97', '--noise',
                            '--profile-metadata', '--metadata-only', '--memory-limit-mib', '128',
                            '--parent', temp, '--report', str(report)], check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            result = json.loads(report.read_text())
            self.assertEqual(result['scope'], 'metadata_scan_only')
            self.assertEqual(result['verification'], 'not performed')
            self.assertGreater(result['metadata_scan_profile']['rchar_bytes'], 0)
            self.assertGreater(result['metadata_scan_profile']['peak_process_rss_bytes'], 0)
            logdir = Path(str(report) + '.logs')
            state = json.loads((logdir / 'status.json').read_text())
            self.assertEqual(state['outcome'], 'metadata_scan_only')
            self.assertIsNone(state['work_directory'])
            self.assertFalse(any(Path(temp).glob('pictsumu-jpeg-qa-*')))


if __name__ == '__main__':
    unittest.main()
