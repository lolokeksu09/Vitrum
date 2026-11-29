#!/usr/bin/env python3
"""Exercise the published APK unchanged on a fresh isolated emulator. No real credentials."""
import os
import re
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

OUT = Path("signed-qa")
OUT.mkdir(exist_ok=True)
PKG = "app.rayclient"
ACT = PKG + "/.MainActivity"
results = []
serials = [line.split()[0] for line in subprocess.check_output(["adb", "devices"], text=True).splitlines()
           if line.startswith("emulator-") and line.split()[-1] == "device"]
if os.environ.get("CI") != "true" or len(serials) != 1:
    raise SystemExit("Require exactly one isolated CI emulator")
ADB = ["adb", "-s", serials[0]]

def adb(*args, binary=False, check=True):
    p = subprocess.run(ADB + list(args), capture_output=True, timeout=60, check=False)
    if check and p.returncode:
        raise RuntimeError(p.stderr.decode(errors="replace") + p.stdout.decode(errors="replace"))
    return p.stdout if binary else p.stdout.decode(errors="replace").strip()

def shell(*args, check=True):
    return adb("shell", *args, check=check)

def record(name, state, detail=""):
    line = f"{state}: {name}" + (f" — {detail}" if detail else "")
    results.append((name, state, detail))
    print(line, flush=True)
    (OUT / "results.txt").write_text("\n".join(f"{s}: {n} — {d}" for n, s, d in results) + "\n")

def tree(name="latest"):
    shell("uiautomator", "dump", "/sdcard/vitrum-qa.xml")
    raw = adb("exec-out", "cat", "/sdcard/vitrum-qa.xml", binary=True)
    (OUT / (name + ".xml")).write_bytes(raw)
    return ET.fromstring(raw)

def capture(name):
    (OUT / (name + ".png")).write_bytes(adb("exec-out", "screencap", "-p", binary=True))
    tree(name)

