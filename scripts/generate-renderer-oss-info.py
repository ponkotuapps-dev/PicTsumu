#!/usr/bin/env python3
"""Generate renderer dependency catalogues from Cargo and installed native metadata."""
import argparse
import json
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent
RENDERER = ROOT / 'renderer'


def command(*args):
    return subprocess.check_output(args, cwd=ROOT, text=True)


def cargo_packages(target, root, license_root=None):
    data = json.loads(command('cargo', 'metadata', '--locked', '--format-version', '1',
                              '--manifest-path', str(RENDERER / 'Cargo.toml'), '--filter-platform', target))
    packages = {p['id']: p for p in data['packages']}
    nodes = {n['id']: n for n in data['resolve']['nodes']}
    roots = [p['id'] for p in data['packages'] if p['name'] == root and p['source'] is None]
    if len(roots) != 1:
        raise ValueError(f'Cannot identify workspace package {root}')
    visited = set()
    def visit(identifier):
        if identifier in visited:
            return
        visited.add(identifier)
        for dep in nodes[identifier]['deps']:
            pkg = packages[dep['pkg']]
            if any(t['kind'] == ['proc-macro'] for t in pkg['targets']):
                continue
            if any(k['kind'] is None for k in dep['dep_kinds']):
                visit(dep['pkg'])
    visit(roots[0])
    result = []
    for identifier in visited:
        pkg = packages[identifier]
        if pkg['source'] is None:
            continue
        package_dir = Path(pkg['manifest_path']).parent
        notices = {path for path in package_dir.iterdir()
                   if path.is_file() and path.name.upper().startswith(
                       ('LICENSE', 'LICENCE', 'COPYING', 'NOTICE', 'COPYRIGHT'))}
        if pkg['license_file']:
            notices.add(package_dir / pkg['license_file'])
        if not notices:
            raise ValueError(f"No license files in {package_dir}")
        # Keep the existing standalone files on Windows as well as the in-app texts.
        if license_root is not None:
            destination = license_root / f"{pkg['name']}-{pkg['version']}"
            destination.mkdir(parents=True, exist_ok=True)
            for path in sorted(notices):
                shutil.copyfile(path, destination / path.name)
        notice = '\n\n'.join(path.name + '\n' + path.read_text(encoding='utf-8') for path in sorted(notices))
        license_name = pkg.get('license')
        result.append({'title': pkg['name'], 'version': pkg['version'], 'name': pkg['name'],
                       'notice': notice, 'description': pkg.get('description'), 'url': pkg.get('homepage') or pkg.get('repository'),
                       'licenses': [{'name': license_name, 'url': None}] if license_name else []})
    return result


def vcpkg_packages(triplet):
    root = Path(os.environ.get('VCPKG_ROOT', str(ROOT / 'vcpkg')))
    status = root / 'installed/vcpkg/status'
    if not status.is_file():
        raise ValueError(f'vcpkg installation metadata not found: {status}')
    records = {}
    for block in status.read_text(encoding='utf-8').split('\n\n'):
        fields = dict(line.split(': ', 1) for line in block.splitlines() if ': ' in line and not line.startswith(' '))
        if fields.get('Architecture') == triplet and fields.get('Status') == 'install ok installed' and 'Feature' not in fields:
            records[fields['Package']] = fields
    todo = ['libpng', 'libjpeg-turbo', 'libwebp', 'freetype']
    visited = set()
    result = []
    while todo:
        name = todo.pop()
        if name in visited:
            continue
        visited.add(name)
        if name not in records:
            raise ValueError(f'{name}:{triplet} is not installed')
        record = records[name]
        for dep in record.get('Depends', '').split(', '):
            dep = dep.split('[', 1)[0]
            if dep and ':' not in dep and dep != name and not dep.startswith('vcpkg-'):
                todo.append(dep)
        spdx_file = root / 'installed' / triplet / 'share' / name / 'vcpkg.spdx.json'
        data = json.loads(spdx_file.read_text(encoding='utf-8'))
        info = next(x for x in data['packages'] if x.get('name') == name)
        license_name = info.get('licenseConcluded')
        notice = (spdx_file.parent / 'copyright').read_text(encoding='utf-8')
        if not notice.strip():
            raise ValueError(f'Empty vcpkg notice for {name}:{triplet}')
        result.append({'title': name, 'version': info.get('versionInfo') or record['Version'], 'name': name,
                       'notice': notice, 'description': record.get('Description'), 'url': info.get('homepage'),
                       'licenses': [{'name': license_name, 'url': None}] if license_name and license_name != 'NOASSERTION' else []})
    return result


