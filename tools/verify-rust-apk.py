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


def verify_stored_alignment(raw, info):
    # Only stored native libraries are mmap'ed directly from the ZIP. Deflated
    # libraries use the existing extraction path (useLegacyPackaging=true).
    if info.compress_type != zipfile.ZIP_STORED:
        return
    raw.seek(info.header_offset)
    header = raw.read(30)
    if len(header) != 30 or header[:4] != b"PK\x03\x04":
        raise ValueError("Invalid ZIP local header")
    name_len, extra_len = struct.unpack_from("<HH", header, 26)
    if (info.header_offset + 30 + name_len + extra_len) % 16384:
        raise ValueError("Stored native library is not ZIP-aligned to 16 KiB")


def verify_apk(mode, apk):
    with zipfile.ZipFile(apk) as archive, open(apk, "rb") as raw:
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
        # Every packaged native library must meet the ARM64/16 KiB contract,
        # including Xray and third-party libraries, not just Rust/JNI.
        for entry in sorted(native):
            if not entry.startswith(PREFIX) or "/" in entry[len(PREFIX):] or not entry.endswith(".so"):
                raise ValueError(f"Unexpected native APK entry: {entry}")
            data = archive.read(entry)
            try:
                verify_elf(data)
                verify_stored_alignment(raw, archive.getinfo(entry))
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
        def package(entries, overrides=None, stored=False, aligned=False):
            with warnings.catch_warnings():
                warnings.simplefilter("ignore", UserWarning)
                with zipfile.ZipFile(apk, "w", compression=zipfile.ZIP_DEFLATED) as archive:
                    for entry in entries:
                        data = (overrides or {}).get(entry, elf())
                        if stored:
                            info = zipfile.ZipInfo(entry)
                            if aligned:
                                pad = (-(archive.fp.tell() + 30 + len(entry.encode("ascii")))) % 16384
                                if 0 < pad < 4:
                                    pad += 16384
                                if pad:
                                    info.extra = struct.pack("<HH", 0xFFFF, pad - 4) + bytes(pad - 4)
                            archive.writestr(info, data)
                        else:
                            archive.writestr(entry, data)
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
        extra = PREFIX + "libandroidx.graphics.path.so"
        package(base + [extra])
        verify_apk("candidate", apk)
        package(base, {base[0]: elf(4096)})
        rejected(lambda: verify_apk("candidate", apk))
        package(base + [extra], {extra: elf(machine=62)})
        rejected(lambda: verify_apk("candidate", apk))
        package(base + ["lib/x86_64/libextra.so"])
        rejected(lambda: verify_apk("candidate", apk))
        package(base, stored=True)
        rejected(lambda: verify_apk("candidate", apk))
        package(base + [extra], stored=True, aligned=True)
        verify_apk("candidate", apk)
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
