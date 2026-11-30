#!/usr/bin/env python3
"""Resolve the manifest's shortcut resource through the compiled resource table."""
import re
import subprocess
import sys
import unittest

def shortcut_id(manifest):
    for block in re.split(r"(?m)^\s*E: ", manifest):
        if not block.startswith("meta-data "):
            continue
        if not re.search(r'(?m)^\s*A: android:name(?:\([^)]*\))?="android\.app\.shortcuts"(?:\s|$)', block):
            continue
        match = re.search(r"(?m)^\s*A: android:resource(?:\([^)]*\))?=@(0x[0-9a-fA-F]+)\b", block)
        if match:
            return match.group(1).lower()
    raise ValueError("Manifest shortcut resource reference not found")

def shortcut_paths(resources, resource_id):
    for block in re.split(r"(?m)^\s*resource ", resources):
        if not re.match(re.escape(resource_id) + r"\s+xml/", block, re.IGNORECASE):
            continue
        paths = sorted(set(re.findall(r"(?m)^\s*\([^)]*\)\s+\(file\)\s+([^\s]+)", block)))
        if paths:
            return paths
    raise ValueError("Shortcut XML missing in compiled resource table")

def verify_target(xml):
    packages = re.findall(r'(?m)^\s*A: android:targetPackage(?:\([^)]*\))?="([^"]+)"', xml)
    if not packages or any(p != "app.rayclient.clone" for p in packages):
        raise ValueError("Shortcut does not target clone")

def verify(aapt, aapt2, apk):
    def dump(*args):
        return subprocess.check_output(args, text=True)
    manifest = dump(aapt, "dump", "xmltree", apk, "AndroidManifest.xml")
    resource_id = shortcut_id(manifest)
    resources = dump(aapt2, "dump", "resources", apk)
    for path in shortcut_paths(resources, resource_id):
        verify_target(dump(aapt, "dump", "xmltree", apk, path))

class Tests(unittest.TestCase):
    def test_manifest_reference(self):
        manifest = '    E: meta-data (line=10)\n      A: android:name(0x01010003)="android.app.shortcuts" (Raw: "android.app.shortcuts")\n      A: android:resource(0x01010025)=@0x7f120001\n'
        self.assertEqual(shortcut_id(manifest), "0x7f120001")
        with self.assertRaises(ValueError):
            shortcut_id(manifest.replace("android.app.shortcuts", "unrelated"))

    def test_shortened_path_and_other_resource(self):
        for path in ("res/xml/shortcuts.xml", "res/aB.xml"):
            dump = "    resource 0x7f120001 xml/shortcuts\n      () (file) " + path + " type=XML\n    resource 0x7f120002 xml/widget\n      () (file) res/other.xml type=XML\n"
            self.assertEqual(shortcut_paths(dump, "0x7f120001"), [path])
        with self.assertRaises(ValueError):
            shortcut_paths("resource 0x7f120001 xml/shortcuts\n", "0x7f120001")

    def test_wrong_package_rejected(self):
        verify_target('A: android:targetPackage(0x01010021)="app.rayclient.clone"')
        for xml in ('A: android:targetPackage(0x01010021)="app.rayclient"', ''):
            with self.assertRaises(ValueError):
                verify_target(xml)

if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        unittest.main(argv=[sys.argv[0]])
    elif len(sys.argv) == 4:
        try:
            verify(*sys.argv[1:])
        except (ValueError, subprocess.CalledProcessError) as exc:
            sys.exit(str(exc))
    else:
        sys.exit("Usage: verify-clone-shortcuts.py AAPT AAPT2 APK")
