#!/usr/bin/env python3
"""Measure the Windows renderer and independently verify every output pixel."""
import argparse
import ctypes as ct
from ctypes import wintypes
import json
import os
from pathlib import Path
import platform
import shutil
import struct
import subprocess
import tempfile
import time
import zlib


ROOT = Path(__file__).resolve().parents[2]
EXIF = bytes.fromhex("49492a0008000000010012010300010000000600000000000000")
SAMPLE_SECONDS = 0.2


class ProcessMemory(ct.Structure):
    _fields_ = [
        ("size", wintypes.DWORD),
        ("faults", wintypes.DWORD),
        *[(name, ct.c_size_t) for name in (
            "peak_working_set", "working_set", "peak_paged_pool", "paged_pool",
            "peak_nonpaged_pool", "nonpaged_pool", "commit", "peak_commit",
        )],
    ]


class ProcessIO(ct.Structure):
    _fields_ = [(name, ct.c_uint64) for name in (
        "reads", "writes", "others", "read_bytes", "write_bytes", "other_bytes",
    )]


def compile_helpers(args, work, log):
    compiler = [args.cc, "-O2", "-static", "-I", args.native_prefix / "include",
                "-L", args.native_prefix / "lib"]
    env = dict(os.environ, PATH=f"{args.cc.parent}{os.pathsep}{os.environ.get('PATH', '')}")
    sources = ROOT / "tests/stress"
    core = ROOT / "renderer/core/src"
    generator = work / "generate.exe"
    if args.format == "progressive-jpeg":
        command = [*compiler, "-municode", "-I", core / "work", "-o", generator,
                   sources / "generate_progressive_jpeg.c", core / "codecs/work_file.c", "-ljpeg"]
    else:
        command = [*compiler, "-o", generator, sources / "generate_coordinate_png.c", "-lpng16", "-lz"]
    subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, env=env, check=True)
    decoder = ("decode", "webp_to_ppm.c", ["-lwebp", "-lsharpyuv"]) if args.format == "webp" else (
        "decode", "png_to_ppm_rows.c", ["-lpng16", "-lz"])
    verifier = "verify_tiled_ppm.c" if args.format in ("webp", "tiled") else "verify_rotated_pattern_ppm.c"
    for name, filename, libraries in (decoder, ("verify", verifier, [])):
        subprocess.run([*compiler, "-o", work / f"{name}.exe", sources / filename, *libraries],
                       stdout=log, stderr=subprocess.STDOUT, env=env, check=True)
    if args.commit_limit_mib:
        subprocess.run([*compiler, "-municode", "-o", work / "render-job.exe",
                        sources / "windows_render_job.c", "-lpsapi"],
                       stdout=log, stderr=subprocess.STDOUT, env=env, check=True)


def generate_input(args, work, log):
    jpeg = args.format == "progressive-jpeg"
    base, source = work / "unrotated", work / ("input.jpg" if jpeg else "input.png")
    if args.format in ("webp", "tiled"):
        subprocess.run([work / "generate.exe", source, str(args.width), str(args.height),
                        *(["--noise"] if args.format == "webp" else [])], stderr=log, check=True)
        return source
    command = [work / "generate.exe", base, str(args.width), str(args.height)]
    command.extend([work, "--noise"] if jpeg else ["--adam7"])
    subprocess.run(command, stderr=log, check=True)
    with base.open("rb") as src, source.open("wb") as out:
        if jpeg:
            if src.read(2) != b"\xff\xd8":
                raise ValueError("expected JPEG SOI")
            payload = b"Exif\0\0" + EXIF
            out.write(b"\xff\xd8\xff\xe1" + struct.pack(">H", len(payload) + 2) + payload)
        else:
            header = src.read(33)
            if (len(header) != 33 or header[:8] != b"\x89PNG\r\n\x1a\n" or header[12:16] != b"IHDR"
                    or header[28] != 1 or struct.unpack(">II", header[16:24]) != (args.width, args.height)):
                raise ValueError("expected Adam7 PNG with requested dimensions")
            chunk = b"eXIf" + EXIF
            out.write(header + struct.pack(">I", len(EXIF)) + chunk + struct.pack(">I", zlib.crc32(chunk)))
        shutil.copyfileobj(src, out, 1024 * 1024)
    base.unlink()
    return source


