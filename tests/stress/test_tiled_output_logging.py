#!/usr/bin/env python3
"""Small checks for tiled-output verification and durable logging."""
import json
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class TiledOutputTest(unittest.TestCase):
    def test_verifier_rejects_a_wrong_tile_pixel(self):
        with tempfile.TemporaryDirectory(prefix='pictsumu-tile-verifier-') as temp:
            verifier = Path(temp) / 'verify'
            subprocess.run(['cc', '-O2', '-o', str(verifier), str(ROOT / 'tests/stress/verify_tiled_ppm.c')], check=True)
            image = b'P6\n2 2\n255\n' + bytes([0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0])
            for data, expected in [(image, True), (image[:-1] + b'\xff', False)]:
                result = subprocess.run([str(verifier), '2', '1', '1'], input=data,
                                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                self.assertEqual(result.returncode == 0, expected)

    def test_small_grid_and_progress_log(self):
        renderer = ROOT / 'renderer/target/release/pictsumu-renderer-cli'
        if not renderer.exists():
            self.skipTest('release renderer is not built')
        with tempfile.TemporaryDirectory(prefix='pictsumu-tiled-test-') as temp:
            report = Path(temp) / 'result.json'
            subprocess.run(['python3', str(ROOT / 'tests/stress/tiled_output_render.py'), '--renderer', str(renderer),
                            '--tile-size', '17', '--columns', '3', '--rows', '2', '--memory-limit-mib', '128',
                            '--parent', temp, '--report', str(report)], check=True,
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            result = json.loads(report.read_text())
            self.assertEqual(result['verification'], 'verified 51x34 tiled pixels')
            self.assertEqual(result['rgba_bytes'], 51 * 34 * 4)
            logs = Path(str(report) + '.logs')
            events = [json.loads(line) for line in (logs / 'events.jsonl').read_text().splitlines()]
            self.assertTrue({'generate', 'prepare_request', 'render', 'verify', 'complete'} <=
                            {event['phase'] for event in events})
            self.assertEqual(events[-1]['outcome'], 'success')


if __name__ == '__main__':
    unittest.main()
