#!/usr/bin/env python3
"""Detect case-insensitive collisions among tracked Git paths and directories.

Run by .github/workflows/path-collisions.yml on push and pull requests to
prevent paths that collide on Windows. Developers can also run it locally
from the repository root; it checks the Git index, so stage changes first.
This is not installed or invoked as a Git hook.
"""
import subprocess
import sys
import unicodedata


def collisions(paths):
    # Compare every prefix too: Foo/a and foo/b collide as directories.
    groups = {}
    for path in paths:
        parts = path.split('/')
        for end in range(1, len(parts) + 1):
            prefix = '/'.join(parts[:end])
            key = unicodedata.normalize('NFC', prefix).casefold()
            groups.setdefault(key, set()).add(prefix)
    return [sorted(group) for group in groups.values() if len(group) > 1]


def main():
    result = subprocess.run(['git', 'ls-files', '-z', '--cached'], check=True, stdout=subprocess.PIPE)
    paths = [p.decode('utf-8', errors='surrogateescape') for p in result.stdout.split(b'\0') if p]
    found = collisions(paths)
    for group in found:
        print('Case-insensitive path collision:', file=sys.stderr)
        for path in group:
            print(f'  {path!r}', file=sys.stderr)
    if found:
        return 1
    print('No case-insensitive tracked path collisions found.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
