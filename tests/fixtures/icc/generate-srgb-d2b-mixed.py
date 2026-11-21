#!/usr/bin/env python3
"""Construct D2B0/2 with A2B1 fallback and a deliberately different A2B0."""
from pathlib import Path
from struct import pack
root = Path(__file__).resolve().parent
u = lambda b, at: int.from_bytes(b[at:at+4], 'big')
def tags(data):
    return {bytes(data[132+i*12:136+i*12]): bytes(data[u(data,136+i*12):u(data,136+i*12)+u(data,140+i*12)]) for i in range(u(data,128))}
base = (root / 'generated-srgb-lut.icc').read_bytes()
source = tags(base)
d2b = tags((root / 'generated-srgb-d2b.icc').read_bytes())
source[b'A2B1'] = source[b'A2B0']
wrong = bytearray(source[b'A2B0'])
assert wrong[:4] == b'mft2' and wrong[8:11] == bytes([3, 3, 33])
inputs = int.from_bytes(wrong[48:50], 'big')
start = 52 + 3 * inputs * 2
length = 33**3 * 3 * 2
wrong[start:start+length] = bytes(length)
source[b'A2B0'] = bytes(wrong)
source[b'D2B0'] = d2b[b'D2B0']
source[b'D2B2'] = d2b[b'D2B2']
out = bytearray(base[:128]) + pack('>I', len(source)) + bytes(12*len(source))
for i, (name, value) in enumerate(source.items()):
    while len(out) % 4: out.append(0)
    entry = 132+12*i
    out[entry:entry+12] = name + pack('>II', len(out), len(value))
    out.extend(value)
while len(out) % 4: out.append(0)
out[:4] = pack('>I', len(out))
out[8:12] = bytes([4, 0x40, 0, 0])
(root / 'generated-srgb-d2b-mixed.icc').write_bytes(out)
