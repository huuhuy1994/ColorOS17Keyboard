"""Thư viện điều khiển máy ảo để chụp thử giao diện dock kính (tạm thời, không thuộc ứng dụng)."""
import re, subprocess, sys, time, os, traceback
import xml.etree.ElementTree as ET
from PIL import Image

OUT = os.environ.get("OUT", "/tmp/out"); os.makedirs(OUT, exist_ok=True)
T0 = time.time(); problems = []
logf = open(f"{OUT}/thu.log", "a")

def say(*a):
    t = f"[{time.time()-T0:5.0f}s]"; print(t, *a, flush=True); print(t, *a, file=logf, flush=True)
def bad(t): problems.append(t); say("LỖI:", t)
def adb(*a, timeout=90):
    try:
        r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout); return (r.stdout + r.stderr).decode("utf8", "replace")
    except subprocess.TimeoutExpired: say("timeout", a); return ""
def sh(cmd, timeout=90): return adb("shell", cmd, timeout=timeout)
# Launcher của máy ảo hay treo lúc mới khởi động; ẩn hộp thoại hệ thống để không che ứng dụng cần thử
def quiet():
    for i in range(60):
        if sh("getprop sys.boot_completed").strip()=="1": break
        time.sleep(2)
    sh("settings put global hide_error_dialogs 1"); sh("am force-stop com.google.android.apps.nexuslauncher"); time.sleep(8)
def shot(name, wait=0.8, crop=None):
    time.sleep(wait)
    raw = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout
    try:
        open("/tmp/s.png", "wb").write(raw); im = Image.open("/tmp/s.png").convert("RGB")
        if crop: im = im.crop((0, int(im.height*crop[0]), im.width, int(im.height*crop[1])))
        else: im = im.resize((im.width*2//3, im.height*2//3), Image.LANCZOS)
        im.save(f"{OUT}/{name}.jpg", quality=90)
    except Exception as e: say("không chụp được", name, repr(e))
def nodes():
    for _ in range(7):
        sh("rm -f /sdcard/u.xml; uiautomator dump --windows /sdcard/u.xml")
        x = subprocess.run(["adb", "exec-out", "cat", "/sdcard/u.xml"], capture_output=True, timeout=60).stdout.decode("utf8", "replace")
        try: ns = list(ET.fromstring(x[x.index("<?xml"):]).iter("node"))
        except Exception: time.sleep(1); continue
        if any("t responding" in n.get("text", "") for n in ns):
            t = next(n.get("text") for n in ns if "t responding" in n.get("text", "")); say("hộp lỗi hệ thống:", t)
            c = next((n for n in ns if n.get("text") in ("Close app", "Wait")), None)
            if c is not None: x0, y0 = center(c); sh(f"input tap {x0} {y0}"); time.sleep(1.5)
            continue
        # Cửa sổ ứng dụng chưa kịp trả lời thì bản chụp chỉ có thanh hệ thống và bàn phím: chụp lại
        app = [n for n in ns if not any(k in n.get("package", "") for k in ("systemui", "inputmethod", "nexuslauncher"))]
        if app or _ == 6: return app + [n for n in ns if "inputmethod" not in n.get("package", "") and n not in app]
        time.sleep(1)
    return []
def idle_frames(pkg, where):
    """Để yên 3 giây: màn hình đứng yên thì không được vẽ liên tục."""
    sh(f"dumpsys gfxinfo {pkg} reset"); time.sleep(3)
    m = re.search(r"Total frames rendered: (\d+)", sh(f"dumpsys gfxinfo {pkg}")); k = int(m[1]) if m else -1
    say(f"khung hình lúc yên ({where}): {k}")
    if k > 45: bad(f"vẽ liên tục lúc yên ở {where}: {k} khung trong 3 giây")
def box(n): return list(map(int, re.findall(r"-?\d+", n.get("bounds"))))
def center(n): a = box(n); return (a[0]+a[2])//2, (a[1]+a[3])//2
def find(text, exact=False, ns=None):
    for n in ns or nodes():
        for v in (n.get("text", ""), n.get("content-desc", ""), n.get("resource-id", "").split("/")[-1]):
            if v and (v == text if exact else text.lower() in v.lower()): return n
def tap(text, exact=False, wait=1.3, need=True, long=False):
    n = find(text, exact)
    if n is None:
        if need: bad(f"không thấy '{text}'")
        return False
    x, y = center(n); sh(f"input swipe {x} {y} {x} {y} 800" if long else f"input tap {x} {y}"); time.sleep(wait); return True
def size():
    m = re.findall(r"(\d+)x(\d+)", sh("wm size")); return tuple(map(int, m[-1]))
SWIPE = 350
def scroll(dy=700, wait=1.0):
    w, h = size(); sh(f"input swipe {w//2} {h*6//10} {w//2} {h*6//10-dy} {SWIPE}"); time.sleep(wait)
def crash(where):
    x = sh("logcat -d -b crash -v brief")
    if "FATAL" in x or "Fatal signal" in x:
        bad(f"văng ở {where}"); say(x[-3500:]); sh("logcat -b crash -c")
def dock_demo(labels, prefix, crop=(0.80, 1.0)):
    """Chụp dock lúc yên, lúc nhấn giữ, lúc kéo giữa hai mục, và lúc thả."""
    ns = nodes(); pts = []
    for l in labels:
        c = [n for n in ns if n.get("content-desc", "") == l and n.get("clickable") == "true"]
        if not c: bad(f"dock thiếu mục {l}"); return
        pts.append(center(c[-1]))
    shot(prefix+"_a_yen", 0.5, crop)
    x0, y = pts[0]; x1 = pts[1][0]
    sh(f"input motionevent DOWN {x0} {y}"); shot(prefix+"_b_giu", 0.7, crop)
    mid = (x0 + x1)//2
    for i in range(1, 6): sh(f"input motionevent MOVE {x0+(mid-x0)*i//5} {y}")
    shot(prefix+"_c_keo", 0.7, crop)
    sh(f"input motionevent MOVE {pts[-1][0]} {y}"); shot(prefix+"_d_keo_cuoi", 0.0, crop)
    sh(f"input motionevent UP {pts[-1][0]} {y}"); shot(prefix+"_e_tha", 1.2, crop)
    n = [n for n in nodes() if n.get("content-desc", "") == labels[-1] and n.get("clickable") == "true"]
    if not n or n[-1].get("selected") != "true": bad("kéo tới mục cuối nhưng không được chọn")
    else: say("ĐẠT: kéo dock chọn đúng mục cuối")
adb("root"); time.sleep(2); adb("wait-for-device"); adb("logcat", "-G", "16M"); sh("settings put secure anr_show_background 0")
def finish():
    a = sh("ls /data/anr").split()
    for f in a[:6]:
        t = sh(f"cat /data/anr/{f}"); m = re.search(r"Cmd line: (\S+)", t); say("ANR", f, m and m.group(1))
        if not (m and re.match(r"com\.(example|linguaflow|soluna|huuhuy)", m.group(1))): continue
        i = t.find('"main" prio'); say(t[:400]); say(t[i:i+2600]); j = t.find('"RenderThread"'); say(t[j:j+4200] if j > 0 else 'không có RenderThread'); k = t.find('CPU usage'); say(t[k:k+1500])
    say("PROBLEMS:", problems or "không có")
    open(f"{OUT}/logcat.txt", "w").write(adb("logcat", "-d")[-300000:])
