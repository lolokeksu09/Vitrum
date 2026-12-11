#!/usr/bin/env python3
"""Measure rendering and main-process CPU on the existing isolated showcase."""
import argparse
import csv
import hashlib
import importlib.util
import io
import json
import math
import re
import statistics
import subprocess
import tempfile
import time
import zipfile
from pathlib import Path

# Reuse the startup QA environment and exact source provenance contract.
spec = importlib.util.spec_from_file_location("startup_qa", Path(__file__).with_name("startup-performance-qa.py"))
shared = importlib.util.module_from_spec(spec)
spec.loader.exec_module(shared)

PACKAGE = shared.PACKAGE
PROTOCOL = "navigation-frame-cpu-v1"
ARTIFACT = "vitrum-ui-performance-qa"
SAMPLES = 3
MAX_ARCHIVE = 16 * 1024 * 1024
MAX_TIMESTAMP = 2 ** 63 - 1
MIN_FRAMES = 10
METRICS = {"frame_p50_ms": (3, .20), "frame_p95_ms": (5, .20),
           "deadline_miss_percent": (5, .20), "cpu_share_percent": (1, .20)}


def cpu_stat(text, expected_pid):
    # Linux proc stat field 2 is parenthesized and may contain spaces or ')'.
    end = text.rfind(")")
    if end < 0 or text.split("(", 1)[0].strip() != expected_pid:
        raise ValueError("Invalid process stat identity")
    fields = text[end + 1:].split()
    if len(fields) < 20:
        raise ValueError("Incomplete process stat")
    # Remaining fields begin at field 3: utime/stime 14/15, starttime 22.
    user, system, started = int(fields[11]), int(fields[12]), int(fields[19])
    if min(user, system) < 0 or started <= 0:
        raise ValueError("Invalid process CPU counters")
    return {"ticks": user + system, "start_ticks": started}


def system_ticks(text):
    rows = [line.split() for line in text.splitlines() if line.startswith("cpu ")]
    if len(rows) != 1 or len(rows[0]) < 9:
        raise ValueError("Missing aggregate CPU counters")
    # user/nice already include guest ticks; do not double count guest fields.
    values = list(map(int, rows[0][1:9]))
    if min(values) < 0:
        raise ValueError("Invalid aggregate CPU counters")
    return sum(values)


def try_read(*args):
    result = subprocess.run(["adb", "shell", *args], text=True, capture_output=True, timeout=30)
    if result.returncode:
        # Only known lack of access is a missing metric; transport/parser errors are failures.
        message = result.stdout + result.stderr
        if re.search(r"Permission denied|Operation not permitted", message, re.I):
            return None
        raise ValueError("Could not read CPU counters: " + message.strip()[:200])
    return result.stdout


def snapshot(pid):
    process = try_read("run-as", PACKAGE, "cat", f"/proc/{pid}/stat")
    aggregate = try_read("cat", "/proc/stat")
    return {"process": cpu_stat(process, pid) if process is not None else None,
            "system_ticks": system_ticks(aggregate) if aggregate is not None else None,
            "monotonic_ns": time.monotonic_ns()}


def cpu_delta(start, end):
    elapsed = (end["monotonic_ns"] - start["monotonic_ns"]) / 1e9
    if elapsed <= 0:
        raise ValueError("Invalid CPU sample interval")
    result = {"elapsed_seconds": elapsed, "process_ticks": None, "ticks_per_second": None,
              "cpu_share_percent": None, "status": "UNAVAILABLE"}
    if start["process"] is None or end["process"] is None:
        return result
    if start["process"]["start_ticks"] != end["process"]["start_ticks"]:
        raise ValueError("Process start identity changed during workload")
    delta = end["process"]["ticks"] - start["process"]["ticks"]
    if delta < 0:
        raise ValueError("Process CPU counter regressed")
    result.update(process_ticks=delta, ticks_per_second=delta / elapsed, status="PROCESS_TICKS_ONLY")
    if start["system_ticks"] is None or end["system_ticks"] is None:
        return result
    total = end["system_ticks"] - start["system_ticks"]
    if total <= 0 or delta > total:
        raise ValueError("Invalid aggregate CPU interval")
    result.update(cpu_share_percent=100 * delta / total, status="MEASURED")
    return result


