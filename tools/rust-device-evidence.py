#!/usr/bin/env python3
"""Read-only, APK-bound resource snapshot for Vitrum C/Rust comparisons."""
import argparse
import datetime
import json
import re
import shlex
import subprocess
import sys
import time
import unittest
from unittest.mock import patch

PACKAGES = ("app.rayclient", "app.rayclient.clone")
PHASES = ("idle", "connected", "reconnect", "failover", "probe", "after-stop")
SHA = re.compile(r"[a-fA-F0-9]{64}")


def processes(raw, package):
    if raw is None:
        return None
    lines = raw.splitlines()
    if not lines or lines[0].split() != ["PID", "PPID", "NAME"]:
        return None
    rows = []
    for line in lines[1:]:
        fields = line.split(maxsplit=2)
        if len(fields) != 3 or not fields[0].isdigit() or not fields[1].isdigit():
            return None
        rows.append((int(fields[0]), int(fields[1]), fields[2]))
    apps = sorted(pid for pid, _, name in rows if name == package)
    children = sorted(pid for pid, parent, name in rows
                      if parent in apps and name.rsplit("/", 1)[-1] == "libxray.so")
    return apps, children


def meminfo(raw):
    if raw is None:
        return None, None
    def field(name):
        match = re.search(r"\b" + name + r":\s*(\d+)", raw)
        return int(match.group(1)) if match else None
    return field("TOTAL PSS"), field("TOTAL RSS")


def cpuinfo(raw):
    if raw is None:
        return {}
    return {int(pid): float(percent) for percent, pid in
            re.findall(r"(?m)^\s*(\d+(?:\.\d+)?)%\s+(\d+)/[^:\n]+:", raw)}


def sum_known(values):
    return sum(values) if values and all(v is not None for v in values) else None


def adb_read(serial, *args):
    try:
        # None is selected only by the explicit on-device --rish option.
        command = (["rish", "-c", shlex.join(args)] if serial is None else
                   ["adb", "-s", serial, "shell", *args])
        result = subprocess.run(command, capture_output=True, text=True, timeout=20)
        return result.stdout.strip() if result.returncode == 0 else None
    except (OSError, subprocess.TimeoutExpired):
        return None


def snapshot(serial, package, expected_sha, phase):
    def read(*args):
        return adb_read(serial, *args)

    def verified_apk_path():
        paths = (read("pm", "path", package) or "").splitlines()
        if len(paths) != 1 or not re.fullmatch(r"package:/[A-Za-z0-9_./~+=-]+/base\.apk", paths[0]):
            raise ValueError("Expected one installed base APK for the selected package")
        apk = paths[0][len("package:"):]
        digest = (read("sha256sum", apk) or "").split()
        if not digest or not SHA.fullmatch(digest[0]) or digest[0].lower() != expected_sha.lower():
            raise ValueError("Installed APK digest missing or different from the expected APK")
        return apk

    apk_before = verified_apk_path()

    arch = read("uname", "-m")
    sdk = read("getprop", "ro.build.version.sdk")
    page = read("getconf", "PAGESIZE")
    if page not in ("4096", "16384"):
        page = read("getconf", "PAGE_SIZE")
    if arch != "aarch64":
        raise ValueError("An actual ARM64 kernel is required")
    before = processes(read("ps", "-A", "-o", "PID,PPID,NAME"), package)
    if before is None:
        raise ValueError("Could not read the process inventory")
    apps, children = before
    cpu = cpuinfo(read("dumpsys", "cpuinfo"))

    def group(pids):
        pss, rss, fd = [], [], []
        for pid in pids:
            a, b = meminfo(read("dumpsys", "meminfo", "-s", str(pid)))
            pss.append(a)
            rss.append(b)
            entries = read("ls", "-1", "/proc/%d/fd" % pid)
            fd.append(len(entries.splitlines()) if entries is not None and
                      all(n.isdigit() for n in entries.splitlines()) else None)
        return {
            "count": len(pids),
            "pss_kib": sum_known(pss),
            "rss_kib": sum_known(rss),
            "fd_count": sum_known(fd),
            "cpu_percent_recent_window": sum_known([cpu.get(p) for p in pids]),
        }

    app_stats, child_stats = group(apps), group(children)
    after = processes(read("ps", "-A", "-o", "PID,PPID,NAME"), package)
    if before != after:
        raise ValueError("Process inventory changed or became unreadable; repeat the snapshot")
    # An update/reinstallation may keep or restart processes during the capture.
    # Require the same installed APK path and digest at both boundaries.
    if verified_apk_path() != apk_before:
        raise ValueError("Installed APK path changed; repeat the snapshot")
    return {
        "timestamp_utc": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "package": package,
        "apk_sha256": expected_sha.lower(),
        "phase_label": phase,
        "kernel_arch": arch,
        "android_sdk": int(sdk) if sdk and sdk.isdigit() else None,
        "page_size_bytes": int(page) if page in ("4096", "16384") else None,
        "app": app_stats,
        "observed_direct_xray_children": child_stats,
        "limits": "Read-only snapshot; null=unavailable; phase is operator-supplied; "
                  "direct children only, not a proof of no orphaned processes or leaks.",
    }


