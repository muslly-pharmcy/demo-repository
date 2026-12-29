"""Real GGUF evaluation, source prototype; never auto-run on a workstation."""
from pathlib import Path
import argparse, hashlib, json, os, re, resource, shutil, subprocess, sys, tempfile, time
import urllib.request, urllib.error

ROOT = Path(__file__).resolve().parent
CONFIG=json.loads((ROOT/'models.json').read_text())
SCENARIOS=json.loads((ROOT/'scenarios.json').read_text())
WORKFLOW='.github/workflows/musaly-qwen8b-comparison.yml'
REPO_ID='1310508665'
REVIEWED_PREDECESSOR='69f7eb85397c138df540a0f85f171981a2012818'
REF='refs/heads/experiment/musaly-ai-secretary'
PORT=18085
BASE='http://127.0.0.1:18085'
DEFAULT='qwen3-8b-q4'
SYSTEM=('أنت مساعد محادثة محلي يساعد في التخطيط للأعمال العادية. أجب بالعربية الواضحة أو اللهجة العدنية المفهومة، '
        'بخطة مختصرة عملية. حافظ على القيود السابقة والتعديلات اللاحقة واحسب المدة بدقة. '
        'اطلب معلومة إذا نقصت ولا تخترع تفاصيل. لا تدّع الحفظ أو تنفيذ أي إجراء خارجي. '
        'اكتب الجواب النهائي للمستخدم فقط، من غير خطوات تفكير داخلية أو أدوات.')
GIB=1024**3
MAX_RESPONSE=65536
DURATION=120
RAM_AVAILABLE_MIN=11*GIB
ADDRESS_SPACE_CAP=9*GIB
DISK_RESERVE=5*GIB
EXPECTED_CORPUS_SHA='7c3343acbb07751fd4f58938d44db6c6f2a5704eb942e2ad6c326238183a7822'

class Blocked(Exception):
    pass

def approved_event(env,event,model):
    repo=event.get('repository') or {}
    if (env.get('GITHUB_ACTIONS')!='true' or env.get('RUNNER_ENVIRONMENT')!='github-hosted'
        or env.get('RUNNER_OS')!='Linux' or env.get('GITHUB_REF')!=REF
        or env.get('GITHUB_REPOSITORY_ID')!=REPO_ID or env.get('GITHUB_REPOSITORY')!='muslly-pharmcy/demo-repository'
        or str(repo.get('id'))!=REPO_ID or repo.get('private') is not False
        or env.get('GITHUB_RUN_ATTEMPT')!='1' or model not in CONFIG['models']):
        return False
    # One exact-predecessor, first-attempt push scoped to this workflow only.
    # GitHub payload may omit path arrays; validate present metadata.
    if env.get('GITHUB_EVENT_NAME') == 'push':
        commit=event.get('head_commit') or {}
        if not isinstance(commit,dict):return False
        modified,added,removed=(commit.get(k) for k in ('modified','added','removed'))
        if any(x is not None and not isinstance(x,list) for x in (modified,added,removed)):
            return False
        has_path_metadata=modified is not None or added is not None
        return (event.get('ref')==REF and event.get('before')==REVIEWED_PREDECESSOR
                and isinstance(event.get('after'),str) and re.fullmatch(r'[a-f0-9]{40}',event['after']) is not None
                and event['after']==env.get('GITHUB_SHA') and event['after']!=REVIEWED_PREDECESSOR
                and model==DEFAULT and WORKFLOW not in (removed or [])
                and (not has_path_metadata or WORKFLOW in (modified or []) or WORKFLOW in (added or [])))
    if env.get('GITHUB_EVENT_NAME')!='workflow_dispatch':return False
    inputs=event.get('inputs') or {}
    expected=inputs.get('expected_sha')
    return (inputs.get('confirm_public_synthetic') in (True,'true')
            and isinstance(expected,str) and re.fullmatch(r'[a-f0-9]{40}',expected) is not None
            and expected==env.get('GITHUB_SHA') and model==DEFAULT)

def gate(model):
    path=os.environ.get('GITHUB_EVENT_PATH')
    if not path or not approved_event(os.environ,json.loads(Path(path).read_text()),model):
        raise Blocked('public-hosted-first-attempt-gate')

