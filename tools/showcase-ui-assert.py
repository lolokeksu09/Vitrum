#!/usr/bin/env python3
"""Read only synthetic emulator UI hierarchy; assert visible text or locate a clickable target."""
import argparse
import re
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("xml")
parser.add_argument("mode", choices=["assert", "tap", "absent", "assert-contains", "tap-contains", "swipe-up", "swipe-down", "assert-selected", "assert-unselected", "assert-enabled", "assert-disabled"])
parser.add_argument("label")
args = parser.parse_args()
root = ET.parse(args.xml).getroot()
if args.mode in ("swipe-up", "swipe-down"):
    # Pick the largest visible scrollable node belonging to this isolated demo app.
    areas = []
    for node in root.iter("node"):
        if node.get("package") != "app.rayclient" or node.get("scrollable") != "true":
            continue
        bounds = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
        if bounds:
            x1, y1, x2, y2 = map(int, bounds.groups())
            if x2 > x1 and y2 - y1 >= 48:
                areas.append((x1, y1, x2, y2))
    if not areas:
        raise SystemExit("No visible app scrollable node")
    x1, y1, x2, y2 = max(areas, key=lambda b: (b[2]-b[0])*(b[3]-b[1]))
    x = (x1+x2)//2
    upper, lower = y1+(y2-y1)//4, y1+3*(y2-y1)//4
    if args.mode == "swipe-up":
        print(x, lower, x, upper)
    else:
        print(x, upper, x, lower)
    raise SystemExit(0)

parents = {child: parent for parent in root.iter() for child in parent}
matches = []
for node in root.iter("node"):
    values = (node.get("text", ""), node.get("content-desc", ""))
    if args.mode.endswith("-contains"):
        if not any(args.label in value for value in values):
            continue
    elif args.label not in values:
        continue
    if args.mode in ("assert-selected", "assert-unselected"):
        # Compose maps non-tab Selected semantics to Android checkable/checked.
        # The visible text may be a descendant of the actual action node.
        expected = args.mode == "assert-selected"
        action = node
        while action is not None and action.get("clickable") != "true":
            action = parents.get(action)
        if (action is None or node.get("package") != "app.rayclient"
                or action.get("package") != "app.rayclient"
                or action.get("enabled") != "true"
                or action.get("checkable") != "true"
                or action.get("checked") != str(expected).lower()):
            continue
    if args.mode in ("assert-enabled", "assert-disabled"):
        # A disabled Compose button may expose the Button role without a click action.
        action = node
        while action is not None and action.get("class") != "android.widget.Button" and action.get("clickable") != "true":
            action = parents.get(action)
        expected = args.mode == "assert-enabled"
        if (action is None or node.get("package") != "app.rayclient"
                or action.get("package") != "app.rayclient"
                or action.get("enabled") != str(expected).lower()
                or (expected and action.get("clickable") != "true")):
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
    print(f"PASS: {args.mode} {args.label}")
