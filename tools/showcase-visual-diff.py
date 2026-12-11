#!/usr/bin/env python3
"""Compare lossless synthetic showcase pixels. Differences are review candidates, not verdicts."""
import argparse
import csv
import hashlib
import html
import json
import os
import re
import subprocess
import tempfile
import textwrap
import zipfile
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFont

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
            if entry.is_dir() or not (NAME.fullmatch(name) or name == "capture-context.tsv"):
                continue
            path = target / name
            total += entry.file_size
            if path.exists() or entry.file_size > MAX_ENTRY or total > MAX_TOTAL:
                raise ValueError("Duplicate or oversized baseline image")
            path.write_bytes(source.read(entry))
    if not any(target.glob('*' + SUFFIX)):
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


def profiles(folder):
    path = folder / "capture-context.tsv"
    if not path.is_file():
        return {}
    if path.stat().st_size > 1024 * 1024:
        raise ValueError("Oversized capture profile metadata")
    result = {}
    with path.open(encoding="utf-8", newline="") as stream:
        reader = csv.DictReader(stream, delimiter="\t")
        if reader.fieldnames != ["name", "font", "density_dpi", "width_dp", "height_dp", "scrolls"]:
            raise ValueError("Unexpected capture profile metadata")
        for row in reader:
            name = row["name"] + SUFFIX
            if not NAME.fullmatch(name):
                raise ValueError("Invalid capture profile name")
            profile = {k: int(row[k]) for k in ("density_dpi", "width_dp", "height_dp", "scrolls")}
            profile["font"] = float(row["font"])
            if not (0 < profile["font"] <= 10 and all(profile[k] > 0 for k in ("density_dpi", "width_dp", "height_dp")) and profile["scrolls"] >= 0):
                raise ValueError("Invalid capture profile values")
            result[name] = profile
    return result


def profile_status(old, new):
    if old is None or new is None:
        return "unknown"
    if any(old[k] != new[k] for k in ("font", "density_dpi", "width_dp", "height_dp")):
        return "profile_changed"
    if old["scrolls"] != new["scrolls"]:
        return "scroll_count_changed"
    return "same_profile"


def classify(row):
    # Observed 100px top band of the portrait emulator, not a proven system-bar mask.
    if row["status"] != "changed":
        return row["status"]
    if row["profile_status"] in ("profile_changed", "scroll_count_changed"):
        return "context_changed"
    if row["after_size"] == [1080, 2280] and row["bbox"][3] <= 100:
        return "top_band_candidate"
    return "content_review"


def compare(current, previous, out, baseline, current_run=None):
    out.mkdir(parents=True, exist_ok=False)
    before, after = images(previous) if previous else {}, images(current)
    old_profiles = profiles(previous) if previous else {}
    new_profiles = profiles(current)
    if (current / 'capture-context.tsv').exists() and set(new_profiles) != set(after):
        raise ValueError('Current capture/profile inventory mismatch')
    rows = []
    for name in sorted(before.keys() | after.keys()):
        old = read_image(before[name]) if name in before else None
        new = read_image(after[name]) if name in after else None
        row = {"name": name, "status": "unchanged", "changed_pixels": None,
               "changed_percent": None, "strong_percent": None, "bbox": None,
               "before_size": list(old.size) if old else None, "after_size": list(new.size) if new else None}
        # Hash the original decoded RGB pixels, independently of PNG encoder metadata.
        row["before_rgb_sha256"] = hashlib.sha256(old.tobytes()).hexdigest() if old else None
        row["after_rgb_sha256"] = hashlib.sha256(new.tobytes()).hexdigest() if new else None
        row["before_profile"] = old_profiles.get(name)
        row["after_profile"] = new_profiles.get(name)
        row["profile_status"] = profile_status(row["before_profile"], row["after_profile"])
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
        row["triage"] = classify(row)
        rows.append(row)
    report = {"baseline": baseline, "current_run": current_run, "comparison": "COMPARED" if previous else "NO_BASELINE",
              "counts": {s: sum(r["status"] == s for r in rows)
                         for s in ("unchanged", "changed", "new", "missing", "resized")},
              "triage_counts": {s: sum(r["triage"] == s for r in rows) for s in
                                ("unchanged", "new", "missing", "resized", "context_changed",
                                 "content_review", "top_band_candidate")},
              "profile_counts": {s: sum(r["profile_status"] == s for r in rows) for s in
                                 ("unknown", "profile_changed", "scroll_count_changed", "same_profile")},
              "screens": rows}
    render_report(report, out)
    return report


