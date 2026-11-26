#!/usr/bin/env python3
"""CLI result, EXIF orientation, bounded output and failure publication."""
import argparse
import json
import subprocess
import tempfile
from pathlib import Path
from PIL import Image, ImageOps

root = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--renderer', type=Path, default=root / 'renderer/target/debug/pictsumu-renderer-cli')
cli = parser.parse_args().renderer.resolve(strict=True)
with tempfile.TemporaryDirectory() as directory:
    work = Path(directory)
    image = Image.new('RGB', (4, 2))
    image.putdata([(255, 0, 0), (0, 255, 0), (0, 0, 255), (255, 255, 0),
                   (255, 0, 255), (0, 255, 255), (20, 50, 80), (100, 120, 140)])
    exif = Image.Exif()
    exif[274] = 6
    image.save(work / 'input.jpg', quality=100, subsampling=0, exif=exif)
    request = dict(inFile=str(work / 'input.jpg'), outFile=str(work / 'output.png'),
                   maxWidth=1, maxHeight=2)
    path = work / 'request.json'
    path.write_text(json.dumps(request), encoding='utf-8')
    process = subprocess.run([cli, 'thumbnail', path], capture_output=True, text=True, check=True, timeout=30)
    results = [json.loads(line[7:]) for line in process.stdout.splitlines() if line.startswith('RESULT ')]
    assert results == [dict(sourceWidth=2, sourceHeight=4, thumbnailWidth=1, thumbnailHeight=2)]
    with Image.open(work / 'input.jpg') as source, Image.open(work / 'output.png') as actual:
        expected = ImageOps.exif_transpose(source).convert('RGBA').resize((1, 2), Image.Resampling.LANCZOS)
        assert actual.size == expected.size
        # JPEG decoding and independent Lanczos implementations can differ by rounding.
        assert max(abs(a - b) for a, b in zip(actual.convert('RGBA').tobytes(), expected.tobytes())) <= 2
    (work / 'output.png').unlink()
    rgba = Image.new('RGBA', (2, 1))
    rgba.putdata([(100, 40, 20, 127), (30, 90, 150, 0)])
    rgba.save(work / 'alpha.png')
    request.update(inFile=str(work / 'alpha.png'), maxWidth=2, maxHeight=1)
    path.write_text(json.dumps(request), encoding='utf-8')
    subprocess.run([cli, 'thumbnail', path], capture_output=True, text=True, check=True, timeout=30)
    with Image.open(work / 'output.png') as actual:
        assert actual.convert('RGBA').tobytes() == rgba.tobytes()
    (work / 'output.png').unlink()
    request['maxWidth'] = 0
    path.write_text(json.dumps(request), encoding='utf-8')
    failed = subprocess.run([cli, 'thumbnail', path], capture_output=True, text=True, timeout=30)
    assert failed.returncode != 0 and 'RESULT ' not in failed.stdout and not (work / 'output.png').exists()
    request.update(maxWidth=2, maxRowBytes=16)
    path.write_text(json.dumps(request), encoding='utf-8')
    legacy = subprocess.run([cli, 'thumbnail', path], capture_output=True, text=True, timeout=30)
    assert legacy.returncode != 0 and 'RESULT ' not in legacy.stdout and not (work / 'output.png').exists()
print('thumbnail CLI: EXIF dimensions, alpha, pixels and failure publication OK')