def collect_snapshots(serial, package, expected_sha, phase, samples, interval):
    if not 1 <= samples <= 10 or not 0 <= interval <= 120:
        raise ValueError("Expected 1–10 samples and a 0–120 second interval")
    rows = []
    identity = None
    for index in range(samples):
        if index:
            time.sleep(interval)
        row = snapshot(serial, package, expected_sha, phase)
        current = (row["kernel_arch"], row["android_sdk"], row["page_size_bytes"])
        if identity is not None and current != identity:
            raise ValueError("Device environment changed during the series")
        identity = current
        rows.append(row)
    return rows


class ParserTests(unittest.TestCase):
    def test_exact_package_and_parent(self):
        raw = ("PID PPID NAME\n10 1 app.rayclient\n11 1 app.rayclient.clone\n"
               "20 10 /data/app/libxray.so\n21 11 libxray.so\n"
               "22 10 unrelated\n23 1 libxray.so\n")
        self.assertEqual(processes(raw, "app.rayclient"), ([10], [20]))
        self.assertEqual(processes(raw, "app.rayclient.clone"), ([11], [21]))
        self.assertIsNone(processes("error", "app.rayclient"))

    def test_unknown_not_zero(self):
        self.assertEqual(meminfo("TOTAL PSS: 123 TOTAL RSS: 456"), (123, 456))
        self.assertEqual(meminfo("permission denied"), (None, None))
        self.assertIsNone(sum_known([1, None]))
        self.assertIsNone(sum_known([]))
        self.assertEqual(sum_known([0, 2]), 2)

    def test_snapshot_rejects_mismatched_apk(self):
        with patch(__name__ + ".adb_read", side_effect=[
            "package:/data/app/test/base.apk", "a" * 64 + "  base.apk"
        ]) as read:
            with self.assertRaisesRegex(ValueError, "digest missing or different"):
                snapshot("test", "app.rayclient", "b" * 64, "idle")
            self.assertEqual(read.call_count, 2)

    def test_snapshot_rejects_process_restart(self):
        with patch(__name__ + ".adb_read", side_effect=[
            "package:/data/app/test/base.apk", "a" * 64 + "  base.apk",
            "aarch64", "35", "4096", "PID PPID NAME\n10 1 app.rayclient",
            "0% 10/app.rayclient: 0% user",
            "TOTAL PSS: 100 TOTAL RSS: 200", None,
            "PID PPID NAME\n11 1 app.rayclient"
        ]):
            with self.assertRaisesRegex(ValueError, "Process inventory changed"):
                snapshot("test", "app.rayclient", "a" * 64, "connected")

    def test_snapshot_rejects_apk_changed_during_measurement(self):
        inventory = "PID PPID NAME\n10 1 app.rayclient"
        prefix = ["package:/data/app/test/base.apk", "a" * 64 + "  base.apk",
                  "aarch64", "35", "4096", inventory, None,
                  "TOTAL PSS: 100 TOTAL RSS: 200", None, inventory]
        for path, digest in [
            ("package:/data/app/test/base.apk", "b" * 64),
            ("package:/data/app/other/base.apk", "a" * 64),
        ]:
            with patch(__name__ + ".adb_read", side_effect=prefix + [path, digest + "  base.apk"]):
                with self.assertRaisesRegex(ValueError, "Installed APK"):
                    snapshot("test", "app.rayclient", "a" * 64, "connected")

    def test_snapshot_accepts_same_apk_at_both_boundaries(self):
        inventory = "PID PPID NAME\n10 1 app.rayclient"
        path = "package:/data/app/test/base.apk"
        digest = "a" * 64 + "  base.apk"
        with patch(__name__ + ".adb_read", side_effect=[
            path, digest, "aarch64", "35", "16384", inventory,
            "1.5% 10/app.rayclient: 1% user",
            "TOTAL PSS: 100 TOTAL RSS: 200", None, inventory, path, digest
        ]):
            result = snapshot("test", "app.rayclient", "a" * 64, "connected")
            self.assertEqual(result["page_size_bytes"], 16384)
            self.assertEqual(result["app"]["pss_kib"], 100)
            self.assertIsNone(result["app"]["fd_count"])
            self.assertEqual(result["observed_direct_xray_children"]["count"], 0)

    def test_explicit_rish_transport_quotes_shell_args(self):
        with patch(__name__ + ".subprocess.run", return_value=subprocess.CompletedProcess([], 0, "ok\n", "")) as run:
            self.assertEqual(adb_read(None, "sha256sum", "/data/app/a b/base.apk"), "ok")
            run.assert_called_once_with(["rish", "-c", "sha256sum '/data/app/a b/base.apk'"],
                                        capture_output=True, text=True, timeout=20)

    def test_adb_transport_unchanged_and_failure_not_retried(self):
        with patch(__name__ + ".subprocess.run", return_value=subprocess.CompletedProcess([], 1, "bad", "")) as run:
            self.assertIsNone(adb_read("device", "uname", "-m"))
            run.assert_called_once_with(["adb", "-s", "device", "shell", "uname", "-m"],
                                        capture_output=True, text=True, timeout=20)
        with patch(__name__ + ".subprocess.run", side_effect=OSError) as run:
            self.assertIsNone(adb_read(None, "uname", "-m"))
            self.assertEqual(run.call_count, 1)

    def test_collect_samples_preserves_identity_and_intervals(self):
        sample = {"kernel_arch": "aarch64", "android_sdk": 37, "page_size_bytes": 4096}
        with patch(__name__ + ".snapshot", return_value=sample) as capture, patch(__name__ + ".time.sleep") as sleep:
            self.assertEqual(collect_snapshots(None, "app.rayclient", "a" * 64, "connected", 3, 10), [sample] * 3)
            self.assertEqual(capture.call_count, 3)
            self.assertEqual(sleep.call_count, 2)
            sleep.assert_called_with(10)
        for count, interval in ((0, 10), (11, 10), (3, -1), (3, 121)):
            with self.assertRaises(ValueError):
                collect_snapshots(None, "app.rayclient", "a" * 64, "connected", count, interval)

    def test_collect_samples_rejects_environment_change_or_failed_capture(self):
        first = {"kernel_arch": "aarch64", "android_sdk": 37, "page_size_bytes": 4096}
        second = dict(first, page_size_bytes=16384)
        for series in ([first, second], [first, ValueError("bad APK")]):
            with patch(__name__ + ".snapshot", side_effect=series), patch(__name__ + ".time.sleep"):
                with self.assertRaises(ValueError):
                    collect_snapshots(None, "app.rayclient", "a" * 64, "idle", 2, 0)

    def test_cpu_uses_pid(self):
        raw = "  2.3% 12/app.rayclient: 2% user\n  0% 13/libxray.so: 0% user\n"
        self.assertEqual(cpuinfo(raw), {12: 2.3, 13: 0.0})
        self.assertEqual(cpuinfo(None), {})


