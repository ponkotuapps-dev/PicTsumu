#!/usr/bin/env python3
"""Check D2B intermediate CLUT dimensions through render and thumbnail."""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile
from PIL import Image

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--renderer', type=Path, required=True)
parser.add_argument('--wine', type=Path)
args = parser.parse_args()
renderer = args.renderer.resolve(strict=True)
wine = args.wine.resolve(strict=True) if args.wine else None
fixtures = Path(__file__).resolve().parents[1] / 'fixtures/d2b-dimensions'
def target(path):
    return 'Z:' + str(path.resolve()).replace('/', '\\') if wine else str(path)
with tempfile.TemporaryDirectory(prefix='pictsumu-d2b-') as temp:
    work = Path(temp)
    for fixture in json.loads((fixtures / 'manifest.json').read_text()):
        source = fixtures / fixture['file']
        for command in ('render', 'thumbnail'):
            print(f"start {source.name} {command}", flush=True)
            output = work / 'output.png'
            request = work / 'request.json'
            spec = ({'version': 1, 'output': {'filePath': target(output), 'format': 'png'}, 'workDir': target(work),
                     'drawCommands': [{'type': 'image', 'filePath': target(source), 'left': 0, 'top': 0, 'right': 2, 'bottom': 2}]}
                    if command == 'render' else {'inFile': target(source), 'outFile': target(output), 'maxWidth': 2, 'maxHeight': 2})
            request.write_text(json.dumps(spec))
            result = subprocess.run(([wine, renderer] if wine else [renderer]) + [command, target(request)], capture_output=True, text=True, timeout=120)
            assert result.returncode == 0, (source, command, result.stderr)
            warnings = [line for line in result.stdout.splitlines() if line.startswith('WARNING ')]
            assert bool(warnings) == fixture['warning'], (source, command, warnings)
            with Image.open(output) as actual:
                assert list(actual.convert('RGB').getdata()) == [tuple(p) for p in fixture['pixels']]
            output.unlink()
            print(f"done {source.name} {command}: warning={bool(warnings)}, pixels OK", flush=True)
