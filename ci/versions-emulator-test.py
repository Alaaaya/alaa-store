import subprocess, time, re, os, sys
ADB=os.path.expanduser("~/alaa-store-test/sdk/platform-tools/adb")
OUT=os.path.expanduser("~/alaa-store-test/out-versions")
os.makedirs(OUT,exist_ok=True)
def log(m): print(m,flush=True)
def sh(*a,timeout=180):
    try: return subprocess.run([ADB]+list(a),capture_output=True,text=True,timeout=timeout).stdout
    except Exception as e: log(f"adb err {a}: {e}"); return ""
def dump():
    sh("shell","uiautomator","dump","/sdcard/w.xml",timeout=60)
    return sh("shell","cat","/sdcard/w.xml",timeout=60)
def texts(x): return re.findall(r'text="([^"]+)"',x)
def tap_text(t,btn=False,tries=8):
    for i in range(tries):
        x=dump()
        if "isn't responding" in x or "not responding" in x:
            tap_text("Wait",btn=True,tries=1); time.sleep(5); continue
        best=None
        for m in re.finditer(r'<node[^>]*(?:text|content-desc)="'+re.escape(t)+r'"[^>]*>',x):
            n=m.group(0)
            if 'clickable="true"' not in n or 'enabled="true"' not in n: continue
            if btn and "Button" not in n: continue
            b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n)
            if not b: continue
            area=(int(b.group(3))-int(b.group(1)))*(int(b.group(4))-int(b.group(2)))
            if best is None or area>best[0]: best=(area,b)
        if best:
            b=best[1]; cx=(int(b.group(1))+int(b.group(3)))//2; cy=(int(b.group(2))+int(b.group(4)))//2
            sh("shell","input","tap",str(cx),str(cy)); log(f"tap '{t}' at {cx},{cy}"); return True
        time.sleep(5)
    log(f"NOT FOUND tap '{t}' texts={texts(dump())[:25]}"); return False
def wait_text(t,secs=240):
    end=time.time()+secs
    while time.time()<end:
        x=dump()
        if "isn't responding" in x:
            tap_text("Wait",btn=True,tries=1); continue
        if t in x: log(f"found '{t}'"); return True
        time.sleep(5)
    log(f"TIMEOUT waiting '{t}' texts={texts(dump())[:25]}"); return False
def shot(name):
    p=f"{OUT}/{name}"
    with open(p,"wb") as f:
        subprocess.run([ADB,"exec-out","screencap","-p"],stdout=f,timeout=120)
    log(f"screenshot {name} {os.path.getsize(p)} bytes")
def vc(pkg):
    o=sh("shell","dumpsys","package",pkg,timeout=60)
    m=re.search(r'versionCode=(\d+)',o); return int(m.group(1)) if m else None
def launch():
    sh("shell","am","force-stop","com.alaa.store"); time.sleep(2)
    sh("shell","am","start","-n","com.alaa.store/.MainActivity",timeout=90); time.sleep(8)
def confirm_install(pkg,want,secs=600):
    end=time.time()+secs
    while time.time()<end:
        if vc(pkg)==want: log(f"PASS {pkg} versionCode={want}"); return True
        x=dump()
        for t in ["INSTALL","UPDATE","Install","Update","Install anyway","تثبيت","تحديث","OK","Done"]:
            if f'text="{t}"' in x:
                tap_text(t,btn=True,tries=1); break
        time.sleep(6)
    log(f"FAIL {pkg} versionCode={vc(pkg)} want {want} texts={texts(dump())[:25]}"); return False
def focused_text():
    x=dump()
    for m in re.finditer(r'<node[^>]*focused="true"[^>]*>',x):
        t=re.search(r'(?:text|content-desc)="([^"]*)"',m.group(0))
        if t and t.group(1): return t.group(1)
    return None
def key(code,pause=3):
    sh("shell","input","keyevent",str(code)); time.sleep(pause)

fails=[]
def check(cond,label):
    log(("PASS " if cond else "FAIL ")+label)
    if not cond: fails.append(label)

log("== versions test (live catalog) ==")
# clean slate: remove universe + store, install store 1.0.0 from server file
sh("uninstall","com.venus.universe8k")
sh("uninstall","com.alaa.store")
out=sh("install","-r",os.path.expanduser("~/alaa-store/AlaaStore-1.0.0.apk"),timeout=300)
log("install 1.0.0: "+out.strip()[-100:])
check(vc("com.alaa.store")==1,"store 1.0.0 installed vc=1")
# allow unknown sources for store (API26 per-app)
sh("shell","appops","set","com.alaa.store","REQUEST_INSTALL_PACKAGES","allow")
launch()
check(wait_text("AlaaUniverse8k",300),"live catalog grid loaded")
time.sleep(5); shot("grid-1.0.0.png")
# self-update: store card is first
check(tap_text("متجر علاء"),"open store details")
check(wait_text("com.alaa.store",120),"store details shown")
check(tap_text("تحديث",btn=True),"tap update (self-update to 1.1.0)")
check(confirm_install("com.alaa.store",2,600),"self-update to 1.1.0 vc=2")
launch()
check(wait_text("AlaaUniverse8k",300),"grid after self-update")
# universe details
check(tap_text("AlaaUniverse8k"),"open universe details")
check(wait_text("com.venus.universe8k",120),"universe details shown")
check(wait_text("الإصدارات",60),"versions button visible on details")
time.sleep(3); shot("07-details-versions-button.png")
# D-pad: primary focused initially; DOWN should reach versions button
log(f"focused before DOWN: {focused_text()}")
key(20)  # DPAD_DOWN
ft=focused_text(); log(f"focused after DOWN: {ft}")
check(ft=="الإصدارات","D-pad DOWN reaches versions button")
key(23,6)  # DPAD_CENTER
check(wait_text("تجريبي",120),"versions list shows test badge")
x=dump(); tx=texts(x); log(f"versions texts={tx[:30]}")
for want in ["الإصدار 96","الإصدار 95","الإصدار 94","الإصدار 93","الإصدار 92","الإصدار 91"]:
    check(want in x,f"versions list contains {want}")
order=[tx.index(w) for w in ["الإصدار 96","الإصدار 95","الإصدار 94"] if w in tx]
check(order==sorted(order) and len(order)==3,"versions newest first")
time.sleep(3); shot("08-versions-list.png")
# back returns to details
key(4,5)  # BACK
check(wait_text("com.venus.universe8k",60),"back from versions to details")
# reopen versions, install older v94 from list
check(tap_text("الإصدارات",btn=True),"reopen versions")
check(wait_text("الإصدار 94",120),"versions list again")
check(tap_text("الإصدار 94"),"select v94")
check(confirm_install("com.venus.universe8k",94,900),"install v94 from versions list")
launch()
check(wait_text("AlaaUniverse8k",300),"grid after v94 install")
check(tap_text("AlaaUniverse8k"),"universe details after v94")
check(wait_text("تحديث",120),"update button offered (94 -> 95 stable)")
log(f"final store vc={vc('com.alaa.store')} universe vc={vc('com.venus.universe8k')}")
log("RESULT: "+("ALL PASS" if not fails else f"FAILURES {fails}"))
sys.exit(1 if fails else 0)
