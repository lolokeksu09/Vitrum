#!/usr/bin/env python3
"""Verify the exact Rust libraries in the opt-in APK and their absence otherwise."""
import hashlib
import pathlib
import sys
import zipfile

mode, apk, *args = sys.argv[1:]
names = ("libvitrum_process.so", "libspawn_rust_jni.so")
fixture = "libvitrum_fd_probe.so"
with zipfile.ZipFile(apk) as archive:
    entries = archive.namelist()
    matching = [n for n in entries if n.startswith("lib/") and n.rsplit("/", 1)[-1] in (*names, fixture)]
    if mode == "absent":
        if matching:
            raise SystemExit("Unexpected Rust libraries in regular APK")
    elif mode in ("candidate", "device-test"):
        if any(n.startswith("lib/") and n.rsplit("/", 1)[-1] == "libspawn.so" for n in entries):
            raise SystemExit("Rust APK must not package the obsolete C backend")
        expected = ["lib/arm64-v8a/" + name for name in names]
        if mode == "device-test":
            expected.append("lib/arm64-v8a/" + fixture)
        if sorted(matching) != sorted(expected):
            raise SystemExit("Candidate native library set mismatch")
        if "lib/arm64-v8a/libxray.so" not in entries:
            raise SystemExit("Candidate missing Xray")
        # Gradle may strip native symbols; verify ELF identity and nonempty
        # binaries, not a byte-for-byte match against the pre-packaging file.
        for entry in expected:
            data = archive.read(entry)
            if len(data) < 64 or data[:6] != b"\x7fELF\x02\x01" or int.from_bytes(data[18:20], "little") != 183:
                raise SystemExit("Candidate contains non-ARM64 ELF")
            print(entry, hashlib.sha256(data).hexdigest())
    else:
        raise SystemExit("Unknown verification mode")
print(f"Rust APK packaging: {mode} PASS ({pathlib.Path(apk).name})")
