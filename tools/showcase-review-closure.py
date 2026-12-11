#!/usr/bin/env python3
"""Bind a human/agent review of a confirmed fix to two exact showcase reports.

This validates evidence identity and explicit review decisions, not the visual claim.
Input reports must come from independently verified Actions artifacts.
"""
import argparse
import hashlib
import json
import re
from pathlib import Path

SHA = re.compile(r"[0-9a-f]{40}\Z")
DIGEST = re.compile(r"[0-9a-f]{64}\Z")
NAME = re.compile(r"[a-zA-Z0-9][a-zA-Z0-9_-]*-android13-demo\.png\Z")
LIMIT = 16 * 1024 * 1024


def load(path):
    if path.stat().st_size > LIMIT:
        raise ValueError("Oversized review input")
    raw = path.read_bytes()
    return json.loads(raw), hashlib.sha256(raw).hexdigest()


def identity(report):
    run = report["current_run"]
    if (not isinstance(run["run_id"], int) or run["run_id"] <= 0
            or not isinstance(run["run_attempt"], int) or run["run_attempt"] <= 0
            or not SHA.fullmatch(run["source_sha"])):
        raise ValueError("Missing or invalid exact run identity")
    return run


def inventory(report):
    result = {}
    for row in report["screens"]:
        name = row["name"]
        if not NAME.fullmatch(name) or name in result:
            raise ValueError("Invalid or duplicate scenario")
        result[name] = row
    if not result:
        raise ValueError("Empty screenshot inventory")
    return result


def nonempty(value):
    return isinstance(value, str) and bool(value.strip())


def close(original, corrected, decisions, original_hash, corrected_hash):
    before_run, after_run = identity(original), identity(corrected)
    if before_run["source_sha"] == after_run["source_sha"] or before_run["run_id"] == after_run["run_id"]:
        raise ValueError("A fix needs a distinct source revision and workflow run")
    if decisions["original_run"] != before_run or decisions["corrected_run"] != after_run:
        raise ValueError("Review decision run identity mismatch")
    if decisions["original_report_sha256"] != original_hash or decisions["corrected_report_sha256"] != corrected_hash:
        raise ValueError("Review decision report digest mismatch")
    if not nonempty(decisions.get("reviewer")):
        raise ValueError("Explicit reviewer required")
    old, new = inventory(original), inventory(corrected)
    entries, seen = [], set()
    for decision in decisions["fixes"]:
        name = decision["screen"]
        if name in seen or name not in old or name not in new:
            raise ValueError("Duplicate or missing correction scenario")
        seen.add(name)
        first, last = old[name], new[name]
        if first["status"] == "unchanged" or last["status"] == "missing":
            raise ValueError("Original must be a review candidate; corrected capture must exist")
        if decision.get("original_status") != "CONFIRMED_DEFECT" or decision.get("corrected_status") != "VERIFIED_FIXED":
            raise ValueError("Explicit defect confirmation and fix verification required")
        if not all(nonempty(decision.get(k)) for k in ("defect", "cause", "fix", "verification")):
            raise ValueError("Defect, cause, fix and verification evidence are required")
        first_hash, last_hash = first.get("after_rgb_sha256"), last.get("after_rgb_sha256")
        if not all(isinstance(h, str) and DIGEST.fullmatch(h) for h in (first_hash, last_hash)):
            raise ValueError("Both original and corrected rendered frames are required")
        if decision.get("original_rgb_sha256") != first_hash or decision.get("corrected_rgb_sha256") != last_hash:
            raise ValueError("Reviewed frame identity mismatch")
        if first_hash == last_hash and first.get("after_size") == last.get("after_size"):
            raise ValueError("No changed rendered evidence for a claimed visual fix")
        profile = decision.get("expected_corrected_profile")
        if not isinstance(profile, dict) or set(profile) != {"font", "density_dpi", "width_dp", "height_dp", "scrolls"}:
            raise ValueError("Complete expected corrected capture profile required")
        if last.get("after_profile") != profile:
            raise ValueError("Corrected capture profile mismatch")
        entries.append(decision)
    if not entries:
        raise ValueError("No verified corrections")
    return {
        "status": "REVIEW_RECEIPT_VALIDATED",
        "note": "Validates explicit reviewer decisions and evidence identity, not automatic visual correctness or CI authenticity.",
        "original_run": before_run, "corrected_run": after_run,
        "original_report_sha256": original_hash, "corrected_report_sha256": corrected_hash,
        "reviewer": decisions["reviewer"], "fixes": entries
    }


def self_test():
    from copy import deepcopy
    name = "fixture-android13-demo.png"
    profile = {"font": 2.0, "density_dpi": 440, "width_dp": 393, "height_dp": 781, "scrolls": 0}
    original = {"current_run": {"run_id": 1, "run_attempt": 1, "source_sha": "a" * 40},
                "screens": [{"name": name, "status": "changed", "after_rgb_sha256": "1" * 64,
                             "after_size": [1080, 2280], "after_profile": profile}]}
    corrected = {"current_run": {"run_id": 2, "run_attempt": 1, "source_sha": "b" * 40},
                 "screens": [{"name": name, "status": "unchanged", "after_rgb_sha256": "2" * 64,
                              "after_size": [1080, 2280], "after_profile": profile}]}
    h1, h2 = "c" * 64, "d" * 64
    decisions = {"original_run": original["current_run"], "corrected_run": corrected["current_run"],
                 "original_report_sha256": h1, "corrected_report_sha256": h2, "reviewer": "fixture",
                 "fixes": [{"screen": name, "original_status": "CONFIRMED_DEFECT", "corrected_status": "VERIFIED_FIXED",
                            "defect": "clipped text", "cause": "fixed height", "fix": "adaptive height",
                            "verification": "full frame and label inspected", "original_rgb_sha256": "1" * 64,
                            "corrected_rgb_sha256": "2" * 64, "expected_corrected_profile": profile}]}
    assert close(original, corrected, decisions, h1, h2)["status"] == "REVIEW_RECEIPT_VALIDATED"

    def rejects(o, n, d, x=h1, y=h2):
        try:
            close(o, n, d, x, y)
        except ValueError:
            return
        raise AssertionError("Invalid review closure accepted")

    rejects(original, original, decisions)
    rejects(original, corrected, decisions, "f" * 64, h2)
    for field, value in (("corrected_status", "NEEDS_REVIEW"), ("verification", ""),
                         ("corrected_rgb_sha256", "9" * 64),
                         ("expected_corrected_profile", dict(profile, font=1.0))):
        bad = deepcopy(decisions)
        bad["fixes"][0][field] = value
        rejects(original, corrected, bad)
    bad = deepcopy(corrected)
    bad["screens"][0]["status"] = "missing"
    rejects(original, bad, decisions)
    bad = deepcopy(decisions)
    bad["fixes"].append(bad["fixes"][0])
    rejects(original, corrected, bad)
    print("PASS: review closure self-test")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--original", type=Path)
    parser.add_argument("--corrected", type=Path)
    parser.add_argument("--decisions", type=Path)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    if args.self_test:
        self_test()
        return
    if not all((args.original, args.corrected, args.decisions, args.out)):
        parser.error("Provide original and corrected report.json, decisions JSON and output path")
    original, old_hash = load(args.original)
    corrected, new_hash = load(args.corrected)
    decisions, _ = load(args.decisions)
    result = close(original, corrected, decisions, old_hash, new_hash)
    with args.out.open("x", encoding="utf-8") as stream:
        json.dump(result, stream, indent=2)
        stream.write("\n")
    print(result["status"], len(result["fixes"]))


if __name__ == "__main__":
    main()
