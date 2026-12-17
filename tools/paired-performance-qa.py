#!/usr/bin/env python3
"""Paired, isolated Android 13 debug measurements. No production VPN traffic."""
import argparse
import hashlib
import importlib.util
import json
import math
import re
import statistics
import subprocess
import tempfile
import time
from pathlib import Path

spec = importlib.util.spec_from_file_location("showcase", Path(__file__).with_name("showcase-performance-qa.py"))
showcase = importlib.util.module_from_spec(spec)
spec.loader.exec_module(showcase)
shared = showcase.shared
PACKAGE = shared.PACKAGE
PHASES = (("servers", "Servers", "Search by name"),
          ("routes", "Routes", "Rules"),
          ("settings", "Settings", "Search settings"),
          ("home", None, "Connect"))
ORDER = (("base", "candidate"), ("candidate", "base"),
         ("candidate", "base"), ("base", "candidate"))
CYCLES = 2
SETTLE = 2
PROTOCOL = "paired-navigation-v1"


def context():
    value = showcase.context()
    value.update(protocol=PROTOCOL, samples=len(ORDER),
                 workload="four alternating pairs, synthetic disconnected debug; warm-up then cold launch; two verified Servers/Routes/Settings/Home cycles per arm",
                 settle_seconds=SETTLE)
    return value


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def installed_digest(expected):
    paths = shared.adb("shell", "pm", "path", PACKAGE).splitlines()
    if len(paths) != 1 or not re.fullmatch(r"package:/[A-Za-z0-9_./~+=-]+/base\.apk", paths[0]):
        raise ValueError("Expected one installed base APK")
    result = shared.adb("shell", "sha256sum", paths[0][len("package:"):]).split()
    if not result or result[0] != expected:
        raise ValueError("Installed APK does not match built UI APK")


def ui(mode, label):
    # Reuse the existing verified accessibility hierarchy navigation, not coordinates
    # guessed from screen dimensions. XML is synthetic and discarded immediately.
    with tempfile.TemporaryDirectory() as temp:
        path = Path(temp) / "ui.xml"
        shared.adb("shell", "uiautomator", "dump", "/sdcard/vitrum-pair.xml")
        shared.adb("pull", "/sdcard/vitrum-pair.xml", str(path))
        return shared.command("python3", str(Path(__file__).with_name("showcase-ui-assert.py")),
                              str(path), mode, label)


def launch():
    shared.adb("shell", "am", "force-stop", PACKAGE)
    if shared.pid() is not None:
        raise ValueError("Expected stopped process before cold launch")
    output = shared.adb("shell", "am", "start", "-W", "-n", shared.ACTIVITY,
                        "--ez", "vitrum_demo", "true", "--ez", "vitrum_offline", "false",
                        "--es", "vitrum_screen", "home", "--es", "vitrum_theme", "dark",
                        "--es", "vitrum_lang", "en", timeout=120)
    millis = shared.parse_startup(output)
    process = showcase.exact_pid()
    time.sleep(shared.SETTLE_SECONDS)
    shared.ensure_alive(process)
    ui("assert", "Connect")
    return millis, process


def transition(process, label, expected):
    point = ui("tap", label).split() if label else None
    if point is not None and (len(point) != 2 or not all(p.isdigit() for p in point)):
        raise ValueError("Invalid UI target")
    shared.ensure_alive(process)
    shared.adb("shell", "dumpsys", "gfxinfo", PACKAGE, "reset")
    start = showcase.snapshot(process)
    if point is not None:
        shared.adb("shell", "input", "tap", *point)
    else:
        shared.adb("shell", "input", "keyevent", "4")
    time.sleep(SETTLE)
    end = showcase.snapshot(process)
    raw = shared.adb("shell", "dumpsys", "gfxinfo", PACKAGE, "framestats")
    shared.ensure_alive(process)
    ui("assert", expected)
    shared.ensure_alive(process)
    return {"rendering": showcase.frame_metrics(raw), "cpu": showcase.cpu_delta(start, end)}


