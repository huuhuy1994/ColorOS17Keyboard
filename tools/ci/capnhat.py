"""Thử tự cập nhật thật trên máy ảo: cài bản cũ, máy chủ giả lập phát hành bản mới, chờ app tự lên bản."""
import hashlib, http.server, json, os, re, subprocess, threading, time, shutil
PKG=os.environ["PKG"]; NEW=int(os.environ["NEW"]); A="/tmp/out/cu.apk"; B="/tmp/out/moi.apk"; VPN=os.environ.get("VPN")
T0=time.time(); hits=[]
def say(*a): print("KQ", f"[{time.time()-T0:4.0f}s]", *a, flush=True)
def adb(*a,t=120):
    try: r=subprocess.run(["adb",*a],capture_output=True,timeout=t); return (r.stdout+r.stderr).decode("utf8","replace")
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c,t=90): return adb("shell",c,t=t)
W="/tmp/web/releases"; os.makedirs(W+"/latest/download",exist_ok=True); os.makedirs(W+"/download/v9",exist_ok=True); shutil.copy(B,W+"/download/v9/moi.apk")
json.dump({"code":NEW,"name":f"thử {NEW}","tag":"v9","apk":"moi.apk","sha256":hashlib.sha256(open(B,"rb").read()).hexdigest(),"size":os.path.getsize(B),"notes":"Bản thử."},open(W+"/latest/download/update.json","w"))
class H(http.server.SimpleHTTPRequestHandler):
    def __init__(s,*a,**k): super().__init__(*a,directory="/tmp/web",**k)
    def log_message(s,f,*a): hits.append(f%a)
threading.Thread(target=http.server.ThreadingHTTPServer(("0.0.0.0",8000),H).serve_forever,daemon=True).start()
ver=lambda: (re.search(r"versionCode=(\d+)",sh(f"dumpsys package {PKG}")) or [0,0])[1]
prefs=lambda: re.sub(r"\s+"," ",sh(f"su 0 cat /data/data/{PKG}/shared_prefs/auto_update.xml"))[55:420]
say("Android", sh("getprop ro.build.version.release").strip(), "API", sh("getprop ro.build.version.sdk").strip())
for i in range(60):  # chờ máy khởi động hẳn rồi yên 25 giây
    if sh("getprop sys.boot_completed",t=20).strip()=="1" and "package:" in sh("pm list packages android",t=20): break
    time.sleep(5)
time.sleep(25)
for i in range(8):
    o=adb("install","-g",A,t=300).strip(); say(o[:420].replace("\n"," / "))
    if ver()==str(NEW-1): break
    time.sleep(15)
say("bản đang cài", ver())
for i in range(8):
    sh(f"appops set {PKG} REQUEST_INSTALL_PACKAGES allow"); g=sh(f"appops get {PKG} REQUEST_INSTALL_PACKAGES").strip()
    if "allow" in g: break
    time.sleep(4)
say("quyền cài:", g[-60:])
if VPN: sh(f"appops set {PKG} ACTIVATE_VPN allow")
def mo():
    a=(sh(f"cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {PKG}").strip().splitlines() or [""])[-1]
    return sh(f"am start -n {a}").strip().replace("\n"," ")[-160:] if "/" in a else sh(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1")[-100:]
say("nhịp hệ thống:", sh("pidof system_server").strip()); sh("logcat -G 16M"); sh("logcat -c"); say("mở:", mo()); time.sleep(20)
if VPN:
    W0,H0=map(int,re.findall(r"(\d+)x(\d+)",sh("wm size"))[-1]); d=int(re.findall(r"(\d+)",sh("wm density"))[-1])/160
    sh(f"input tap {int(W0-47*d)} {int(H0-(float(os.environ.get('NAV','24'))+10+31)*d)}"); time.sleep(10); say("VPN trước khi cập nhật:", "BẬT" if "UP" in sh("ip addr show tun0") else "TẮT")
say("sau khi mở app:", ver(), prefs()); subprocess.run("adb exec-out screencap -p > /tmp/out/truoc.png",shell=True)
sh("input keyevent 3"); time.sleep(3); sh(f"cmd jobscheduler run -f {PKG} 7301"); time.sleep(12); say("về màn hình chính, màn hình sáng:", ver(), prefs())
if os.environ.get("TAT"): sh("input keyevent 223"); time.sleep(4); sh(f"cmd jobscheduler run -f {PKG} 7302")
ok=False
for i in range(24):
    time.sleep(5)
    if ver()==str(NEW): ok=True; break
    if i in (6,14): sh(f"cmd jobscheduler run -f {PKG} 7301"); sh(f"cmd jobscheduler run -f {PKG} 7302")
say("TỰ LÊN BẢN MỚI:", "ĐẠT" if ok else "CHƯA", ver(), prefs()); say("lượt tải:", hits)
if VPN: time.sleep(12); say("VPN sau khi cập nhật:", "BẬT LẠI" if "UP" in sh("ip addr show tun0") else "TẮT")
if not ok:
    for l in sh("logcat -d -b all | grep -E 'FATAL EXCEPTION|IN SYSTEM PROCESS|Fatal signal|Abort message|WATCHDOG KILLING' | tail -8").splitlines(): print("SYS",l[:230])
    for l in sh("logcat -d | grep -iE 'PackageInstaller|AutoUpdate|"+PKG+"|JobScheduler' | tail -40").splitlines(): print("LOG",l[:220])
    say(sh("dumpsys activity activities | grep -m2 -E 'topResumed|ResumedActivity'")); subprocess.run("adb exec-out screencap -p > /tmp/out/hong.png",shell=True)
sh("input keyevent 224"); sh("wm dismiss-keyguard"); time.sleep(2); say("mở:", mo(), "| system_server:", sh("pidof system_server").strip()); time.sleep(12); say("mở lại:", "có" if sh(f"pidof {PKG}").strip() else "KHÔNG", "| văng:", "có" if "FATAL" in sh("logcat -d -b crash") else "không"); subprocess.run("adb exec-out screencap -p > /tmp/out/sau.png",shell=True)
