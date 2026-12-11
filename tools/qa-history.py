#!/usr/bin/env python3
"""Read-only, bounded QA history. Compare each workload only with its own peers."""
import argparse
import hashlib
import html
import importlib.util
import io
import json
import math
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

spec = importlib.util.spec_from_file_location("startup_qa", Path(__file__).with_name("startup-performance-qa.py"))
shared = importlib.util.module_from_spec(spec)
spec.loader.exec_module(shared)

FAMILIES = {
    "startup": ("main-app-startup-emulator.yml", "vitrum-performance-qa"),
    "ui": ("showcase-emulator.yml", "vitrum-ui-performance-qa"),
}
MAX_RUNS = 30
MAX_HISTORY = 8
MAX_ARCHIVE = 16 * 1024 * 1024
DIGEST = re.compile(r"[a-f0-9]{64}\Z")
THRESHOLDS = {
    "debug.startup_ms": (100, .20, "ms"),
    "release.startup_ms": (100, .20, "ms"),
    "debug.pss_kib": (10240, .20, "KiB"),
    "release.pss_kib": (10240, .20, "KiB"),
    "frame_p50_ms": (3, .20, "ms"),
    "frame_p95_ms": (5, .20, "ms"),
    "deadline_miss_percent": (5, .20, "percentage points"),
    "cpu_share_percent": (1, .20, "percentage points"),
    "foreground_retention_kib": (10240, .20, "KiB"),
    "background_retention_kib": (10240, .20, "KiB"),
    "background_cpu_share_percent": (1, .20, "percentage points"),
}


def read_report(data):
    if len(data) > MAX_ARCHIVE:
        raise ValueError("Oversized history report")
    return json.loads(data)


def identity(report):
    result = report["identity"]
    if (type(result["run_id"]) is not int or result["run_id"] <= 0
            or type(result["run_attempt"]) is not int or result["run_attempt"] <= 0
            or not shared.SHA.fullmatch(result["source_sha"])
            or not shared.SHA.fullmatch(result["tree_sha"])):
        raise ValueError("Invalid history run identity")
    return result


def numeric(value):
    if type(value) not in (int, float) or not math.isfinite(value):
        raise ValueError("Invalid history metric")
    return value


def point(family, report, origin):
    ident = identity(report)
    env = report["environment"]
    if not isinstance(env, dict) or not isinstance(env.get("protocol"), str):
        raise ValueError("Invalid history environment")
    values = {}
    if family == "startup":
        for variant in shared.VARIANTS:
            evidence = report["variants"][variant]
            if evidence["identity"] != ident or evidence["environment"] != env or not DIGEST.fullmatch(evidence["apk_sha256"]):
                raise ValueError("Invalid historical variant identity")
            for key, stats in shared.summarize(evidence["samples"]).items():
                values[f"{variant}.{key}"] = numeric(stats["median"])
    else:
        if not DIGEST.fullmatch(report["apk_sha256"]):
            raise ValueError("Invalid UI APK identity")
        for key in ("frame_p50_ms", "frame_p95_ms", "deadline_miss_percent", "cpu_share_percent"):
            item = report["summary"][key]
            if item["status"] == "MEASURED" and item["samples"] == env["samples"]:
                value = numeric(item["median"])
                if value < 0 or (key.endswith("percent") and value > 100):
                    raise ValueError("Invalid UI metric range")
                values[key] = value
        resources = report.get("resources")
        if resources:
            for key in ("foreground_retention", "background_retention"):
                values[key + "_kib"] = numeric(resources[key]["delta_kib"])
            share = resources["background_cpu_share_percent"]
            if share is not None:
                if not 0 <= numeric(share) <= 100:
                    raise ValueError("Invalid background CPU range")
                values["background_cpu_share_percent"] = share
    return {"family": family, "identity": ident, "origin": origin, "environment": env,
            "resource_protocol": report.get("resources", {}).get("protocol"),
            "metrics": values, "comparison": report.get("comparison", {}).get("status", "UNKNOWN")}


def archive_report(repo, item):
    if item["size_in_bytes"] > MAX_ARCHIVE:
        raise ValueError("Oversized history artifact")
    with tempfile.TemporaryFile() as temp:
        subprocess.run(["gh", "api", "--method", "GET",
                        f"repos/{repo}/actions/artifacts/{item['id']}/zip"],
                       stdout=temp, check=True, timeout=120)
        if temp.tell() > MAX_ARCHIVE:
            raise ValueError("Oversized downloaded history artifact")
        temp.seek(0)
        data = temp.read()
    if "sha256:" + hashlib.sha256(data).hexdigest() != item.get("digest"):
        raise ValueError("History artifact digest mismatch")
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        entries = [e for e in archive.infolist() if not e.is_dir() and Path(e.filename).name == "report.json"]
        if len(entries) != 1 or entries[0].file_size > MAX_ARCHIVE:
            raise ValueError("Invalid history report inventory")
        return read_report(archive.read(entries[0]))


