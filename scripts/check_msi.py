"""Run the Windows release smoke test on a dedicated Hyper-V VM."""
import os
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def check_msi(package, version, product_version):
    reports = ROOT / "test-reports"
    reports.mkdir(exist_ok=True)
    report = Path(tempfile.mkdtemp(prefix=f"msi-{version}-", dir=reports))
    print(f"Testing {package.name} on Windows 11 Home. Reports: {report}", flush=True)
    command = ["powershell.exe", "-NoProfile", "-NonInteractive", "-File",
               str(ROOT / "tests/windows/check-msi.ps1"), str(package.resolve(strict=True)),
               product_version, str(report), str(os.getpid())]
    # The host script owns VM cleanup. Let it finish after the caller receives Ctrl+C.
    with subprocess.Popen(command, creationflags=subprocess.CREATE_NEW_PROCESS_GROUP) as process:
        try:
            code = process.wait()
        except KeyboardInterrupt:
            (report / "cancel").touch()
            process.wait()
            raise
    if code:
        raise subprocess.CalledProcessError(code, command)
