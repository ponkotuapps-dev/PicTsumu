"""Cross-distribution packaging of the Debian CLI from an Ubuntu release build."""
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile

from scripts.oss_notices import supplement
from scripts.package_nox import JAR, RENDERER, ROOT, package_nox


def build_debian_nox(version, out):
    image = "localhost/pictsumu-nox-builder:debian13"
    subprocess.run(["podman", "build", "--layers", "-t", image, ROOT / "scripts/debian"], check=True)
    toolchain = subprocess.check_output(["rustc", "--print", "sysroot"], text=True).strip()
    registry = Path(os.environ.get("CARGO_HOME", Path.home() / ".cargo")).resolve() / "registry"
    # Stage only build inputs. The container must not see signing keys or Cargo credentials.
    with tempfile.TemporaryDirectory(dir=out) as tmp:
        work = Path(tmp).resolve()
        shutil.copytree(ROOT / "renderer", work / "renderer", ignore=shutil.ignore_patterns("target"))
        shutil.copytree(ROOT / "oss", work / "oss")
        (work / "scripts").mkdir()
        for script in ("package_debian.py", "package_nox.py", "package_deb.py", "check_package.py",
                       "generate-renderer-oss-info.py", "oss_notices.py"):
            shutil.copyfile(ROOT / "scripts" / script, work / "scripts" / script)
        jar = work / JAR.relative_to(ROOT)
        jar.parent.mkdir(parents=True)
        shutil.copyfile(JAR, jar)
        subprocess.run(["podman", "run", "--rm", "--init", "--network=none",
                        "-v", f"{toolchain}:/rust:ro", "-v", f"{registry}:/root/.cargo/registry:ro",
                        "-v", f"{work}:/work:rw", image, version], check=True)
        name = f"PicTsumu-{version}-debian-amd64-nox.deb"
        return (work / name).replace(out / name)


def replace_catalogues(jar, catalog):
    # Preserve the JVM dependencies and replace only the Debian renderer's metadata.
    remaining = {"rust-dependencies.json", "native-dependencies.json"}
    updated = jar.with_suffix(".tmp")
    with zipfile.ZipFile(jar) as source, zipfile.ZipFile(updated, "w") as target:
        for entry in source.infolist():
            if entry.filename in remaining:
                remaining.remove(entry.filename)
                target.writestr(entry, (catalog / entry.filename).read_bytes())
            else:
                with source.open(entry) as src, target.open(entry, "w") as dst:
                    shutil.copyfileobj(src, dst)
    if remaining:
        raise ValueError(f"Missing renderer catalogues in CLI: {sorted(remaining)}")
    updated.replace(jar)


def build_in_container(version):
    subprocess.run(["cargo", "build", "--locked", "--release", "--manifest-path",
                    "renderer/Cargo.toml", "-p", "pictsumu-renderer-cli"], check=True)
    catalog = ROOT / "catalog"
    subprocess.run([sys.executable, "scripts/generate-renderer-oss-info.py", "--target", "linux",
                    "--output", catalog, "--linux-renderer", RENDERER], check=True)
    supplement(catalog, "linux", catalogs=("rust", "native"))
    replace_catalogues(JAR, catalog)
    package_nox(version, ROOT)


if __name__ == "__main__":
    build_in_container(sys.argv[1])
