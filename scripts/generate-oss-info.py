#!/usr/bin/env python3
"""Generate OSS metadata for the resolved runtime modules supplied by Gradle."""
from __future__ import annotations

import argparse
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import re
import sys
import tempfile
import threading
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent.parent
CACHE = ROOT / "cache" / "oss-poms"
TTL = 3600
REPOSITORIES = ("https://dl.google.com/dl/android/maven2/", "https://repo.maven.apache.org/maven2/")
PROPERTY = re.compile(r"\$\{([^}]+)}")


def dependencies(report: str) -> set[tuple[str, str, str]]:
    result = set()
    for line in report.splitlines():
        parts = line.split(":")
        if len(parts) != 3 or not all(parts):
            raise ValueError(f"Invalid Gradle module: {line}")
        result.add(tuple(parts))
    if not result:
        raise ValueError("Gradle reported no external dependencies")
    return result


class PomReader:
    def __init__(self, cache: Path = CACHE, repositories=REPOSITORIES, *, offline=False):
        self.offline = offline
        self.cache = cache
        self.repositories = repositories
        self.lock = threading.RLock()
        self.urls: dict[str, threading.Lock] = {}
        self.models = {}

    def fetch(self, url: str) -> str | None:
        with self.lock:
            lock = self.urls.setdefault(url, threading.Lock())
        with lock:
            path = self.cache / (hashlib.sha256(url.encode()).hexdigest() + ".json")
            try:
                if self.offline or time.time() - path.stat().st_mtime < TTL:
                    cached = json.loads(path.read_text(encoding="utf-8"))
                    if cached["url"] == url:
                        return cached["body"]
            except (OSError, ValueError, KeyError):
                pass
            if self.offline:
                raise RuntimeError(f"POM cache miss in offline mode: {url}")
            try:
                request = Request(url, headers={"User-Agent": "PicTsumu-oss-info/1"})
                with urlopen(request, timeout=30) as response:
                    body = response.read().decode("utf-8")
            except HTTPError as exc:
                if exc.code != 404:
                    raise RuntimeError(f"Cannot retrieve {url}: {exc}") from exc
                body = None
            except (OSError, URLError) as exc:
                raise RuntimeError(f"Cannot retrieve {url}: {exc}") from exc
            self.cache.mkdir(parents=True, exist_ok=True)
            atomic_write(path, json.dumps({"url": url, "body": body}, ensure_ascii=False))
            return body

    def model(self, coordinate: tuple[str, str, str], ancestors=()):
        with self.lock:
            if coordinate in self.models:
                return self.models[coordinate]
        if coordinate in ancestors or len(ancestors) >= 20:
            raise ValueError(f"Cyclic or excessively deep POM inheritance: {coordinate}")
        group, artifact, version = coordinate
        path = f"{group.replace('.', '/')}/{artifact}/{version}/{artifact}-{version}.pom"
        for repo in self.repositories:
            url = repo + path
            content = self.fetch(url)
            if content is not None:
                break
        else:
            raise ValueError(f"POM not found for {':'.join(coordinate)}")
        try:
            root = ET.fromstring(content)
        except ET.ParseError as exc:
            raise ValueError(f"Invalid POM at {url}: {exc}") from exc
        def child(node, name):
            return next((x for x in node if x.tag.split('}')[-1] == name), None)
        def value(node, name):
            element = child(node, name)
            return element.text.strip() if element is not None and element.text else None
        parent_node = child(root, "parent")
        parent = None
        if parent_node is not None:
            parent_coord = tuple(value(parent_node, n) for n in ("groupId", "artifactId", "version"))
            if not all(parent_coord) or any("${" in x for x in parent_coord):
                raise ValueError(f"Unresolved parent POM in {url}: {parent_coord}")
            parent = self.model(parent_coord, ancestors + (coordinate,))
        props = dict(parent["_properties"]) if parent else {}
        properties_node = child(root, "properties")
        if properties_node is not None:
            props.update({p.tag.split('}')[-1]: (p.text or '').strip() for p in properties_node})
        props.update({"project.groupId": group, "pom.groupId": group, "project.artifactId": artifact,
                      "pom.artifactId": artifact, "project.version": version, "pom.version": version})
        def expand(text):
            if text is None:
                return None
            for _ in range(20):
                new = PROPERTY.sub(lambda m: props.get(m.group(1), m.group(0)), text)
                if new == text:
                    return text
                text = new
            return text
        licenses_node = child(root, "licenses")
        licenses = []
        if licenses_node is not None:
            for license_node in licenses_node:
                if license_node.tag.split('}')[-1] == 'license':
                    licenses.append({"name": expand(value(license_node, "name")), "url": expand(value(license_node, "url"))})
        if not licenses and parent:
            licenses = parent["licenses"]
        model = {"group": group, "artifact": artifact, "version": version,
                 "name": expand(value(root, "name")), "description": expand(value(root, "description")),
                 "url": expand(value(root, "url")), "licenses": licenses,
                 "_properties": props}
        with self.lock:
            self.models[coordinate] = model
        return model


def atomic_write(path: Path, content: str):
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, temp = tempfile.mkstemp(prefix=".oss-", dir=path.parent)
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as out:
            out.write(content)
        os.replace(temp, path)
    finally:
        if os.path.exists(temp):
            os.unlink(temp)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--coordinates", type=Path, required=True)
    parser.add_argument("--configuration", required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    all_coords = sorted(dependencies(args.coordinates.read_text(encoding="utf-8")))
    print(f"Reading {len(all_coords)} POMs (one-hour URL cache)", file=sys.stderr, flush=True)
    reader = PomReader(offline=args.offline)
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        models = dict(zip(all_coords, pool.map(reader.model, all_coords)))
    entries = [
        {"title": f"{c[0]}:{c[1]}", **{k: v for k, v in models[c].items() if not k.startswith('_')}}
        for c in all_coords
    ]
    missing = sum(not e['licenses'] for e in entries)
    output = {"schemaVersion": 1, "configuration": args.configuration, "dependencies": entries}
    atomic_write(args.output, json.dumps(output, ensure_ascii=False, indent=2) + "\n")
    print(f"{args.output}: {len(entries)} dependencies, {missing} without POM license metadata")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, RuntimeError) as exc:
        sys.exit(f"OSS metadata generation failed: {exc}")