def verify_config():
    if CONFIG['llama_commit']!='a7a98e0fffed794396b3fbad4dcdbbc184963645':
        raise Blocked('runtime-identity')
    if len(SCENARIOS)!=4 or sum(len(s['turns']) for s in SCENARIOS)!=7 or sha(ROOT/'scenarios.json')!=EXPECTED_CORPUS_SHA:
        raise Blocked('corpus-identity')
    if len({s['id'] for s in SCENARIOS})!=4:
        raise Blocked('corpus-size')
    expected={
        'repository':'Qwen/Qwen3-8B-GGUF','original':'Qwen/Qwen3-8B',
        'revision':'7c41481f57cb95916b40956ab2f0b139b296d974',
        'filename':'Qwen3-8B-Q4_K_M.gguf',
        'sha256':'d98cdcbd03e17ce47681435b5150e34c1417f50b5c0019dd560e4882c5745785',
        'bytes':5027783488,'license':'Apache-2.0',
    }
    if CONFIG.get('models')!={DEFAULT:expected}:
        raise Blocked('model-identity')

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

def available_memory():
    mem=next((int(x.split()[1])*1024 for x in Path('/proc/meminfo').read_text().splitlines()
              if x.startswith('MemAvailable:')),0)
    # Relevant on a cgroup v2 restricted job; never assume host RAM is available.
    groups=Path('/proc/self/cgroup').read_text().splitlines()
    group=next((x[3:] for x in groups if x.startswith('0::')),None)
    if group is not None:
        limit_path=Path('/sys/fs/cgroup') / group.lstrip('/')
        for p in [limit_path,*limit_path.parents]:
            if p != Path('/sys/fs/cgroup') and Path('/sys/fs/cgroup') not in p.parents:
                break
            limit=p/'memory.max'; current=p/'memory.current'
            if limit.is_file() and current.is_file():
                cap=limit.read_text().strip()
                if cap!='max':mem=min(mem,max(0,int(cap)-int(current.read_text().strip())))
    return mem

def disk_gate(path,download_bytes=0):
    if shutil.disk_usage(path).free<DISK_RESERVE+download_bytes:raise Blocked('disk-reserve')
    if available_memory()<RAM_AVAILABLE_MIN:raise Blocked('available-memory')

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
    return [str(binary),'-m',str(model),'--host','127.0.0.1','--port',str(PORT),'-c','2048',
            '-a','local-qwen','-n','384','-t','4','-tb','4','-np','1','-ngl','0','--no-webui','--no-slots',
            '--jinja','--chat-template-kwargs','{"enable_thinking":false}',
            '--reasoning-budget','0','--reasoning-format','deepseek','--offline','--log-disable','--timeout',str(DURATION)]

def child_limits():
    resource.setrlimit(resource.RLIMIT_AS,(ADDRESS_SPACE_CAP,ADDRESS_SPACE_CAP))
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

def body(messages):
    return {'model':'local-qwen','messages':messages,'max_tokens':384,'temperature':0.2,'top_k':20,
            'top_p':0.9,'min_p':0.0,'seed':43,'stream':False,'chat_template_kwargs':{'enable_thinking':False},
            'reasoning_format':'deepseek','parse_tool_calls':False,'cache_prompt':False}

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

TRANS=str.maketrans('٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹أإآةى','01234567890123456789اااهي')
def norm(text):
    return re.sub(r'[ً-ْٰـ]','',text.translate(TRANS)).casefold()

def screen(answer,turn):
    if answer is None:return {'checks_met':0,'checks_total':len(turn['checks']),'arabic':False}
    n=norm(answer)
    groups=[any(norm(word) in n for word in synonyms) for synonyms in turn['checks']]
    letters=[c for c in answer if c.isalpha()]
    arabic=bool(letters) and sum('\u0600'<=c<='\u06ff' for c in letters)/len(letters)>=0.6
    return {'checks_met':sum(groups),'checks_total':len(groups),'keyword_matches':groups,'arabic':arabic,
            'note':'Heuristic screen only; does not validate plan correctness or approval.'}