def percentile(values, fraction):
    if not values:
        return None
    return sorted(values)[math.ceil(len(values) * fraction) - 1]


def frame_metrics(text):
    required = {"Flags", "IntendedVsync", "FrameCompleted", "FrameDeadline"}
    inside, header = False, None
    valid, skipped, sections = [], 0, 0
    for line in text.splitlines():
        line = line.strip()
        if line == "---PROFILEDATA---":
            inside = not inside
            header = None
            if inside:
                sections += 1
            continue
        if not inside or not line:
            continue
        fields = next(csv.reader([line]))
        if fields and fields[0] == "Flags":
            header = fields
            if not required.issubset(header) or len(set(k for k in header if k)) != len([k for k in header if k]):
                raise ValueError("Unsupported or duplicate gfxinfo frame schema")
            continue
        if header is None or len(fields) != len(header):
            raise ValueError("Malformed gfxinfo frame row")
        row = dict(zip(header, fields))
        flags, intended, completed, deadline = (int(row[k]) for k in ("Flags", "IntendedVsync", "FrameCompleted", "FrameDeadline"))
        # Flagged/incomplete rows are not ordinary completed frames. Count explicitly.
        if flags or not (0 < intended < completed < MAX_TIMESTAMP and intended < deadline < MAX_TIMESTAMP):
            skipped += 1
            continue
        valid.append({"duration_ms": (completed - intended) / 1e6,
                      "deadline_missed": completed > deadline})
    if inside or not sections:
        raise ValueError("No complete gfxinfo profile section")
    durations = [row["duration_ms"] for row in valid]
    total = re.findall(r"^Total frames rendered:\s*(\d+)\s*$", text, re.M)
    return {"valid_frames": len(valid), "excluded_frames": skipped,
            "reported_total_frames": int(total[0]) if len(total) == 1 else None,
            "status": "MEASURED" if len(valid) >= MIN_FRAMES else "INSUFFICIENT_FRAMES",
            "frame_p50_ms": percentile(durations, .50),
            "frame_p95_ms": percentile(durations, .95),
            "frame_max_ms": max(durations) if durations else None,
            "deadline_miss_percent": 100 * sum(r["deadline_missed"] for r in valid) / len(valid) if valid else None,
            "frames": valid}


def exact_pid():
    process = shared.pid()
    if process is None:
        raise ValueError("Showcase process missing")
    shared.ensure_alive(process)
    return process


def context():
    value = shared.environment()
    value.update(protocol=PROTOCOL, samples=SAMPLES,
                 workload="debug synthetic disconnected navigation: Servers, Routes, Settings, Back; verified UI hierarchy and 2-second settle per transition")
    value.pop("settle_seconds", None)
    value["animations"] = {key: shared.adb("shell", "settings", "get", "global", key)
                           for key in ("animator_duration_scale", "transition_animation_scale", "window_animation_scale")}
    return value


def begin(folder, index, apk):
    if not 1 <= index <= SAMPLES:
        raise ValueError("Invalid sample index")
    folder.mkdir(parents=True, exist_ok=True)
    env, identity, process = context(), shared.run_identity(), exact_pid()
    with apk.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    pss_before = read_pss(process)
    shared.adb("shell", "dumpsys", "gfxinfo", PACKAGE, "reset")
    shared.ensure_alive(process)
    state = {"sample": index, "identity": identity, "environment": env, "apk_sha256": digest,
             "pid": process, "pss_before_kib": pss_before, "start": snapshot(process)}
    with (folder / f"{index}-start.json").open("x", encoding="utf-8") as stream:
        json.dump(state, stream)


