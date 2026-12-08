#!/usr/bin/env python3
"""
build-repo.py — Builds `dist/repo/` (`repo.json` + `plugins/<id>-<version>.arc`)
from built `.arc` packages in `plugins/*/build/*.arc`, verifying each package via `arc-packer.py verify`.
"""

import argparse
import base64
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import zipfile

SCHEMA_VERSION = 1
DEX_RE = re.compile(r"^classes(\d*)\.dex$")

DEFAULT_CATEGORY_MAP = {
    "arc-motion": "motion",
    "home-screen-gravity": "motion",
    "unlock-anim": "motion",
    "clocks": "clocks",
    "color-engine": "visual",
    "depth": "visual",
    "glass": "visual",
    "icon-resize": "visual",
    "lucent": "visual",
    "nav": "visual",
    "shade-warm": "visual",
    "vertical-qs-sliders": "visual",
    "volume-capsule": "visual",
    "desk-mode": "system",
    "settings-entry": "system",
    "sidekey": "system",
    "hello-probe": "tools",
    "screen-clips": "tools",
    "settings-entry-style": "themes",
}

VALID_CATEGORIES = {"motion", "visual", "system", "clocks", "tools", "themes"}


def ed25519_pubkey_to_base64(pubkey_path: Path) -> str:
    der = subprocess.run(
        ["openssl", "pkey", "-pubin", "-in", str(pubkey_path), "-outform", "DER"],
        check=True,
        capture_output=True,
    ).stdout
    if len(der) != 44 or not der.startswith(bytes.fromhex("302a300506032b6570032100")):
        raise ValueError(f"Expected an Ed25519 public key in {pubkey_path}")
    return base64.b64encode(der).decode("ascii")


def verify_arc_package(
    arc_packer: Path,
    arc_file: Path,
    pubkey: Path | None,
    allow_unsigned: bool,
) -> None:
    cmd = [sys.executable, str(arc_packer), "verify", str(arc_file)]
    if pubkey is not None:
        cmd += ["--public-key", str(pubkey)]
    elif allow_unsigned:
        cmd += ["--allow-unsigned"]
    else:
        raise ValueError("Either --pubkey or --allow-unsigned must be provided")

    proc = subprocess.run(cmd, capture_output=True, text=True)
    if proc.returncode != 0:
        detail = proc.stderr.strip() or proc.stdout.strip()
        raise RuntimeError(f"Verification failed for {arc_file}: {detail}")


def inspect_arc_archive(arc_file: Path) -> tuple[dict, bool, bool]:
    with zipfile.ZipFile(arc_file, "r") as zf:
        names = zf.namelist()
        manifest = json.loads(zf.read("manifest.json").decode("utf-8"))
        has_script = "script.arc" in names
        has_dex = any(DEX_RE.match(name) for name in names)
    return manifest, has_script, has_dex


def resolve_category(plugin_dir_name: str, manifest: dict) -> str:
    explicit = str(manifest.get("category", "")).strip().lower()
    if explicit in VALID_CATEGORIES:
        return explicit
    return DEFAULT_CATEGORY_MAP.get(plugin_dir_name, "tools")


