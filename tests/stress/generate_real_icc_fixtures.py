#!/usr/bin/env python3
"""Generate tiny images with the CC0 colord reference profiles."""
import argparse
import json
import struct
import zlib
from pathlib import Path

from PIL import Image


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--profiles', type=Path, required=True, help='directory containing colord ICC profiles')
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    manifest = []
    profiles = [(name, (args.profiles / name).read_bytes(), warning) for name, warning in [
        ('sRGB.icc', False), ('AdobeRGB1998.icc', True), ('ProPhotoRGB.icc', True),
        ('Rec709.icc', True), ('SwappedRedAndGreen.icc', True)]]
    malformed = bytearray((args.profiles / 'sRGB.icc').read_bytes())
    count = int.from_bytes(malformed[128:132], 'big')
    entry = next(132 + 12 * i for i in range(count) if malformed[132 + 12 * i:136 + 12 * i] == b'desc')
    malformed[entry + 4:entry + 8] = (len(malformed) - 4).to_bytes(4, 'big')
    profiles.append(('malformed-sRGB.icc', bytes(malformed), True))
    wrong_class = bytearray((args.profiles / 'sRGB.icc').read_bytes())
    wrong_class[12:16] = b'link'
    profiles.append(('device-link-sRGB.icc', bytes(wrong_class), True))
    unknown_version = bytearray((args.profiles / 'sRGB.icc').read_bytes())
    unknown_version[8] = 5
    profiles.append(('unknown-version-sRGB.icc', bytes(unknown_version), True))
    d2b = (Path(__file__).resolve().parents[1] / 'fixtures/icc/generated-srgb-d2b.icc').read_bytes()
    profiles.append(('d2b-sRGB.icc', d2b, False))
    altered = bytearray(d2b)
    count = int.from_bytes(altered[128:132], 'big')
    entry = next(132 + 12 * i for i in range(count) if altered[132 + 12 * i:136 + 12 * i] == b'D2B1')
    start = int.from_bytes(altered[entry + 4:entry + 8], 'big')
    size = int.from_bytes(altered[entry + 8:entry + 12], 'big')
    altered[start + 52:start + size] = bytes(size - 52)
    profiles.append(('d2b-altered.icc', bytes(altered), True))
    d2b_matrix = (Path(__file__).resolve().parents[1] / 'fixtures/icc/generated-srgb-d2b-matrix.icc').read_bytes()
    profiles.append(('d2b-matrix-sRGB.icc', d2b_matrix, False))
    altered_matrix = bytearray(d2b_matrix)
    count = int.from_bytes(altered_matrix[128:132], 'big')
    entry = next(132 + 12 * i for i in range(count) if altered_matrix[132 + 12 * i:136 + 12 * i] == b'D2B1')
    tag = int.from_bytes(altered_matrix[entry + 4:entry + 8], 'big')
    matrix = tag + int.from_bytes(altered_matrix[tag + 24:tag + 28], 'big')
    assert altered_matrix[matrix:matrix + 4] == b'matf'
    altered_matrix[matrix + 12:matrix + 16] = bytes(4)
    profiles.append(('d2b-matrix-altered.icc', bytes(altered_matrix), True))
    fixture_root = Path(__file__).resolve().parents[1] / 'fixtures/icc'
    curve = (fixture_root / 'generated-srgb-d2b-curve.icc').read_bytes()
    lab = (fixture_root / 'generated-srgb-d2b-lab.icc').read_bytes()
    for kind, original in [('curve', curve), ('lab', lab)]:
        profiles.append((f'd2b-{kind}-sRGB.icc', original, False))
        changed = bytearray(original)
        count = int.from_bytes(changed[128:132], 'big')
        entry = next(132 + 12*i for i in range(count) if changed[132+12*i:136+12*i] == b'D2B1')
        tag = int.from_bytes(changed[entry+4:entry+8], 'big')
        if kind == 'curve':
            cvst = tag + int.from_bytes(changed[tag+16:tag+20], 'big')
            curve_start = cvst + int.from_bytes(changed[cvst+12:cvst+16], 'big')
            changed[curve_start+60:curve_start+64] = bytes(4)
        else:
            clut = tag + int.from_bytes(changed[tag+16:tag+20], 'big')
            size = int.from_bytes(changed[tag+20:tag+24], 'big')
            changed[clut+28:clut+size] = bytes(size-28)
        profiles.append((f'd2b-{kind}-altered.icc', bytes(changed), True))
    fallback = bytearray(curve)
    count = int.from_bytes(fallback[128:132], 'big')
    entry = next(132+12*i for i in range(count) if fallback[132+12*i:136+12*i] == b'D2B1')
    fallback[entry:entry+4] = b'zzzz'
    profiles.append(('d2b-fallback-sRGB.icc', bytes(fallback), False))
    changed = bytearray(fallback)
    entry = next(132+12*i for i in range(count) if changed[132+12*i:136+12*i] == b'rXYZ')
    red = int.from_bytes(changed[entry+4:entry+8], 'big')
    changed[red+8:red+12] = bytes(4)
    profiles.append(('d2b-fallback-altered.icc', bytes(changed), True))
    for kind, filename in [('four-channel', 'generated-srgb-d2b-four-channel.icc'),
                           ('four-clut', 'generated-srgb-d2b-four-clut.icc')]:
        original = (fixture_root / filename).read_bytes()
        profiles.append((f'd2b-{kind}-sRGB.icc', original, False))
        changed = bytearray(original)
        count = int.from_bytes(changed[128:132], 'big')
        entry = next(132+12*i for i in range(count) if changed[132+12*i:136+12*i] == b'D2B1')
        tag = int.from_bytes(changed[entry+4:entry+8], 'big')
        if kind == 'four-channel':
            matrix = tag + int.from_bytes(changed[tag+16:tag+20], 'big')
            changed[matrix+48:matrix+52] = bytes(4)
        else:
            clut = tag + int.from_bytes(changed[tag+32:tag+36], 'big')
            for node in (1, 3, 5, 7):
                at = clut + 28 + (node*4 + 3)*4
                changed[at:at+4] = bytes(4)
        profiles.append((f'd2b-{kind}-altered.icc', bytes(changed), True))
    equal_sampled = (fixture_root / 'generated-srgb-d2b-equal-sampled.icc').read_bytes()
    profiles.append(('d2b-equal-sampled-sRGB.icc', equal_sampled, False))
    changed = bytearray(equal_sampled)
    count = int.from_bytes(changed[128:132], 'big')
    entry = next(132+12*i for i in range(count) if changed[132+12*i:136+12*i] == b'D2B1')
    tag = int.from_bytes(changed[entry+4:entry+8], 'big')
    cvst = tag + int.from_bytes(changed[tag+16:tag+20], 'big')
    curve_start = cvst + int.from_bytes(changed[cvst+12:cvst+16], 'big')
    changed[curve_start+40:curve_start+44] = bytes(4)
    profiles.append(('d2b-equal-sampled-altered.icc', bytes(changed), True))
    equal = (fixture_root / 'generated-srgb-d2b-equal.icc').read_bytes()
    profiles.append(('d2b-equal-sRGB.icc', equal, False))
    changed = bytearray(equal)
    count = int.from_bytes(changed[128:132], 'big')
    entry = next(132+12*i for i in range(count) if changed[132+12*i:136+12*i] == b'D2B1')
    tag = int.from_bytes(changed[entry+4:entry+8], 'big')
    cvst = tag + int.from_bytes(changed[tag+16:tag+20], 'big')
    curve_start = cvst + int.from_bytes(changed[cvst+12:cvst+16], 'big')
    changed[curve_start+36:curve_start+40] = bytes(4)
    profiles.append(('d2b-equal-altered.icc', bytes(changed), True))
    mixed = (fixture_root / 'generated-srgb-d2b-mixed.icc').read_bytes()
    profiles.append(('d2b-mixed-sRGB.icc', mixed, False))
    changed = bytearray(mixed)
    count = int.from_bytes(changed[128:132], 'big')
    entry = next(132+12*i for i in range(count) if changed[132+12*i:136+12*i] == b'A2B1')
    tag = int.from_bytes(changed[entry+4:entry+8], 'big')
    inputs = int.from_bytes(changed[tag+48:tag+50], 'big')
    start = tag + 52 + 3 * inputs * 2
    length = 33**3 * 3 * 2
    changed[start:start+length] = bytes(length)
    profiles.append(('d2b-mixed-altered.icc', bytes(changed), True))
    for profile, icc, warning in profiles:
        for extension, name in [('png', 'PNG'), ('jpg', 'JPEG'), ('webp', 'WEBP')]:
            image = Image.new('RGB', (2, 2))
            image.putdata([(203, 27, 60), (15, 187, 83), (23, 51, 221), (193, 189, 11)])
            options = {'quality': 100, 'subsampling': 0} if name == 'JPEG' else {}
            if name == 'WEBP':
                options['lossless'] = True
            filename = f'{Path(profile).stem}.{extension}'
            path = args.output / filename
            image.save(path, name, icc_profile=icc, **options)
            with Image.open(path) as decoded:
                pixels = [list(value) for value in decoded.convert('RGB').getdata()]
            manifest.append({'file': filename, 'warning': warning, 'pixels': pixels})
    # Small PNG gain-map detection fixtures: preserve base pixels and insert
    # an ancillary chunk before IDAT or immediately before IEND.
    base = args.output / 'gainmap-base.png'
    image = Image.new('RGB', (2, 2))
    image.putdata([(203, 27, 60), (15, 187, 83), (23, 51, 221), (193, 189, 11)])
    image.save(base, 'PNG')
    data = base.read_bytes()
    pixels = [list(value) for value in image.getdata()]
    for kind in (b'gmAP', b'gdAT', b'gMAP', b'gDAT'):
        payload = b'gain map fixture'
        chunk = struct.pack('>I', len(payload)) + kind + payload + struct.pack('>I', zlib.crc32(kind + payload))
        for where, signature in [('before', b'IDAT'), ('after', b'IEND')]:
            position = data.index(signature) - 4
            name = f'gainmap-{kind.decode()}-{where}.png'
            (args.output / name).write_bytes(data[:position] + chunk + data[position:])
            manifest.append({'file': name, 'warning': True, 'pixels': pixels,
                             'warningText': 'PNG has HDR-related metadata; HDR is not reproduced and RGB values are unchanged'})
    manifest.append({'file': base.name, 'warning': False, 'pixels': pixels})
    (args.output / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n')


if __name__ == '__main__':
    main()
