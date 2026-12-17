"""Build a native amd64 CLI-only DEB, using the system headless Java runtime."""
import os
import platform
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

from scripts.package_deb import JAVA, build_deb
from scripts.check_package import PackageCheck, load_words

ROOT = Path(__file__).resolve().parents[1]
RENDERER = ROOT / "renderer/target/release/pictsumu-renderer-cli"
JAR = ROOT / "cliJvm/build/libs/picTsumuCli-release.jar"
LAUNCHER = """#!/bin/sh
lib=/usr/lib/pictsumu-nox
export PICTSUMU_ENGINE_CLI="${PICTSUMU_ENGINE_CLI:-$lib/pictsumu-renderer-cli}"
""" + JAVA + """exec "$java_cmd" -Djava.awt.headless=true -jar "$lib/picTsumuCli.jar" "$@"
"""


def renderer_environment():
    # Rust embeds source paths in panic locations, even in optimized builds.
    env = os.environ.copy()
    flags = env.get("CARGO_ENCODED_RUSTFLAGS")
    if flags is None:
        flags = "\x1f".join(env.get("RUSTFLAGS", "").split())
    remap = f"--remap-path-prefix={Path.home()}=/home/build"
    env["CARGO_ENCODED_RUSTFLAGS"] = flags + "\x1f" + remap if flags else remap
    env["CARGO_TARGET_DIR"] = str(ROOT / "renderer/target")
    return env


def package_nox(version, out):
    distro = platform.freedesktop_os_release()["ID"]
    if distro not in ("debian", "ubuntu") or platform.machine() != "x86_64":
        raise ValueError("Build pictsumu-nox on Debian or Ubuntu amd64")
    actual = subprocess.check_output(["java", "-jar", JAR, "--version"], text=True).strip()
    if actual != f"picTsumuCli version {version}":
        raise ValueError(f"Unexpected CLI version: {actual}")
    out.mkdir(parents=True, exist_ok=True)
    dest = out / f"PicTsumu-{version}-{distro}-amd64-nox.deb"
    with tempfile.TemporaryDirectory(dir=out) as temp:
        work = Path(temp).resolve()
        root = work / "debian/pictsumu-nox"
        lib = root / "usr/lib/pictsumu-nox"
        launcher = root / "usr/bin/picTsumuCli"
        for directory in (root, root / "DEBIAN", root / "usr", launcher.parent, lib.parent, lib):
            directory.mkdir(parents=True)
            directory.chmod(0o755)
        launcher.write_text(LAUNCHER)
        launcher.chmod(0o755)
        jar = lib / "picTsumuCli.jar"
        shutil.copyfile(JAR, jar)
        jar.chmod(0o644)
        renderer = lib / RENDERER.name
        shutil.copyfile(RENDERER, renderer)
        renderer.chmod(0o755)
        return build_deb(root, version, dest, jar, [renderer], "java-runtime-headless",
                         "PicTsumu command-line image compositor")


def main():
    source = ROOT / "common/src/buildConfig/java/dev/ponkotuapps/picTsumu/common/AppVersion.kt"
    version = re.search(r"const val versionCode = (\d+)", source.read_text())[1]
    env = renderer_environment()
    env["PICTSUMU_ENGINE_CLI"] = str(RENDERER)
    subprocess.run(["cargo", "build", "--release", "-p", "pictsumu-renderer-cli"],
                   cwd=ROOT / "renderer", env=env, check=True)
    subprocess.run(["./gradlew", ":cliJvm:releaseJar"], cwd=ROOT, env=env, check=True)
    package = package_nox(version, ROOT / "cliJvm/build/distributions")
    PackageCheck(load_words(ROOT / "forbiddenWords.json5")).check([package])
    print(package)


if __name__ == "__main__":
    main()
