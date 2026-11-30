#!/usr/bin/env python3
"""Strict physical acceptance, or explicitly authorized pending testing pre-release."""
import json
import re
import sys
import unittest

REQUIRED = {
    "arm64_4k", "arm64_16k", "optimized_clone", "tun", "reconnect",
    "network_transition", "failover", "kill_switch", "dns_routes",
    "process_cleanup", "resource_comparison",
}

def verify(record, prerelease=False):
    if not isinstance(record, dict):
        raise ValueError("Invalid acceptance record")
    if prerelease and record.get("status") == "pending":
        tests = record.get("tests")
        if not isinstance(tests, dict) or set(tests) != REQUIRED or any(type(v) is not bool for v in tests.values()):
            raise ValueError("Invalid pending acceptance record")
        if not isinstance(record.get("evidence"), list):
            raise ValueError("Invalid pending evidence list")
        # A pending record is not a pass. Known failures use status=failed and
        # are rejected even with explicit pre-release authorization.
        return
    if record.get("status") != "accepted":
        raise ValueError("Rust physical acceptance is pending; signing/publication blocked")
    tests = record.get("tests")
    if not isinstance(tests, dict) or set(tests) != REQUIRED or any(tests[k] is not True for k in REQUIRED):
        raise ValueError("Incomplete Rust physical acceptance")
    evidence = record.get("evidence")
    if not isinstance(evidence, list) or not evidence:
        raise ValueError("Missing acceptance evidence")
    pages = set()
    for entry in evidence:
        if not isinstance(entry, dict) or not re.fullmatch(r"[a-f0-9]{64}", str(entry.get("apk_sha256", ""))):
            raise ValueError("Evidence must identify the tested APK SHA-256")
        if entry.get("page_size") not in (4096, 16384) or not isinstance(entry.get("report"), str) or not entry["report"].strip():
            raise ValueError("Evidence must identify the page size and report")
        pages.add(entry["page_size"])
    if pages != {4096, 16384}:
        raise ValueError("Both ARM64 kernel page sizes require evidence")

class Tests(unittest.TestCase):
    def record(self):
        return {"status": "accepted", "tests": dict.fromkeys(REQUIRED, True),
                "evidence": [{"apk_sha256": "a" * 64, "page_size": p, "report": "synthetic fixture"}
                             for p in (4096, 16384)]}
    def test_accepted_fixture(self):
        verify(self.record())
    def test_pending_or_failed(self):
        for status in ("pending", "failed"):
            record = self.record()
            record["status"] = status
            with self.assertRaises(ValueError):
                verify(record)
    def test_pending_requires_explicit_prerelease(self):
        record = {"status": "pending", "tests": dict.fromkeys(REQUIRED, False), "evidence": []}
        with self.assertRaises(ValueError):
            verify(record)
        verify(record, prerelease=True)
        record["status"] = "failed"
        with self.assertRaises(ValueError):
            verify(record, prerelease=True)
    def test_malformed_pending(self):
        record = {"status": "pending", "tests": {}, "evidence": []}
        with self.assertRaises(ValueError):
            verify(record, prerelease=True)
    def test_incomplete(self):
        record = self.record()
        record["tests"]["tun"] = False
        with self.assertRaises(ValueError):
            verify(record)
    def test_missing_page_size(self):
        record = self.record()
        record["evidence"].pop()
        with self.assertRaises(ValueError):
            verify(record)
    def test_bad_digest(self):
        record = self.record()
        record["evidence"][0]["apk_sha256"] = "missing"
        with self.assertRaises(ValueError):
            verify(record)

if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]])
    elif len(sys.argv) == 2 or (len(sys.argv) == 3 and sys.argv[1] == "--prerelease"):
        try:
            with open(sys.argv[-1], encoding="utf-8") as file:
                record = json.load(file)
            verify(record, prerelease=len(sys.argv) == 3)
        except (OSError, ValueError, TypeError) as exc:
            sys.exit(str(exc))
        if record["status"] == "pending":
            print("Authorized testing pre-release; physical acceptance remains PENDING")
        else:
            print("Recorded Rust physical acceptance: PASS")
    else:
        sys.exit("Usage: verify-rust-promotion.py [--prerelease] RECORD | --self-test")
