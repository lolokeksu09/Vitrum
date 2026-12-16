#!/usr/bin/env python3
"""Exercise the published APK unchanged on a fresh isolated emulator. No real credentials."""
import os
import json
import zipfile
import re
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

OUT = Path("signed-qa")
OUT.mkdir(exist_ok=True)
PKG = "app.rayclient"
TAG = os.environ["QA_TAG"]
VERSION_CODE = os.environ["QA_VERSION_CODE"]
if not re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+", TAG) or not re.fullmatch(r"[1-9][0-9]*", VERSION_CODE):
    raise SystemExit("Invalid release target")
VERSION_NAME = TAG[1:]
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
    for _ in range(14):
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
    if not re.search(r"(?m)^\s*versionCode=" + re.escape(VERSION_CODE) + r"(?:\s|$)", dump) or not re.search(r"(?m)^\s*versionName=" + re.escape(VERSION_NAME) + r"\s*$", dump):
        raise AssertionError("Installed package version differs from expected release")
    (OUT/"installed-package.txt").write_text("\n".join(l for l in dump.splitlines() if any(k in l for k in ["versionCode=", "versionName=", "primaryCpuAbi=", "secondaryCpuAbi=", "flags="])))
    record("signed-install","PASS",f"published APK {TAG} ({VERSION_CODE}) installed, version checked")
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

# Extended scenarios run against the same immutable official APK.
def external_import(value):
    shell("am","start","-W","-a","android.intent.action.VIEW","-d",shlex.quote(value),"-n",ACT)
    tap("Add",bottom=True)

def subscription():
    url = os.environ["QA_SUBSCRIPTION_URL"]
    external_import(url)
    tap("Servers",bottom=True)
    wait("QA-Proxy",exact=False,timeout=45)
    # Persistence is checked after force-stop without clearing application data.
    shell("am","force-stop",PKG)
    launch()
    tap("Servers",bottom=True)
    wait("QA-Proxy",exact=False,timeout=35)
step("https-subscription",subscription,"server-import")

def open_backup_data():
    tap("Settings",bottom=True)
    scroll_tap("Protection")
    scroll_tap("Open data management")
    wait("Backup", exact=True)

def backup_page():
    open_backup_data()
    scroll_tap("Save backup")

def backup_export():
    backup_page()
    tap("Password")
    enter("QaBackupOnly123")
    tap("Password again")
    enter("QaBackupOnly123")
    if re.search(r"mInputShown=true|mIsInputViewShown=true", shell("dumpsys","input_method")):
        back()
    tap("Next",bottom=True)
    # The system DocumentsUI selects the destination. Force Downloads only
    # when its drawer item is visible; a fresh emulator has no real user files.
    if find(tree(),"Downloads"):
        tap("Downloads")
    else:
        p=find(tree(),"Show roots")
        if p:
            shell("input","tap",str(p[0]),str(p[1]))
            tap("Downloads")
    # DocumentsUI uses uppercase SAVE on the tested Android 15 image.
    tap("SAVE",bottom=True)
    end=time.monotonic()+25
    while time.monotonic()<end:
        files=shell("ls","/sdcard/Download",check=False)
        if "vitrum-backup.vitrumbak" in files.splitlines():
            raw=adb("exec-out","cat","/sdcard/Download/vitrum-backup.vitrumbak",binary=True)
            try:
                payload=json.loads(raw)
                if payload.get("magic")=="vitrum-backup":
                    assert b"QA-Local" not in raw and b"QA-Proxy" not in raw
                    (OUT/"backup-format.txt").write_text("Encrypted envelope verified; version="+str(payload.get("v",payload.get("version","unknown")))+"; bytes="+str(len(raw))+"\n")
                    return
            except json.JSONDecodeError:
                pass
        time.sleep(1)
    raise AssertionError("Backup file not found or encrypted envelope invalid")
step("backup-export",backup_export,"server-import")

def restore_page():
    open_backup_data()
    scroll_tap("Restore")
    if not find(tree(),"vitrum-backup.vitrumbak"):
        p=find(tree(),"Show roots")
        if p:
            shell("input","tap",str(p[0]),str(p[1]))
            tap("Downloads")
    tap("vitrum-backup.vitrumbak")

def backup_restore():
    external_import("vless://11111111-2222-4333-8444-555555555555@10.0.2.2:9?encryption=none&security=none&type=tcp#QA-AfterBackup")
    tap("Servers",bottom=True)
    wait("QA-AfterBackup",exact=False)
    restore_page()
    tap("Password")
    enter("WrongBackupOnly123")
    if re.search(r"mInputShown=true|mIsInputViewShown=true",shell("dumpsys","input_method")):
        back()
    tap("Next",bottom=True)
    # Wrong password must not reach the destructive confirmation.
    # Allow PBKDF2 to finish; the wrong-password toast is ephemeral.
    time.sleep(3)
    capture("backup-wrong-password")
    wait("Password",timeout=20)
    if find(tree(),"Replace data from the backup?"):
        raise AssertionError("Wrong password reached restore confirmation")
    tap("Password")
    shell("input","keyevent","KEYCODE_MOVE_END")
    for _ in range(len("WrongBackupOnly123")):
        shell("input","keyevent","KEYCODE_DEL")
    enter("QaBackupOnly123")
    if re.search(r"mInputShown=true|mIsInputViewShown=true",shell("dumpsys","input_method")):
        back()
    tap("Next",bottom=True)
    wait("Replace data from the backup?",timeout=25)
    tap("Replace",bottom=True)
    wait("Backup restored",timeout=30)
    tap("Close the app")
    launch()
    tap("Servers",bottom=True)
    wait("QA-Local",exact=False)
    if find(tree(),"QA-AfterBackup",exact=False):
        raise AssertionError("Restore did not remove the added post-backup server")