def linux_packages(binary):
    text = command('ldd', str(binary))
    libs = re.findall(r'(?:=>\s+)?(/(?:usr/)?lib\S+)', text)
    if 'not found' in text:
        raise ValueError('Some renderer libraries are not installed')
    result = {}
    for lib in libs:
        path = Path(lib)
        if str(path).startswith("/lib64/"):
            continue
        # Debian's usr-merge records paths under /usr/lib, while ldd can print /lib.
        candidate = '/usr' + str(path) if str(path).startswith('/lib/') else str(path)
        try:
            owner = command('dpkg-query', '-S', candidate).split(': ', 1)[0].split(', ')[0]
            fields = command('dpkg-query', '-W', '-f=${Package}\t${Version}\t${Homepage}\n', owner).strip().split('\t')
            name, version = fields[:2]
            homepage = fields[2] if len(fields) > 2 else None
            copyright_path = Path('/usr/share/doc') / name / 'copyright'
            copyright_text = copyright_path.read_text(errors='replace') if copyright_path.is_file() else ''
            match = next((re.search(r'(?m)^License: ([^\n]+)', stanza) for stanza in copyright_text.split('\n\n') if re.search(r'(?m)^Files: \*$', stanza)), None)
            license_name = match.group(1).strip() if match else None
            result[name] = {'title': name, 'version': version, 'name': name, 'description': None,
                            'url': homepage, 'licenses': [{'name': license_name, 'url': None}] if license_name else []}
        except subprocess.CalledProcessError as exc:
            raise ValueError(f'Cannot find installed Debian package for {candidate}') from exc
    if not result:
        raise ValueError(f'No shared libraries found in {binary}')
    return list(result.values())


def unique(items):
    result = {}
    for item in items:
        key = (item['title'], item['version'])
        result[key] = item
    return sorted(result.values(), key=lambda x: (x['title'].lower(), x['version']))


def write_catalogue(dest, entries):
    dest.write_text(json.dumps({'schemaVersion': 1, 'dependencies': unique(entries)}, ensure_ascii=False, indent=2) + '\n',
                    encoding='utf-8')
    print(f'{dest}: {len(unique(entries))} entries')


def write_windows_desktop(destination, mingw, host):
    if platform.system() != 'Windows' or host != 'x86_64-pc-windows-gnu':
        raise ValueError('Windows desktop metadata requires the x64 Windows GNU build environment')
    triplet = 'x64-mingw-static'
    vcpkg = Path(os.environ.get('VCPKG_ROOT', str(ROOT / 'vcpkg'))) / 'installed' / triplet
    ports = {'libpng', 'libjpeg-turbo', 'libwebp', 'freetype'}
    native = [entry for entry in vcpkg_packages(triplet) if entry['title'] in ports]
    licenses = {name: vcpkg / 'share' / name / 'copyright' for name in sorted(ports)}
    # Sharpyuv is provided by libwebp. The Windows build links MinGW's libz.a.
    if not (mingw / 'lib/libz.a').is_file():
        raise ValueError(f'MinGW libz.a not found under {mingw}')
    header = (mingw / 'include/zlib.h').read_text(encoding='utf-8')
    version = re.search(r'^#define\s+ZLIB_VERSION\s+"([^"]+)"', header, re.MULTILINE)
    if version is None:
        raise ValueError(f'Cannot determine zlib version under {mingw}')
    native.append({'title': 'zlib', 'version': version.group(1), 'name': 'zlib', 'description': None,
                   'url': 'https://zlib.net/', 'licenses': [{'name': 'Zlib', 'url': None}]})
    licenses['zlib'] = mingw / 'share/licenses/zlib/LICENSE'
    native[-1]['notice'] = licenses['zlib'].read_text(encoding='utf-8')
    for source in licenses.values():
        if not source.is_file():
            raise ValueError(f'Native license file not found: {source}')
    license_dir = destination / 'renderer-licenses'
    license_dir.mkdir(parents=True, exist_ok=True)
    for name, source in licenses.items():
        shutil.copyfile(source, license_dir / f'{name}.txt')
    for package, names in {
        'libgcc': ('COPYING3', 'COPYING.RUNTIME'),
        'crt': ('COPYING', 'COPYING.MinGW-w64.txt', 'COPYING.MinGW-w64-runtime.txt'),
    }.items():
        for name in names:
            source = mingw / 'share/licenses' / package / name
            shutil.copyfile(source, license_dir / f'{package}-{name}.txt')
    rust = cargo_packages(host, 'pictsumu-renderer-cli', license_dir / 'rust')
    write_catalogue(destination / 'rust-dependencies.json', rust)
    write_catalogue(destination / 'native-dependencies.json', native)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--target', required=True, choices=('android', 'android-arm64', 'linux', 'windows'))
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--linux-renderer', type=Path)
    args = parser.parse_args()
    destination = args.output
    destination.mkdir(parents=True, exist_ok=True)
    if args.target.startswith('android'):
        targets = [('aarch64-linux-android', 'arm64-android')]
        if args.target == 'android':
            targets.append(('x86_64-linux-android', 'x64-android'))
        rust = [pkg for target, _ in targets for pkg in cargo_packages(target, 'pictsumu-renderer-android')]
        native = [pkg for _, triplet in targets for pkg in vcpkg_packages(triplet)]
        write_catalogue(destination / 'rust_dependencies.json', rust)
        write_catalogue(destination / 'native_dependencies.json', native)
        return
    host = command('rustc', '-vV').split('host: ', 1)[1].splitlines()[0]
    if args.target == 'windows':
        compiler = shutil.which('x86_64-w64-mingw32-gcc')
        if not compiler:
            raise ValueError('Cannot locate MinGW x64 GCC on PATH for renderer OSS metadata')
        write_windows_desktop(destination, Path(compiler).resolve().parents[1], host)
    else:
        if not args.linux_renderer:
            parser.error('--linux-renderer is required for Linux')
        write_catalogue(destination / 'rust-dependencies.json', cargo_packages(host, 'pictsumu-renderer-cli'))
        write_catalogue(destination / 'native-dependencies.json', linux_packages(args.linux_renderer))


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        print(f'Renderer OSS metadata generation failed: {exc}', file=sys.stderr)
        sys.exit(1)