REVIEW_GROUPS = ("missing", "new", "resized", "context_changed", "content_review", "top_band_candidate")
GROUP_ACTION = {
    "missing": "Check scenario removal or failed capture.",
    "new": "Check new scenario and expected layout.",
    "resized": "Check orientation, density and screenshot dimensions.",
    "context_changed": "Verify capture profile and scroll position before assessing layout.",
    "content_review": "Inspect content, text, spacing, clipping and layout.",
    "top_band_candidate": "Inspect the top band; system-only changes are not assumed."
}


def render_review_sheets(report, out):
    """Bounded-size visual index for ALL review candidates. Original pixels remain available."""
    folder = out / "review-sheets"
    folder.mkdir()
    queue = []
    sections = []
    font = ImageFont.load_default(size=17)
    small = ImageFont.load_default(size=14)
    per_page, cols = 6, 2
    cell_w, cell_h, header = 760, 500, 60

    for group_index, group in enumerate(REVIEW_GROUPS, 1):
        rows = sorted((r for r in report["screens"] if r["triage"] == group),
                      key=lambda r: (-(r["strong_percent"] or 0), r["name"]))
        if not rows:
            continue
        sections.append(f"<h2>{html.escape(group)} ({len(rows)})</h2><p>{GROUP_ACTION[group]}</p>")
        for page_index, start in enumerate(range(0, len(rows), per_page), 1):
            batch = rows[start:start + per_page]
            filename = f"{group_index:02d}-{group}-{page_index:02d}.jpg"
            height = header + ((len(batch) + cols - 1) // cols) * cell_h
            sheet = Image.new("RGB", (cols * cell_w, height), "#111827")
            draw = ImageDraw.Draw(sheet)
            draw.text((18, 12), f"Vitrum | {group} | sheet {page_index} | {start + 1}-{start + len(batch)} / {len(rows)}",
                      font=font, fill="#ffffff")
            links = []
            for slot, row in enumerate(batch):
                name = row["name"]
                if not NAME.fullmatch(name):
                    raise ValueError("Invalid review screenshot name")
                stem = name.removesuffix(".png")
                review_id = f"VQA-{len(queue) + 1:03d}"
                x = (slot % cols) * cell_w
                y = header + (slot // cols) * cell_h
                draw.rectangle((x + 5, y + 3, x + cell_w - 5, y + cell_h - 5), fill="#1f2937")
                title = f"{review_id} | {name.removesuffix(SUFFIX)}"
                for line_no, line in enumerate(textwrap.wrap(title, width=74)[:2]):
                    draw.text((x + 16, y + 10 + line_no * 20), line, font=font, fill="#ffffff")
                metric = row["changed_percent"]
                percent = "n/a" if metric is None else f"{metric:.3f}% changed"
                draw.text((x + 16, y + 52), f"{row['profile_status']} | {percent}", font=small, fill="#d1d5db")
                available = []
                for i, label in enumerate(("before", "after", "diff")):
                    left = x + 12 + i * 248
                    top = y + 82
                    draw.text((left, top), label.upper(), font=small, fill="#d1d5db")
                    image_path = out / stem / f"{label}.png"
                    if image_path.is_file():
                        with read_image(image_path) as thumb:
                            thumb.thumbnail((232, 382), Image.Resampling.LANCZOS)
                            sheet.paste(thumb, (left + (232 - thumb.width) // 2, top + 22 + (382 - thumb.height) // 2))
                        available.append(f"{stem}/{label}.png")
                    else:
                        draw.rectangle((left, top + 22, left + 231, top + 403), outline="#4b5563")
                        draw.text((left + 12, top + 40), "Not available", font=small, fill="#9ca3af")
                queue.append({"id": review_id, "screen": name, "triage": group,
                              "review_status": "NEEDS_REVIEW", "suggested_check": GROUP_ACTION[group],
                              "profile_status": row["profile_status"], "changed_percent": metric,
                              "before_rgb_sha256": row["before_rgb_sha256"], "after_rgb_sha256": row["after_rgb_sha256"],
                              "strong_percent": row["strong_percent"], "bbox": row["bbox"],
                              "sheet": f"review-sheets/{filename}", "evidence": available})
                links.append(f'<li><a href="../index.html#screen-{stem}">{review_id} — {html.escape(name)}</a></li>')
            sheet.save(folder / filename, quality=86, optimize=True)
            sheet.close()
            sections.append(f'<p><a href="{filename}"><img loading="lazy" src="{filename}" alt="{group} sheet {page_index}"></a></p><ul>{"".join(links)}</ul>')
    expected = sum(r["status"] != "unchanged" for r in report["screens"])
    if len(queue) != expected or len({r["screen"] for r in queue}) != expected:
        raise ValueError("Review sheet inventory mismatch")
    (out / "review-queue.json").write_text(json.dumps({
        "comparison": report["comparison"], "baseline": report["baseline"], "current_run": report["current_run"],
        "note": "Review candidates only, not confirmed defects. No automatic visual acceptance.",
        "counts": {g: sum(r["triage"] == g for r in queue) for g in REVIEW_GROUPS},
        "items": queue}, indent=2) + "\n", encoding="utf-8")
    page = ["<!doctype html><meta charset=utf-8><title>Vitrum review sheets</title>",
            "<style>body{font:16px system-ui;background:#111827;color:#eee;margin:24px}a{color:#abd5ff}img{max-width:100%;height:auto}</style>",
            "<h1>Vitrum review sheets</h1>",
            '<p><a href="../index.html">Full-resolution report</a> | <a href="../review-queue.json">Review queue JSON</a></p>',
            f"<p>{len(queue)} review candidates. Thumbnail sheets are navigation aids, not visual verdicts. Open each full-resolution pair to assess a potential defect.</p>"]
    page.extend(sections if sections else ["<p>No pixel-change candidates. This does not certify visual correctness.</p>"])
    (folder / "index.html").write_text("\n".join(page), encoding="utf-8")
    return len(queue), len(list(folder.glob("*.jpg")))


def render_report(report, out):
    queue_count, sheet_count = render_review_sheets(report, out)
    counts = report["counts"]
    baseline = report["baseline"]
    origin = (f"run {baseline['run_id']}, commit {baseline['head_sha']}, artifact {baseline['artifact_id']}"
              if baseline else "No integrated baseline available")
    overview = ", ".join(f"{key}: {value}" for key, value in counts.items())
    note = "All pixels included, including system bars, clocks and dynamic fixture data. Differences require visual review; neither changed nor unchanged proves UI correctness."
    ranks = {"missing": 5, "new": 5, "resized": 5, "context_changed": 4,
             "content_review": 3, "top_band_candidate": 1}
    priority = sorted((r for r in report["screens"] if r["status"] != "unchanged"),
                      key=lambda r: (ranks[r["triage"]], r["strong_percent"] or 0), reverse=True)
    context = "Triage: " + ", ".join(f"{k}: {v}" for k, v in report["triage_counts"].items())
    context += "; profiles: " + ", ".join(f"{k}: {v}" for k, v in report["profile_counts"].items())
    context += ". Top-band candidates are not excluded or certified as system-only."
    lines = ["## Vitrum visual comparison", "", f"**{report['comparison']}** — {origin}", "",
             overview, "", context, "", note, "", f"Review queue: {queue_count} candidates in {sheet_count} contact sheets. Open review-sheets/index.html or review-queue.json in the artifact.", "", "Full before/after/diff report: Actions artifact vitrum-visual-review.", "",
             "| Screen | Triage | Profile | Changed pixels (%) | Strong changes (%) |", "|---|---|---|---:|---:|"]
    def fmt(value):
        return "—" if value is None else f"{value:.4f}"
    for row in priority[:20]:
        lines.append(f"| {row['name']} | {row['triage']} | {row['profile_status']} | {fmt(row['changed_percent'])} | {fmt(row['strong_percent'])} |")
    (out / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    page = ["<!doctype html><meta charset=utf-8><title>Vitrum visual review</title>",
            "<style>body{font:16px system-ui;margin:24px;background:#171717;color:#eee}a{color:#abd5ff}section{border-top:1px solid #555;padding:16px 0}.images{display:flex;flex-wrap:wrap;gap:12px}figure{margin:0;flex:1;min-width:200px;max-width:480px}img{width:100%;height:auto}figcaption{padding:8px}small{color:#bbb}</style>",
            "<h1>Vitrum visual review</h1>", '<p><a href="review-sheets/index.html">Contact sheets</a> | <a href="review-queue.json">Review queue JSON</a></p>', f"<p>{html.escape(report['comparison'] + ' — ' + origin)}</p>",
            f"<p>{html.escape(overview)}</p><p>{html.escape(context)}</p><p>{html.escape(note)}</p>",
            "<p>Open any image for native resolution. Red overlay = every changed pixel; strong change means at least one RGB channel differs by 16 or more. No ignored pixel regions.</p>"]
    for row in priority:
        name = row["name"]
        folder = name.removesuffix(".png")
        page.append(f'<section id="screen-{folder}"><h2>{html.escape(name)} — {row["triage"]}</h2>'
                    f"<p>Profile: {row['profile_status']} · {html.escape(str(row['before_profile']))} → {html.escape(str(row['after_profile']))}</p>"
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
        queue = json.loads((root / "out" / "review-queue.json").read_text())
        assert len(queue["items"]) == 5
        assert all(r["review_status"] == "NEEDS_REVIEW" for r in queue["items"])
        assert [r["triage"] for r in queue["items"]][:3] == ["missing", "new", "resized"]
        assert len({r["id"] for r in queue["items"]}) == 5
        assert all((root / "out" / r["sheet"]).is_file() for r in queue["items"])
        assert all((root / "out" / path).is_file() for r in queue["items"] for path in r["evidence"])
        assert 'id="screen-changed-android13-demo"' in (root / "out" / "index.html").read_text()
        assert (root / "out" / "review-sheets" / "index.html").is_file()
        identical = compare(a, a, root / "equal-out", baseline)
        assert identical["counts"]["unchanged"] == 5
        assert json.loads((root / "equal-out" / "review-queue.json").read_text())["items"] == []
        assert not list((root / "equal-out" / "review-sheets").glob("*.jpg"))
        many_a, many_b = root / "many-a", root / "many-b"
        many_a.mkdir()
        many_b.mkdir()
        for i in range(7):
            save(many_a, f"page-{i}")
            save(many_b, f"page-{i}", pixel=(255, 0, 0))
        compare(many_b, many_a, root / "paged", baseline)
        paged = json.loads((root / "paged" / "review-queue.json").read_text())["items"]
        assert len(paged) == 7 and len({r["sheet"] for r in paged}) == 2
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
    with tempfile.TemporaryDirectory() as tmp:
        folder = Path(tmp)
        assert profiles(folder) == {}
        (folder / "capture-context.tsv").write_text(
            "name\tfont\tdensity_dpi\twidth_dp\theight_dp\tscrolls\n"
            "home\t1.0\t440\t393\t829\t0\n"
            "home\t2.0\t440\t393\t829\t1\n", encoding="utf-8")
        actual = profiles(folder)["home" + SUFFIX]
        assert actual["font"] == 2.0 and actual["scrolls"] == 1
        assert profile_status(None, actual) == "unknown"
        assert profile_status(dict(actual, font=1.0), actual) == "profile_changed"
        assert profile_status(dict(actual, scrolls=0), actual) == "scroll_count_changed"
        assert profile_status(actual, actual) == "same_profile"
        row = {"status": "changed", "profile_status": "unknown", "after_size": [1080, 2280], "bbox": [0, 0, 100, 100]}
        assert classify(row) == "top_band_candidate"
        assert classify(dict(row, bbox=[0, 0, 100, 101])) == "content_review"
        assert classify(dict(row, profile_status="profile_changed")) == "context_changed"
        assert classify(dict(row, after_size=[2280, 1080])) == "content_review"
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
        revision = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
        current_run = {"run_id": args.run_id, "run_attempt": int(os.environ.get("GITHUB_RUN_ATTEMPT", "1")), "source_sha": revision}
        report = compare(args.current, previous, args.out, baseline, current_run)
        print(report["comparison"], report["counts"])


if __name__ == "__main__":
    main()
