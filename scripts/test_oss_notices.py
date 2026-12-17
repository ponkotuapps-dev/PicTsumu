import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

from scripts.oss_notices import archive_notices, supplement, verify_archive, verify_distribution
from scripts.package_debian import replace_catalogues


class NoticeTest(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)

    def write(self, name, data):
        path = self.root / name
        path.write_text(json.dumps(data), encoding="utf-8")
        return path

    def test_linux_notices_follow_the_renderer_in_debian_jar(self):
        for jpeg in ("libjpeg-turbo8", "libjpeg62-turbo"):
            names = ["libc6", "libgcc-s1", jpeg]
            for name in names:
                doc = self.root / name
                doc.mkdir(exist_ok=True)
                (doc / "copyright").write_text(f"Copyright for {name}", encoding="utf-8")
            native = self.write("native-dependencies.json", {"dependencies": [
                {"title": name, "version": "1", "licenses": []} for name in names
            ]})
            rust = self.write("rust-dependencies.json", {"dependencies": []})
            supplement(self.root, "linux", ("native", "rust"), docs=self.root)
            jar = self.root / "test.jar"
            with ZipFile(jar, "w") as archive:
                for path in (native, rust):
                    archive.writestr(path.name, "old")
            replace_catalogues(jar, self.root)
            with ZipFile(jar) as archive:
                entries = json.loads(archive.read(native.name))["dependencies"]
            self.assertEqual([e["title"] for e in entries], names)
            for entry in entries:
                self.assertTrue(entry["licenses"][0]["name"])
                self.assertIn("Copyright for " + entry["title"], entry["notice"])
            self.assertIn("GNU LESSER GENERAL PUBLIC LICENSE", entries[0]["notice"])
            self.assertIn("GNU GENERAL PUBLIC LICENSE", entries[1]["notice"])
            self.assertIn("GCC RUNTIME LIBRARY EXCEPTION", entries[1]["notice"])
            self.assertIn("Independent JPEG Group", entries[2]["notice"])

    def test_android_scope_version_and_existing_metadata(self):
        self.write("notices.json", [{"target": "android", "catalog": "gradle", "titles": ["a:b"],
                                     "version": "1", "license": "Fallback", "texts": ["notice.txt"]}])
        (self.root / "notice.txt").write_text("本文", encoding="utf-8")
        licenses = [{"name": "Original", "url": "https://example.org"}]
        path = self.write("gradle_dependencies.json", {"dependencies": [
            {"title": "a:b", "version": v, "licenses": licenses} for v in ("1",)
        ]})
        supplement(self.root, "android-arm64", ("gradle",), self.root)
        one, = json.loads(path.read_text(encoding="utf-8"))["dependencies"]
        self.assertEqual(one["licenses"], licenses)
        self.assertEqual(one["notice"], "本文")
        one["version"] = "2"
        self.write(path.name, {"dependencies": [one]})
        with self.assertRaisesRegex(ValueError, "Review OSS notice"):
            supplement(self.root, "android-arm64", ("gradle",), self.root)

    def test_missing_empty_or_ambiguous_notices_fail(self):
        self.write("rust-dependencies.json", {"dependencies": [{"title": "lib", "version": "1", "licenses": []}]})
        rule = {"target": "*", "catalog": "rust", "titles": ["lib"], "license": "MIT", "texts": ["notice.txt"]}
        self.write("notices.json", [rule])
        with self.assertRaisesRegex(ValueError, "Missing"):
            supplement(self.root, "windows", ("rust",), self.root)
        (self.root / "notice.txt").touch()
        with self.assertRaisesRegex(ValueError, "Empty"):
            supplement(self.root, "windows", ("rust",), self.root)
        self.write("notices.json", [rule, rule])
        with self.assertRaisesRegex(ValueError, "Ambiguous"):
            supplement(self.root, "windows", ("rust",), self.root)

    def test_nested_notices_survive_duplicate_resource_names(self):
        jar = self.root / "library.jar"
        with ZipFile(jar, "w") as archive:
            archive.writestr("META-INF/NOTICE", "credit")
            archive.writestr("META-INF/library/LICENSE.txt", "license")
            archive.writestr("License.class", b"\xff")
        aar = self.root / "android.aar"
        with ZipFile(aar, "w") as archive:
            archive.writestr("classes.jar", jar.read_bytes())
            archive.writestr("libs/helper.jar", jar.read_bytes())
            archive.writestr("META-INF/NOTICE", "additional")
        text = archive_notices([jar, aar], self.root)
        self.assertEqual(text.count("credit"), 1)
        self.assertIn("android.aar/libs/helper.jar/META-INF/NOTICE", text)
        self.assertIn("android.aar/classes.jar/META-INF/library/LICENSE.txt", text)
        self.assertIn("additional", text)

    def test_stale_public_suffix_source(self):
        jar = self.root / "okhttp.jar"
        with ZipFile(jar, "w") as archive:
            archive.writestr("publicsuffix/PublicSuffixDatabase.list", b"updated data")
        with self.assertRaisesRegex(ValueError, "Public Suffix List"):
            archive_notices([jar], self.root)

    def test_shrunk_android_resources_are_checked_by_content(self):
        apk = self.root / "app.apk"
        raw = self.root / "res/raw"
        assets = self.root / "assets"
        raw.mkdir(parents=True)
        (assets / "oss").mkdir(parents=True)
        with ZipFile(apk, "w") as archive:
            for i, key in enumerate(("gradle_dependencies", "native_dependencies", "rust_dependencies", "other_notices")):
                (raw / (key + ".json")).write_bytes(key.encode())
                archive.writestr(f"res/{i}.json", key)
            archive.writestr("assets/oss/NOTICE", "source")
        original = assets / "oss/NOTICE"
        original.write_bytes(b"source")
        verify_archive(apk, raw.parent, assets)
        original.write_bytes(b"edited")
        with self.assertRaisesRegex(ValueError, "oss/NOTICE"):
            verify_archive(apk, raw.parent, assets)
        (raw / "other_notices.json").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "other_notices"):
            verify_archive(apk, raw.parent, assets)

    def test_windows_package_excludes_embedded_java_and_requires_launcher_notice(self):
        image = self.root / "image"
        meta = image / "app/resources/java-runtime"
        meta.mkdir(parents=True)
        for module, jar in [("appJvm", image / "app/appJvm.jar"),
                            ("cliJvm", self.root / "cliJvm/build/libs/picTsumuCli-release.jar")]:
            directory = self.root / module / "build/generated/oss/main"
            directory.mkdir(parents=True)
            jar.parent.mkdir(exist_ok=True)
            with ZipFile(jar, "w") as archive:
                for name in ("gradle-dependencies", "native-dependencies", "rust-dependencies", "other-notices"):
                    data = json.dumps({"dependencies": [{"title": "Launch4j"}]}).encode()
                    (directory / (name + ".json")).write_bytes(data)
                    archive.writestr(name + ".json", data)
        with self.assertRaisesRegex(ValueError, "pictsumuSystemJava"):
            verify_distribution(self.root, image, True)
        meta.rmdir()
        verify_distribution(self.root, image, True)