def render(args, work, commands, output, log):
    request = work / "request.json"
    settings = {"filePath": str(output)}
    if output.suffix == ".webp":
        settings.update(format="webp", quality=100)
    else:
        settings.update(format="png", compressionLevel=1)
    request.write_text(json.dumps({
        "version": 1, "workDir": str(work), "output": settings, "drawCommands": commands,
    }), encoding="utf-8")
    memory_info = ct.WinDLL("psapi", use_last_error=True).GetProcessMemoryInfo
    memory_info.argtypes = (wintypes.HANDLE, ct.POINTER(ProcessMemory), wintypes.DWORD)
    io_info = ct.WinDLL("kernel32", use_last_error=True).GetProcessIoCounters
    io_info.argtypes = (wintypes.HANDLE, ct.POINTER(ProcessIO))
    memory, io = ProcessMemory(), ProcessIO()
    memory.size = ct.sizeof(memory)
    peak_named_bytes = 0
    start = time.monotonic()
    counters = work / "job-counters.json"
    command = [args.renderer, "render", request]
    if args.commit_limit_mib:
        command = [work / "render-job.exe", args.renderer, request, str(args.commit_limit_mib), counters]
    with subprocess.Popen(command, stdout=log, stderr=subprocess.STDOUT) as child:
        try:
            while child.poll() is None:
                named_bytes = 0
                for entry in work.iterdir():
                    if entry.name.startswith((".pictsumu", "pictsumu-")):
                        for path in entry.rglob("*") if entry.is_dir() else (entry,):
                            try:
                                if path.is_file():
                                    named_bytes += path.stat().st_size
                            except FileNotFoundError:
                                pass
                peak_named_bytes = max(peak_named_bytes, named_bytes)
                time.sleep(SAMPLE_SECONDS)
            if child.returncode:
                raise subprocess.CalledProcessError(child.returncode, child.args)
            if args.commit_limit_mib:
                values = json.loads(counters.read_text(encoding="utf-8"))
            else:
                # CPython keeps the Windows process handle open after the child exits.
                handle = wintypes.HANDLE(int(child._handle))
                if not memory_info(handle, ct.byref(memory), memory.size) or not io_info(handle, ct.byref(io)):
                    raise ct.WinError(ct.get_last_error())
                values = {
                    "peak_working_set_bytes": memory.peak_working_set, "peak_commit_bytes": memory.peak_commit,
                    "read_transfer_bytes": io.read_bytes, "write_transfer_bytes": io.write_bytes,
                }
        finally:
            if child.poll() is None:
                child.kill()
    return {
        **values,
        "render_seconds": time.monotonic() - start,
        "sampled_peak_named_work_bytes": peak_named_bytes, "sample_interval_seconds": SAMPLE_SECONDS,
        "commit_limit_mib": args.commit_limit_mib,
    }


