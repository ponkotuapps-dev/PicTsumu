"""Boot a disposable Android 36 AVD and exercise the signed release APK."""
import os
import re
import signal
import socket
import subprocess
import sys
import tempfile
import time
from contextlib import contextmanager, suppress
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
IMAGE = "system-images;android-36;google_apis_playstore;x86_64"


def sdk_home():
    for key in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.getenv(key):
            return Path(os.environ[key]).resolve()
    properties = ROOT / "local.properties"
    if properties.is_file():
        for line in properties.read_text().splitlines():
            if line.startswith("sdk.dir="):
                return Path(line.split("=", 1)[1].strip()).resolve()
    raise ValueError("Set ANDROID_HOME to the Android SDK directory")


def create_device(sdk, home, name, env, log):
    tools = sdk / "cmdline-tools"
    manager = next((p for p in (tools / "latest/bin/avdmanager", tools / "bin/avdmanager")
                    if p.is_file()), None)
    image = sdk.joinpath(*IMAGE.split(";"))
    if not manager or not (image / "system.img").is_file():
        raise ValueError(f"Install Android SDK command-line tools and {IMAGE} in {sdk}")
    subprocess.run([manager, "create", "avd", "-n", name, "-k", IMAGE, "-d", "pixel_6"],
                   env=env, input="no\n", text=True, stdout=log, stderr=subprocess.STDOUT,
                   timeout=120, check=True)
    # Older cmdline-tools/bin installations infer the SDK root one level too high.
    config = home / f"{name}.avd/config.ini"
    config.write_text(re.sub(r"(?m)^image\.sysdir\.1=.*$", lambda _: f"image.sysdir.1={image}/",
                             config.read_text()))


def connect(adb, serial, name, process):
    deadline = time.monotonic() + 240
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise ValueError(f"Emulator exited during boot ({process.returncode})")
        devices = subprocess.check_output([adb, "devices", "-l"], text=True, timeout=10)
        match = re.search(rf"(?m)^{serial}\s+device .*transport_id:(\d+)", devices)
        if match:
            # Bind all operations to this transport even if a different AVD reuses the port.
            target = [adb, "-t", match[1]]
            actual = subprocess.check_output([adb, "-s", serial, "emu", "avd", "name"], text=True, timeout=10)
            if actual.splitlines()[:1] != [name]:
                raise ValueError(f"Unexpected AVD on {serial}: {actual}")
            if subprocess.check_output([*target, "shell", "getprop", "sys.boot_completed"],
                                       text=True, timeout=15).strip() == "1":
                return target
        time.sleep(2)
    raise ValueError(f"{name} boot timed out")


@contextmanager
def emulator(sdk, report):
    with tempfile.TemporaryDirectory(prefix="pictsumu-avd-") as temp, \
            (report / "emulator.log").open("w") as log, socket.socket() as listener:
        home = Path(temp)
        name = f"PicTsumu_{home.name.removeprefix('pictsumu-avd-')}"
        env = dict(os.environ, ANDROID_HOME=str(sdk), ANDROID_AVD_HOME=temp)
        create_device(sdk, home, name, env, log)
        listener.bind(("127.0.0.1", 0))
        listener.listen(1)
        listener.settimeout(45)
        command = [sdk / "emulator/emulator", "-avd", name, "-no-window", "-no-snapshot",
                   "-no-audio", "-gpu", "swiftshader_indirect", "-report-console",
                   f"tcp:{listener.getsockname()[1]}"]
        process = subprocess.Popen(command, env=env, stdout=log, stderr=subprocess.STDOUT,
                                   start_new_session=True)
        try:
            print(f"{name} pid={process.pid} time={time.time()}", file=log, flush=True)
            connection, _ = listener.accept()
            with connection:
                connection.settimeout(10)
                serial = f"emulator-{int(connection.recv(32))}"
            yield connect(sdk / "platform-tools/adb", serial, name, process)
        finally:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=25)
                except subprocess.TimeoutExpired:
                    os.killpg(process.pid, signal.SIGKILL)
                    process.wait()


def interrupt_test(signum, frame):
    # Unwind the emulator context on cancellation by the build runner.
    raise SystemExit(128 + signum)


def check_apk(package, version):
    reports = ROOT / "test-reports"
    reports.mkdir(exist_ok=True)
    report = Path(tempfile.mkdtemp(prefix=f"apk-{version}-", dir=reports))
    print(f"Testing {package.name} on Android 36. Reports: {report}", flush=True)
    previous = signal.signal(signal.SIGTERM, interrupt_test)
    try:
        with emulator(sdk_home(), report) as target:
            command = [sys.executable, ROOT / "tests/integration/android_release.py",
                       package.resolve(strict=True), version, report, *target]
            try:
                subprocess.run(command, timeout=300, check=True)
            finally:
                with suppress(OSError, subprocess.SubprocessError), (report / "logcat.txt").open("wb") as log:
                    subprocess.run([*target, "logcat", "-d"], stdout=log, timeout=15)
    except subprocess.TimeoutExpired as error:
        raise ValueError(f"Android test timed out. See {report}") from error
    finally:
        signal.signal(signal.SIGTERM, previous)
