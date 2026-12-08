#!/usr/bin/env python3
"""
arc-packer.py — Packager, Ed25519 signer, verifier, and inspector for `.arc` v2 plugins.
Uses Python 3 stdlib + `openssl` CLI (no third-party pip packages, no regex source mutation).
"""

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import zipfile

SUPPORTED_FORMAT_VERSION = 2
SUPPORTED_UI_TYPES = {"toggle", "slider", "select", "action", "section"}
SUPPORTED_CLASSLOADERS = {"isolated", "host-child"}
UI_KEY_RE = re.compile(r"[a-zA-Z0-9._-]{1,64}")
ID_RE = re.compile(r"^[a-z][a-z0-9_]*(\.[a-z0-9_-]+)+$")
DEX_RE = re.compile(r"^classes(\d*)\.dex$")
SIGNATURE_ENTRY = "signature.ed25519"
DOMAIN_PREFIX = b"arc-sig-v2\n"


def validate_dex_header(data: bytes, name: str) -> None:
    if len(data) < 112:
        raise ValueError(f"{name}: DEX smaller than 112 bytes ({len(data)})")
    if data[:4] != b"dex\n" or data[7] != 0 or not (b"000" <= data[4:7] <= b"999"):
        raise ValueError(f"{name}: invalid DEX magic")


def validate_manifest(manifest: dict, has_dex: bool) -> None:
    if manifest.get("formatVersion") != SUPPORTED_FORMAT_VERSION:
        raise ValueError(f"Unsupported formatVersion: {manifest.get('formatVersion')} (expected 2)")

    pid = str(manifest.get("id", "")).strip()
    if not (3 <= len(pid) <= 128 and ID_RE.match(pid)):
        raise ValueError(f"Invalid plugin id: {pid!r}")

    if not str(manifest.get("version", "")).strip():
        raise ValueError("manifest.version must be non-empty")
    if int(manifest.get("versionCode", 0)) < 1:
        raise ValueError("manifest.versionCode must be >= 1")
    if int(manifest.get("apiVersion", 0)) < 1:
        raise ValueError("manifest.apiVersion must be >= 1")
    if not str(manifest.get("name", "")).strip():
        raise ValueError("manifest.name must be non-empty")

    cl = manifest.get("classLoader", "isolated")
    if cl not in SUPPORTED_CLASSLOADERS:
        raise ValueError(f"Unsupported classLoader: {cl!r}")

    capabilities = set(manifest.get("capabilities") or [])
    targets = manifest.get("targets")
    if not isinstance(targets, list) or not targets:
        raise ValueError("manifest.targets must be a non-empty array")

    seen_targets = set()
    for t in targets:
        if not isinstance(t, dict):
            raise ValueError("Each target must be an object")
        pkg = str(t.get("package", "")).strip()
        if not pkg:
            raise ValueError("Target package must be non-empty")
        if pkg in seen_targets:
            raise ValueError(f"Duplicate target package: {pkg}")
        seen_targets.add(pkg)

        allow_ss = bool(t.get("allowSystemServer", False))
        if pkg == "android":
            if not allow_ss or "system_server" not in capabilities:
                raise ValueError("Target 'android' requires allowSystemServer=true and 'system_server' capability")
        elif allow_ss:
            raise ValueError(f"allowSystemServer is only allowed for 'android', not {pkg!r}")

    if has_dex:
        root_entry = str(manifest.get("entryClass", "")).strip()
        if not root_entry and not all(str(t.get("entryClass", "")).strip() for t in targets):
            raise ValueError("DEX plugin must define 'entryClass' at root or on every target")

    components = manifest.get("components")
    if components is not None:
        if not isinstance(components, dict):
            raise ValueError("components must be an object")
        declared_activities = set()
        activities = components.get("activities")
        if activities is not None:
            if not isinstance(activities, list):
                raise ValueError("components.activities must be a list")
            for idx, item in enumerate(activities):
                if isinstance(item, str):
                    cls = item.strip()
                elif isinstance(item, dict):
                    raw_cls = item.get("class")
                    if not isinstance(raw_cls, str) or not raw_cls.strip():
                        raise ValueError(f"components.activities[{idx}].class must be a non-empty string")
                    cls = raw_cls.strip()
                    if "exported" in item and not isinstance(item["exported"], bool):
                        raise ValueError(f"components.activities[{idx}].exported must be a boolean")
                else:
                    raise ValueError(f"components.activities[{idx}] must be a string or object")
                if not cls:
                    raise ValueError(f"components.activities[{idx}] must be non-empty")
                if cls in declared_activities:
                    raise ValueError(f"Duplicate activity in components.activities: {cls}")
                declared_activities.add(cls)
        exported_activities = components.get("exportedActivities")
        if exported_activities is not None:
            if not isinstance(exported_activities, list):
                raise ValueError("components.exportedActivities must be a list")
            for idx, item in enumerate(exported_activities):
                if not isinstance(item, str) or not item.strip():
                    raise ValueError(f"components.exportedActivities[{idx}] must be a non-empty string")
                if item.strip() not in declared_activities:
                    raise ValueError(f"exportedActivities entry {item!r} is not declared in components.activities")

    ui_schema = manifest.get("uiSchema") or []
    if not isinstance(ui_schema, list):
        raise ValueError("uiSchema must be a list")
    seen_keys = set()
    for item in ui_schema:
        if not isinstance(item, dict):
            raise ValueError("Each uiSchema item must be an object")
        itype = item.get("type")
        key = str(item.get("key", "")).strip()
        if itype not in SUPPORTED_UI_TYPES:
            raise ValueError(f"Unsupported uiSchema type: {itype!r}")
        if not UI_KEY_RE.fullmatch(key) or key in seen_keys:
            raise ValueError(f"Invalid or duplicate uiSchema key: {key!r}")
        if not str(item.get("title", "")).strip():
            raise ValueError(f"uiSchema item {key!r} requires a title")
        seen_keys.add(key)


