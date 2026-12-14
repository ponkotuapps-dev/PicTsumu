#!/usr/bin/env python3
"""Check all CLI thin distributions retain every runtime JAR and start correctly (Linux)."""
import hashlib
import json
import os
from pathlib import Path
import re
import signal
import struct
import subprocess
import tarfile
import tempfile
import time
import zipfile

ROOT = Path(__file__).resolve().parents[2]
BUILD = ROOT / "cliJvm/build"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def run(launcher, args, work, *, timeout=30):
    env = os.environ | {"XDG_DATA_HOME": str(work / "data")}
    env.pop("PICTSUMU_ENGINE_CLI", None)
    process = subprocess.Popen(["bash", str(launcher), *map(str, args)], cwd=work, env=env,
                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, start_new_session=True)
    print(f"START pid={process.pid} time={time.time():.3f} {launcher}", flush=True)
    try:
        output, _ = process.communicate(timeout=timeout)
        if process.returncode:
            raise RuntimeError(output)
        print(f"EXIT pid={process.pid} status={process.returncode}", flush=True)
        return output
    finally:
        if process.poll() is None:
            os.killpg(process.pid, signal.SIGTERM)
            try:
                process.communicate(timeout=5)
            except subprocess.TimeoutExpired:
                os.killpg(process.pid, signal.SIGKILL)
                process.communicate(timeout=5)


def check_distribution(directory, expected):
    libs = {path.name: digest(path) for path in (directory / "lib").glob("*.jar")}
    assert libs == expected, f"Missing, extra or changed JARs: {directory}"
    # Both platform launchers must reference each distributed JAR exactly once.
    for launcher in (directory / "bin/picTsumuCli", directory / "bin/picTsumuCli.bat"):
        text = launcher.read_text()
        line = next(line for line in text.splitlines() if re.match(r"(?:set )?CLASSPATH=", line))
        names = re.findall(r'lib[/\\]([^:;"\r\n]+?\.jar)', line)
        assert len(names) == len(set(names)) and set(names) == set(libs), (launcher, names, libs.keys())
    print(f"PASS {directory}: {len(libs)} JARs, matching launchers", flush=True)


def expected_runtime_jars(work):
    # Resolve the actual Gradle runtime files independently of the packaged output.
    # The standard Application distribution no longer stages or renames JARs.
    init = work / "runtime.gradle"
    manifest = work / "runtime.json"
    init.write_text("""
gradle.projectsEvaluated {
    def cli = gradle.rootProject.findProject(':cliJvm')
    if (cli == null) return
    cli.tasks.register('writeTestRuntimeClasspath') {
        doLast {
            def files = cli.configurations.runtimeClasspath.files.collect { it.absolutePath }
            new File(System.getProperty('pictsumu.test.runtimeManifest')).text =
                groovy.json.JsonOutput.toJson(files)
        }
    }
}
""", encoding="utf-8")
    launcher = ROOT / "gradlew"
    run(launcher, ["--quiet", "-p", ROOT, "-I", init, f"-Dpictsumu.test.runtimeManifest={manifest}",
                   ":cliJvm:writeTestRuntimeClasspath"], work, timeout=120)
    paths = [Path(p) for p in json.loads(manifest.read_text(encoding="utf-8"))]
    paths.append(BUILD / "libs/cliJvm.jar")
    expected = {}
    for path in paths:
        assert path.is_file() and path.suffix == ".jar", path
        assert path.name not in expected, f"Duplicate runtime JAR basename: {path.name}"
        expected[path.name] = digest(path)
    assert len(expected) > 1
    print(f"PASS resolved runtime: {len(expected)} unique original JAR names", flush=True)
    return expected


def make_fixture(work):
    source = ROOT / "appAndroid/src/androidTest/assets/input.png"
    png = source.read_bytes()
    width, height = struct.unpack(">II", png[16:24])
    manifest = {
        "version": 1, "columns": 1, "rows": 1,
        "cells": [{"x": 0, "y": 0, "image": "000000", "settings": {},
                   "sourceSize": {"width": width, "height": height}, "warnings": []}],
        "merges": [], "layout": {"outer": {}, "horizontalGap": 0, "verticalGap": 0,
                                 "backgroundArgb": 0, "sizeLimit": {}, "outerFrameArgb": 0,
                                 "innerFrame": {}, "innerFrameArgb": 0},
        "settings": {"emptyRowHeight": 0, "emptyColumnWidth": 0},
    }
    fixture = work / "input.zip"
    with zipfile.ZipFile(fixture, "w") as archive:
        archive.writestr("manifest.json", json.dumps(manifest))
        archive.writestr("images/000000", png)
    return fixture, width, height


def main():
    with tempfile.TemporaryDirectory(prefix="pictsumu-cli-distribution-") as temporary:
        work = Path(temporary)
        expected = expected_runtime_jars(work)
        tar_dir = work / "tar"
        zip_dir = work / "zip"
        with tarfile.open(BUILD / "distributions/picTsumuCli.tar") as archive:
            names = archive.getnames()
            assert len(names) == len(set(names)), "Duplicate TAR entries"
            archive.extractall(tar_dir, filter="data")
        with zipfile.ZipFile(BUILD / "distributions/picTsumuCli.zip") as archive:
            names = archive.namelist()
            assert len(names) == len(set(names)), "Duplicate ZIP entries"
            archive.extractall(zip_dir)

        fixture, width, height = make_fixture(work)
        original = digest(fixture)
        outputs = []
        for label, directory in (("installed", BUILD / "install/picTsumuCli"),
                                 ("tar", tar_dir / "picTsumuCli"), ("zip", zip_dir / "picTsumuCli")):
            check_distribution(directory, expected)
            launcher = directory / "bin/picTsumuCli"
            assert "--inZip" in run(launcher, ["--help"], work)
            output = work / f"{label}.png"
            run(launcher, ["--optOut", "--inZip", fixture, "--renderer",
                           ROOT / "renderer/target/debug/pictsumu-renderer-cli", output], work)
            result = output.read_bytes()
            assert result[:8] == b"\x89PNG\r\n\x1a\n" and struct.unpack(">II", result[16:24]) == (width, height)
            outputs.append(result)
        assert outputs[0] == outputs[1] == outputs[2] and digest(fixture) == original
        print("PASS installed, TAR and ZIP launchers produce identical PNG output", flush=True)


if __name__ == "__main__":
    main()