def draw(source, left, top, width, height):
    return {"type": "image", "filePath": str(source), "left": left, "top": top,
            "right": left + width, "bottom": top + height}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--renderer", type=Path, required=True)
    parser.add_argument("--cc", type=Path, required=True)
    parser.add_argument("--native-prefix", type=Path, required=True)
    parser.add_argument("--format", choices=("adam7", "progressive-jpeg", "webp", "tiled"), required=True)
    parser.add_argument("--width", type=int, required=True)
    parser.add_argument("--height", type=int, required=True)
    parser.add_argument("--columns", type=int, default=1, help="number of distinct tile inputs in each tiled row")
    parser.add_argument("--rows", type=int, default=1, help="number of tiled rows")
    parser.add_argument("--commit-limit-mib", type=int, default=0, help="renderer process commit limit; 0 leaves it unchanged")
    parser.add_argument("--report-dir", type=Path, required=True)
    args = parser.parse_args()
    if os.name != "nt" or min(args.width, args.height) <= 0:
        parser.error("requires Windows and positive dimensions")
    if args.commit_limit_mib < 0:
        parser.error("commit limit cannot be negative")
    if args.format in ("webp", "tiled") and args.width != args.height:
        parser.error("WebP and tiled cases require square source images")
    if min(args.columns, args.rows) <= 0 or (args.format != "tiled" and (args.columns, args.rows) != (1, 1)):
        parser.error("only tiled runs accept custom positive row and column counts")
    args.renderer = args.renderer.resolve(strict=True)
    args.cc = args.cc.resolve(strict=True)
    args.native_prefix = args.native_prefix.resolve(strict=True)
    report_dir = args.report_dir.resolve()
    report_dir.mkdir()
    start = time.monotonic()
    with tempfile.TemporaryDirectory(prefix="work-", dir=report_dir) as temporary:
        work = Path(temporary)
        with (report_dir / "compile.log").open("wb") as log:
            compile_helpers(args, work, log)
        with (report_dir / "generate.log").open("wb") as log:
            source = generate_input(args, work, log)
        inputs = [source]
        preparation = None
        if args.format == "webp":
            first = work / "input.webp"
            with (report_dir / "prepare-webp.log").open("wb") as log:
                preparation = render(args, work, [draw(source, 0, 0, args.width, args.height)], first, log)
            inputs = [first]
            output = work / "output.webp"
            commands = [draw(first, 0, 0, args.width, args.height)]
            verify_args = [str(args.width), "1", "1", "--noise"]
            output_width, output_height = args.width, args.height
        elif args.format == "tiled":
            for column in range(1, args.columns):
                copy = work / f"input-{column}.png"
                shutil.copyfile(source, copy)
                inputs.append(copy)
            output = work / "output.png"
            commands = [draw(path, column * args.width, row * args.height, args.width, args.height)
                        for row in range(args.rows) for column, path in enumerate(inputs)]
            verify_args = [str(args.width), str(args.columns), str(args.rows)]
            output_width, output_height = args.width * args.columns, args.height * args.rows
        else:
            output = work / "output.png"
            commands = [draw(source, 0, 0, args.height, args.width)]
            pattern = "--noise" if args.format == "progressive-jpeg" else "--wide-coordinates"
            verify_args = [str(args.width), str(args.height), pattern]
            output_width, output_height = args.height, args.width
        with (report_dir / "render.log").open("wb") as log:
            values = render(args, work, commands, output, log)
        with (report_dir / "verify.log").open("wb") as log:
            with subprocess.Popen([work / "decode.exe", output], stdout=subprocess.PIPE, stderr=log) as decoder:
                try:
                    result = subprocess.run([work / "verify.exe", *verify_args],
                                            stdin=decoder.stdout, stdout=log, stderr=log)
                finally:
                    decoder.stdout.close()
                if decoder.wait() or result.returncode:
                    raise RuntimeError("pixel verification failed")
        values.update(os=platform.platform(), renderer=str(args.renderer), input_format=args.format,
                      width=output_width, height=output_height, rgba_bytes=output_width * output_height * 4,
                      inputs=len(inputs), commands=len(commands), prepare_webp=preparation,
                      input_bytes=sum(path.stat().st_size for path in inputs), output_bytes=output.stat().st_size,
                      total_seconds=time.monotonic() - start,
                      verification=(report_dir / "verify.log").read_text().splitlines()[-1])
    report = json.dumps(values, indent=2)
    (report_dir / "report.json").write_text(report + "\n", encoding="utf-8")
    print(report)


if __name__ == "__main__":
    main()
