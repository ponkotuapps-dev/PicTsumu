#!/usr/bin/env python3
"""Generate runtime Maven dependency metadata without Gradle plugins."""
from __future__ import annotations

import argparse
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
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
TARGETS = {
    "appAndroid": ("releaseRuntimeClasspath", "appAndroid/src/main/res/raw/gradle_dependencies.json"),
    "appJvm": ("runtimeClasspath", "appJvm/src/main/resources/gradle-dependencies.json"),
    "cliJvm": ("runtimeClasspath", "cliJvm/src/main/resources/gradle-dependencies.json"),
}
EDGE = re.compile(r"^\s*[| ]*[+\\]--- (.+)$")
COORD = re.compile(r"^([^:\s]+):([^:\s]+)(?::(.+))?$")
PROPERTY = re.compile(r"\$\{([^}]+)}")


def dependencies(report: str) -> set[tuple[str, str, str]]:
    result = set()
    for line in report.splitlines():
        match = EDGE.match(line)
        if not match:
            continue
        item = match.group(1)
        if " FAILED" in item or " (n)" in item:
            raise ValueError(f"Unresolved dependency: {item}")
        if " (c)" in item or item.startswith("project "):
            continue
        item = re.sub(r" \([^)]*\)", "", item)
        parts = item.split(" -> ")
        original = COORD.fullmatch(parts[0])
        if not original:
            raise ValueError(f"Unrecognized dependency: {item}")
        group, artifact, version = original.groups()
        if len(parts) == 2:
            if ":" in parts[1]:
                resolved = COORD.fullmatch(parts[1])
                if not resolved:
                    raise ValueError(f"Unrecognized replacement: {item}")
                group, artifact, version = resolved.groups()
            else:
                version = parts[1]
        if not version or len(parts) > 2:
            raise ValueError(f"Missing resolved version: {item}")
        result.add((group, artifact, version))
    if not result:
        raise ValueError("Gradle report contains no external dependencies")
    return result


class PomReader:
    def __init__(self, cache: Path = CACHE, repositories=REPOSITORIES):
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
                if time.time() - path.stat().st_mtime < TTL:
                    cached = json.loads(path.read_text(encoding="utf-8"))
                    if cached["url"] == url:
                        return cached["body"]
            except (OSError, ValueError, KeyError):
                pass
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
    parser.add_argument("--offline-gradle", action="store_true", help="Resolve Gradle reports using its existing cache")
    parser.add_argument("--target", choices=TARGETS, help="Generate metadata for one product only")
    parser.add_argument("--output", type=Path, help="Write the selected product's JSON to this path")
    args = parser.parse_args()
    if args.output is not None and args.target is None:
        parser.error("--output requires --target")
    targets = {args.target: TARGETS[args.target]} if args.target else TARGETS
    resolved = {}
    for target, (configuration, _) in targets.items():
        command = [str(ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")), "--console=plain", "--quiet"]
        if args.offline_gradle:
            command.append("--offline")
        command.extend([f":{target}:dependencies", "--configuration", configuration])
        print(f"Resolving {target} {configuration}", file=sys.stderr, flush=True)
        report = subprocess.run(command, cwd=ROOT, text=True, capture_output=True, check=True)
        resolved[target] = dependencies(report.stdout)
    all_coords = sorted(set.union(*resolved.values()))
    print(f"Reading {len(all_coords)} POMs (one-hour URL cache)", file=sys.stderr, flush=True)
    reader = PomReader()
    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as pool:
        models = dict(zip(all_coords, pool.map(reader.model, all_coords)))
    for target, (configuration, destination) in targets.items():
        entries = [
            {"title": f"{c[0]}:{c[1]}", **{k: v for k, v in models[c].items() if not k.startswith('_')}}
            for c in sorted(resolved[target])
        ]
        missing = sum(not e['licenses'] for e in entries)
        output = {"schemaVersion": 1, "configuration": configuration, "dependencies": entries}
        path = args.output if args.output is not None else ROOT / destination
        atomic_write(path, json.dumps(output, ensure_ascii=False, indent=2) + "\n")
        print(f"{path}: {len(entries)} dependencies, {missing} without POM license metadata")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, RuntimeError, subprocess.CalledProcessError) as exc:
        if isinstance(exc, subprocess.CalledProcessError) and exc.stderr:
            print(exc.stderr, file=sys.stderr)
        print(f"OSS metadata generation failed: {exc}", file=sys.stderr)
        sys.exit(1)
