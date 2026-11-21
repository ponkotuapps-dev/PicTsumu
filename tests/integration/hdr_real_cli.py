#!/usr/bin/env python3
"""Check warning and unconverted base pixels for a supplied small HDR JPEG or PNG."""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile

from PIL import Image, ImageChops


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--renderer', type=Path, required=True)
    parser.add_argument('--input', type=Path, required=True)
    parser.add_argument('--hdr-warning', choices=('present', 'absent'), required=True)
    parser.add_argument('--wine', type=Path)
    parser.add_argument('--parent', type=Path, default=Path('/tmp'))
    args = parser.parse_args()
    renderer = args.renderer.resolve(strict=True)
    source = args.input.resolve(strict=True)
    wine = args.wine.resolve(strict=True) if args.wine else None
    def target(path):
        return 'Z:' + str(path.resolve()).replace('/', '\\') if wine else str(path)
    # These are deliberately small real inputs; huge images need streaming verification.
    with Image.open(source) as image:
        if image.format not in ('JPEG', 'MPO', 'PNG') or image.width * image.height > 4_000_000 or image.getexif().get(274, 1) != 1:
            raise ValueError('expected a small, correctly oriented JPEG or PNG')
        expected = image.convert('RGB')
    with tempfile.TemporaryDirectory(prefix='pictsumu-real-hdr-', dir=args.parent) as directory:
        work = Path(directory)
        for command in ('render', 'thumbnail'):
            output = work / 'output'
            request = work / 'request.json'
            spec = ({'version': 1, 'output': {'filePath': target(output), 'format': 'png'},
                     'workDir': target(work), 'drawCommands': [{'type': 'image', 'filePath': target(source),
                     'left': 0, 'top': 0, 'right': expected.width, 'bottom': expected.height}]}
                    if command == 'render' else {'inFile': target(source), 'outFile': target(output),
                                                 'maxWidth': 32, 'maxHeight': 32})
            request.write_text(json.dumps(spec))
            invocation = [wine, renderer] if wine else [renderer]
            result = subprocess.run([*invocation, command, target(request)], capture_output=True, text=True, timeout=60)
            assert result.returncode == 0, (command, result.stderr)
            hdr = any(line.startswith('WARNING ') and ('HDR gain map' in line or 'HDR-related metadata' in line) for line in result.stdout.splitlines())
            assert hdr == (args.hdr_warning == 'present'), result.stdout
            with Image.open(output) as image:
                if command == 'render':
                    assert image.size == expected.size
                    difference = ImageChops.difference(expected, image.convert('RGB'))
                    assert max(high for _, high in difference.getextrema()) <= 2, 'base pixels differ'
                else:
                    assert 1 <= image.width <= 32 and 1 <= image.height <= 32
            output.unlink()
            print(f'{source.name} {command}: HDR warning={hdr}, output OK', flush=True)


if __name__ == '__main__':
    main()
