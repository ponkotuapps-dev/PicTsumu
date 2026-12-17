"""Rebuild third-party notices from versioned upstream sources, without executing them."""
import base64
from concurrent.futures import ThreadPoolExecutor
import hashlib
import io
import json
from pathlib import Path
import re
import time
from urllib.error import HTTPError
from urllib.request import urlopen
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
SOURCES = json.loads((ROOT / "oss/sources.json").read_text(encoding="utf-8"))


def download(url, offline=False):
    cache = ROOT / "cache/notice-sources" / hashlib.sha256(url.encode()).hexdigest()
    if offline:
        if not cache.is_file():
            raise ValueError(f"No cached source for {url}")
        return cache.read_bytes()
    for retry in range(3):
        try:
            with urlopen(url, timeout=30) as response:
                data = response.read()
            break
        except OSError as exc:
            if retry == 2 or isinstance(exc, HTTPError) and exc.code == 404:
                raise ValueError(f"Cannot retrieve {url}: {exc}") from exc
            time.sleep(2 ** retry)
    if not data or data.lstrip().lower().startswith((b"<!doctype html", b"<html")):
        raise ValueError(f"Expected a source file at {url}")
    cache.parent.mkdir(exist_ok=True, parents=True)
    cache.write_bytes(data)
    return data


def normalized(text):
    return ("\n".join(line.rstrip() for line in text.splitlines()).strip() + "\n").encode()


def capture(pattern, data):
    match = re.search(pattern, data, re.M)
    if not match:
        raise ValueError(f"Upstream format changed, missing {pattern}")
    return match[1]


def freetype(header):
    years = capture(r"Copyright \(C\) (1996-\d{4}) by", header)
    return f"""PicTsumu uses FreeType under the FreeType License (FTL).
Portions of this software are copyright © {years} The FreeType Project
(https://freetype.org). All rights reserved."""


def launch4j(data, version):
    with ZipFile(io.BytesIO(data)) as archive:
        return f"Launch4j {version}\n\n" + "\n\n".join(archive.read(f"launch4j-{version}-workdir-win32/{path}").decode().strip()
                           for path in ("head/LICENSE.txt", "w32api/MinGW.LICENSE.txt"))


def skia_deps(text):
    return dict(re.findall(r"""["']third_party/externals/([^"']+)["']\s*:\s*["']([^"']+)["']""", text))


def skia_project(version, raw):
    wrapper = SOURCES["skiko"].format(version=version)
    props = raw(wrapper + "/skiko/gradle.properties")
    if re.search(r"^dependencies\.skia\.(linux|windows)", props, re.M):
        raise ValueError("Review platform-specific Skia versions")
    tag = capture(r"^dependencies\.skia=([\w.-]+)$", props)
    project = SOURCES["skia"].format(version=tag)
    return project, skia_deps(raw(project + "/DEPS"))


def skiko(version, get, raw, ijg):
    wrapper = SOURCES["skiko"].format(version=version)
    project, deps = skia_project(version, raw)
    base = "https://github.com/JetBrains/skia/tree/" + project.rsplit("/", 1)[1] + "/"

    def external(name, path):
        url, rev = deps[name].rsplit("@", 1)
        if not re.fullmatch(r"https://[a-z0-9-]+\.googlesource\.com/[\w./-]+", url) or not re.fullmatch("[a-f0-9]{40}", rev):
            raise ValueError(f"Review Skia source for {name}: {url}")
        return base64.b64decode(get(f"{url}/+/{rev}/{path}?format=TEXT")).decode().strip()

    etc = "third_party/etc1/LICENSE"
    texts = [
        f"Skiko {version} — https://github.com/JetBrains/skiko/tree/v{version}\n" + raw(wrapper + "/NOTICE"),
        "Skia — " + base + "LICENSE\n" + raw(project + "/LICENSE"),
        """Notices for third-party components of this Skia build follow.
Some components are specific to a platform or build configuration.
Wuffs, SPIRV-Cross, piex and Highway use Apache License 2.0.""",
        external("wuffs", "LICENSE"),
        freetype(external("freetype", "include/freetype/freetype.h")),
        raw(project + "/include/third_party/vulkan/LICENSE"),
        raw(project + "/third_party/expat/LICENSE"),
        "sk-etc1\n" + base + etc + "\n\n" + raw(project + "/" + etc),
    ]
    with ThreadPoolExecutor(max_workers=6) as pool:
        notices = {name: pool.submit(external, name, path) for name, path in SOURCES["skiaNotices"].items()}
        for name, future in notices.items():
            texts.append(name + "\n" + deps[name] + "\n\n" + future.result())
            if name == "libjpeg-turbo":
                texts.extend([ijg, external(name, "README.ijg")])
    return "\n\n".join(texts), deps


def render(versions, output, get):
    def raw(path):
        return get("https://raw.githubusercontent.com/" + path).decode().strip()

    def source(name):
        ver = versions[name]
        return SOURCES[name].format(version=ver, tag=ver.replace(".", "-"))

    def write(name, text):
        if not text.strip():
            raise ValueError(f"Empty notice: {name}")
        (output / name).write_bytes(normalized(text))

    write("Colormath.txt", raw(source("colormath")))
    jna = source("jna")
    write("JNA.txt", f"Java Native Access (JNA) {versions['jna']} — Apache License 2.0\n\n"
          + raw(jna + "/LICENSE") + "\n\n" + raw(jna + "/native/libffi/LICENSE"))
    write("FreeType.txt", freetype(raw(source("freetype"))))
    write("Launch4j.txt", launch4j(get(source("launch4j")), versions["launch4j"]))
    ijg = "This software is based in part on the work of the Independent JPEG Group."
    write("IJG-notice.txt", ijg)
    write("IJG.txt", raw(source("libjpeg-turbo")))
    write("MPL-2.0.txt", raw(SOURCES["mpl"]))
    version = versions["okhttp"]
    psl = get("https://raw.githubusercontent.com/" + source("okhttp") + "/public_suffix_list.dat")
    (output / "public_suffix_list.dat").write_bytes(psl)
    date = capture(r"^// VERSION: ([0-9-]+)", psl.decode())
    commit = capture(r"^// COMMIT: ([0-9a-f]{40})", psl.decode())
    link = f"https://github.com/square/okhttp/blob/parent-{version}/okhttp/src/jvmTest"
    write("OkHttp-PSL.txt", f"""Public Suffix List (Mozilla Public License 2.0)
OkHttp {version} — publicsuffix.org, {date}, {commit}

The corresponding source data for PublicSuffixDatabase.list is included
as oss/public_suffix_list.dat in the application JAR or assets/oss/public_suffix_list.dat
in the APK. It may be extracted with a ZIP utility.
Source and generator:
{link}/resources/okhttp3/internal/publicsuffix/public_suffix_list.dat
{link}/kotlin/okhttp3/internal/publicsuffix/PublicSuffixListGenerator.kt

""" + raw(source("okhttp") + "/NOTICE"))
    text, deps = skiko(versions["skiko"], get, raw, ijg)
    write("Skiko.txt", text)
    return deps
