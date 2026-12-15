"""Associate a private mapping with exactly one release build and JVM entry point."""
import os
import shutil
import subprocess
import uuid
import zipfile
from pathlib import Path

RESOURCE = "pictsumu-build.properties"


def targets(windows):
    if windows:
        return {"gui": "windows-gui", "cli": "windows-cli"}
    return {"gui": "linux-gui", "cli": "linux-cli", "android": "android"}


def prepare_symbols(out, windows):
    symbols = out / "symbols"
    for role, target in targets(windows).items():
        folder = symbols / role
        folder.mkdir(parents=True)
        (folder / RESOURCE).write_bytes(f"target={target}\nmap_id={uuid.uuid4()}\n".encode("ascii"))
    return symbols


def collect_symbols(root, out, version, commit, windows):
    # These are the actual GUI and CLI JAR inputs to jpackage and dpkg. The
    # Debian rebuild only replaces the Rust and native dependency catalogues.
    image = root / "appJvm/build/compose/binaries/main-release/app/PicTsumu"
    gui_jar = image / ("app/appJvm.jar" if windows else "lib/app/appJvm.jar")
    artifacts = {
        "gui": (gui_jar, root / "appJvm/build/desktop-mapping.txt"),
        "cli": (root / "cliJvm/build/libs/picTsumuCli-release.jar", root / "cliJvm/build/cli-mapping.txt"),
        "android": (out / f"PicTsumu-{version}-android-arm64.apk",
                    root / "appAndroid/build/intermediates/mapping/release/minifyReleaseWithR8/mapping.txt"),
    }
    result = {}
    for role, target in targets(windows).items():
        artifact, mapping = artifacts[role]
        expected = (out / "symbols" / role / RESOURCE).read_bytes()
        with zipfile.ZipFile(artifact) as archive:
            if archive.namelist().count(RESOURCE) != 1 or archive.read(RESOURCE) != expected:
                raise ValueError(f"Incorrect PostHog build metadata in {artifact}")
        fields = dict(line.split("=", 1) for line in expected.decode("ascii").splitlines())
        map_id = str(uuid.UUID(fields["map_id"]))
        if fields["target"] != target or map_id in result:
            raise ValueError(f"Invalid PostHog mapping identity for {target}")
        # A clean build must produce a real obfuscation map, not an empty
        # or identity mapping. Verify a class common to all three entry points.
        original = "dev.ponkotuapps.picTsumu.common.stats.PostHogEventQueue"
        with mapping.open(encoding="utf-8") as stream:
            if not any(line.startswith(original + " -> ") and line.strip() != f"{original} -> {original}:"
                       for line in stream):
                raise ValueError(f"Missing obfuscation of {original} in {mapping}")
        private = root / "build/private-mappings" / version / commit / target / map_id
        private.mkdir(parents=True, exist_ok=False)
        result[map_id] = (target, private / "mapping.txt")
        shutil.copyfile(mapping, private / "mapping.txt")
        print(f"Verified {target} mapping {map_id}")
    return result


def hog_executable():
    # Windows npm installs a .cmd shim. Invoke the binary without a shell.
    binary = shutil.which("hog.exe" if os.name == "nt" else "hog")
    if binary:
        return binary
    shim = shutil.which("hog.cmd") if os.name == "nt" else None
    if shim:
        directory = Path(shim).parent
        modules = directory.parent if directory.name == ".bin" else directory / "node_modules"
        binary = modules / "@posthog/hog-windows-x64/bin/hog.exe"
        if binary.is_file():
            return str(binary)
    raise ValueError("Install the PostHog CLI (hog) on PATH before using --upload")


def upload_symbols(mappings, version):
    # hog reads credentials from its own login or environment. Never pass
    # credentials on the command line or give it an entire source directory.
    for map_id, (target, path) in mappings.items():
        print(f"Uploading PostHog mapping for {target} ({map_id})", flush=True)
        subprocess.run([hog_executable(), "error-tracking", "upload", str(path), "--kind", "proguard",
                        "--map-id", map_id, "--release-name", f"PicTsumu-{target}",
                        "--release-version", version], check=True)
