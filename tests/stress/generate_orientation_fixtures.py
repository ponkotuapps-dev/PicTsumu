#!/usr/bin/env python3
"""Create independent 3x2 RGB fixtures with all eight Exif orientations."""
from pathlib import Path
import struct
import subprocess
import tempfile
import zlib
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
DEST = ROOT / 'tests/fixtures/orientation_cases'
PIXELS = [(220, 20, 20), (20, 220, 20), (20, 20, 220),
          (220, 220, 20), (220, 20, 220), (20, 220, 220)]


def main():
    DEST.mkdir(exist_ok=True)
    image = Image.new('RGB', (3, 2))
    image.putdata(PIXELS)
    with tempfile.TemporaryDirectory(prefix='pictsumu-adam7-fixtures-') as temp:
        plain = Path(temp) / 'plain.png'
        interlaced = Path(temp) / 'adam7.png'
        image.save(plain)
        subprocess.run(['convert', str(plain), '-interlace', 'PNG', str(interlaced)], check=True)
        adam7 = interlaced.read_bytes()
        assert adam7[28] == 1

    def save(kind, orientation, suffix, options):
        extension = 'webp' if kind.startswith('webp') else 'jpg' if kind.startswith('jpg') else 'png'
        path = DEST / f'{kind}-{orientation}{suffix}.{extension}'
        if kind == 'png-adam7':
            exif = options['exif']
            raw = exif.tobytes() if isinstance(exif, Image.Exif) else exif
            raw = raw.removeprefix(b'Exif\0\0')
            chunk = b'eXIf' + raw
            chunk = struct.pack('>I', len(raw)) + chunk + struct.pack('>I', zlib.crc32(chunk))
            path.write_bytes(adam7[:33] + chunk + adam7[33:])
        else:
            image.save(path, **options)

    for kind in ('png', 'png-adam7', 'jpg', 'jpg-progressive', 'webp', 'webp-lossy'):
        for orientation in range(1, 9):
            exif = Image.Exif()
            exif[274] = orientation
            options = {'exif': exif}
            if kind.startswith('jpg'):
                options.update(quality=100, subsampling=0)
                if kind == 'jpg-progressive':
                    options['progressive'] = True
            elif kind == 'webp':
                options.update(lossless=True)
            elif kind == 'webp-lossy':
                options.update(quality=100, method=6)
            save(kind, orientation, '', options)
            # A separate TIFF encoding exercises little-endian Exif readers.
            options['exif'] = (b'Exif\0\0II' + struct.pack('<HIH', 42, 8, 1)
                               + struct.pack('<HHIH', 274, 3, 1, orientation)
                               + b'\0\0' + struct.pack('<I', 0))
            save(kind, orientation, '-le', options)
    with Image.open(DEST / 'jpg-1.jpg') as jpeg:
        print('Independent JPEG decoded RGB:', list(jpeg.convert('RGB').getdata()))
    with Image.open(DEST / 'webp-lossy-1.webp') as webp:
        print('Independent lossy WebP decoded RGB:', list(webp.convert('RGB').getdata()))
    with Image.open(DEST / 'jpg-progressive-1.jpg') as jpeg:
        print('Independent progressive JPEG decoded RGB:', list(jpeg.convert('RGB').getdata()))


if __name__ == '__main__':
    main()
