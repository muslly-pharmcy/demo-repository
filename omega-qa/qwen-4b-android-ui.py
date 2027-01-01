"""Actual APK and 4B model: Android 13 offline synthetic UI qualification."""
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
    raise AssertionError("Missing expected UI status: "+label)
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
tap("Qwen 4B • تجريبي، ليس معتمدًا لجودة الحوار")
tap("تغيير")
tap("اختيار نموذج من الهاتف")
tap("فتح الملفات")
# user-visible document picker; synthetic public model downloaded on disposable host only
tap("Show roots")
tap("Downloads")
tap("Qwen3-4B-Q4_K_M.gguf")
find("تم التحقق من الملف. سيُحمّل عند إرسال سؤالك.",False,150)
find("النموذج موثّق • جاهز لتلقّي سؤالك")
print("PASS actual Android SAF import, exact verified 4B file and device memory admission")
tap("نص المحادثة")
adb("shell","input","text","Reply%sin%sArabic:%sprioritize%surgent%smedicine%sthen%sorganize%sthe%soffice.")
tap("إرسال")
start=time.monotonic()
find("المساعد • مسودة للمراجعة",False,210)
texts=[n.get("text","") for n in nodes()]
expected=[t for t in texts if "الدواء" in t and ("المكتب" in t or "ترتيب" in t)]
assert expected and all("<think>" not in t and "<|" not in t for t in expected)
print("PASS complete offline real 4B Android UI answer, seconds:",round(time.monotonic()-start,1))
print("SYNTHETIC RESPONSE FOR REVIEW:",expected[0])
print("LIMITS: one emulator UI prompt, not LT X9 or held-out Arabic/Adeni quality approval.")
