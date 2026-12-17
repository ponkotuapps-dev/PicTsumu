"""Attach reviewed notices only to dependencies present in a generated catalogue."""
import argparse
import hashlib
import io
import json
import re
import shutil
import subprocess
import zipfile
from pathlib import Path

OSS = Path(__file__).resolve().parents[1] / "oss"
CATALOGS = ("gradle", "rust", "native")


def read_text(root, name):
    path = (root / name).resolve()
    if not path.is_relative_to(root.resolve()) or not path.is_file():
        raise ValueError(f"Missing or invalid OSS notice: {name}")
    text = path.read_text(encoding="utf-8")
    if not text.strip():
        raise ValueError(f"Empty OSS notice: {name}")
    return text


def supplement(directory, target, catalogs=CATALOGS, root=OSS, docs=Path("/usr/share/doc")):
    platform = "android" if target == "android-arm64" else target
    rules = json.loads((root / "notices.json").read_text(encoding="utf-8"))
    for rule in rules:
        if (rule["catalog"] not in CATALOGS or rule["target"] not in ("linux", "android", "windows", "*")
                or not isinstance(rule["titles"], list) or not rule["titles"] or not rule["license"].strip()
                or not isinstance(rule["texts"], list) or not rule["texts"]):
            raise ValueError(f"Invalid OSS notice: {rule}")
    separator = "_" if platform == "android" else "-"
    for kind in catalogs:
        path = directory / f"{kind}{separator}dependencies.json"
        data = json.loads(path.read_text(encoding="utf-8"))
        changed = False
        for entry in data["dependencies"]:
            title = entry["title"]
            version = entry["version"]
            if kind == "native" and platform in ("android", "windows"):
                version = version.split("#")[0]  # vcpkg port revisions share the upstream version
            matches = [r for r in rules if r["target"] in ("*", platform) and r["catalog"] == kind
                       and title in r["titles"] and r.get("version", version) == version]
            if not matches:
                if any(r["catalog"] == kind and r["target"] in ("*", platform)
                       and title in r["titles"] for r in rules):
                    raise ValueError(f"Review OSS notice for {title} {entry['version']}")
                if platform == "linux" and kind == "native" and (docs / title / "copyright").is_file():
                    entry["notice"] = read_text(docs, f"{title}/copyright")
                    changed = True
                continue
            if len(matches) != 1:
                raise ValueError(f"Ambiguous OSS notices for {kind}/{title}")
            rule = matches[0]
            texts = [read_text(root, name) for name in rule["texts"]]
            if rule.get("packageCopyright"):
                if platform != "linux" or kind != "native":
                    raise ValueError(f"Not a Linux system package: {title}")
                texts.append(read_text(docs, f"{title}/copyright"))
            if not entry["licenses"]:
                entry["licenses"] = [{"name": rule["license"], "url": None}]
            if entry.get("notice"):
                texts.append(entry["notice"])
            entry["notice"] = "\n\n".join(texts)
            changed = True
        if changed:
            path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def archive_notices(archives, output, source_file=OSS / "public_suffix_list.dat"):
    """Keep upstream attributions even when R8, ProGuard or a fat JAR drops duplicate paths."""
    documents = {}
    suffix_lists = set()

    def scan(archive, label):
        for item in archive.infolist():
            if item.is_dir():
                continue
            name = item.filename
            if name.endswith("/PublicSuffixDatabase.list"):
                suffix_lists.add(hashlib.sha256(archive.read(item)).digest())
            elif name == "classes.jar" or (name.startswith("libs/") and name.endswith(".jar")):
                with zipfile.ZipFile(io.BytesIO(archive.read(item))) as nested:
                    scan(nested, label + "/" + name)
            elif re.fullmatch(r"(?:NOTICE|LICENSE|LICENCE|COPYING|COPYRIGHT|THIRD[-_]PARTY)(?:[._-].*)?",
                              Path(name).name, re.I) and not name.endswith(".class"):
                text = archive.read(item).decode("utf-8-sig").strip()
                if text:
                    documents.setdefault(text, []).append(label + "/" + name)

    for path in archives:
        if path.suffix.lower() in (".jar", ".aar"):
            with zipfile.ZipFile(path) as archive:
                scan(archive, path.name)
    if suffix_lists:
        source = source_file.read_bytes()
        rules = sorted({line for line in source.splitlines() if line.strip() and not line.startswith(b"//")})
        digest = hashlib.sha256()
        for exception in (False, True):
            block = b"".join(r[int(exception):] + b"\n" for r in rules if r.startswith(b"!") == exception)
            digest.update(len(block).to_bytes(4, "big") + block)
        if suffix_lists != {digest.digest()}:
            raise ValueError("Update the Public Suffix List source to match OkHttp")
        (output / "public_suffix_list.dat").write_bytes(source)
    return "\n\n".join("\n".join(sorted(labels)) + "\n\n" + text for text, labels in documents.items())


