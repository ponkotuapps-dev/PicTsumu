#!/usr/bin/env python3
"""Generate a small JPEG with a synthetically overlapping ICC mluc table."""
import argparse
from pathlib import Path
import struct

ROOT = Path(__file__).resolve().parents[2]
MAX_PROFILE = 4 * 1024 * 1024


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    parser.add_argument('--records', type=int, default=1024)
    parser.add_argument('--text-bytes', type=int, default=131072)
    parser.add_argument('--same-range', action='store_true', help='reuse one identical text range')
    args = parser.parse_args()
    if not 1 <= args.records <= 65536 or args.text_bytes < 2 or args.text_bytes % 2:
        parser.error('records must be 1..65536 and text-bytes must be positive and even')
    profile = bytearray((ROOT / 'tests/fixtures/icc/sRGB_v4_ICC_preference.icc').read_bytes())
    count = struct.unpack_from('>I', profile, 128)[0]
    entry = next(132 + 12 * i for i in range(count) if profile[132 + 12 * i:136 + 12 * i] == b'desc')
    start = 16 + args.records * 12
    size = start + args.text_bytes + args.records * 2
    if len(profile) + size > MAX_PROFILE:
        parser.error('generated profile would exceed 4 MiB')
    mluc = bytearray(b'mluc\0\0\0\0' + struct.pack('>II', args.records, 12))
    for i in range(args.records):
        mluc.extend(b'enUS' + struct.pack('>II', args.text_bytes, start if args.same_range else start + i * 2))
    mluc.extend(b'\x00A' * (args.text_bytes // 2 + args.records))
    offset = len(profile)
    profile.extend(mluc)
    struct.pack_into('>II', profile, entry + 4, offset, len(mluc))
    struct.pack_into('>I', profile, 0, len(profile))
    source = (ROOT / 'tests/fixtures/icc-absent.jpg').read_bytes()
    parts = [profile[i:i + 65000] for i in range(0, len(profile), 65000)]
    markers = b''.join(b'\xff\xe2' + struct.pack('>H', len(part) + 16)
                       + b'ICC_PROFILE\0' + bytes([i + 1, len(parts)]) + part
                       for i, part in enumerate(parts))
    args.output.write_bytes(source[:2] + markers + source[2:])
    print(f'profile_bytes={len(profile)} mluc_bytes={len(mluc)} records={args.records} '
          f'logical_text_bytes={args.records * args.text_bytes} same_range={args.same_range}')


if __name__ == '__main__':
    main()
