#!/usr/bin/env python3
"""Check CLI render/thumbnail Exif orientation against independent grids."""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
GRIDS = ('abc/def', 'cba/fed', 'fed/cba', 'def/abc',
         'ad/be/cf', 'da/eb/fc', 'fc/eb/da', 'cf/be/ad')
RGB = ((220, 20, 20), (20, 220, 20), (20, 20, 220),
       (220, 220, 20), (220, 20, 220), (20, 220, 220))
JPEG = ((220, 20, 20), (19, 220, 20), (21, 20, 220),
        (219, 220, 20), (221, 20, 220), (20, 220, 220))
LOSSY_WEBP = ((125, 71, 25), (152, 132, 127), (0, 51, 125),
              (240, 186, 140), (118, 98, 94), (116, 168, 241))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--renderer', type=Path, required=True)
    parser.add_argument('--wine', type=Path, help='run a Windows CLI under Wine using its Z: drive')
    args = parser.parse_args()
    renderer = args.renderer.resolve(strict=True)
    wine = args.wine.resolve(strict=True) if args.wine else None
    def target(path):
        return 'Z:' + str(path.resolve()).replace('/', '\\') if wine else str(path)
    with tempfile.TemporaryDirectory(prefix='pictsumu-exif-cli-') as temp:
        work = Path(temp)
        for variant in ('png', 'png-adam7', 'jpg', 'jpg-progressive', 'webp', 'webp-lossy',
                        'png-le', 'png-adam7-le', 'jpg-le', 'jpg-progressive-le', 'webp-le', 'webp-lossy-le'):
            little_endian = variant.endswith('-le')
            kind = variant.removesuffix('-le')
            for orientation, grid in enumerate(GRIDS, 1):
                rows = grid.split('/')
                width, height = len(rows[0]), len(rows)
                extension = 'webp' if kind.startswith('webp') else 'jpg' if kind.startswith('jpg') else 'png'
                suffix = '-le' if little_endian else ''
                source = ROOT / 'tests/fixtures/orientation_cases' / f'{kind}-{orientation}{suffix}.{extension}'
                expected = JPEG if kind.startswith('jpg') else LOSSY_WEBP if kind == 'webp-lossy' else RGB
                for command in ('render', 'thumbnail'):
                    output = work / ('output.png' if command == 'render' else 'output.webp')
                    request = work / 'request.json'
                    if command == 'render':
                        spec = {'version': 1, 'output': {'filePath': target(output), 'format': 'png'}, 'workDir': target(work),
                                'drawCommands': [{'type': 'image', 'filePath': target(source), 'left': 0, 'top': 0,
                                                  'right': width, 'bottom': height}]}
                    else:
                        spec = {'inFile': target(source), 'outFile': target(output), 'maxWidth': 8, 'maxHeight': 8}
                    request.write_text(json.dumps(spec))
                    invocation = [wine, renderer] if wine else [renderer]
                    result = subprocess.run([*invocation, command, target(request)], check=True, capture_output=True, text=True)
                    if command == 'thumbnail':
                        info = json.loads(next(line[7:] for line in result.stdout.splitlines() if line.startswith('RESULT ')))
                        assert (info['sourceWidth'], info['sourceHeight'], info['thumbnailWidth'], info['thumbnailHeight']) == (width, height, width, height)
                    with Image.open(output) as image:
                        assert image.size == (width, height), (kind, orientation, command, image.size)
                        rgba = image.convert('RGBA')
                        for y, row in enumerate(rows):
                            for x, letter in enumerate(row):
                                actual = rgba.getpixel((x, y))
                                want = expected[ord(letter) - ord('a')]
                                assert actual[3] == 255 and all(abs(a - b) <= (3 if kind.startswith('jpg') or kind == 'webp-lossy' else 0)
                                                                for a, b in zip(actual[:3], want)), (kind, orientation, command, x, y, actual, want)
                    output.unlink()
                print(f'{variant} orientation={orientation} render+thumbnail OK', flush=True)


if __name__ == '__main__':
    main()
