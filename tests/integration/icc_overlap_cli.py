#!/usr/bin/env python3
"""Check complete CLI handling of synthetic ICC mluc overlap cases."""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import tempfile
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--renderer', type=Path, required=True)
    parser.add_argument('--wine', type=Path, help='run a Windows CLI under Wine using its Z: drive')
    args = parser.parse_args()
    renderer = args.renderer.resolve(strict=True)
    wine = args.wine.resolve(strict=True) if args.wine else None
    def target(path):
        return 'Z:' + str(path.resolve()).replace('/', '\\') if wine else str(path)
    generator = ROOT / 'tests/stress/generate_icc_overlap.py'
    source = ROOT / 'tests/fixtures/icc-absent.jpg'
    with Image.open(source) as image:
        expected = list(image.convert('RGB').getdata())
    with tempfile.TemporaryDirectory(prefix='pictsumu-icc-overlap-cli-') as temp:
        work = Path(temp)
        for name, extra, warn in (
            ('short', ['--records', '1', '--text-bytes', '2'], False),
            ('same', ['--same-range'], False),
            ('overlap', [], True),
        ):
            input_file = work / f'{name}.jpg'
            subprocess.run([sys.executable, generator, input_file, *extra], check=True, capture_output=True)
            output = work / f'{name}.webp'
            request = work / f'{name}.json'
            request.write_text(json.dumps({'inFile': target(input_file), 'outFile': target(output),
                                           'maxWidth': 2, 'maxHeight': 2}))
            invocation = [wine, renderer] if wine else [renderer]
            result = subprocess.run([*invocation, 'thumbnail', target(request)], check=True, capture_output=True, text=True)
            warnings = [line for line in result.stdout.splitlines() if line.startswith('WARNING ')]
            assert bool(warnings) == warn, (name, warnings)
            info = json.loads(next(line[7:] for line in result.stdout.splitlines() if line.startswith('RESULT ')))
            assert (info['sourceWidth'], info['sourceHeight'], info['thumbnailWidth'], info['thumbnailHeight']) == (2, 2, 2, 2)
            with Image.open(output) as image:
                assert image.size == (2, 2)
                actual = list(image.convert('RGB').getdata())
            assert all(abs(a - b) <= 2 for got, want in zip(actual, expected) for a, b in zip(got, want)), name
            print(f'{name}: warnings={len(warnings)}, pixels OK', flush=True)


if __name__ == '__main__':
    main()
