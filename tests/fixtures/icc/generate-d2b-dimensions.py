#!/usr/bin/env python3
"""Create PNGs with sRGB D2B pipelines exercising intermediate CLUT dimensions."""
import json
from itertools import product
from pathlib import Path
from struct import pack
from PIL import Image

root = Path(__file__).resolve().parent
out = root.parent / 'd2b-dimensions'
out.mkdir(exist_ok=True)
original = (root / 'generated-srgb-d2b.icc').read_bytes()
u16 = lambda n: pack('>H', n)
u32 = lambda n: pack('>I', n)
f32 = lambda n: pack('>f', n)
pixels = [(203, 27, 60), (15, 187, 83), (23, 51, 221), (193, 189, 11)]
manifest = []
for dimensions in range(1, 17):
    # The one- and two-dimensional pipelines intentionally discard color
    # information; all others pass RGB through while exercising every input.
    expand = [float((i if i < 3 else 0) == j) for i in range(dimensions) for j in range(3)]
    matrix = (b'matf\0\0\0\0' + u16(3) + u16(dimensions)
              + b''.join(map(f32, expand + [0.0] * dimensions)))
    nodes = bytearray()
    for point in product(range(2), repeat=dimensions):
        if dimensions >= 3:
            # Every extra input contributes to red, so a decoder cannot pass
            # merely by ignoring dimensions beyond RGB.
            values = ((point[0] + sum(point[3:])) / (dimensions - 2), point[1], point[2])
        else:
            values = tuple(point[channel % dimensions] for channel in range(3))
        for value in values:
            nodes.extend(f32(value))
    clut = (b'clut\0\0\0\0' + u16(dimensions) + u16(3)
            + bytes([2] * dimensions + [0] * (16 - dimensions)) + nodes)
    profile = bytearray(original)
    count = int.from_bytes(profile[128:132], 'big')
    for i in range(count):
        entry = 132 + 12 * i
        if profile[entry:entry+4] not in (b'D2B0', b'D2B1', b'D2B2'):
            continue
        at = int.from_bytes(profile[entry+4:entry+8], 'big')
        length = int.from_bytes(profile[entry+8:entry+12], 'big')
        old = profile[at:at+length]
        old_offset = int.from_bytes(old[16:20], 'big')
        old_size = int.from_bytes(old[20:24], 'big')
        elements = [matrix, clut, old[old_offset:old_offset+old_size]]
        start = 16 + 8 * len(elements)
        positions = bytearray()
        for element in elements:
            positions += u32(start) + u32(len(element))
            start += len(element)
        tag = old[:12] + u32(len(elements)) + positions + b''.join(elements)
        while len(profile) % 4:
            profile.append(0)
        profile[entry+4:entry+8] = u32(len(profile))
        profile[entry+8:entry+12] = u32(len(tag))
        profile.extend(tag)
    profile[:4] = u32(len(profile))
    assert len(profile) <= 4 * 1024 * 1024
    image = Image.new('RGB', (2, 2))
    image.putdata(pixels)
    variants = [('original', profile, dimensions < 3)]
    if dimensions >= 3:
        changed = bytearray(profile)
        entry = next(132 + 12*i for i in range(count) if changed[132 + 12*i:136 + 12*i] == b'D2B1')
        tag = int.from_bytes(changed[entry+4:entry+8], 'big')
        matrix_offset = int.from_bytes(changed[tag+16:tag+20], 'big')
        assert changed[tag+matrix_offset:tag+matrix_offset+4] == b'matf'
        changed[tag+matrix_offset+12:tag+matrix_offset+16] = bytes(4)
        variants.append(('altered', changed, True))
    for suffix, data, warning in variants:
        name = f'd2b-{dimensions}d-{suffix}.png'
        image.save(out / name, icc_profile=data)
        manifest.append({'file': name, 'warning': warning, 'pixels': pixels})
        print(f'{name}: ICC bytes={len(data)}, warning={warning}', flush=True)
(out / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n')
