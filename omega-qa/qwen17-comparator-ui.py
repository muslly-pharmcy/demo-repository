"""Actual APK and 1.7B model: Android 13 offline synthetic UI qualification."""
import re,subprocess,time,xml.etree.ElementTree as ET
APP="com.musaly.secretary.voice"
BASE=["adb","-s","emulator-5554"]
def adb(*args): return subprocess.check_output(BASE+list(args),timeout=90).decode("utf-8").strip()
def nodes():
    adb("shell","uiautomator","dump","/sdcard/window.xml")
    return list(ET.fromstring(adb("exec-out","cat","/sdcard/window.xml")).iter("node"))
def find(label,contains=False,timeout=30):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        for n in nodes():
            if n.get("enabled")=="true" and any(label in n.get(k,"") if contains else label==n.get(k,"") for k in ("text","content-desc")) and n.get("bounds"):
                return n
        time.sleep(1)
    raise AssertionError("Missing expected UI status: "+label+"; synthetic visible labels="+str([n.get("text","")[:180] for n in nodes() if n.get("text")]))
def tap(label,contains=False,timeout=30):
    n=find(label,contains,timeout)
    x,y,r,b=map(int,re.findall(r"\d+",n.get("bounds"))); assert r>x and b>y
    adb("shell","input","tap",str((x+r)//2),str((y+b)//2));time.sleep(.6)
adb("shell","svc","wifi","disable")
adb("shell","svc","data","disable")
adb("shell","wm","size","1080x3200")
adb("shell","wm","density","280")
assert adb("shell","getprop","ro.build.version.sdk")=="33"
adb("shell","am","start","-W","-n",APP+"/com.musaly.secretary.MainActivity")
find("سكرتير المصلي • المحادثة والمهام")
tap("اختيار حجم النموذج")
tap("Qwen 1.7B • مقارنة تجريبية، ليس معتمدًا")
tap("تغيير")
tap("اختيار نموذج من الهاتف")
tap("فتح الملفات")
# user-visible document picker; synthetic public model downloaded on disposable host only
tap("Show roots")
tap("Downloads")
tap("Qwen3-1.7B-Q4_K_M.gguf")
find("تم التحقق من الملف. سيُحمّل عند إرسال سؤالك.",False,150)
find("النموذج موثّق • جاهز لتلقّي سؤالك")
print("PASS actual Android SAF import, exact verified 1.7B file and device memory admission")
tap("نص المحادثة")
adb("shell","input","text","Reply%sin%sArabic:%sprioritize%surgent%smedicine%sthen%sorganize%sthe%soffice.")
# Verify text entered and hide IME only when shown, to keep transcript visible.
find("Reply in Arabic: prioritize urgent medicine then organize the office.")
if "mInputShown=true" in adb("shell","dumpsys","input_method"):
    adb("shell","input","keyevent","4")
tap("إرسال")
start=time.monotonic()
# Distinguish confirmed start, observed visible failure, and completion; never infer success from timeout.
seen_start=False
deadline=start+210
while time.monotonic()<deadline:
    ns=nodes()
    visible=[n.get("text","") for n in ns if n.get("text")]
    if "المساعد • مسودة للمراجعة" in visible: break
    if any("إعداد الرد" in t or "ما زال النموذج يعمل" in t for t in visible): seen_start=True
    failures=[t for t in visible if t.startswith(("تعذّر إكمال الرد","لم يكتمل الرد","لم يُقبل الرد","النموذج غير متاح","تعذّر الرد"))]
    if failures: raise AssertionError("Observed app failure after start="+str(seen_start)+": "+str(failures))
    if time.monotonic()-start>10 and not seen_start:
        raise AssertionError("No verified generation start; synthetic visible labels="+str(visible))
    time.sleep(1)
else: raise AssertionError("No completed answer within 210 seconds; started="+str(seen_start)+" synthetic visible labels="+str(visible))
texts=[n.get("text","") for n in nodes()]
expected=[t for t in texts if "الدواء" in t and ("المكتب" in t or "ترتيب" in t)]
assert expected and all("<think>" not in t and "<|" not in t for t in expected)
print("PASS complete offline real 1.7B Android UI answer, seconds:",round(time.monotonic()-start,1))
print("SYNTHETIC RESPONSE FOR REVIEW:",expected[0])
print("LIMITS: one emulator UI prompt, not LT X9 or held-out Arabic/Adeni quality approval.")
