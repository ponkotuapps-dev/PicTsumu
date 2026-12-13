import subprocess
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

from scripts import release_package as release
from scripts import upload_package as uploader


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.repo = Path(tmp.name) / "src"
        self.repo.mkdir()
        for module in (release, uploader):
            self.enterContext(patch.object(module, "ROOT", self.repo))
        self.enterContext(patch("sys.platform", "linux"))  # fake_build produces an APK
        self.build = self.enterContext(patch.object(release, "build", side_effect=self.fake_build))
        self.upload = self.enterContext(patch.object(release, "upload"))
        self.version = self.repo / "common/src/buildConfig/java/dev/ponkotuapps/picTsumu/common/AppVersion.kt"
        self.version.parent.mkdir(parents=True)
        self.version.write_text('    const val versionName = "1.0.0"\n')
        (self.repo / "CHANGELOG.md").write_text("## 1.0.0\n")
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

    def test_release_and_existing_tag(self):
        self.git("tag", "unrelated")
        release.release("1.0.0", False, False)
        self.assertEqual(self.git("ls-remote", "--tags", "origin"),
                         self.git("rev-parse", "HEAD") + "\trefs/tags/v1.0.0")
        self.upload.assert_not_called()
        with self.assertRaisesRegex(ValueError, "already exists"):
            release.release("1.0.0", False, False)
        self.git("commit", "--allow-empty", "-qm", "move main forward")
        with self.assertRaisesRegex(ValueError, "HEAD does not match"):
            release.release("1.0.0", True, True)
        self.git("checkout", "-q", "--detach", "v1.0.0")
        release.release("1.0.0", True, True)
        self.upload.assert_called_once_with("1.0.0", uploader.built_packages("1.0.0"))

    def test_saved_build_commit_survives_checkout_change(self):
        release.release("1.0.0", False, False)
        commit = self.git("rev-parse", "HEAD")
        self.git("commit", "--allow-empty", "-qm", "advance")
        apk, = uploader.built_packages("1.0.0")
        self.assertEqual(uploader.sidecar(apk, ".commitHash").read_text().strip(), commit)
        self.assertEqual(uploader.tag_commit("1.0.0"), commit)
        with apk.open("rb") as stream:
            self.assertEqual(uploader.sidecar(apk, ".sha256").read_text().strip(), uploader.sha256(stream))

    def test_annotated_remote_tag(self):
        self.git("tag", "-a", "v1.0.0", "-m", "test")
        self.git("push", "-q", "origin", "refs/tags/v1.0.0")
        self.assertEqual(uploader.tag_commit("1.0.0"), self.git("rev-parse", "HEAD"))
        with self.assertRaisesRegex(ValueError, "Missing"):
            uploader.tag_commit("2.0.0")

    def test_local_only_tag_is_not_an_existing_release(self):
        self.git("tag", "v1.0.0")
        with self.assertRaisesRegex(ValueError, "on origin"):
            release.release("1.0.0", True, False)
        self.build.assert_not_called()

    def test_dirty_or_unpushed_head(self):
        (self.repo / "untracked").touch()
        with self.assertRaisesRegex(ValueError, "working tree"):
            release.release("1.0.0", False, False)
        self.git("add", "untracked")
        with self.assertRaisesRegex(ValueError, "working tree"):
            release.release("1.0.0", False, False)
        self.git("commit", "-qm", "local only")
        with self.assertRaisesRegex(ValueError, "origin/main"):
            release.release("1.0.0", False, False)
        self.build.assert_not_called()

    def test_version_and_changelog(self):
        with self.assertRaisesRegex(ValueError, "versionName"):
            release.release("1.0.1", False, False)
        (self.repo / "CHANGELOG.md").write_text("## 1.0.01\n")
        self.commit()
        with self.assertRaisesRegex(ValueError, "CHANGELOG"):
            release.release("1.0.0", False, False)
        self.build.assert_not_called()

    def test_dirty_after_build(self):
        def dirty(version, directory):
            self.version.touch()
            (self.repo / "unexpected").touch()
            return self.fake_build(version, directory)

        self.build.side_effect = dirty
        with self.assertRaisesRegex(ValueError, "working tree"):
            release.release("1.0.0", False, True)
        self.assertEqual(self.git("tag"), "")
        self.upload.assert_not_called()

    def test_forbidden_word_prevents_tag_and_upload(self):
        self.build.side_effect = lambda v, d: self.fake_build(v, d, "forbidden")
        with self.assertRaisesRegex(ValueError, "forbidden"):
            release.release("1.0.0", False, True)
        self.assertEqual(self.git("tag"), "")
        self.upload.assert_not_called()

    def test_retry_upload_does_not_build(self):
        self.upload.side_effect = OSError("network interrupted")
        with self.assertRaises(OSError):
            release.release("1.0.0", False, True)
        self.assertIn("refs/tags/v1.0.0", self.git("ls-remote", "--tags", "origin"))
        with patch.object(uploader, "upload") as retry, patch("sys.argv", ["uploadPackage", "1.0.0"]):
            uploader.main()
            retry.assert_called_once_with("1.0.0", uploader.built_packages("1.0.0"), None)
        self.build.assert_called_once()
