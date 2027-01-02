"""Actual Android 13 contacts permission boundary; only synthetic local contacts, never dial/call."""
import re, subprocess, time, xml.etree.ElementTree as ET
APP="com.musaly.secretary.voice"
BASE=["adb","-s","emulator-5554"]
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
NAME="SyntheticMusalyContact"
NUMBER="2025550123" # reserved fictional NANP 555-01xx
def prefs():
    names=adb("shell","run-as",APP,"ls","shared_prefs").splitlines()
    return {name:raw("exec-out","run-as",APP,"cat","shared_prefs/"+name)
            for name in names if name.endswith(".xml")}
def unchanged(before):
    after=prefs()
    assert after==before,"Synthetic preferences changed during contact handoff"
    assert all(NUMBER.encode() not in value for value in after.values()),"Number persisted"
def own_tab():
    tap("خطتي")
    find("سكرتير المصلي • المحادثة والمهام")
def keep_draft():
    if any(n.get("text")=="contactqa" for n in nodes()): return
    tap("نص المحادثة")
    adb("shell","input","text","contactqa")
    find("contactqa")
    adb("shell","input","keyevent","111")
def resolve(action,mime):
    return adb("shell","cmd","package","resolve-activity","--brief","-a",action,"-t",mime)
def own_screen():
    adb("shell","am","start","-W","-n",APP+"/com.musaly.secretary.MainActivity")
    own_tab()
def selected_number():
    find("الرقم المختار فقط")
    number=find(NUMBER,prefix=True)
    assert "لن يُحفظ الرقم" in number.get("text","") and "لن تُجرى مكالمة تلقائيًا" in number.get("text","")
assert adb("shell","getprop","ro.build.version.sdk")=="33"
adb("shell","svc","wifi","disable");adb("shell","svc","data","disable")
adb("shell","wm","size","1080x4200");adb("shell","wm","density","280")
own_screen()
keep_draft()
before=prefs()
if "No activity found" in resolve("android.intent.action.PICK","vnd.android.cursor.dir/phone_v2"):
    tap("اختيار رقم من جهات الاتصال")
    time.sleep(1)
    unchanged(before)
    print("HOLD system contact picker unavailable on disposable Android image. No contact data read.")
    raise AssertionError("Real phone contact picker required")
tap("اختيار رقم من جهات الاتصال")
# Ensure we entered an actual external picker, then cancel without selection.
end=time.monotonic()+20; seen=False
while time.monotonic()<end:
    ns=nodes()
    if any(n.get("package","") not in ("",APP,"com.android.systemui","com.android.permissioncontroller") for n in ns):
        seen=True;break
    time.sleep(.5)
assert seen,"External picker not observed"
adb("shell","input","keyevent","4")
find("سكرتير المصلي • المحادثة والمهام")
find("contactqa")
unchanged(before)
print("PASS actual system contact picker cancellation; no local state change")
# Native contact fixture via the actual system editor, only this disposable image.
if "No activity found" in resolve("android.intent.action.INSERT","vnd.android.cursor.dir/contact"):
    raise AssertionError("HOLD contact editor not available for synthetic fixture")
adb("shell","am","start","-W","-a","android.intent.action.INSERT","-t","vnd.android.cursor.dir/contact","--es","name",NAME,"--es","phone",NUMBER)
find(NAME,timeout=30)
tap(["Save","SAVE","Done","DONE","حفظ"],timeout=30)
time.sleep(2)
own_screen()
keep_draft()
before=prefs()
tap("اختيار رقم من جهات الاتصال")
# Native Contacts UI must expose the synthetic contact or selected phone row.
tap(NAME,timeout=35,prefix=True)
try: selected_number()
except AssertionError:
    tap(NUMBER,timeout=15,prefix=True)
    selected_number()
find("فتح شاشة الاتصال")  # explicit second confirmation exists; never press it in QA
# Cancel confirmation; no ACTION_DIAL or ACTION_CALL ever dispatched.
tap("إلغاء")
find("سكرتير المصلي • المحادثة والمهام")
find("contactqa")
assert all(NUMBER not in n.get("text","") for n in nodes()),"Number leaked into chat/UI after cancellation"
unchanged(before)
print("PASS one user-selected synthetic number reviewed and canceled without calling")
print("LIMITS: actual Android picker and confirmation, no call, no real contact, no LT X9 or full dialer verification.")