def bundle(directory, output, rust, archives, ndk=None, jdk=None):
    """Keep large original documents off the UI thread and outside Android's resource shrinker."""
    output.mkdir(parents=True, exist_ok=True)
    extra = []
    location = "assets/oss/" if ndk else "oss/"

    def entry(title, version, license_name, notice):
        extra.append({"title": title, "version": version, "licenses": [{"name": license_name}],
                      "notice": notice})

    def copy(source, name):
        if not source.is_file() or not source.stat().st_size:
            raise ValueError(f"Missing OSS document: {source}")
        shutil.copyfile(source, output / name)

    copy(OSS.parent / "LICENSE.md", "PicTsumu.md")
    copy(OSS.parent / "gui/src/commonMain/composeResources/files/material-symbols-license.txt", "Apache-2.0.txt")
    entry("PicTsumu", "", "PicTsumu", read_text(output, "PicTsumu.md"))
    entry("Apache License", "2.0", "Apache-2.0", read_text(output, "Apache-2.0.txt"))

    rust_doc = "COPYRIGHT-library.html"
    copy(rust / "share/doc/rust" / rust_doc, rust_doc)
    rust_version = subprocess.check_output(["rustc", "--version"], text=True).strip()
    entry("Rust Standard Library", rust_version, "Apache-2.0 OR MIT",
          f"Copyright and third-party notices: {location}{rust_doc} (ZIP)")

    notices = archive_notices(archives, output)
    if notices:
        entry("JVM / Android", "", "Third-party notices", notices)
    catalog = "gradle_dependencies.json" if ndk else "gradle-dependencies.json"
    dependencies = json.loads(read_text(directory, catalog))["dependencies"]
    okhttp = {"com.squareup.okhttp3:okhttp-jvm", "com.squareup.okhttp3:okhttp-android"}
    if any(d["title"] in okhttp for d in dependencies) and not (output / "public_suffix_list.dat").is_file():
        raise ValueError("OkHttp PublicSuffixDatabase.list missing from the resolved application archives")
    if ndk:
        for name in ("NOTICE", "NOTICE.toolchain"):
            copy(ndk / name, "NDK-" + name)
        version = next(line.split("=", 1)[1].strip() for line in read_text(ndk, "source.properties").splitlines()
                       if line.startswith("Pkg.Revision"))
        entry("Android NDK", version, "Android NDK notices",
              f"NDK and toolchain notices: {location}NDK-NOTICE, {location}NDK-NOTICE.toolchain (ZIP)")
    if not jdk and (directory / "renderer-licenses").is_dir():
        notice = read_text(OSS, "Launch4j.txt")
        version = notice.splitlines()[0].removeprefix("Launch4j ")
        entry("Launch4j", version, "Launch4j header and MinGW notices", notice)
    if jdk:
        release = dict(line.split("=", 1) for line in read_text(jdk, "release").splitlines() if "=" in line)
        version = release["JAVA_VERSION"].strip('"')
        notice = "Java runtime licenses: runtime/legal/ (Windows), lib/runtime/legal/ (Linux)"
        license_name = "See runtime/legal"
        if "Zulu" in release.get("IMPLEMENTOR_VERSION", ""):
            license_name = "OpenJDK — GPL-2.0 with Classpath Exception"
            offer = read_text(jdk, "readme.txt")
            if "source code" not in " ".join(offer.lower().split()) or "azul_openjdk@azul.com" not in offer.lower():
                raise ValueError("Check the source offer in this Zulu JDK's readme.txt")
            notice += "\n\n" + offer
        entry("Java runtime", version, license_name, notice)
    name = "other_notices.json" if ndk else "other-notices.json"
    (directory / name).write_text(json.dumps({"schemaVersion": 1, "dependencies": extra},
                                             ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def verify_archive(path, generated, assets=None):
    """Check the actual ProGuard/R8 output. Android raw resource names may be shortened."""
    with zipfile.ZipFile(path) as archive:
        resources = {}
        if assets:
            for item in archive.infolist():
                if item.filename.startswith("res/") and item.filename.endswith(".json"):
                    resources.setdefault(item.file_size, []).append(item)
        for name in ("gradle-dependencies", "native-dependencies", "rust-dependencies", "other-notices"):
            if assets:
                raw = generated / "raw" / (name.replace("-", "_") + ".json")
                expected = raw.read_bytes()
                if not any(archive.read(item) == expected for item in resources.get(len(expected), [])):
                    raise ValueError(f"{path}: missing or changed {raw.name}")
            elif archive.read(name + ".json") != (generated / (name + ".json")).read_bytes():
                raise ValueError(f"{path}: changed {name}")
        for source in (assets or generated).rglob("*"):
            if source.is_file() and source.suffix != ".json":
                key = ("assets/" if assets else "") + source.relative_to(assets or generated).as_posix()
                if key not in archive.namelist() or archive.read(key) != source.read_bytes():
                    raise ValueError(f"{path}: missing or changed {key}")


def verify_distribution(root, image, windows):
    lib = image if windows else image / "lib"
    app = lib / "app"
    verify_archive(app / "appJvm.jar", root / "appJvm/build/generated/oss/main")
    verify_archive(root / "cliJvm/build/libs/picTsumuCli-release.jar", root / "cliJvm/build/generated/oss/main")
    if not windows:
        android = root / "appAndroid/build"
        verify_archive(android / "outputs/apk/release/appAndroid-release.apk",
                       android / "generated/oss/release", android / "generated/ossAssets/release")
    if (app / "resources/java-runtime").exists():
        raise ValueError("Build release packages with -PpictsumuSystemJava=true")
    if windows:
        catalogs = root / "appJvm/build/generated/oss/main/other-notices.json"
        if not any(entry["title"] == "Launch4j" for entry in json.loads(catalogs.read_bytes())["dependencies"]):
            raise ValueError("Missing Launch4j notice")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("target")
    parser.add_argument("--bundle", type=Path, required=True)
    parser.add_argument("--archives", type=Path, required=True)
    parser.add_argument("--rust", type=Path, required=True)
    parser.add_argument("--ndk", type=Path)
    parser.add_argument("--jdk", type=Path)
    args = parser.parse_args()
    supplement(args.directory, args.target)
    archives = [Path(line) for line in args.archives.read_text(encoding="utf-8").splitlines()]
    bundle(args.directory, args.bundle, args.rust, archives, args.ndk, args.jdk)
