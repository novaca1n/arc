import hashlib
import importlib.util
from pathlib import Path
import tempfile
import unittest
import zipfile

TOOLS_DIR = Path(__file__).resolve().parent
ROOT_DIR = TOOLS_DIR.parent

spec = importlib.util.spec_from_file_location("build_blur_module", TOOLS_DIR / "build-blur-module.py")
build_blur_module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(build_blur_module)


class BuildBlurModuleTest(unittest.TestCase):
    def test_builds_deterministic_zip_with_required_entries_and_bundle(self) -> None:
        module_dir = ROOT_DIR / "modules" / "arc-window-blur"
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            zip_a = tmp_path / "a.zip"
            zip_b = tmp_path / "b.zip"
            bundle = tmp_path / "assets" / "modules" / "arc-window-blur.zip"

            build_blur_module.build_blur_module_zip(module_dir, zip_a, bundle_path=bundle)
            build_blur_module.build_blur_module_zip(module_dir, zip_b)

            self.assertEqual(
                hashlib.sha256(zip_a.read_bytes()).hexdigest(),
                hashlib.sha256(zip_b.read_bytes()).hexdigest(),
            )
            self.assertTrue(bundle.is_file())

            with zipfile.ZipFile(zip_a, "r") as zf:
                names = set(zf.namelist())
                for req in build_blur_module.REQUIRED_FILES:
                    self.assertIn(req, names)
                prop = zf.read("module.prop").decode("utf-8")
                self.assertIn("id=arc-window-blur", prop)
                self.assertIn("name=arc: Window Blur", prop)
                sys_prop = zf.read("system.prop").decode("utf-8")
                self.assertIn("ro.surface_flinger.supports_background_blur=1", sys_prop)
                customize = zf.read("customize.sh").decode("utf-8")
                self.assertIn("SKIPUNZIP=0", customize)
                self.assertIn("system.prop", customize)
                self.assertIn("abort", customize)


if __name__ == "__main__":
    unittest.main()