def evaluate(call,scenarios,record):
    for scenario in scenarios:
        messages=[{'role':'system','content':SYSTEM}]
        for number,turn in enumerate(scenario['turns'],1):
            messages.append({'role':'user','content':turn['prompt']})
            start=time.monotonic()
            result=call(body([dict(x) for x in messages]))
            elapsed=round(time.monotonic()-start,3)
            answer,status=final_answer(result)
            row={'scenario':scenario['id'],'turn':number,'prompt':turn['prompt'],'latency_seconds':elapsed,
                 'final_status':status,'final_answer':answer,'screen':screen(answer,turn),
                 'manual_rubric':[{'criterion':c,'score':None} for c in turn['manual']]}
            usage=result.get('usage') if isinstance(result.get('usage'),dict) else {}
            row['usage']={k:v for k,v in usage.items() if k in ('prompt_tokens','completion_tokens','total_tokens') and type(v) is int and 0<=v<=3000}
            record(row)
            if status!='final':break
            # Preserve the actual prior answer in multi-turn evaluation, not a scripted reply.
            messages.append({'role':'assistant','content':answer})

def run(model_id):
    verify_config()
    gate(model_id) # before any download, build, evidence, or server
    meta=CONFIG['models'][model_id]
    evidence=ROOT/'evidence';evidence.mkdir(exist_ok=True)
    path=evidence/f'{model_id}.json'
    report={'synthetic':True,'model':meta,'model_id':model_id,'runtime_commit':CONFIG['llama_commit'],
            'source_commit':os.environ.get('GITHUB_SHA'),'scenario_sha256':sha(ROOT/'scenarios.json'),
            'status':'UNEXECUTED','quality_approval':'MANUAL_REVIEW_REQUIRED','turns':[],
            'comparison_baseline_report_sha256':'71c3e4196a19f80e5c2df3cf329965c1620ceda4430473a69a26f7ef8fd9e57a',
            'comparison_baseline_model':'qwen3-4b-q4','comparison_baseline_source':'ff73f96a436a7dfdde801ae974f47c68c4dd1e12',
            'context_tokens':2048,'output_tokens':384,'ram_preflight_bytes':RAM_AVAILABLE_MIN,
            'address_space_cap_bytes':ADDRESS_SPACE_CAP,'disk_reserve_bytes':DISK_RESERVE}
    def save(): path.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    def record(row):report['turns'].append(row);save()
    save()
    try:
        with tempfile.TemporaryDirectory(prefix='musaly-qwen-',dir=os.environ['RUNNER_TEMP']) as d:
            work=Path(d)
            disk_gate(work,meta['bytes'])
            binary=build_runtime(work)
            model=download(work,meta)
            disk_gate(work) # confirm reserve and available RAM immediately before launch
            report['runtime_binary_sha256']=sha(binary)
            report['model_verified']=True
            report['status']='RUNNING';save()
            # Loopback-only and no model download support; no tools or remote providers.
            proc=subprocess.Popen(server_args(binary,model),cwd=work,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,
                                  preexec_fn=child_limits,env={'PATH':os.environ['PATH'],'HOME':str(work),'LANG':'C.UTF-8','LLAMA_OFFLINE':'1'})
            try:
                await_ready(proc)
                evaluate(lambda data: request('/v1/chat/completions',data,DURATION),SCENARIOS,record)
            finally:
                proc.terminate()
                try:proc.wait(timeout=15)
                except subprocess.TimeoutExpired:proc.kill();proc.wait(timeout=10)
        total=sum(len(s['turns']) for s in SCENARIOS)
        valid=sum(r['final_status']=='final' for r in report['turns'])
        report['status']='INFERENCE_COMPLETED_REVIEW_REQUIRED' if valid==total else 'INFERENCE_INCOMPLETE_HOLD'
        report['expected_turns']=total;report['final_turns']=valid;save()
        return 0 if valid==total else 2
    except (Blocked,OSError,urllib.error.URLError,ValueError,subprocess.SubprocessError,KeyError) as e:
        report['status']='BLOCKED'
        report['failure_code']=str(e) if isinstance(e,Blocked) else type(e).__name__
        save()
        return 2

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument('--run',action='store_true')
    parser.add_argument('--model',choices=CONFIG['models'],default=DEFAULT)
    args=parser.parse_args()
    verify_config()
    if not args.run:
        print('SOURCE CONFIG VALID; no inference executed.')
        return 0
    try:return run(args.model)
    except Blocked:
        print('BLOCKED: approved public hosted first-attempt evaluation only.')
        return 3
if __name__=='__main__':sys.exit(main())
