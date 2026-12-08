"""Host tests for tools/audit-dex.py."""

import hashlib
import importlib.util
from pathlib import Path
import struct
import unittest
import zlib

spec = importlib.util.spec_from_file_location("audit_dex", Path(__file__).with_name("audit-dex.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)


def fixture():
    strings = ["Ltest/Tile;", "Ljava/lang/Object;", "V", "I", "<init>", "click", "counter"]
    data = bytearray(112)
    string_offset = len(data)
    data.extend(b"\0" * (4 * len(strings)))
    type_offset = len(data)
    for index in range(4):
        data.extend(struct.pack("<I", index))
    proto_offset = len(data)
    data.extend(struct.pack("<III", 2, 2, 0))
    field_offset = len(data)
    data.extend(struct.pack("<HHI", 0, 3, 6))
    method_offset = len(data)
    data.extend(struct.pack("<HHI", 0, 0, 4))
    data.extend(struct.pack("<HHI", 0, 0, 5))
    class_offset = len(data)
    data.extend(b"\0" * 32)
    class_data_offset = len(data)
    data.extend(bytes([0, 1, 1, 1, 0, 1, 0, 1, 0, 1, 1, 0]))
    for index, text in enumerate(strings):
        struct.pack_into("<I", data, string_offset + 4 * index, len(data))
        data.extend(bytes([len(text)]) + text.encode() + b"\0")
    struct.pack_into("<8I", data, class_offset, 0, 1, 1, 0, 0xFFFFFFFF, 0, class_data_offset, 0)
    data[:8] = b"dex\n041\0"
    struct.pack_into("<III", data, 32, len(data), 112, 0x12345678)
    for header_offset, count, offset in [
        (56, len(strings), string_offset),
        (64, 4, type_offset),
        (72, 1, proto_offset),
        (80, 1, field_offset),
        (88, 2, method_offset),
        (96, 1, class_offset),
    ]:
        struct.pack_into("<II", data, header_offset, count, offset)
    data[12:32] = hashlib.sha1(data[32:]).digest()
    struct.pack_into("<I", data, 8, zlib.adler32(data[12:]) & 0xFFFFFFFF)
    return bytes(data)


class DexAuditTest(unittest.TestCase):
    def test_uleb(self):
        self.assertEqual(audit.uleb(bytes([0xE5, 0x8E, 0x26]), 0), (624485, 3))

    def test_invalid_uleb(self):
        with self.assertRaises(ValueError):
            audit.uleb(b"\x80" * 5, 0)

    def test_references_are_not_definitions(self):
        dex = audit.Dex(fixture())
        self.assertIn("Ljava/lang/Object;", dex.types)
        self.assertEqual([item["name"] for item in dex.definitions()], ["Ltest/Tile;"])

    def test_member_descriptors_and_index_resets(self):
        item = next(audit.Dex(fixture()).definitions())
        self.assertEqual(item["fields"][0]["descriptor"], "I")
        self.assertEqual(
            [(m["name"], m["descriptor"], m["kind"], m["has_code"]) for m in item["methods"]],
            [("<init>", "()V", "direct", False), ("click", "()V", "virtual", False)],
        )

    def test_reject_corruption(self):
        data = bytearray(fixture())
        data[-1] ^= 1
        with self.assertRaisesRegex(ValueError, "SHA1"):
            audit.Dex(bytes(data))

    def test_reject_wrong_size(self):
        with self.assertRaisesRegex(ValueError, "size"):
            audit.Dex(fixture()[:-1])


if __name__ == "__main__":
    unittest.main()
