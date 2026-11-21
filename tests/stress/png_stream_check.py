#!/usr/bin/env python3
"""Generate and verify coordinate-pattern RGB8 PNGs using bounded row buffers."""
import argparse
import struct
import zlib
from pathlib import Path

SIG = b"\x89PNG\r\n\x1a\n"

def chunk(stream, kind, data):
    stream.write(struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data)))

def pixel(x, y):
    return bytes((x % 256, y % 256, (x * 3 + y * 7) % 256))

def generate(path, width, height):
    with path.open("wb") as out:
        out.write(SIG)
        chunk(out, b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
        compressor = zlib.compressobj(1)
        for y in range(height):
            # The coordinate pattern repeats every 256 pixels; expand a small
            # seed instead of allocating one Python object per image pixel.
            period = b"".join(pixel(x, y) for x in range(min(width, 256)))
            row = (period * ((width + 255) // 256))[:width * 3]
            data = compressor.compress(b"\0" + row)
            if data:
                chunk(out, b"IDAT", data)
        chunk(out, b"IDAT", compressor.flush())
        chunk(out, b"IEND", b"")

def paeth(a, b, c):
    p = a + b - c
    da, db, dc = abs(p - a), abs(p - b), abs(p - c)
    return a if da <= db and da <= dc else b if db <= dc else c

def verify(path, width, height):
    # Output dimensions are height x width. Limit each decompression call to one row.
    rowbytes = height * 3
    previous = bytearray(rowbytes)
    pending = bytearray()
    decoder = zlib.decompressobj()
    y = 0
    def consume(data):
        nonlocal previous, y
        pending.extend(data)
        while len(pending) >= rowbytes + 1:
            kind, row = pending[0], bytearray(pending[1:rowbytes + 1])
            del pending[:rowbytes + 1]
            if kind > 4:
                raise ValueError("unsupported filter")
            for i in range(rowbytes):
                a = row[i - 3] if i >= 3 else 0
                b = previous[i]
                c = previous[i - 3] if i >= 3 else 0
                predictor = (0, a, b, (a + b) // 2, paeth(a, b, c))[kind]
                row[i] = (row[i] + predictor) & 255
            for x in range(height):
                if row[x * 3:x * 3 + 3] != pixel(y, height - 1 - x):
                    raise ValueError(f"pixel mismatch at {x},{y}")
            previous = row
            y += 1
    with path.open("rb") as src:
        if src.read(8) != SIG:
            raise ValueError("invalid PNG signature")
        while True:
            size_data = src.read(4)
            if len(size_data) != 4:
                raise ValueError("truncated PNG")
            size = struct.unpack(">I", size_data)[0]
            kind = src.read(4)
            if kind == b"IHDR":
                header = src.read(size)
                if struct.unpack(">IIBBBBB", header) != (height, width, 8, 2, 0, 0, 0):
                    raise ValueError("unexpected output format")
            elif kind == b"IDAT":
                remaining = size
                while remaining:
                    data = src.read(min(65536, remaining))
                    if not data:
                        raise ValueError("truncated IDAT")
                    remaining -= len(data)
                    while data:
                        consume(decoder.decompress(data, rowbytes + 1))
                        data = decoder.unconsumed_tail
            else:
                for _ in range((size + 65535) // 65536):
                    block = src.read(min(size, 65536))
                    size -= len(block)
                    if not block:
                        raise ValueError("truncated chunk")
            if len(src.read(4)) != 4:
                raise ValueError("missing CRC")
            if kind == b"IEND":
                break
    consume(decoder.flush())
    if not decoder.eof or pending or y != width:
        raise ValueError("incomplete image")
    print(f"verified {height}x{width} rotated pixels")

parser = argparse.ArgumentParser()
parser.add_argument("mode", choices=["generate", "verify"])
parser.add_argument("path", type=Path)
parser.add_argument("width", type=int)
parser.add_argument("height", type=int)
args = parser.parse_args()
if args.width < 1 or args.height < 1:
    parser.error("dimensions must be positive")
(generate if args.mode == "generate" else verify)(args.path, args.width, args.height)
