#!/usr/bin/env python3
"""Verify small PNG gain-map hints and unconverted pixels through the CLI."""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile
import struct
import zlib
from PIL import Image

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--renderer', type=Path, required=True)
parser.add_argument('--wine', type=Path)
args = parser.parse_args()
renderer = args.renderer.resolve(strict=True)
wine = args.wine.resolve(strict=True) if args.wine else None
root = Path(__file__).resolve().parents[1] / 'fixtures/real-icc'
fixtures = [item for item in json.loads((root / 'manifest.json').read_text()) if item['file'].startswith('gainmap-')]
def target(path):
    return 'Z:' + str(path.resolve()).replace('/', '\\') if wine else str(path)
with tempfile.TemporaryDirectory(prefix='pictsumu-png-gainmap-') as temp:
    work = Path(temp)
    for fixture in fixtures:
        source = root / fixture['file']
        for command in ('render', 'thumbnail'):
            output = work / 'output.png'
            request = work / 'request.json'
            spec = ({'version': 1, 'output': {'filePath': target(output), 'format': 'png'}, 'workDir': target(work),
                     'drawCommands': [{'type':'image', 'filePath': target(source), 'left':0, 'top':0, 'right':2, 'bottom':2}]}
                    if command == 'render' else {'inFile':target(source), 'outFile':target(output), 'maxWidth':2, 'maxHeight':2})
            request.write_text(json.dumps(spec))
            result = subprocess.run(([wine, renderer] if wine else [renderer]) + [command, target(request)], capture_output=True, text=True, timeout=30)
            assert result.returncode == 0, (fixture['file'], command, result.stderr)
            warnings = [line.removeprefix('WARNING ') for line in result.stdout.splitlines() if line.startswith('WARNING ')]
            expected = [fixture['warningText']] if fixture['warning'] else []
            assert warnings == expected, (fixture['file'], command, warnings)
            with Image.open(output) as actual:
                assert actual.size == (2, 2)
                assert list(actual.convert('RGB').getdata()) == [tuple(pixel) for pixel in fixture['pixels']]
            output.unlink()
            print(f"{fixture['file']} {command}: warning={bool(warnings)}, pixels OK", flush=True)
    # Generate tiny XMP cases with independent PNG chunk framing and CRC.
    base = work / 'base.png'
    Image.new('RGB', (2, 2), (23, 45, 67)).save(base)
    original = base.read_bytes()
    for compressed in (False, True):
        for after in (False, True):
            for gain in (False, True):
                text = b'http://ns.adobe.com/hdr-gain-map/1.0/' if gain else b'ordinary metadata'
                data = b'XML:com.adobe.xmp\0' + bytes([compressed, 0, 0, 0]) + (zlib.compress(text) if compressed else text)
                chunk = struct.pack('>I', len(data)) + b'iTXt' + data + struct.pack('>I', zlib.crc32(b'iTXt' + data))
                at = original.index(b'IEND' if after else b'IDAT') - 4
                source = work / 'xmp.png'
                source.write_bytes(original[:at] + chunk + original[at:])
                output = work / 'xmp-output.png'
                request = work / 'xmp-request.json'
                for command in ('render', 'thumbnail'):
                    spec = ({'version': 1, 'output': {'filePath': target(output), 'format': 'png'}, 'workDir': target(work),
                             'drawCommands': [{'type': 'image', 'filePath': target(source), 'left': 0, 'top': 0, 'right': 2, 'bottom': 2}]}
                            if command == 'render' else {'inFile': target(source), 'outFile': target(output), 'maxWidth': 2, 'maxHeight': 2})
                    request.write_text(json.dumps(spec))
                    result = subprocess.run(([wine, renderer] if wine else [renderer]) + [command, target(request)], capture_output=True, text=True, timeout=30)
                    assert result.returncode == 0, result.stderr
                    warnings = [line for line in result.stdout.splitlines() if line.startswith('WARNING ')]
                    assert bool(warnings) == gain, (compressed, after, gain, warnings)
                    with Image.open(output) as actual:
                        assert list(actual.convert('RGB').getdata()) == [(23, 45, 67)] * 4
                    output.unlink()
                    print(f'XMP {command} compressed={compressed} after_IDAT={after} gain={gain}: OK', flush=True)
    # Invalid and oversized XMP must be reported as unknown, not silently accepted.
    prefix = b'XML:com.adobe.xmp\0'
    for case in ('bad-crc', 'bad-zlib', 'expanded-too-large'):
        text = zlib.compress(b'x' * (4 * 1024 * 1024 + 1)) if case == 'expanded-too-large' else b'invalid'
        payload = prefix + bytes([1 if case != 'bad-crc' else 0, 0, 0, 0]) + text
        checksum = zlib.crc32(b'iTXt' + payload) ^ (case == 'bad-crc')
        chunk = struct.pack('>I', len(payload)) + b'iTXt' + payload + struct.pack('>I', checksum)
        at = original.index(b'IDAT') - 4
        source = work / 'unverified-xmp.png'
        source.write_bytes(original[:at] + chunk + original[at:])
        for command in ('render', 'thumbnail'):
            output = work / 'unverified-output.png'
            request = work / 'unverified-request.json'
            spec = ({'version': 1, 'output': {'filePath': target(output), 'format': 'png'}, 'workDir': target(work),
                     'drawCommands': [{'type': 'image', 'filePath': target(source), 'left': 0, 'top': 0, 'right': 2, 'bottom': 2}]}
                    if command == 'render' else {'inFile': target(source), 'outFile': target(output), 'maxWidth': 2, 'maxHeight': 2})
            request.write_text(json.dumps(spec))
            result = subprocess.run(([wine, renderer] if wine else [renderer]) + [command, target(request)], capture_output=True, text=True, timeout=30)
            assert result.returncode == 0, (case, command, result.stderr)
            assert 'WARNING PNG XMP cannot be fully inspected; HDR may not be reproduced' in result.stdout, (case, command, result.stdout)
            with Image.open(output) as actual:
                assert list(actual.convert('RGB').getdata()) == [(23, 45, 67)] * 4
            output.unlink()
            print(f'XMP {command} {case}: unverified warning and pixels OK', flush=True)
    # Separate ICC, gain-map and unverified-XMP warnings must all survive.
    original_icc = (Path(__file__).resolve().parents[1] / 'fixtures/icc-nonsrgb.png').read_bytes()
    at = original_icc.index(b'IDAT') - 4
    gain = b'gmAP'
    gain_chunk = struct.pack('>I', 0) + gain + struct.pack('>I', zlib.crc32(gain))
    xmp = b'iTXt' + b'XML:com.adobe.xmp\0\x01\0\0\0invalid'
    xmp_chunk = struct.pack('>I', len(xmp) - 4) + xmp + struct.pack('>I', zlib.crc32(xmp))
    source = work / 'combined-warnings.png'
    source.write_bytes(original_icc[:at] + gain_chunk + xmp_chunk + original_icc[at:])
    for command in ('render', 'thumbnail'):
        output = work / 'combined-output.png'
        request = work / 'combined-request.json'
        spec = ({'version': 1, 'output': {'filePath': target(output), 'format': 'png'}, 'workDir': target(work),
                 'drawCommands': [{'type': 'image', 'filePath': target(source), 'left': 0, 'top': 0, 'right': 2, 'bottom': 2}]}
                if command == 'render' else {'inFile': target(source), 'outFile': target(output), 'maxWidth': 2, 'maxHeight': 2})
        request.write_text(json.dumps(spec))
        result = subprocess.run(([wine, renderer] if wine else [renderer]) + [command, target(request)], capture_output=True, text=True, timeout=30)
        assert result.returncode == 0, (command, result.stderr)
        warnings = [line for line in result.stdout.splitlines() if line.startswith('WARNING ')]
        assert warnings == [
            'WARNING PNG has an unsupported color profile; RGB values are unchanged',
            'WARNING PNG has HDR-related metadata; HDR is not reproduced and RGB values are unchanged',
            'WARNING PNG XMP cannot be fully inspected; HDR may not be reproduced',
        ], (command, warnings)
        with Image.open(output) as actual:
            assert list(actual.convert('RGB').getdata()) == [(245, 0, 0), (0, 245, 0), (0, 0, 245), (180, 180, 180)]
        output.unlink()
        print(f'combined ICC/HDR/XMP {command}: three warnings and pixels OK', flush=True)
    for kind, color_data in ((b'gAMA', struct.pack('>I', 100000)), (b'cICP', bytes([9, 1, 0, 1]))):
        color_chunk = struct.pack('>I', len(color_data)) + kind + color_data + struct.pack('>I', zlib.crc32(kind + color_data))
        at = original.index(b'IDAT') - 4
        source = work / 'combined-color-hdr.png'
        source.write_bytes(original[:at] + color_chunk + gain_chunk + original[at:])
        for command in ('render', 'thumbnail'):
            output = work / 'color-hdr-output.png'
            request = work / 'color-hdr-request.json'
            spec = ({'version': 1, 'output': {'filePath': target(output), 'format': 'png'}, 'workDir': target(work),
                     'drawCommands': [{'type': 'image', 'filePath': target(source), 'left': 0, 'top': 0, 'right': 2, 'bottom': 2}]}
                    if command == 'render' else {'inFile': target(source), 'outFile': target(output), 'maxWidth': 2, 'maxHeight': 2})
            request.write_text(json.dumps(spec))
            result = subprocess.run(([wine, renderer] if wine else [renderer]) + [command, target(request)], capture_output=True, text=True, timeout=30)
            assert result.returncode == 0, (kind, command, result.stderr)
            warnings = [line for line in result.stdout.splitlines() if line.startswith('WARNING ')]
            assert warnings == [
                'WARNING PNG has an unsupported color profile; RGB values are unchanged',
                'WARNING PNG has HDR-related metadata; HDR is not reproduced and RGB values are unchanged',
            ], (kind, command, warnings)
            with Image.open(output) as actual:
                assert list(actual.convert('RGB').getdata()) == [(23, 45, 67)] * 4
            output.unlink()
            print(f'{kind.decode()}/HDR {command}: both warnings and pixels OK', flush=True)
