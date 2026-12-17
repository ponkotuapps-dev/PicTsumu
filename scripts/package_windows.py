"""Build the Windows MSI with two Launch4j launchers and an external x64 JVM."""
import hashlib
import shutil
import subprocess
import xml.etree.ElementTree as ET

UPGRADE_CODE = "1d803379-404f-3e33-814a-686abf3d3f0a"


def launch_config(output, console, version):
    config = ET.Element("launch4jConfig")

    def field(key, value):
        ET.SubElement(config, key).text = value

    field("headerType", "console" if console else "gui")
    field("dontWrapJar", "true")
    field("outfile", str(output.resolve()))
    field("stayAlive", "true")
    # Keep the caller's working directory for relative CLI inputs and outputs.
    if console:
        field("jar", "cli/picTsumuCli.jar")
        options = ["-Djava.awt.headless=true",
                   r'-Dpictsumu.renderer="%EXEDIR%\app\resources\pictsumu-renderer-cli.exe"']
    else:
        field("chdir", ".")
        cp = ET.SubElement(config, "classPath")
        ET.SubElement(cp, "mainClass").text = "dev.ponkotuapps.picTsumu.appJvm.MainKt"
        ET.SubElement(cp, "cp").text = "app/*.jar"
        options = [r'-Dcompose.application.resources.dir="%EXEDIR%\app\resources"',
                   "-Dcompose.application.configure.swing.globals=true",
                   r'-Dskiko.library.path="%EXEDIR%\app"']
    jre = ET.SubElement(config, "jre")
    ET.SubElement(jre, "path").text = "%JAVA_HOME%;%PATH%"
    ET.SubElement(jre, "requires64Bit").text = "true"
    ET.SubElement(jre, "minVersion").text = "21"
    for opt in [*options, f"-Djpackage.app-version={version}"]:
        ET.SubElement(jre, "opt").text = opt
    return ET.ElementTree(config)


def windows_image(root, image, work, version):
    target = work / "PicTsumu"
    app = target / "app"
    shutil.copytree(image / "app", app, ignore=shutil.ignore_patterns("PicTsumu.cfg", ".jpackage.xml"))
    (target / "cli").mkdir()
    shutil.copyfile(root / "cliJvm/build/libs/picTsumuCli-release.jar", target / "cli/picTsumuCli.jar")
    shutil.copyfile(root / "oss/Launch4j.txt", target / "Launch4j.txt")
    tools = root / "appJvm/build/launch4j"
    version_line = (target / "Launch4j.txt").read_text(encoding="utf-8").splitlines()[0]
    if not (tools / f"launch4j-{version_line.removeprefix('Launch4j ')}.jar").is_file():
        raise ValueError("Review Launch4j.txt with python3 -m scripts.update_oss --write")
    for name, console in (("PicTsumu", False), ("picTsumuCli", True)):
        exe = target / (name + ".exe")
        xml = work / (name + ".xml")
        launch_config(exe, console, version).write(xml, encoding="utf-8", xml_declaration=True)
        subprocess.run(["java", "-cp", str(tools / "*"), "net.sf.launch4j.Main", str(xml.resolve())], check=True)
        if not exe.is_file():
            raise ValueError(f"Launch4j did not create {exe}")
    return target


def wix_source(image, version):
    wix = ET.Element("Wix", xmlns="http://schemas.microsoft.com/wix/2006/wi")
    product = ET.SubElement(wix, "Product", Id="*", Name="PicTsumu", Language="1033",
                            Version=version, Manufacturer="ponkotuapps", UpgradeCode=UPGRADE_CODE)
    ET.SubElement(product, "Package", InstallerVersion="500", Compressed="yes", InstallScope="perMachine")
    ET.SubElement(product, "MajorUpgrade", DowngradeErrorMessage="A newer version of PicTsumu is installed.")
    ET.SubElement(product, "MediaTemplate", EmbedCab="yes")
    root = ET.SubElement(product, "Directory", Id="TARGETDIR", Name="SourceDir")
    program_files = ET.SubElement(root, "Directory", Id="ProgramFiles64Folder")
    install = ET.SubElement(program_files, "Directory", Id="INSTALLDIR", Name="PicTsumu")
    feature = ET.SubElement(product, "Feature", Id="ProductFeature", Title="PicTsumu", Level="1")
    directories = {image: install}
    for path in sorted(image.rglob("*")):
        relative = path.relative_to(image).as_posix()
        key = hashlib.sha256(relative.encode()).hexdigest()[:32]
        parent = directories[path.parent]
        if path.is_dir():
            directories[path] = ET.SubElement(parent, "Directory", Id="D" + key, Name=path.name)
        else:
            component = ET.SubElement(parent, "Component", Id="C" + key, Guid="*", Win64="yes")
            ET.SubElement(component, "File", Id="F" + key, KeyPath="yes", Source=str(path.resolve()))
            ET.SubElement(feature, "ComponentRef", Id="C" + key)
    return ET.ElementTree(wix)


def package_msi(root, image, work, version):
    target = windows_image(root, image, work, version)
    source = work / "installer.wxs"
    obj = work / "installer.wixobj"
    msi = work / "PicTsumu.msi"
    wix_source(target, version).write(source, encoding="utf-8", xml_declaration=True)
    subprocess.run(["candle.exe", "-arch", "x64", "-out", str(obj), str(source)], check=True)
    subprocess.run(["light.exe", "-out", str(msi), str(obj)], check=True)
    return msi