def phase_summary(rows):
    if len(rows) != CYCLES:
        raise ValueError("Missing transition repetition")
    frames = [frame for row in rows for frame in row["rendering"]["frames"]]
    enough = len(frames) >= showcase.MIN_FRAMES
    cpus = [row["cpu"]["cpu_share_percent"] for row in rows]
    return {"valid_frames": len(frames),
            "excluded_frames": sum(row["rendering"]["excluded_frames"] for row in rows),
            "frame_p95_ms": showcase.percentile([f["duration_ms"] for f in frames], .95) if enough else None,
            "deadline_miss_percent": 100 * sum(f["deadline_missed"] for f in frames) / len(frames) if enough else None,
            "cpu_share_percent": statistics.mean(cpus) if all(v is not None for v in cpus) else None}


def arm(apk, expected):
    # Environment guard is evaluated before any installation or data reset.
    if shared.pid() is not None:
        shared.adb("shell", "am", "force-stop", PACKAGE)
    shared.adb("install", "-r", str(apk), timeout=120)
    installed_digest(expected)
    if shared.adb("shell", "pm", "clear", PACKAGE) != "Success":
        raise ValueError("Could not reset isolated app data")
    shared.adb("logcat", "-c")
    launch()  # Identical warm-up; exclude first-run asset population from timed startup.
    startup, process = launch()
    pss_start = showcase.read_pss(process)
    phases = {name: [] for name, _, _ in PHASES}
    for _ in range(CYCLES):
        for name, label, expected_label in PHASES:
            phases[name].append(transition(process, label, expected_label))
    pss_end = showcase.read_pss(process)
    installed_digest(expected)
    shared.ensure_alive(process)
    return {"startup_ms": startup, "pss_start_kib": pss_start, "pss_end_kib": pss_end,
            "phases": {name: {"samples": rows, "summary": phase_summary(rows)}
                       for name, rows in phases.items()}}


def compare(base, candidate, floor, fraction=.20):
    if len(base) != len(ORDER) or len(candidate) != len(ORDER):
        raise ValueError("Incomplete paired series")
    if any(v is None for v in base + candidate):
        return {"status": "INSUFFICIENT_EVIDENCE", "base": base, "candidate": candidate}
    if any(type(v) not in (int, float) or not math.isfinite(v) or v < 0 for v in base + candidate):
        raise ValueError("Invalid measured value")
    differences = [b - a for a, b in zip(base, candidate)]
    threshold = max(floor, statistics.median(base) * fraction)
    delta = statistics.median(differences)
    # A threshold crossing alone is not enough: all paired differences must
    # agree in direction. Still advisory, never a proof of causal attribution.
    if delta >= threshold and all(d > 0 for d in differences):
        status = "REGRESSION_CANDIDATE"
    elif delta <= -threshold and all(d < 0 for d in differences):
        status = "IMPROVEMENT_CANDIDATE"
    else:
        status = "NO_CONSISTENT_THRESHOLD_SIGNAL"
    return {"status": status, "base": base, "candidate": candidate,
            "base_median": statistics.median(base), "candidate_median": statistics.median(candidate),
            "paired_deltas": differences, "median_paired_delta": delta, "threshold": threshold}


def report(rows):
    if [tuple(r["order"]) for r in rows] != list(ORDER):
        raise ValueError("Unexpected arm order")
    def metric(get, floor):
        return compare([get(r["base"]) for r in rows], [get(r["candidate"]) for r in rows], floor)
    result = {key: metric(lambda arm, k=key: arm[k], floor) for key, floor in
              (("startup_ms", 100), ("pss_start_kib", 10240), ("pss_end_kib", 10240))}
    for phase, _, _ in PHASES:
        for key in ("frame_p95_ms", "deadline_miss_percent", "cpu_share_percent"):
            floor = showcase.METRICS[key][0]
            result[phase + "." + key] = metric(lambda arm, p=phase, k=key: arm["phases"][p]["summary"][k], floor)
    return result


