"""Pinned on-device desktop execution helper, derived from prior verified benchmark."""
from pathlib import Path
import hashlib,json,os,resource,shutil,subprocess,time,urllib.request,urllib.error,re
ROOT=Path(__file__).resolve().parent
CONFIG=json.loads((ROOT/'model.json').read_text())
GIB=1024**3
MAX_RESPONSE=65536
DURATION=90
PORT=18086
BASE='http://127.0.0.1:18086'
class Blocked(Exception): pass

def sha(path):
    h=hashlib.sha256()
    with open(path,'rb') as f:
        for chunk in iter(lambda:f.read(1024*1024),b''): h.update(chunk)
    return h.hexdigest()

def verify_model(path,meta):
    if path.stat().st_size!=meta['bytes'] or sha(path)!=meta['sha256']:
        raise Blocked('model-hash-or-size')
    with path.open('rb') as f:
        if f.read(4)!=b'GGUF':raise Blocked('model-header')

def disk_gate(path,download_bytes=0):
    if shutil.disk_usage(path).free<5*GIB+download_bytes:raise Blocked('disk-reserve')
    mem=next((int(x.split()[1])*1024 for x in Path('/proc/meminfo').read_text().splitlines()
              if x.startswith('MemAvailable:')),0)
    if mem<7*GIB:raise Blocked('available-memory')

def cmd(args,cwd,timeout):
    # No shell, no credentials; don't print command errors/model excerpts.
    try: p=subprocess.run(args,cwd=cwd,timeout=timeout,check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,
                          env={**os.environ,'GIT_TERMINAL_PROMPT':'0'})
    except subprocess.TimeoutExpired:raise Blocked('build-or-download-timeout') from None
    except subprocess.CalledProcessError:raise Blocked('build-or-download-failed') from None
    return p

def build_runtime(work):
    source=work/'llama'
    source.mkdir()
    cmd(['git','init','-q'],source,15)
    cmd(['git','-c','protocol.file.allow=never','fetch','--depth=1',
         'https://github.com/ggml-org/llama.cpp.git',CONFIG['llama_commit']],source,120)
    cmd(['git','checkout','--detach','FETCH_HEAD'],source,45)
    actual=subprocess.check_output(['git','rev-parse','HEAD'],cwd=source,text=True,timeout=10).strip()
    if actual!=CONFIG['llama_commit']:raise Blocked('runtime-commit')
    cmd(['cmake','-S','.','-B','build','-DCMAKE_BUILD_TYPE=Release','-DBUILD_SHARED_LIBS=OFF',
         '-DLLAMA_CURL=OFF','-DLLAMA_BUILD_TESTS=OFF','-DLLAMA_BUILD_EXAMPLES=OFF',
         '-DLLAMA_BUILD_TOOLS=ON','-DLLAMA_BUILD_SERVER=ON','-DLLAMA_LLGUIDANCE=OFF',
         '-DGGML_NATIVE=OFF','-DGGML_OPENMP=OFF'],source,90)
    cmd(['cmake','--build','build','--target','llama-server','--parallel','4'],source,540)
    binary=source/'build/bin/llama-server'
    if not binary.is_file():raise Blocked('runtime-binary')
    return binary

def download(work,meta):
    disk_gate(work,meta['bytes'])
    path=work/meta['filename']
    url=f"https://huggingface.co/{meta['repository']}/resolve/{meta['revision']}/{meta['filename']}"
    cmd(['curl','--fail','--silent','--show-error','--location','--proto','=https','--proto-redir','=https',
         '--max-time','420','--connect-timeout','20','--max-filesize',str(meta['bytes']),
         '--output',str(path),url],work,430)
    verify_model(path,meta)
    return path

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*_args,**_kwargs): return None

def request(path,payload=None,timeout=5):
    if path not in ('/health','/v1/chat/completions'):raise Blocked('endpoint-not-allowed')
    opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),NoRedirect())
    data=None if payload is None else json.dumps(payload).encode()
    req=urllib.request.Request(BASE+path,data=data,headers={'Content-Type':'application/json'})
    with opener.open(req,timeout=timeout) as response:
        raw=response.read(MAX_RESPONSE+1)
    if len(raw)>MAX_RESPONSE:raise Blocked('response-size')
    return json.loads(raw)

def server_args(binary,model):
    return [str(binary),'-m',str(model),'--host','127.0.0.1','--port',str(PORT),'-c','3072',
            '-a','local-qwen','-n','384','-t','4','-tb','4','-np','1','-ngl','0','--no-webui','--no-slots',
            '--jinja','--chat-template-kwargs','{"enable_thinking":false}',
            '--reasoning-budget','0','--reasoning-format','deepseek','--offline','--log-disable','--timeout',str(DURATION)]

def child_limits():
    resource.setrlimit(resource.RLIMIT_AS,(7*GIB,7*GIB))
    resource.setrlimit(resource.RLIMIT_CORE,(0,0))

def await_ready(proc):
    deadline=time.monotonic()+90
    while time.monotonic()<deadline:
        if proc.poll() is not None:raise Blocked('server-start-failed')
        try:
            if request('/health').get('status')=='ok':return
        except (OSError,urllib.error.URLError,ValueError):pass
        time.sleep(1)
    raise Blocked('server-start-timeout')

def final_answer(result):
    # Only final assistant content can enter evidence or later conversation.
    try:
        choices=result['choices'];choice=choices[0];message=choice['message'];text=message['content']
        if len(choices)!=1 or message.get('role')!='assistant' or message.get('tool_calls') or message.get('function_call'):
            return None,'unexpected-message-shape'
        if message.get('reasoning_content') or message.get('reasoning'):
            return None,'reasoning-discarded'
        if not isinstance(text,str) or not text.strip():return None,'empty-final'
        if re.search(r'<\s*/?\s*(?:think|analysis|reasoning|tool_call|function_call)\b|\[/?think\]|<\|(?:im_start|im_end|tool)',text,re.I):
            return None,'unexpected-internal-marker'
        if len(text)>5000:return None,'final-too-long'
        if choice.get('finish_reason')!='stop':return None,'truncated-or-nonstop'
        return text,'final'
    except (KeyError,IndexError,TypeError,AttributeError):return None,'unexpected-response'

