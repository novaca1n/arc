#!/usr/bin/env python3
"""
build-blur-module.py — Packages `modules/arc-window-blur/` into a deterministic
Magisk/KernelSU/APatch flashable ZIP (`dist/arc-window-blur.zip`).
"""

import argparse
from pathlib import Path
import shutil
import sys
import zipfile

REQUIRED_FILES = (
    "module.prop",
    "system.prop",
    "customize.sh",
    "META-INF/com/google/android/update-binary",
    "META-INF/com/google/android/updater-script",
)

EXPECTED_BLUR_PROP = "ro.surface_flinger.supports_background_blur=1"


def validate_module_dir(module_dir: Path) -> None:
    if not module_dir.is_dir():
        raise FileNotFoundError(f"Module directory not found: {module_dir}")
    for rel in REQUIRED_FILES:
        if not (module_dir / rel).is_file():
            raise FileNotFoundError(f"Missing required module file: {module_dir / rel}")

    module_prop = (module_dir / "module.prop").read_text(encoding="utf-8")
    if "id=arc-window-blur" not in module_prop:
        raise ValueError("module.prop must declare id=arc-window-blur")

    system_prop = (module_dir / "system.prop").read_text(encoding="utf-8")
    if EXPECTED_BLUR_PROP not in system_prop:
        raise ValueError(f"system.prop must contain {EXPECTED_BLUR_PROP}")


def build_blur_module_zip(
    module_dir: Path,
    output_zip: Path,
    bundle_path: Path | None = None,
) -> Path:
    validate_module_dir(module_dir)
    output_zip.parent.mkdir(parents=True, exist_ok=True)

    files = sorted(
        (p for p in module_dir.rglob("*") if p.is_file()),
        key=lambda p: p.relative_to(module_dir).as_posix(),
    )
    with zipfile.ZipFile(output_zip, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for path in files:
            rel = path.relative_to(module_dir).as_posix()
            zi = zipfile.ZipInfo(rel, date_time=(2026, 1, 1, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            if rel.endswith("update-binary") or rel.endswith(".sh"):
                zi.external_attr = 0o100755 << 16
            else:
                zi.external_attr = 0o100644 << 16
            zf.writestr(zi, path.read_bytes())

    if bundle_path is not None:
        bundle_path.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(output_zip, bundle_path)

    return output_zip


def main() -> int:
    root_dir = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description="Build arc: Window Blur Magisk/KSU/APatch ZIP")
    parser.add_argument("--module-dir", default=str(root_dir / "modules" / "arc-window-blur"))
    parser.add_argument("--output", default=str(root_dir / "dist" / "arc-window-blur.zip"))
    parser.add_argument("--bundle-into-app", action="store_true")
    parser.add_argument(
        "--bundle-path",
        default=str(root_dir / "app" / "src" / "main" / "assets" / "modules" / "arc-window-blur.zip"),
    )

    args = parser.parse_args()
    out = build_blur_module_zip(
        module_dir=Path(args.module_dir),
        output_zip=Path(args.output),
        bundle_path=Path(args.bundle_path) if args.bundle_into_app else None,
    )
    print(f"Built {out} ({out.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
