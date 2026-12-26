"""Spends a night with Sleeper on an emulator and keeps a picture of every screen.
   python3 night.py sleeper.apk out-folder        (needs adb, and an AOSP image so that adb root works)"""
import subprocess, sys, time, re, os, json, xml.etree.ElementTree as ET
apk, out = sys.argv[1], sys.argv[2]
P = "app.sleeper.android"; D = 420 / 160
os.makedirs(out, exist_ok=True)
fails = []
def sh(*a, t=60, ok=True):
    try: r = subprocess.run(["adb", *a], capture_output=True, timeout=t)
    except subprocess.TimeoutExpired: print("SLOW", a[-1][:80], flush=True); return ""
    return (r.stdout + r.stderr).decode("utf8", "replace")
def s(cmd, t=60): return sh("shell", cmd, t=t)
def shot(name):
    try: r = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    except subprocess.TimeoutExpired: print("SLOW screencap", name, flush=True); return
    open(f"{out}/{name}.png", "wb").write(r); print("shot", name, flush=True)
def tap(x, y): s(f"input tap {int(x * D)} {int(y * D)}")
def hold(x, y, ms): s(f"input swipe {int(x*D)} {int(y*D)} {int(x*D)} {int(y*D)} {ms}")
def swipe(x1, y1, x2, y2, ms=300): s(f"input swipe {int(x1*D)} {int(y1*D)} {int(x2*D)} {int(y2*D)} {ms}")
def tree():
    for _ in range(4):
        s("rm -f /sdcard/w.xml; uiautomator dump /sdcard/w.xml", t=40)
        x = s("cat /sdcard/w.xml")
        if x.lstrip().startswith("<?xml"):
            try: return list(ET.fromstring(x[x.index("<?xml"):]).iter("node"))
            except ET.ParseError: pass
    return []
def find(text, exact=False):
    for n in tree():
        for k in ("text", "content-desc"):
            v = n.get(k) or ""
            if (v.lower() == text.lower()) if exact else (text.lower() in v.lower()):
                a = list(map(int, re.findall(r"\d+", n.get("bounds")))); return ((a[0] + a[2]) / 2 / D, (a[1] + a[3]) / 2 / D)
def press(text, wait=1.2, exact=False):
    p = find(text, exact)
    if not p: fails.append(f"could not find '{text}'"); print("MISSING", text, flush=True); shot("missing-" + re.sub(r"\W+", "-", text)); return False
    tap(*p); time.sleep(wait); return True
def expect(cond, what):
    print(("ok   " if cond else "FAIL ") + what, flush=True)
    if not cond: fails.append(what)
def top(): return s("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity|ResumedActivity:'")
def until(f, secs, step=1.0):
    e = time.time() + secs
    while time.time() < e:
        if f(): return True
        time.sleep(step)
    return False
def crashed(): return s(f"logcat -d -b crash | grep -A12 '{P}'")
def settings(**kw):
    f = f"/data/data/{P}/files/settings.json"
    s(f"am force-stop {P}"); j = json.loads(s(f"cat {f}") or "{}"); j.update(kw)
    open("/tmp/s.json", "w").write(json.dumps(j)); sh("push", "/tmp/s.json", "/data/local/tmp/s.json")
    s(f"cp /data/local/tmp/s.json {f}; chown $(stat -c %U:%G /data/data/{P}) {f}; restorecon {f}")
def launch(): s(f"am start -W -n {P}/app.sleeper.MainActivity"); time.sleep(2.5)

sh("root"); time.sleep(3); sh("wait-for-device")
s("settings put global window_animation_scale 1; settings put system time_12_24 12; setprop persist.sys.timezone America/Toronto; svc power stayon false; settings put system screen_off_timeout 1800000; locksettings set-disabled false")
s("dumpsys battery set ac 1; dumpsys battery set level 84")
print(sh("install", "-r", apk, t=180))
s("logcat -c")
launch(); shot("01-welcome"); press("Get started"); shot("02-wake-time")
swipe(120, 610, 206, 640, 500); time.sleep(.5); shot("03-dial-turned"); press("Continue"); shot("04-name")
tap(206, 262); time.sleep(.5); s("input text Noaman"); s("input keyevent 4"); time.sleep(.6)
press("Continue", 2.5); shot("04b-permission")   # answer Android's own questions, as a person would
for _ in range(3):
    b = find("While using the app") or find("Allow", True)
    if not b: break
    tap(*b); time.sleep(2)
