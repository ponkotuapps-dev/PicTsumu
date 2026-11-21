#!/usr/bin/env python3
"""Exercise the Windows CLI under a caller-configured isolated Wine prefix."""
import os
import json
import subprocess
import tempfile
from pathlib import Path
from PIL import Image, ImageOps

root = Path(__file__).resolve().parents[2]
wine = os.environ["PICTSUMU_WINE"]
exe = root / "renderer/target/x86_64-pc-windows-gnu/debug/pictsumu-renderer-cli.exe"

def windows_path(path):
    return "Z:" + str(path.resolve()).replace("/", "\\")

def run(*args, check=True):
    return subprocess.run([wine, str(exe), *map(str, args)], capture_output=True, check=check)

with tempfile.TemporaryDirectory(prefix="pictsumu-wine-test-") as directory:
    base = Path(directory)
    work = base / "作業-😀"
    work.mkdir()
    original = Image.new("RGBA", (71, 53))
    original.putdata([((x * 11) % 256, (y * 17) % 256, (x * 7 + y * 5) % 256, (x * 3 + y * 7) % 256)
                      for y in range(53) for x in range(71)])
    png = base / "入力-😀.png"
    exif = Image.Exif()
    exif[274] = 6
    original.save(png, exif=exif)
    thumbnail = base / "サムネイル.webp"
    thumbnail_request = base / "サムネイル要求.json"
    thumbnail_request.write_text(json.dumps(dict(inFile=windows_path(png), outFile=windows_path(thumbnail),
        maxWidth=256, maxHeight=256), ensure_ascii=False), encoding="utf-8")
    lines = run("thumbnail", windows_path(thumbnail_request)).stdout.splitlines()
    result_line = next(line for line in lines if line.startswith(b"RESULT "))
    info = json.loads(result_line.removeprefix(b"RESULT "))
    assert info == dict(sourceWidth=53, sourceHeight=71, thumbnailWidth=53, thumbnailHeight=71)
    assert thumbnail.read_bytes()[:4] == b"RIFF" and thumbnail.read_bytes()[8:12] == b"WEBP"
    # Exercise positioned drawing with real EXIF orientation.
    scene_input = base / '場面入力.png'
    small = Image.new('RGBA', (2, 2))
    small.putdata([(255,0,0,128), (0,255,0,255), (0,0,255,255), (255,255,0,255)])
    small.save(scene_input, exif=exif)
    draw_out = base / 'draw出力.png'
    draw_request = base / 'draw要求.json'
    draw_request.write_text(json.dumps(dict(version=1, output=dict(filePath=windows_path(draw_out), format='png'),
        workDir=windows_path(work),
        drawCommands=[dict(type='image', filePath=windows_path(scene_input), left=0, top=0, right=2, bottom=2)]), ensure_ascii=False), encoding='utf-8')
    draw_result = run('render', windows_path(draw_request))
    assert draw_result.stdout.splitlines() == [b'Render started',
                                                b'PROGRESS 1 2', b'PROGRESS 2 2', b'Render completed']
    with Image.open(draw_out) as result, Image.open(scene_input) as source:
        assert list(result.convert('RGBA').getdata()) == list(ImageOps.exif_transpose(source).convert('RGBA').getdata())
    stroke_out = base / '枠出力.png'
    draw_request.write_text(json.dumps(dict(version=1, output=dict(filePath=windows_path(stroke_out), format='png'),
        workDir=windows_path(work),
        drawCommands=[dict(type='rectStroke', color='#80FF0000', left=0, top=0, right=3, bottom=2,
                           strokeTop=1, strokeBottom=0, strokeLeft=1, strokeRight=1)]), ensure_ascii=False), encoding='utf-8')
    run('render', windows_path(draw_request))
    with Image.open(stroke_out) as result:
        assert list(result.convert('RGBA').getdata()) == [(255,0,0,128)]*4 + [(0,0,0,0),(255,0,0,128)]

print('Windows CLI: thumbnail and rendering OK')
