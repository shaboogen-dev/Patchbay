"""Tests for patchbay_build.py's Nitro packages in test installs: python BML/tools/test_patchbay_build.py"""
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import patchbay_build as b  # noqa: E402

SPEC = {"package": {"id": "demo"}, "files": [{"file": "Demo.bwdevice"}]}


class NitroFolders(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        root = Path(self.tmp.name)
        self.source = root / "pkg"
        self.source.mkdir()
        (self.source / "Demo.bwdevice").write_bytes(b"device")
        self.final = root / "installs" / "round-6110"
        self.stage = root / "installs" / ".building-round-6110-1"
        self.config = self.stage / "config" / "mods" / "custom-device-registrar" / "config.json"

    def tearDown(self):
        self.tmp.cleanup()

    def folders(self):
        return json.loads(self.config.read_text("utf8"))["folders"]

    def test_windows_absolute_keeps_others(self):
        self.config.parent.mkdir(parents=True)
        self.config.write_text(json.dumps({"schema_version": 1, "folders": ["E:\\My Devices", "nitro/demo"]}), "utf8")
        out = b.install_nitro(self.stage, self.final, SPEC, "1.0.0", self.source, "windows")
        want = str(self.final.resolve() / "components" / "nitro" / "demo")
        self.assertEqual(self.folders(), ["E:\\My Devices", want])  # the user's folder kept, the relative entry replaced
        self.assertTrue(Path(want).is_absolute())
        self.assertEqual((self.stage / "components" / "nitro" / "demo" / "Demo.bwdevice").read_bytes(), b"device")
        self.assertEqual(out["folder"], "components/nitro/demo")

    def test_no_duplicates(self):
        b.install_nitro(self.stage, self.final, SPEC, "1.0.0", self.source, "windows")
        b.install_nitro(self.stage, self.final, SPEC, "1.0.0", self.source, "windows")
        self.assertEqual(len(self.folders()), 1)

    def test_linux_wsl_path(self):
        b.install_nitro(self.stage, self.final, SPEC, "1.0.0", self.source, "linux")
        want = b.wsl_path(self.final / "components" / "nitro" / "demo") or "nitro/demo"
        self.assertEqual(self.folders(), [want])

    def test_macos_relative(self):
        b.install_nitro(self.stage, self.final, SPEC, "1.0.0", self.source, "macos")
        self.assertEqual(self.folders(), ["nitro/demo"])


if __name__ == "__main__":
    unittest.main()
