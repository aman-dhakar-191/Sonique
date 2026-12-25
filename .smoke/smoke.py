import json, os, re, subprocess, time, xml.etree.ElementTree as ET
PKG = "io.github.amandhakar.sonique.debug"
os.makedirs("out", exist_ok=True)
def adb(*a, out=False):
    r = subprocess.run(["adb", *a], capture_output=True)
    return r.stdout if out else r.stdout.decode(errors="replace")
def shot(name):
    open(f"out/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", out=True))
def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    x = adb("shell", "cat", "/sdcard/u.xml")
    try: root = ET.fromstring(x)
    except Exception: return []
    return list(root.iter("node"))
def find(label, contains=False):
    for n in nodes():
        for v in (n.get("text", ""), n.get("content-desc", "")):
            if v == label or (contains and label in v):
                a = [int(i) for i in re.findall(r"\d+", n.get("bounds"))]
                return ((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)
def tap(label, contains=False, wait=3):
    p = find(label, contains)
    print(("TAP " if p else "MISSING ") + label, p)
    if p: adb("shell", "input", "tap", str(p[0]), str(p[1]))
    time.sleep(wait)
    return p
def texts(tag):
    print(tag, [v for n in nodes() for v in (n.get("text"), n.get("content-desc")) if v][:80])
def launch(wait=12):
    adb("shell", "am", "start", "-n", PKG + "/io.github.amandhakar.sonique.ui.MainActivity"); time.sleep(wait)
def put(path, content):
    open("/tmp/seed", "w").write(content)
    adb("push", "/tmp/seed", "/data/local/tmp/seed")
    adb("shell", "chmod", "644", "/data/local/tmp/seed")
    adb("shell", "run-as", PKG, "cp", "/data/local/tmp/seed", path)
def pref(v):
    return v.replace("&", "&amp;").replace("<", "&lt;").replace('"', "&quot;")

adb("install", "-r", "app/build/outputs/apk/debug/app-debug.apk")
adb("logcat", "-c")
launch(40)
for _ in range(8):
    if find("Wait"): tap("Wait", wait=10)
    elif find("Search"): break
    else: launch(15)

def settings_screen():
    tap("Settings"); 
def seed():
    adb("shell", "am", "force-stop", PKG); time.sleep(2)
    now = int(time.time() * 1000)
    agents = {
        "a": {"package": "com.android.chrome", "label": "Chrome", "allowed": True, "at": now - 3 * 86400000},
        "b": {"package": "io.example.helper", "label": "Test helper", "allowed": False, "at": now - 86400000},
    }
    adb("shell", "run-as", PKG, "mkdir", "-p", "shared_prefs", "files")
    put("shared_prefs/agent_tools_access.xml", "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n" +
        "".join(f'<string name="{k}">{pref(json.dumps(v))}</string>\n' for k, v in agents.items()) + "</map>\n")
    put("shared_prefs/sonique_agents.xml", "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<boolean name=\"enabled\" value=\"true\" />\n</map>\n")
    calls = [("play_song", "The user asked for some music", '{"query":"jennie"}', "done", "", 1840, 2),
             ("now_playing", "Checking what is on", "{}", "done", "", 12, 40),
             ("like_song", "The user said they love this one", "{}", "declined on the phone", "The user said no.", 5200, 300)]
    put("files/agent_tools_activity.json", json.dumps([
        {"time": now - m * 60000, "agentPackage": "com.android.chrome", "agentLabel": "Chrome", "tool": t, "reason": r,
         "arguments": a, "outcome": o, "message": msg, "durationMs": d, "id": "call-" + t} for t, r, a, o, msg, d, m in calls]))
    adb("shell", "run-as", PKG, "rm", "-rf", "no_backup/agent_tools_activity")
    adb("shell", "run-as", PKG, "mkdir", "-p", "no_backup/agent_tools_activity/details")
    put("no_backup/agent_tools_activity/details/call-play_song.json",
        json.dumps({"sent": '{"query":"jennie"}', "reply": '{"playing":true,"title":"like JENNIE"}'}))

def open_access():
    tap("Settings"); tap("Agent apps and activity", wait=4)
seed(); launch()
tap("Settings"); shot("01-settings"); texts("SETTINGS")
tap("Agent apps and activity", wait=4); shot("02-access"); texts("ACCESS")
tap("The user asked for some music"); shot("03-details"); texts("DETAILS")
tap("Export", wait=8); shot("04-share"); texts("SHARE")
print("CSV:", adb("shell", "run-as " + PKG + " sh -c 'cat cache/agent_tools_export/*.csv'"))
adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(4)
tap("Remove Test helper"); shot("05-removed"); texts("AFTER REMOVE")
tap("Clear"); shot("06-clear-dialog"); texts("DIALOG")
tap("Clear activity"); shot("07-cleared"); texts("AFTER CLEAR")
tap("Back"); shot("08-settings-after"); texts("BACK TO SETTINGS")
adb("shell", "cmd", "uimode", "night", "yes")
seed(); launch()
tap("Settings"); shot("09-settings-dark"); tap("Agent apps and activity", wait=4); shot("10-access-dark"); texts("DARK")
tap("The user asked for some music"); shot("11-details-dark")
tap("Clear"); shot("12-clear-dialog-dark")
tap("Cancel")
adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(3); shot("13-settings-after-back-dark"); texts("SYSTEM BACK")
log = adb("logcat", "-d")
open("out/logcat.txt", "w").write(log)
ls = log.splitlines()
crash = [i for i, l in enumerate(ls) if "FATAL EXCEPTION" in l or "ANR in " + PKG in l]
print("CRASHES:", len(crash))
for i in crash[:4]: print("\n".join(ls[i:i+40]))
