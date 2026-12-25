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
import json
def put(local, path):
    adb("push", local, "/data/local/tmp/seed")
    adb("shell", "chmod", "644", "/data/local/tmp/seed")
    adb("shell", "run-as", PKG, "cp", "/data/local/tmp/seed", path)
def like(i, title, artist):
    return {"id": "yt:" + i, "title": title, "artist": artist, "album": "", "durationMs": 75000, "artworkUrl": "", "artistId": "", "albumId": ""}
def seed():
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "run-as", PKG, "mkdir", "-p", "files")
    open("/tmp/liked.json", "w").write(json.dumps([like("aaa", "Test Song VBR", "CI Tone"), like("bbb", "Only On YouTube", "Somebody")]))
    put("/tmp/liked.json", "files/liked.json")
    put("seed/fake.mp3", "files/fake.mp3")
adb("logcat", "-c")
say(adb("shell", "pm", "grant", PKG, "android.permission.READ_MEDIA_AUDIO"))
seed()
launch(40)
for _ in range(8):
    if box("Wait"): tap("Wait", wait=10)
    elif box("Library"): break
    else: launch(15)
tap("Library")
def scroll():
    adb("shell", "input", "swipe", "500", "1800", "500", "500", "400"); time.sleep(2)
scroll()
texts("LIKED")
tap("Options for Test Song VBR"); shot("m1-menu-enabled"); texts("MENU ON PHONE")
tap("Make a clip", wait=20); shot("m2-editor"); texts("EDITOR FROM MENU")
tap("Back"); shot("m3-back"); texts("BACK FROM MENU EDITOR")
tap("Options for Only On YouTube"); shot("m4-menu-disabled"); texts("MENU YOUTUBE ONLY")
tap("Make a clip"); texts("AFTER TAPPING DISABLED")
adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(3)
adb("shell", "am", "force-stop", PKG); launch()
tap("Library"); tap("New clip"); tap("Jamendo"); shot("j1-key-form"); texts("KEY FORM")
tap("Client ID"); adb("shell", "input", "text", "wrongkey"); time.sleep(2); adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2)
tap("Save", wait=6); shot("j2-bad-key"); texts("BAD KEY")
tap("Change Client ID"); 
tap("wrongkey"); adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
for _ in range(10): adb("shell", "input", "keyevent", "KEYCODE_DEL")
adb("shell", "input", "text", "testkey"); time.sleep(2); adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2)
tap("Save", wait=6); shot("j3-results"); texts("RESULTS")
tap("Download", wait=20); shot("j4-editor"); texts("EDITOR FROM JAMENDO")
tap("Save clip", wait=25); shot("j5-use"); texts("USE")
tap("Back"); tap("New clip"); tap("Jamendo"); shot("j6-results-again"); texts("RESULTS AGAIN")
say(adb("shell", "content", "query", "--uri", "content://media/external/audio/media", "--projection", "_display_name:relative_path:duration:title"))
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
