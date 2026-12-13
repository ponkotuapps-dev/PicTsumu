"""Stage local packages, publish a version from R2, or rebuild the indexes."""
import argparse
import hashlib
import http.client
import json
import re
import shutil
import subprocess
import sys
import zipfile
from datetime import datetime
from pathlib import Path
from urllib.parse import quote, urlencode

from scripts.check_package import PackageCheck, load_words

ROOT = Path(__file__).resolve().parents[1]
PREFIX = "pictsumu/"
BUCKET = "ponkotuapps-dl"
TOC = PREFIX + "toc.json"
TOP = PREFIX + "top.json"
VERSION = r"[0-9]+\.[0-9]+\.[0-9]+"
PACKAGES = ("android-arm64.apk", "ubuntu-amd64.deb", "windows-amd64.msi")


def sha256(stream):
    digest = hashlib.sha256()
    for block in iter(lambda: stream.read(1024 * 1024), b""):
        digest.update(block)
    return digest.hexdigest()


def sidecar(path, suffix):
    return path.with_name(path.name + suffix)


def record_build(path, commit):
    with path.open("rb") as stream:
        digest = sha256(stream)
    sidecar(path, ".sha256").write_bytes((digest + "\n").encode("ascii"))
    sidecar(path, ".commitHash").write_bytes((commit + "\n").encode("ascii"))


def tag_commit(version):
    tag = f"refs/tags/v{version}"
    # Annotated tags have a separate peeled reference for their target.
    output = subprocess.check_output(
        ["git", "ls-remote", "--tags", "origin", tag, tag + "^{}"], cwd=ROOT, text=True)
    refs = {ref: oid for oid, ref in (line.split() for line in output.splitlines())}
    commit = refs.get(tag + "^{}", refs.get(tag, ""))
    if not re.fullmatch(r"[0-9a-f]{40}(?:[0-9a-f]{24})?", commit):
        raise ValueError(f"Missing or invalid {tag} on origin")
    return commit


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

    def request(self, method, suffix, body=None, *, hash_response=False, **headers):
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
            if hash_response:
                digest = sha256(response)
                if response.length:
                    raise ValueError(f"Incomplete download: {suffix}")
                return digest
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

    def file_digest(self, key):
        return self.request("GET", "/" + quote(key), hash_response=True)

    def read_text(self, key):
        return self.request("GET", "/" + quote(key)).decode("ascii").strip()

    def put_text(self, key, value):
        self.request("PUT", "/" + quote(key), (value + "\n").encode("ascii"), **{
            "Content-Type": "text/plain", "Cache-Control": "no-store",
        })

    def put_file(self, key, path):
        with path.open("rb") as stream:
            self.request("PUT", "/" + quote(key), stream, **{
                "Content-Length": str(path.stat().st_size),
                "Content-Type": "application/octet-stream",
                "Content-Disposition": f'attachment; filename="{path.name}"',
            })


def built_packages(version):
    directory = ROOT / "build/uploadPackage" / version
    targets = PACKAGES[2:] if sys.platform == "win32" else PACKAGES[:2]
    paths = [directory / f"PicTsumu-{version}-{suffix}" for suffix in targets]
    found = [path for path in paths if path.is_file()]
    if not found:
        raise ValueError(f"No packages in {directory}. Run releasePackage first.")
    return found


def release_info(r2, keys, version, commit):
    key = f"{PREFIX}{version}/info.json"
    if key not in keys:
        return None
    info = r2.read_info(key)
    if info["version"] != version or info["commitHash"] != commit:
        raise ValueError(f"Version or commit mismatch in {key}")
    return info


def stage_packages(r2, version, paths):
    commit = tag_commit(version)
    directory = PREFIX + version + "/"
    keys = r2.keys()
    info = release_info(r2, keys, version, commit)
    pending = []
    for path in paths:
        key = directory + path.name
        if sidecar(path, ".commitHash").read_text(encoding="ascii").strip() != commit:
            raise ValueError(f"Build commit mismatch for v{version}: {path}")
        with path.open("rb") as stream:
            digest = sha256(stream)
        if sidecar(path, ".sha256").read_text(encoding="ascii").strip() != digest:
            raise ValueError(f"Local SHA-256 mismatch: {path}")
        if key + ".commitHash" in keys and r2.read_text(key + ".commitHash") != commit:
            raise ValueError(f"R2 commit mismatch: {key}")
        send_file = key not in keys or r2.file_digest(key) != digest
        send_digest = key + ".sha256" not in keys or r2.read_text(key + ".sha256") != digest
        if info and (info.get("production") or info.get("immutable")):
            if send_file or send_digest or key + ".commitHash" not in keys or info["files"].get(key) != digest:
                raise ValueError(f"Cannot replace stable package: {key}")
            continue
        pending.append((key, path, digest, send_file, send_digest))

    for key, path, digest, send_file, send_digest in pending:
        if key + ".commitHash" not in keys:
            r2.put_text(key + ".commitHash", commit)
        if send_file:
            print("Uploading", key)
            r2.put_file(key, path)
        if send_digest:
            r2.put_text(key + ".sha256", digest)