def self_test():
    assert compare([100]*4, [130]*4, 5)["status"] == "REGRESSION_CANDIDATE"
    assert compare([100]*4, [70]*4, 5)["status"] == "IMPROVEMENT_CANDIDATE"
    assert compare([100]*4, [140, 140, 99, 140], 5)["status"] == "NO_CONSISTENT_THRESHOLD_SIGNAL"
    assert compare([100]*4, [101]*4, 5)["status"] == "NO_CONSISTENT_THRESHOLD_SIGNAL"
    assert compare([100]*4, [None, 100, 100, 100], 5)["status"] == "INSUFFICIENT_EVIDENCE"
    for a, b in [([1], [1]), ([1]*4, [float("nan")]*4), ([1]*4, [-1]*4)]:
        try:
            compare(a, b, 5)
        except ValueError:
            pass
        else:
            raise AssertionError("Invalid comparison accepted")
    f = {"duration_ms": 8, "deadline_missed": False}
    sample = {"rendering": {"frames": [f]*4, "excluded_frames": 1}, "cpu": {"cpu_share_percent": None}}
    assert phase_summary([sample, sample])["frame_p95_ms"] is None
    sample["rendering"]["frames"] = [f]*5
    assert phase_summary([sample, sample])["frame_p95_ms"] == 8
    assert phase_summary([sample, sample])["cpu_share_percent"] is None
    print("PASS: paired order, signal consistency, missing/invalid evidence and frame threshold")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--base-apk", type=Path)
    parser.add_argument("--candidate-apk", type=Path)
    parser.add_argument("--base-sha")
    parser.add_argument("--candidate-sha")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    if args.self_test:
        self_test()
        return
    if not all((args.base_apk, args.candidate_apk, args.base_sha, args.candidate_sha, args.out)):
        parser.error("Both APKs, exact source SHAs and output are required")
    environment = context()
    for sha in (args.base_sha, args.candidate_sha):
        if not shared.SHA.fullmatch(sha):
            raise ValueError("Expected exact Git source SHA")
        shared.command("git", "cat-file", "-e", sha + "^{commit}")
    shared.command("git", "merge-base", "--is-ancestor", args.base_sha, args.candidate_sha)
    if args.base_sha == args.candidate_sha:
        raise ValueError("Baseline and candidate must differ")
    apks = {"base": args.base_apk, "candidate": args.candidate_apk}
    sources = {"base": args.base_sha, "candidate": args.candidate_sha}
    identities = {name: {"sha": sources[name], "tree": shared.command("git", "rev-parse", sources[name] + "^{tree}"),
                         "apk_sha256": digest(apk)} for name, apk in apks.items()}
    args.out.mkdir(parents=True, exist_ok=True)
    evidence = {"protocol": PROTOCOL, "environment": environment, "run": shared.run_identity(),
                "sources": identities, "order": ORDER, "cycles_per_arm": CYCLES,
                "limitations": ["Debug synthetic disconnected navigation only; no VPN/TUN, signed release or energy inference.",
                    "Same runner and emulator, alternating order; residual thermal/JIT/load noise remains.",
                    "ActivityManager TotalTime is not fully drawn time. CPU is process share, not battery or system CPU.",
                    "Frame durations and deadline misses are not physical FPS; insufficient data stays unknown."],
                "rounds": []}
    path = args.out / "report.json"
    try:
        for index, order in enumerate(ORDER, 1):
            row = {"index": index, "order": order}
            evidence["rounds"].append(row)
            for name in order:
                if context() != environment:
                    raise ValueError("Emulator environment changed during comparison")
                row[name] = arm(apks[name], identities[name]["apk_sha256"])
                print(f"Pair {index} {name}: startup {row[name]['startup_ms']} ms; PSS {row[name]['pss_end_kib']} KiB", flush=True)
        evidence["metrics"] = report(evidence["rounds"])
        evidence["status"] = "COMPARED"
        for key, value in evidence["metrics"].items():
            print(f"{key}: {value['status']} {value.get('median_paired_delta', 'unknown')}", flush=True)
    except Exception:
        evidence["status"] = "INCOMPLETE"
        raise
    finally:
        path.write_text(json.dumps(evidence, indent=2, allow_nan=False) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