def find(root, label, exact=True, bottom=False, edit=False):
    candidates = []
    for n in root.iter("node"):
        texts = [n.get("text", ""), n.get("content-desc", "")]
        if not any((t == label if exact else label in t) for t in texts):
            continue
        if edit and n.get("class") != "android.widget.EditText":
            continue
        b = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
        if b:
            x1,y1,x2,y2 = map(int,b.groups())
            if x2>x1 and y2>y1 and n.get("enabled") != "false":
                candidates.append((x1,y1,x2,y2))
    if not candidates:
        return None
    b = max(candidates, key=lambda x:x[1]) if bottom else min(candidates,key=lambda x:x[1])
    return ((b[0]+b[2])//2, (b[1]+b[3])//2)

def wait(label, exact=True, timeout=15, bottom=False, edit=False):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        p = find(tree(), label, exact, bottom, edit)
        if p:
            return p
        time.sleep(0.5)
    raise AssertionError("Missing enabled UI element: " + label)

def tap(label, exact=True, bottom=False, edit=False):
    x,y = wait(label, exact, bottom=bottom, edit=edit)
    shell("input", "tap", str(x), str(y))
    time.sleep(1)

def back():
    shell("input", "keyevent", "4")
    time.sleep(1)

def enter(text):
    shell("input", "text", shlex.quote(text.replace(" ", "%s")))
    time.sleep(0.5)

def scroll_find(label, exact=True):
    for _ in range(5):
        root = tree()
        p = find(root,label,exact)
        if p:
            return p
        scroll = next((n for n in root.iter("node") if n.get("scrollable")=="true"), None)
        if scroll is None:
            break
        bounds = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",scroll.get("bounds",""))
        if not bounds:
            break
        x1,y1,x2,y2 = map(int,bounds.groups())
        x=(x1+x2)//2
        shell("input","swipe",str(x),str(y1+(y2-y1)*4//5),str(x),str(y1+(y2-y1)//4),"400")
        time.sleep(1)
    raise AssertionError("Missing after bounded scroll: "+label)

def scroll_tap(label, exact=True):
    x,y=scroll_find(label,exact)
    shell("input","tap",str(x),str(y))
    time.sleep(1)

def launch():
    shell("am","start","-W","-n",ACT)
    time.sleep(2)

def home():
    tap("Home",bottom=True)

def step(name, fn, dependency=None):
    if dependency and not any(n==dependency and s=="PASS" for n,s,d in results):
        record(name,"NOT RUN","prerequisite failed")
        return
    try:
        # Every post-onboarding scenario starts from the same clean Activity state.
        # Preserve persisted test data; never clear app data between cases.
        if name != "onboarding":
            shell("am", "force-stop", PKG)
            launch()
            wait("Home", bottom=True)
        fn()
        capture(name)
        record(name,"PASS")
    except Exception as e:
        try:
            capture(name+"-failure")
        except Exception:
            pass
        record(name,"FAIL",str(e)[:350])

env = "\n".join(f"{p}={shell('getprop',p)}" for p in [
    "ro.build.version.release","ro.build.version.sdk","ro.product.cpu.abilist","ro.dalvik.vm.native.bridge"])
(OUT/"environment.txt").write_text(env+"\n")
print(env,flush=True)
if "arm64-v8a" not in shell("getprop","ro.product.cpu.abilist").split(","):
    record("signed-install","NOT RUN","system image does not advertise arm64-v8a")
    raise SystemExit(1)
try:
    output = adb("install", "--abi", "arm64-v8a", str(OUT/"Vitrum.apk"))
    if "Success" not in output:
        raise RuntimeError(output)
    dump = shell("dumpsys","package",PKG)
    assert "versionCode=288" in dump and "versionName=2.1.3" in dump
    (OUT/"installed-package.txt").write_text("\n".join(l for l in dump.splitlines() if any(k in l for k in ["versionCode=", "versionName=", "primaryCpuAbi=", "secondaryCpuAbi=", "flags="])))
    record("signed-install","PASS","published APK installed, version checked")
except Exception as e:
    record("signed-install","FAIL",str(e)[:400])
    raise SystemExit(1)

# Isolated clean install only. No run-as, no demo flags, no re-signing.
def onboarding():
    launch()
    tap("Skip")
    wait("Add server")
step("onboarding",onboarding,"signed-install")

def catalog():
    tap("Servers",bottom=True)
    wait("Search by name")
step("catalog-empty",catalog,"onboarding")

# Import a syntactically valid synthetic link to the emulator host's closed port.
# It is never a real subscription or user credential.
def import_server():
    link="vless://11111111-2222-4333-8444-555555555555@10.0.2.2:9?encryption=none&security=none&type=tcp#QA-Local"
    shell("am","start","-W","-a","android.intent.action.VIEW","-d",shlex.quote(link),"-n",ACT)
    time.sleep(1)
    tap("Add",bottom=True)
    time.sleep(2)
    tap("Servers",bottom=True)
    wait("QA-Local",exact=False)
step("server-import",import_server,"catalog-empty")

def persistence():
    shell("am","force-stop",PKG)
    launch()
    tap("Servers",bottom=True)
    wait("QA-Local",exact=False)
step("server-persistence",persistence,"server-import")

def routing():
    tap("Routes",bottom=True)
    wait("Rules")
    tap("Apps")
    wait("Check app route")
    capture("routing-apps")
    tap("Advanced")
    wait("Advanced")
    capture("routing-advanced")
    tap("Rules")
    wait("New profile")
step("routing-sections",routing,"onboarding")

def profile():
    tap("Routes",bottom=True)
    tap("Rules")
    scroll_tap("New profile")
    # Compose exposes the floating Name label as a TextView child of an
    # otherwise empty EditText. The label itself is inside the field bounds.
    tap("Name")
    enter("QA-Profile")
    wait("QA-Profile",edit=True)
    # The IME may cover the dialog footer. Hide it only when it is visible.
    if re.search(r"mInputShown=true|mIsInputViewShown=true", shell("dumpsys", "input_method")):
        back()
    tap("Done",bottom=True)
    wait("QA-Profile",exact=False)
step("profile-create",profile,"routing-sections")

def settings():
    tap("Settings",bottom=True)
    wait("Search settings")
    scroll_tap("Appearance")
    tap("Dark")
    capture("settings-dark")
    tap("Light")
    capture("settings-light")
    tap("Dark")
    back()
    wait("Search settings")
    home()
    wait("Add server" if not any(n=="server-import" and s=="PASS" for n,s,d in results) else "Connect")
step("settings-theme-back",settings,"onboarding")

def shield():
    home()
    tap("Privacy Shield",exact=False)
    wait("Overview")
    tap("Checks")
    capture("shield-checks")
    tap("History")
    capture("shield-history")
    tap("Overview")
    back()
    wait("Home")
step("shield-tabs",shield,"onboarding")

def game():
    home()
    scroll_tap("Game mode",exact=False)
    scroll_find("Measurement target",exact=False)
    capture("game-content")
    back()
    wait("Home")
step("game-screen",game,"onboarding")

def large_font():
    try:
        shell("settings","put","system","font_scale","1.5")
        time.sleep(2)
        launch()
        tap("Settings",bottom=True)
        wait("Search settings")
        capture("settings-150")
        tap("Routes",bottom=True)
        wait("Rules")
        capture("routing-150")
    finally:
        shell("settings","put","system","font_scale","1.0")
        time.sleep(2)
step("large-font",large_font,"onboarding")
shell("settings","put","system","font_scale","1.0",check=False)

def vpn_cancel():
    home()
    tap("Connect")
    # Android consent UI; cancellation must not start a tunnel.
    tap("Cancel",bottom=True)
    wait("Connect")
step("vpn-permission-cancel",vpn_cancel,"server-import")

record("vpn-data-plane","NOT RUN","no controlled reachable Xray server; permission cancellation is not a tunnel test")
record("real-subscription-and-backup","NOT RUN","no isolated test subscription or cross-device backup fixture")
record("physical-arm64-and-performance","NOT RUN","x86_64 translated emulator is not physical ARM64")
crashes=adb("logcat","-d","-b","crash","-v","threadtime")
(OUT/"crash.txt").write_text(crashes)
if re.search(r"Process: app\.rayclient(?:,|\s)|Fatal signal.*app\.rayclient",crashes):
    record("crash-buffer","FAIL","app crash present")
else:
    record("crash-buffer","PASS","no app crash found in isolated crash buffer")
if any(s=="FAIL" for _,s,_ in results):
    raise SystemExit(1)
