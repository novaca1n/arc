import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

TOOLS_DIR = Path(__file__).resolve().parent
ARC_PACKER = TOOLS_DIR / "arc-packer.py"

spec = importlib.util.spec_from_file_location("build_repo", TOOLS_DIR / "build-repo.py")
build_repo = importlib.util.module_from_spec(spec)
spec.loader.exec_module(build_repo)


class BuildRepoTest(unittest.TestCase):
    def _run_packer(self, *args: str) -> None:
        proc = subprocess.run(
            [sys.executable, str(ARC_PACKER), *args],
            capture_output=True,
            text=True,
        )
        self.assertEqual(proc.returncode, 0, msg=f"arc-packer failed: {proc.stdout}\n{proc.stderr}")

    def _create_plugin(self, base_dir: Path, dir_name: str, manifest: dict, priv_key: Path, with_dex: bool = False, with_script: bool = False) -> Path:
        src = base_dir / "src" / dir_name
        src.mkdir(parents=True, exist_ok=True)
        (src / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
        if with_dex:
            dex = bytearray(128)
            dex[:8] = b"dex\n041\x00"
            (src / "classes.dex").write_bytes(bytes(dex))
        if with_script:
            (src / "script.arc").write_text("arc-script-v2\ntarget com.android.settings\n", encoding="utf-8")
        out_arc = base_dir / "plugins" / dir_name / "build" / f"{dir_name}.arc"
        self._run_packer("pack", str(src), "-o", str(out_arc), "--private-key", str(priv_key))
        return out_arc

    def test_generates_repo_json_with_sha256_categories_and_release_key(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            priv = tmp_path / "dev.key"
            pub = tmp_path / "dev.pub"
            self._run_packer("keygen", "--private-key", str(priv), "--public-key", str(pub))

            self._create_plugin(
                tmp_path,
                "glass",
                {
                    "formatVersion": 2,
                    "id": "dev.novacain.arc.glass",
                    "version": "1.2.0",
                    "versionCode": 3,
                    "apiVersion": 1,
                    "name": "Glass Shade",
                    "description": "Blur shade",
                    "targets": [{"package": "com.android.systemui"}],
                    "classLoader": "isolated",
                    "entryClass": "dev.novacain.arc.glass.Entry",
                },
                priv,
                with_dex=True,
            )
            self._create_plugin(
                tmp_path,
                "sidekey",
                {
                    "formatVersion": 2,
                    "id": "dev.novacain.arc.sidekey",
                    "version": "1.0.0",
                    "versionCode": 1,
                    "apiVersion": 1,
                    "name": "SideKey",
                    "targets": [{"package": "android", "allowSystemServer": True}],
                    "capabilities": ["system_server"],
                },
                priv,
                with_script=True,
            )
            self._create_plugin(
                tmp_path,
                "hello-probe",
                {
                    "formatVersion": 2,
                    "id": "com.novacain.arc.plugin.hello-probe",
                    "version": "1.0.0",
                    "versionCode": 1,
                    "apiVersion": 1,
                    "name": "Hello Probe",
                    "targets": [{"package": "com.android.settings"}],
                },
                priv,
            )

            out_dir = tmp_path / "dist" / "repo"
            index = build_repo.build_repository(
                plugins_dir=tmp_path / "plugins",
                output_dir=out_dir,
                repo_id="official",
                repo_name="Official arc Repository",
                repo_description="Test repo",
                author="NovaCain",
                pubkey=pub,
                excludes={"hello-probe"},
                allow_unsigned=False,
                arc_packer=ARC_PACKER,
            )

            self.assertEqual(index["schemaVersion"], 1)
            self.assertEqual(index, json.loads((out_dir / "repo.json").read_text()))
            expected_key = "".join(line for line in pub.read_text().splitlines() if not line.startswith("-----"))
            self.assertEqual(expected_key, index["signingPublicKey"])
            self.assertEqual([p["id"] for p in index["plugins"]], ["dev.novacain.arc.glass", "dev.novacain.arc.sidekey"])

            glass_entry = index["plugins"][0]
            self.assertEqual(glass_entry["category"], "visual")
            self.assertTrue(glass_entry["hasDex"])
            self.assertFalse(glass_entry["hasScript"])
            self.assertFalse(glass_entry["allowSystemServer"])
            glass_arc = out_dir / glass_entry["downloadUrl"]
            self.assertTrue(glass_arc.is_file())
            self.assertEqual(glass_entry["sha256"], hashlib.sha256(glass_arc.read_bytes()).hexdigest())
            self.assertEqual(glass_entry["sizeBytes"], glass_arc.stat().st_size)

            sidekey_entry = index["plugins"][1]
            self.assertEqual(sidekey_entry["category"], "system")
            self.assertTrue(sidekey_entry["allowSystemServer"])
            self.assertTrue(sidekey_entry["hasScript"])

if __name__ == "__main__":
    unittest.main()
