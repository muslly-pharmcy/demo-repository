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
            if label in [n.get('text'),n.get('content-desc')] and n.get('enabled')=='true':
                return n
        time.sleep(1)
    print('Last visible labels:',[n.get('text')[:60] for n in nodes if n.get('text')])
    raise RuntimeError('Could not find '+label)

def tap(label):
    node=find(label)
    x,y,r,b=map(int,re.findall(r'\d+',node.get('bounds')))
    adb('shell','input','tap',str((x+r)//2),str((y+b)//2))
    time.sleep(1)

app='com.musaly.secretary.offline'
adb('shell','svc','wifi','disable')
adb('shell','svc','data','disable')
adb('shell','wm','size','1080x2560')
adb('shell','wm','density','280')
adb('shell','am','start','-W','-n',app+'/com.musaly.secretary.MainActivity')
tap('خطتي')
find('اختيار نموذج من الهاتف')
print('PASS launch, navigation, local picker button')
tap('اختيار نموذج من الهاتف')
tap('فتح الملفات')
tap('Qwen3-0.6B-Q8_0.gguf')
find('النموذج موثّق • جاهز لتلقّي سؤالك',80)
print('PASS Android SAF local import and digest')
tap('نص المحادثة')
adb('shell','input','text','Suggest%sone%sshort%stask%sin%sArabic')
time.sleep(1)
adb('shell','input','keyevent','111')
tap('إرسال')
find('المساعد • مسودة للمراجعة',210)
print('PASS Android draft displayed with wifi and mobile data disabled')
