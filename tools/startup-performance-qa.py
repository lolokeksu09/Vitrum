#!/usr/bin/env python3
"""Measure isolated x86_64 Android startup/PSS and compare like-for-like CI evidence."""
import argparse
import hashlib
import io
import json
import os
import platform
import re
import statistics
import subprocess
import tempfile
import time
import zipfile
from pathlib import Path

PACKAGE = "app.rayclient"
ACTIVITY = PACKAGE + "/.MainActivity"
SAMPLES = 5
SETTLE_SECONDS = 3
PROTOCOL = "startup-pss-v1"
ARTIFACT = "vitrum-performance-qa"
MAX_ARCHIVE = 8 * 1024 * 1024
SHA = re.compile(r"[0-9a-f]{40}\Z")
VARIANTS = ("debug", "release")
METRICS = {"startup_ms": (100, 0.20), "pss_kib": (10 * 1024, 0.20)}


def command(*args, timeout=60):
    return subprocess.check_output(args, text=True, timeout=timeout).strip()


def adb(*args, timeout=60):
    return command("adb", *args, timeout=timeout)


def run_identity():
    return {"run_id": int(os.environ["GITHUB_RUN_ID"]),
            "run_attempt": int(os.environ.get("GITHUB_RUN_ATTEMPT", "1")),
            "source_sha": command("git", "rev-parse", "HEAD"),
            "tree_sha": command("git", "rev-parse", "HEAD^{tree}")}


def environment():
    if os.environ.get("CI") != "true":
        raise ValueError("Performance measurement is restricted to the isolated CI emulator")
    devices = [line.split() for line in adb("devices").splitlines()[1:] if line.strip()]
    if len(devices) != 1 or len(devices[0]) < 2 or not devices[0][0].startswith("emulator-") or devices[0][1] != "device":
        raise ValueError("Exactly one online isolated emulator is required")
    abi = adb("shell", "getprop", "ro.product.cpu.abi")
    sdk = adb("shell", "getprop", "ro.build.version.sdk")
    if abi != "x86_64" or sdk != "33":
        raise ValueError("Only the existing Android 13 x86_64 UI emulator is supported")
    cpuinfo = Path("/proc/cpuinfo").read_text()
    model = re.search(r"^model name\s*:\s*(.+)$", cpuinfo, re.M)
    return {"protocol": PROTOCOL, "samples": SAMPLES, "settle_seconds": SETTLE_SECONDS,
            "workload": "default post-smoke cold process launch; retained synthetic install data; no VPN",
            "android_sdk": sdk, "abi": abi,
            "android_fingerprint": adb("shell", "getprop", "ro.build.fingerprint"),
            "display_size": adb("shell", "wm", "size"),
            "display_density": adb("shell", "wm", "density"),
            "font_scale": adb("shell", "settings", "get", "system", "font_scale"),
            "host_arch": platform.machine(), "host_cpu": model.group(1).strip() if model else "",
            "host_cpus": os.cpu_count(), "runner_os": os.environ.get("ImageOS", ""),
            "runner_image": os.environ.get("ImageVersion", "")}


def parse_startup(output):
    if not re.search(r"^Status:\s*ok\s*$", output, re.M):
        raise ValueError("Activity launch did not report Status: ok")
    if not re.search(r"^LaunchState:\s*COLD\s*$", output, re.M):
        raise ValueError("Activity launch did not report LaunchState: COLD")
    values = re.findall(r"^TotalTime:\s*(\d+)\s*$", output, re.M)
    if len(values) != 1 or not 0 < int(values[0]) <= 120000:
        raise ValueError("Missing or invalid Android TotalTime")
    return int(values[0])


def parse_pss(output):
    values = re.findall(r"^\s*TOTAL PSS:\s*(\d+)(?:\s|$)", output, re.M)
    if len(values) != 1 or not 0 < int(values[0]) <= 4 * 1024 * 1024:
        raise ValueError("Missing or invalid TOTAL PSS (KiB)")
    return int(values[0])


def pid():
    result = subprocess.run(["adb", "shell", "pidof", PACKAGE], capture_output=True, text=True, timeout=15)
    value = result.stdout.strip()
    if result.returncode == 1 and not value and not result.stderr.strip():
        return None
    if result.returncode or not re.fullmatch(r"[1-9]\d*", value):
        raise ValueError("Could not identify exactly one app process")
    return value


