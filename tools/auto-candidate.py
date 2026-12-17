#!/usr/bin/env python3
"""Fail-closed opt-in gate for an automatic artifact-only main build."""
import json
import re
import subprocess
import sys
import unittest
from pathlib import Path

REQUEST = 'docs/releases/auto-candidate.json'
GRADLE = 'app/build.gradle.kts'


def version(text):
    names = re.findall(r'^\s*versionName\s*=\s*"(\d+\.\d+\.\d+)"\s*$', text, re.M)
    codes = re.findall(r'^\s*versionCode\s*=\s*(\d+)\s*$', text, re.M)
    if len(names) != 1 or len(codes) != 1:
        raise ValueError('expected exactly one main versionName and versionCode')
    return names[0], int(codes[0])


def candidate(before, after, request):
    old_name, old_code = version(before)
    name, code = version(after)
    if not isinstance(request, dict) or set(request) != {'tag', 'versionCode', 'allow_pending_rust_prerelease'}:
        raise ValueError('invalid automatic candidate request schema')
    pending = request['allow_pending_rust_prerelease']
    if type(pending) is not bool or type(request['versionCode']) is not int:
        raise ValueError('invalid automatic candidate request types')
    if request['tag'] != 'v' + name or request['versionCode'] != code:
        raise ValueError('request does not match the exact source version')
    if tuple(map(int, name.split('.'))) <= tuple(map(int, old_name.split('.'))) or code <= old_code:
        raise ValueError('automatic candidate requires both versionName and versionCode to increase')
    return 'v' + name, str(pending).lower()


def main():
    if not Path(REQUEST).is_file():
        print('eligible=false')
        return
    changed = subprocess.run(['git', 'diff', '--quiet', 'HEAD^1', 'HEAD', '--', REQUEST], check=False)
    if changed.returncode == 0:
        print('eligible=false')
        return
    if changed.returncode != 1:
        raise ValueError('could not compare candidate request with first parent')
    before = subprocess.check_output(['git', 'show', 'HEAD^1:' + GRADLE], text=True)
    tag, pending = candidate(before, Path(GRADLE).read_text(), json.loads(Path(REQUEST).read_text()))
    print('eligible=true')
    print('tag=' + tag)
    print('pending=' + pending)


class GateTest(unittest.TestCase):
    before = 'versionName = "2.2.8"\nversionCode = 310\n'
    after = 'versionName = "2.2.9"\nversionCode = 311\n'
    request = {'tag': 'v2.2.9', 'versionCode': 311, 'allow_pending_rust_prerelease': True}

    def test_valid(self):
        self.assertEqual(candidate(self.before, self.after, self.request), ('v2.2.9', 'true'))
        self.assertEqual(candidate(self.before, self.after, self.request | {'allow_pending_rust_prerelease': False}), ('v2.2.9', 'false'))

    def test_wrong_request(self):
        for change in ({'tag': 'v2.2.8'}, {'versionCode': 310}, {'versionCode': '311'},
                       {'allow_pending_rust_prerelease': 'true'}, {'publish': True}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                candidate(self.before, self.after, self.request | change)

    def test_no_version_increase(self):
        for after in (self.before, self.after.replace('311', '310'), self.after.replace('2.2.9', '2.2.8')):
            with self.subTest(after=after), self.assertRaises(ValueError):
                candidate(self.before, after, self.request)

    def test_ambiguous_version(self):
        with self.assertRaises(ValueError):
            candidate(self.before, self.after + 'versionCode = 311\n', self.request)


if __name__ == '__main__':
    if sys.argv[1:] == ['--self-test']:
        unittest.main(argv=[__file__])
    elif not sys.argv[1:]:
        main()
    else:
        sys.exit('usage: auto-candidate.py [--self-test]')