def main():
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]])
        return
    parser = argparse.ArgumentParser(description=__doc__)
    transport = parser.add_mutually_exclusive_group(required=True)
    transport.add_argument("--serial", help="Explicit ADB target")
    transport.add_argument("--rish", action="store_true", help="Read-only local Shizuku/rish transport")
    parser.add_argument("--package", required=True, choices=PACKAGES)
    parser.add_argument("--sha256", required=True, help="Expected installed APK SHA-256")
    parser.add_argument("--phase", required=True, choices=PHASES)
    parser.add_argument("--samples", type=int, default=1, help="Number of snapshots (1–10)")
    parser.add_argument("--interval", type=int, default=10, help="Seconds between snapshots (0–120)")
    args = parser.parse_args()
    if not SHA.fullmatch(args.sha256):
        parser.error("Expected a 64-digit SHA-256")
    try:
        rows = collect_snapshots(args.serial, args.package, args.sha256, args.phase,
                                 args.samples, args.interval)
        # Preserve the existing single-snapshot JSON contract.
        output = rows[0] if args.samples == 1 else {
            "transport": "rish" if args.rish else "adb",
            "interval_seconds": args.interval,
            "samples": rows,
        }
        print(json.dumps(output, indent=2))
    except ValueError as exc:
        sys.exit(str(exc))


if __name__ == "__main__":
    main()
