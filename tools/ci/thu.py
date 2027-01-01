from drv import *
PKG="com.example.coloros17ime"
D=2.625
ROW={"q":679,"a":731,"z":783}
def pos(c):
    """Tọa độ dp của từng phím, tính đúng theo KeyboardMetrics với cài đặt gốc."""
    if c==" ": return 202,843
    if c=="<": return 375,783
    if c==".": return 5+5+56.3+5+38.9+5+174.8+5+19,843
    for r,x0,p in (("qwertyuiop",27.3,39.6),("asdfghjkl",42,40.9),("zxcvbnm",84.8,40.24)):
        if c in r: return x0+p*r.index(c), ROW[r[0]]
def typ(t,wait=0.12):
    for c in t:
        x,y=pos(c); sh(f"input tap {int(x*D)} {int(y*D)}"); time.sleep(wait)
try:
    quiet()
    say(adb("install","-r","-g","/tmp/out/app.apk",timeout=300))
    time.sleep(8); ime=next((x for _ in range(6) for x in sh("ime list -a -s").split()+[time.sleep(3)] if x and PKG in x), f"{PKG}/.ColorOS17IME"); say(ime, sh(f"ime enable {ime}"), sh(f"ime set {ime}"))
    sh("settings put secure show_ime_with_hard_keyboard 1")
    L=["Tổng quan","Giao diện","Bộ gõ","Tiện ích"]
    w,h=size()
    for mode,tag in (("yes","toi"),("no","sang")):
        sh(f"cmd uimode night {mode}"); time.sleep(1); sh(f"am force-stop {PKG}"); sh("logcat -b crash -c")
        sh(f"am start -n {PKG}/.ui.settings.SettingsActivity"); time.sleep(8 if tag=="toi" else 5)
        tap("Để sau",need=False); crash("mở "+tag); shot(f"{tag}_1_tongquan")
        tap("Giao diện",True); shot(f"{tag}_2_giaodien"); scroll(900); shot(f"{tag}_3_giaodien2")
        scroll(-2500)
        if tag=="toi":
            tap("Phím rời",True,wait=1.5); shot("toi_2b_phimroi"); tap("Viền mảnh",True,wait=1.5); shot("toi_2c_vienmanh"); tap("Liền khối",True,wait=1.2)
        tap("Độ mờ, độ trong",True,wait=3)
        n=find("sb_panel_opacity")
        if n is None: scroll(500,3); n=find("sb_panel_opacity")
        if n is None: bad("không thấy thanh Độ trong")
        else:
            q=box(n); y=(q[1]+q[3])//2; w0=q[2]-q[0]; sh(f"input swipe {int(q[0]+w0*.6)} {y} {int(q[0]+w0*.93)} {y} 700"); time.sleep(6); shot(f"{tag}_3b_dotrong")
            v=re.search(r'glass_clarity_pct" value="(\d+)"',sh(f"cat /data/user_de/0/{PKG}/shared_prefs/coloros17_ime_prefs_stable.xml")); say("Độ trong trong cài đặt →",v and v[1]); (v and int(v[1])>80) or bad("kéo Độ trong trong cài đặt không ăn")
            n=find("btn_glass_reset") or (scroll(300,3) or find("btn_glass_reset")); x,y=center(n); sh(f"input tap {x} {y}"); time.sleep(3)
        scroll(-2500); tap("Độ mờ, độ trong",True,wait=1); crash("giao diện")
        tap("Bộ gõ",True); shot(f"{tag}_4_bogo"); tap("Tiếng Việt",True,wait=1.3); shot(f"{tag}_4b_mo"); tap("Tiện ích",True); tap("AI và dịch",True,wait=1.3); shot(f"{tag}_5_tienich"); crash("tab"); tap("AI và dịch",True,wait=1)
        tap("Tổng quan",True); scroll(300); dock_demo(L,f"{tag}_dock")
        tap("Tổng quan",True)
        n=next((x for x in nodes() if x.get("class","").endswith("EditText")),None)
        if n is None: bad("không thấy ô nhập"); continue
        sh(f"ime enable {ime}"); say(sh(f"ime set {ime}")); time.sleep(2)
        x,y=center(n); sh(f"input tap {x} {y}"); time.sleep(4); shot(f"{tag}_6_banphim"); crash("bàn phím")
        x,y=pos("e"); a,b=int(x*D),int(y*D); sh(f"input motionevent DOWN {a} {b}"); shot(f"{tag}_7_giuphim",0.1); time.sleep(.6); shot(f"{tag}_8_giulau",0); sh(f"input motionevent UP {a} {b}")
        crash("giữ phím")
        for desc,name in (("Emoji","9_emoji"),("Bộ nhớ tạm","a_bonho"),("Dịch nhanh","b_dich"),("AI chỉnh câu","c_ai"),("Sửa văn bản","d_sua")):
            n=find(desc,True)
            if n is None: bad(f"thanh công cụ thiếu {desc}"); continue
            a,b=center(n); sh(f"input tap {a} {b}"); time.sleep(2.2); shot(f"{tag}_{name}"); crash(desc); n=find(desc,True) or n; a,b=center(n); sh(f"input tap {a} {b}"); time.sleep(1)
        pos_del=pos('<'); a,b=int(pos_del[0]*D),int(pos_del[1]*D); [sh(f'input tap {a} {b}') for _ in range(4)]; time.sleep(.5)
        typ("toi nay an com o nha "); time.sleep(1.2); shot(f"{tag}_e_cacau"); crash("gõ không dấu")
        n=find("✦ ")
        if n is None: bad("không thấy gợi ý cả câu")
        else:
            a,b=center(n); sh(f"input tap {a} {b}"); time.sleep(1); shot(f"{tag}_f_cacau2")
            t=next((x.get("text","") for x in nodes() if x.get("class","").endswith("EditText")),""); say("ô nhập:",t); ("Tối nay ăn cơm ở nhà" in t) or bad("thay cả câu sai: "+t)
        n=find("AI chỉnh câu",True); a,b=center(n); sh(f"input tap {a} {b}"); time.sleep(2); tap("Lịch sự",True,wait=1.5); shot(f"{tag}_g_ailichsu"); tap("Dài hơn",True,wait=1.5); shot(f"{tag}_h_aidaihon"); crash("AI"); tap("ABC",True)
        n=find("Dịch nhanh",True); a,b=center(n); sh(f"input tap {a} {b}"); time.sleep(4); shot(f"{tag}_i_dich"); crash("dịch"); tap("ABC",True)
        typ("xin chao",0.05); time.sleep(.6); shot(f"{tag}_j_goiy")
        x,y=pos("h"); sh(f"input motionevent DOWN {int(x*D)} {int(y*D)}"); shot(f"{tag}_k_giot",0.0); sh(f"input motionevent UP {int(x*D)} {int(y*D)}")
        x,y=pos("z"); sh(f"input tap {int(33*D)} {int(843*D)}"); time.sleep(1); shot(f"{tag}_l_kyhieu"); sh(f"input tap {int(33*D)} {int(843*D)}"); crash("ký hiệu")
        sh("input keyevent 4"); time.sleep(1)
    # xoay ngang
    n=next((x for x in nodes() if x.get('class','').endswith('EditText')),None)
    if n is not None: x,y=center(n); sh(f'input tap {x} {y}'); time.sleep(2)
    sh("settings put system accelerometer_rotation 0"); sh("settings put system user_rotation 1"); time.sleep(3); shot("ngang_banphim"); crash("xoay ngang"); sh("settings put system user_rotation 0")
except Exception: bad(traceback.format_exc())
finish()
