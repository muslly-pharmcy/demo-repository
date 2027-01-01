"""Real disposable Android 13 UI proof: local planning calculations, no model or user data."""
import re, subprocess, time, xml.etree.ElementTree as ET
APP="com.musaly.secretary.voice"
BASE=["adb","-s","emulator-5554"]

def raw(*args): return subprocess.check_output(BASE+list(args),timeout=55)
def adb(*args): return raw(*args).decode("utf-8").strip()
def nodes():
    adb("shell","uiautomator","dump","/sdcard/window.xml")
    return list(ET.fromstring(adb("exec-out","cat","/sdcard/window.xml")).iter("node"))
def find(labels,timeout=35):
    if isinstance(labels,str): labels=[labels]
    until=time.monotonic()+timeout
    ns=[]
    while time.monotonic()<until:
        try: ns=nodes()
        except subprocess.CalledProcessError:
            time.sleep(1); continue
        for n in ns:
            if n.get("enabled")=="true" and any(n.get(k,"") in labels for k in ("text","content-desc")):
                if n.get("bounds"): return n
        time.sleep(.8)
    raise AssertionError("Missing expected UI control: "+str(labels)+"; visible="+str([n.get("text") or n.get("content-desc") for n in ns if n.get("text") or n.get("content-desc")][-40:]))
def tap(labels,timeout=35):
    n=find(labels,timeout)
    x,y,r,b=map(int,re.findall(r"\d+",n.get("bounds")))
    assert r>x and b>y
    adb("shell","input","tap",str((x+r)//2),str((y+b)//2)); time.sleep(.5)
def fill(label,value):
    tap(label)
    adb("shell","input","text",value)
def keyboard_back():
    state=adb("shell","dumpsys","input_method")
    if "mInputShown=true" in state or "mIsInputViewShown=true" in state:
        adb("shell","input","keyevent","4")
def result(parts,timeout=30):
    until=time.monotonic()+timeout
    while time.monotonic()<until:
        texts=[n.get("text","") for n in nodes()]
        if any(all(p in t for p in parts) for t in texts):
            return
        time.sleep(1)
    raise AssertionError("Expected calculation result: "+str(parts))
def start(kind):
    tap("حسابات التخطيط الدقيقة")
    tap(kind)
def close():
    tap("إغلاق")
    find("حسابات التخطيط الدقيقة")
adb("shell","svc","wifi","disable")
adb("shell","svc","data","disable")
adb("shell","wm","size","1080x3200")
adb("shell","wm","density","280")
assert adb("shell","getprop","ro.build.version.sdk")=="33"
adb("shell","am","start","-W","-n",APP+"/com.musaly.secretary.MainActivity")
find("سكرتير المصلي • المحادثة والمهام")
start("توزيع مهمتين بالتوازي")
fill("الوقت المتاح من الآن","30")
fill("مدة مهمتك","25")
fill("تأخر بدء الموظف بالدقائق (0 إن لم يوجد)","10")
fill("مدة مهمة الموظف","20")
keyboard_back()
tap("احسب")
result(["المدة الفعلية: 30 دقيقة","مجموع وقت العمل: 45 دقيقة","الموظف: من الدقيقة 10 إلى 30","الوقت يكفي للمهمتين."])
print("PASS actual parallel task calculation")
close()
start("وقت البدء قبل موعد ثابت")
fill("الموعد (HH:mm)","09:00")
fill("مدة المهمة بالدقائق","20")
fill("فاصل قبل الموعد بالدقائق (0 إن لم يوجد)","0")
keyboard_back()
tap("احسب")
result(["ابدأ: 08:40","أنهِ المهمة: 09:00","الموعد الثابت: 09:00 (دون تغيير)"])
print("PASS actual fixed appointment calculation")
close()
start("مهمتان ضروريتان ومهمة اختيارية")
fill("الوقت المتاح بالدقائق","45")
fill("مدة المهمة الضرورية الأولى","20")
fill("مدة المهمة الضرورية الثانية","15")
fill("مدة المهمة الاختيارية","20")
keyboard_back()
tap("احسب")
result(["ابدأ بالضروريتين: 35 دقيقة","المتبقي: 10 دقيقة","أجّل الاختيارية (20 دقيقة)"])
print("PASS actual required-first queue calculation")
close()
print("LIMIT: calculations from explicit form values, no model extraction, no actual device/real user/automatic action.")
