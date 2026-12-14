"""Install and test a release DEB on both supported Ubuntu versions."""
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def check_deb(package, version):
    reports = ROOT / "test-reports"
    reports.mkdir(exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix=f"deb-{version}-", dir=reports))
    for ubuntu in ("24.04", "26.04"):
        dest = run / ubuntu
        dest.mkdir()
        image = f"localhost/pictsumu-deb-test:{ubuntu}"
        print(f"Testing {package.name} on Ubuntu {ubuntu}. Reports: {dest}", flush=True)
        with (dest / "podman.log").open("w") as log:
            subprocess.run(["podman", "build", "--layers", "--build-arg", f"UBUNTU={ubuntu}",
                            "-t", image, str(ROOT / "tests/ubuntu")],
                           stdout=log, stderr=subprocess.STDOUT, check=True)
            subprocess.run(["podman", "run", "--rm", "--init", "--timeout", "900",
                            "-v", f"{package.resolve()}:/tmp/pictsumu.deb:ro",
                            "-v", f"{ROOT / 'tests'}:/suite/tests:ro",
                            "-v", f"{dest}:/reports:rw", image, version, ubuntu],
                           stdout=log, stderr=subprocess.STDOUT, check=True)
