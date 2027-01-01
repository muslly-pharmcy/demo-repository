"""Actual local folder-picker proof using only disposable Android synthetic files."""
import re, subprocess, time, xml.etree.ElementTree as ET
APP="com.musaly.secretary.voice"
BASE=["adb","-s","emulator-5554"]
ROOT="/sdcard/Documents/MusalyFixture"
FIXTURES={"test.pdf":b"%PDF-1.4\nSynthetic fixture\n","table.csv":b"quantity,price\n2,3\n","script.py":b"# Synthetic inert fixture\n","picture.png":b"synthetic image metadata fixture\n"}
def raw(*args): return subprocess.check_output(BASE+list(args),timeout=55)
def adb(*args): return raw(*args).decode("utf-8").strip()
def nodes():
    adb("shell","uiautomator","dump","/sdcard/window.xml")
    return list(ET.fromstring(adb("exec-out","cat","/sdcard/window.xml")).iter("node"))
def find(labels,timeout=40,prefix=False):
    if isinstance(labels,str): labels=[labels]
    end=time.monotonic()+timeout; ns=[]
    while time.monotonic()<end:
        try: ns=nodes()
        except subprocess.CalledProcessError:
            time.sleep(1);continue
        for n in ns:
            if n.get("enabled")=="true" and any((n.get(k,"").startswith(s) if prefix else n.get(k,"")==s) for k in ("text","content-desc") for s in labels) and n.get("bounds"): return n
        time.sleep(.65)
    raise AssertionError("Missing "+str(labels)+"; visible="+str([n.get("text") or n.get("content-desc") for n in ns if n.get("text") or n.get("content-desc")][-40:]))
def tap(labels,timeout=40,prefix=False):
    x,y,r,b=map(int,re.findall(r"\d+",find(labels,timeout,prefix).get("bounds")))
    assert r>x and b>y
    adb("shell","input","tap",str((x+r)//2),str((y+b)//2));time.sleep(.6)
def picker_documents(target):
    # Android 13 can open directly at the internal storage root. Its root
    # picker has no drawer in that state; the Documents row is visible.
    ns=nodes()
    labels={n.get("text","") for n in ns if n.get("enabled")=="true"}
    if target in labels:
        tap(target);return
    if "Documents" not in labels:
        tap(["Show roots","Open navigation drawer"])
        tap(["Internal storage","sdk_gphone64_x86_64","sdk_gphone_x86_64"])
    tap("Documents")
    tap(target)
def content(path):return raw("exec-out","cat",path)
def wait_copy(path,data):
    end=time.monotonic()+45
    while time.monotonic()<end:
        try:
            if content(path)==data:return
        except subprocess.CalledProcessError:pass
        time.sleep(1)
    raise AssertionError("Actual copy did not match")
assert adb("shell","getprop","ro.build.version.sdk")=="33"
adb("shell","svc","wifi","disable");adb("shell","svc","data","disable")
adb("shell","wm","size","1080x3200");adb("shell","wm","density","280")
adb("shell","mkdir","-p",ROOT,"/sdcard/Documents/MusalyDestination")
for name,data in FIXTURES.items():
    subprocess.run(BASE+["shell","-T","tee",ROOT+"/"+name],input=data,stdout=subprocess.DEVNULL,check=True,timeout=20)
    assert content(ROOT+"/"+name)==data
adb("shell","am","start","-W","-n",APP+"/com.musaly.secretary.MainActivity")
tap("تنظيم ملفات الهاتف")
tap("اختر المجلد")
picker_documents("MusalyFixture")
tap(["USE THIS FOLDER","Use this folder"])
tap(["ALLOW","Allow"])
find("معاينة التنظيم • 4",60)
for label in ["PDF • test.pdf","جداول • table.csv","برمجة • script.py","صور • picture.png"]:find(label,prefix=True)
print("PASS Android SAF selected folder metadata and four categories")
tap("برمجة • script.py",prefix=True)
find("نسخ هذا الملف؟")
tap("إلغاء")
for name,data in FIXTURES.items():assert content(ROOT+"/"+name)==data
# Reopen menu and choose original again. No write before approval.
tap("تنظيم ملفات الهاتف");tap("اختر المجلد")
# Picker may resume in prior selected folder or return to root.
try:find(["USE THIS FOLDER","Use this folder"],5);find("script.py",5)
except AssertionError:
    picker_documents("MusalyFixture")
tap(["USE THIS FOLDER","Use this folder"]);tap(["ALLOW","Allow"])
find("معاينة التنظيم • 4",60)
tap("برمجة • script.py",prefix=True);tap("اختيار مكان النسخة")
picker_documents("MusalyDestination")
tap(["SAVE","Save"])
wait_copy("/sdcard/Documents/MusalyDestination/Copy-script.py",FIXTURES["script.py"])
for name,data in FIXTURES.items():assert content(ROOT+"/"+name)==data
assert adb("shell","ls","-1","/sdcard/Documents/MusalyDestination")=="Copy-script.py"
print("PASS one explicit Android create-document copy equals source bytes; all four originals unchanged")
print("LIMITS: disposable synthetic folder only; no real phone files, moving/deletion, broad storage or AI file access.")
