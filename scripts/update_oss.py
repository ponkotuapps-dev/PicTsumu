"""Check the reviewed OSS files, or regenerate them for review with --write."""
import argparse
from collections import defaultdict
from functools import partial
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory

from scripts import notice_sources, oss_notices

ROOT = notice_sources.ROOT
OSS = ROOT / "oss"


def resolve(project, flags):
    wrapper = "gradlew.bat" if os.name == "nt" else "gradlew"
    subprocess.run([project / wrapper, *flags, "-I", ROOT / "scripts/oss-dependencies.init.gradle",
                    "resolveNoticeInputs"], cwd=project, check=True)
    inputs = project / "build/notice-inputs"
    modules = defaultdict(set)
    for line in (inputs / "coordinates.txt").read_text(encoding="utf-8").splitlines():
        name, version = line.rsplit(":", 1)
        modules[name].add(version)
    return modules, [Path(p) for p in (inputs / "archives.txt").read_text(encoding="utf-8").splitlines()]


def versions_for(rules, modules, vcpkg):
    found = defaultdict(set)
    found["launch4j"].update(modules.get("net.sf.launch4j:launch4j", ()))
    for rule in rules:
        name = rule.get("source")
        if not name:
            continue
        versions = found[name]
        if rule["catalog"] == "gradle":
            for title in rule["titles"]:
                versions.update(modules.get(title, ()))
        else:
            trips = ("arm64-android", "x64-android") if rule["target"] == "android" else ("x64-mingw-static",)
            for trip in trips:
                file = vcpkg / "installed" / trip / "share" / name / "vcpkg.spdx.json"
                if file.is_file():
                    packages = json.loads(file.read_bytes())["packages"]
                    version = next((p["versionInfo"] for p in packages if p["name"] == name), None)
                    if not version:
                        raise ValueError(f"Missing version in {file}")
                    versions.add(version.split("#")[0])
    for name, versions in found.items():
        if not versions:
            versions.update(r["version"] for r in rules if r.get("source") == name and r["catalog"] == "native")
            if versions:
                print(f"{name}: no installed vcpkg metadata, using recorded version {sorted(versions)}")
        if len(versions) != 1 or not re.fullmatch(r"[a-zA-Z0-9][\w.+-]*", next(iter(versions))):
            raise ValueError(f"Review {name}: expected one upstream version, got {sorted(versions)}")
    return {k: next(iter(v)) for k, v in found.items()}


def inventory(project, modules, flags):
    result = defaultdict(set)
    inputs = project / "build/notice-inputs"
    coords = inputs / "runtime.txt"
    coords.write_text("\n".join(f"{k}:{v}" for k in modules if k != "net.sf.launch4j:launch4j"
                               for v in modules[k]), encoding="utf-8")
    catalog = inputs / "gradle.json"
    subprocess.run([sys.executable, ROOT / "scripts/generate-oss-info.py", *flags, "--coordinates", coords,
                    "--configuration", "runtime", "--output", catalog], cwd=ROOT, check=True)
    for entry in json.loads(catalog.read_bytes())["dependencies"]:
        licenses = sorted(" ".join(filter(None, (item["name"], item["url"]))) for item in entry["licenses"])
        result[entry["title"]].add((entry["version"], ", ".join(licenses) or "UNKNOWN"))
    for version in modules.get("net.sf.launch4j:launch4j", ()):
        result["Launch4j"].add((version, "see Launch4j.txt"))
    metadata = subprocess.check_output(["cargo", "metadata", "--locked", "--format-version", "1", *flags],
                                       cwd=project / "renderer")
    for pkg in json.loads(metadata)["packages"]:
        if pkg["source"]:
            result["cargo/" + pkg["name"]].add((pkg["version"], pkg["license"] or "UNKNOWN"))
    return result


def changes(before, after):
    def describe(entries):
        return ", ".join(f"{version} ({license})" for version, license in sorted(entries)) or "—"

    for name in sorted(before.keys() | after.keys()):
        old, new = before.get(name, set()), after.get(name, set())
        if old != new:
            yield f"{name}: {describe(old)} → {describe(new)}"


def regenerate(directory, modules, archives, get, write):
    for name, digest in notice_sources.SOURCES["standardSha256"].items():
        if hashlib.sha256((directory / name).read_bytes()).hexdigest() != digest:
            raise ValueError(f"Review modified standard license: {name}")
    rules = json.loads((directory / "notices.json").read_bytes())
    versions = versions_for(rules, modules, Path(os.environ.get("VCPKG_ROOT", ROOT / "vcpkg")))
    with TemporaryDirectory() as tmp:
        output = Path(tmp)
        deps = notice_sources.render(versions, output, get)
        verified = output / "verified"
        verified.mkdir()
        oss_notices.archive_notices(archives, verified, output / "public_suffix_list.dat")
        if not (verified / "public_suffix_list.dat").exists():
            raise ValueError("Missing OkHttp PublicSuffixDatabase.list in runtime archives")
        for rule in rules:
            if "source" in rule:
                rule["version"] = versions[rule["source"]]
        (output / "notices.json").write_bytes((json.dumps(rules, ensure_ascii=False, indent=2) + "\n").encode())
        changed = []
        for file in sorted(output.iterdir()):
            target = directory / file.name
            if file.is_file() and (not target.exists() or file.read_bytes() != target.read_bytes()):
                changed.append(file.name)
                if write:
                    shutil.copyfile(file, target)
        return changed, deps


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true")
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--baseline", type=Path, help="PR base checkout for dependency comparison")
    args = parser.parse_args()
    flags = ["--offline"] if args.offline else []
    if args.baseline:
        base = args.baseline.resolve()
        before = inventory(base, resolve(base, flags)[0], flags)
    modules, archives = resolve(ROOT, flags)
    current = inventory(ROOT, modules, flags)
    report = ["## OSS review", ""]
    if args.baseline:
        report.extend("    " + line for line in changes(before, current))
    report.extend("    Missing license metadata: " + k for k, v in current.items() if any(l == "UNKNOWN" for _, l in v))
    get = partial(notice_sources.download, offline=args.offline)
    old_deps = None
    skiko = "org.jetbrains.skiko:skiko-awt"
    if args.baseline and before.get(skiko) != current.get(skiko) and len(before.get(skiko, ())) == 1:
        version = next(iter(before[skiko]))[0]
        _, old_deps = notice_sources.skia_project(
            version, lambda path: get("https://raw.githubusercontent.com/" + path).decode().strip())
    changed, deps = regenerate(OSS, modules, archives, get, args.write)
    if old_deps is not None:
        for name in sorted(deps.keys() | old_deps.keys()):
            if old_deps.get(name) != deps.get(name):
                report.append(f"    Skia/{name}: {old_deps.get(name, '—')} → {deps.get(name, '—')}")
    report.append("\nNotices requiring regeneration: " + (", ".join(changed) or "none"))
    print("\n".join(report))
    report.append("\n<details><summary>Skia external dependencies (review when updating Skiko)</summary>\n")
    report.extend(f"    {name}: {url}" for name, url in sorted(deps.items()))
    report.append("\n</details>\n")
    (ROOT / "build/oss-review.md").write_text("\n".join(report), encoding="utf-8")
    if changed and not args.write:
        sys.exit("Run python3 -m scripts.update_oss --write and review git diff -- oss/")


if __name__ == "__main__":
    main()