def ensure_alive(expected):
    if pid() != expected:
        raise ValueError("App process stopped or changed during performance sample")
    crash = adb("logcat", "-d", "-b", "crash", "-v", "threadtime")
    if re.search(r"FATAL EXCEPTION|Fatal signal", crash):
        raise ValueError("Crash buffer contains a fatal event during performance measurement")


def measure(variant, apk, out):
    context = environment()
    identity = run_identity()
    apk_digest = hashlib.file_digest(apk.open("rb"), "sha256").hexdigest()
    samples = []
    for index in range(1, SAMPLES + 1):
        adb("shell", "am", "force-stop", PACKAGE)
        if pid() is not None:
            raise ValueError("Process still alive after force-stop; not a cold process launch")
        result = adb("shell", "am", "start", "-W", "-n", ACTIVITY, timeout=120)
        startup = parse_startup(result)
        process = pid()
        if process is None:
            raise ValueError("App process missing after launch")
        ensure_alive(process)
        # Fixed post-launch measurement point, not a readiness timeout or a claim of full rendering.
        time.sleep(SETTLE_SECONDS)
        ensure_alive(process)
        pss = parse_pss(adb("shell", "dumpsys", "meminfo", "-s", process))
        ensure_alive(process)
        samples.append({"sample": index, "startup_ms": startup, "pss_kib": pss})
        print(f"{variant} sample {index}: {startup} ms, PSS {pss} KiB", flush=True)
    out.mkdir(parents=True, exist_ok=True)
    (out / f"{variant}.json").write_text(json.dumps({
        "variant": variant, "identity": identity, "environment": context,
        "apk_sha256": apk_digest, "samples": samples
    }, indent=2) + "\n", encoding="utf-8")


def summarize(samples):
    if len(samples) != SAMPLES or [r["sample"] for r in samples] != list(range(1, SAMPLES + 1)):
        raise ValueError("Incomplete or duplicate performance samples")
    result = {}
    for key in METRICS:
        values = [r[key] for r in samples]
        if any(type(v) is not int or v <= 0 for v in values):
            raise ValueError("Invalid performance sample")
        result[key] = {"median": statistics.median(values), "min": min(values), "max": max(values)}
    return result


def compare(current, previous):
    if previous is None:
        return {"status": "NO_BASELINE", "variants": {}}
    if current["environment"] != previous["environment"]:
        return {"status": "INCOMPARABLE_ENVIRONMENT", "variants": {},
                "different_fields": sorted(k for k in current["environment"].keys() | previous["environment"].keys()
                                           if current["environment"].get(k) != previous["environment"].get(k))}
    # Unknown host provenance must not yield a like-for-like assertion.
    if not all(current["environment"].get(k) for k in ("host_cpu", "runner_os", "runner_image", "android_fingerprint")):
        return {"status": "INCOMPLETE_ENVIRONMENT", "variants": {}}
    metrics = {}
    for variant in VARIANTS:
        metrics[variant] = {}
        for key, (floor, fraction) in METRICS.items():
            before = summarize(previous["variants"][variant]["samples"])[key]["median"]
            after = summarize(current["variants"][variant]["samples"])[key]["median"]
            delta = after - before
            metrics[variant][key] = {
                "baseline_median": before, "current_median": after, "delta": delta,
                "delta_percent": round(100 * delta / before, 2),
                "status": "REGRESSION_CANDIDATE" if delta >= floor and delta >= before * fraction
                else "IMPROVEMENT_CANDIDATE" if -delta >= floor and -delta >= before * fraction else "WITHIN_ADVISORY_THRESHOLD"}
    return {"status": "COMPARED", "variants": metrics}


def api(endpoint, request=None, pause=time.sleep):
    # Read-only API calls occasionally fail with a truncated JSON response.
    # Retry transport/decoding failures only; never skip missing history or
    # relax downstream artifact identity, digest or report validation.
    if request is None:
        request = lambda: command("gh", "api", "--method", "GET", endpoint)
    for attempt in range(3):
        try:
            result = json.loads(request())
            if not isinstance(result, dict):
                raise ValueError("Expected GitHub API JSON object")
            return result
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, json.JSONDecodeError):
            if attempt == 2:
                raise
            print(f"Transient GitHub API read failure; retry {attempt + 1}/2", flush=True)
            pause(2 ** (attempt + 1))


