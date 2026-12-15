"""Clean-build and check PicTsumu packages. Upload and tagging are optional."""
import argparse
import http.client
import os
import platform
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

from scripts.check_apk import check_apk
from scripts.check_deb import check_deb
from scripts.check_msi import check_msi
from scripts.check_package import PackageCheck, load_words
from scripts.package_debian import build_debian_nox
from scripts.package_nox import RENDERER, package_nox, renderer_environment
from scripts.release_symbols import collect_symbols, hog_executable, prepare_symbols, upload_symbols
from scripts.upload_package import ROOT, VERSION, discard, preflight_upload, record_build, sidecar, upload


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()


def check_checkout(tag, existing):
    if git("status", "--porcelain", "--untracked-files=all", "--ignore-submodules=none"):
        raise ValueError("Commit or stash all working tree changes before releasing")
    head = git("rev-parse", "HEAD")
    if existing:
        if git("rev-parse", "--verify", f"{tag}^{{commit}}") != head:
            raise ValueError(f"HEAD does not match {tag}")
        remote = git("ls-remote", "--refs", "origin", tag).split()
        if not remote or remote[0] != git("rev-parse", tag):
            raise ValueError(f"{tag} is missing or different on origin")
    else:
        if git("tag", "--list", tag.removeprefix("refs/tags/")):
            raise ValueError(f"{tag} already exists. Use --existingTag to build that commit.")
        if head != git("rev-parse", "refs/heads/main") or head != git("rev-parse", "refs/remotes/origin/main"):
            raise ValueError("HEAD, main and origin/main must match")
    return head


def check_version(version):
    source = ROOT / "common/src/buildConfig/java/dev/ponkotuapps/picTsumu/common/AppVersion.kt"
    current = re.search(r'(?m)^[ \t]*const val versionCode = ([0-9]+)[ \t]*$', source.read_text(encoding="utf-8"))
    if not current or current[1] != version:
        raise ValueError(f"Set versionCode to {version} in {source} before building")
    changelog = (ROOT / "CHANGELOG.md").read_text(encoding="utf-8-sig")
    if not re.search(rf"(?m)^##[ \t]+{re.escape(version)}[ \t]*$", changelog):
        raise ValueError(f"Missing CHANGELOG.md heading: ## {version}")


def msi_version(version_code):
    # Split the integer release number into MSI's 8/8/16-bit fields.
    return f"{version_code >> 24}.{(version_code >> 16) & 0xff}.{version_code & 0xffff}"


def windows_image(jpackage, image, work, package_version):
    # Generate a console launcher with its own classpath. Both launchers use
    # the GUI runtime and renderer, without adding CLI classes to the GUI.
    source = work / "cli-input"
    source.mkdir()
    jar = "picTsumuCli.jar"
    shutil.copyfile(ROOT / "cliJvm/build/libs/picTsumuCli-release.jar", source / jar)
    subprocess.run([
        str(jpackage), "--type", "app-image", "--name", "picTsumuCli", "--win-console",
        "--app-version", package_version, "--input", str(source), "--main-jar", jar,
        "--runtime-image", str(image / "runtime"), "--dest", str(work),
        "--java-options", "-Djava.awt.headless=true",
        "--java-options", "-Dpictsumu.renderer=$APPDIR/resources/pictsumu-renderer-cli.exe",
    ], check=True, cwd=ROOT)
    combined = work / "PicTsumu"
    shutil.copytree(image, combined)
    for relative in ("picTsumuCli.exe", "app/picTsumuCli.cfg", "app/" + jar):
        shutil.copyfile(work / "picTsumuCli" / relative, combined / relative)
    return combined