def build_repository(
    plugins_dir: Path,
    output_dir: Path,
    repo_id: str,
    repo_name: str,
    repo_description: str,
    author: str,
    pubkey: Path | None,
    excludes: set[str],
    allow_unsigned: bool,
    arc_packer: Path,
) -> dict:
    if not plugins_dir.is_dir():
        raise FileNotFoundError(f"Plugins directory not found: {plugins_dir}")

    arc_files = sorted(plugins_dir.glob("*/build/*.arc"))
    if not arc_files:
        raise FileNotFoundError(f"No .arc packages found under {plugins_dir}/*/build/*.arc")

    out_plugins_dir = output_dir / "plugins"
    if output_dir.exists():
        shutil.rmtree(output_dir)
    out_plugins_dir.mkdir(parents=True, exist_ok=True)

    entries: list[dict] = []
    seen_ids: set[str] = set()

    for arc_file in arc_files:
        plugin_dir_name = arc_file.parent.parent.name
        if plugin_dir_name in excludes:
            continue

        verify_arc_package(arc_packer, arc_file, pubkey, allow_unsigned)
        manifest, has_script, has_dex = inspect_arc_archive(arc_file)
        plugin_id = str(manifest["id"])
        if plugin_id in excludes:
            continue
        if plugin_id in seen_ids:
            raise ValueError(f"Duplicate plugin id '{plugin_id}' in {arc_file}")
        seen_ids.add(plugin_id)

        version = str(manifest["version"])
        if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9._+-]*", version):
            raise ValueError(f"Invalid version for repository filename: {version!r}")
        targets = [str(t["package"]) for t in manifest.get("targets", [])]
        allow_system_server = any(
            t.get("package") == "android" and bool(t.get("allowSystemServer", False))
            for t in manifest.get("targets", [])
        )

        raw_bytes = arc_file.read_bytes()
        sha256_hex = hashlib.sha256(raw_bytes).hexdigest()
        size_bytes = len(raw_bytes)
        rel_filename = f"plugins/{plugin_id}-{version}.arc"
        dest_arc = output_dir / rel_filename
        dest_arc.write_bytes(raw_bytes)

        entry = {
            "id": plugin_id,
            "name": str(manifest["name"]),
            "description": str(manifest.get("description", "")),
            "author": str(manifest.get("author", author)),
            "category": resolve_category(plugin_dir_name, manifest),
            "version": version,
            "versionCode": int(manifest["versionCode"]),
            "apiVersion": int(manifest["apiVersion"]),
            "targets": targets,
            "allowSystemServer": allow_system_server,
            "hasScript": has_script,
            "hasDex": has_dex,
            "sha256": sha256_hex,
            "sizeBytes": size_bytes,
            "downloadUrl": rel_filename,
        }
        if isinstance(manifest.get("descriptionRu"), str):
            entry["descriptionRu"] = manifest["descriptionRu"]
        entries.append(entry)

    if not entries:
        raise ValueError("No plugins selected for the repository")

    entries.sort(key=lambda e: e["id"])
    index: dict = {
        "schemaVersion": SCHEMA_VERSION,
        "repoId": repo_id,
        "name": repo_name,
        "description": repo_description,
        "plugins": entries,
    }
    if pubkey is not None:
        index["signingPublicKey"] = ed25519_pubkey_to_base64(pubkey)

    repo_json_path = output_dir / "repo.json"
    repo_json_path.write_text(json.dumps(index, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    return index


def main() -> int:
    root_dir = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description="Generate arc plugin repository index (repo.json)")
    parser.add_argument("--plugins-dir", default=str(root_dir / "plugins"))
    parser.add_argument("--output-dir", default=str(root_dir / "dist" / "repo"))
    parser.add_argument("--repo-id", default="official")
    parser.add_argument("--repo-name", default="novaca1n/arc-repo")
    parser.add_argument("--repo-description", default="Official curated .arc plugins for Nothing OS.")
    parser.add_argument("--author", default="NovaCain")
    parser.add_argument("--pubkey", default=None)
    parser.add_argument("--exclude", action="append", default=[])
    parser.add_argument("--allow-unsigned", action="store_true")

    args = parser.parse_args()
    pubkey_path = Path(args.pubkey) if args.pubkey else None
    arc_packer = Path(__file__).resolve().parent / "arc-packer.py"

    index = build_repository(
        plugins_dir=Path(args.plugins_dir),
        output_dir=Path(args.output_dir),
        repo_id=args.repo_id,
        repo_name=args.repo_name,
        repo_description=args.repo_description,
        author=args.author,
        pubkey=pubkey_path,
        excludes=set(args.exclude),
        allow_unsigned=args.allow_unsigned,
        arc_packer=arc_packer,
    )
    print(f"Built repo '{index['repoId']}' with {len(index['plugins'])} plugins -> {args.output_dir}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
