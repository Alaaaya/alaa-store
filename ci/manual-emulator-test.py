import subprocess, time, re, os, sys, shutil
ADB=os.path.expanduser("~/alaa-store-test/sdk/platform-tools/adb")
OUT=os.path.expanduser("~/alaa-store-test/ci/out")
os.makedirs(OUT+"/screenshots",exist_ok=True)
LOG=open(OUT+"/manual-test-log.txt","a")
def log(m): print(m,flush=True); LOG.write(m+"\n"); LOG.flush()
def sh(*a,timeout=120):
    try: return subprocess.run([ADB]+list(a),capture_output=True,text=True,timeout=timeout).stdout
    except Exception as e: return ""
def dump():
    sh("shell","uiautomator","dump","/sdcard/w.xml",timeout=60)
    return sh("shell","cat","/sdcard/w.xml",timeout=60)
def texts(x): return re.findall(r'text="([^"]+)"',x)
def tap_text(t,btn=False,tries=6):
    for i in range(tries):
        x=dump()
        if "isn't responding" in x or "not responding" in x:
            m=re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',x)
            if m: sh("shell","input","tap",str((int(m.group(1))+int(m.group(3)))//2),str((int(m.group(2))+int(m.group(4)))//2)); time.sleep(5); continue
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
    log(f"NOT FOUND tap '{t}' texts={texts(dump())[:20]}"); return False
def wait_text(t,secs=180):
    end=time.time()+secs
    while time.time()<end:
        x=dump()
        if "isn't responding" in x:
            tap_text("Wait",btn=True,tries=1); continue
        if t in x: log(f"found '{t}'"); return True
        time.sleep(5)
    log(f"TIMEOUT waiting '{t}' texts={texts(dump())[:20]}"); return False
def shot(name):
    p=f"{OUT}/screenshots/{name}"
    with open(p,"wb") as f:
        subprocess.run([ADB,"exec-out","screencap","-p"],stdout=f,timeout=120)
    log(f"screenshot {name} {os.path.getsize(p)} bytes")
def vc(pkg):
    o=sh("shell","dumpsys","package",pkg,timeout=60)
    m=re.search(r'versionCode=(\d+)',o); return int(m.group(1)) if m else None
def launch():
    sh("shell","am","force-stop","com.alaa.store"); time.sleep(2)
    sh("shell","am","start","-n","com.alaa.store/.MainActivity",timeout=90); time.sleep(8)
def swap(cat):
    shutil.copy(os.path.expanduser(f"~/alaa-store-test/ci/serve/{cat}"),
                os.path.expanduser("~/alaa-store-test/ci/serve/catalog.json"))
    log(f"catalog -> {cat}")
def confirm_install(pkg,want,secs=300):
    end=time.time()+secs
    while time.time()<end:
        if vc(pkg)==want: log(f"PASS {pkg} versionCode={want}"); return True
        x=dump()
        for t in ["INSTALL","UPDATE","Install","Update","Install anyway","تثبيت","تحديث","OK","Done"]:
            if f'text="{t}"' in x:
                # only tap in installer package context or generic confirm
                tap_text(t,btn=True,tries=1); break
        time.sleep(6)
    log(f"FAIL {pkg} versionCode={vc(pkg)} want {want} texts={texts(dump())[:20]}"); return False

log("== manual test ==")
# phase1
swap("catalog-phase1.json") if os.path.exists(os.path.expanduser("~/alaa-store-test/ci/serve/catalog-phase1.json")) else None
launch(); wait_text("تطبيق الاختبار"); time.sleep(10); shot("01-grid.png")
sh("shell","input","keyevent","20"); time.sleep(3)
sh("shell","input","keyevent","22"); time.sleep(3); shot("01b-dpad-right.png")
sh("shell","input","keyevent","23"); time.sleep(5)
if not wait_text("com.alaa.testapp",60):
    tap_text("تطبيق الاختبار"); wait_text("com.alaa.testapp",60)
shot("02-details.png")
tap_text("تثبيت",btn=True); time.sleep(5)
confirm_install("com.alaa.testapp",1); shot("02b-installed.png")
# phase2 update
swap("catalog-phase2.json"); launch(); wait_text("تطبيق الاختبار")
tap_text("تطبيق الاختبار"); wait_text("com.alaa.testapp",90); shot("03-update.png")
tap_text("تحديث",btn=True); time.sleep(5)
confirm_install("com.alaa.testapp",2); shot("03b-updated.png")
# bad sha
swap("catalog-badsha.json"); launch(); wait_text("تطبيق الاختبار")
tap_text("تطبيق الاختبار"); wait_text("com.alaa.testapp",90)
tap_text("تحديث",btn=True)
ok=wait_text("SHA-256",240); shot("04-badsha.png")
log(f"{'PASS' if ok and vc('com.alaa.testapp')==2 else 'FAIL'} bad-sha rejected, testapp vc={vc('com.alaa.testapp')}")
tap_text("تمام",btn=True,tries=3)
# self update
swap("catalog-selfupdate.json"); launch(); wait_text("متجر علاء")
tap_text("متجر علاء"); wait_text("com.alaa.store",90); shot("05a-self-details.png")
tap_text("تحديث",btn=True); time.sleep(5)
confirm_install("com.alaa.store",2)
launch(); wait_text("متجر علاء",120); shot("05-selfupdate.png")
log(f"final store vc={vc('com.alaa.store')} testapp vc={vc('com.alaa.testapp')}")
log("== manual test done ==")