def build(version, out):
    windows = sys.platform == "win32"
    if (not windows and sys.platform != "linux") or platform.machine().lower() not in ("amd64", "x86_64"):
        raise ValueError("Packaging requires Windows or Linux x64")
    package_version = msi_version(int(version)) if windows else version
    files = []
    symbols = prepare_symbols(out, windows)
    symbol_option = f"-PpictsumuSymbols={symbols.resolve()}"
    env = renderer_environment()
    subprocess.run(["cargo", "clean", "--manifest-path", "renderer/Cargo.toml"],
                   cwd=ROOT, env=env, check=True)
    gradle = [str(ROOT / ("gradlew.bat" if windows else "gradlew")),
              "--no-build-cache", ":common:clean", ":gui:clean", ":appJvm:clean", ":cliJvm:clean",
              f"-PpictsumuPackageVersion={package_version}", symbol_option]
    if windows:
        subprocess.run(["cargo", "run", "--manifest-path", "renderer/Cargo.toml", "-p",
                        "xtask", "--", "build", "windows", "--release"], cwd=ROOT, env=env, check=True)
        gradle.append("-PpictsumuRenderer=renderer/target/x86_64-pc-windows-gnu/release/pictsumu-renderer-cli.exe")
    else:
        gradle.extend([":appAndroid:clean", "-PpictsumuArm64Only=true"])
    gradle.extend(["check", "detekt", "lint", ":appJvm:createReleaseDistributable"])
    if windows:
        gradle.append(":cliJvm:releaseJar")
    else:
        gradle.append(":appAndroid:verifyReleaseApkSignature")
    subprocess.run(gradle, cwd=ROOT, env=env, check=True)
    if not windows:
        apk = ROOT / "appAndroid/build/outputs/apk/release/appAndroid-release.apk"
        with zipfile.ZipFile(apk) as archive:
            abis = {name.split("/")[1] for name in archive.namelist() if name.startswith("lib/")}
            if abis != {"arm64-v8a"}:
                raise ValueError(f"Unexpected APK ABIs: {abis}")
        files.append(out / f"PicTsumu-{version}-android-arm64.apk")
        shutil.copyfile(apk, files[-1])
        # Use the same release renderer for the CLI dependency manifest and the DEB.
        env["PICTSUMU_ENGINE_CLI"] = str(RENDERER)
        subprocess.run([gradle[0], "--no-build-cache", symbol_option, ":cliJvm:releaseJar"],
                       cwd=ROOT, env=env, check=True)
        files.append(package_nox(version, out))
        files.append(build_debian_nox(version, out))

    java = Path(os.environ["JAVA_HOME"]) if os.getenv("JAVA_HOME") else Path(shutil.which("java")).resolve().parents[1]
    image = ROOT / "appJvm/build/compose/binaries/main-release/app/PicTsumu"
    kind = "msi" if windows else "deb"
    options = (["--win-upgrade-uuid", "1d803379-404f-3e33-814a-686abf3d3f0a"] if windows
               else ["--linux-package-name", "pictsumu"])
    with tempfile.TemporaryDirectory(dir=out) as temp:
        jpackage = java / "bin" / ("jpackage.exe" if windows else "jpackage")
        if windows:
            image = windows_image(jpackage, image, Path(temp), package_version)
        subprocess.run([str(jpackage),
                        "--type", kind, "--name", "PicTsumu", "--app-version", package_version,
                        "--app-image", str(image), "--dest", temp, *options], check=True, cwd=ROOT)
        package, = Path(temp).glob("*." + kind)
        target = "windows" if windows else "ubuntu"
        files.append(out / f"PicTsumu-{version}-{target}-amd64.{kind}")
        package.replace(files[-1])
    return files


def release(version, existing, do_upload, *, create_tag=False):
    tag = f"refs/tags/v{version}"
    git("fetch", "--all", "--tags")
    commit = check_checkout(tag, existing)
    check_version(version)
    if do_upload:
        preflight_upload(version, commit)
        hog_executable()
    words = load_words(ROOT / "forbiddenWords.json5")
    directory = ROOT / "build/uploadPackage" / version
    directory.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=directory) as temp:
        paths = build(version, Path(temp))
        mappings = collect_symbols(ROOT, Path(temp), version, commit, sys.platform == "win32")
        PackageCheck(words).check(paths)
        for path in paths:
            if path.suffix == ".apk":
                check_apk(path, version)
            elif path.suffix == ".deb":
                check_deb(path, version)
            elif path.suffix == ".msi":
                check_msi(path, version, msi_version(int(version)))
        if check_checkout(tag, existing) != commit:
            raise ValueError("HEAD changed during the build")
        packages = []
        for path in paths:
            record_build(path, commit)
            package = path.replace(directory / path.name)
            for suffix in (".sha256", ".commitHash"):
                sidecar(path, suffix).replace(sidecar(package, suffix))
            packages.append(package)
    print(f"Built v{version} ({commit}) in {directory}")
    if do_upload:
        preflight_upload(version, commit)
        upload_symbols(mappings, version)
        upload(version, packages)
    if create_tag:
        if check_checkout(tag, False) != commit:
            raise ValueError("HEAD changed before tagging")
        git("tag", f"v{version}", commit)
        git("push", "--no-follow-tags", "origin", f"{tag}:{tag}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("version")
    parser.add_argument("--discard", action="store_true",
                        help="Delete all R2 objects for this version, including published releases, and refresh indexes")
    tags = parser.add_mutually_exclusive_group()
    tags.add_argument("--tag", action="store_true", help="Create and push the tag after all requested steps succeed")
    tags.add_argument("--existingTag", action="store_true", help="Build HEAD at an existing pushed tag")
    parser.add_argument("--upload", action="store_true", help="Upload PostHog mappings, then stage packages on R2")
    args = parser.parse_args()
    if not re.fullmatch(VERSION, args.version):
        parser.error("Specify a positive integer version such as 1")
    if args.discard and (args.upload or args.tag or args.existingTag):
        parser.error("--discard cannot be combined with --upload, --tag or --existingTag")
    try:
        if args.discard:
            discard(args.version)
        else:
            release(args.version, args.existingTag, args.upload, create_tag=args.tag)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile, http.client.HTTPException,
            subprocess.CalledProcessError) as error:
        sys.exit(f"releasePackage: {error}")