def canonical_payload(file_bytes: dict[str, bytes]) -> bytes:
    lines = []
    for path in sorted(file_bytes.keys()):
        if path == SIGNATURE_ENTRY:
            continue
        digest = hashlib.sha256(file_bytes[path]).hexdigest()
        lines.append(f"{digest}  {path}\n".encode("utf-8"))
    return DOMAIN_PREFIX + b"".join(lines)


def openssl_sign_ed25519(private_key_pem: Path, payload: bytes) -> bytes:
    with tempfile.TemporaryDirectory() as tmp:
        payload_path = Path(tmp) / "payload.bin"
        sig_path = Path(tmp) / "sig.bin"
        payload_path.write_bytes(payload)
        proc = subprocess.run(
            [
                "openssl", "pkeyutl", "-sign", "-rawin",
                "-inkey", str(private_key_pem),
                "-in", str(payload_path),
                "-out", str(sig_path),
            ],
            capture_output=True,
            text=True,
        )
        if proc.returncode != 0:
            raise RuntimeError(f"openssl sign failed: {proc.stderr.strip()}")
        sig = sig_path.read_bytes()
        if len(sig) != 64:
            raise RuntimeError(f"Expected 64-byte Ed25519 signature, got {len(sig)}")
        return sig


def openssl_verify_ed25519(public_key_pem: Path, payload: bytes, signature: bytes) -> bool:
    if len(signature) != 64:
        return False
    with tempfile.TemporaryDirectory() as tmp:
        payload_path = Path(tmp) / "payload.bin"
        sig_path = Path(tmp) / "sig.bin"
        payload_path.write_bytes(payload)
        sig_path.write_bytes(signature)
        proc = subprocess.run(
            [
                "openssl", "pkeyutl", "-verify", "-rawin",
                "-pubin", "-inkey", str(public_key_pem),
                "-in", str(payload_path),
                "-sigfile", str(sig_path),
            ],
            capture_output=True,
            text=True,
        )
        return proc.returncode == 0


def cmd_keygen(args: argparse.Namespace) -> int:
    priv = Path(args.private_key)
    pub = Path(args.public_key)
    priv.parent.mkdir(parents=True, exist_ok=True)
    pub.parent.mkdir(parents=True, exist_ok=True)

    proc = subprocess.run(
        ["openssl", "genpkey", "-algorithm", "Ed25519", "-out", str(priv)],
        capture_output=True,
        text=True,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"openssl genpkey failed: {proc.stderr.strip()}")

    proc_pub = subprocess.run(
        ["openssl", "pkey", "-in", str(priv), "-pubout", "-out", str(pub)],
        capture_output=True,
        text=True,
    )
    if proc_pub.returncode != 0:
        raise RuntimeError(f"openssl pkey -pubout failed: {proc_pub.stderr.strip()}")
    print(f"Generated Ed25519 keypair: private={priv} public={pub}")
    return 0


