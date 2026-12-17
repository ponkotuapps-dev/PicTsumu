import json
from pathlib import Path
import shutil
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile

from scripts import update_oss as update


class UpdateTest(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.modules = {"net.sf.launch4j:launch4j": {"3.50"}, "a:jvm": {"2"}, "a:android": {"2"}}
        self.rules = [
            {"source": "a", "catalog": "gradle", "titles": ["a:jvm", "a:android"], "version": "1"},
            {"source": "jpeg", "catalog": "native", "target": "android", "version": "3"},
        ]

    def test_mixed_or_missing_versions(self):
        for versions in ({"3"}, set()):
            with self.subTest(versions=versions):
                self.modules["a:jvm"] = versions
                self.modules["a:android"] = {"2"} if versions else set()
                with self.assertRaisesRegex(ValueError, "Review a"):
                    update.versions_for(self.rules, self.modules, self.root)

    def test_port_revision_and_ci_fallback(self):
        def version():
            return update.versions_for(self.rules, self.modules, self.root)["jpeg"]
        self.assertEqual("3", version())
        for trip, upstream in (("arm64-android", "4#1"), ("x64-android", "4#2")):
            file = self.root / "installed" / trip / "share/jpeg/vcpkg.spdx.json"
            file.parent.mkdir(parents=True)
            file.write_text(json.dumps({"packages": [{"name": "jpeg", "versionInfo": upstream}]}))
        self.assertEqual("4", version())
        file.write_text(json.dumps({"packages": [{"name": "jpeg", "versionInfo": "5"}]}))
        with self.assertRaisesRegex(ValueError, "Review jpeg"):
            version()

    def test_report_includes_license_changes_at_same_version(self):
        self.assertEqual(["lib: 1 (MIT) → 1 (Apache-2.0)"],
                         list(update.changes({"lib": {("1", "MIT")}}, {"lib": {("1", "Apache-2.0")}})))

    def test_check_write_and_invalid_source(self):
        for name in update.notice_sources.SOURCES["standardSha256"]:
            shutil.copyfile(update.OSS / name, self.root / name)
        rules = self.root / "notices.json"
        rules.write_text(json.dumps(self.rules))
        original = rules.read_bytes()
        archive = self.root / "lib.jar"
        with ZipFile(archive, "w") as jar:
            jar.writestr("test/PublicSuffixDatabase.list", b"\x00\x00\x00\x04org\n\x00\x00\x00\x00")

        def render(versions, output, get):
            (output / "public_suffix_list.dat").write_bytes(get())
            return {}

        def run(source, write):
            with patch.object(update.notice_sources, "render", render):
                return update.regenerate(self.root, self.modules, [archive], lambda: source, write)[0]

        with self.assertRaisesRegex(ValueError, "Public Suffix"):
            run(b"net", True)
        self.assertEqual(original, rules.read_bytes())
        self.assertFalse((self.root / "public_suffix_list.dat").exists())
        self.assertIn("notices.json", run(b"org", False))
        self.assertEqual(original, rules.read_bytes())
        run(b"org", True)
        self.assertEqual("2", json.loads(rules.read_bytes())[0]["version"])
        self.assertEqual([], run(b"org", False))
        (self.root / "GPL-3.txt").write_text("changed")
        with self.assertRaisesRegex(ValueError, "GPL-3"):
            run(b"org", True)
