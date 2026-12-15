import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

from scripts import release_symbols as symbols


class ReleaseSymbolsTest(unittest.TestCase):
    def setUp(self):
        self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.out = self.root / "stage"

    def stage(self, windows):
        inputs = symbols.prepare_symbols(self.out, windows)
        self.artifacts = {
            "cli": ("cliJvm/build/libs/picTsumuCli-release.jar", "cliJvm/build/cli-mapping.txt"),
            "gui": ("appJvm/build/compose/binaries/main-release/app/PicTsumu/app/appJvm.jar",
                    "appJvm/build/desktop-mapping.txt"),
        }
        if not windows:
            self.artifacts["gui"] = ("appJvm/build/compose/binaries/main-release/app/PicTsumu/lib/app/appJvm.jar",
                                     "appJvm/build/desktop-mapping.txt")
            self.artifacts["android"] = (self.out / "PicTsumu-1-android-arm64.apk",
                                         "appAndroid/build/intermediates/mapping/release/minifyReleaseWithR8/mapping.txt")
        for key, (archive, mapping) in self.artifacts.items():
            (self.root / archive).parent.mkdir(parents=True, exist_ok=True)
            with zipfile.ZipFile(self.root / archive, "w") as jar:
                jar.write(inputs / key / symbols.RESOURCE, symbols.RESOURCE)
            (self.root / mapping).parent.mkdir(parents=True, exist_ok=True)
            (self.root / mapping).write_text("dev.ponkotuapps.picTsumu.common.stats.PostHogEventQueue -> a:\n")

    def test_only_upload_matching_maps_for_each_host(self):
        self.stage(True)
        maps = symbols.collect_symbols(self.root, self.out, "1", "commit", True)
        self.assertEqual({label for label, _ in maps.values()}, {"windows-gui", "windows-cli"})
        # A Windows JAR left in the same workspace must not be selected on Linux.
        self.out = self.root / "linux"
        self.stage(False)
        linux = symbols.collect_symbols(self.root, self.out, "1", "commit", False)
        self.assertEqual({label for label, _ in linux.values()}, {"linux-gui", "linux-cli", "android"})
        self.assertFalse(maps.keys() & linux.keys())
        maps.update(linux)
        with patch.object(symbols, "hog_executable", return_value="hog"), patch("subprocess.run") as run:
            symbols.upload_symbols(maps, "1")
            self.assertEqual(run.call_count, 5)
            for call in run.call_args_list:
                args = call.args[0]
                target, path = maps[args[args.index("--map-id") + 1]]
                self.assertTrue(path.is_file() and call.kwargs["check"])
                self.assertEqual(args[:6], ["hog", "error-tracking", "upload", str(path), "--kind", "proguard"])
                self.assertIn("PicTsumu-" + target, args)
                self.assertNotIn("--include-source", args)

    def test_wrong_id_or_empty_mapping_fails(self):
        self.stage(True)
        jar, mapping = self.artifacts["gui"]
        (self.root / mapping).write_text("")
        with self.assertRaisesRegex(ValueError, "Missing obfuscation"):
            symbols.collect_symbols(self.root, self.out, "1", "commit", True)
        with zipfile.ZipFile(self.root / jar, "w") as archive:
            archive.writestr(symbols.RESOURCE, "map_id=another-build")
        with self.assertRaisesRegex(ValueError, "Incorrect PostHog"):
            symbols.collect_symbols(self.root, self.out, "1", "commit", True)
