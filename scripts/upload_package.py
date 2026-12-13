"""Build and publish PicTsumu packages, or rebuild the index from R2."""
import argparse
import hashlib
import http.client
import json
import os
import platform
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from datetime import datetime
from pathlib import Path
from urllib.parse import quote, urlencode

from scripts.check_package import PackageCheck, load_words

ROOT = Path(__file__).resolve().parents[1]
PREFIX = "pictsumu/"
BUCKET = "ponkotuapps-dl"
TOC = PREFIX + "toc.json"
VERSION = r"[0-9]+\.[0-9]+\.[0-9]+"
PACKAGES = ("android-arm64.apk", "ubuntu-amd64.deb", "windows-amd64.msi")


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


class R2:
    def __init__(self):
        auth = json.loads(subprocess.check_output([
            shutil.which("wrangler") or "wrangler", "auth", "token", "--profile", "pictsumu", "--json"
        ], cwd=ROOT))
        if not auth.get("token"):
            raise ValueError("Wrangler profile pictsumu requires OAuth or an API token")
        self.token = auth["token"]
        account = json.loads((ROOT / "wrangler.jsonc").read_text(encoding="utf-8"))["account_id"]
        self.base = f"/client/v4/accounts/{account}/r2/buckets/{BUCKET}/objects"

    def request(self, method, suffix, body=None, **headers):
        conn = http.client.HTTPSConnection("api.cloudflare.com", timeout=300)
        try:
            conn.request(method, self.base + suffix, body, {
                "Authorization": "Bearer " + self.token,
                "User-Agent": "PicTsumu release uploader",
                **headers,
            })
            response = conn.getresponse()
            if not 200 <= response.status < 300:
                raise ValueError(f"{method} {suffix}: HTTP {response.status} {response.read(512)!r}")
            return response.read()
        finally:
            conn.close()

    def keys(self):
        query = {"prefix": PREFIX}
        keys = set()
        while True:
            page = json.loads(self.request("GET", "?" + urlencode(query)))
            keys.update(obj["key"] for obj in page["result"])
            cursor = page.get("result_info", {}).get("cursor")
            if not cursor:
                return keys
            query["cursor"] = cursor

    def read_info(self, key):
        return json.loads(self.request("GET", "/" + quote(key)))

    def put_json(self, key, data):
        self.request("PUT", "/" + quote(key), data, **{
            "Content-Type": "application/json", "Cache-Control": "no-store",
        })

    def put_file(self, key, path):
        with path.open("rb") as stream:
            self.request("PUT", "/" + quote(key), stream, **{
                "Content-Length": str(path.stat().st_size),
                "Content-Type": "application/octet-stream",
                "Content-Disposition": f'attachment; filename="{path.name}"',
            })


def build(version):
    source = ROOT / "common/src/buildConfig/java/dev/ponkotuapps/picTsumu/common/AppVersion.kt"
    current = re.search(r'const val versionName = "([^"]+)"', source.read_text(encoding="utf-8"))
    if not current or current[1] != version:
        raise ValueError(f"Set versionName to {version} in {source} before building")
    windows = sys.platform == "win32"
    if (not windows and sys.platform != "linux") or platform.machine().lower() not in ("amd64", "x86_64"):
        raise ValueError("Packaging requires Windows or Linux x64")
    out = ROOT / "build/uploadPackage" / version
    out.mkdir(parents=True, exist_ok=True)
    files = []
    # Rust embeds source paths in panic locations, even in optimized builds.
    env = os.environ.copy()
    flags = env.get("CARGO_ENCODED_RUSTFLAGS")
    if flags is None:
        flags = "\x1f".join(env.get("RUSTFLAGS", "").split())
    remap = f"--remap-path-prefix={Path.home()}=/home/build"
    env["CARGO_ENCODED_RUSTFLAGS"] = flags + "\x1f" + remap if flags else remap
    gradle = [str(ROOT / ("gradlew.bat" if windows else "gradlew")),
              f"-PpictsumuPackageVersion={version}", ":appJvm:createReleaseDistributable"]
    if windows:
        subprocess.run(["cargo", "run", "--manifest-path", "renderer/Cargo.toml", "-p",
                        "xtask", "--", "build", "windows", "--release"], cwd=ROOT, env=env, check=True)
        gradle.append("-PpictsumuRenderer=renderer/target/x86_64-pc-windows-gnu/release/pictsumu-renderer-cli.exe")
    else:
        gradle.extend(["-PpictsumuArm64Only=true", ":appAndroid:assembleRelease"])
    subprocess.run(gradle, cwd=ROOT, env=env, check=True)
    if not windows:
        apk = ROOT / "appAndroid/build/outputs/apk/release/appAndroid-release.apk"
        with zipfile.ZipFile(apk) as archive:
            abis = {name.split("/")[1] for name in archive.namelist() if name.startswith("lib/")}
            if abis != {"arm64-v8a"}:
                raise ValueError(f"Unexpected APK ABIs: {abis}")
        files.append(out / f"PicTsumu-{version}-android-arm64.apk")
        shutil.copyfile(apk, files[-1])

    java = Path(os.environ["JAVA_HOME"]) if os.getenv("JAVA_HOME") else Path(shutil.which("java")).resolve().parents[1]
    image = ROOT / "appJvm/build/compose/binaries/main-release/app/PicTsumu"
    kind = "msi" if windows else "deb"
    options = (["--win-upgrade-uuid", "1d803379-404f-3e33-814a-686abf3d3f0a"] if windows
               else ["--linux-package-name", "pictsumu"])
    with tempfile.TemporaryDirectory(dir=out) as temp:
        subprocess.run([str(java / "bin" / ("jpackage.exe" if windows else "jpackage")),
                        "--type", kind, "--name", "PicTsumu", "--app-version", version,
                        "--app-image", str(image), "--dest", temp, *options], check=True, cwd=ROOT)
        package, = Path(temp).glob("*." + kind)
        target = "windows" if windows else "ubuntu"
        files.append(out / f"PicTsumu-{version}-{target}-amd64.{kind}")
        package.replace(files[-1])
    return files


