from drv import *
import threading, http.server, pathlib
PKG="com.example.coloros17ime"; D=2.625
PAGE="""<!doctype html><meta charset=utf8><meta name=viewport content="width=device-width,initial-scale=1"><title>t</title>
<style>body{margin:0;font:17px sans-serif;background:BG;color:FG}input{font-size:18px;margin:10px;padding:10px;width:88%}.b{padding:10px 16px;margin:8px;border-radius:18px;display:inline-block}
.m{background:#2f7bff;color:#fff;float:right;clear:both}.y{background:#8883;float:left;clear:both}.p{clear:both;height:190px;margin:8px;border-radius:18px;background:radial-gradient(circle at 60% 60%,#fff3c4 0 8%,transparent 20%),linear-gradient(#3a2c78,#d8577a,#ffb45e)}</style>
<input id=i autofocus placeholder="Nhập tin nhắn">""" + "".join(f'<div class="b {"m" if i%2 else "y"}">Tin nhắn số {i}: tối nay đi ăn bún chả nhé</div>'+('<div class=p></div>' if i%4==2 else '') for i in range(1,24))
r=pathlib.Path("/tmp/web"); r.mkdir(exist_ok=True)
(r/"toi.html").write_text(PAGE.replace("BG","#101319").replace("FG","#fff")); (r/"sang.html").write_text(PAGE.replace("BG","#fff").replace("FG","#111"))
class H(http.server.SimpleHTTPRequestHandler):
    def __init__(s,*a,**k): super().__init__(*a,directory="/tmp/web",**k)
    def log_message(s,*a): pass
threading.Thread(target=http.server.ThreadingHTTPServer(("0.0.0.0",8123),H).serve_forever,daemon=True).start()
def page(t):
    sh(f"am start -n {PKG}/.Thu --ez toi {'true' if t=='toi' else 'false'}"); time.sleep(5)
def focus():
    n=next((x for x in nodes() if x.get("class","").endswith("EditText")),None); x,y=center(n) if n is not None else (400,150); sh(f"input tap {x} {y}"); time.sleep(3.5)
def tool(desc):
    n=find(desc,True)
    if n is None:
        a=find("Emoji",True)
        if a is None: bad("không thấy thanh công cụ"); return False
        x,y=center(a); sh(f"input swipe 700 {y} 200 {y} 400"); time.sleep(1.2); n=find(desc,True)
    if n is None: bad(f"thanh công cụ thiếu {desc}"); return False
    x,y=center(n); sh(f"input tap {x} {y}"); time.sleep(1.6); return True
def drag(name,a,b,ms=900):
    n=find(name,True)
    if n is None: bad(f"không thấy thanh {name}"); return
    x0,y0,x1,y1=box(n); w=x1-x0; y=(y0+y1)//2; sh(f"input swipe {int(x0+w*a)} {y} {int(x0+w*b)} {y} {ms}"); time.sleep(1.2)
def prefs(): return sh(f"cat /data/user_de/0/{PKG}/shared_prefs/coloros17_ime_prefs_stable.xml")
def val(k):
    m=re.search(rf'name="{k}" value="(\d+)"',prefs()); return int(m[1]) if m else None
