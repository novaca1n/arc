#!/usr/bin/env python3
import hashlib
from pathlib import Path
import re
import subprocess
import sys
from zipfile import ZipFile


def digest(data):
    return hashlib.sha256(data).hexdigest()


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def verify(apk, animation, private_resources, key, apksigner, keytool):
    glyphs = {
        f"anitime/{style}/{glyph}.gif"
        for style in ("animated", "static")
        for glyph in (*range(10), "colon")
    }
    fonts = sorted(file for file in (private_resources / "font").iterdir()
                   if file.is_file() and file.suffix.lower() in {".ttf", ".otf"})
    require(len(fonts) == 32, f"Expected 32 private fonts, found {len(fonts)}")

    with ZipFile(apk) as archive:
        names = archive.namelist()
        actual = [name.removeprefix("assets/") for name in names
                  if name.startswith("assets/anitime/") and name.lower().endswith(".gif")]
        require(len(actual) == 22 and set(actual) == glyphs, "Incorrect AniTime GIF set")
        for name in glyphs:
            require(digest(archive.read(f"assets/{name}")) == digest((animation / name).read_bytes()),
                    f"Wrong AniTime GIF: {name}")
        apk_fonts = {digest(archive.read(name)) for name in names
                     if name.startswith("res/") and Path(name).suffix.lower() in {".ttf", ".otf"}}
        for font in fonts:
            require(digest(font.read_bytes()) in apk_fonts, f"Missing private font: {font.name}")

    expected_certificate = subprocess.check_output([
        keytool, "-exportcert", "-keystore", key, "-alias", "androiddebugkey", "-storepass", "android"
    ])
    signature = subprocess.check_output(["bash", apksigner, "verify", "--print-certs", apk], text=True)
    actual_signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)$", signature, re.M)
    require([value.lower() for value in actual_signers] == [digest(expected_certificate)],
            "APK certificate differs from the personal test key")
    print("Verified 22 AniTime GIFs, 32 private fonts, and the archived test certificate.")


if __name__ == "__main__":
    verify(*map(Path, sys.argv[1:]))
