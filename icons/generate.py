#!/usr/bin/env python3
"""Render icons from the canonical SVG layers; requires Inkscape."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent
SVG = 'http://www.w3.org/2000/svg'
ET.register_namespace('', SVG)


def compose(rounded):
    root = ET.Element(f'{{{SVG}}}svg', {'viewBox': '18 18 72 72', 'width': '72', 'height': '72'})
    group = ET.SubElement(root, f'{{{SVG}}}g')
    if rounded:
        defs = ET.SubElement(root, f'{{{SVG}}}defs')
        clip = ET.SubElement(defs, f'{{{SVG}}}clipPath', {'id': 'corners', 'clipPathUnits': 'userSpaceOnUse'})
        ET.SubElement(clip, f'{{{SVG}}}rect', {'x': '18', 'y': '18', 'width': '72', 'height': '72', 'rx': '14.4'})
        group.set('clip-path', 'url(#corners)')
    for filename in ('background.svg', 'foreground.svg'):
        source = ET.parse(ROOT / filename).getroot()
        if source.get('viewBox') != '0 0 108 108':
            raise ValueError(f'{filename}: expected viewBox 0 0 108 108')
        for child in source:
            if child.tag not in (f'{{{SVG}}}title', f'{{{SVG}}}desc'):
                group.append(child)
    return ET.tostring(root, encoding='unicode')


def main():
    outputs = [('play-store.png', 512, False), ('marketing-1024.png', 1024, True)]
    outputs += [(f'legacy/mipmap-{density}/ic_launcher.png', size, True) for density, size in (
        ('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192),
    )]
    outdir = ROOT / 'generated'
    with TemporaryDirectory(prefix='pictsumu-icon-') as temp:
        tempdir = Path(temp)
        config = tempdir / 'config'
        config.mkdir()
        env = dict(os.environ, XDG_CONFIG_HOME=str(config))
        for rounded in (False, True):
            svg = tempdir / ('rounded.svg' if rounded else 'square.svg')
            svg.write_text(compose(rounded), encoding='utf-8')
            for name, size, use_rounded in outputs:
                if use_rounded != rounded:
                    continue
                dest = outdir / name
                dest.parent.mkdir(parents=True, exist_ok=True)
                subprocess.run(['inkscape', str(svg), f'--export-filename={dest}',
                                f'--export-width={size}', f'--export-height={size}'],
                               env=env, check=True)
                print(dest.relative_to(ROOT), f'{size}x{size}')


if __name__ == '__main__':
    main()
