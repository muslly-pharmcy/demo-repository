"""One isolated local evaluation of an exact public multilingual Jais artifact."""
from pathlib import Path
import argparse,json,os,re,resource,subprocess,sys,tempfile,urllib.error
ROOT=Path(__file__).resolve().parent
if not (ROOT/'run_dialogue.py').is_file():
    sys.path.insert(0,str(ROOT.parent/'musaly-dialogue-only-review'))
import run_dialogue as dialogue
base=dialogue.base
META={'repository':'IFM/Jais-3-3.7B-GGUF','revision':'36c8c13837060e79094f4ffcc768a5444ba5110f',
'filename':'Jais-3-3.7B-Q4_K_M.gguf','bytes':3156606176,
'sha256':'d2039e169049f0646f79bc27aec82ffc0842ff9af1bf75bfc16628929636e09a','license':'Apache-2.0'}
MODEL='jais-3-3.7b-q4'
RUNTIME='2da0b02475e852c933bc6613ca86b9a2161440ee'
REF=dialogue.REF
PREDECESSOR='10c313c4f134efe2713155769082c19dfbbd61b6'
WORKFLOW='.github/workflows/musaly-jais-dialogue-eval.yml'
CORPUS_SHA='b7ae3084d87780eb22773b2b8727a796c2c49a5a91eaacd36e5b73d3030166bb'
DIALOGUE_SHA='1291e0480d14474537a0b23760925c14ec4ed8fa5fb6097d727ab7dfee04f91f'
def validate():
    dialogue.validate()
    if base.sha(Path(dialogue.__file__))!=DIALOGUE_SHA or base.sha(dialogue.ROOT/'scenarios.json')!=CORPUS_SHA:
        raise ValueError('dialogue comparison identity')
    if META['repository']!='IFM/Jais-3-3.7B-GGUF' or META['license']!='Apache-2.0' or not 0<META['bytes']<3*base.GIB:
        raise ValueError('candidate identity')

def approved(env,event):
    repo=event.get('repository');commit=event.get('head_commit')
    if not isinstance(repo,dict):return False
    if commit is None:commit={}
    if not isinstance(commit,dict):return False
    added,modified,removed=(commit.get(k) for k in ('added','modified','removed'))
    if any(v is not None and not isinstance(v,list) for v in (added,modified,removed)):return False
    after=event.get('after')
    return (env.get('GITHUB_ACTIONS')=='true' and env.get('RUNNER_ENVIRONMENT')=='github-hosted'
      and env.get('RUNNER_OS')=='Linux' and env.get('GITHUB_EVENT_NAME')=='push'
      and env.get('GITHUB_RUN_ATTEMPT')=='1' and env.get('GITHUB_REF')==REF
      and env.get('GITHUB_REPOSITORY_ID')=='1310508665'
      and env.get('GITHUB_REPOSITORY')=='muslly-pharmcy/demo-repository'
      and str(repo.get('id'))=='1310508665' and repo.get('private') is False
      and event.get('ref')==REF and event.get('before')==PREDECESSOR
      and isinstance(after,str) and re.fullmatch('[a-f0-9]{40}',after) is not None
      and after==env.get('GITHUB_SHA') and after!=PREDECESSOR
      and (added is None or WORKFLOW in added) and WORKFLOW not in (modified or []) and WORKFLOW not in (removed or []))

def build_runtime(work):
    source=work/'llama'
    source.mkdir()
    base.cmd(['git','init','-q'],source,15)
    base.cmd(['git','-c','protocol.file.allow=never','fetch','--depth=1',
              'https://github.com/ggml-org/llama.cpp.git',RUNTIME],source,120)
    base.cmd(['git','checkout','--detach','FETCH_HEAD'],source,45)
    actual=subprocess.check_output(['git','rev-parse','HEAD'],cwd=source,text=True,timeout=10).strip()
    if actual!=RUNTIME:raise base.Blocked('runtime-commit')
    # b13755 otherwise provisions mutable UI assets even with BUILD_UI off.
    base.cmd(['cmake','-S','.','-B','build','-DCMAKE_BUILD_TYPE=Release','-DBUILD_SHARED_LIBS=OFF',
              '-DLLAMA_BUILD_TESTS=OFF','-DLLAMA_BUILD_EXAMPLES=OFF',
              '-DLLAMA_BUILD_TOOLS=ON','-DLLAMA_BUILD_SERVER=ON','-DLLAMA_LLGUIDANCE=OFF',
              '-DLLAMA_USE_PREBUILT_UI=OFF','-DLLAMA_BUILD_UI=OFF','-DLLAMA_OPENSSL=OFF',
              '-DLLAMA_SUBPROCESS=OFF','-DLLAMA_CONNECT=OFF','-DLLAMA_BUILD_APP=OFF',
              '-DGGML_NATIVE=OFF','-DGGML_OPENMP=OFF'],source,90)
    base.cmd(['cmake','--build','build','--target','llama-server','--parallel','4'],source,540)
    binary=source/'build/bin/llama-server'
    if not binary.is_file():raise base.Blocked('runtime-binary')
    return binary

