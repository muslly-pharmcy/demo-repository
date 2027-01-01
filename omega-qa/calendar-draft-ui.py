"""Calendar handoff with a synthetic agenda row; never saves external events."""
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
PREF="shared_prefs/musaly_agenda.xml"
TITLE="SyntheticCalendarMeeting"
def prefs(): return raw("exec-out","run-as",APP,"cat",PREF)
def has(parts, timeout=35):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        try: texts=[n.get("text","") for n in nodes()]
        except subprocess.CalledProcessError:
            time.sleep(.5); continue
        if any(all(p in t for p in parts) for t in texts): return
        time.sleep(.5)
    raise AssertionError("Missing expected visible content: "+str(parts))
def fill(label,value):
    tap(label); adb("shell","input","text",value)
def back_if_keyboard():
    state=adb("shell","dumpsys","input_method")
    if "mInputShown=true" in state or "mIsInputViewShown=true" in state: adb("shell","input","keyevent","4")
def options():tap("خيارات "+TITLE)
def preview():
    options();tap("فتح مسودة في تقويم الهاتف")
    find("مراجعة مسودة التقويم")
    has([TITLE,"بداية (عدن): 2027-01-02 09:00","نهاية (عدن): 2027-01-02 09:25"])
assert adb("shell","getprop","ro.build.version.sdk")=="33"
adb("shell","svc","wifi","disable");adb("shell","svc","data","disable")
adb("shell","wm","size","1080x3200");adb("shell","wm","density","280")
adb("shell","am","start","-W","-n",APP+"/com.musaly.secretary.MainActivity")
find("سكرتير المصلي • المحادثة والمهام")
# Wait for the first layout and use the actual visible bottom-tab control.
for attempt in range(3):
    tab=find("قائمتي")
    print("Agenda tab observed",tab.get("bounds"),tab.get("clickable"),tab.get("selected"))
    tap("قائمتي")
    try:
        find("اكتب مهمة أو مسودة دين",timeout=8)
        break
    except AssertionError:
        if attempt==2:raise
fill("اكتب مهمة أو مسودة دين",TITLE)
tap("إضافة مهمة")
options();tap("الموعد والأولوية")
fill("2026-12-31 13:30","2027-01-02%s09:00")
fill("مدة الموعد بالدقائق (اختياري)","25")
back_if_keyboard();tap("تأكيد")
has([TITLE,"2027-01-02 09:00","25"])
before=prefs(); assert TITLE.encode() in before
preview();tap("إلغاء")
assert prefs()==before
print("PASS real Android task calendar preview and cancellation preserve local data")
preview()
resolver=adb("shell","cmd","package","resolve-activity","--brief","-a","android.intent.action.INSERT","-d","content://com.android.calendar/events")
if "No activity found" in resolver:
    tap("فتح مسودة التقويم")
    time.sleep(1)
    assert prefs()==before
    print("HOLD external calendar editor unavailable on this Android image; no event saved")
    raise AssertionError("Native calendar editor not available; handset verification remains required")
tap("فتح مسودة التقويم")
# Check actual native UI, not an injected result. Do not save or configure account.
end=time.monotonic()+35
while time.monotonic()<end:
    try:
        ns=nodes()
        if any(n.get("package","") not in ("",APP,"com.android.systemui","com.android.permissioncontroller") and TITLE in n.get("text","") for n in ns):
            print("PASS native calendar editor received synthetic title; event not saved")
            assert prefs()==before
            break
    except subprocess.CalledProcessError: pass
    time.sleep(1)
else:
    print("HOLD an editor with the synthetic title was not observed; no save attempted")
    assert prefs()==before
    raise AssertionError("External editor title proof absent")
print("LIMITS: synthetic preview/handoff only; no external event save, no real phone or calendar data.")
