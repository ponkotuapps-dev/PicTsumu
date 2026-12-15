import io
import hashlib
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

    def delete(self, key):
        del self.objects[key]

    def read_info(self, key):
        return json.loads(self.objects[key])

    def put_json(self, key, data):
        self.objects[key] = data

    def file_digest(self, key):
        return hashlib.sha256(self.objects[key]).hexdigest()

    def read_text(self, key):
        return self.objects[key].decode().strip()

    def put_text(self, key, digest):
        self.objects[key] = (digest + "\n").encode()

    def put_file(self, key, path):
        self.uploads.append(key)
        self.objects[key] = path.read_bytes()


class UploadTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.base = Path(temp.name)
        self.bucket = MemoryBucket()
        self.commit = "a" * 40
        self.tag = self.enterContext(patch.object(package, "remote_commit", return_value=self.commit))

    def build(self, version, targets=package.PACKAGES):
        paths = []
        for target in targets:
            path = self.base / f"PicTsumu-{version}-{target}"
            path.write_bytes(b"abc")
            package.record_build(path, self.commit)
            paths.append(path)
        return paths

    def test_two_hosts_and_retry(self):
        paths = self.build("1")
        with patch.object(package, "R2", return_value=self.bucket):
            package.upload("1", paths[:2])
            package.upload("1", paths[2:])
            package.upload("1", paths)
        self.assertEqual(len(self.bucket.uploads), 5)
        self.assertEqual(len(self.bucket.objects), 15)
        self.assertFalse(any(k.endswith(".json") for k in self.bucket.objects))
        package.update_toc(self.bucket)
        self.assertEqual(self.bucket.read_info(package.TOC), [])
        self.run_flag("--production=true")
        info = self.bucket.read_info("pictsumu/1/info.json")
        self.assertTrue(info["production"])
        self.assertEqual(info["commitHash"], self.commit)
        self.assertIsNotNone(datetime.fromisoformat(info["createdAt"]).tzinfo)
        self.assertEqual(len(info["files"]), 5)
        for key, digest in info["files"].items():
            self.assertEqual(digest, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            self.assertEqual(self.bucket.read_text(key + ".sha256"), digest)
            self.assertEqual(self.bucket.read_text(key + ".commitHash"), self.commit)
        self.assertEqual(self.bucket.read_info(package.TOP), [info])

    def test_same_commit_rebuild_until_first_stable(self):
        paths = self.build("1")
        package.stage_packages(self.bucket, "1", paths)
        for data in (b"rebuilt", b"new prerelease"):
            paths[0].write_bytes(data)
            package.record_build(paths[0], self.commit)
            package.stage_packages(self.bucket, "1", paths)
            self.run_flag("--production=false")
            first, = self.bucket.read_info(package.TOC)
            self.assertEqual(first["files"][self.bucket.uploads[0]], hashlib.sha256(data).hexdigest())
        self.run_flag("--production=true")
        paths[0].write_bytes(b"another rebuild")
        package.record_build(paths[0], self.commit)
        for flag in ("--production=true", "--production=false"):
            self.run_flag(flag)
            before = self.bucket.objects.copy()
            with self.assertRaisesRegex(ValueError, "stable"):
                package.stage_packages(self.bucket, "1", paths)
            self.assertEqual(self.bucket.objects, before)

    def test_commit_must_match_tag_for_all_hosts(self):
        paths = self.build("1")
        package.record_build(paths[-1], "b" * 40)
        with self.assertRaisesRegex(ValueError, "Build commit mismatch"):
            package.stage_packages(self.bucket, "1", paths)
        self.assertEqual(self.bucket.objects, {})
        package.record_build(paths[-1], self.commit)
        package.stage_packages(self.bucket, "1", paths)
        key = self.bucket.uploads[-1] + ".commitHash"
        self.bucket.put_text(key, "b" * 40)
        with self.assertRaisesRegex(SystemExit, "commitHash"):
            self.run_flag("--production=true")
        del self.bucket.objects[key]
        with self.assertRaisesRegex(SystemExit, "commitHash"):
            self.run_flag("--production=false")
        self.bucket.put_text(key, self.commit)
        self.tag.return_value = "c" * 40
        with self.assertRaisesRegex(SystemExit, "commitHash"):
            self.run_flag("--production=true")
        self.assertFalse(any(k.endswith(".json") for k in self.bucket.objects))

    def test_restage_windows_then_other_hosts_before_publication(self):
        paths = self.build("1")
        package.stage_packages(self.bucket, "1", paths)
        msi = next(p for p in paths if p.suffix == ".msi")
        key = "pictsumu/1/" + msi.name
        self.tag.return_value = "b" * 40
        msi.write_bytes(b"new msi")
        for path in paths:
            package.record_build(path, self.tag.return_value)
        with patch.object(self.bucket, "put_file", side_effect=OSError("interrupted")):
            with self.assertRaises(OSError):
                package.stage_packages(self.bucket, "1", [msi])
        self.assertNotIn(key + ".commitHash", self.bucket.objects)
        package.stage_packages(self.bucket, "1", [msi])
        self.assertEqual(self.bucket.objects[key], b"new msi")
        self.assertEqual(self.bucket.read_text(key + ".commitHash"), self.tag.return_value)
        for flag in ("--production=false", "--production=true"):
            with self.assertRaisesRegex(SystemExit, "commitHash"):
                self.run_flag(flag)
        self.assertFalse(any(k.endswith(".json") for k in self.bucket.objects))
        package.stage_packages(self.bucket, "1", [p for p in paths if p != msi])
        self.assertEqual(len(self.bucket.uploads), len(paths) + 1)
        self.run_flag("--production=true")
        self.assertEqual(self.bucket.read_info("pictsumu/1/info.json")["commitHash"], self.tag.return_value)

    def test_version_alone_publishes_prerelease_even_after_stable(self):
        package.stage_packages(self.bucket, "1", self.build("1"))
        for stable in (False, True):
            if stable:
                self.run_flag("--production=true")
                self.assertTrue(self.bucket.read_info(package.TOP))
            self.run_flag()
            info = self.bucket.read_info("pictsumu/1/info.json")
            self.assertIs(info["production"], False)
            self.assertEqual(self.bucket.read_info(package.TOC), [info])
            self.assertEqual(self.bucket.read_info(package.TOP), [])

    def test_update_toc_rejects_explicit_production_flag(self):
        with patch.object(package, "R2") as r2, patch("sys.argv", ["uploadPackage", "--updateToc", "--production=false"]), \
                patch("sys.stderr", new_callable=io.StringIO):
            with self.assertRaises(SystemExit) as error:
                package.main()
            self.assertEqual(error.exception.code, 2)
            r2.assert_not_called()

    def test_conflict_stops_before_writing_any_package(self):
        paths = self.build("1")
        package.stage_packages(self.bucket, "1", paths[1:2])
        original = self.bucket.objects.copy()
        paths[1].write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "mismatch"):
            package.stage_packages(self.bucket, "1", paths[:2])
        self.assertEqual(self.bucket.objects, original)

    def test_retry_interrupted_digest(self):
        paths = self.build("1")[:1]
        def interrupt(key, value):
            if key.endswith(".sha256"):
                raise OSError("interrupted")
            self.bucket.objects[key] = value.encode()

        with patch.object(self.bucket, "put_text", side_effect=interrupt):
            with self.assertRaises(OSError):
                package.stage_packages(self.bucket, "1", paths)
        with self.assertRaisesRegex(SystemExit, "Missing SHA-256"):
            self.run_flag("--production=false")
        paths[0].write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "mismatch"):
            package.stage_packages(self.bucket, "1", paths)
        paths[0].write_bytes(b"abc")
        package.stage_packages(self.bucket, "1", paths)
        self.assertEqual(len(self.bucket.uploads), 1)
        self.run_flag("--production=false")

    def test_remote_corruption_blocks_publication(self):
        package.stage_packages(self.bucket, "1", self.build("1"))
        self.run_flag("--production=true")
        self.run_flag("--production=false")
        key = self.bucket.uploads[0]
        self.bucket.objects[key] = b"changed"
        with self.assertRaisesRegex(SystemExit, "mismatch"):
            self.run_flag("--production=true")
        self.bucket.put_text(key + ".sha256", self.bucket.file_digest(key))
        with self.assertRaisesRegex(SystemExit, "Cannot replace stable"):
            self.run_flag("--production=true")
        del self.bucket.objects[key]
        with self.assertRaisesRegex(SystemExit, "Missing R2"):
            self.run_flag("--production=false")
        self.assertEqual(self.bucket.read_info(package.TOP), [])

    def test_add_platform_after_prerelease(self):
        paths = self.build("1")
        package.stage_packages(self.bucket, "1", paths[:2])
        self.run_flag("--production=false")
        first, = self.bucket.read_info(package.TOC)
        package.stage_packages(self.bucket, "1", paths[2:])
        self.assertEqual(self.bucket.read_info(package.TOC), [first])
        self.run_flag("--production=true")
        last, = self.bucket.read_info(package.TOP)
        self.assertEqual(len(last["files"]), 5)
        self.assertEqual(first["createdAt"], last["createdAt"])

    def run_flag(self, *flags):
        with patch.object(package, "R2", return_value=self.bucket), \
                patch("sys.argv", ["uploadPackage", "1", *flags]):
            package.main()

    def test_production_refreshes_toc_without_rebuilding(self):
        package.stage_packages(self.bucket, "1", self.build("1"))
        package.publish(self.bucket, "1", True)
        package.update_toc(self.bucket)
        key = "pictsumu/1/info.json"
        info = self.bucket.read_info(key)
        original = self.bucket.objects.copy()
        self.bucket.uploads.clear()
        for value in (False, True):
            self.run_flag("--production=" + json.dumps(value))
            expected = {**info, "production": value}
            self.assertEqual(self.bucket.read_info(key), expected)
            self.assertEqual(self.bucket.read_info(package.TOC), [expected])
            self.assertEqual(self.bucket.read_info(package.TOP), [expected] if value else [])
            for path in info["files"]:
                self.assertEqual(self.bucket.objects[path], original[path])
            self.assertEqual(self.bucket.uploads, [])

    def test_unpublished_flag_change_fails(self):
        with self.assertRaisesRegex(SystemExit, "has not been uploaded"):
            self.run_flag("--production=false")
        self.assertEqual(self.bucket.objects, {})

    def test_existing_release_without_nox(self):
        paths = self.build("1", package.REQUIRED_PACKAGES)
        package.stage_packages(self.bucket, "1", paths)
        self.run_flag("--production=true")
        self.assertEqual(len(self.bucket.read_info(package.TOP)[0]["files"]), 3)

    def test_promotion_requires_all_packages(self):
        package.stage_packages(self.bucket, "1", self.build("1")[:2])
        package.publish(self.bucket, "1", False)
        original = self.bucket.objects.copy()
        with self.assertRaisesRegex(SystemExit, "windows-amd64.msi"):
            self.run_flag("--production=true")
        self.assertEqual(self.bucket.objects, original)

    def add_release(self, version, timestamp, production):
        package.stage_packages(self.bucket, version, self.build(version))
        package.publish(self.bucket, version, production)
        key = f"pictsumu/{version}/info.json"
        info = self.bucket.read_info(key)
        info["createdAt"] = timestamp
        self.bucket.put_json(key, json.dumps(info).encode())

    def test_toc_only(self):
        self.bucket.objects["other/1/info.json"] = b"unrelated"
        package.update_toc(self.bucket)
        self.assertEqual(self.bucket.read_info(package.TOC), [])
        self.assertEqual(self.bucket.read_info(package.TOP), [])
        for v in ["2", "10"]:
            self.add_release(v, "2026-12-14T10:00:00+09:00", False)
        original = self.bucket.objects.copy()
        package.update_toc(self.bucket)
        data = self.bucket.objects[package.TOC]
        self.assertEqual(len(data.splitlines()), 4)
        self.assertEqual(json.loads(data), [
            json.loads(original[f"pictsumu/{v}/info.json"]) for v in ("10", "2")
        ])
        self.assertEqual(self.bucket.objects, {**original, "pictsumu/toc.json": data})

    def test_newer_publication_precedes_higher_version(self):
        self.add_release("20", "2026-12-14T09:30:00+09:00", True)
        self.add_release("19", "2026-12-14T01:00:00Z", True)
        self.add_release("30", "2026-12-14T02:00:00+00:00", False)
        package.update_toc(self.bucket)
        self.assertEqual([r["version"] for r in self.bucket.read_info(package.TOC)],
                         ["30", "19", "20"])
        self.assertEqual(self.bucket.read_info(package.TOP),
                         [self.bucket.read_info("pictsumu/19/info.json")])
        package.publish(self.bucket, "19", False)
        package.update_toc(self.bucket)
        self.assertEqual(self.bucket.read_info(package.TOP),
                         [self.bucket.read_info("pictsumu/20/info.json")])

    def test_missing_offset_does_not_replace_indexes(self):
        package.update_toc(self.bucket)
        self.add_release("1", "2026-12-14T09:30:00", True)
        original = self.bucket.objects.copy()
        with self.assertRaisesRegex(ValueError, "UTC offset"):
            package.update_toc(self.bucket)
        self.assertEqual(self.bucket.objects, original)

    def test_incomplete_upload_does_not_publish_info(self):
        self.bucket.put_file = Mock(side_effect=OSError("interrupted"))
        with self.assertRaises(OSError):
            package.stage_packages(self.bucket, "1", self.build("1"))
        self.assertTrue(all(k.endswith(".commitHash") for k in self.bucket.objects))
        with self.assertRaisesRegex(SystemExit, "Missing R2 package"):
            self.run_flag("--production=false")

    def test_r2_streams_binary_and_writes_plain_digest(self):
        store = package.R2.__new__(package.R2)
        store.base = "/objects"
        store.token = "test"
        with patch("http.client.HTTPSConnection") as connection:
            response = connection.return_value.getresponse.return_value
            response.status = 200
            response.length = 0
            response.read.side_effect = [b"a", b"bc", b"", b"{}"]
            digest = store.file_digest("example.apk")
            self.assertEqual(digest, hashlib.sha256(b"abc").hexdigest())
            self.assertTrue(all(call.args[0] > 0 for call in response.read.call_args_list))
            store.put_text("example.apk.sha256", digest)
            self.assertEqual(connection.return_value.request.call_args.args[:3],
                             ("PUT", "/objects/example.apk.sha256", (digest + "\n").encode()))
            response.length = 5
            response.read.side_effect = [b"abc", b""]
            with self.assertRaisesRegex(ValueError, "Incomplete download"):
                store.file_digest("example.apk")

    def test_pagination(self):
        store = package.R2.__new__(package.R2)
        store.request = Mock(side_effect=[
            b'{"result":[{"key":"a"}],"result_info":{"cursor":"abc=","is_truncated":true}}',
            b'{"result":[{"key":"b"}]}',
        ])
        self.assertEqual(store.keys(), {"a", "b"})
        self.assertIn("cursor=abc%3D", store.request.call_args.args[1])

    def test_update_toc_does_not_build(self):
        with patch.object(package, "R2"), patch.object(package, "publish") as publish, \
                patch.object(package, "update_toc") as update, \
                patch("sys.argv", ["uploadPackage", "--updateToc"]):
            package.main()
            publish.assert_not_called()
            update.assert_called_once()
