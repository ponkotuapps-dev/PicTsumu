import json
import tempfile
import unittest
from datetime import datetime
from pathlib import Path
from unittest.mock import Mock, patch

from scripts import upload_package as package


class MemoryBucket:
    def __init__(self):
        self.objects = {}
        self.uploads = []

    def keys(self):
        return set(self.objects)

    def read_info(self, key):
        return json.loads(self.objects[key])

    def put_json(self, key, data):
        self.objects[key] = data

    def put_file(self, key, path):
        self.uploads.append(key)
        self.objects[key] = path.read_bytes()


class UploadTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.base = Path(temp.name)
        self.bucket = MemoryBucket()

    def build(self, version, targets=package.PACKAGES):
        paths = []
        for target in targets:
            path = self.base / f"PicTsumu-{version}-{target}"
            path.write_bytes(b"abc")
            paths.append(path)
        return paths

    def test_two_hosts_and_retry(self):
        paths = self.build("1.0.0")
        key = "pictsumu/1.0.0/info.json"
        package.publish(self.bucket, "1.0.0", paths[:2], None)
        first = self.bucket.read_info(key)
        self.assertFalse(first["production"])
        self.assertIsNotNone(datetime.fromisoformat(first["createdAt"]).tzinfo)
        self.assertEqual(first["files"]["pictsumu/1.0.0/PicTsumu-1.0.0-android-arm64.apk"],
                         "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        package.publish(self.bucket, "1.0.0", paths[2:], True)
        package.publish(self.bucket, "1.0.0", paths, None)
        info = self.bucket.read_info(key)
        self.assertTrue(info["production"])
        self.assertEqual(info["createdAt"], first["createdAt"])
        self.assertEqual(len(info["files"]), 3)
        self.assertEqual(len(self.bucket.uploads), 3)
        paths[0].write_bytes(b"changed")
        package.publish(self.bucket, "1.0.0", paths, None)
        self.assertEqual(self.bucket.uploads[3:], ["pictsumu/1.0.0/" + paths[0].name])

    def test_incomplete_stable(self):
        with self.assertRaisesRegex(ValueError, "windows-amd64.msi"):
            package.publish(self.bucket, "1.0.0", self.build("1.0.0")[:2], True)
        self.assertEqual(self.bucket.objects, {})

    def run_flag(self, flag):
        with patch.object(package, "R2", return_value=self.bucket), \
                patch.object(package, "build", side_effect=AssertionError("unexpected build")), \
                patch("sys.argv", ["uploadPackage", "1.0.0", flag]):
            package.main()

    def test_production_refreshes_toc_without_rebuilding(self):
        package.publish(self.bucket, "1.0.0", self.build("1.0.0"), True)
        package.update_toc(self.bucket)
        key = "pictsumu/1.0.0/info.json"
        info = self.bucket.read_info(key)
        original = self.bucket.objects.copy()
        self.bucket.uploads.clear()
        for value in (False, True):
            self.run_flag("--production=" + json.dumps(value))
            expected = {**info, "production": value}
            self.assertEqual(self.bucket.read_info(key), expected)
            self.assertEqual(self.bucket.read_info(package.TOC), [expected])
            for path in info["files"]:
                self.assertEqual(self.bucket.objects[path], original[path])
            self.assertEqual(self.bucket.uploads, [])

    def test_unpublished_flag_change_fails(self):
        with self.assertRaisesRegex(SystemExit, "has not been uploaded"):
            self.run_flag("--production=false")
        self.assertEqual(self.bucket.objects, {})

    def test_promotion_requires_all_packages(self):
        package.publish(self.bucket, "1.0.0", self.build("1.0.0")[:2], False)
        original = self.bucket.objects.copy()
        with self.assertRaisesRegex(SystemExit, "windows-amd64.msi"):
            self.run_flag("--production=true")
        self.assertEqual(self.bucket.objects, original)

    def test_toc_only(self):
        self.bucket.objects["other/1.0.0/info.json"] = b"unrelated"
        package.update_toc(self.bucket)
        self.assertEqual(self.bucket.read_info(package.TOC), [])
        for v in ["1.2.0", "1.10.0"]:
            package.publish(self.bucket, v, self.build(v), False)
        original = self.bucket.objects.copy()
        package.update_toc(self.bucket)
        data = self.bucket.objects[package.TOC]
        self.assertEqual(len(data.splitlines()), 4)
        self.assertEqual(json.loads(data), [
            json.loads(original[f"pictsumu/{v}/info.json"]) for v in ("1.10.0", "1.2.0")
        ])
        self.assertEqual(self.bucket.objects, {**original, "pictsumu/toc.json": data})

    def test_incomplete_upload_does_not_publish_info(self):
        self.bucket.put_file = Mock(side_effect=OSError("interrupted"))
        with self.assertRaises(OSError):
            package.publish(self.bucket, "1.0.0", self.build("1.0.0"), False)
        self.assertEqual(self.bucket.objects, {})

    def test_pagination(self):
        store = package.R2.__new__(package.R2)
        store.request = Mock(side_effect=[
            b'{"result":[{"key":"a"}],"result_info":{"cursor":"abc=","is_truncated":true}}',
            b'{"result":[{"key":"b"}]}',
        ])
        self.assertEqual(store.keys(), {"a", "b"})
        self.assertIn("cursor=abc%3D", store.request.call_args.args[1])

    def test_update_toc_does_not_build(self):
        with patch.object(package, "R2"), patch.object(package, "build") as build, \
                patch.object(package, "update_toc") as update, \
                patch("sys.argv", ["uploadPackage", "--updateToc"]):
            package.main()
            build.assert_not_called()
            update.assert_called_once()