def integrated_history(repo, base, current_id, family):
    workflow, artifact = FAMILIES[family]
    runs = shared.api(f"repos/{repo}/actions/workflows/{workflow}/runs?status=success&per_page={MAX_RUNS}")["workflow_runs"]
    points, seen = [], set()
    for run in runs:
        sha = run.get("head_sha", "")
        if (run["id"] == current_id or not shared.SHA.fullmatch(sha)
                or (run.get("head_repository") or {}).get("full_name") != repo
                or run.get("conclusion") != "success"):
            continue
        if subprocess.run(["git", "merge-base", "--is-ancestor", sha, base],
                          stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode:
            continue
        tree = shared.command("git", "rev-parse", sha + "^{tree}")
        if tree in seen:
            continue
        items = shared.api(f"repos/{repo}/actions/runs/{run['id']}/artifacts?per_page=100")["artifacts"]
        for item in items:
            if item["name"] != artifact or item["expired"]:
                continue
            report = archive_report(repo, item)
            ident = identity(report)
            if ident["run_id"] != run["id"] or ident["run_attempt"] != run["run_attempt"]:
                raise ValueError("Historical run or attempt mismatch")
            # Synthetic PR merge must equal the already integrated head tree.
            if ident["tree_sha"] != tree:
                continue
            origin = {"kind": "INTEGRATED_SUCCESS", "head_sha": sha, "artifact_id": item["id"],
                      "digest": item["digest"], "created_at": run["created_at"]}
            points.append(point(family, report, origin))
            seen.add(tree)
            break
        if len(points) >= MAX_HISTORY:
            break
    return points


def compatible(current, older, metric):
    env = current["environment"]
    if (current["family"] != older["family"] or env != older["environment"]
            or not all(env.get(k) for k in ("host_cpu", "runner_os", "runner_image", "android_fingerprint"))):
        return False
    if metric.endswith("retention_kib") or metric == "background_cpu_share_percent":
        return bool(current["resource_protocol"]) and current["resource_protocol"] == older["resource_protocol"]
    return True


def delta(metric, value, older):
    base = older["metrics"][metric]
    difference = value - base
    floor, fraction, unit = THRESHOLDS[metric]
    limit = max(floor, abs(base) * fraction)
    return {"baseline": base, "current": value, "delta": difference, "unit": unit,
            "delta_percent": 100 * difference / abs(base) if base else None,
            "baseline_run": older["identity"]["run_id"], "baseline_source": older["identity"]["source_sha"],
            "status": "REGRESSION_CANDIDATE" if difference >= limit else
                      "IMPROVEMENT_CANDIDATE" if -difference >= limit else "WITHIN_ADVISORY_THRESHOLD"}


def trends(current, history):
    result = {}
    for key in THRESHOLDS:
        if key not in current["metrics"]:
            continue
        peers = [p for p in history if key in p["metrics"] and compatible(current, p, key)
                 and current["identity"]["tree_sha"] != p["identity"]["tree_sha"]]
        value = current["metrics"][key]
        if not peers:
            result[key] = {"status": "NO_COMPARABLE_HISTORY", "compatible_points": 0}
            continue
        latest, earliest = delta(key, value, peers[0]), delta(key, value, peers[-1])
        result[key] = {"status": "COMPARED", "compatible_points": len(peers),
                       "latest": latest, "earliest": earliest,
                       "cumulative_signal": len(peers) >= 2 and latest["status"] != "REGRESSION_CANDIDATE"
                           and earliest["status"] == "REGRESSION_CANDIDATE"}
    return result


def render(bundle, out):
    out.mkdir(parents=True, exist_ok=False)
    (out / "history.json").write_text(json.dumps(bundle, indent=2, allow_nan=False) + "\n", encoding="utf-8")
    current = bundle["current"]
    def fmt(v):
        return "—" if v is None else f"{v:.2f}"
    lines = ["## Vitrum QA history", "", f"Current workload: **{current['family']}** · source {current['identity']['source_sha']}",
             "", "Current measurements are not yet a completed workflow result. Other workload evidence is historical, not certification of this revision.",
             "", "| Metric | Current | vs latest | vs earliest | Cumulative warning |", "|---|---:|---|---|---|"]
    for key, row in bundle["trends"].items():
        if row["status"] == "COMPARED":
            last, first = row["latest"], row["earliest"]
            lines.append(f"| {key} | {fmt(current['metrics'][key])} | {last['delta']:+.2f} {last['unit']} ({last['status']}) | {first['delta']:+.2f} {first['unit']} ({first['status']}) | {'YES' if row['cumulative_signal'] else '—'} |")
        else:
            lines.append(f"| {key} | {fmt(current['metrics'][key])} | No comparable history | — | — |")
    lines.extend(["", "### Integrated historical evidence", ""])
    for family, points in bundle["history"].items():
        lines.append(f"- {family}: {len(points)} distinct integrated trees; " +
                     (f"latest run {points[0]['identity']['run_id']}, source {points[0]['identity']['source_sha']}" if points else "no eligible artifact"))
    if bundle["visual"] is not None:
        lines.extend(["", "Visual evidence (current UI workload): " + ", ".join(f"{k}={v}" for k, v in bundle["visual"]["counts"].items()),
                      "Pixel differences remain review candidates, not confirmed defects."])
    lines.extend(["", "Advisory only. Bounded history of surviving artifacts, not every released version. Missing/incomparable data is not PASS. No aggregate quality score."])
    (out / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    page = ["<!doctype html><meta charset=utf-8><title>Vitrum QA history</title>",
            "<style>body{font:16px system-ui;background:#111827;color:#eee;margin:24px}a{color:#93c5fd}table{border-collapse:collapse;width:100%;margin-bottom:24px}td,th{padding:9px;text-align:left;border-bottom:1px solid #475569}small{color:#bbb}.warn{color:#fbbf24}svg{width:100%;max-width:620px;height:auto}</style>",
            "<h1>Vitrum QA history</h1>", f"<p>Current workload: {html.escape(current['family'])} · {current['identity']['source_sha']}</p>",
            "<p>Other workload rows are historical, not proof of this revision. Charts use comparable evidence only. Newest on right; current source appended.</p>",
            '<p><a href="history.json">Machine-readable history</a> · <a href="summary.md">Summary</a></p>']
    for key, row in bundle["trends"].items():
        peers = [p for p in bundle["history"][current["family"]] if key in p["metrics"] and compatible(current, p, key)
                 and p["identity"]["tree_sha"] != current["identity"]["tree_sha"]]
        points = list(reversed(peers)) + [current]
        values = [p["metrics"][key] for p in points]
        low, high = min(values), max(values)
        span = high - low or 1
        coords = [(35 + 550 * i / max(1, len(values) - 1), 115 - 90 * (v-low)/span) for i,v in enumerate(values)]
        path = " ".join(f"{x:.1f},{y:.1f}" for x,y in coords)
        status = "CUMULATIVE REGRESSION CANDIDATE" if row.get("cumulative_signal") else row["status"]
        page.append(f'<section><h2>{html.escape(key)}</h2><p class="warn">{html.escape(status)}</p>')
        # Direct regression/improvement results must be visible even when the cumulative flag is false.
        if row["status"] == "COMPARED":
            for label, comparison in (("Latest", row["latest"]), ("Earliest", row["earliest"])):
                css = ' class="warn"' if comparison["status"] == "REGRESSION_CANDIDATE" else ""
                page.append(f'<p{css}>{label}: {comparison["delta"]:+.2f} {html.escape(comparison["unit"])} — {html.escape(comparison["status"])}</p>')
        page.append(f'<svg viewBox="0 0 620 145" role="img" aria-label="{html.escape(key)} history"><polyline points="{path}" fill="none" stroke="#93c5fd" stroke-width="2"/>')
        for (x,y), value in zip(coords,values):
            page.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="4" fill="#93c5fd"><title>{value:.3f}</title></circle>')
        page.append(f'</svg><table><tr><th>Run</th><th>Source</th><th>Value ({html.escape(THRESHOLDS[key][2])})</th></tr>')
        for p in points:
            ident = p["identity"]
            page.append(f'<tr><td>{ident["run_id"]}</td><td>{ident["source_sha"][:12]}</td><td>{p["metrics"][key]:.3f}</td></tr>')
        page.append("</table></section>")
    page.append("<h2>Integrated workload history</h2>")
    for family, points in bundle["history"].items():
        page.append(f"<h3>{family}</h3><table><tr><th>Run</th><th>Source</th><th>Metrics (raw units)</th></tr>")
        for p in points:
            ident = p["identity"]
            metrics = html.escape(", ".join(f"{k}={v:.3f}" for k,v in p["metrics"].items()))
            page.append(f'<tr><td>{ident["run_id"]}</td><td>{ident["source_sha"][:12]}</td><td>{metrics}</td></tr>')
        page.append("</table>")
    page.append("<p>Advisory signals only; no physical device, battery or confirmed defect claim.</p>")
    (out / "index.html").write_text("\n".join(page), encoding="utf-8")


def self_test():
    from copy import deepcopy
    env = {"protocol": "fixture", "host_cpu": "fixture", "runner_os": "fixture",
           "runner_image": "fixture", "android_fingerprint": "fixture"}
    def fixture(run, value, family="startup"):
        return {"family": family, "identity": {"run_id": run, "source_sha": f"{run:040x}",
                "tree_sha": f"{run:040x}", "run_attempt": 1},
                "environment": env, "resource_protocol": None, "metrics": {"debug.startup_ms": value}}
    current, latest, earliest = fixture(3, 680), fixture(2, 600), fixture(1, 500)
    row = trends(current, [latest, earliest])["debug.startup_ms"]
    assert row["latest"]["status"] == "WITHIN_ADVISORY_THRESHOLD"
    assert row["earliest"]["status"] == "REGRESSION_CANDIDATE" and row["cumulative_signal"]
    assert not trends(current, [earliest])["debug.startup_ms"]["cumulative_signal"]
    assert trends(current, [current])["debug.startup_ms"]["status"] == "NO_COMPARABLE_HISTORY"
    assert trends(current, [fixture(1, 500, "ui")])["debug.startup_ms"]["compatible_points"] == 0
    different = deepcopy(earliest)
    different["environment"]["host_cpu"] = "other"
    assert trends(current, [different])["debug.startup_ms"]["compatible_points"] == 0
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp) / "history"
        render({"current": current, "history": {"startup": [latest, earliest], "ui": []},
                "trends": trends(current, [latest, earliest]), "visual": None}, folder)
        assert "CUMULATIVE REGRESSION CANDIDATE" in (folder / "index.html").read_text()
        assert json.loads((folder / "history.json").read_text())["current"] == current
        direct = fixture(4, 800)
        direct_trends = trends(direct, [earliest])
        assert not direct_trends["debug.startup_ms"]["cumulative_signal"]
        render({"current": direct, "history": {"startup": [earliest], "ui": []},
                "trends": direct_trends, "visual": None}, Path(tmp) / "direct")
        page = (Path(tmp) / "direct" / "index.html").read_text()
        assert "Latest: +300.00 ms — REGRESSION_CANDIDATE" in page
        assert "Earliest: +300.00 ms — REGRESSION_CANDIDATE" in page
        assert "CUMULATIVE REGRESSION CANDIDATE" not in page
    print("PASS: QA history and cumulative comparison self-test")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--family", choices=FAMILIES)
    parser.add_argument("--current", type=Path)
    parser.add_argument("--visual", type=Path)
    parser.add_argument("--repo")
    parser.add_argument("--base-sha")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    if args.self_test:
        self_test()
        return
    if not all((args.family, args.current, args.repo, args.base_sha, args.out)):
        parser.error("Provide workload, report, repository, integrated base and output")
    if not shared.SHA.fullmatch(args.base_sha):
        raise ValueError("Invalid history base SHA")
    shared.command("git", "cat-file", "-e", args.base_sha + "^{commit}")
    report = read_report(args.current.read_bytes())
    ident = shared.run_identity()
    if identity(report) != ident:
        raise ValueError("Current history report identity mismatch")
    current = point(args.family, report, {"kind": "CURRENT_WORKLOAD", "report_sha256": hashlib.sha256(args.current.read_bytes()).hexdigest()})
    history = {family: integrated_history(args.repo, args.base_sha, ident["run_id"], family) for family in FAMILIES}
    visual = None
    if args.visual:
        if args.family != "ui":
            raise ValueError("Visual report only belongs to current UI workload")
        proof = read_report(args.visual.read_bytes())
        run = proof["current_run"]
        if any(run[k] != ident[k] for k in ("run_id", "run_attempt", "source_sha")):
            raise ValueError("Visual and UI performance identity mismatch")
        counts = proof["counts"]
        if any(type(v) is not int or v < 0 for v in counts.values()) or sum(counts.values()) != len(proof["screens"]):
            raise ValueError("Invalid visual evidence counts")
        visual = {"comparison": proof["comparison"], "counts": counts, "current_run": run,
                  "note": "Pixel-change candidates only, not confirmed defects"}
    bundle = {"current": current, "history": history, "trends": trends(current, history[args.family]),
              "visual": visual, "history_limit_per_workload": MAX_HISTORY, "scan_limit_per_workload": MAX_RUNS}
    render(bundle, args.out)


if __name__ == "__main__":
    main()
