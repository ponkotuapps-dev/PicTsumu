#!/usr/bin/env python3
"""Compare the optimized resize against a pre-optimization renderer on local samples."""
import argparse
import json
import os
from pathlib import Path
import signal
import statistics
import subprocess
import tempfile
import time
from PIL import Image, ImageChops, __version__ as PILLOW_VERSION

ROOT = Path(__file__).resolve().parents[2]
# Small, bounded samples only. The production resize itself does not load an entire image.
CASES = (
    ('cats-identity', 'cats/01.png', (1536, 1024)),
    ('cats-half', 'cats/01.png', (768, 512)),
    ('cats-eighth', 'cats/01.png', (192, 128)),
    ('cats-upscale', 'cats/01.png', (1920, 1280)),
    ('cats-anisotropic', 'cats/01.png', (1024, 256)),
    ('anime-half', 'anime/01.png', (600, 656)),
    ('emoji-half', 'emoji/02.png', (656, 600)),
    ('flowers-half', 'flowers/02.png', (512, 768)),
    ('events-half', 'events/01.png', (768, 512)),
    ('review-jpeg-half', 'review/cats.jpg', (600, 450)),
)
MAX_PIXELS = 4_000_000


def run(renderer, command, request, log):
    """Run and reap one owned renderer process, including timeout recovery."""
    started = time.perf_counter()
    with log.open('wb') as output:
        with subprocess.Popen([renderer, command, request], stdout=output, stderr=subprocess.STDOUT,
                              start_new_session=(os.name != 'nt')) as child:
            print(f'pid={child.pid} started={time.time():.6f} {log.name}', flush=True)
            try:
                status = child.wait(timeout=120)
                if status:
                    raise RuntimeError(f'{renderer}: exit {status}; see {log}')
            finally:
                if child.poll() is None:
                    if os.name == 'nt':
                        child.terminate()
                    else:
                        os.killpg(child.pid, signal.SIGTERM)
                    try:
                        child.wait(timeout=5)
                    except subprocess.TimeoutExpired:
                        if os.name == 'nt':
                            child.kill()
                        else:
                            os.killpg(child.pid, signal.SIGKILL)
                        child.wait()
    return time.perf_counter() - started


def compare(before, after):
    """Measure exact RGBA code-value differences with an independent PNG/WebP decoder."""
    with Image.open(before) as left, Image.open(after) as right:
        assert left.size == right.size and left.width * left.height <= MAX_PIXELS
        diff = ImageChops.difference(left.convert('RGBA'), right.convert('RGBA'))
        bands = diff.split()
        maxima = [band.getextrema()[1] for band in bands]
        largest = bands[0]
        for band in bands[1:]:
            largest = ImageChops.lighter(largest, band)
        histogram = largest.histogram()
        return {'size': list(left.size), 'max_by_channel': maxima, 'different_pixels': sum(histogram[1:]),
                'pixels_over_one': sum(histogram[2:]), 'pixels': left.width * left.height}


def pillow_timings(samples):
    """Measure Pillow's in-memory Lanczos algorithm, excluding decode and disk output."""
    results = []
    for name, file, (width, height) in CASES:
        with Image.open(samples / file) as source:
            assert source.width * source.height <= MAX_PIXELS
            rgba = source.convert('RGBA')
        # Warm the same decoded source. Pillow may quantize intermediates differently.
        rgba.resize((width, height), Image.Resampling.LANCZOS).close()
        times = []
        for _ in range(10):
            started = time.perf_counter()
            rgba.resize((width, height), Image.Resampling.LANCZOS).close()
            times.append(time.perf_counter() - started)
        results.append({'name': name, 'pillow': PILLOW_VERSION, 'median_seconds': statistics.median(times),
                        'samples_seconds': times})
        rgba.close()
    return results


def terminate(_signum, _frame):
    """Unwind the current owned process and temporary directory on termination."""
    raise KeyboardInterrupt('resize comparison terminated')


