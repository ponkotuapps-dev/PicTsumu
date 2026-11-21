#!/usr/bin/env python3
"""Compare CLI ICC warnings and decoded pixels using caller-supplied profiles."""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile

from PIL import Image


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--renderer', type=Path, required=True)
    parser.add_argument('--wine', type=Path, help='run a Windows CLI under Wine using its Z: drive')
    parser.add_argument('--srgb', type=Path, action='append', default=[])
    parser.add_argument('--other', type=Path, action='append', default=[])
    parser.add_argument('--parent', type=Path, default=Path('/tmp'))
    args = parser.parse_args()
    if not args.srgb or not args.other:
        parser.error('provide at least one --srgb and one --other profile')
    renderer = args.renderer.resolve(strict=True)
    wine = args.wine.resolve(strict=True) if args.wine else None
    def target(path):
        return 'Z:' + str(path.resolve()).replace('/', '\\') if wine else str(path)
    with tempfile.TemporaryDirectory(prefix='pictsumu-real-icc-', dir=args.parent) as directory:
        work = Path(directory)
        profiles = [(p, False) for p in args.srgb] + [(p, True) for p in args.other]
        for profile, expect_warning in profiles:
            icc = profile.read_bytes()
            for extension, format_name in [('png', 'PNG'), ('jpg', 'JPEG'), ('webp', 'WEBP')]:
                source = work / f'input.{extension}'
                image = Image.new('RGB', (2, 2))
                image.putdata([(203, 27, 60), (15, 187, 83), (23, 51, 221), (193, 189, 11)])
                options = {'quality': 100, 'subsampling': 0} if format_name == 'JPEG' else {}
                if format_name == 'WEBP':
                    options['lossless'] = True
                image.save(source, format_name, icc_profile=icc, **options)
                with Image.open(source) as decoded:
                    expected = list(decoded.convert('RGB').getdata())
                for command in ('render', 'thumbnail'):
                    output = work / 'output'
                    request = work / 'request.json'
                    spec = ({'version': 1, 'output': {'filePath': target(output), 'format': 'png'},
                             'workDir': target(work), 'drawCommands': [{'type': 'image', 'filePath': target(source),
                             'left': 0, 'top': 0, 'right': 2, 'bottom': 2}]}
                            if command == 'render' else {'inFile': target(source), 'outFile': target(output),
                                                         'maxWidth': 2, 'maxHeight': 2})
                    request.write_text(json.dumps(spec))
                    invocation = [wine, renderer] if wine else [renderer]
                    result = subprocess.run([*invocation, command, target(request)], capture_output=True, text=True, timeout=30)
                    assert result.returncode == 0, (profile, extension, command, result.stderr)
                    warnings = [line for line in result.stdout.splitlines() if line.startswith('WARNING ')]
                    assert bool(warnings) == expect_warning, (profile, extension, command, warnings)
                    with Image.open(output) as decoded:
                        assert decoded.size == (2, 2), (profile, extension, command, decoded.size)
                        actual = list(decoded.convert('RGB').getdata())
                    assert all(abs(a - b) <= 2 for pixel, reference in zip(actual, expected)
                               for a, b in zip(pixel, reference)), (profile, extension, command, actual, expected)
                    output.unlink()
                    print(f'{profile.name} {extension} {command}: warnings={len(warnings)}, pixels OK', flush=True)


if __name__ == '__main__':
    main()
