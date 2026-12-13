"""Check local distribution archives before contacting R2."""
import json
import re
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

BLOCK = 1024 * 1024


def load_words(path):
    text = path.read_text(encoding="utf-8-sig")
    try:
        import json5
    except ImportError:
        # Keep ordinary string lists with comments and a trailing comma usable
        # without third-party modules. Never silently ignore unfamiliar syntax.
        tokens = r'"(?:[^"\\]|\\.)*"|//[^\r\n]*|/\*[\s\S]*?\*/'
        plain = re.sub(tokens, lambda m: " " if m[0].startswith("/") else m[0], text)
        try:
            words = json.loads(re.sub(r",\s*\]\s*\Z", "]", plain))
        except ValueError as error:
            raise ValueError(f"{path}: check syntax or install Python json5: {error}") from error
    else:
        words = json5.loads(text)
    if not isinstance(words, list) or not all(isinstance(w, str) and w for w in words):
        raise ValueError(f"{path}: expected an array of non-empty strings")
    return words


def extract(path, kind, target):
    if kind == "deb":
        command = ["dpkg-deb", "--raw-extract", str(path), target]
    else:
        tool = shutil.which("7z") or shutil.which("7zz")
        if not tool:
            raise ValueError("Install 7-Zip and put 7z on PATH to check MSI packages")
        command = [tool, "x", "-t" + kind, "-y", "-o" + target, str(path)]
    subprocess.run(command, check=True, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL)


class PackageCheck:
    def __init__(self, words):
        self.patterns = [(word, word.encode(encoding).lower()) for word in words
                         for encoding in ("utf-8", "utf-16le", "utf-16be")]
        self.overlap = max((len(pattern) - 1 for _, pattern in self.patterns), default=0)
        self.hits = set()

    def scan(self, data, label):
        data = data.lower()
        for word, pattern in self.patterns:
            if pattern in data:
                self.hits.add((label, word))

    def stream(self, source, label):
        tail = b""
        while block := source.read(BLOCK):
            data = tail + block
            self.scan(data, label)
            tail = data[-self.overlap:] if self.overlap else b""

    def archive(self, source, label):
        with zipfile.ZipFile(source) as archive:
            for entry in archive.infolist():
                name = f"{label}!{entry.filename}"
                self.scan(entry.filename.encode(), name)
                if entry.is_dir():
                    continue
                with archive.open(entry) as content:
                    if entry.filename.lower().endswith((".jar", ".apk", ".zip", ".aar")):
                        with tempfile.TemporaryFile() as nested:
                            shutil.copyfileobj(content, nested)
                            nested.seek(0)
                            self.stream(nested, name)
                            self.archive(nested, name)
                    else:
                        self.stream(content, name)

    def file(self, path, label):
        with path.open("rb") as source:
            magic = source.read(4)
            source.seek(0)
            self.stream(source, label)
        suffix = path.suffix.lower()
        if suffix in (".apk", ".jar", ".zip", ".aar") or magic == b"PK\x03\x04":
            self.archive(path, label)
            return
        kind = {".deb": "deb", ".msi": "Compound", ".cab": "Cab"}.get(suffix)
        if magic == b"MSCF":
            kind = "Cab"
        if kind:
            with tempfile.TemporaryDirectory() as target:
                extract(path, kind, target)
                for child in Path(target).rglob("*"):
                    relative = child.relative_to(target).as_posix()
                    name = f"{label}!{relative}"
                    self.scan(relative.encode(), name)
                    if child.is_symlink():
                        self.scan(str(child.readlink()).encode(), name)
                    elif child.is_file():
                        self.file(child, name)

    def check(self, paths):
        for path in paths:
            print("Checking", path.name)
            self.scan(path.name.encode(), path.name)
            self.file(path, path.name)
        if self.hits:
            details = "\n".join(f"  {name}: {word!r}" for name, word in sorted(self.hits))
            raise ValueError(f"Forbidden words found, upload cancelled:\n{details}")
