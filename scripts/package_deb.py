"""Build Ubuntu and Debian packages using the system Java runtime."""
import json
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

JAVA = """java_cmd=java
if [ -n "$JAVA_HOME" ]; then
    java_cmd="$JAVA_HOME/bin/java"
fi
"""


def build_deb(root, version, dest, jar, binaries, runtime, description):
    work = root.parent.parent
    name = root.name
    (root / "DEBIAN").mkdir(exist_ok=True)
    doc = root / "usr/share/doc" / name
    doc.mkdir(parents=True)
    with zipfile.ZipFile(jar) as archive, (doc / "copyright").open("w", encoding="utf-8") as copyright_file:
        for catalog in ("other-notices", "gradle-dependencies", "rust-dependencies", "native-dependencies"):
            for entry in json.loads(archive.read(catalog + ".json"))["dependencies"]:
                if entry.get("notice"):
                    print(entry["title"], entry["version"], file=copyright_file)
                    print(entry["notice"], file=copyright_file, end="\n\n")
    (work / "debian/control").write_text(f"Source: {name}\n")
    deps = subprocess.check_output(
        ["dpkg-shlibdeps", "-O", *(file.relative_to(work) for file in binaries)], cwd=work, text=True
    ).strip()
    if not deps.startswith("shlibs:Depends="):
        raise ValueError(f"Cannot determine native dependencies: {deps}")
    (root / "DEBIAN/control").write_text(f"""Package: {name}
Version: {version}
Architecture: amd64
Section: graphics
Priority: optional
Maintainer: ponkotuapps <jinz@ponkotuapps.dev>
Homepage: https://pictsumu.ponkotuapps.dev/
Depends: {runtime} (>= 21), {deps.split('=', 1)[1]}
Description: {description}
""")
    (root / "DEBIAN/control").chmod(0o644)
    package = work / dest.name
    subprocess.run(["dpkg-deb", "--root-owner-group", "--build", root, package], check=True)
    package.replace(dest)
    return dest


def package_gui(version, out, image):
    dest = out / f"PicTsumu-{version}-ubuntu-amd64.deb"
    with tempfile.TemporaryDirectory(dir=out) as temp:
        root = Path(temp).resolve() / "debian/pictsumu"
        prefix = root / "opt/pictsumu"
        app = prefix / "lib/app"
        # Exclude the jpackage launcher, its native support library and the private runtime.
        shutil.copytree(image / "lib/app", app)
        shutil.copyfile(image / "lib/PicTsumu.png", prefix / "lib/PicTsumu.png")
        launcher = prefix / "bin/PicTsumu"
        launcher.parent.mkdir()
        launcher.write_text("""#!/bin/sh
app=$(CDPATH= cd -P -- "$(dirname -- "$0")/../lib/app" && pwd) || exit 1
""" + JAVA + f'''exec "$java_cmd" -Djpackage.app-version={version} \\
    -Dcompose.application.resources.dir="$app/resources" \\
    -Dcompose.application.configure.swing.globals=true -Dskiko.library.path="$app" \\
    -cp "$app/appJvm.jar:$app/*" dev.ponkotuapps.picTsumu.appJvm.MainKt "$@"
''')
        launcher.chmod(0o755)
        (app / "PicTsumu.cfg").unlink()
        binaries = [app / "resources/pictsumu-renderer-cli", *app.glob("*.so")]
        return build_deb(root, version, dest, app / "appJvm.jar", binaries,
                         "java-runtime", "PicTsumu graphical image compositor")