def main():
    """Compare both render and thumbnail output, then optionally time Pillow's memory resize."""
    signal.signal(signal.SIGTERM, terminate)
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--before', type=Path, required=True)
    parser.add_argument('--after', type=Path, required=True)
    parser.add_argument('--samples', type=Path, default=ROOT / 'samples')
    parser.add_argument('--report', type=Path, required=True)
    parser.add_argument('--pillow', action='store_true', help='also time the installed Pillow memory-only resize')
    args = parser.parse_args()
    before, after = (p.resolve(strict=True) for p in (args.before, args.after))
    report = args.report.resolve()
    report.mkdir(parents=True, exist_ok=False)
    results = []
    with tempfile.TemporaryDirectory(prefix='pictsumu-resize-compare-') as directory:
        work = Path(directory)
        for name, file, (width, height) in CASES:
            source = (args.samples / file).resolve(strict=True)
            with Image.open(source) as image:
                assert image.width * image.height <= MAX_PIXELS
            # Each CLI invocation is a single-shot render including decode/encode; compare pixels across both.
            for command in ('render', 'thumbnail') if name in ('cats-half', 'emoji-half', 'review-jpeg-half') else ('render',):
                outputs, times = [], []
                for variant, renderer in [('before', before), ('after', after)]:
                    output = work / f'{variant}.{"png" if command == "render" else "webp"}'
                    request = work / 'request.json'
                    if command == 'render':
                        spec = {'version': 1, 'output': {'filePath': str(output), 'format': 'png'}, 'workDir': str(work),
                                'drawCommands': [{'type': 'image', 'filePath': str(source), 'left': 0, 'top': 0,
                                                  'right': width, 'bottom': height}]}
                    else:
                        spec = {'inFile': str(source), 'outFile': str(output), 'maxWidth': width, 'maxHeight': height}
                    request.write_text(json.dumps(spec), encoding='utf-8')
                    times.append(run(renderer, command, request, report / f'{name}-{command}-{variant}.log'))
                    outputs.append(output)
                result = compare(*outputs)
                if command == 'render':
                    assert result['size'] == [width, height]
                result.update(name=name, command=command, seconds_before=times[0], seconds_after=times[1])
                results.append(result)
                print(json.dumps(result), flush=True)
                for output in outputs:
                    output.unlink()
        # A clipped, fractional placement exercises the same common sampling path in compositing.
        source = (args.samples / 'emoji/02.png').resolve(strict=True)
        outputs = []
        for variant, renderer in [('before', before), ('after', after)]:
            output = work / f'{variant}.png'
            request = work / 'request.json'
            request.write_text(json.dumps({'version': 1, 'output': {'filePath': str(output), 'format': 'png'},
                'workDir': str(work), 'drawCommands': [
                    {'type': 'rectFill', 'left': 0, 'top': 0, 'right': 500, 'bottom': 600, 'color': '#FF345678'},
                    {'type': 'image', 'filePath': str(source), 'left': -23.25, 'top': -9.75, 'right': 520.5, 'bottom': 600.25},
                    {'type': 'image', 'filePath': str(source), 'left': 140.25, 'top': 100.5, 'right': 420.75, 'bottom': 391.125}]}), encoding='utf-8')
            run(renderer, 'render', request, report / f'fractional-composite-{variant}.log')
            outputs.append(output)
        result = compare(*outputs)
        result.update(name='fractional-composite', command='render')
        results.append(result)
        print(json.dumps(result), flush=True)
    (report / 'summary.json').write_text(json.dumps(results, indent=2), encoding='utf-8')
    if args.pillow:
        (report / 'pillow.json').write_text(json.dumps(pillow_timings(args.samples), indent=2), encoding='utf-8')
    assert all(row['different_pixels'] == 0 for row in results), 'RGBA outputs differ from the original renderer'


if __name__ == '__main__':
    main()
