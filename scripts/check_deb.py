"""Install and test a release DEB on its target distributions."""
import struct
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def check_deb(package, version):
    reports = ROOT / "test-reports"
    reports.mkdir(exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix=f"deb-{version}-", dir=reports))
    debian = package.name.endswith("-debian-amd64-nox.deb")
    distro = "debian" if debian else "ubuntu"
    for release in (("13",) if debian else ("24.04", "26.04")):
        dest = run / f"{distro}-{release}"
        dest.mkdir()
        nox = package.name.endswith("-nox.deb")
        if nox:
            from tests.integration.cli_distribution import make_fixture
            _, width, height = make_fixture(dest)
        base = "debian:13-slim" if debian else f"ubuntu:{release}"
        image = f"localhost/pictsumu-deb-test:{distro}-{release}"
        print(f"Testing {package.name} on {distro} {release}. Reports: {dest}", flush=True)
        with (dest / "podman.log").open("w") as log:
            subprocess.run(["podman", "build", "--layers", "--build-arg", f"BASE={base}",
                            "-t", image, str(ROOT / "tests/deb")],
                           stdout=log, stderr=subprocess.STDOUT, check=True)
            subprocess.run(["podman", "run", "--rm", "--init", "--timeout", "900",
                            "-v", f"{package.resolve()}:/tmp/pictsumu.deb:ro",
                            "-v", f"{ROOT / 'tests'}:/suite/tests:ro",
                            "-v", f"{dest}:/reports:rw", image, version, distro, release],
                           stdout=log, stderr=subprocess.STDOUT, check=True)
        if nox:
            with (dest / "output.png").open("rb") as png:
                header = png.read(24)
            if header[:8] != b"\x89PNG\r\n\x1a\n" or header[16:] != struct.pack(">II", width, height):
                raise ValueError(f"Invalid CLI output on {distro} {release}")
