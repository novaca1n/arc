#!/usr/bin/env python3
"""Read-only DEX ABI inspector for .apk and .arc archives.

Reports `STATIC ONLY: DEX definitions, not runtime linkage`.
"""

import argparse
import hashlib
import json
from pathlib import Path
import re
import struct
import zipfile
import zlib

DEX_NAME_RE = re.compile(r"^classes\d*\.dex$")


def uleb(data, offset):
    value = 0
    for shift in range(0, 35, 7):
        byte = data[offset]
        offset += 1
        value |= (byte & 127) << shift
        if byte < 128:
            return value, offset
    raise ValueError("Invalid ULEB128")


class Dex:
    def __init__(self, data):
        if data[:4] != b"dex\n" or data[7] != 0 or not (b"000" <= data[4:7] <= b"999"):
            raise ValueError("Not a standard DEX")
        if len(data) != self_size(data):
            raise ValueError("DEX size mismatch")
        if struct.unpack_from("<I", data, 40)[0] != 0x12345678:
            raise ValueError("Unsupported DEX endianness")
        if hashlib.sha1(data[32:]).digest() != data[12:32]:
            raise ValueError("DEX SHA1 mismatch")
        if zlib.adler32(data[12:]) & 0xFFFFFFFF != struct.unpack_from("<I", data, 8)[0]:
            raise ValueError("DEX Adler32 mismatch")
        self.data = data
        size, offset = struct.unpack_from("<II", data, 56)
        self.strings = []
        for i in range(size):
            address = struct.unpack_from("<I", data, offset + 4 * i)[0]
            _, address = uleb(data, address)
            text = data[address:data.index(b"\0", address)].decode("utf-8", errors="replace")
            self.strings.append(text)
        size, offset = struct.unpack_from("<II", data, 64)
        self.types = [self.strings[struct.unpack_from("<I", data, offset + 4 * i)[0]]
                      for i in range(size)]
        size, offset = struct.unpack_from("<II", data, 72)
        self.protos = []
        for i in range(size):
            _, result, parameters = struct.unpack_from("<III", data, offset + 12 * i)
            self.protos.append("(" + "".join(self.type_list(parameters)) + ")" + self.types[result])
        size, offset = struct.unpack_from("<II", data, 80)
        self.fields = []
        for i in range(size):
            owner, kind, name = struct.unpack_from("<HHI", data, offset + 8 * i)
            self.fields.append((self.types[owner], self.strings[name], self.types[kind]))
        size, offset = struct.unpack_from("<II", data, 88)
        self.methods = []
        for i in range(size):
            owner, proto, name = struct.unpack_from("<HHI", data, offset + 8 * i)
            self.methods.append((self.types[owner], self.strings[name], self.protos[proto]))

    def type_list(self, offset):
        if not offset:
            return []
        size = struct.unpack_from("<I", self.data, offset)[0]
        return [self.types[struct.unpack_from("<H", self.data, offset + 4 + 2 * i)[0]]
                for i in range(size)]

    def definitions(self):
        size, offset = struct.unpack_from("<II", self.data, 96)
        for i in range(size):
            kind, flags, parent, interfaces, _, _, address, _ = struct.unpack_from(
                "<8I", self.data, offset + 32 * i)
            item = {
                "name": self.types[kind],
                "access_flags": flags,
                "superclass": None if parent == 0xFFFFFFFF else self.types[parent],
                "interfaces": self.type_list(interfaces),
                "fields": [],
                "methods": [],
            }
            if address:
                counts = []
                for _ in range(4):
                    count, address = uleb(self.data, address)
                    counts.append(count)
                for category, count in zip(("static", "instance"), counts[:2]):
                    index = 0
                    for _ in range(count):
                        difference, address = uleb(self.data, address)
                        access, address = uleb(self.data, address)
                        index += difference
                        owner, name, descriptor = self.fields[index]
                        if owner != item["name"]:
                            raise ValueError("Field definition owner mismatch")
                        item["fields"].append({
                            "name": name,
                            "descriptor": descriptor,
                            "access_flags": access,
                            "kind": category,
                        })
                for category, count in zip(("direct", "virtual"), counts[2:]):
                    index = 0
                    for _ in range(count):
                        difference, address = uleb(self.data, address)
                        access, address = uleb(self.data, address)
                        code, address = uleb(self.data, address)
                        index += difference
                        owner, name, descriptor = self.methods[index]
                        if owner != item["name"]:
                            raise ValueError("Method definition owner mismatch")
                        item["methods"].append({
                            "name": name,
                            "descriptor": descriptor,
                            "access_flags": access,
                            "kind": category,
                            "has_code": code != 0,
                        })
            yield item


def self_size(data):
    return struct.unpack_from("<I", data, 32)[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path, help="Path to .apk or .arc file")
    parser.add_argument("--class-name", action="append", default=[])
    parser.add_argument("--prefix", action="append", default=[])
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    exact = {"L" + name.replace(".", "/") + ";" for name in args.class_name}
    prefixes = ["L" + name.replace(".", "/") for name in args.prefix]
    selected = []
    names = set()
    with zipfile.ZipFile(args.archive) as archive:
        for path in archive.namelist():
            if "/" in path or not DEX_NAME_RE.match(path):
                continue
            for definition in Dex(archive.read(path)).definitions():
                name = definition["name"]
                if name in names:
                    raise ValueError("Duplicate class definition: " + name)
                names.add(name)
                if not exact and not prefixes or name in exact or any(name.startswith(p) for p in prefixes):
                    selected.append({"dex": path, **definition})
    report = {
        "validation": "STATIC ONLY: DEX definitions, not runtime linkage",
        "archive_sha256": hashlib.sha256(args.archive.read_bytes()).hexdigest(),
        "total_class_definitions": len(names),
        "missing_requested_classes": sorted(exact - names),
        "classes": sorted(selected, key=lambda item: item["name"]),
    }
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    print(f"DEX classes: {len(names)}; selected: {len(selected)}; missing: {len(exact - names)}")


if __name__ == "__main__":
    main()
