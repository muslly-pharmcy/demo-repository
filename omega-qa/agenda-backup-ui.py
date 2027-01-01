"""Actual disposable Android 13 document-picker backup proof. All rows/passwords synthetic."""
import re, subprocess, time, xml.etree.ElementTree as ET
APP="com.musaly.secretary.voice"
BASE=["adb","-s","emulator-5554"]
PREF="shared_prefs/musaly_agenda.xml"
NAME="Musaly-Agenda.musaly"
FILE="/sdcard/Download/"+NAME
PASSWORD="SyntheticAgendaTest123"

def raw(*args): return subprocess.check_output(BASE+list(args),timeout=55)
def adb(*args): return raw(*args).decode("utf-8").strip()
def nodes():
    adb("shell","uiautomator","dump","/sdcard/window.xml")
    return list(ET.fromstring(adb("exec-out","cat","/sdcard/window.xml")).iter("node"))
def find(labels,timeout=35):
    if isinstance(labels,str): labels=[labels]
    until=time.monotonic()+timeout
    while time.monotonic()<until:
        ns=nodes()
        for n in ns:
            if n.get("enabled")=="true" and any(n.get(k,"") in labels for k in ("text","content-desc")):
                if n.get("bounds"): return n
        time.sleep(.8)
    raise AssertionError("Missing expected UI control: "+str(labels))
def tap(labels,timeout=35):
    n=find(labels,timeout)
    x,y,r,b=map(int,re.findall(r"\d+",n.get("bounds")))
    assert r>x and b>y
    adb("shell","input","tap",str((x+r)//2),str((y+b)//2)); time.sleep(.5)
def launch():
    adb("shell","am","start","-W","-n",APP+"/com.musaly.secretary.MainActivity")
    tap("قائمتي")
def prefs(): return raw("exec-out","run-as",APP,"cat",PREF)
def rows(): return ET.fromstring(prefs()).find("./string[@name='agendaV2']").text.splitlines()
def local_file(): return raw("exec-out","cat",FILE)
def wait_for(pred,timeout=45):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        try:
            if pred(): return
        except (subprocess.CalledProcessError,FileNotFoundError): pass
        time.sleep(1)
    raise AssertionError("Timed out waiting for verified state")
def add(text):
    tap("اكتب مهمة أو مسودة دين")
    adb("shell","input","text",text)
    tap("إضافة مهمة")
    wait_for(lambda: any(text in row for row in rows()))
def picker_downloads():
    # Use the system document picker's visible navigation, not an injected result.
    tap(["Show roots","Open navigation drawer"])
    tap("Downloads")
def password(creat=False):
    tap("عبارة المرور (12 حرفًا فأكثر)")
    adb("shell","input","text",PASSWORD)
    if creat:
        tap("تأكيد عبارة المرور")
        adb("shell","input","text",PASSWORD)
    tap("متابعة")
def import_open():
    tap("نسخ واستعادة المهام")
    tap("استعادة ودمج")
    picker_downloads()
    tap(NAME)
    password()
    find("مراجعة دمج المهام",60)

adb("shell","svc","wifi","disable")
adb("shell","svc","data","disable")
adb("shell","wm","size","1080x3200")
adb("shell","wm","density","280")
assert adb("shell","getprop","ro.build.version.sdk")=="33"
launch()
add("SyntheticAgendaAlpha")
alpha=rows(); assert len(alpha)==1 and "SyntheticAgendaAlpha" in alpha[0]
tap("نسخ واستعادة المهام")
tap("نسخ مشفر")
password(True)
picker_downloads()
tap(["SAVE","Save"])
wait_for(lambda: local_file().startswith(b"MUSALYA1") and len(local_file())>52)
encrypted=local_file()
assert b"SyntheticAgendaAlpha" not in encrypted and alpha[0].encode() not in encrypted
assert rows()==alpha
print("PASS actual Android document picker export: encrypted local file; original row unchanged")
add("SyntheticAgendaBeta")
both=rows()
assert len(both)==2 and both[0]==alpha[0]
beta=[r for r in both if "SyntheticAgendaBeta" in r]
assert len(beta)==1
# Simulate a clean receiving agenda on THIS disposable emulator only.
adb("shell","am","force-stop",APP)
tree=ET.fromstring(prefs()); tree.find("./string[@name='agendaV2']").text=beta[0]
subprocess.run(BASE+["shell","-T","run-as",APP,"tee",PREF],
    input=ET.tostring(tree,encoding="utf-8",xml_declaration=True),stdout=subprocess.DEVNULL,check=True,timeout=25)
launch()
assert rows()==beta
import_open()
tap("إلغاء")
assert rows()==beta
print("PASS cancellation preserves receiving row")
import_open()
tap("اعتماد الدمج")
wait_for(lambda: set(rows())==set(both) and len(rows())==2)
adb("shell","am","force-stop",APP)
launch()
assert set(rows())==set(both) and len(rows())==2
print("PASS explicit restore merges original IDs/content and preserves receiving row after restart")
import_open()
tap("اعتماد الدمج")
assert set(rows())==set(both) and len(rows())==2
assert local_file()==encrypted
print("PASS repeated import is idempotent, backup bytes unchanged")
print("LIMITS: synthetic agenda only; no actual user data, old-app extraction, signing, model, voice or phone proof.")
