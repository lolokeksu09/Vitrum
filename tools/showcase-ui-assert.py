#!/usr/bin/env python3
"""Read only synthetic emulator UI hierarchy; assert visible text or locate a clickable target."""
import argparse
import re
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("xml")
parser.add_argument("mode", choices=["assert", "tap", "absent", "assert-contains", "tap-contains"])
parser.add_argument("label")
args = parser.parse_args()
root = ET.parse(args.xml).getroot()
matches = []
for node in root.iter("node"):
    values = (node.get("text", ""), node.get("content-desc", ""))
    if args.mode.endswith("-contains"):
        if not any(args.label in value for value in values):
            continue
    elif args.label not in values:
        continue
    bounds = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
    if bounds is None:
        continue
    x1, y1, x2, y2 = map(int, bounds.groups())
    if x2 > x1 and y2 > y1:
        matches.append((x1, y1, x2, y2))
if args.mode == "absent":
    if matches:
        raise SystemExit(f"Unexpected visible UI label: {args.label}")
    print(f"PASS: absent {args.label}")
    raise SystemExit(0)
if not matches:
    raise SystemExit(f"Visible UI label missing: {args.label}")
if args.mode in ("tap", "tap-contains"):
    # Bottom-most matching element is the navigation label if a page title duplicates it.
    x1, y1, x2, y2 = max(matches, key=lambda b: b[1])
    print((x1+x2)//2, (y1+y2)//2)
else:
    print(f"PASS: visible {args.label}")
