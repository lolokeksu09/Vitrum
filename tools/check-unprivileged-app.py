#!/usr/bin/env python3
"""Reject retired privileged features in the main Android app, not root navigation or JSON roots."""
from pathlib import Path
import re
import sys

repo = Path(__file__).resolve().parents[1]
retired = re.compile(r"\b(?:RootShell|BgRoot|PortOwners|PortOwnersResult|PortOwner|VpnTruth|TruthResult|TruthNote|rootInfo|rootChecking|bgRootInfo|bgRootBusy|ownersBusy|portOwners|truthBusy|truthResult|checkRoot|setRootOn|rootReady|viaRoot)\b")
commands = re.compile(r'(?:ProcessBuilder|(?:Runtime\.getRuntime\(\)\.)?exec)\s*\(\s*(?:arrayOf\s*\(\s*)?["\x27](?:/[\w./-]+/)?su(?:["\x27]|\s)|/(?:system|vendor|sbin|data/adb)/(?:[\w.-]+/)*su\b|(?:android|com\.[\w.]+)\.permission\.ACCESS_SUPERUSER|dumpsys\s+deviceidle\s+whitelist|cmd\s+appops\s+set|(?:\bsetuid|\bseteuid)\s*\(')
privileged_ui = re.compile(r"\broot(?:ed|ing)?\b|root-функц|root-доступ|\bsuperuser\b", re.IGNORECASE)
suffixes = {".kt", ".java", ".xml", ".kts", ".pro", ".c", ".cpp", ".h", ".rs", ".tsv"}
failures = []
paths = sorted(p for directory in (repo / "app" / "src", repo / "native" / "vitrum-process") for p in directory.rglob("*")
               if p.is_file() and p.suffix in suffixes and not {"test", "androidTest", "tests", "target"} & set(p.relative_to(repo).parts))
for path in paths:
    relative = path.relative_to(repo).as_posix()
    if retired.search(path.stem):
        failures.append(f"{relative}: retired component")
    data = path.read_text(encoding="utf-8")
    # Keep precisely these two legacy migration/exclusion operations. Neither enables a feature.
    if relative == "app/src/main/java/app/rayclient/AppState.kt":
        data = data.replace('.remove("rootOn")', "")
    if relative == "app/src/main/java/app/rayclient/Backup.kt":
        data = data.replace('private val NEVER_RESTORED = setOf("rootOn")', "")
    if re.search(r"\brootOn\b", data):
        failures.append(f"{relative}: retired preference must not be used")
    if retired.search(data) or commands.search(data):
        failures.append(f"{relative}: retired capability or privilege command")
    if path.suffix == ".tsv" and privileged_ui.search(data):
        failures.append(f"{relative}: retired privileged UI copy")
if failures:
    print("\n".join(failures), file=sys.stderr)
    sys.exit(1)
print(f"PASS: checked {len(paths)} main/clone/native source and resource files for retired privilege paths")