def cmd_pack(args: argparse.Namespace) -> int:
    src_dir = Path(args.source_dir)
    manifest_path = src_dir / "manifest.json"
    if not manifest_path.is_file():
        raise FileNotFoundError(f"Missing manifest.json in {src_dir}")

    manifest_bytes = manifest_path.read_bytes()
    manifest = json.loads(manifest_bytes.decode("utf-8"))

    file_bytes: dict[str, bytes] = {"manifest.json": manifest_bytes}
    dex_names = []
    for item in sorted(src_dir.rglob("*")):
        if not item.is_file():
            continue
        rel = item.relative_to(src_dir).as_posix()
        if rel in ("manifest.json", SIGNATURE_ENTRY):
            continue
        if DEX_RE.match(rel):
            data = item.read_bytes()
            validate_dex_header(data, rel)
            file_bytes[rel] = data
            dex_names.append(rel)
        elif rel == "script.arc" or rel.startswith("assets/"):
            file_bytes[rel] = item.read_bytes()

    validate_manifest(manifest, has_dex=bool(dex_names))

    if args.private_key:
        sig = openssl_sign_ed25519(Path(args.private_key), canonical_payload(file_bytes))
        file_bytes[SIGNATURE_ENTRY] = sig
    elif not args.unsigned:
        raise ValueError("Either --private-key or --unsigned must be specified")

    out_path = Path(args.output)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(out_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for rel in sorted(file_bytes.keys()):
            zi = zipfile.ZipInfo(rel, date_time=(2026, 1, 1, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zf.writestr(zi, file_bytes[rel])

    print(f"Packed {manifest['id']} v{manifest['version']} -> {out_path} ({out_path.stat().st_size} bytes)")
    return 0


def read_arc_entries(arc_path: Path) -> dict[str, bytes]:
    entries: dict[str, bytes] = {}
    with zipfile.ZipFile(arc_path, "r") as zf:
        for info in zf.infolist():
            name = info.filename
            if name.startswith("/") or "\\" in name or ".." in name.split("/"):
                raise ValueError(f"Unsafe ZIP entry: {name!r}")
            if info.is_dir():
                continue
            if name in entries:
                raise ValueError(f"Duplicate ZIP entry: {name!r}")
            entries[name] = zf.read(name)
    return entries


def cmd_verify(args: argparse.Namespace) -> int:
    arc_path = Path(args.arc_file)
    entries = read_arc_entries(arc_path)
    if "manifest.json" not in entries:
        raise ValueError("Missing manifest.json")
    manifest = json.loads(entries["manifest.json"].decode("utf-8"))
    dex_names = [k for k in entries if DEX_RE.match(k)]
    for name in dex_names:
        validate_dex_header(entries[name], name)
    validate_manifest(manifest, has_dex=bool(dex_names))

    sig = entries.get(SIGNATURE_ENTRY)
    if sig is None:
        if args.allow_unsigned:
            print(f"VERIFIED (unsigned dev package): {manifest['id']} v{manifest['version']}")
            return 0
        raise ValueError("Missing signature.ed25519")

    if not args.public_key:
        raise ValueError("--public-key is required to verify signed .arc")

    ok = openssl_verify_ed25519(Path(args.public_key), canonical_payload(entries), sig)
    if not ok:
        raise ValueError("Ed25519 signature verification failed")

    print(f"VERIFIED (Ed25519 OK): {manifest['id']} v{manifest['version']}")
    return 0


def cmd_inspect(args: argparse.Namespace) -> int:
    arc_path = Path(args.arc_file)
    entries = read_arc_entries(arc_path)
    manifest = json.loads(entries["manifest.json"].decode("utf-8"))
    report = {
        "archive": str(arc_path),
        "archive_sha256": hashlib.sha256(arc_path.read_bytes()).hexdigest(),
        "signed": SIGNATURE_ENTRY in entries,
        "entries": sorted(entries.keys()),
        "manifest": manifest,
    }
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="arc v2 plugin packager and Ed25519 tool")
    sub = parser.add_subparsers(dest="command", required=True)

    p_keygen = sub.add_parser("keygen", help="Generate Ed25519 keypair via openssl")
    p_keygen.add_argument("--private-key", required=True)
    p_keygen.add_argument("--public-key", required=True)
    p_keygen.set_defaults(func=cmd_keygen)

    p_pack = sub.add_parser("pack", help="Pack directory into .arc v2 archive")
    p_pack.add_argument("source_dir")
    p_pack.add_argument("-o", "--output", required=True)
    p_pack.add_argument("--private-key")
    p_pack.add_argument("--unsigned", action="store_true")
    p_pack.set_defaults(func=cmd_pack)

    p_verify = sub.add_parser("verify", help="Verify .arc v2 archive and signature")
    p_verify.add_argument("arc_file")
    p_verify.add_argument("--public-key")
    p_verify.add_argument("--allow-unsigned", action="store_true")
    p_verify.set_defaults(func=cmd_verify)

    p_inspect = sub.add_parser("inspect", help="Print .arc v2 manifest and entries")
    p_inspect.add_argument("arc_file")
    p_inspect.set_defaults(func=cmd_inspect)

    args = parser.parse_args()
    try:
        return args.func(args)
    except Exception as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