def server_args(binary,model):
    args=base.server_args(binary,model)
    for flag in ('--chat-template-kwargs','--reasoning-budget'):
        i=args.index(flag);del args[i:i+2]
    return args+['--reasoning-effort','low','--no-agent']

def payload(data):
    result={k:v for k,v in data.items() if k not in ('chat_template_kwargs','tools','functions','function_call')}
    result.update(chat_template_kwargs={'reasoning_effort':'low'},tool_choice='none',parse_tool_calls=False)
    return result

def safe_reply(result):
    final,state=base.final_answer(result)
    if final is None:return result
    if re.search(r'<\s*(?:/?ifm\||\|)',final,re.I):
        return {}
    return result

def require_checkout():
    history=subprocess.check_output(['git','rev-list','--parents','-n','1','HEAD'],cwd=ROOT,text=True,timeout=10).split()
    if history!=[os.environ['GITHUB_SHA'],PREDECESSOR]:
        raise base.Blocked('exact-single-parent-checkout')
    changed=subprocess.check_output(['git','diff','--name-status',PREDECESSOR,'HEAD','--',':(top)'+WORKFLOW],cwd=ROOT,text=True,timeout=10).strip()
    if changed!='A\t'+WORKFLOW:
        raise base.Blocked('workflow-not-new')

def run():
    validate()
    path=os.environ.get('GITHUB_EVENT_PATH')
    if not path or not approved(os.environ,json.loads(Path(path).read_text())):
        print('BLOCKED: exact public hosted first-attempt synthetic gate');return 3
    require_checkout()
    evidence=ROOT/'evidence';evidence.mkdir(exist_ok=True)
    destination=evidence/'dialogue-jais37b.json'
    report={'synthetic':True,'model_id':MODEL,'model':META,'runtime_commit':RUNTIME,'reasoning_effort':'low','context':2048,'max_output_tokens':384,'threads':4,
      'source_commit':os.environ['GITHUB_SHA'],'corpus_sha256':CORPUS_SHA,
      'quality_approval':'MANUAL_REVIEW_REQUIRED','status':'UNEXECUTED','turns':[]}
    def save():destination.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    def record(row):report['turns'].append(row);save()
    save()
    try:
      with tempfile.TemporaryDirectory(prefix='musaly-jais-',dir=os.environ['RUNNER_TEMP']) as d:
        work=Path(d)
        base.disk_gate(work,META['bytes'])
        binary=build_runtime(work)
        model=base.download(work,META)
        report.update(model_verified=True,runtime_binary_sha256=base.sha(binary),status='RUNNING');save()
        proc=subprocess.Popen(server_args(binary,model),cwd=work,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,
           preexec_fn=base.child_limits,env={'PATH':os.environ['PATH'],'HOME':str(work),'LANG':'C.UTF-8','LLAMA_OFFLINE':'1'})
        try:
          base.await_ready(proc)
          dialogue.evaluate(lambda data:safe_reply(base.request('/v1/chat/completions',payload(data),base.DURATION)),record)
        finally:
          proc.terminate()
          try:proc.wait(timeout=15)
          except subprocess.TimeoutExpired:proc.kill();proc.wait(timeout=10)
      valid=sum(r['final_status']=='final' for r in report['turns'])
      report.update(final_turns=valid,expected_turns=8,status='INFERENCE_COMPLETED_REVIEW_REQUIRED' if valid==8 else 'INFERENCE_INCOMPLETE_HOLD')
      save();return 0 if valid==8 else 2
    except (base.Blocked,OSError,urllib.error.URLError,ValueError,subprocess.SubprocessError,KeyError) as e:
      report.update(status='BLOCKED',failure_code=str(e) if isinstance(e,base.Blocked) else type(e).__name__);save();return 2

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--run',action='store_true');args=p.parse_args()
    if args.run:sys.exit(run())
    validate();print('SOURCE CONFIG VALID; no inference')
