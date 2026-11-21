#!/usr/bin/env python3
"""Compare two independently decoded P6 PPM files with bounded memory.

The second file must be the 90-degree clockwise rotation of the first. Each
input block is compared against strided bytes from a bounded output band.
"""
import argparse
from pathlib import Path


def token(stream):
    while True:
        byte = stream.read(1)
        if not byte:
            raise ValueError("truncated PPM header")
        if byte == b"#":
            stream.readline()
        elif not byte.isspace():
            break
    value = bytearray(byte)
    while True:
        byte = stream.read(1)
        if not byte:
            raise ValueError("truncated PPM header")
        if byte.isspace():
            return bytes(value)
        if len(value) >= 32:
            raise ValueError("oversized PPM token")
        value.extend(byte)


def header(stream):
    if token(stream) != b"P6":
        raise ValueError("expected P6 PPM")
    width, height, maximum = (int(token(stream)) for _ in range(3))
    if width < 1 or height < 1 or maximum != 255:
        raise ValueError("expected positive-size, 8-bit PPM")
    return width, height, stream.tell()


def compare(source_path, output_path, band_limit):
    with source_path.open("rb") as src, output_path.open("rb") as dst:
        width, height, source_start = header(src)
        output_width, output_height, output_start = header(dst)
        if (output_width, output_height) != (height, width):
            raise ValueError("rotated dimensions differ")
        source_row = width * 3
        output_row = height * 3
        band_rows = max(1, min(width, band_limit // output_row))
        for first in range(0, width, band_rows):
            count = min(band_rows, width - first)
            dst.seek(output_start + first * output_row)
            band = dst.read(count * output_row)
            if len(band) != count * output_row:
                raise ValueError("truncated output pixels")
            for input_y in range(height):
                src.seek(source_start + input_y * source_row + first * 3)
                pixels = src.read(count * 3)
                if len(pixels) != count * 3:
                    raise ValueError("truncated source pixels")
                output_x = height - 1 - input_y
                for channel in range(3):
                    if band[output_x * 3 + channel::output_row] != pixels[channel::3]:
                        raise ValueError(f"pixel mismatch in output rows {first}..{first + count - 1}, x={output_x}")
        src.seek(source_start + width * height * 3)
        dst.seek(output_start + width * height * 3)
        if src.read(1) or dst.read(1):
            raise ValueError("unexpected trailing data")
    print(f"verified {height}x{width} rotated pixels against independently decoded PPM")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("source", type=Path)
    parser.add_argument("rotated", type=Path)
    parser.add_argument("--band-bytes", type=int, default=1024 * 1024)
    args = parser.parse_args()
    if args.band_bytes <= 0:
        parser.error("--band-bytes must be positive")
    compare(args.source, args.rotated, args.band_bytes)