step("backup-restore",backup_restore,"backup-export")

def probe(nonce, expect):
    shell("am","force-stop","qa.vitrum.probe")
    shell("am","start","-W","-n","qa.vitrum.probe/.ProbeActivity","--es","nonce",nonce)
    target=("PASS " if expect else "FAIL ")+nonce
    wait(target,exact=False,timeout=25)
    capture("probe-"+nonce)
    log=Path("signed-qa/http-events.txt")
    received=log.exists() and ("/qa/"+nonce) in log.read_text()
    if received != expect:
        raise AssertionError("Unexpected host HTTP observation: "+nonce)
    # Test APK is separate; back from it to Vitrum.
    shell("am","force-stop","qa.vitrum.probe")
    launch()

def native_diagnostics():
    # Compare execution of the unchanged packaged ELF under the emulator shell.
    # This is not the app UID/JNI path, and must not be used as device acceptance.
    with zipfile.ZipFile(OUT/"Vitrum.apk") as apk:
        raw=apk.read("lib/arm64-v8a/libxray.so")
    local=OUT/"probe"/"xray-original"
    local.write_bytes(raw)
    remote="/data/local/tmp/vitrum-qa-xray"
    try:
        adb("push",str(local),remote)
        shell("chmod","700",remote)
        p=subprocess.run(ADB+["shell",remote,"version"],capture_output=True,timeout=20)
        (OUT/"native-exec-probe.txt").write_text("Shell-only exec comparison; not app JNI acceptance\nexit="+str(p.returncode)+"\n"+p.stdout.decode(errors="replace")+p.stderr.decode(errors="replace"))
    except Exception as e:
        (OUT/"native-exec-probe.txt").write_text("Probe unavailable: "+str(e))
    finally:
        shell("rm","-f",remote,check=False)
        local.unlink(missing_ok=True)

native_diagnostics()

def collect_vpn_failure():
    (OUT/"vpn-start-logcat.txt").write_text(adb("logcat","-d","-v","threadtime","-t","1200"))
    (OUT/"vpn-start-connectivity.txt").write_text(shell("dumpsys","connectivity"))
    capture("vpn-start-failure-home")
    try:
        tap("Settings",bottom=True)
        scroll_tap("Diagnostics")
        scroll_tap("Show Xray log")
        capture("vpn-start-xray-log")
        (OUT/"vpn-start-xray-log.txt").write_text("\n".join(n.get("text","") for n in tree("vpn-start-xray-log").iter("node") if n.get("text")))
    except Exception as e:
        (OUT/"vpn-start-xray-log.txt").write_text("UI log unavailable: "+str(e))

def vpn_data():
    # The probe uses TEST-NET-3 and has no access to public IP destinations.
    # An explicit VPN rule precedes private-address bypass.
    tap("Routes",bottom=True)
    tap("Rules")
    scroll_tap("Add rule")
    tap("IP")
    tap("Via VPN")
    fields=[n for n in tree().iter("node") if n.get("class")=="android.widget.EditText" and n.get("enabled")!="false"]
    if len(fields)!=1:
        raise AssertionError("Expected one rule value field")
    bounds=list(map(int,re.findall(r"\d+",fields[0].get("bounds",""))))
    shell("input","tap",str((bounds[0]+bounds[2])//2),str((bounds[1]+bounds[3])//2))
    enter("203.0.113.77/32")
    if re.search(r"mInputShown=true|mIsInputViewShown=true",shell("dumpsys","input_method")):
        back()
    tap("Add",bottom=True)
    scroll_find("203.0.113.77/32",exact=False)
    tap("Servers",bottom=True)
    scroll_tap("QA-Proxy",exact=False)
    home()
    wait("Connect")
    probe("before",False)
    home()
    tap("Connect")
    tap("OK",bottom=True)
    try:
        try:
            wait("Disconnect",timeout=45)
        except Exception:
            collect_vpn_failure()
            raise
        capture("vpn-connected")
        (OUT/"connected-meminfo.txt").write_text(shell("dumpsys","meminfo",PKG))
        probe("connected",True)
    finally:
        launch()
        home()
        if find(tree(),"Disconnect"):
            tap("Disconnect")
            wait("Connect",timeout=30)
    probe("after",False)
    home()
    wait("Connect")
    (OUT/"disconnected-meminfo.txt").write_text(shell("dumpsys","meminfo",PKG))
step("vpn-tun-data-plane",vpn_data,"https-subscription")
record("physical-arm64-and-performance","NOT RUN","x86_64 native bridge; snapshots are emulator-only and not a physical battery/CPU benchmark")
record("cross-device-backup","NOT RUN","same-installation restore only; separate device/Keystore not tested")
crashes=adb("logcat","-d","-b","crash","-v","threadtime")
(OUT/"crash.txt").write_text(crashes)
if re.search(r"Process: app\.rayclient(?:,|\s)|Fatal signal.*app\.rayclient",crashes):
    record("crash-buffer","FAIL","app crash present")
else:
    record("crash-buffer","PASS","no app crash found in isolated crash buffer")
if any(s=="FAIL" for _,s,_ in results):
    raise SystemExit(1)
