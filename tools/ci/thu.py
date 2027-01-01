from drv import *
PKG="com.example.coloros17ime"
try:
    quiet()
    say(adb("install","-r","-g","/tmp/out/app.apk",timeout=300))
    time.sleep(8); ime=next((x for _ in range(6) for x in sh("ime list -a -s").split()+[time.sleep(3)] if x and PKG in x), f"{PKG}/.ColorOS17IME"); say(ime, sh(f"ime enable {ime}"), sh(f"ime set {ime}"))
    L=["Tổng quan","Giao diện","Bộ gõ","Tiện ích"]
    for mode,tag in (("yes","toi"),("no","sang")):
        sh(f"cmd uimode night {mode}"); time.sleep(1); sh(f"am force-stop {PKG}"); sh("logcat -b crash -c")
        sh(f"am start -n {PKG}/.ui.settings.SettingsActivity"); time.sleep(8 if tag=="toi" else 5)
        (shot(f"{tag}_0_hoi") or tap("Để sau",need=False)); crash("mở "+tag); shot(f"{tag}_1_tongquan")
        tap("Giao diện",True); shot(f"{tag}_2_giaodien"); scroll(900); shot(f"{tag}_3_giaodien2")
        scroll(-2500); tap("Độ trong",True,wait=1.3); shot(f"{tag}_3b_dotrong"); tap("Độ trong",True,wait=1); tap("Kính sáng" if tag=="toi" else "Kính tối",True,wait=2); shot(f"{tag}_3c_doinen"); tap("Tự động",True,wait=1.5); crash("giao diện")
        tap("Bộ gõ",True); shot(f"{tag}_4_bogo"); tap("Tiếng Việt",True,wait=1.3); tap("Mặt phím",True,wait=1.3); shot(f"{tag}_4b_mo"); tap("Tiện ích",True); tap("Tự cập nhật",True,wait=1.3); shot(f"{tag}_5_tienich"); crash("tab"); tap("Tự cập nhật",True,wait=1)
        tap("Tổng quan",True); scroll(300); dock_demo(L,f"{tag}_dock")
        tap("Tổng quan",True); sh("input keyevent 4") if False else None
        n=next((x for x in nodes() if x.get("class","").endswith("EditText")),None)
        if n is None: scroll(700); n=next((x for x in nodes() if x.get("class","").endswith("EditText")),None)
        if n is not None:
            sh(f"ime enable {ime}"); say(sh(f"ime set {ime}")); time.sleep(2)
            x,y=center(n); sh(f"input tap {x} {y}"); time.sleep(4); shot(f"{tag}_6_banphim"); crash("bàn phím")
            w,h=size(); sh(f"input motionevent DOWN {w*45//100} {h*76//100}"); shot(f"{tag}_7_giuphim",0.25); time.sleep(.6); shot(f"{tag}_8_giulau",0); sh(f"input motionevent UP {w*45//100} {h*76//100}")
            vis=[x for x in nodes() if x.get("content-desc","")=="Giao diện"]; say("dock khi gõ:", "ẩn" if not vis else "CÒN HIỆN"); 
            if vis: bad("dock không ẩn khi gõ")
            sh("input keyevent 4"); time.sleep(1)
        else: bad("không thấy ô nhập")
except Exception: bad(traceback.format_exc())
finish()
