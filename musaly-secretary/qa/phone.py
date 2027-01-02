"""Smoke-test only: disposable Android 13 UI, no model inference or user data."""
import re, subprocess, time, xml.etree.ElementTree as ET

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

adb("shell","svc","wifi","disable")
adb("shell","svc","data","disable")
adb("shell","wm","size","1080x4200")
adb("shell","wm","density","280")
# Historical format synthetic row only, same migration contract as Omega 0.7.2.
adb("shell","run-as",APP,"mkdir","-p","shared_prefs")
subprocess.run(["adb","-s","emulator-5554","shell","-T","run-as",APP,"tee","shared_prefs/com.musaly.secretary.MainActivity.xml"],
    input=b'<?xml version="1.0" encoding="utf-8"?><map><string name="drafts">legacy</string></map>',
    check=True,timeout=20)
launch()
find("سكرتير المصلي • المحادثة والمهام")
has_profile("0.6B")
tap("نص المحادثة")
adb("shell","input","text","x")
find("x")
adb("shell","input","keyevent","111")
tap("إرسال")
find("سؤالك محفوظ هنا",True)
find("x") # not erased when the model is unavailable
print("PASS chat opened by default; missing model preserves submitted text")
# Explicit arithmetic tools must be reachable without enabling any model.
def fill_math(label,value):
    tap(label)
    adb("shell","input","text",value)
def dismiss_math_keyboard():
    state=adb("shell","dumpsys","input_method")
    if "mInputShown=true" in state or "mIsInputViewShown=true" in state:
        adb("shell","input","keyevent","4")
def math_result(parts,timeout=30):
    until=time.monotonic()+timeout
    while time.monotonic()<until:
        texts=[n.get("text","") for n in nodes()]
        if any(all(p in t for p in parts) for t in texts): return
        time.sleep(1)
    raise AssertionError("Expected calculation result: "+str(parts))
def start_math(kind):
    tap("حسابات التخطيط الدقيقة")
    tap(kind)
def close_math():
    tap("إغلاق")
    # Dialog focus restoration can scroll the long ListView; use the normal pinned tab.
    tap("المساعد")
    find("حسابات التخطيط الدقيقة")
start_math("توزيع مهمتين بالتوازي")
fill_math("الوقت المتاح من الآن","30")
fill_math("مدة مهمتك","25")
fill_math("تأخر بدء الموظف بالدقائق (0 إن لم يوجد)","10")
fill_math("مدة مهمة الموظف","20")
dismiss_math_keyboard()
tap("احسب")
math_result(["المدة الفعلية: 30 دقيقة","مجموع وقت العمل: 45 دقيقة","الموظف: من الدقيقة 10 إلى 30","الوقت يكفي للمهمتين.","هذه نتيجة حسابية، وليست تنفيذًا."])
print("PASS local parallel planning with no model")
close_math()
start_math("وقت البدء قبل موعد ثابت")
fill_math("الموعد (HH:mm)","09:00")
fill_math("مدة المهمة بالدقائق","20")
fill_math("فاصل قبل الموعد بالدقائق (0 إن لم يوجد)","0")
dismiss_math_keyboard()
tap("احسب")
math_result(["ابدأ: 08:40","أنهِ المهمة: 09:00","الموعد الثابت: 09:00 (دون تغيير)"])
print("PASS local fixed appointment calculation")
close_math()
start_math("مهمتان ضروريتان ومهمة اختيارية")
fill_math("الوقت المتاح بالدقائق","45")
fill_math("مدة المهمة الضرورية الأولى","20")
fill_math("مدة المهمة الضرورية الثانية","15")
fill_math("مدة المهمة الاختيارية","20")
dismiss_math_keyboard()
tap("احسب")
math_result(["ابدأ بالضروريتين: 35 دقيقة","المتبقي: 10 دقيقة","أجّل الاختيارية (20 دقيقة)"])
print("PASS local required-first queue calculation")
close_math()

tap("اختيار حجم النموذج")
tap("Qwen 4B • تجريبي، ليس معتمدًا لجودة الحوار")
tap("تغيير")
has_profile("4B")
find("x")
find("اختر ملف Qwen3-4B-Q4_K_M.gguf",True)
print("PASS model selector is explicit and no model is downloaded")
adb("shell","am","force-stop",APP)
launch()
has_profile("4B")
tap("ذاكرة محلية اختيارية")
fields=[n for n in nodes() if n.get("class")=="android.widget.EditText"]
assert len(fields)==1
x,y,r,b=map(int,re.findall(r"\d+",fields[0].get("bounds")))
adb("shell","input","tap",str((x+r)//2),str((y+b)//2))
adb("shell","input","text","m")
find("m")
adb("shell","input","keyevent","111")
tap("حفظ واستخدام")
adb("shell","am","force-stop",APP)
launch()
tap("الذاكرة مفعلة • تعديل أو حذف")
find("m")
tap("حذف")
find("ذاكرة محلية اختيارية")
print("PASS opt-in memory survives restart and deletion clears consent")
tap("قائمتي")
find("legacy",True)
print("PASS selected model and legacy task preserved on restart")
def stored_rows():
    xml=adb('exec-out','run-as',APP,'cat','shared_prefs/musaly_agenda.xml')
    data=ET.fromstring(xml).find("string[@name='agendaV2']").text
    print("Synthetic persisted data",repr(data))
    return [row for row in data.splitlines() if row.strip()]

before=stored_rows()
assert len(before)==1
tap('اكتب مهمة أو مسودة دين')
adb('shell','input','text','s')
find('s')
adb('shell','input','keyevent','111')
tap('مسودة دين')
tap('إلغاء')
assert stored_rows()==before
print('PASS debt cancellation has no write')
tap('مسودة دين')
tap('حفظ')
tap('خيارات s')
tap('متابعة التسجيل')
tap('سجلتها')
find('تمت متابعتها')
after=stored_rows()
assert len(after)==2 and after[0]==before[0] and after[1].split('\t')[1]=='true'
print('PASS separate debt review flag, existing record unchanged')
tap('التذكيرات')
find('الإشعارات متوقفة  •  تفعيل')
print('PASS notifications denied by default')
adb('shell','pm','grant',APP,'android.permission.POST_NOTIFICATIONS')
adb('shell','am','force-stop',APP)
launch()
tap('التذكيرات')
find('إيقاف التذكيرات مؤقتًا')
assert stored_rows()==after
alarms=adb('shell','dumpsys','alarm')
assert 'com.musaly.secretary.DAILY' in alarms
print('PASS permission granted and alarm scheduled, stable records after app restart')
adb('install','-r','output/Musaly-Integration-074-debug.apk')
launch()
assert stored_rows()==after
print('PASS same APK reinstall preserves rows and ids')

adb('shell','dumpsys','battery','unplug')
try:
    adb('shell','dumpsys','deviceidle','force-idle')
    assert 'mState=IDLE' in adb('shell','dumpsys','deviceidle')
    assert 'com.musaly.secretary.DAILY' in adb('shell','dumpsys','alarm')
    print('PASS alarms retained during forced idle, delivery timing not inferred')
finally:
    adb('shell','dumpsys','deviceidle','unforce')
    adb('shell','dumpsys','battery','reset')
