#!/usr/bin/env python3
"""Small test of the WebP round-trip stress harness."""
import json
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]


class WebpRoundtripTest(unittest.TestCase):
    def test_lossless_roundtrip_and_log(self):
        renderer = ROOT / 'renderer/target/release/pictsumu-renderer-cli'
        if not renderer.exists():
            self.skipTest('release renderer is not built')
        with tempfile.TemporaryDirectory(prefix='pictsumu-webp-roundtrip-test-') as temp:
            report = Path(temp) / 'result.json'
            subprocess.run(['python3', str(ROOT / 'tests/stress/webp_roundtrip.py'), '--renderer', str(renderer),
                            '--size', '64', '--memory-limit-mib', '128', '--parent', temp, '--report', str(report)],
                           check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            result = json.loads(report.read_text())
            self.assertEqual(result['verification'], 'verified 64x64 tiled pixels')
            events = [json.loads(line) for line in Path(str(report) + '.logs/events.jsonl').read_text().splitlines()]
            self.assertTrue({'generate', 'prepare_webp', 'render', 'verify', 'complete'} <=
                            {event['phase'] for event in events})
            self.assertEqual(events[-1]['outcome'], 'success')

    def test_lossless_noise_roundtrip(self):
        renderer = ROOT / 'renderer/target/release/pictsumu-renderer-cli'
        if not renderer.exists():
            self.skipTest('release renderer is not built')
        with tempfile.TemporaryDirectory(prefix='pictsumu-webp-noise-test-') as temp:
            report = Path(temp) / 'result.json'
            subprocess.run(['python3', str(ROOT / 'tests/stress/webp_roundtrip.py'), '--renderer', str(renderer),
                            '--size', '64', '--noise', '--memory-limit-mib', '128', '--parent', temp, '--report', str(report)],
                           check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            result = json.loads(report.read_text())
            self.assertEqual(result['pattern'], 'noise')
            self.assertEqual(result['verification'], 'verified 64x64 tiled pixels')


if __name__ == '__main__':
    unittest.main()
