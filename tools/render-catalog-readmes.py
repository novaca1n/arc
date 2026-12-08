#!/usr/bin/env python3
"""Render the two public GitHub Pages READMEs from the emitted repository index."""

import argparse
import json
from pathlib import Path


BADGES = """[![License](https://img.shields.io/badge/license-GPLv3-blue)](https://github.com/novaca1n/arc/blob/main/LICENSE)
![Platform](https://img.shields.io/badge/Nothing_OS_4.1-Android_16-262626)
![Signatures](https://img.shields.io/badge/Ed25519-Signed-226d56)
![Injection](https://img.shields.io/badge/Xposed-Vector-5365a2)"""

INDEX_URL = "https://novaca1n.github.io/arc-repo/repo.json"
HOST_REPO = "https://github.com/novaca1n/arc"


def cell(value: str) -> str:
    return " ".join(value.split()).replace("|", "&#124;")


def render(index: dict, russian: bool) -> str:
    if russian:
        intro = (
            f"Официальный каталог подписанных `.arc` для [arc]({HOST_REPO}) на Nothing OS 4.1 / Android 16.\n\n"
            f"В arc откройте **Plugins → Catalog** и обновите список. "
            f"Для ручного подключения введите `novaca1n/arc-repo` или [прямой URL индекса]({INDEX_URL})."
        )
        heading = "Плагины"
        header = "| Плагин | ID | Версия | Целевые процессы | Описание |"
        key_heading = "Открытый ключ Ed25519"
        key_help = "Команды ниже преобразуют Base64 SPKI (DER) в PEM и проверяют архив упаковщиком из репозитория arc."
    else:
        intro = (
            f"The official signed `.arc` catalog for [arc]({HOST_REPO}) on Nothing OS 4.1 / Android 16.\n\n"
            f"In arc, open **Plugins → Catalog** and refresh. To add the catalog manually, enter "
            f"`novaca1n/arc-repo` or the [direct index URL]({INDEX_URL})."
        )
        heading = "Plugins"
        header = "| Plugin | ID | Version | Target processes | Description |"
        key_heading = "Ed25519 public key"
        key_help = "These commands convert the Base64 SPKI (DER) key to PEM and verify an archive with the packer from arc."

    rows = []
    for entry in index["plugins"]:
        targets = ", ".join(f"`{cell(target)}`" for target in entry["targets"])
        description = entry.get("descriptionRu", entry["description"]) if russian else entry["description"]
        rows.append(
            f"| {cell(entry['name'])} | `{cell(entry['id'])}` | "
            f"[{cell(entry['version'])}]({entry['downloadUrl']}) | {targets} | {cell(description)} |"
        )

    return "\n".join([
        "# arc-repo", "", "[English](README.md) | [Русский](README.ru.md)", "",
        BADGES, "", intro, "", f"## {heading}", "", header, "| --- | --- | --- | --- | --- |",
        *rows, "", f"## {key_heading}", "", key_help, "",
        "```sh", f"ARC_SPKI='{index['signingPublicKey']}'",
        'printf "%s" "$ARC_SPKI" | base64 -d | openssl pkey -pubin -inform DER -out arc-signing.pub',
        "python3 tools/arc-packer.py verify plugin.arc --public-key arc-signing.pub",
        "```", "",
    ])


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("index", type=Path)
    args = parser.parse_args()
    index = json.loads(args.index.read_text(encoding="utf-8"))
    for name, russian in [("README.md", False), ("README.ru.md", True)]:
        args.index.with_name(name).write_text(render(index, russian), encoding="utf-8")


if __name__ == "__main__":
    main()