def publish(r2, version, production):
    commit = tag_commit(version)
    directory = PREFIX + version + "/"
    keys = r2.keys()
    info_key = directory + "info.json"
    info = release_info(r2, keys, version, commit)
    files = {}
    for target in PACKAGES:
        key = f"{directory}PicTsumu-{version}-{target}"
        if key not in keys:
            if production or key + ".sha256" in keys or key + ".commitHash" in keys:
                raise ValueError(f"Missing R2 package: {key}")
            continue
        if key + ".commitHash" not in keys or r2.read_text(key + ".commitHash") != commit:
            raise ValueError(f"Missing or mismatched commit for v{version}: {key}.commitHash")
        if key + ".sha256" not in keys:
            raise ValueError(f"Missing SHA-256: {key}.sha256")
        digest = r2.read_text(key + ".sha256")
        if digest != r2.file_digest(key):
            raise ValueError(f"SHA-256 mismatch: {key}")
        files[key] = digest
    if not files:
        raise ValueError(f"Release {version} has not been uploaded")

    if info:
        release_order(info)
        if missing := info["files"].keys() - files.keys():
            raise ValueError(f"Missing published packages: {missing}")
        if (info.get("production") or info.get("immutable")) and files != info["files"]:
            raise ValueError(f"Cannot replace stable packages: {version}")
    else:
        info = {"version": version, "createdAt": datetime.now().astimezone().isoformat(timespec="seconds"),
                "commitHash": commit}
    if production:
        info["immutable"] = True
    info.update(production=production, files=files)
    r2.put_json(info_key, (json.dumps(info, indent=2) + "\n").encode())
    print(f"Updated {info_key} (production={json.dumps(production)})")


def index_json(releases):
    lines = [json.dumps(info, separators=(",", ":")) for info in releases]
    return ("[\n" + ",\n".join(lines) + "\n]\n" if lines else "[]\n").encode()


def release_order(info):
    timestamp = info.get("createdAt")
    if not isinstance(timestamp, str):
        raise ValueError(f"Missing createdAt for {info['version']}")
    # Python 3.10 needs an explicit offset for UTC timestamps ending in Z.
    if timestamp.endswith("Z"):
        timestamp = timestamp[:-1] + "+00:00"
    created = datetime.fromisoformat(timestamp)
    if created.tzinfo is None:
        raise ValueError(f"Missing UTC offset in createdAt for {info['version']}")
    # Two uploads can share the same second. Keep their order deterministic.
    return created, tuple(map(int, info["version"].split(".")))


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
    releases.sort(key=release_order, reverse=True)
    latest = next((info for info in releases if info.get("production") is True), None)
    r2.put_json(TOC, index_json(releases))
    r2.put_json(TOP, index_json([latest] if latest else []))
    print(f"Updated {TOC} ({len(releases)} releases) and {TOP}")


def upload(version, paths, production=None):
    r2 = R2()
    if version and production is None:
        stage_packages(r2, version, paths)
        print(f"Staged {version}. Publish once all hosts finish with uploadPackage {version} --production=true or --production=false")
        return
    if version:
        publish(r2, version, production)
    update_toc(r2)


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("version", nargs="?")
    parser.add_argument("--updateToc", action="store_true", help="Only rebuild toc.json and top.json")
    flags = parser.add_mutually_exclusive_group()
    flags.add_argument("--production", nargs="?", const="true", choices=("true", "false"),
                       help="Verify R2 packages and publish as stable (true) or pre-release (false)")
    flags.add_argument("--no-production", dest="production", action="store_const", const="false",
                       help="Alias for --production=false")
    args = parser.parse_args()
    if args.updateToc:
        if args.version or args.production is not None:
            parser.error("--updateToc takes no version or release flags")
    elif not args.version or not re.fullmatch(VERSION, args.version):
        parser.error("Specify a version such as 1.0.0 or --updateToc")
    try:
        paths = []
        if args.version and args.production is None:
            words = load_words(ROOT / "forbiddenWords.json5")
            paths = built_packages(args.version)
            PackageCheck(words).check(paths)
        production = None if args.production is None else args.production == "true"
        upload(args.version, paths, production)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile, http.client.HTTPException, subprocess.CalledProcessError) as error:
        sys.exit(f"uploadPackage: {error}")