def end(folder, index):
    state = json.loads((folder / f"{index}-start.json").read_text())
    process = state["pid"]
    shared.ensure_alive(process)
    finish = snapshot(process)
    raw = shared.adb("shell", "dumpsys", "gfxinfo", PACKAGE, "framestats")
    (folder / f"{index}-framestats.txt").write_text(raw + "\n", encoding="utf-8")
    shared.ensure_alive(process)
    result = dict(state, end=finish, cpu=cpu_delta(state["start"], finish), rendering=frame_metrics(raw),
                  pss_after_kib=read_pss(process))
    with (folder / f"{index}-sample.json").open("x", encoding="utf-8") as stream:
        json.dump(result, stream, indent=2)
    print(f"UI performance sample {index}: {result['rendering']['valid_frames']} frames; CPU {result['cpu']['status']}")


RESOURCE_PROTOCOL = "resource-retention-background-v1"
BACKGROUND_INTERVAL = 15
BACKGROUND_POINTS = 5
PSS_FLOOR = 10 * 1024
PSS_FRACTION = .20


def read_pss(process):
    shared.ensure_alive(process)
    value = shared.parse_pss(shared.adb("shell", "dumpsys", "meminfo", "-s", process))
    shared.ensure_alive(process)
    return value


def foreground_package(text):
    # Android 13 reports topResumedActivity; mResumedActivity is a fallback.
    for field in ("topResumedActivity", "mResumedActivity"):
        matches = re.findall(r"\b" + field + r"\s*[:=]\s*ActivityRecord\{[^\n]*?\bu\d+\s+([A-Za-z0-9_.]+)/", text)
        if matches:
            if len(set(matches)) != 1:
                raise ValueError("Ambiguous resumed activity")
            return matches[0]
    return None


def wait_foreground(expected, process):
    for attempt in range(11):
        shared.ensure_alive(process)
        package = foreground_package(shared.adb("shell", "dumpsys", "activity", "activities"))
        if package == expected:
            return
        if attempt != 10:
            time.sleep(.5)
    raise ValueError("Expected foreground package not confirmed: " + expected)


def background(folder):
    samples = [json.loads((folder / f"{i}-sample.json").read_text()) for i in range(1, SAMPLES + 1)]
    process = exact_pid()
    identity = shared.run_identity()
    if any(s["pid"] != process or s["identity"] != identity for s in samples):
        raise ValueError("Background workload process or source identity mismatch")
    wait_foreground(PACKAGE, process)
    home = shared.adb("shell", "cmd", "package", "resolve-activity", "--brief",
                      "-a", "android.intent.action.MAIN", "-c", "android.intent.category.HOME")
    component = home.splitlines()[-1].strip()
    if not re.fullmatch(r"[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+", component):
        raise ValueError("Could not resolve emulator HOME activity")
    launcher = component.split("/")[0]
    if launcher == PACKAGE:
        raise ValueError("Vitrum must not be the HOME activity")
    foreground_pss = read_pss(process)
    shared.adb("shell", "input", "keyevent", "KEYCODE_HOME")
    wait_foreground(launcher, process)
    # Settle once after leaving the foreground, then sample four fixed intervals.
    time.sleep(3)
    wait_foreground(launcher, process)
    started = time.monotonic()
    points = []
    for index in range(BACKGROUND_POINTS):
        time.sleep(max(0, started + index * BACKGROUND_INTERVAL - time.monotonic()))
        wait_foreground(launcher, process)
        counters = snapshot(process)
        value = read_pss(process)
        wait_foreground(launcher, process)
        points.append({"point": index, "elapsed_seconds": time.monotonic() - started,
                       "pss_kib": value, "counters": counters})
    cpu = cpu_delta(points[0]["counters"], points[-1]["counters"])
    # Resume the same synthetic Activity/process, never force-stop/relaunch the demo.
    shared.adb("shell", "am", "start", "-W", "-n", shared.ACTIVITY, timeout=120)
    wait_foreground(PACKAGE, process)
    restored_pss = read_pss(process)
    evidence = {"protocol": RESOURCE_PROTOCOL, "identity": identity, "pid": process,
                "launcher": launcher, "interval_seconds": BACKGROUND_INTERVAL,
                "foreground_pss_kib": foreground_pss, "restored_pss_kib": restored_pss,
                "points": points, "cpu": cpu}
    with (folder / "background.json").open("x", encoding="utf-8") as stream:
        json.dump(evidence, stream, indent=2)
    print("PASS: same process observed in background and resumed")


