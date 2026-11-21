#!/usr/bin/env python3
"""Add 3→4→4→3 MPE stages to an independently generated sRGB CLUT."""
import argparse
from itertools import product
from pathlib import Path
from struct import pack
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--clut-four', action='store_true')
args = parser.parse_args()
root = Path(__file__).resolve().parent
profile = bytearray((root / 'generated-srgb-d2b.icc').read_bytes())
def u32(n): return pack('>I', n)
def u16(n): return pack('>H', n)
def f32(n): return pack('>f', n)
def matrix(p, q, values):
    assert len(values) == q * (p+1)
    return b'matf\0\0\0\0' + u16(p) + u16(q) + b''.join(f32(v) for v in values)
expand = matrix(3, 4, [1,0,0, 0,1,0, 0,0,1, 1,0,0, 0,0,0,0])
contract = matrix(4, 3, [.5,0,0,.5, 0,1,0,0, 0,0,1,0, 0,0,0])
curve = b'curf\0\0\0\0' + u16(1) + u16(0) + b'parf\0\0\0\0' + u16(0) + u16(0) + b''.join(map(f32,[1,1,0,0]))
cvst = b'cvst\0\0\0\0' + u16(4) + u16(4) + (u32(44) + u32(len(curve)))*4 + curve
for i in range(int.from_bytes(profile[128:132], 'big')):
    entry = 132 + i*12
    if profile[entry:entry+4] not in (b'D2B0',b'D2B1',b'D2B2'): continue
    at = int.from_bytes(profile[entry+4:entry+8], 'big')
    size = int.from_bytes(profile[entry+8:entry+12], 'big')
    old = profile[at:at+size]
    clut_start = int.from_bytes(old[16:20], 'big')
    clut_size = int.from_bytes(old[20:24], 'big')
    elements = [expand, cvst]
    if args.clut_four:
        identity = [float(value) for point in product(range(2), repeat=4) for value in point]
        elements.append(b'clut\0\0\0\0' + u16(4) + u16(4) + bytes([2]*4 + [0]*12) + b''.join(map(f32, identity)))
    elements += [contract, old[clut_start:clut_start+clut_size]]
    start = 16 + 8*len(elements)
    positions = bytearray()
    for element in elements:
        positions.extend(u32(start) + u32(len(element)))
        start += len(element)
    tag = old[:12] + u32(len(elements)) + positions + b''.join(elements)
    while len(profile)%4: profile.append(0)
    profile[entry+4:entry+8] = u32(len(profile))
    profile[entry+8:entry+12] = u32(len(tag))
    profile.extend(tag)
profile[:4] = u32(len(profile))
(root / ('generated-srgb-d2b-four-clut.icc' if args.clut_four else 'generated-srgb-d2b-four-channel.icc')).write_bytes(profile)
