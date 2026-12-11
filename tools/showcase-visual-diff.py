#!/usr/bin/env python3
"""Compare lossless synthetic showcase pixels. Differences are review candidates, not verdicts."""
import argparse
import hashlib
import html
import json
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

from PIL import Image, ImageChops

SUFFIX = "-android13-demo.png"
NAME = re.compile(r"[a-zA-Z0-9][a-zA-Z0-9_-]*-android13-demo\.png\Z")
SHA = re.compile(r"[a-f0-9]{40}\Z")
ARTIFACT = "vitrum-android13-real-emulator-showcase"
MAX_ARCHIVE = 100 * 1024 * 1024
MAX_ENTRY = 16 * 1024 * 1024
MAX_TOTAL = 512 * 1024 * 1024
MAX_PIXELS = 16_000_000


def api(endpoint):
    return json.loads(subprocess.check_output(["gh", "api", "--method", "GET", endpoint]))


def select_baseline(repo, base, run_id):
    if not SHA.fullmatch(base):
        raise ValueError("Invalid base SHA")
    subprocess.run(["git", "cat-file", "-e", base + "^{commit}"], check=True)
    runs = api(f"repos/{repo}/actions/workflows/showcase-emulator.yml/runs?status=success&per_page=50")["workflow_runs"]
    for run in runs:
        sha = run.get("head_sha", "")
        if (run["id"] == run_id or not SHA.fullmatch(sha)
                or run.get("head_repository", {}).get("full_name") != repo
                or run.get("conclusion") != "success"):
            continue
        ancestor = subprocess.run(["git", "merge-base", "--is-ancestor", sha, base],
                                  stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        if ancestor.returncode != 0:
            continue
        artifacts = api(f"repos/{repo}/actions/runs/{run['id']}/artifacts?per_page=100")["artifacts"]
        for item in artifacts:
            if item["name"] == ARTIFACT and not item["expired"]:
                return {"run_id": run["id"], "head_sha": sha, "artifact_id": item["id"],
                        "digest": item.get("digest"), "size": item["size_in_bytes"]}
    return None


def download(repo, baseline, target):
    if baseline["size"] > MAX_ARCHIVE:
        raise ValueError("Baseline archive exceeds size limit")
    with target.open("wb") as stream:
        subprocess.run(["gh", "api", "--method", "GET",
                        f"repos/{repo}/actions/artifacts/{baseline['artifact_id']}/zip"],
                       stdout=stream, check=True)
    if target.stat().st_size > MAX_ARCHIVE:
        raise ValueError("Downloaded archive exceeds size limit")
    with target.open("rb") as stream:
        digest = "sha256:" + hashlib.file_digest(stream, "sha256").hexdigest()
    if baseline["digest"] != digest:
        raise ValueError("Baseline archive digest missing or mismatched")


def unpack_images(archive, target):
    """Extract only uniquely named PNGs into a fresh flat directory; never execute archive content."""
    target.mkdir()
    total = 0
    with zipfile.ZipFile(archive) as source:
        for entry in source.infolist():
            name = Path(entry.filename).name
            if entry.is_dir() or not NAME.fullmatch(name):
                continue
            path = target / name
            total += entry.file_size
            if path.exists() or entry.file_size > MAX_ENTRY or total > MAX_TOTAL:
                raise ValueError("Duplicate or oversized baseline image")
            path.write_bytes(source.read(entry))
    if not any(target.iterdir()):
        raise ValueError("Baseline artifact contains no screenshots")


def images(folder):
    result = {}
    for path in folder.glob("*" + SUFFIX):
        if not NAME.fullmatch(path.name) or not path.is_file() or path.stat().st_size > MAX_ENTRY:
            raise ValueError(f"Invalid screenshot: {path.name}")
        result[path.name] = path
    if not result:
        raise ValueError("No current screenshots")
    return result


def read_image(path):
    with Image.open(path) as image:
        if image.format != "PNG" or image.width * image.height > MAX_PIXELS:
            raise ValueError(f"Invalid PNG dimensions or format: {path.name}")
        return image.convert("RGB")


def compare(current, previous, out, baseline):
    out.mkdir(parents=True, exist_ok=False)
    before, after = images(previous) if previous else {}, images(current)
    rows = []
    for name in sorted(before.keys() | after.keys()):
        old = read_image(before[name]) if name in before else None
        new = read_image(after[name]) if name in after else None
        row = {"name": name, "status": "unchanged", "changed_pixels": None,
               "changed_percent": None, "strong_percent": None, "bbox": None,
               "before_size": list(old.size) if old else None, "after_size": list(new.size) if new else None}
        mask = None
        if old is None:
            row["status"] = "new"
        elif new is None:
            row["status"] = "missing"
        elif old.size != new.size:
            row["status"] = "resized"
        else:
            channels = ImageChops.difference(old, new).split()
            magnitude = ImageChops.lighter(ImageChops.lighter(channels[0], channels[1]), channels[2])
            hist = magnitude.histogram()
            pixels = new.width * new.height
            changed = pixels - hist[0]
            row.update(changed_pixels=changed, changed_percent=100 * changed / pixels,
                       strong_percent=100 * sum(hist[16:]) / pixels)
            if changed:
                row["status"] = "changed"
                row["bbox"] = list(magnitude.getbbox())
                mask = magnitude.point([0] + [255] * 255)
        if row["status"] != "unchanged":
            folder = out / name.removesuffix(".png")
            folder.mkdir()
            if old:
                old.save(folder / "before.png")
            if new:
                new.save(folder / "after.png")
            if mask:
                red = Image.new("RGB", new.size, (255, 40, 40))
                overlay = Image.composite(Image.blend(new, red, 0.65), new, mask)
                overlay.save(folder / "diff.png")
        rows.append(row)
    report = {"baseline": baseline, "comparison": "COMPARED" if previous else "NO_BASELINE",
              "counts": {s: sum(r["status"] == s for r in rows)
                         for s in ("unchanged", "changed", "new", "missing", "resized")},
              "screens": rows}
    render_report(report, out)
    return report


def render_report(report, out):
    counts = report["counts"]
    baseline = report["baseline"]
    origin = (f"run {baseline['run_id']}, commit {baseline['head_sha']}, artifact {baseline['artifact_id']}"
              if baseline else "No integrated baseline available")
    overview = ", ".join(f"{key}: {value}" for key, value in counts.items())
    note = "All pixels included, including system bars, clocks and dynamic fixture data. Differences require visual review; neither changed nor unchanged proves UI correctness."
    priority = sorted((r for r in report["screens"] if r["status"] != "unchanged"),
                      key=lambda r: (r["status"] != "changed", r["strong_percent"] or 0), reverse=True)
    lines = ["## Vitrum visual comparison", "", f"**{report['comparison']}** — {origin}", "",
             overview, "", note, "", "Full before/after/diff report: Actions artifact vitrum-visual-review.", "",
             "| Screen | Status | Changed pixels (%) | Strong changes (%) |", "|---|---|---:|---:|"]
    def fmt(value):
        return "—" if value is None else f"{value:.4f}"
    for row in priority[:20]:
        lines.append(f"| {row['name']} | {row['status']} | {fmt(row['changed_percent'])} | {fmt(row['strong_percent'])} |")
    (out / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    page = ["<!doctype html><meta charset=utf-8><title>Vitrum visual review</title>",
            "<style>body{font:16px system-ui;margin:24px;background:#171717;color:#eee}a{color:#abd5ff}section{border-top:1px solid #555;padding:16px 0}.images{display:flex;flex-wrap:wrap;gap:12px}figure{margin:0;flex:1;min-width:200px;max-width:480px}img{width:100%;height:auto}figcaption{padding:8px}small{color:#bbb}</style>",
            "<h1>Vitrum visual review</h1>", f"<p>{html.escape(report['comparison'] + ' — ' + origin)}</p>",
            f"<p>{html.escape(overview)}</p><p>{html.escape(note)}</p>",
            "<p>Open any image for native resolution. Red overlay = every changed pixel; strong change means at least one RGB channel differs by 16 or more. No ignored pixel regions.</p>"]
    for row in priority:
        name = row["name"]
        folder = name.removesuffix(".png")
        page.append(f"<section><h2>{html.escape(name)} — {row['status']}</h2>"
                    f"<p>Changed: {fmt(row['changed_percent'])}% · Strong: {fmt(row['strong_percent'])}%"
                    f" · Bounding box: {html.escape(str(row['bbox']))}"
                    f" · Dimensions: {row['before_size']} → {row['after_size']}</p><div class=images>")
        for label in ("before", "after", "diff"):
            rel = f"{folder}/{label}.png"
            if (out / rel).is_file():
                page.append(f'<figure><a href="{rel}"><img loading="lazy" src="{rel}" alt="{label} {name}"></a><figcaption>{label}</figcaption></figure>')
        page.append("</div></section>")
    page.append("<details><summary>Unchanged screens</summary><ul>")
    page.extend(f"<li>{html.escape(r['name'])}</li>" for r in report["screens"] if r["status"] == "unchanged")
    page.append("</ul></details>")
    (out / "index.html").write_text("\n".join(page), encoding="utf-8")
    (out / "report.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")


def self_test():
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        a, b = root / "a", root / "b"
        a.mkdir()
        b.mkdir()
        def save(folder, name, size=(10, 10), pixel=None):
            im = Image.new("RGB", size, (0, 0, 0))
            if pixel:
                im.putpixel((3, 4), pixel)
            im.save(folder / (name + SUFFIX))
        for folder in (a, b):
            save(folder, "equal")
        save(a, "changed")
        save(b, "changed", pixel=(1, 0, 255))
        save(a, "tiny")
        save(b, "tiny", pixel=(1, 0, 0))
        save(a, "missing")
        save(b, "new")
        save(a, "resized")
        save(b, "resized", (8, 8))
        baseline = {"run_id": 1, "head_sha": "a" * 40, "artifact_id": 2}
        report = compare(b, a, root / "out", baseline)
        assert report["counts"] == {"unchanged": 1, "changed": 2, "new": 1, "missing": 1, "resized": 1}
        row = next(r for r in report["screens"] if r["name"] == "changed" + SUFFIX)
        assert row["changed_pixels"] == 1 and row["bbox"] == [3, 4, 4, 5] and row["strong_percent"] == 1.0
        tiny = next(r for r in report["screens"] if r["name"] == "tiny" + SUFFIX)
        assert tiny["changed_percent"] == 1.0 and tiny["strong_percent"] == 0
        assert (root / "out" / ("changed" + SUFFIX.removesuffix(".png")) / "diff.png").exists()
        assert compare(b, None, root / "no-base", None)["comparison"] == "NO_BASELINE"
        archive = root / "baseline.zip"
        with zipfile.ZipFile(archive, "w") as z:
            z.write(a / ("equal" + SUFFIX), "captures/equal" + SUFFIX)
            z.writestr("../outside.txt", "ignore")
        unpack_images(archive, root / "unpacked")
        assert list((root / "unpacked").iterdir()) == [root / "unpacked" / ("equal" + SUFFIX)]
        assert not (root / "outside.txt").exists()
        with zipfile.ZipFile(archive, "a") as z:
            z.write(a / ("equal" + SUFFIX), "other/equal" + SUFFIX)
        try:
            unpack_images(archive, root / "duplicate")
        except ValueError:
            pass
        else:
            raise AssertionError("Duplicate names must be rejected")
    print("PASS: visual comparison self-test")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--repo")
    parser.add_argument("--base-sha")
    parser.add_argument("--run-id", type=int)
    parser.add_argument("--current", type=Path)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    if args.self_test:
        self_test()
        return
    if not all((args.repo, args.base_sha, args.run_id, args.current, args.out)):
        parser.error("comparison requires repo, base-sha, run-id, current and out")
    with tempfile.TemporaryDirectory() as tmp:
        baseline = select_baseline(args.repo, args.base_sha, args.run_id)
        previous = None
        if baseline:
            archive = Path(tmp) / "baseline.zip"
            download(args.repo, baseline, archive)
            previous = Path(tmp) / "images"
            unpack_images(archive, previous)
        report = compare(args.current, previous, args.out, baseline)
        print(report["comparison"], report["counts"])


if __name__ == "__main__":
    main()
