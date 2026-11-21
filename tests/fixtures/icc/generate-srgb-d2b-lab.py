#!/usr/bin/env python3
"""Convert the independent D2B sRGB CLUT's XYZ nodes to floating-point Lab PCS."""
from pathlib import Path
from struct import pack, unpack_from
root = Path(__file__).resolve().parent
p = bytearray((root / 'generated-srgb-d2b.icc').read_bytes())
u32 = lambda pos: unpack_from('>I', p, pos)[0]
p[20:24] = b'Lab '
def f(t):
    return t ** (1 / 3) if t > (6 / 29) ** 3 else t / (3 * (6 / 29) ** 2) + 4 / 29
for i in range(u32(128)):
    e = 132 + 12 * i
    if p[e:e+4] not in (b'D2B0', b'D2B1', b'D2B2'): continue
    tag = u32(e + 4)
    clut = tag + u32(tag + 16)
    assert p[clut:clut+4] == b'clut'
    size = u32(tag + 20)
    for pos in range(clut + 28, clut + size, 12):
        x, y, z = unpack_from('>fff', p, pos)
        fx, fy, fz = f(x / 0.9642), f(y), f(z / 0.8249)
        p[pos:pos+12] = pack('>fff', 116*fy-16, 500*(fx-fy), 200*(fy-fz))
(root / 'generated-srgb-d2b-lab.icc').write_bytes(p)
