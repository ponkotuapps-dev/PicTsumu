#!/usr/bin/env python3
"""Add an identity formula/sampled curve set to each generated D2B intent."""
import argparse
from pathlib import Path
from struct import pack

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--equal-breakpoints', action='store_true')
parser.add_argument('--equal-sampled', action='store_true')
args = parser.parse_args()
root = Path(__file__).resolve().parent
profile = bytearray((root / 'generated-srgb-d2b.icc').read_bytes())
def u32(n): return pack('>I', n)
def f32(x): return pack('>f', x)
formula = b'parf\0\0\0\0' + pack('>HH', 0, 0) + b''.join(map(f32, (1., 1., 0., 0.)))
curve = (b'curf\0\0\0\0' + pack('>HH', 3, 0) + f32(.25) + f32(.75) + formula
         + b'samf\0\0\0\0' + u32(2) + f32(.5) + f32(.75) + formula)
if args.equal_breakpoints:
    unused = b'parf\0\0\0\0' + pack('>HH', 0, 0) + b''.join(map(f32, (1., 1., 10., 0.)))
    curve = b'curf\0\0\0\0' + pack('>HH', 3, 0) + f32(.5) + f32(.5) + formula + unused + formula
if args.equal_sampled:
    sampled = lambda values: b'samf\0\0\0\0' + u32(len(values)) + b''.join(map(f32, values))
    curve = (b'curf\0\0\0\0' + pack('>HH', 4, 0) + f32(.25) + f32(.25) + f32(.75)
             + formula + sampled([10.]) + sampled([.5, .75]) + formula)
cvst = b'cvst\0\0\0\0' + pack('>HH', 3, 3) + (u32(36) + u32(len(curve))) * 3 + curve
for i in range(int.from_bytes(profile[128:132], 'big')):
    entry = 132 + i * 12
    if profile[entry:entry+4] not in (b'D2B0', b'D2B1', b'D2B2'):
        continue
    start = int.from_bytes(profile[entry+4:entry+8], 'big')
    size = int.from_bytes(profile[entry+8:entry+12], 'big')
    old = profile[start:start+size]
    assert old[:4] == b'mpet' and int.from_bytes(old[12:16], 'big') == 1
    clut_start = int.from_bytes(old[16:20], 'big')
    clut_size = int.from_bytes(old[20:24], 'big')
    clut = old[clut_start:clut_start+clut_size]
    tag = old[:12] + u32(2) + u32(32) + u32(len(cvst)) + u32(32+len(cvst)) + u32(len(clut)) + cvst + clut
    while len(profile) % 4: profile.append(0)
    profile[entry+4:entry+8] = u32(len(profile))
    profile[entry+8:entry+12] = u32(len(tag))
    profile.extend(tag)
profile[:4] = u32(len(profile))
(root / ('generated-srgb-d2b-equal-sampled.icc' if args.equal_sampled else 'generated-srgb-d2b-equal.icc' if args.equal_breakpoints else 'generated-srgb-d2b-curve.icc')).write_bytes(profile)
