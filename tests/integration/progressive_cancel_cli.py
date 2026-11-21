#!/usr/bin/env python3
"""Exercise CLI cancellation after JPEG/Adam7 decoder scratch storage opens (Linux)."""
import argparse
import json
import os
from pathlib import Path
import signal
import shutil
import subprocess
import tempfile
import time

from PIL import Image


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--renderer', type=Path, required=True)
    parser.add_argument('--parent', type=Path, default=Path('/tmp'))
    parser.add_argument('--adam7', type=Path, help='use an existing 4096x4096 Adam7 PNG')
    args = parser.parse_args()
    renderer = args.renderer.resolve(strict=True)
    with tempfile.TemporaryDirectory(prefix='pictsumu-progressive-cancel-', dir=args.parent) as temporary:
        work = Path(temporary)
        source = work / ('input.png' if args.adam7 else 'input.jpg')
        if args.adam7:
            with Image.open(args.adam7) as image:
                if image.size != (4096, 4096) or image.info.get('interlace') != 1:
                    raise ValueError('expected a 4096x4096 Adam7 PNG')
            shutil.copyfile(args.adam7, source)
        else:
            Image.new('L', (4096, 4096), 128).save(source, 'JPEG', progressive=True)
        for command in ('render', 'thumbnail'):
            output = work / 'output.png'
            request = work / 'request.json'
            spec = ({'version': 1, 'output': {'filePath': str(output), 'format': 'png'},
                     'workDir': str(work), 'drawCommands': [{'type': 'image', 'filePath': str(source),
                     'left': 0, 'top': 0, 'right': 4096, 'bottom': 4096}]}
                    if command == 'render' else {'inFile': str(source), 'outFile': str(output),
                                                 'maxWidth': 64, 'maxHeight': 64})
            request.write_text(json.dumps(spec))
            stdout = work / 'stdout.log'
            stderr = work / 'stderr.log'
            with stdout.open('wb') as out, stderr.open('wb') as err:
                process = subprocess.Popen([renderer, command, request], stdout=out, stderr=err)
                reached = False
                try:
                    deadline = time.monotonic() + 30
                    while time.monotonic() < deadline and process.poll() is None:
                        try:
                            for fd in Path(f'/proc/{process.pid}/fd').iterdir():
                                try:
                                    name = os.readlink(fd)
                                except OSError:
                                    continue
                                if '/pictsumu-' in name and name.endswith(' (deleted)'):
                                    reached = True
                                    break
                        except FileNotFoundError:
                            break
                        if reached:
                            process.send_signal(signal.SIGTERM)
                            break
                        time.sleep(0.001)
                    status = process.wait(timeout=20)
                finally:
                    if process.poll() is None:
                        process.kill()
                        process.wait()
            text = stdout.read_text(errors='replace')
            errors = stderr.read_text(errors='replace')
            assert reached, f'{command}: coefficient file not observed: {errors}'
            assert status != 0, f'{command}: completed instead of cancelling'
            assert 'cancelled' in errors.lower(), f'{command}: {errors}'
            assert not output.exists(), f'{command}: published an output'
            assert not any(line.startswith(('RESULT ', 'PROGRESS ')) for line in text.splitlines()), text
            assert sorted(p.name for p in work.iterdir()) == [source.name, 'request.json', 'stderr.log', 'stdout.log']
            print(f'{command}: decoder scratch file observed, cancellation and cleanup OK', flush=True)


if __name__ == '__main__':
    main()
