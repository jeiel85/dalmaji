"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
What happened is read back from the app's own save, so a tap that only looks right does not pass.
Where the jar stands and which moon comes next is read from what the game tells a screen reader.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.dalmaji.debug"; D = 2.625; W = 1080
OUT.mkdir(parents=True, exist_ok=True)
NAMES = ["실달", "초승달", "눈썹달", "조각달", "반달", "볼록달", "배부른 달", "열나흘달", "보름달"]
TALL = 1.45
# A jar that random play has filled nearly to the brim, kept by the game itself (a unit-test run of the same rules): a few more moons bring the cloud.
FULL = "215;1;8;0;3,6876,13480;1,660,12202;8,3735,12080;2,901,13670;0,520,11032;6,8230,11043;2,9170,13670;2,1299,9931;1,660,8587;0,2538,9395;0,520,7418;2,9170,5572;7,4941,7745;5,1867,5929;5,8510,7796;3,7220,5643;0,5727,5267;1,9340,4091;2,3990,4994;3,5375,3768;3,1020,3566;2,7862,3908;1,6794,2869;1,2861,4023"

def adb(*a, raw=False):
    r = subprocess.run(["adb", *a], capture_output=True, check=True).stdout
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def night():
    """The night as the game keeps it: how many moons were let go, full moons made, the fullest tier, how often the cloud came, and the moons as (tier, x, y)."""
    m = re.search(r'name="save">([^<]*)<', save()); parts = (m[1] if m else "").split(";")
    if len(parts) < 4: return 0, 0, 0, 0, []
    return (*map(int, parts[:4]), [tuple(int(v) for v in p.split(",")) for p in parts[4:]])
def kept(name): m = re.search(rf'name="{name}" value="(\d+)"', save()); return int(m[1]) if m else 0
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def jar(xml=None):
    """Where the inside of the jar is on the screen, and the tier of the moon that falls next."""
    m = re.search(r'content-desc="달을 떨어뜨리는 병, 다음 달은 ([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    if not m: check(False, "the jar tells a screen reader where it is")
    return tuple(int(m[k]) for k in (2, 3, 4, 5)), NAMES.index(m[1])
def let(x):
    """Lets the next moon go at x, from 0 at the left wall to 1 at the right."""
    (l, t, r, b), _ = jar(); tap((l + x * (r - l), (t + b) / 2))
def start(night_=None, save_=None, seen=0):
    sh(f"am force-stop {PKG}")
    if night_:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="night" value="{night_}" /><int name="seen" value="{seen}" />' + (f'<string name="save">{save_}</string>' if save_ else "") + "</map>"
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.dalmaji.ui.MainActivity"); began = time.time()
    while "달을 떨어뜨리는 병" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1)
def weight(moons): return sum(2 ** m[0] for m in moons)

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
start()

shot("1-start")
(l, t, r, b), first = jar()
check(abs((b - t) / (r - l) - TALL) < .02 and r - l > 500, f"the jar stands {r - l} wide and {b - t} high on the screen")
check(night()[4] == [] and first in range(4), f"the jar is empty and a {NAMES[first]} hangs over it")
let(.5); check(lambda: night()[0] == 1 and len(night()[4]) == 1, "a tap let one moon go")
time.sleep(3)
tier, x, y = night()[4][0]
check(tier == first and abs(x - 5000) < 300 and y > 13000, f"it fell straight down and lies on the floor ({x / 10000:.2f}, {y / 10000:.2f})")
# Twelve moons, each let go over a moon as full as itself where one lies open, else to a side: moons meet, and nothing is lost on the way.
let_go = [first]
for k in range(12):
    _, nxt = jar(); moons = night()[4]
    same = [m for m in moons if m[0] == nxt]
    let(min(same, key=lambda m: m[2])[1] / 10000 if same else (.15, .85, .5)[k % 3]); let_go.append(nxt); time.sleep(1.6)
    if k == 6: shot("2-falling")
time.sleep(4)
dropped, full, best, swept, moons = night()
check(dropped == 13 and swept == 0, "thirteen moons were let go and no cloud came")
check(weight(moons) == sum(2 ** t for t in let_go), f"the {len(moons)} moons in the jar are worth the {len(let_go)} that were let go ({weight(moons)} for {sum(2 ** t for t in let_go)}: {[m[0] for m in moons]} from {let_go})")
check(len(moons) < 13 and best >= 1, f"moons met: the fullest that came of a meeting is a {NAMES[best]}")
start(); shot("3-met"); time.sleep(4); again = night()
check(again[:4] == (dropped, full, best, swept) and [m[0] for m in again[4]] == [m[0] for m in moons], "the night is as it was after a restart")
check(all(abs(a[1] - m[1]) < 400 and abs(a[2] - m[2]) < 400 for a, m in zip(again[4], moons)), "and the moons lie where they lay")

# Two moons a day short of full, one above the other: they meet and a full moon rises. Then two full moons: they go up as stars.
start(1, "0;0;7;0;7,5000,12420;7,5000,4000"); time.sleep(1)
check(lambda: night()[1:3] == (1, 8) and [m[0] for m in night()[4]] == [8] and kept("seen") == 1, "two moons a day short of full made a full moon, and it was counted", 12)
check("보름달 1개" in screen(), "the screen tells of one full moon"); shot("4-full")
start(1, "0;2;8;0;8,5000,12080;8,5000,3000", seen=2)
check(lambda: night()[4] == [] and night()[1] == 2, "two full moons went up as stars and left the jar empty", 12)
# A jar filled nearly to the brim: a few more moons, and the cloud takes the upper ones along.
start(1, FULL, seen=1); time.sleep(2); shot("5-brimful")
before = night(); went = 0
for k in range(40):
    if night()[3] > 0: break
    let((.2, .7, .45, .9, .1)[k % 5]); went += 1; time.sleep(1.2)
check(lambda: night()[3] >= 1, f"the cloud came after {went} more moons", 15)
shot("6-cloud"); time.sleep(5)
after = night()
check(len(after[4]) < len(before[4]) + went, f"it took moons along: {len(after[4])} lie in the jar")
check(after[1] >= before[1], "and the full moons made stay counted"); shot("7-after")
# A new night: the first tap on the button asks, the second empties the jar.
m = re.search(r'content-desc="새 밤 시작하기"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', screen()); fresh = ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2)
tap(fresh); check(kept("night") == 1 and len(night()[4]) > 0, "one tap on the button for a new night only asks")   # read quickly: the asking lapses after three seconds
tap(fresh); check(lambda: kept("night") == 2 and night()[4] == [], "a second tap started the second night with an empty jar")
check("2번째 밤" in screen() and kept("seen") >= 1, "the screen tells of the second night, and the full moons seen are kept")

for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(1, FULL, seen=1); time.sleep(1); shot(f"size-{size}")
    w, h = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .5), (.5, .5), (.2, .5)): tap((x * w, y * h))
sh("wm size reset"); time.sleep(3); start(1, FULL, seen=1)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 45 --pct-motion 45 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse")  # the monkey sometimes leaves the shade of the system open over the game
time.sleep(2); d, f, bst, s, ms = night()
check(all(0 <= m[1] <= 10000 and 0 <= m[2] <= 14500 for m in ms), f"after the monkey {len(ms)} moons lie in the jar, none outside it")
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Dalmaji:W")[-300:])
adb("install", "-r", RELEASE); sh("am start -W -n com.jeiel85.dalmaji/.ui.MainActivity"); time.sleep(4)
check("com.jeiel85.dalmaji/" in sh("dumpsys activity activities | grep topResumed"), "the shrunk release build runs"); shot("8-release")