try:
    quiet()
    say(adb("install","-r","-g","/tmp/out/app.apk",timeout=300)); time.sleep(8); ime=f"{PKG}/.ColorOS17IME"
    say(sh(f"ime enable {ime}"),sh(f"ime set {ime}")); sh("settings put secure show_ime_with_hard_keyboard 1")
    sh("echo 'chrome --disable-fre --no-default-browser-check --no-first-run --force-renderer-accessibility' > /data/local/tmp/chrome-command-line"); sh("am set-debug-app --persistent com.android.chrome")
    say("trình duyệt:", sh("pm list packages | grep -iE 'chrome|htmlviewer|browser'"))
    def like_user(on):
        sh(f"am force-stop {PKG}"); f=f"/data/user_de/0/{PKG}/shared_prefs/coloros17_ime_prefs_stable.xml"
        x="<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name=\"_migrated_to_stable\" value=\"true\" />"+('<int name="key_style" value="2" /><int name="key_font_style" value="1" /><int name="accent_preset_index" value="0" /><boolean name="show_sub_hints" value="false" /><int name="panel_opacity_pct" value="50" /><int name="glass_blur_radius" value="45" />' if on else '')+"</map>"
        open("/tmp/p.xml","w").write(x); adb("push","/tmp/p.xml","/data/local/tmp/p.xml"); o=sh(f"stat -c %u:%g /data/user_de/0/{PKG}").strip()
        sh(f"mkdir -p /data/user_de/0/{PKG}/shared_prefs; cp /data/local/tmp/p.xml {f}; chown -R {o} /data/user_de/0/{PKG}/shared_prefs; restorecon -R /data/user_de/0/{PKG}"); time.sleep(3)
        say(sh(f"ime enable {ime}"),sh(f"ime set {ime}"))
    for mode,t in (("yes","toi"),("no","sang")):
        like_user(t=="toi")
        sh(f"cmd uimode night {mode}"); time.sleep(1); sh("logcat -b crash -c")
        page(t); focus(); time.sleep(6); shot(f"{t}_1_macdinh"); crash("mở bàn phím")
        say("blur máy:", re.findall(r'last_ime_hw_blur_active" value="(\w+)"',prefs()))
        x,y=int(200*D),int(731*D); sh(f"input motionevent DOWN {x} {y}"); shot(f"{t}_2_giuphim",0.15); sh(f"input motionevent UP {x} {y}"); time.sleep(.5)
        sh("input keyevent 67")
        if tool("Độ mờ và độ trong"):
            shot(f"{t}_3_bangkinh")
            sh(f"dumpsys gfxinfo {PKG} reset"); drag("Độ mờ",.40,.05,1500); say("Độ mờ →",val("glass_blur_pct")); v=val("glass_blur_pct"); (v is not None and v<12) or bad(f"kéo Độ mờ không ăn: {v}")
            say(re.findall(r"(Total frames rendered: \d+|Janky frames: [^\n]+|\d+th percentile: \d+ms)",sh(f"dumpsys gfxinfo {PKG}"))[:6]); shot(f"{t}_4_mo5")
            drag("Độ mờ",.05,.95); shot(f"{t}_5_mo95"); drag("Độ mờ",.95,.40); drag("Độ trong",.60,.95); shot(f"{t}_6_trong95"); say("Độ trong →",val("glass_clarity_pct"))
            drag("Độ trong",.95,.10); shot(f"{t}_7_trong10"); tap("Xong",True); shot(f"{t}_8_phim_trong10"); tool("Độ mờ và độ trong")
            tap("Về mặc định",True); say("sau khi về mặc định:",val("glass_blur_pct"),val("glass_clarity_pct")); shot(f"{t}_9_macdinh"); tap("Xong",True)
            crash("bảng kính")
        sh("input swipe 200 1555 800 1555 300"); time.sleep(1)
        for desc,name in (("Emoji","a_emoji"),("Bộ nhớ tạm","b_bonho"),("AI chỉnh câu","c_ai"),("Sửa văn bản","d_sua")):
            if tool(desc): shot(f"{t}_{name}"); tap("ABC",True); crash(desc)
        for c in ((303,679),(345,679),(0,0)):
            if c[0]: sh(f"input tap {int(c[0]*D)} {int(c[1]*D)}"); time.sleep(.2)
        time.sleep(1); shot(f"{t}_e_goiy")
        if t=="toi":
            # Tiết kiệm pin: máy tắt làm mờ, nền phải thành đặc rồi trong lại
            sh("cmd battery unplug"); sh("settings put global low_power 1"); time.sleep(4); shot("toi_f_tietkiempin"); say("tiết kiệm pin:", re.findall(r'last_ime_hw_blur_active" value="(\w+)"',prefs()))
            if tool("Độ mờ và độ trong"): shot("toi_g_tietkiempin_bang"); tap("Xong",True)
            sh("settings put global low_power 0"); sh("cmd battery reset"); time.sleep(4); shot("toi_h_trolai"); crash("tiết kiệm pin")
            sh("settings put system accelerometer_rotation 0"); sh("settings put system user_rotation 1"); time.sleep(4); focus(); shot("toi_i_ngang",3)
            if tool("Độ mờ và độ trong"): shot("toi_j_ngang_bang"); tap("Xong",True)
            sh("settings put system user_rotation 0"); time.sleep(3); crash("xoay ngang")
        # Nút Thêm mở đúng ô trong cài đặt
        if tool("Độ mờ và độ trong"): tap("Thêm",True,wait=7); tap("Để sau",need=False,wait=2); shot(f"{t}_k_caidat"); crash("mở cài đặt")
        n=find("sb_glass_blur")
        if n is None: bad("nút Thêm không mở ô Độ mờ, độ trong")
        else:
            a=box(n); y=(a[1]+a[3])//2; w=a[2]-a[0]; sh(f"input swipe {int(a[0]+w*.42)} {y} {int(a[0]+w*.08)} {y} 700"); shot(f"{t}_l_caidat_mo"); say("cài đặt Độ mờ →",val("glass_blur_pct"))
            n=find("sb_panel_opacity") or n; a=box(n); y=(a[1]+a[3])//2; sh(f"input swipe {int(a[0]+w*.6)} {y} {int(a[0]+w*.95)} {y} 700"); shot(f"{t}_m_caidat_trong"); say("cài đặt Độ trong →",val("glass_clarity_pct"))
            shot(f"{t}_m2"); scroll(700); tap("btn_glass_reset"); shot(f"{t}_n_caidat_goc"); say("gốc:",val("glass_blur_pct"),val("glass_clarity_pct")); crash("cài đặt")
        sh("input keyevent 4"); time.sleep(1)
except Exception: bad(traceback.format_exc())
finish()
