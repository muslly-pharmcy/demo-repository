"""QA only: exact known APK copies re-signed with one disposable key; no user data."""
import re, subprocess, sys, time, xml.etree.ElementTree as ET

APP="com.musaly.secretary.voice"
def adb(*args):
    return subprocess.check_output(["adb","-s","emulator-5554",*args],timeout=50).decode("utf-8").strip()
def nodes():
    adb("shell","uiautomator","dump","/sdcard/window.xml")
    return list(ET.fromstring(adb("exec-out","cat","/sdcard/window.xml")).iter("node"))
def norm(x): return " ".join(x.split())
def find(text, contains=False, timeout=25):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        ns=nodes()
        for n in ns:
            vals=[norm(n.get(k,"")) for k in ("text","content-desc")]
            if any((norm(text) in v if contains else norm(text)==v) for v in vals):
                bounds=n.get("bounds","")
                if bounds and n.get("enabled")=="true": return n
        time.sleep(1)
    raise RuntimeError("Missing UI label: "+text+"; visible "+str([n.get("text","")[:100] for n in ns if n.get("text")]))
def tap(text,contains=False):
    n=find(text,contains);x,y,r,b=map(int,re.findall(r"\d+",n.get("bounds")))
    adb("shell","input","tap",str((x+r)//2),str((y+b)//2));time.sleep(.6)
def launch():
    adb("shell","am","start","-W","-n",APP+"/com.musaly.secretary.MainActivity")
def has_profile(number):
    find("Qwen3-"+number,True)

old,new=sys.argv[1:]
adb("shell","svc","wifi","disable")
adb("shell","svc","data","disable")
adb("shell","wm","size","1080x3200")
adb("shell","wm","density","280")
assert "Success" in adb("install",old)
adb("shell","run-as",APP,"mkdir","-p","shared_prefs")
def pref(path, value):
    subprocess.run(["adb","-s","emulator-5554","shell","-T","run-as",APP,"tee","shared_prefs/"+path], input=value.encode("utf-8"),check=True,timeout=20)
def read_pref(path,key):
    raw=adb("exec-out","run-as",APP,"cat","shared_prefs/"+path)
    root=ET.fromstring(raw)
    return next(x for x in root if x.get("name")==key)
pref("com.musaly.secretary.MainActivity.xml",'<?xml version="1.0" encoding="utf-8"?><map><string name="drafts">مهمة: QA_OPEN_073\nمنجزة: QA_DONE_073\nمسودة دين: QA_REVIEW_073</string></map>')
pref("reminders.xml",'<?xml version="1.0" encoding="utf-8"?><map><boolean name="requested" value="false"/></map>')
launch()
tap("قائمتي")
find("QA_OPEN_073")
old_rows=read_pref("musaly_agenda.xml","agendaV2").text
assert old_rows and all(mark in old_rows for mark in ("QA_OPEN_073","QA_DONE_073","QA_REVIEW_073"))
assert len(old_rows.splitlines())==3
assert read_pref("reminders.xml","requested").get("value")=="false"
adb("shell","am","force-stop",APP)
assert "Success" in adb("install","-r",new)
launch()
find("سكرتير المصلي • المحادثة والمهام")
tap("قائمتي")
find("QA_OPEN_073")
assert read_pref("musaly_agenda.xml","agendaV2").text==old_rows
assert read_pref("reminders.xml","requested").get("value")=="false"
tap("التذكيرات")
find("استئناف التذكيرات")
adb("shell","am","force-stop",APP)
launch()
tap("قائمتي")
find("QA_OPEN_073")
assert read_pref("musaly_agenda.xml","agendaV2").text==old_rows
print("PASS actual Android 13 same-disposable-signer upgrade: three migrated synthetic records, stable IDs/content and paused reminders preserved after restart.")
print("LIMITS: actual user signer and phone not verified; no release key, real model, inference or voice tests.")
