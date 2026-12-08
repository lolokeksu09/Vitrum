#!/usr/bin/env python3
"""Verify Rust APK native packaging without executing its contents."""
import hashlib
import pathlib
import struct
import sys
import tempfile
import zipfile

NAMES = ("libvitrum_process.so", "libspawn_rust_jni.so")
FIXTURE = "libvitrum_fd_probe.so"
PREFIX = "lib/arm64-v8a/"


def verify_elf(data):
    # ELF64 little-endian AArch64 ET_DYN: shared libraries and PIE fixture.
    if len(data) < 64 or data[:7] != b"\x7fELF\x02\x01\x01":
        raise ValueError("Invalid ELF64 header")
    kind, machine, version = struct.unpack_from("<HHI", data, 16)
    if (kind, machine, version) != (3, 183, 1):
        raise ValueError("Expected AArch64 ET_DYN")
    phoff = struct.unpack_from("<Q", data, 32)[0]
    ehsize, phentsize, phnum = struct.unpack_from("<HHH", data, 52)
    if ehsize != 64 or phentsize != 56 or not phnum or phoff < ehsize:
        raise ValueError("Invalid program header table")
    if phoff + phentsize * phnum > len(data):
        raise ValueError("Truncated program header table")
    loads = 0
    for i in range(phnum):
        typ, flags, offset, vaddr, _, filesz, memsz, align = struct.unpack_from(
            "<IIQQQQQQ", data, phoff + i * phentsize
        )
        if typ != 1:
            continue
        loads += 1
        if align < 16384 or align & (align - 1) or offset % align != vaddr % align:
            raise ValueError("LOAD segment is not compatible with 16 KiB pages")
        if filesz > memsz or offset + filesz > len(data):
            raise ValueError("Invalid LOAD segment bounds")
    if not loads:
        raise ValueError("Missing LOAD segments")


def verify_apk(mode, apk):
    with zipfile.ZipFile(apk) as archive:
        entries = archive.namelist()
        native = [n for n in entries if n.startswith("lib/") and not n.endswith("/")]
        if len(native) != len(set(native)):
            raise ValueError("Duplicate native APK entries")
        matching = [n for n in native if n.rsplit("/", 1)[-1] in (*NAMES, FIXTURE)]
        if mode == "absent":
            if matching:
                raise ValueError("Unexpected Rust libraries in regular APK")
            return
        if mode not in ("candidate", "device-test"):
            raise ValueError("Unknown verification mode")
        if any(n.rsplit("/", 1)[-1] == "libspawn.so" for n in native):
            raise ValueError("Rust APK must not package the obsolete C backend")
        expected = [PREFIX + name for name in NAMES]
        if mode == "device-test":
            expected.append(PREFIX + FIXTURE)
        if sorted(matching) != sorted(expected):
            raise ValueError("Candidate native library set mismatch")
        if PREFIX + "libxray.so" not in native:
            raise ValueError("Candidate missing Xray")
        # Gradle may strip native symbols; inspect actual packaged Rust ELF
        # bytes rather than equating them with the pre-packaging digest.
        for entry in expected:
            data = archive.read(entry)
            try:
                verify_elf(data)
            except ValueError as exc:
                raise ValueError(f"{entry}: {exc}") from exc
            print(entry, hashlib.sha256(data).hexdigest())


def self_test():
    import warnings
    def elf(align=16384, machine=183, filesz=120):
        header = bytearray(120)
        header[:7] = b"\x7fELF\x02\x01\x01"
        struct.pack_into("<HHI", header, 16, 3, machine, 1)
        struct.pack_into("<Q", header, 32, 64)
        struct.pack_into("<HHH", header, 52, 64, 56, 1)
        struct.pack_into("<IIQQQQQQ", header, 64, 1, 5, 0, 0, 0, filesz, filesz, align)
        return bytes(header)

    def rejected(check):
        try:
            check()
        except ValueError:
            return
        raise AssertionError("Invalid fixture accepted")

    verify_elf(elf())
    verify_elf(elf(65536))
    for bad in (elf(4096), elf(24576), elf(machine=62), elf(filesz=121), elf()[:80], b"bad"):
        rejected(lambda: verify_elf(bad))
    with tempfile.TemporaryDirectory() as tmp:
        apk = pathlib.Path(tmp) / "fixture.apk"
        def package(entries):
            with warnings.catch_warnings():
                warnings.simplefilter("ignore", UserWarning)
                with zipfile.ZipFile(apk, "w") as archive:
                    for entry in entries:
                        archive.writestr(entry, elf())
        base = [PREFIX + "libxray.so", *(PREFIX + name for name in NAMES)]
        package(base)
        verify_apk("candidate", apk)
        rejected(lambda: verify_apk("absent", apk))
        rejected(lambda: verify_apk("device-test", apk))
        package(base + [PREFIX + FIXTURE])
        verify_apk("device-test", apk)
        rejected(lambda: verify_apk("candidate", apk))
        for bad in (base + [base[0]], base + [PREFIX + "libspawn.so"], base[1:], base[:-1]):
            package(bad)
            rejected(lambda: verify_apk("candidate", apk))
        package([PREFIX + "libxray.so", PREFIX + "libspawn.so"])
        verify_apk("absent", apk)
    print("Rust APK verification self-test PASS")


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        self_test()
    elif len(sys.argv) == 3:
        mode, apk = sys.argv[1:]
        try:
            verify_apk(mode, apk)
        except (ValueError, OSError, zipfile.BadZipFile) as exc:
            raise SystemExit(str(exc))
        print(f"Rust APK packaging: {mode} PASS ({pathlib.Path(apk).name})")
    else:
        raise SystemExit("Usage: verify-rust-apk.py --self-test | MODE APK")
