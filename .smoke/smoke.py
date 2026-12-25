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
launch(40)
for _ in range(8):
    if box("Wait"): tap("Wait", wait=10)
    elif box("Library"): break
    else: launch(15)

tap("Library"); shot("01-library"); texts("LIBRARY")
tap("New clip"); shot("02-ask"); texts("ASK")
tap("Allow"); shot("03-system-dialog"); texts("SYSTEM")
tap("Allow", wait=5); shot("04-picker"); texts("PICKER")
tap("Test Song VBR", wait=20); shot("05-editor"); texts("EDITOR")
for _ in range(3): tap("Start later", wait=1)
tap("End earlier", wait=1); texts("AFTER NUDGE")
w = box("Waveform.", contains=True)
if w:
    width, y = w[2] - w[0], (w[1] + w[3]) // 2
    adb("shell", "input", "swipe", str(int(w[0] + width * 0.255)), str(y), str(int(w[0] + width * 0.38)), str(y), "600")
    time.sleep(3); shot("06-dragged"); texts("AFTER DRAG")
o = box("Whole song. Tap", contains=True)
if o:
    adb("shell", "input", "tap", str(int(o[0] + (o[2] - o[0]) * 0.5)), str((o[1] + o[3]) // 2)); time.sleep(3)
    shot("07-moved"); texts("AFTER OVERVIEW TAP")
tap("Fade out 2 s", wait=1); tap("Fade out 2 s", wait=1)
tap("Play the clip", wait=4); shot("08-playing"); texts("PLAYING")
tap("Stop", wait=1)
tap("Save clip", wait=30); shot("09-use"); texts("USE")
tap("Play the clip", wait=3); tap("Stop", wait=1)
tap("Set as ringtone", wait=3); shot("10-permission"); texts("PERMISSION")
tap("Open settings", wait=6); shot("11-android-switch"); texts("ANDROID SWITCH")
say(adb("shell", "appops", "set", PKG, "WRITE_SETTINGS", "allow"))
adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(8); shot("12-after-set"); texts("AFTER SET")
say("ringtone setting:", adb("shell", "settings", "get", "system", "ringtone"))
tap("Notification sound", wait=1); tap("Set as notification sound", wait=6)
say("notification setting:", adb("shell", "settings", "get", "system", "notification_sound"))
say(adb("shell", "content", "query", "--uri", "content://media/external/audio/media", "--projection", "_id:_display_name:relative_path:duration:is_ringtone:is_notification"))
tap("Back"); shot("13-library-with-clip"); texts("LIBRARY AFTER")
tap("Options for", contains=True); tap("Delete"); shot("14-delete-dialog"); texts("DELETE DIALOG"); tap("Cancel")

say("CLIPS:", adb("shell", "run-as", PKG, "ls", "-l", "files/clips"))
say(adb("shell", "run-as", PKG, "cat", "files/clips/clips.json"))
for name in adb("shell", "run-as", PKG, "ls", "files/clips").split():
    if name.endswith(".m4a"):
        open("out/" + name, "wb").write(adb("exec-out", "run-as", PKG, "cat", "files/clips/" + name, out=True))
        r = lambda *a: subprocess.run(a, capture_output=True, text=True)
        say(name, r("ffprobe", "-v", "error", "-show_entries", "format=duration:stream=codec_name,sample_rate,channels", "-of", "compact", "out/" + name).stdout)
        for label, args in (("first 0.3s", ["-t", "0.3"]), ("3s-5s", ["-ss", "3", "-t", "2"]), ("last 0.3s", ["-sseof", "-0.3"])):
            err = r("ffmpeg", "-hide_banner", *args, "-i", "out/" + name, "-af", "volumedetect", "-f", "null", "-").stderr
            say(" ", label, re.findall(r"max_volume: [-\d.]+ dB", err))

adb("shell", "cmd", "uimode", "night", "yes"); adb("shell", "am", "force-stop", PKG); launch()
tap("Library"); shot("15-library-dark"); tap("New clip"); tap("Second Tone", wait=20); shot("16-editor-dark"); texts("DARK EDITOR")

say(adb("shell", "appops", "set", PKG, "WRITE_SETTINGS", "allow"))
say("INSTRUMENT:", adb("shell", "am", "instrument", "-w", PKG + ".test/androidx.test.runner.AndroidJUnitRunner"))
say("\n".join(l for l in adb("logcat", "-d", "-s", "CLIPTEST:I").splitlines()))

log = adb("logcat", "-d")
ls = log.splitlines()
crash = [i for i, l in enumerate(ls) if "FATAL EXCEPTION" in l or "ANR in " + PKG in l]
say("CRASHES:", len(crash))
for i in crash[:4]: say("\n".join(ls[i:i+40]))
say("\n".join([l for l in ls if re.search(r"ExportException|TransformerImpl|Sonique|ExoPlayerImplInternal.*Error", l)][:40]))
