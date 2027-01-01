from drv import *
PKG="com.example.coloros17ime"
def val(k):
    m=re.search(rf'name="{k}" value="(\d+)"',sh(f"cat /data/user_de/0/{PKG}/shared_prefs/coloros17_ime_prefs_stable.xml")); return int(m[1]) if m else None
try:
    quiet(); say(adb("install","-r","-g","/tmp/out/app.apk",timeout=300)); time.sleep(6); sh("cmd uimode night yes")
    sh(f"am start -n {PKG}/.ui.settings.SettingsActivity --ez extra_open_glass true"); time.sleep(12); tap("Để sau",need=False,wait=3); shot("1")
    for i,(idn,key,a,b,lo,hi) in enumerate((("sb_panel_opacity","glass_clarity_pct",.6,.93,80,100),("sb_key_opacity","key_clarity_pct",.46,.1,0,22),("sb_glass_blur","glass_blur_pct",.42,.8,65,95))):
        n=find(idn)
        if n is None: bad("không thấy "+idn); continue
        q=box(n); y=(q[1]+q[3])//2; w=q[2]-q[0]; sh(f"input swipe {int(q[0]+w*a)} {y} {int(q[0]+w*b)} {y} 900"); time.sleep(12); shot(f"{i+2}"); v=val(key); say(idn,"→",v)
        if v is None or not lo<=v<=hi: bad(f"{idn} sai: {v}")
    tap("btn_glass_reset",wait=6); say("gốc:",[val(k) for k in ("glass_blur_pct","glass_clarity_pct","key_clarity_pct")]); shot("5"); crash("cài đặt")
    idle_frames(PKG,"Giao diện")
except Exception: bad(traceback.format_exc())
finish()
