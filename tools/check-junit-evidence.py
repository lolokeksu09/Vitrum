#!/usr/bin/env python3
"""Fail closed on missing, malformed or non-passing Gradle JUnit evidence."""
import argparse
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET


def verify(directory):
    paths = sorted(Path(directory).glob("*.xml"))
    if not paths:
        raise ValueError("No JUnit XML reports")
    totals = dict(tests=0, skipped=0, failures=0, errors=0)
    for path in paths:
        suite = ET.parse(path).getroot()
        if suite.tag != "testsuite":
            raise ValueError(f"{path.name}: expected Gradle testsuite root")
        cases = suite.findall("testcase")
        counts = dict(tests=len(cases), skipped=0, failures=0, errors=0)
        for case in cases:
            outcomes = [child.tag for child in case
                        if child.tag in ("skipped", "failure", "error")]
            if len(outcomes) > 1:
                raise ValueError(f"{path.name}: ambiguous testcase outcome")
            if outcomes:
                counts[{"skipped": "skipped", "failure": "failures",
                        "error": "errors"}[outcomes[0]]] += 1
        for key, value in counts.items():
            if suite.get(key) is None or int(suite.get(key)) != value:
                raise ValueError(f"{path.name}: inconsistent {key}")
            totals[key] += value
    passed = totals["tests"] - totals["skipped"] - totals["failures"] - totals["errors"]
    print(f"Reports: {len(paths)}; tests: {totals['tests']}; passed: {passed}; "
          f"skipped: {totals['skipped']}; failures: {totals['failures']}; errors: {totals['errors']}")
    if passed <= 0 or totals["failures"] or totals["errors"]:
        raise ValueError("JUnit evidence has no passing tests or contains failures/errors")
    return totals


class EvidenceTests(unittest.TestCase):
    def check_report(self, xml, expected=None):
        with tempfile.TemporaryDirectory() as directory:
            if xml is not None:
                (Path(directory) / "TEST-example.xml").write_text(xml, encoding="utf-8")
            if expected is None:
                with self.assertRaises((ValueError, ET.ParseError)):
                    verify(directory)
            else:
                self.assertEqual(verify(directory), expected)

    def test_pass_and_skip(self):
        self.check_report('<testsuite tests="2" skipped="1" failures="0" errors="0">'
                          '<testcase/><testcase><skipped/></testcase></testsuite>',
                          dict(tests=2, skipped=1, failures=0, errors=0))

    def test_missing(self):
        self.check_report(None)

    def test_empty(self):
        self.check_report('<testsuite tests="0" skipped="0" failures="0" errors="0"/>')

    def test_all_skipped(self):
        self.check_report('<testsuite tests="1" skipped="1" failures="0" errors="0">'
                          '<testcase><skipped/></testcase></testsuite>')

    def test_failure(self):
        self.check_report('<testsuite tests="2" skipped="0" failures="1" errors="0">'
                          '<testcase/><testcase><failure/></testcase></testsuite>')

    def test_error(self):
        self.check_report('<testsuite tests="2" skipped="0" failures="0" errors="1">'
                          '<testcase/><testcase><error/></testcase></testsuite>')

    def test_mismatch(self):
        self.check_report('<testsuite tests="2" skipped="0" failures="0" errors="0">'
                          '<testcase/></testsuite>')

    def test_malformed(self):
        self.check_report("<testsuite")

    def test_ambiguous(self):
        self.check_report('<testsuite tests="1" skipped="1" failures="1" errors="0">'
                          '<testcase><skipped/><failure/></testcase></testsuite>')


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", nargs="?")
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        unittest.main(argv=[__file__])
    elif args.directory:
        try:
            verify(args.directory)
        except (ValueError, OSError, ET.ParseError) as error:
            parser.exit(1, f"JUnit evidence rejected: {error}\n")
    else:
        parser.error("provide a report directory or --self-test")
