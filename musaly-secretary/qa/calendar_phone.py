"""Actual Android 13 task-to-calendar preview only; synthetic tasks, no calendar insertion or save."""
import re, subprocess, time, xml.etree.ElementTree as ET
APP="com.musaly.secretary.voice"
BASE=["adb","-s","emulator-5554"]
def raw(*args): return subprocess.check_output(BASE+list(args),timeout=55)
def adb(*args): return raw(*args).decode("utf-8").strip()
def nodes():
    adb("shell","uiautomator","dump","/sdcard/window.xml")
    return list(ET.fromstring(adb("exec-out","cat","/sdcard/window.xml")).iter("node"))
def norm(s): return " ".join(s.split())
def find(text,contains=False,timeout=35):
    end=time.monotonic()+timeout; ns=[]
    while time.monotonic()<end:
        ns=nodes()
        for n in ns:
            if n.get("enabled")=="true" and n.get("bounds") and any(
                    (norm(text) in norm(n.get(k,"")) if contains else norm(text)==norm(n.get(k,"")))
                    for k in ("text","content-desc")): return n
        time.sleep(.65)
    raise AssertionError("Missing "+text+"; visible="+str([n.get("text") or n.get("content-desc") for n in ns if n.get("text") or n.get("content-desc")][-40:]))
def tap_node(n):
    x,y,r,b=map(int,re.findall(r"\d+",n.get("bounds")))
    assert r>x and b>y
    adb("shell","input","tap",str((x+r)//2),str((y+b)//2));time.sleep(.6)
def tap(text,contains=False): tap_node(find(text,contains))
def prefs():
    names=adb("shell","run-as",APP,"ls","shared_prefs").splitlines()
    return {name:raw("exec-out","run-as",APP,"cat","shared_prefs/"+name)
            for name in names if name.endswith(".xml")}
def no_calendar_option():
    find("تعديل")
    assert all("مسودة التقويم" not in n.get("text","") for n in nodes()),"Unsuitable task offered external calendar"
    adb("shell","input","keyevent","4")
def dismiss_keyboard():
    state=adb("shell","dumpsys","input_method")
    if "mInputShown=true" in state or "mIsInputViewShown=true" in state:
        adb("shell","input","keyevent","4")
TITLE="calendarqaPrivate"
assert adb("shell","getprop","ro.build.version.sdk")=="33"
adb("shell","svc","wifi","disable");adb("shell","svc","data","disable")
adb("shell","wm","size","1080x4200");adb("shell","wm","density","280")
adb("shell","am","start","-W","-n",APP+"/com.musaly.secretary.MainActivity")
tap("قائمتي")
tap("اكتب مهمة أو مسودة دين")
adb("shell","input","text",TITLE)
find(TITLE)
dismiss_keyboard()
tap("إضافة مهمة")
find(TITLE,True)
tap("خيارات "+TITLE)
no_calendar_option()
# Existing synthetic debt from the prior, unchanged phone smoke cannot be exported.
tap("خيارات s")
no_calendar_option()
tap("خيارات "+TITLE)
tap("الموعد والأولوية")
fields=[n for n in nodes() if n.get("class")=="android.widget.EditText"]
assert len(fields)==2,"Expected exactly two scheduling fields"
fields.sort(key=lambda n:int(re.findall(r"\d+",n.get("bounds"))[1]))
tap_node(fields[0]);adb("shell","input","text","2027-01-03%s09:00")
tap_node(fields[1]);adb("shell","input","text","25")
dismiss_keyboard()
tap("تأكيد")
find("2027-01-03 09:00",True)
before=prefs()
tap("خيارات "+TITLE)
tap("مسودة التقويم")
find("مراجعة مسودة التقويم")
message=find("بداية (عدن): 2027-01-03 09:00",True).get("text","")
assert "نهاية (عدن): 2027-01-03 09:25" in message
assert "المدة: 25 دقيقة" in message
assert "موعد من سكرتير المصلي" in message
assert TITLE not in message,"Task text entered an external calendar draft"
assert "حساب خارجي" in message and "تحفظه بنفسك" in message
find("فتح مسودة التقويم")
# Never press external-editor button; cancel verifies no handoff or save.
tap("إلغاء")
find(TITLE,True)
assert prefs()==before,"Calendar preview/cancel changed persisted state"
assert all(n.get("package","") in ("",APP,"com.android.systemui") for n in nodes() if n.get("text")), "External activity unexpectedly visible"
print("PASS exact local calendar preview (Aden 09:00 to 09:25, 25 minutes), neutral title; cancellation preserves exact prefs, no editor invoked or event saved")
tap("إنجاز "+TITLE)
tap("خيارات "+TITLE)
no_calendar_option()
print("PASS unscheduled, debt and completed tasks cannot expose calendar handoff")
resolver=adb("shell","cmd","package","resolve-activity","--brief","-a","android.intent.action.INSERT","-d","content://com.android.calendar/events")
if "No activity found" in resolver:
    print("HOLD external calendar editor: no system resolver on disposable Android13, no external app installed")
else:
    print("HOLD external calendar editor: resolver exists but no ACTION_INSERT was dispatched by this test")
print("LIMITS: actual local preview/cancel only, source ACTION_INSERT after confirmation, no external calendar write, physical phone not tested.")
