"""Launch an already verified build on a disposable Android 13 virtual device."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

def adb(*args):
    return subprocess.check_output(['adb','-s','emulator-5554',*args],timeout=45).decode('utf-8').strip()

def screen():
    adb('shell','uiautomator','dump','/sdcard/window.xml')
    return list(ET.fromstring(adb('exec-out','cat','/sdcard/window.xml')).iter('node'))

def find(label,timeout=22):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        nodes=screen()
        for n in nodes:
            if ' '.join(label.split()) in [' '.join(n.get(k,'').split()) for k in ('text','content-desc')] and n.get('enabled')=='true':
                return n
        time.sleep(1)
    print('Last visible labels:',[n.get('text')[:60] for n in nodes if n.get('text')])
    raise RuntimeError('Could not find '+label)

def tap(label):
    node=find(label)
    x,y,r,b=map(int,re.findall(r'\d+',node.get('bounds')))
    adb('shell','input','tap',str((x+r)//2),str((y+b)//2))
    time.sleep(1)

app='com.musaly.secretary.voice'
adb('shell','svc','wifi','disable')
adb('shell','svc','data','disable')
adb('shell','wm','size','1080x3200')
adb('shell','wm','density','280')
def launch():
    adb('shell','am','start','-W','-n',app+'/com.musaly.secretary.MainActivity')
    find('قائمتي')

def stored_rows():
    xml=adb('exec-out','run-as',app,'cat','shared_prefs/musaly_agenda.xml')
    data=ET.fromstring(xml).find("string[@name='agendaV2']").text
    print("Synthetic persisted data",repr(data))
    return [row for row in data.splitlines() if row.strip()]

# Synthetic old-format preference on a fresh disposable debug install.
xml=b'<?xml version="1.0" encoding="utf-8"?><map><string name="drafts">legacy</string></map>'
adb('shell','run-as',app,'mkdir','-p','shared_prefs')
subprocess.run(['adb','-s','emulator-5554','shell','-T','run-as',app,'tee',
                'shared_prefs/com.musaly.secretary.MainActivity.xml'],input=xml,check=True,timeout=20)
errors=[]
try:
    launch()
    tap('قائمتي')
    find('legacy')
    before=stored_rows()
    assert len(before)==1 and before[0].endswith('legacy')
    print('PASS legacy preferences migrated on launch')
    tap('اكتب مهمة أو مسودة دين')
    adb('shell','input','text','s')
    find('s')
    adb('shell','input','keyevent','111')
    tap('مسودة دين')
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
    adb('shell','pm','grant',app,'android.permission.POST_NOTIFICATIONS')
    adb('shell','am','force-stop',app)
    launch()
    tap('التذكيرات')
    find('إيقاف التذكيرات مؤقتًا')
    assert stored_rows()==after
    alarms=adb('shell','dumpsys','alarm')
    assert 'com.musaly.secretary.DAILY' in alarms
    print('PASS permission granted and alarm scheduled, stable records after app restart')
    adb('install','-r','Musaly-Voice-0.7.2-debug.apk')
    launch()
    assert stored_rows()==after
    print('PASS same APK reinstall preserves rows and ids')
except Exception as error:
    import traceback
    traceback.print_exc()
    errors.append("agenda or permissions")
    adb('shell','am','force-stop',app)
    launch()
if errors:
    raise RuntimeError(str(errors))