def pss_value(value):
    if type(value) is not int or value <= 0 or value > 4 * 1024 * 1024:
        raise ValueError("Invalid resource PSS sample")
    return value


def retention(values):
    values = [pss_value(v) for v in values]
    if len(values) < 3:
        raise ValueError("Insufficient PSS series")
    delta = values[-1] - values[0]
    # Require sustained nondecreasing observed points, not just a one-off spike.
    growth = (delta >= max(PSS_FLOOR, values[0] * PSS_FRACTION)
              and all(b >= a for a, b in zip(values, values[1:])))
    return {"series_kib": values, "delta_kib": delta, "peak_kib": max(values),
            "delta_percent": 100 * delta / values[0],
            "status": "GROWTH_CANDIDATE" if growth else "NO_SUSTAINED_GROWTH_SIGNAL"}


def resource_summary(samples, idle):
    if [s["sample"] for s in samples] != list(range(1, SAMPLES + 1)):
        raise ValueError("Incomplete foreground resource series")
    if idle["protocol"] != RESOURCE_PROTOCOL or idle["interval_seconds"] != BACKGROUND_INTERVAL:
        raise ValueError("Unexpected background protocol")
    if any(s["identity"] != idle["identity"] or s["pid"] != idle["pid"] for s in samples):
        raise ValueError("Resource evidence identity mismatch")
    points = idle["points"]
    if [p["point"] for p in points] != list(range(BACKGROUND_POINTS)):
        raise ValueError("Incomplete background series")
    elapsed = [p["elapsed_seconds"] for p in points]
    if any(not isinstance(v, (int, float)) or not math.isfinite(v) or v < 0 for v in elapsed):
        raise ValueError("Invalid background sample timing")
    if any(b <= a for a, b in zip(elapsed, elapsed[1:])) or elapsed[-1] - elapsed[0] < 55:
        raise ValueError("Background interval too short")
    before = [pss_value(s["pss_before_kib"]) for s in samples]
    after = [pss_value(s["pss_after_kib"]) for s in samples]
    # Compare completed cycles: first cycle may populate caches.
    foreground = retention(after)
    background_result = retention([p["pss_kib"] for p in points])
    cpu = idle["cpu"]
    cpu_share = cpu["cpu_share_percent"] if cpu["status"] == "MEASURED" else None
    if cpu_share is not None and (not math.isfinite(cpu_share) or not 0 <= cpu_share <= 100):
        raise ValueError("Invalid background CPU share")
    return {"protocol": RESOURCE_PROTOCOL, "foreground_before_kib": before,
            "foreground_retention": foreground, "background_retention": background_result,
            "background_cpu_status": cpu["status"], "background_cpu_share_percent": cpu_share,
            "background_ticks_per_second": cpu["ticks_per_second"],
            "foreground_pss_kib": pss_value(idle["foreground_pss_kib"]),
            "restored_pss_kib": pss_value(idle["restored_pss_kib"])}