time.sleep(2); got = s(f"dumpsys package {P} | grep 'granted=true'")
expect("CAMERA" in got and "RECORD_AUDIO" in got, "permissions granted through Android's own questions")
shot("05-tonight"); expect(P in top(), "app is open after set-up")
press("Night screen", 1.5); shot("06-night-sheet"); press("Done", 1)
press("Wake time", 1.5); shot("07-wake-sheet"); press("Done", 1)
press("Turn the camera off", 1.5); shot("08-hours-only"); press("Turn the camera on", 2)
press("Journal", 1.5, True); shot("09-journal-empty")
# --- a one-minute night, start to finish
press("Try a one-minute night", 3); shot("10-live")
time.sleep(2); g = find("Got it", True)
if g: tap(*g)   # Android 15 explains full screen once per phone
time.sleep(5); shot("11-eyes-shut"); tap(200, 300); time.sleep(1); shot("12-clock-controls")
print(s(f"dumpsys activity services {P} | grep -E 'ServiceRecord|foregroundServiceType|isForeground'"))
expect("types=0x" in s(f"dumpsys activity services {P}") or "isForeground=true" in s(f"dumpsys activity services {P}"), "night runs in the foreground")
time.sleep(28); shot("13-first-light")
expect(until(lambda: "RingService" in s(f"dumpsys activity services {P}") , 40), "alarm service started")
time.sleep(14); shot("14-ringing")
print(s("dumpsys audio | grep -iE 'usage=USAGE_ALARM' | tail -3"))
expect("USAGE_ALARM" in s("dumpsys audio | grep -i 'state:started'"), "wake sound is playing on the alarm channel")
hold(206, 690, 2600); time.sleep(5); shot("15-morning"); time.sleep(3); shot("16-morning-settled")
print(s(f"ls -laR /data/data/{P}/files/nights | head -30"))
expect("film.mp4" in s(f"ls -R /data/data/{P}/files/nights"), "a film was made")
press("Keep it", 2.5); shot("17-journal-test-night")
s(f"cp $(find /data/data/{P}/files/nights -name film.mp4 | head -1) /data/local/tmp/film.mp4; chmod 666 /data/local/tmp/film.mp4"); sh("pull", "/data/local/tmp/film.mp4", f"{out}/film.mp4")
print(crashed())

# --- a month of made-up nights, to see the app lived in (emulator only)
import random, datetime as dt
random.seed(4); base = s(f"ls /data/data/{P}/files/nights").split()[0]
now = dt.datetime.now(); os.makedirs("/tmp/n", exist_ok=True)
off = int(s("date +%z").strip()[:3]) if s("date +%z").strip() else 0
today = dt.date.fromisoformat(s("date +%F").strip())
for d in range(0, 44):
    if d in (4, 11, 19, 27, 33): continue
    h = random.choice([7.8, 8.2, 7.4, 6.6, 5.1, 9.1, 8.6, 3.6, 7.1, 7.9]) if d else 7.87
    end = dt.datetime.combine(today - dt.timedelta(days=d), dt.time(6 if d % 7 else 8, random.randrange(20, 59))) if d else dt.datetime.combine(today, dt.time(0, 5))
    ms = int((end - dt.datetime(1970, 1, 1)).total_seconds() - off * 3600) * 1000
    m = int(h * 60); calm = 0; mv = []
    for i in range(m):
        if random.random() < .045: calm = .3 + random.random() * .7
        calm *= .72; mv.append(min(100, int((calm + random.random() * .05) * 100)))
    sn = [x for a in random.sample(range(m - 40), 2) for x in range(a, a + random.randrange(6, 26))]
    film = d % 5 != 3
    j = dict(id=f"n{ms}", start=ms - m * 60000, end=ms, mode="Film" if film else "Hours", tag="Weekend" if d % 7 in (0, 1) else "School night", note="Slept through the snow plough." if d == 0 else "", movement=mv, noise=[45 if i in sn else random.randrange(6) for i in range(m)], snore=sorted(set(sn)), clips=[], video="film.mp4" if film else None, cover="cover.jpg" if film else None, frames=100, snoozes=1 if d == 2 else 0, woke="Alarm", test=False, gap="")
    os.makedirs(f"/tmp/n/{j['id']}"); open(f"/tmp/n/{j['id']}/night.json", "w").write(json.dumps(j))
