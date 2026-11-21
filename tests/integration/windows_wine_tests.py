#!/usr/bin/env python3
"""Run cross-compiled integration test executables under Wine."""
import argparse
import json
from pathlib import Path
import subprocess
import sys


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--artifacts', type=Path, required=True, help='Cargo JSON output from --tests --no-run')
    parser.add_argument('--wine', type=Path, required=True)
    parser.add_argument('--exclude', action='append', default=[], help='exclude a named test executable')
    args = parser.parse_args()
    artifacts = [json.loads(line) for line in args.artifacts.read_text().splitlines()]
    tests = [(item['target']['name'], item['executable']) for item in artifacts
             if item.get('reason') == 'compiler-artifact' and item.get('profile', {}).get('test')
             and item.get('target', {}).get('kind') == ['test'] and item.get('executable')
             and item['target']['name'] not in args.exclude]
    if not tests:
        parser.error('no integration test executables in artifact list after exclusions')
    failures = 0
    for name, executable in sorted(tests):
        print(f'START {name}', flush=True)
        try:
            result = subprocess.run([args.wine, executable, '--test-threads=1'],
                                    capture_output=True, text=True, timeout=60)
        except subprocess.TimeoutExpired as error:
            print(f'TIMEOUT {name}: {error}', flush=True)
            raise SystemExit(1) from error
        print(result.stdout, end='', flush=True)
        if result.stderr:
            print(result.stderr, end='', file=sys.stderr, flush=True)
        print(f'END {name} status={result.returncode}', flush=True)
        failures += result.returncode != 0
    print(f'FINISH suites={len(tests)} failed={failures}', flush=True)
    if failures:
        raise SystemExit(1)


if __name__ == '__main__':
    main()
