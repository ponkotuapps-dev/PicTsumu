import io
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

from scripts import check_package as check
from scripts import upload_package as upload


def archive(name, data):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as out:
        out.writestr(name, data)
    return buffer.getvalue()


class PackageCheckTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.config = self.root / "forbiddenWords.json5"
        self.config.write_text('/* words */ [\n "secret", // local name\n "非公開",\n]', encoding="utf-8")
        self.apk = self.root / "example.apk"
        self.apk.write_bytes(archive("classes.dex", b"ordinary data"))

    def test_configuration(self):
        self.assertEqual(check.load_words(self.config), ["secret", "非公開"])
        for invalid in ('[""]', '{}', '[1]', '["secret"'):
            self.config.write_text(invalid, encoding="utf-8")
            with self.assertRaises(ValueError):
                check.load_words(self.config)
        with self.assertRaises(FileNotFoundError):
            check.load_words(self.root / "missing.json5")

    def test_split_word_in_nested_jar(self):
        self.apk.write_bytes(archive("libs/app.jar", archive("app.class", b"x" * 14 + b"SeCrEt")))
        with patch.object(check, "BLOCK", 16), self.assertRaisesRegex(ValueError, "app.jar!app.class"):
            check.PackageCheck(["secret"]).check([self.apk])

    def test_filename_and_utf16(self):
        self.apk.write_bytes(archive("Secret/path", "非公開".encode("utf-16le")))
        with self.assertRaises(ValueError) as error:
            check.PackageCheck(check.load_words(self.config)).check([self.apk])
        for word in ("secret", "非公開"):
            self.assertIn(word, str(error.exception))

    def test_msi_cabinet_with_opaque_entry_names(self):
        msi = self.root / "setup.msi"
        msi.write_bytes(b"installer")

        def extract(path, kind, target):
            if kind == "Compound":
                (Path(target) / "embedded").write_bytes(b"MSCF")
            else:
                self.assertEqual(kind, "Cab")
                (Path(target) / "file1").write_bytes(archive("app.class", b"secret"))

        with patch.object(check, "extract", side_effect=extract), self.assertRaisesRegex(
                ValueError, "embedded!file1!app.class"):
            check.PackageCheck(["secret"]).check([msi])

    def test_all_packages_checked_before_r2(self):
        second = self.root / "second.apk"
        second.write_bytes(archive("lib/native.so", b"secret"))
        with patch.object(upload, "ROOT", self.root), \
                patch.object(upload, "built_packages", return_value=[self.apk, second]), \
                patch.object(upload, "R2") as r2, patch("sys.argv", ["uploadPackage", "1.0.0"]):
            with self.assertRaisesRegex(SystemExit, "second.apk!lib/native.so"):
                upload.main()
            r2.assert_not_called()

    def test_clean_apk_and_corrupt_apk(self):
        check.PackageCheck(["secret"]).check([self.apk])
        self.apk.write_bytes(b"corrupt")
        with self.assertRaises(zipfile.BadZipFile):
            check.PackageCheck(["secret"]).check([self.apk])