def resource_compare(current, previous):
    if previous is None or "resources" not in previous:
        return {"status": "NO_RESOURCE_BASELINE", "metrics": {}}
    if current["environment"] != previous["environment"] or not all(
            current["environment"].get(k) for k in ("host_cpu", "runner_os", "runner_image", "android_fingerprint")):
        return {"status": "INCOMPARABLE_ENVIRONMENT", "metrics": {}}
    old, new = previous["resources"], current["resources"]
    if old["protocol"] != new["protocol"]:
        return {"status": "INCOMPARABLE_PROTOCOL", "metrics": {}}
    metrics = {}
    for key in ("foreground_retention", "background_retention"):
        before, after = old[key]["delta_kib"], new[key]["delta_kib"]
        delta = after - before
        threshold = max(PSS_FLOOR, abs(before) * PSS_FRACTION)
        metrics[key] = {"baseline_growth_kib": before, "current_growth_kib": after,
                        "delta_kib": delta, "status": "REGRESSION_CANDIDATE" if delta >= threshold
                        else "IMPROVEMENT_CANDIDATE" if -delta >= threshold else "WITHIN_ADVISORY_THRESHOLD"}
    before, after = old["background_cpu_share_percent"], new["background_cpu_share_percent"]
    if before is None or after is None:
        metrics["background_cpu_share_percent"] = {"status": "INSUFFICIENT_EVIDENCE"}
    else:
        delta = after - before
        threshold = max(1, before * .20)
        metrics["background_cpu_share_percent"] = {"before": before, "after": after, "delta": delta,
            "status": "REGRESSION_CANDIDATE" if delta >= threshold else
                      "IMPROVEMENT_CANDIDATE" if -delta >= threshold else "WITHIN_ADVISORY_THRESHOLD"}
    return {"status": "COMPARED", "metrics": metrics}


def summarize(samples):
    if [r["sample"] for r in samples] != list(range(1, SAMPLES + 1)):
        raise ValueError("Incomplete navigation workload samples")
    result = {}
    for key in METRICS:
        values = []
        for sample in samples:
            source = sample["cpu"] if key == "cpu_share_percent" else sample["rendering"]
            if source["status"] != "MEASURED":
                continue
            value = source[key]
            if type(value) not in (int, float) or not math.isfinite(value) or value < 0:
                raise ValueError("Invalid measured UI metric")
            values.append(value)
        result[key] = {"status": "MEASURED" if len(values) == SAMPLES else "INSUFFICIENT_EVIDENCE",
                       "samples": len(values), "median": statistics.median(values) if len(values) == SAMPLES else None,
                       "min": min(values) if values else None, "max": max(values) if values else None}
    return result


def compare(current, previous):
    if previous is None:
        return {"status": "NO_BASELINE", "metrics": {}}
    if current["environment"] != previous["environment"]:
        return {"status": "INCOMPARABLE_ENVIRONMENT", "metrics": {}}
    if not all(current["environment"].get(k) for k in ("host_cpu", "runner_os", "runner_image", "android_fingerprint")):
        return {"status": "INCOMPLETE_ENVIRONMENT", "metrics": {}}
    metrics = {}
    before, after = summarize(previous["samples"]), summarize(current["samples"])
    for key, (floor, fraction) in METRICS.items():
        old, new = before[key]["median"], after[key]["median"]
        if old is None or new is None:
            metrics[key] = {"status": "INSUFFICIENT_EVIDENCE"}
            continue
        delta = new - old
        # Percentage metrics use an absolute percentage-point floor.
        threshold = max(floor, old * fraction)
        metrics[key] = {"before": old, "after": new, "delta": delta,
                        "status": "REGRESSION_CANDIDATE" if delta >= threshold else
                        "IMPROVEMENT_CANDIDATE" if -delta >= threshold else "WITHIN_ADVISORY_THRESHOLD"}
    return {"status": "COMPARED", "metrics": metrics}


