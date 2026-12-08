"""Host tests for tools/arc-packer.py."""

import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

PACKER = Path(__file__).with_name("arc-packer.py")


def valid_manifest(plugin_id: str = "com.novacain.arc.plugin.sample", **overrides) -> dict:
    data = {
        "formatVersion": 2,
        "id": plugin_id,
        "version": "1.0.0",
        "versionCode": 1,
        "apiVersion": 1,
        "name": "Sample",
        "description": "Test plugin",
        "targets": [{"package": "com.android.settings"}],
        "classLoader": "isolated",
        "capabilities": ["assets"],
        "uiSchema": [{"type": "toggle", "key": "enabled", "title": "Enable", "default": True}],
    }
    data.update(overrides)
    return data


def run_packer(*args: str) -> subprocess.CompletedProcess:
    return subprocess.run(
        [sys.executable, str(PACKER), *args],
        capture_output=True,
        text=True,
    )


class ArcPackerTest(unittest.TestCase):
    def test_keygen_pack_verify_inspect_and_tamper(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            priv = root / "dev.key.pem"
            pub = root / "dev.pub.pem"
            src = root / "plugin"
            (src / "assets").mkdir(parents=True)
            (src / "manifest.json").write_text(json.dumps(valid_manifest()))
            (src / "assets" / "hello.txt").write_text("hello")
            arc = root / "sample.arc"

            self.assertEqual(run_packer("keygen", "--private-key", str(priv), "--public-key", str(pub)).returncode, 0)
            self.assertEqual(run_packer("pack", str(src), "-o", str(arc), "--private-key", str(priv)).returncode, 0)
            res = run_packer("verify", str(arc), "--public-key", str(pub))
            self.assertEqual(res.returncode, 0, res.stderr)
            self.assertIn("Ed25519 OK", res.stdout)

            insp = run_packer("inspect", str(arc))
            self.assertEqual(insp.returncode, 0, insp.stderr)
            info = json.loads(insp.stdout)
            self.assertTrue(info["signed"])
            self.assertIn("assets/hello.txt", info["entries"])

            # Tamper asset -> verification must fail
            tampered = root / "tampered.arc"
            with zipfile.ZipFile(arc, "r") as zin, zipfile.ZipFile(tampered, "w") as zout:
                for name in zin.namelist():
                    data = b"evil!" if name == "assets/hello.txt" else zin.read(name)
                    zout.writestr(name, data)
            bad = run_packer("verify", str(tampered), "--public-key", str(pub))
            self.assertNotEqual(bad.returncode, 0)

    def test_unsigned_dev_mode_and_system_server_validation(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            src = root / "plugin"
            src.mkdir()
            (src / "manifest.json").write_text(json.dumps(valid_manifest()))
            arc = root / "unsigned.arc"

            self.assertEqual(run_packer("pack", str(src), "-o", str(arc), "--unsigned").returncode, 0)
            self.assertNotEqual(run_packer("verify", str(arc)).returncode, 0)
            self.assertEqual(run_packer("verify", str(arc), "--allow-unsigned").returncode, 0)

            # android target without allowSystemServer must fail
            (src / "manifest.json").write_text(json.dumps(valid_manifest(targets=[{"package": "android"}])))
            self.assertNotEqual(run_packer("pack", str(src), "-o", str(arc), "--unsigned").returncode, 0)

    def test_activity_export_validation(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            src = root / "plugin"
            src.mkdir()
            arc = root / "exported.arc"

            (src / "manifest.json").write_text(json.dumps(valid_manifest(
                components={
                    "activities": [
                        "com.example.InternalActivity",
                        {"class": "com.example.ExternalActivity", "exported": True},
                    ],
                    "exportedActivities": ["com.example.ExternalActivity"],
                }
            )))
            self.assertEqual(run_packer("pack", str(src), "-o", str(arc), "--unsigned").returncode, 0)

            # exportedActivities referencing undeclared activity must fail
            (src / "manifest.json").write_text(json.dumps(valid_manifest(
                components={
                    "activities": ["com.example.InternalActivity"],
                    "exportedActivities": ["com.example.UndeclaredActivity"],
                }
            )))
            self.assertNotEqual(run_packer("pack", str(src), "-o", str(arc), "--unsigned").returncode, 0)

    def test_pure_script_plugin_pack_and_verify(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            priv = root / "dev.key.pem"
            pub = root / "dev.pub.pem"
            src = root / "script-plugin"
            src.mkdir()
            (src / "manifest.json").write_text(json.dumps(valid_manifest(
                plugin_id="dev.novacain.arc.settings-entry-style",
                capabilities=["script"],
                uiSchema=[],
            )))
            (src / "script.arc").write_text(
                "arc-script 2\ntarget settings.arc-entry\npalette primary\nradius 12\n",
                encoding="utf-8",
            )
            arc = root / "script-plugin.arc"

            self.assertEqual(run_packer("keygen", "--private-key", str(priv), "--public-key", str(pub)).returncode, 0)
            res_pack = run_packer("pack", str(src), "-o", str(arc), "--private-key", str(priv))
            self.assertEqual(res_pack.returncode, 0, res_pack.stderr)

            res_verify = run_packer("verify", str(arc), "--public-key", str(pub))
            self.assertEqual(res_verify.returncode, 0, res_verify.stderr)
            self.assertIn("Ed25519 OK", res_verify.stdout)

            insp = run_packer("inspect", str(arc))
            self.assertEqual(insp.returncode, 0, insp.stderr)
            info = json.loads(insp.stdout)
            self.assertIn("script.arc", info["entries"])
            self.assertNotIn("classes.dex", info["entries"])


if __name__ == "__main__":
    unittest.main()