def publish(r2, version, paths, production):
    keys = r2.keys()
    directory = PREFIX + version + "/"
    info_key = directory + "info.json"
    if not paths and info_key not in keys:
        raise ValueError(f"Release {version} has not been uploaded: missing {info_key}")
    info = r2.read_info(info_key) if info_key in keys else {
        "version": version,
        "createdAt": datetime.now().astimezone().isoformat(timespec="seconds"),
        "production": False,
        "files": {},
    }
    if info["version"] != version:
        raise ValueError(f"Version mismatch in {info_key}")
    if production is not None:
        info["production"] = production
    files = info["files"]
    pending = []
    for path in paths:
        key = directory + path.name
        digest = sha256(path)
        if key not in keys or files.get(key) != digest:
            pending.append((key, path))
        files[key] = digest

    if info["production"]:
        for package in PACKAGES:
            key = f"{directory}PicTsumu-{version}-{package}"
            if key not in files:
                raise ValueError(f"Missing stable package: {key}")
    for key, path in pending:
        print("Uploading", key)
        r2.put_file(key, path)
        keys.add(key)
    if missing := files.keys() - keys:
        raise ValueError(f"Missing R2 packages: {missing}")
    r2.put_json(info_key, (json.dumps(info, indent=2) + "\n").encode())
    if not paths:
        print(f"Updated {info_key} (production={json.dumps(production)})")


def update_toc(r2):
    keys = r2.keys()
    releases = []
    for key in keys:
        match = re.fullmatch(rf"{PREFIX}({VERSION})/info\.json", key)
        if not match:
            continue
        info = r2.read_info(key)
        if info["version"] != match[1] or not isinstance(info["files"], dict):
            raise ValueError(f"Invalid release metadata: {key}")
        if missing := info["files"].keys() - keys:
            raise ValueError(f"Missing R2 packages: {missing}")
        releases.append(info)
    releases.sort(key=lambda info: tuple(map(int, info["version"].split("."))), reverse=True)
    lines = [json.dumps(info, separators=(",", ":")) for info in releases]
    data = ("[\n" + ",\n".join(lines) + "\n]\n" if lines else "[]\n").encode()
    r2.put_json(TOC, data)
    print(f"Updated {TOC} ({len(lines)} releases)")


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("version", nargs="?")
    parser.add_argument("--updateToc", action="store_true", help="Only rebuild the release index")
    flags = parser.add_mutually_exclusive_group()
    flags.add_argument("--production", action=argparse.BooleanOptionalAction, default=None,
                       help="Build and publish as stable or pre-release")
    flags.add_argument("--production=true", dest="set_production", action="store_const", const=True,
                       help="Mark an uploaded release stable and refresh the index")
    flags.add_argument("--production=false", dest="set_production", action="store_const", const=False,
                       help="Mark an uploaded release pre-release and refresh the index")
    args = parser.parse_args()
    if args.updateToc:
        if args.version or args.production is not None or args.set_production is not None:
            parser.error("--updateToc takes no version or release flags")
    elif not args.version or not re.fullmatch(VERSION, args.version):
        parser.error("Specify a version such as 1.0.0 or --updateToc")
    try:
        paths = []
        if args.version and args.set_production is None:
            words = load_words(ROOT / "forbiddenWords.json5")
            paths = build(args.version)
            PackageCheck(words).check(paths)
        r2 = R2()
        if args.version:
            production = args.set_production if args.set_production is not None else args.production
            publish(r2, args.version, paths, production)
        update_toc(r2)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile, http.client.HTTPException, subprocess.CalledProcessError) as error:
        sys.exit(f"uploadPackage: {error}")
