#!/usr/bin/env python3
"""Check the generated D2B sRGB sample and Little CMS's D2B precedence."""
from io import BytesIO
from pathlib import Path
import sys

from PIL import Image, ImageCms

data = bytearray((Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).with_name('generated-srgb-d2b.icc')).read_bytes())
count = int.from_bytes(data[128:132], 'big')
entry = next(132 + i * 12 for i in range(count) if data[132 + i * 12:136 + i * 12] == b'D2B1')
offset = int.from_bytes(data[entry + 4:entry + 8], 'big')
size = int.from_bytes(data[entry + 8:entry + 12], 'big')
assert data[offset:offset + 4] == b'mpet'
elements = int.from_bytes(data[offset + 12:offset + 16], 'big')
for index in range(elements):
    pos = offset + 16 + 8 * index
    clut_offset = int.from_bytes(data[pos:pos + 4], 'big')
    clut_size = int.from_bytes(data[pos + 4:pos + 8], 'big')
    if data[offset + clut_offset:offset + clut_offset + 4] == b'clut' and data[offset + clut_offset + 8:offset + clut_offset + 12] == b'\x00\x03\x00\x03':
        break
else:
    raise ValueError('no CLUT in D2B1')
assert data[offset + clut_offset:offset + clut_offset + 4] == b'clut'
assert clut_size == 28 + 17**3 * 3 * 4
profile = ImageCms.getOpenProfile(BytesIO(data))
target = ImageCms.createProfile('sRGB')
values = []
for group in range(4):
    for step in range(16):
        v = step * 17
        values.append(((v, 0, 0), (0, v, 0), (0, 0, v), (v, v, v))[group])
image = Image.new('RGB', (64, 1))
image.putdata(values)
for intent in (0, 1, 2):
    transform = ImageCms.buildTransformFromOpenProfiles(profile, target, 'RGB', 'RGB',
                                                        renderingIntent=intent, flags=ImageCms.FLAGS['NOTPRECALC'])
    actual = list(ImageCms.applyTransform(image, transform).getdata())
    maximum = max(abs(a - b) for result, expected in zip(actual, values) for a, b in zip(result, expected))
    assert maximum <= 2, (intent, maximum)
    print(f'intent {intent}: maximum 8-bit error {maximum}')
# With D2B1 absent, Little CMS uses the lower-priority matrix for intent 1.
fallback = data.copy()
fallback[entry:entry + 4] = b'zzzz'
def fallback_red(profile_bytes):
    profile = ImageCms.getOpenProfile(BytesIO(profile_bytes))
    transform = ImageCms.buildTransformFromOpenProfiles(profile, target, 'RGB', 'RGB',
                                                        renderingIntent=1, flags=ImageCms.FLAGS['NOTPRECALC'])
    return ImageCms.applyTransform(Image.new('RGB', (1, 1), (255, 0, 0)), transform).getpixel((0, 0))
assert fallback_red(fallback) == (255, 0, 0)
red_entry = next(132 + i * 12 for i in range(count) if fallback[132 + i * 12:136 + i * 12] == b'rXYZ')
red_tag = int.from_bytes(fallback[red_entry + 4:red_entry + 8], 'big')
fallback[red_tag + 8:red_tag + 12] = bytes(4)
assert fallback_red(fallback) != (255, 0, 0)
print('missing D2B1 falls back to matrix')
# A zeroed relative-colorimetric D2B CLUT must override the unchanged sRGB matrix.
start = offset + clut_offset + 28
end = offset + clut_offset + clut_size
data[start:end] = bytes(end - start)
changed = ImageCms.getOpenProfile(BytesIO(data))
transform = ImageCms.buildTransformFromOpenProfiles(changed, target, 'RGB', 'RGB',
                                                    renderingIntent=1, flags=ImageCms.FLAGS['NOTPRECALC'])
red = Image.new('RGB', (1, 1), (255, 0, 0))
assert ImageCms.applyTransform(red, transform).getpixel((0, 0)) == (0, 0, 0)
print('D2B1 takes precedence over unchanged matrix')
