import json
import subprocess
import sys
import tempfile
import unittest
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path
from unittest.mock import patch

from scripts import release_package as release
from scripts import check_apk
from scripts import check_deb
from scripts.package_debian import replace_catalogues
from scripts import upload_package as uploader
from scripts.test_upload_package import MemoryBucket


class ReleaseBuildTest(unittest.TestCase):
    def test_windows_msi_uses_launch4j_and_external_java(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            gui = root / "appJvm/build/compose/binaries/main-release/app/PicTsumu"
            jar = root / "cliJvm/build/libs/picTsumuCli-release.jar"
            for file in (gui / "app/appJvm.jar", gui / "app/PicTsumu.cfg", gui / "app/.jpackage.xml",
                         gui / "runtime/bin/java.dll", gui / "PicTsumu.exe", jar, root / "oss/Launch4j.txt"):
                file.parent.mkdir(parents=True, exist_ok=True)
                file.write_bytes(b"original")

            (root / "oss/Launch4j.txt").write_text("Launch4j 3.50", encoding="utf-8")
            tools = root / "appJvm/build/launch4j"
            tools.mkdir()
            (tools / "launch4j-3.50.jar").touch()

            def run(command, **kwargs):
                if command[0] == "java":
                    config = ET.parse(command[-1])
                    exe = Path(config.findtext("outfile"))
                    self.assertEqual(config.findtext("jre/minVersion"), "21")
                    self.assertEqual(config.findtext("jre/requires64Bit"), "true")
                    self.assertEqual(config.findtext("jre/path"), "%JAVA_HOME%;%PATH%")
                    if exe.name == "PicTsumu.exe":
                        self.assertEqual(config.findtext("chdir"), ".")
                        self.assertEqual(config.findtext("headerType"), "gui")
                        self.assertEqual(config.findtext("classPath/cp"), "app/*.jar")
                    else:
                        self.assertIsNone(config.find("chdir"))
                        self.assertEqual(config.findtext("headerType"), "console")
                        self.assertEqual(config.findtext("jar"), "cli/picTsumuCli.jar")
                    exe.write_bytes(b"launcher")
                elif command[0] == "candle.exe":
                    xml = ET.parse(command[-1])
                    product = xml.find("{*}Product")
                    self.assertEqual(product.get("Version"), "0.0.1")
                    self.assertEqual(product.get("UpgradeCode"), "1d803379-404f-3e33-814a-686abf3d3f0a")
                    files = [Path(item.get("Source")) for item in xml.iterfind(".//{*}File")]
                    self.assertCountEqual([path.name for path in files], [
                        "PicTsumu.exe", "picTsumuCli.exe", "appJvm.jar", "picTsumuCli.jar", "Launch4j.txt"])
                    for path in files:
                        if path.suffix == ".exe":
                            self.assertEqual(path.read_bytes(), b"launcher")
                elif command[0] == "light.exe":
                    Path(command[2]).touch()

            with patch.object(release, "verify_distribution"), patch.object(release, "ROOT", root), \
                    patch("sys.platform", "win32"), patch("platform.machine", return_value="AMD64"), \
                    patch("subprocess.run", side_effect=run):
                self.assertEqual(release.build("1", root), [root / "PicTsumu-1-windows-amd64.msi"])
            self.assertEqual((gui / "PicTsumu.exe").read_bytes(), b"original")

    def test_connect_only_to_our_emulator(self):
        outputs = ["usb123 device product:phone transport_id:1\n"
                   "emulator-5560 device product:sdk transport_id:7\n", "ours\nOK\n", "1"]
        with patch("subprocess.check_output", side_effect=outputs) as run, \
                patch("subprocess.Popen") as process:
            process.poll.return_value = None
            self.assertEqual(check_apk.connect("adb", "emulator-5560", "ours", process), ["adb", "-t", "7"])
            self.assertEqual(run.call_args.args[0][:3], ["adb", "-t", "7"])
            run.side_effect = [outputs[0], "unrelated\nOK\n"]
            with self.assertRaisesRegex(ValueError, "Unexpected AVD"):
                check_apk.connect("adb", "emulator-5560", "ours", process)

    def test_clean_container_for_each_ubuntu(self):
        with tempfile.TemporaryDirectory() as tmp, patch.object(check_deb, "ROOT", Path(tmp)), \
                patch("subprocess.run") as run:
            package = Path(tmp) / "sample.deb"
            check_deb.check_deb(package, "1")
            self.assertEqual(run.call_count, 4)
            for i, ubuntu in enumerate(("24.04", "26.04")):
                build, test = run.call_args_list[2*i:2*i+2]
                self.assertTrue(build.kwargs["check"] and test.kwargs["check"])
                self.assertIn(f"BASE=ubuntu:{ubuntu}", build.args[0])
                command = test.args[0]
                self.assertEqual(command[:2], ["podman", "run"])
                self.assertIn("--rm", command)
                self.assertIn(f"{package.resolve()}:/tmp/pictsumu.deb:ro", command)
                self.assertEqual(command[-4:], [f"localhost/pictsumu-deb-test:ubuntu-{ubuntu}", "1", "ubuntu", ubuntu])

    def test_ubuntu_build_returns_all_four_packages(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            apk = root / "appAndroid/build/outputs/apk/release/appAndroid-release.apk"
            apk.parent.mkdir(parents=True)
            with zipfile.ZipFile(apk, "w") as archive:
                archive.writestr("lib/arm64-v8a/libtest.so", b"test")

            with patch.object(release, "verify_distribution"), patch.object(release, "ROOT", root), patch("sys.platform", "linux"), \
                    patch("platform.machine", return_value="x86_64"), patch("subprocess.run") as run, \
                    patch.object(release, "package_gui", return_value=root / "PicTsumu-7-ubuntu-amd64.deb") as gui, \
                    patch.object(release, "package_nox", return_value=root / "PicTsumu-7-ubuntu-amd64-nox.deb"), \
                    patch.object(release, "build_debian_nox", return_value=root / "PicTsumu-7-debian-amd64-nox.deb") as deb:
                files = release.build("7", root)
            gui.assert_called_once_with("7", root, root / "appJvm/build/compose/binaries/main-release/app/PicTsumu")
            self.assertIn("-PpictsumuSystemJava=true", run.call_args_list[1].args[0])
            deb.assert_called_once_with("7", root)
            self.assertCountEqual([p.name for p in files], [
                "PicTsumu-7-android-arm64.apk", "PicTsumu-7-ubuntu-amd64.deb",
                "PicTsumu-7-ubuntu-amd64-nox.deb", "PicTsumu-7-debian-amd64-nox.deb",
            ])

    def test_debian_replaces_only_renderer_catalogues(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            jar = root / "cli.jar"
            with zipfile.ZipFile(jar, "w") as archive:
                for name in ("native-dependencies.json", "rust-dependencies.json"):
                    archive.writestr(name, b"ubuntu")
                    (root / name).write_bytes(b"debian")
                archive.writestr("gradle-dependencies.json", b"shared")
            replace_catalogues(jar, root)
            with zipfile.ZipFile(jar) as archive:
                self.assertEqual(archive.read("native-dependencies.json"), b"debian")
                self.assertEqual(archive.read("rust-dependencies.json"), b"debian")
                self.assertEqual(archive.read("gradle-dependencies.json"), b"shared")

    def test_release_build_delegates_oss_to_gradle_and_runs_checks(self):
        for host in ("linux", "win32"):
            with self.subTest(host=host), tempfile.TemporaryDirectory() as tmp:
                out = Path(tmp)
                commands = []

                def run(command, **kwargs):
                    commands.append(command)
                    self.assertTrue(kwargs["check"])
                    if "check" in command:
                        raise subprocess.CalledProcessError(1, command)

                with patch("sys.platform", host), patch("platform.machine", return_value="x86_64"), \
                        patch("subprocess.run", side_effect=run), \
                        self.assertRaises(subprocess.CalledProcessError):
                    release.build("1", out)

                gradle = commands[-1]
                self.assertIn("detekt", gradle)
                self.assertIn("lint", gradle)
                self.assertIn(":appJvm:createReleaseDistributable", gradle)
                self.assertIn(":cliJvm:clean", gradle)
                self.assertEqual(":cliJvm:releaseJar" in gradle, host == "win32")
                self.assertFalse(any("OssMetadata" in arg for arg in gradle))
                self.assertFalse(any(cmd[0] == sys.executable for cmd in commands))
                self.assertEqual(":appAndroid:verifyReleaseApkSignature" in gradle, host == "linux")


class DiscardTest(unittest.TestCase):
    def setUp(self):
        self.bucket = MemoryBucket()
        self.r2 = self.enterContext(patch.object(uploader, "R2", return_value=self.bucket))
        self.build = self.enterContext(patch.object(release, "release"))

    def discard(self, version="1", *flags):
        with patch("sys.argv", ["releasePackage", version, "--discard", *flags]):
            release.main()
        self.build.assert_not_called()

    def test_partial_upload_and_retry(self):
        for suffix in ("", ".sha256", ".commitHash"):
            self.bucket.put_text("pictsumu/1/PicTsumu-1-windows-amd64.msi" + suffix, "old")
        self.bucket.put_text("pictsumu/1/subdir/extra", "extra")
        for key in ("pictsumu/10/file", "pictsumu/1.txt", "other/1/file"):
            self.bucket.put_text(key, "keep")
        self.discard()
        self.discard()
        self.assertEqual(self.bucket.keys(), {uploader.TOP, uploader.TOC, "pictsumu/10/file",
                                             "pictsumu/1.txt", "other/1/file"})

    def test_published_release_is_unlisted_before_deleting_files(self):
        for version, day in (("10", 13), ("1", 14)):
            key = f"pictsumu/{version}/file"
            self.bucket.put_text(key, "data")
            info = {"version": version, "production": True, "files": {key: "digest"},
                    "createdAt": f"2026-12-{day}T00:00:00Z"}
            self.bucket.put_json(f"pictsumu/{version}/info.json", json.dumps(info).encode())
        uploader.update_toc(self.bucket)
        self.assertEqual(self.bucket.read_info(uploader.TOP)[0]["version"], "1")
        delete = self.bucket.delete

        def interrupt(key):
            if key.endswith("/file"):
                raise OSError("interrupted")
            delete(key)

        with patch.object(self.bucket, "delete", side_effect=interrupt), self.assertRaisesRegex(SystemExit, "interrupted"):
            self.discard()
        for key in (uploader.TOP, uploader.TOC):
            self.assertEqual([entry["version"] for entry in self.bucket.read_info(key)], ["10"])
        self.assertIn("pictsumu/1/file", self.bucket.keys())
        self.discard()
        self.assertNotIn("pictsumu/1/file", self.bucket.keys())

    def test_invalid_discard_never_connects(self):
        for args in (("0",), ("../",), ("1", "--upload"), ("1", "--tag"), ("1", "--existingTag")):
            with self.subTest(args=args), patch("sys.stderr"), self.assertRaises(SystemExit) as error:
                self.discard(*args)
            self.assertEqual(error.exception.code, 2)
        self.r2.assert_not_called()
        self.build.assert_not_called()


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.repo = Path(tmp.name) / "src"
        self.repo.mkdir()
        for module in (release, uploader):
            self.enterContext(patch.object(module, "ROOT", self.repo))
        self.build = self.enterContext(patch.object(release, "build", side_effect=self.fake_build))
        self.r2 = self.enterContext(patch.object(uploader, "R2", return_value=MemoryBucket()))
        self.upload = self.enterContext(patch.object(release, "upload"))
        self.collect = self.enterContext(patch.object(release, "collect_symbols"))
        self.symbol_upload = self.enterContext(patch.object(release, "upload_symbols"))
        self.enterContext(patch.object(release, "hog_executable", return_value="hog"))
        self.deb_test = self.enterContext(patch.object(release, "check_deb"))
        self.apk_test = self.enterContext(patch.object(release, "check_apk"))
        self.msi_test = self.enterContext(patch.object(release, "check_msi"))
        self.version = self.repo / "common/src/buildConfig/java/dev/ponkotuapps/picTsumu/common/AppVersion.kt"
        self.version.parent.mkdir(parents=True)
        self.version.write_text('    const val versionCode = 1\n')
        (self.repo / "CHANGELOG.md").write_text("## 1\n")
        (self.repo / "forbiddenWords.json5").write_text('["forbidden"]')
        (self.repo / ".gitignore").write_text("/build/\n")
        self.git("init", "-q", "-b", "main")
        self.git("config", "user.email", "test@example.invalid")
        self.git("config", "user.name", "Local Test")
        self.git("config", "commit.gpgSign", "false")
        self.git("config", "tag.gpgSign", "false")
        self.git("init", "-q", "--bare", "../origin.git")
        self.git("remote", "add", "origin", "../origin.git")
        self.commit()

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.repo, text=True).strip()

    def commit(self):
        self.git("add", ".")
        self.git("commit", "-qm", "test")
        self.git("push", "-q", "origin", "main")

    def fake_build(self, version, directory, text="ok"):
        apk = directory / f"PicTsumu-{version}-android-arm64.apk"
        with zipfile.ZipFile(apk, "w") as archive:
            archive.writestr("classes.dex", text)
        return [apk]

    def test_msi_version(self):
        for code, expected in (
            (1, "0.0.1"), (2, "0.0.2"),
            (65535, "0.0.65535"), (65536, "0.1.0"),
            (16777215, "0.255.65535"), (16777216, "1.0.0"),
            (2100000000, "125.43.29952"),
        ):
            with self.subTest(code=code):
                self.assertEqual(release.msi_version(code), expected)

    def test_build_then_stage_then_tag(self):
        bucket = MemoryBucket()
        self.upload.side_effect = uploader.upload
        def fake_host_build(version, directory):
            windows = self.build.call_count == 2
            targets = [name for name in uploader.PACKAGES if name.endswith(".msi") == windows]
            paths = [directory / f"PicTsumu-{version}-{target}" for target in targets]
            for path in paths:
                path.write_bytes(path.name.encode())
            return paths

        self.build.side_effect = fake_host_build
        with patch.object(uploader, "R2", return_value=bucket), patch.object(release.PackageCheck, "check"):
            with patch("sys.argv", ["releasePackage", "1"]):
                release.main()
            self.upload.assert_not_called()
            self.symbol_upload.assert_not_called()
            self.assertEqual(self.deb_test.call_count, 3)
            path, version = self.apk_test.call_args.args
            self.assertEqual((path.name, version), ("PicTsumu-1-android-arm64.apk", "1"))
            self.assertEqual(self.git("tag"), "")
            self.assertEqual(self.git("ls-remote", "--tags", "origin"), "")

            with patch("sys.argv", ["releasePackage", "1", "--upload"]):
                release.main()
            self.assertEqual(bucket.uploads, ["pictsumu/1/PicTsumu-1-windows-amd64.msi"])
            self.symbol_upload.assert_called_once_with(self.collect.return_value, "1")
            self.assertEqual(self.deb_test.call_count, 3)
            self.assertEqual(self.apk_test.call_count, 1)
            path, version, product_version = self.msi_test.call_args.args
            self.assertEqual((path.name, version, product_version),
                             ("PicTsumu-1-windows-amd64.msi", "1", "0.0.1"))
            self.assertEqual(self.git("tag"), "")
            self.assertEqual(self.git("ls-remote", "--tags", "origin"), "")
            with self.assertRaisesRegex(ValueError, "Missing"):
                uploader.publish(bucket, "1", False)

            with patch("sys.argv", ["releasePackage", "1", "--upload", "--tag"]):
                release.main()
            self.assertEqual(uploader.remote_commit("1"), self.git("rev-parse", "HEAD"))
            self.assertEqual(len(bucket.uploads), 5)
            self.assertEqual(self.deb_test.call_count, 6)
            self.assertEqual(self.apk_test.call_count, 2)
            uploader.publish(bucket, "1", True)
            self.assertEqual(bucket.read_info("pictsumu/1/info.json")["commitHash"], self.git("rev-parse", "HEAD"))

    def test_mapping_failure_blocks_package_upload_and_tag(self):
        self.symbol_upload.side_effect = subprocess.CalledProcessError(1, ["hog"])
        with self.assertRaises(subprocess.CalledProcessError):
            release.release("1", False, True, create_tag=True)
        self.upload.assert_not_called()
        self.assertEqual(self.git("tag"), "")

    def test_apk_failure_blocks_recording_upload_and_tag(self):
        self.apk_test.side_effect = subprocess.CalledProcessError(1, ["adb"])
        with patch.object(release, "record_build") as record, self.assertRaises(subprocess.CalledProcessError):
            release.release("1", False, True, create_tag=True)
        record.assert_not_called()
        self.symbol_upload.assert_not_called()
        self.upload.assert_not_called()
        self.assertEqual(self.git("tag"), "")

    def test_deb_failure_blocks_recording_upload_and_tag(self):
        self.build.side_effect = lambda version, directory: [directory / "package.deb"]
        self.deb_test.side_effect = subprocess.CalledProcessError(1, ["podman", "run"])
        with patch.object(release.PackageCheck, "check"), patch.object(release, "record_build") as record, \
                self.assertRaises(subprocess.CalledProcessError):
            release.release("1", False, True, create_tag=True)
        record.assert_not_called()
        self.upload.assert_not_called()
        self.assertEqual(self.git("tag"), "")
        self.assertEqual(self.git("ls-remote", "--tags", "origin"), "")

    def test_msi_failure_blocks_recording_upload_and_tag(self):
        self.build.side_effect = lambda version, directory: [directory / "package.msi"]
        self.msi_test.side_effect = subprocess.CalledProcessError(1, ["powershell.exe"])
        with patch.object(release.PackageCheck, "check"), patch.object(release, "record_build") as record, \
                self.assertRaises(subprocess.CalledProcessError):
            release.release("1", False, True, create_tag=True)
        record.assert_not_called()
        self.upload.assert_not_called()
        self.assertEqual(self.git("tag"), "")
        self.assertEqual(self.git("ls-remote", "--tags", "origin"), "")

    def test_local_build_does_not_contact_r2(self):
        release.release("1", False, False)
        self.r2.assert_not_called()
        self.symbol_upload.assert_not_called()

    def test_other_host_upload_during_build_does_not_block_staging(self):
        bucket = self.r2.return_value

        def concurrent_upload(version, directory):
            bucket.put_text("pictsumu/1/PicTsumu-1-debian-amd64-nox.deb.commitHash", "a" * 40)
            return self.fake_build(version, directory)

        self.build.side_effect = concurrent_upload
        self.upload.side_effect = uploader.upload
        release.release("1", False, True, create_tag=True)
        self.build.assert_called_once()
        self.symbol_upload.assert_called_once()
        self.assertEqual(bucket.uploads, ["pictsumu/1/PicTsumu-1-android-arm64.apk"])
        self.assertEqual(self.git("tag"), "v1")
        with self.assertRaisesRegex(ValueError, "Missing R2 package"):
            uploader.publish(bucket, "1", False)

    def test_other_host_mismatch_blocks_only_publication(self):
        bucket = self.r2.return_value
        key = "pictsumu/1/PicTsumu-1-windows-amd64.msi"
        bucket.objects[key] = b"old"
        bucket.put_text(key + ".sha256", bucket.file_digest(key))
        bucket.put_text(key + ".commitHash", "a" * 40)
        self.upload.side_effect = uploader.upload
        release.release("1", False, True, create_tag=True)
        self.assertEqual(bucket.read_text(key + ".commitHash"), "a" * 40)
        with self.assertRaisesRegex(ValueError, "commitHash"):
            uploader.publish(bucket, "1", False)
        self.assertFalse(any(k.endswith(".json") for k in bucket.keys()))

    def test_release_and_existing_tag(self):
        self.git("tag", "unrelated")
        with patch("sys.argv", ["releasePackage", "1", "--tag"]):
            release.main()
        self.assertEqual(self.git("ls-remote", "--tags", "origin"),
                         self.git("rev-parse", "HEAD") + "\trefs/tags/v1")
        self.upload.assert_not_called()
        with self.assertRaisesRegex(ValueError, "already exists"):
            release.release("1", False, False)
        self.git("commit", "--allow-empty", "-qm", "move main forward")
        with self.assertRaisesRegex(ValueError, "HEAD does not match"):
            release.release("1", True, True)
        self.git("checkout", "-q", "--detach", "v1")
        release.release("1", True, True)
        self.upload.assert_called_once_with("1", [self.repo / "build/uploadPackage/1/PicTsumu-1-android-arm64.apk"])

    def test_saved_build_commit_survives_checkout_change(self):
        release.release("1", False, False, create_tag=True)
        commit = self.git("rev-parse", "HEAD")
        self.git("commit", "--allow-empty", "-qm", "advance")
        apk = self.repo / "build/uploadPackage/1/PicTsumu-1-android-arm64.apk"
        self.assertEqual(uploader.sidecar(apk, ".commitHash").read_text().strip(), commit)
        self.assertEqual(uploader.remote_commit("1"), commit)
        with apk.open("rb") as stream:
            self.assertEqual(uploader.sidecar(apk, ".sha256").read_text().strip(), uploader.sha256(stream))

    def test_annotated_remote_tag(self):
        self.git("tag", "-a", "v1", "-m", "test")
        self.git("push", "-q", "origin", "refs/tags/v1")
        self.assertEqual(uploader.remote_commit("1"), self.git("rev-parse", "HEAD"))
        with self.assertRaisesRegex(ValueError, "Missing"):
            uploader.remote_commit("2")

    def test_local_only_tag_is_not_an_existing_release(self):
        self.git("tag", "v1")
        with self.assertRaisesRegex(ValueError, "on origin"):
            release.release("1", True, False)
        self.build.assert_not_called()

    def test_dirty_or_unpushed_head(self):
        (self.repo / "untracked").touch()
        with self.assertRaisesRegex(ValueError, "working tree"):
            release.release("1", False, False)
        self.git("add", "untracked")
        with self.assertRaisesRegex(ValueError, "working tree"):
            release.release("1", False, False)
        self.git("commit", "-qm", "local only")
        with self.assertRaisesRegex(ValueError, "origin/main"):
            release.release("1", False, False)
        self.build.assert_not_called()

    def test_version_and_changelog(self):
        with self.assertRaisesRegex(ValueError, "versionCode"):
            release.release("2", False, False)
        (self.repo / "CHANGELOG.md").write_text("## 11\n")
        self.commit()
        with self.assertRaisesRegex(ValueError, "CHANGELOG"):
            release.release("1", False, False)
        self.build.assert_not_called()

    def test_dirty_after_build(self):
        def dirty(version, directory):
            self.version.touch()
            (self.repo / "unexpected").touch()
            return self.fake_build(version, directory)

        self.build.side_effect = dirty
        with self.assertRaisesRegex(ValueError, "working tree"):
            release.release("1", False, True, create_tag=True)
        self.assertEqual(self.git("tag"), "")
        self.upload.assert_not_called()

    def test_forbidden_word_prevents_tag_and_upload(self):
        self.build.side_effect = lambda v, d: self.fake_build(v, d, "forbidden")
        with self.assertRaisesRegex(ValueError, "forbidden"):
            release.release("1", False, True, create_tag=True)
        self.assertEqual(self.git("tag"), "")
        self.upload.assert_not_called()

    def test_retry_rebuilds_before_upload(self):
        self.upload.side_effect = OSError("network interrupted")
        with self.assertRaises(OSError):
            release.release("1", False, True, create_tag=True)
        self.assertEqual(self.git("ls-remote", "--tags", "origin"), "")
        self.assertEqual(self.git("tag"), "")
        apk = self.repo / "build/uploadPackage/1/PicTsumu-1-android-arm64.apk"
        apk.write_bytes(b"stale package")
        self.upload.side_effect = None
        with patch("sys.argv", ["releasePackage", "1", "--upload", "--tag"]):
            release.main()
        self.assertEqual(self.build.call_count, 2)
        self.assertEqual(self.upload.call_count, 2)
        self.upload.assert_called_with("1", [apk])
        self.assertTrue(zipfile.is_zipfile(apk))
        self.assertEqual(uploader.remote_commit("1"), self.git("rev-parse", "HEAD"))