def baseline_report(repo, base, current_id):
    if not SHA.fullmatch(base):
        raise ValueError("Invalid integrated base SHA")
    command("git", "cat-file", "-e", base + "^{commit}")
    runs = api(f"repos/{repo}/actions/workflows/main-app-startup-emulator.yml/runs?status=success&per_page=50")["workflow_runs"]
    for run in runs:
        sha = run.get("head_sha", "")
        if (run["id"] == current_id or not SHA.fullmatch(sha)
                or (run.get("head_repository") or {}).get("full_name") != repo
                or run.get("conclusion") != "success"):
            continue
        if subprocess.run(["git", "merge-base", "--is-ancestor", sha, base],
                          stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode:
            continue
        for item in api(f"repos/{repo}/actions/runs/{run['id']}/artifacts?per_page=100")["artifacts"]:
            if item["name"] != ARTIFACT or item["expired"]:
                continue
            if item["size_in_bytes"] > MAX_ARCHIVE:
                raise ValueError("Oversized baseline artifact")
            with tempfile.TemporaryFile() as temp:
                subprocess.run(["gh", "api", "--method", "GET",
                                f"repos/{repo}/actions/artifacts/{item['id']}/zip"],
                               stdout=temp, check=True, timeout=120)
                if temp.tell() > MAX_ARCHIVE:
                    raise ValueError("Oversized downloaded baseline artifact")
                temp.seek(0)
                data = temp.read()
            if "sha256:" + hashlib.sha256(data).hexdigest() != item.get("digest"):
                raise ValueError("Baseline artifact digest mismatch")
            with zipfile.ZipFile(io.BytesIO(data)) as archive:
                entries = [e for e in archive.infolist() if not e.is_dir() and Path(e.filename).name == "report.json"]
                if len(entries) != 1 or entries[0].file_size > MAX_ARCHIVE:
                    raise ValueError("Invalid baseline report inventory")
                report = json.loads(archive.read(entries[0]))
            if report["identity"]["run_id"] != run["id"]:
                raise ValueError("Baseline run identity mismatch")
            # A PR's synthetic merge may contain changes not in the integrated head.
            if report["identity"]["tree_sha"] != command("git", "rev-parse", sha + "^{tree}"):
                continue
            for variant in VARIANTS:
                summarize(report["variants"][variant]["samples"])
            return report, {"run_id": run["id"], "head_sha": sha, "artifact_id": item["id"],
                            "digest": item["digest"], "identity": report["identity"]}
    return None, None


def write_report(folder, repo, base):
    variants = {v: json.loads((folder / f"{v}.json").read_text()) for v in VARIANTS}
    identity = run_identity()
    context = variants["debug"]["environment"]
    for v, evidence in variants.items():
        if evidence["variant"] != v or evidence["identity"] != identity or evidence["environment"] != context:
            raise ValueError("Performance evidence identity/environment mismatch")
        if not re.fullmatch(r"[0-9a-f]{64}", evidence["apk_sha256"]):
            raise ValueError("Missing APK identity")
        evidence["summary"] = summarize(evidence["samples"])
    current = {"identity": identity, "environment": context, "variants": variants}
    previous, origin = baseline_report(repo, base, identity["run_id"])
    current["baseline"] = origin
    current["comparison"] = compare(current, previous)
    current["limitations"] = [
        "Android ActivityManager TotalTime measures initial activity launch, not fully drawn/interactive time.",
        "Five force-stopped process launches after smoke; retained install data and OS caches; not a cold device boot.",
        "PSS is a point sample of the main process, three seconds after launch; not peak memory or VPN runtime.",
        "Shared x86_64 runner noise remains even when environment metadata matches.",
        "Thresholds are advisory; no physical ARM64, CPU, frame timing, power or network claims."
    ]
    (folder / "report.json").write_text(json.dumps(current, indent=2) + "\n", encoding="utf-8")
    lines = ["## Vitrum Performance QA", "", f"Comparison: **{current['comparison']['status']}**", "",
             "| Variant | Startup median / min–max (ms) | PSS median / min–max (KiB) |", "|---|---:|---:|"]
    for v in VARIANTS:
        stats = variants[v]["summary"]
        def fmt(key):
            row = stats[key]
            return f"{row['median']} / {row['min']}–{row['max']}"
        lines.append(f"| {v} | {fmt('startup_ms')} | {fmt('pss_kib')} |")
    for v, metrics in current["comparison"]["variants"].items():
        for key, evidence in metrics.items():
            lines.append(f"\n- {v} {key}: {evidence['delta_percent']:+.2f}% — {evidence['status']}")
    lines.extend(["", *["- " + item for item in current["limitations"]], "",
                  "Full samples, APK and run identity: vitrum-performance-qa artifact."])
    (folder / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")


def self_test():
    assert parse_startup("Status: ok\nLaunchState: COLD\nTotalTime: 123\nWaitTime: 140") == 123
    assert parse_pss("  TOTAL PSS: 12345 TOTAL RSS: 23456") == 12345
    def rejects(fn, arg):
        try:
            fn(arg)
        except ValueError:
            return
        raise AssertionError("Invalid performance evidence accepted")
    rejects(parse_startup, "Status: ok\nLaunchState: WARM\nTotalTime: 123")
    rejects(parse_startup, "Status: error\nLaunchState: COLD\nTotalTime: 123")
    rejects(parse_startup, "Status: ok\nLaunchState: COLD\nTotalTime: 0")
    rejects(parse_pss, "TOTAL RSS: 12345")
    rejects(parse_pss, "TOTAL PSS: 0")
    rejects(summarize, [])
    env = {"host_cpu": "fixture", "runner_os": "fixture", "runner_image": "fixture", "android_fingerprint": "fixture"}
    def fixture(start, mem):
        return {"environment": env, "variants": {v: {"samples": [
            {"sample": i, "startup_ms": start, "pss_kib": mem} for i in range(1, SAMPLES + 1)]} for v in VARIANTS}}
    old, new = fixture(500, 50000), fixture(650, 52000)
    assert compare(new, None)["status"] == "NO_BASELINE"
    assert compare(dict(new, environment={"other": True}), old)["status"] == "INCOMPARABLE_ENVIRONMENT"
    assert compare(new, old)["variants"]["debug"]["startup_ms"]["status"] == "REGRESSION_CANDIDATE"
    assert compare(new, old)["variants"]["release"]["pss_kib"]["status"] == "WITHIN_ADVISORY_THRESHOLD"
    assert compare(old, new)["variants"]["debug"]["startup_ms"]["status"] == "IMPROVEMENT_CANDIDATE"
    assert compare(fixture(100, 50000), fixture(90, 50000))["variants"]["debug"]["startup_ms"]["status"] == "WITHIN_ADVISORY_THRESHOLD"
    # Reproduce truncated API response and failed gh process; keep exhaustion fatal.
    responses = iter(["{", subprocess.CalledProcessError(1, ["gh", "api"]), '{"artifacts": []}'])
    waits = []
    def transient():
        value = next(responses)
        if isinstance(value, Exception):
            raise value
        return value
    assert api("fixture", request=transient, pause=waits.append) == {"artifacts": []}
    assert waits == [2, 4]
    exhausted = []
    try:
        api("fixture", request=lambda: "{", pause=exhausted.append)
    except json.JSONDecodeError:
        pass
    else:
        raise AssertionError("Incomplete API response accepted after retries")
    assert exhausted == [2, 4]
    rejects(lambda value: api("fixture", request=lambda: value, pause=lambda _: None), "[]")
    print("PASS: performance measurement, API retry and comparison self-test")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="mode", required=True)
    sub.add_parser("self-test")
    capture = sub.add_parser("measure")
    capture.add_argument("--variant", choices=VARIANTS, required=True)
    capture.add_argument("--apk", type=Path, required=True)
    capture.add_argument("--out", type=Path, required=True)
    report = sub.add_parser("report")
    report.add_argument("--folder", type=Path, required=True)
    report.add_argument("--repo", required=True)
    report.add_argument("--base-sha", required=True)
    args = parser.parse_args()
    if args.mode == "self-test":
        self_test()
    elif args.mode == "measure":
        measure(args.variant, args.apk, args.out)
    else:
        write_report(args.folder, args.repo, args.base_sha)


if __name__ == "__main__":
    main()