def baseline(repo, base, current_id):
    if not shared.SHA.fullmatch(base):
        raise ValueError("Invalid integrated base SHA")
    shared.command("git", "cat-file", "-e", base + "^{commit}")
    runs = shared.api(f"repos/{repo}/actions/workflows/showcase-emulator.yml/runs?status=success&per_page=50")["workflow_runs"]
    for run in runs:
        sha = run.get("head_sha", "")
        if (run["id"] == current_id or not shared.SHA.fullmatch(sha)
                or (run.get("head_repository") or {}).get("full_name") != repo or run.get("conclusion") != "success"):
            continue
        if subprocess.run(["git", "merge-base", "--is-ancestor", sha, base],
                          stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode:
            continue
        for item in shared.api(f"repos/{repo}/actions/runs/{run['id']}/artifacts?per_page=100")["artifacts"]:
            if item["name"] != ARTIFACT or item["expired"]:
                continue
            if item["size_in_bytes"] > MAX_ARCHIVE:
                raise ValueError("Oversized UI baseline")
            with tempfile.TemporaryFile() as temp:
                subprocess.run(["gh", "api", "--method", "GET", f"repos/{repo}/actions/artifacts/{item['id']}/zip"],
                               stdout=temp, check=True, timeout=120)
                if temp.tell() > MAX_ARCHIVE:
                    raise ValueError("Oversized downloaded UI baseline")
                temp.seek(0)
                data = temp.read()
            if "sha256:" + hashlib.sha256(data).hexdigest() != item.get("digest"):
                raise ValueError("UI baseline digest mismatch")
            with zipfile.ZipFile(io.BytesIO(data)) as archive:
                files = [e for e in archive.infolist() if not e.is_dir() and Path(e.filename).name == "report.json"]
                if len(files) != 1 or files[0].file_size > MAX_ARCHIVE:
                    raise ValueError("Invalid UI baseline inventory")
                report = json.loads(archive.read(files[0]))
            if report["identity"]["run_id"] != run["id"]:
                raise ValueError("UI baseline run identity mismatch")
            if report["identity"]["tree_sha"] != shared.command("git", "rev-parse", sha + "^{tree}"):
                continue
            summarize(report["samples"])
            return report, {"run_id": run["id"], "head_sha": sha, "artifact_id": item["id"], "digest": item["digest"]}
    return None, None


def report(folder, repo, base):
    samples = [json.loads((folder / f"{i}-sample.json").read_text()) for i in range(1, SAMPLES + 1)]
    identity, env, digest = shared.run_identity(), samples[0]["environment"], samples[0]["apk_sha256"]
    if not re.fullmatch(r"[a-f0-9]{64}", digest):
        raise ValueError("Missing debug APK identity")
    if any(s["identity"] != identity or s["environment"] != env or s["apk_sha256"] != digest or s["pid"] != samples[0]["pid"] for s in samples):
        raise ValueError("UI performance samples differ in revision, process or environment")
    current = {"identity": identity, "environment": env, "apk_sha256": digest,
               "samples": samples, "summary": summarize(samples)}
    idle = json.loads((folder / "background.json").read_text())
    current["resources"] = resource_summary(samples, idle)
    current["background_evidence"] = idle
    old, origin = baseline(repo, base, identity["run_id"])
    current["baseline"] = origin
    current["comparison"] = compare(current, old)
    current["resource_comparison"] = resource_compare(current, old)
    current["limitations"] = [
        "Debug x86_64 synthetic UI; animations disabled. Not physical release or VPN runtime.",
        "gfxinfo reports bounded recent frame history; excluded/flagged and insufficient frames are explicit.",
        "FrameCompleted minus IntendedVsync is a rendering duration proxy, not actual presented FPS.",
        "Deadline misses are a rendering proxy, not platform-certified jank or microfreeze detection.",
        "CPU share is main-process tick delta / aggregate guest CPU ticks, including idle across all guest cores.",
        "UI hierarchy checks and deliberate waits are part of the measured workload. CPU counters may be unavailable.",
        "Median deltas are advisory; no battery or energy claim.",
        "Three navigation cycles and a one-minute disconnected background window are short resource probes, not a long-running leak or active VPN test.",
        "PSS is affected by caches, shared-page accounting and garbage collection. Growth signals require investigation."
    ]
    (folder / "report.json").write_text(json.dumps(current, indent=2) + "\n", encoding="utf-8")
    lines = ["## Vitrum UI Performance QA", "", f"Comparison: **{current['comparison']['status']}**", "",
             "| Metric | Median | Sample range | Evidence |", "|---|---:|---:|---|"]
    for key, stats in current["summary"].items():
        median = "—" if stats["median"] is None else f"{stats['median']:.3f}"
        spread = "—" if stats["min"] is None else f"{stats['min']:.3f}–{stats['max']:.3f}"
        lines.append(f"| {key} | {median} | {spread} | {stats['samples']}/{SAMPLES} |")
    for key, metric in current["comparison"]["metrics"].items():
        delta = f" ({metric['delta']:+.3f})" if "delta" in metric else ""
        lines.append(f"\n- {key}: {metric['status']}{delta}")
    resources = current["resources"]
    lines.extend(["", "### Resource retention and background", "",
                  f"Resource comparison: **{current['resource_comparison']['status']}**", "",
                  "| Probe | PSS series (KiB) | Change (KiB) | Signal |", "|---|---|---:|---|"])
    for key in ("foreground_retention", "background_retention"):
        row = resources[key]
        lines.append(f"| {key} | {' / '.join(map(str, row['series_kib']))} | {row['delta_kib']:+d} | {row['status']} |")
    share = resources["background_cpu_share_percent"]
    lines.append(f"\nBackground CPU share: {'unavailable' if share is None else f'{share:.3f}%'} ({resources['background_cpu_status']}).")
    for key, metric in current["resource_comparison"]["metrics"].items():
        lines.append(f"\n- {key}: {metric['status']}")
    lines.extend(["", *["- " + item for item in current["limitations"]]])
    (folder / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")


def self_test():
    tail = ["S"] + ["0"] * 19
    tail[11], tail[12], tail[19] = "7", "3", "100"
    assert cpu_stat("42 (name ) with spaces) " + " ".join(tail), "42") == {"ticks": 10, "start_ticks": 100}
    assert system_ticks("cpu 1 2 3 4 5 6 7 8 9 10\ncpu0 1 2") == 36
    start = {"process": {"ticks": 10, "start_ticks": 100}, "system_ticks": 1000, "monotonic_ns": 10}
    end = {"process": {"ticks": 30, "start_ticks": 100}, "system_ticks": 1200, "monotonic_ns": 1000000010}
    assert cpu_delta(start, end)["cpu_share_percent"] == 10
    assert cpu_delta(start, dict(end, system_ticks=None))["status"] == "PROCESS_TICKS_ONLY"
    assert cpu_delta(start, dict(end, process=None))["status"] == "UNAVAILABLE"
    header = "---PROFILEDATA---\nFlags,IntendedVsync,FrameCompleted,FrameDeadline,\n"
    body = "\n".join(f"0,{100000000 + i * 30000000},{110000000 + i * 30000000},{120000000 + i * 30000000}," for i in range(9))
    raw = header + body + "\n0,500000000,550000000,520000000,\n1,600000000,610000000,620000000,\n---PROFILEDATA---"
    metrics = frame_metrics(raw)
    assert metrics["valid_frames"] == 10 and metrics["excluded_frames"] == 1
    assert metrics["frame_p50_ms"] == 10 and metrics["frame_p95_ms"] == 50 and metrics["deadline_miss_percent"] == 10
    assert frame_metrics(header + "---PROFILEDATA---")["status"] == "INSUFFICIENT_FRAMES"
    def rejects(fn, *args):
        try:
            fn(*args)
        except ValueError:
            return
        raise AssertionError("Invalid UI performance evidence accepted")
    rejects(frame_metrics, "no profile")
    rejects(frame_metrics, header + "0,1,\n---PROFILEDATA---")
    rejects(cpu_delta, start, dict(end, process={"ticks": 30, "start_ticks": 101}))
    env = {"host_cpu": "fixture", "runner_os": "fixture", "runner_image": "fixture", "android_fingerprint": "fixture"}
    samples = [{"sample": i, "cpu": cpu_delta(start, end), "rendering": metrics} for i in range(1, SAMPLES + 1)]
    fixture = {"environment": env, "samples": samples}
    assert summarize(samples)["frame_p95_ms"]["median"] == 50
    assert compare(fixture, None)["status"] == "NO_BASELINE"
    assert compare(fixture, fixture)["metrics"]["frame_p95_ms"]["status"] == "WITHIN_ADVISORY_THRESHOLD"
    slower = {"environment": env, "samples": [dict(s, rendering=dict(metrics, frame_p95_ms=70)) for s in samples]}
    assert compare(slower, fixture)["metrics"]["frame_p95_ms"]["status"] == "REGRESSION_CANDIDATE"
    assert compare(dict(fixture, environment={}), fixture)["status"] == "INCOMPARABLE_ENVIRONMENT"
    insufficient = [dict(s, rendering=dict(metrics, status="INSUFFICIENT_FRAMES")) for s in samples]
    assert summarize(insufficient)["frame_p95_ms"]["median"] is None
    assert foreground_package("topResumedActivity=ActivityRecord{123 u0 app.rayclient/.MainActivity t4}") == PACKAGE
    assert foreground_package("mResumedActivity: ActivityRecord{123 u0 com.android.launcher3/.Launcher t1}") == "com.android.launcher3"
    assert foreground_package("topResumedActivity=null") is None
    rejects(foreground_package, "topResumedActivity=ActivityRecord{123 u0 a.b/.A t4}\ntopResumedActivity=ActivityRecord{456 u0 c.d/.B t5}")
    assert retention([40000, 46000, 52000])["status"] == "GROWTH_CANDIDATE"
    assert retention([40000, 70000, 41000])["status"] == "NO_SUSTAINED_GROWTH_SIGNAL"
    assert retention([40000, 41000, 42000])["status"] == "NO_SUSTAINED_GROWTH_SIGNAL"
    rejects(retention, [40000, 0, 50000])
    identity = {"run_id": 1}
    probe = [dict(s, identity=identity, pid="42", pss_before_kib=40000,
                  pss_after_kib=40000 + (s["sample"] - 1) * 6000) for s in samples]
    idle = {"protocol": RESOURCE_PROTOCOL, "identity": identity, "pid": "42",
            "interval_seconds": 15, "foreground_pss_kib": 52000, "restored_pss_kib": 45000,
            "points": [{"point": i, "elapsed_seconds": i * 15, "pss_kib": 45000} for i in range(5)],
            "cpu": cpu_delta(start, end)}
    summary = resource_summary(probe, idle)
    assert summary["foreground_retention"]["status"] == "GROWTH_CANDIDATE"
    assert summary["background_retention"]["status"] == "NO_SUSTAINED_GROWTH_SIGNAL"
    rejects(resource_summary, probe, dict(idle, points=idle["points"][:-1]))
    rejects(resource_summary, probe, dict(idle, pid="43"))
    resource_fixture = dict(fixture, resources=summary)
    assert resource_compare(resource_fixture, fixture)["status"] == "NO_RESOURCE_BASELINE"
    assert resource_compare(resource_fixture, resource_fixture)["metrics"]["foreground_retention"]["status"] == "WITHIN_ADVISORY_THRESHOLD"
    print("PASS: UI frame/CPU/resource measurement and comparison self-test")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="mode", required=True)
    sub.add_parser("self-test")
    for mode in ("begin", "end"):
        sample = sub.add_parser(mode)
        sample.add_argument("--folder", type=Path, required=True)
        sample.add_argument("--sample", type=int, required=True)
        if mode == "begin":
            sample.add_argument("--apk", type=Path, required=True)
    idle = sub.add_parser("background")
    idle.add_argument("--folder", type=Path, required=True)
    summary = sub.add_parser("report")
    summary.add_argument("--folder", type=Path, required=True)
    summary.add_argument("--repo", required=True)
    summary.add_argument("--base-sha", required=True)
    args = parser.parse_args()
    if args.mode == "self-test":
        self_test()
    elif args.mode == "begin":
        begin(args.folder, args.sample, args.apk)
    elif args.mode == "end":
        end(args.folder, args.sample)
    elif args.mode == "background":
        background(args.folder)
    else:
        report(args.folder, args.repo, args.base_sha)


if __name__ == "__main__":
    main()
