"""Thử lần cuối: cài bản cũ cùng khóa, để app tự lên bản đang phát hành thật trên GitHub."""
import json, os, re, subprocess, time, urllib.request
PKG,REPO=os.environ["PKG"],os.environ["REPO"]; T0=time.time()
NEW=json.load(urllib.request.urlopen(f"https://github.com/huuhuy1994/{REPO}/releases/latest/download/update.json"))["code"]
def say(*a): print("KQ", f"[{time.time()-T0:4.0f}s]", *a, flush=True)
def adb(*a,t=120):
    try: r=subprocess.run(["adb",*a],capture_output=True,timeout=t); return (r.stdout+r.stderr).decode("utf8","replace")
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c,t=90): return adb("shell",c,t=t)
ver=lambda: int((re.search(r"versionCode=(\d+)",sh(f"dumpsys package {PKG}")) or [0,0])[1])
say("Android", sh("getprop ro.build.version.release").strip(), "bản phát hành", NEW); time.sleep(25)
for i in range(5):
    o=adb("install","-g","/tmp/out/cu.apk",t=300).strip()
    if ver(): break
    say(o[:300]); time.sleep(12)
old=ver(); say("bản cũ vừa cài", old)
sh(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow"); a=sh(f"cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {PKG}").strip().splitlines()[-1]
sh("logcat -c"); sh(f"am start -n {a}"); time.sleep(40); sh("input keyevent 3"); time.sleep(3)
if os.environ.get("TAT"): sh("input keyevent 223")
ok=False
for i in range(40):
    sh(f"cmd jobscheduler run -f {PKG} {7301 + i%2}"); time.sleep(6)
    if ver()==NEW: ok=True; break
say("TỰ LÊN BẢN PHÁT HÀNH THẬT:", "ĐẠT" if ok else "CHƯA", old, "->", ver())
if not ok: say(sh(f"su 0 cat /data/data/{PKG}/shared_prefs/auto_update.xml")[:600].replace("\n"," "))
sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(2); sh(f"am start -n {a}"); time.sleep(12); say("mở lại:", "có" if sh(f"pidof {PKG}").strip() else "KHÔNG", "| văng:", "có" if PKG in sh("logcat -d -b crash") else "không")
