#!/usr/bin/env python3
"""Real non-demo navigation recreation and saved-task recovery on isolated Android 13 CI."""
import argparse
import hashlib
import importlib.util
import json
import re
import struct
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

spec = importlib.util.spec_from_file_location("startup_qa", Path(__file__).with_name("startup-performance-qa.py"))
shared = importlib.util.module_from_spec(spec)
spec.loader.exec_module(shared)
PACKAGE = shared.PACKAGE
LABELS = {
    "skip": ("Skip", "Пропустить"),
    "home": ("Add a server", "Добавьте сервер"),
    "settings": ("Settings", "Настройки"),
    "hub": ("Search settings", "Поиск настроек"),
    "protection": ("Protection", "Защита"),
    "kill": ("Kill switch",),
    "data": ("Open data management", "Открыть управление данными"),
    "backup": ("Save backup", "Сохранить резервную копию", "Сохранить копию"),
}
BOUNDS = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\Z")


def resumed(text):
    for field in ("topResumedActivity", "mResumedActivity", "ResumedActivity"):
        matches = re.findall(r"\b" + field + r"\s*[:=]\s*ActivityRecord\{[^\n}]*?\bu\d+\s+([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)\}?\s+t(\d+)(?=[\s}])", text)
        if matches:
            if len(set(matches)) != 1:
                raise ValueError("Ambiguous resumed activity")
            package, activity, task = matches[0]
            return {"package": package, "activity": activity, "task": int(task)}
    return None


def wait_state(check, description, seconds=20):
    end = time.monotonic() + seconds
    while True:
        value = check()
        if value is not None and value is not False:
            return value
        if time.monotonic() >= end:
            raise ValueError("Timed out: " + description)
        time.sleep(.5)


def top():
    return resumed(shared.adb("shell", "dumpsys", "activity", "activities"))


def app_top():
    state = top()
    return state if state and state["package"] == PACKAGE else None


def rectangle(node):
    match = BOUNDS.fullmatch(node.get("bounds", ""))
    if not match:
        return None
    x1, y1, x2, y2 = map(int, match.groups())
    return (x1, y1, x2, y2) if x2 > x1 and y2 > y1 else None


def matches_label(value, label):
    # Compose merges clickable/toggleable descendants into comma/newline-separated semantics.
    # Require the full heading, never an arbitrary substring (e.g. "Protection details").
    return value == label or any(part.strip() == label for part in re.split(r"[\n,]", value or ""))


def nodes(root, labels):
    return [rect for node in root.iter("node") if node.get("package") == PACKAGE
            and any(matches_label(node.get(attr, ""), label) for attr in ("text", "content-desc") for label in labels)
            if (rect := rectangle(node)) is not None]


def png_size(data):
    if len(data) < 24 or data[:8] != b"\x89PNG\r\n\x1a\n" or data[12:16] != b"IHDR":
        raise ValueError("Invalid screenshot PNG")
    width, height = struct.unpack(">II", data[16:24])
    if not width or not height:
        raise ValueError("Invalid screenshot dimensions")
    return width, height