sh("push", "/tmp/n/.", "/data/local/tmp/n", t=120)
N = f"/data/data/{P}/files/nights"
s(f"am force-stop {P}; for i in $(ls /data/local/tmp/n); do mkdir -p {N}/$i; cp /data/local/tmp/n/$i/night.json {N}/$i/; cp {N}/{base}/film.mp4 {N}/{base}/cover.jpg {N}/$i/ 2>/dev/null; done; rm -rf {N}/{base}; chown -R $(stat -c %U:%G /data/data/{P}) {N}; restorecon -R {N}", t=120)
s("logcat -c"); launch(); press("Journal", 3, True); shot("20-journal")
swipe(200, 700, 200, 250); time.sleep(1.5); shot("21-journal-scrolled"); swipe(200, 250, 200, 800); time.sleep(1)
press("Open Last night", 3); shot("22-night"); swipe(200, 700, 200, 150, 400); time.sleep(1.2); shot("23-night-down"); swipe(200, 150, 200, 800, 300); time.sleep(.6)
press("Share this night", 3); shot("24-editor"); press("Clock", 1.2, True); press("Dial", 1.2, True); shot("25-editor-clock"); press("Speed", 1, True); press("2×", 1); shot("26-editor-speed"); press("Trim", 1.2, True); shot("27-editor-trim")
press("Done", 1.5); shot("28-share-sheet"); press("Save to your gallery", 1.5); shot("29-developing")
ok = until(lambda: "Sleeper" in s("ls /sdcard/Movies/Sleeper 2>/dev/null"), 120, 3); expect(ok, "film exported to the gallery"); time.sleep(4)
s("cp /sdcard/Movies/Sleeper/*.mp4 /data/local/tmp/export.mp4"); sh("pull", "/data/local/tmp/export.mp4", f"{out}/export.mp4", t=120)
press("Done", 1.5); press("Share a picture", 6); shot("30-android-share"); s("input keyevent 4"); time.sleep(1.5)
s("input keyevent 4"); time.sleep(1.2); s("input keyevent 4"); time.sleep(1.2)
press("You", 2, True); shot("31-you"); swipe(200, 750, 200, 200); time.sleep(1.2); shot("32-you-down"); swipe(200, 200, 200, 850); time.sleep(1)
press("Films", 1.8, True); shot("33-films"); press("Settings", 1.8, True); shot("34-settings"); swipe(200, 750, 200, 200); time.sleep(1); shot("35-settings-down")
print(crashed())

# --- the alarm on its own: app killed, phone locked and in deep sleep
s("input keyevent 4"); time.sleep(1); t = s("date +%H:%M:%S").strip(); h, mi, se = map(int, t.split(":"))
if se > 35: time.sleep(61 - se); h, mi, se = map(int, s("date +%H:%M:%S").strip().split(":"))
at = (h * 60 + mi + 2) % 1440
settings(alarmOn=True, alarmHour=at // 60, alarmMinute=at % 60, sunrise=0, mode="Film", screen="Off")
seen = s("logcat -d -b crash"); s("logcat -c"); launch(); press("Start the night", 4, True); shot("40-real-night"); time.sleep(12)
print(s("dumpsys alarm | grep -A3 'app.sleeper' | head -12"))
pid = s(f"pidof {P}").strip(); s("input keyevent 26"); time.sleep(3)
print("films with the screen off:", s(f"dumpsys media.camera | grep -iE 'Client Package Name|Device [0-9]+ is' | head -6"))
# Older emulators suspend their whole kernel here and stop answering adb. Real phones wake from that by their clock chip; these can't.
s("echo sleeper-test > /sys/power/wake_lock")
if pid: s(f"kill -9 {pid}")
s("dumpsys battery unplug; dumpsys deviceidle enable; dumpsys deviceidle force-idle"); print("doze:", s("dumpsys deviceidle get deep").strip(), "awake:", s("dumpsys power | grep mWakefulness=").strip())
due = until(lambda: "WakeActivity" in top() and "Awake" in s("dumpsys power | grep mWakefulness="), 190, 2)
expect(due, "alarm opened over the lock screen with the app killed and the phone in deep sleep"); print("rang at", s("date +%H:%M:%S").strip(), "set for", f"{at//60:02d}:{at%60:02d}")
time.sleep(3); shot("41-alarm-over-lock")
expect("USAGE_ALARM" in s("dumpsys audio | grep -i 'state:started'"), "alarm is sounding")
s("dumpsys deviceidle unforce; dumpsys battery reset; dumpsys battery set ac 1; dumpsys battery set level 84")
press("Snooze", 2); shot("42-snoozed"); print(s("dumpsys alarm | grep -B1 -A3 'RTC_WAKEUP.*app.sleeper' | head -8"))
expect("app.sleeper.RING" in s("dumpsys alarm"), "snooze set the next alarm")
s("wm dismiss-keyguard"); launch(); time.sleep(4); shot("43-rescued")
expect("night.json" in s(f"ls -R {N} | tail -40"), "the killed night was kept")
print(crashed())

# --- landscape bedside clock
settings(alarmOn=False, screen="Clock"); launch(); press("Start the night", 14, True); s("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); shot("44-clock-wide")
s("settings put system user_rotation 0"); time.sleep(2)
log = s("logcat -d -s Sleeper:V AndroidRuntime:E", t=90); open(f"{out}/log.txt", "w").write(log); print(log[-6000:])
c = seen + s(f"logcat -d -b crash"); open(f"{out}/crash.txt", "w").write(c); expect(P not in c, "no crashes")
print("\n".join(["", "PROBLEMS:"] + fails) if fails else "\nALL GOOD"); sys.exit(1 if fails else 0)
