import os, re, subprocess, time, xml.etree.ElementTree as ET
PKG = "io.github.amandhakar.sonique.debug"
os.makedirs("out", exist_ok=True)
report = open("out/report.txt", "w")
def say(*a):
    print(*a); print(*a, file=report, flush=True)
def adb(*a, out=False):
    r = subprocess.run(["adb", *a], capture_output=True)
    return r.stdout if out else r.stdout.decode(errors="replace") + r.stderr.decode(errors="replace")
def shot(name):
    open(f"out/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", out=True))
def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    x = adb("shell", "cat", "/sdcard/u.xml")
    try: root = ET.fromstring(x)
    except Exception: return []
    return list(root.iter("node"))
def box(label, contains=False):
    for n in nodes():
        for v in (n.get("text", ""), n.get("content-desc", "")):
            if v == label or (contains and label in v):
                return [int(i) for i in re.findall(r"\d+", n.get("bounds"))]
def tap(label, contains=False, wait=3):
    a = box(label, contains)
    say(("TAP " if a else "MISSING ") + label)
    if a: adb("shell", "input", "tap", str((a[0] + a[2]) // 2), str((a[1] + a[3]) // 2))
    time.sleep(wait)
    return a
def texts(tag):
    say(tag, [v for n in nodes() for v in (n.get("text"), n.get("content-desc")) if v][:60])
def launch(wait=12):
    adb("shell", "am", "start", "-n", PKG + "/io.github.amandhakar.sonique.ui.MainActivity"); time.sleep(wait)

say(adb("install", "-r", "app/build/outputs/apk/debug/app-debug.apk"))
say(adb("install", "-r", "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"))
for f in ("test_song.mp3", "second.m4a"):
    adb("push", "seed/" + f, "/sdcard/Music/" + f)
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file:///sdcard/Music/" + f)
time.sleep(8)
adb("logcat", "-c")
say(adb("shell", "pm", "grant", PKG, "android.permission.READ_MEDIA_AUDIO"))
launch(40)
say(adb("shell", "appops", "set", PKG, "WRITE_SETTINGS", "allow"))
say("INSTRUMENT:", adb("shell", "am", "instrument", "-w", PKG + ".test/androidx.test.runner.AndroidJUnitRunner"))
say("\n".join(l for l in adb("logcat", "-d", "-s", "CLIPTEST:I").splitlines()))
say("alarm setting:", adb("shell", "settings", "get", "system", "alarm_alert"))

log = adb("logcat", "-d")
ls = log.splitlines()
crash = [i for i, l in enumerate(ls) if "FATAL EXCEPTION" in l or "ANR in " + PKG in l]
say("CRASHES:", len(crash))
for i in crash[:4]: say("\n".join(ls[i:i+40]))
say("\n".join([l for l in ls if re.search(r"ExportException|TransformerImpl|Sonique|ExoPlayerImplInternal.*Error", l)][:40]))