class Probe:
    def __init__(self, out):
        self.out = out
        self.events = []
        self.pid = None
        self.task = None

    def failure_evidence(self):
        # Preserve the actual failing boundary, not a screenshot from an earlier smoke launch.
        for name, args in (
            ("failure-activities.txt", ("dumpsys", "activity", "activities")),
            ("failure-window.txt", ("dumpsys", "window", "windows")),
            ("failure-pid.txt", ("pidof", PACKAGE)),
            ("failure-processes.txt", ("dumpsys", "activity", "processes")),
        ):
            try:
                result = subprocess.run(["adb", "shell", *args], capture_output=True, text=True, timeout=30)
                (self.out / name).write_text(result.stdout + result.stderr, encoding="utf-8")
            except Exception as error:
                print(f"Failure evidence unavailable for {name}: {type(error).__name__}")
        try:
            data = subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=30)
            png_size(data)
            (self.out / "failure-screen.png").write_bytes(data)
        except Exception as error:
            print(f"Failure screenshot unavailable: {type(error).__name__}")

    def hierarchy(self):
        shared.adb("shell", "uiautomator", "dump", "/sdcard/vitrum-reliability.xml")
        return shared.adb("shell", "cat", "/sdcard/vitrum-reliability.xml")

    def read_label(self, label):
        text = self.hierarchy()
        matches = nodes(ET.fromstring(text), LABELS[label])
        return (text, matches) if matches else None

    def check_identity(self):
        shared.ensure_alive(self.pid)
        state = app_top()
        if not state or state["task"] != self.task:
            raise ValueError("Expected original foreground app task")
        return state

    def evidence(self, name, label, orientation=None):
        state = self.check_identity()
        xml, _ = wait_state(lambda: self.read_label(label), f"{name}: {label}")
        data = subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=30)
        width, height = png_size(data)
        if orientation == "landscape" and width <= height or orientation == "portrait" and height <= width:
            raise ValueError("Requested orientation not visible in screenshot")
        self.check_identity()
        (self.out / f"{name}.xml").write_text(xml, encoding="utf-8")
        (self.out / f"{name}.png").write_bytes(data)
        row = {"step": name, "status": "PASS", "pid": self.pid, "task": state["task"],
               "activity": state["activity"], "label": label, "size": [width, height],
               "image_sha256": hashlib.sha256(data).hexdigest()}
        self.events.append(row)
        print(f"PASS: {name}, PID={self.pid}, task={self.task}", flush=True)

    def tap(self, label, scroll=False):
        for attempt in range(5 if scroll else 1):
            self.check_identity()
            xml = self.hierarchy()
            root = ET.fromstring(xml)
            matches = nodes(root, LABELS[label])
            if matches:
                x1, y1, x2, y2 = max(matches, key=lambda box: box[1])
                shared.adb("shell", "input", "tap", str((x1+x2)//2), str((y1+y2)//2))
                return
            if scroll and attempt < 4:
                areas = [rect for node in root.iter("node") if node.get("package") == PACKAGE
                         and node.get("scrollable") == "true" if (rect := rectangle(node)) is not None]
                if not areas:
                    raise ValueError("No accessible scroll area for " + label)
                x1, y1, x2, y2 = max(areas, key=lambda b: (b[2]-b[0])*(b[3]-b[1]))
                x = (x1+x2)//2
                shared.adb("shell", "input", "swipe", str(x), str(y1+3*(y2-y1)//4),
                           str(x), str(y1+(y2-y1)//4), "650")
                time.sleep(.6)
        raise ValueError("Missing real app action: " + label)

    def back(self):
        shared.adb("shell", "input", "keyevent", "KEYCODE_BACK")

    def home(self, launcher):
        self.check_identity()
        shared.adb("shell", "input", "keyevent", "KEYCODE_HOME")
        wait_state(lambda: (state := top()) and state["package"] == launcher, "launcher foreground")
        shared.ensure_alive(self.pid)

    def reopen(self):
        # Same launcher intent semantics as selecting the existing task. No force-stop or clear-task.
        output = shared.adb("shell", "am", "start", "-W", "-a", "android.intent.action.MAIN",
                            "-c", "android.intent.category.LAUNCHER", "-f", "0x10200000",
                            "-n", shared.ACTIVITY, timeout=120)
        if not re.search(r"^Status:\s*ok\s*$", output, re.M):
            raise ValueError("App reopen failed")
        wait_state(app_top, "app task resumed")

    def rotate(self, rotation, name, label, orientation):
        shared.adb("shell", "settings", "put", "system", "user_rotation", str(rotation))
        def ready():
            self.check_identity()
            data = subprocess.check_output(["adb", "exec-out", "screencap", "-p"], timeout=30)
            w, h = png_size(data)
            return w > h if orientation == "landscape" else h > w
        wait_state(ready, orientation)
        self.evidence(name, label, orientation)


def run(apk, out):
    env, identity = shared.environment(), shared.run_identity()
    out.mkdir(parents=True, exist_ok=False)
    probe = Probe(out)
    with apk.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    old_rotation = shared.adb("shell", "settings", "get", "system", "user_rotation")
    old_auto = shared.adb("shell", "settings", "get", "system", "accelerometer_rotation")
    report = {"identity": identity, "environment": env, "apk_sha256": digest,
              "variant": "throwaway-signed R8 release", "mode": "normal non-demo empty install",
              "status": "INCOMPLETE", "events": probe.events}
    try:
        probe.pid = shared.pid()
        if probe.pid is None:
            raise ValueError("Expected post-smoke release process")
        # Establish the test's initial foreground scene explicitly. The last cold
        # measurement only promises a living process, not a retained focused task.
        shared.ensure_alive(probe.pid)
        probe.reopen()
        shared.ensure_alive(probe.pid)
        probe.task = wait_state(app_top, "initial release activity")["task"]
        shared.adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
        shared.adb("shell", "settings", "put", "system", "user_rotation", "0")
        # Fresh normal install: explicitly finish onboarding without connection, permission or server import.
        probe.evidence("01-onboarding", "skip")
        probe.tap("skip")
        probe.evidence("02-empty-home", "home")
        probe.tap("settings")
        probe.evidence("03-settings", "hub")
        probe.tap("protection", scroll=True)
        probe.evidence("04-protection", "kill")
        probe.tap("data", scroll=True)
        probe.evidence("05-nested-data", "backup", "portrait")
        probe.rotate(1, "06-landscape-data", "backup", "landscape")
        probe.rotate(0, "07-portrait-data", "backup", "portrait")
        launcher = shared.adb("shell", "cmd", "package", "resolve-activity", "--brief",
                              "-a", "android.intent.action.MAIN", "-c", "android.intent.category.HOME").splitlines()[-1].strip()
        if not re.fullmatch(r"[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+", launcher) or launcher.split("/")[0] == PACKAGE:
            raise ValueError("Invalid isolated launcher")
        launcher = launcher.split("/")[0]
        probe.home(launcher)
        probe.reopen()
        probe.evidence("08-background-return", "backup")
        old_pid = probe.pid
        probe.home(launcher)
        # HOME may become resumed before Android finishes moving the app to a
        # killable background state. am kill can then be a successful no-op.
        # Retry only the original background PID, with the launcher still on top.
        # Never use force-stop or clear the task; the existing recovery gate remains.
        def kill_background():
            current = shared.pid()
            if current is None:
                return True
            if current != old_pid:
                raise ValueError("Unexpected process replacement before controlled kill")
            foreground = top()
            if not foreground or foreground["package"] != launcher:
                raise ValueError("Launcher lost foreground before controlled kill")
            shared.adb("shell", "am", "kill", PACKAGE)
            return shared.pid() is None
        wait_state(kill_background, "old background process killed")
        crash = shared.adb("logcat", "-d", "-b", "crash", "-v", "threadtime")
        if re.search(r"FATAL EXCEPTION|Fatal signal", crash):
            raise ValueError("Crash during controlled process termination")
        probe.reopen()
        probe.pid = wait_state(shared.pid, "new app process")
        if probe.pid == old_pid:
            raise ValueError("No distinct process after controlled kill")
        report["old_pid"] = old_pid
        report["new_pid"] = probe.pid
        probe.evidence("09-process-restored-data", "backup")
        probe.back()
        probe.evidence("10-back-protection", "kill")
        probe.back()
        probe.evidence("11-back-settings", "hub")
        probe.back()
        probe.evidence("12-back-home", "home")
        # Actual app-process memory at a fixed, explicitly disconnected workload.
        # Keep the existing process-restoration assertions and add a separate
        # background/return observation on the same post-restore PID/task.
        resource_samples = []
        report["resource_samples"] = resource_samples
        report["resource_scope"] = "R8 x86_64 UI-only, disconnected empty home; app PSS KiB, not Xray or battery"
        def resource_sample(phase, seconds, in_background=False):
            started = time.monotonic()
            time.sleep(seconds)
            shared.ensure_alive(probe.pid)
            state = top()
            if in_background:
                if not state or state["package"] != launcher:
                    raise ValueError("Launcher lost foreground during resource sample")
            else:
                probe.check_identity()
            pss = shared.parse_pss(shared.adb("shell", "dumpsys", "meminfo", "-s", probe.pid))
            shared.ensure_alive(probe.pid)
            state = top()
            if in_background:
                if not state or state["package"] != launcher:
                    raise ValueError("Background sample changed foreground")
            else:
                probe.check_identity()
            resource_samples.append({"phase": phase, "pid": probe.pid, "task": probe.task,
                                     "settle_seconds": seconds,
                                     "elapsed_seconds": round(time.monotonic() - started, 3),
                                     "pss_kib": pss})
            print(f"RESOURCE: {phase} PSS={pss} KiB, PID={probe.pid}", flush=True)
        resource_sample("foreground", 3)
        probe.home(launcher)
        resource_sample("background", 15, True)
        probe.reopen()
        resource_sample("returned", 3)
        probe.evidence("13-resource-return-home", "home")
        report["status"] = "PASS"
    except Exception as error:
        report["failure"] = str(error)
        probe.failure_evidence()
        raise
    finally:
        # Keep failure evidence; do not clear crash logs or change real data.
        try:
            (out / "crash.txt").write_text(shared.adb("logcat", "-d", "-b", "crash", "-v", "threadtime"), encoding="utf-8")
            for key, value in (("user_rotation", old_rotation), ("accelerometer_rotation", old_auto)):
                if value == "null":
                    shared.adb("shell", "settings", "delete", "system", key)
                else:
                    shared.adb("shell", "settings", "put", "system", key, value)
        finally:
            (out / "report.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")


def self_test():
    assert resumed("topResumedActivity=ActivityRecord{abc u0 app.rayclient/.MainActivity t7}") == {
        "package": PACKAGE, "activity": ".MainActivity", "task": 7}
    assert resumed("mResumedActivity: ActivityRecord{abc u0 com.android.launcher3/.Launcher t1}")["task"] == 1
    # Exact format retained in failed Android 13 run 48857961495, artifact 16561453030.
    assert resumed("    topResumedActivity=ActivityRecord{e163ee0 u0 app.rayclient/.MainActivity} t22}") == {
        "package": PACKAGE, "activity": ".MainActivity", "task": 22}
    assert resumed("ResumedActivity: ActivityRecord{e163ee0 u0 app.rayclient/.MainActivity} t22}")["task"] == 22
    assert resumed("topResumedActivity=null") is None
    assert resumed("ResumedActivity: ActivityRecord{abc u0 app.rayclient/app.rayclient.MainActivity t7 f}}")["task"] == 7
    assert resumed("topResumedActivity=ActivityRecord{abc u0 app.rayclient/.MainActivity t7x}") is None
    tree = ET.fromstring('<hierarchy><node package="app.rayclient" text="Protection" bounds="[1,2][30,40]"/><node package="android" text="Protection" bounds="[2,3][40,50]"/><node package="app.rayclient" text="Protection" bounds="[0,0][0,0]"/></hierarchy>')
    assert nodes(tree, LABELS["protection"]) == [(1,2,30,40)]
    merged = ET.fromstring('<hierarchy><node package="app.rayclient" text="Protection, Kill switch, privacy shield" bounds="[1,2][30,40]"/><node package="app.rayclient" text="Protection details" bounds="[2,3][40,50]"/><node package="app.rayclient" content-desc="Kill switch&#10;Block traffic" bounds="[3,4][50,60]"/><node package="android" text="Protection, Other" bounds="[4,5][60,70]"/></hierarchy>')
    assert nodes(merged, LABELS["protection"]) == [(1,2,30,40)]
    assert nodes(merged, LABELS["kill"]) == [(1,2,30,40), (3,4,50,60)]
    assert png_size(b"\x89PNG\r\n\x1a\n" + b"\x00\x00\x00\x0dIHDR" + struct.pack(">II", 1080, 2280)) == (1080,2280)
    try:
        resumed("topResumedActivity=ActivityRecord{a u0 a.b/.A t1}\ntopResumedActivity=ActivityRecord{b u0 c.d/.B t2}")
    except ValueError:
        pass
    else:
        raise AssertionError("Ambiguous resumed task accepted")
    print("PASS: reliability task, selector and orientation self-test")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--apk", type=Path)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    if args.self_test:
        self_test()
        return
    if not args.apk or not args.out:
        parser.error("Provide release smoke APK and evidence directory")
    run(args.apk, args.out)


if __name__ == "__main__":
    main()
