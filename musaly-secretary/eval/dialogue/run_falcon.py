"""One isolated local evaluation of an exact public multilingual Falcon artifact."""
from pathlib import Path
import argparse,json,os,re,resource,subprocess,sys,tempfile,urllib.error
ROOT=Path(__file__).resolve().parent
if not (ROOT/'run_dialogue.py').is_file():
    sys.path.insert(0,str(ROOT.parent/'musaly-dialogue-only-review'))
import run_dialogue as dialogue
base=dialogue.base
META={'repository':'tiiuae/Falcon-H1-3B-Instruct-GGUF','revision':'18cc9812739f6040f795ddf9d92c9da9a8551572',
'filename':'Falcon-H1-3B-Instruct-Q4_K_M.gguf','bytes':1888612384,
'sha256':'1926265eab19b0e47f0c2739e499a18e388373a616d71a218b924d5b95bdf702','license':'falcon-llm-license'}
MODEL='falcon-h1-3b-q4'
REF=dialogue.REF
PREDECESSOR='50039a3ee933f8c91ae30781cfd3c977a7473216'
WORKFLOW='.github/workflows/musaly-falcon-dialogue-eval.yml'
CORPUS_SHA='b7ae3084d87780eb22773b2b8727a796c2c49a5a91eaacd36e5b73d3030166bb'
DIALOGUE_SHA='1291e0480d14474537a0b23760925c14ec4ed8fa5fb6097d727ab7dfee04f91f'
def validate():
    dialogue.validate()
    if base.sha(Path(dialogue.__file__))!=DIALOGUE_SHA or base.sha(dialogue.ROOT/'scenarios.json')!=CORPUS_SHA:
        raise ValueError('dialogue comparison identity')
    if META['repository']!='tiiuae/Falcon-H1-3B-Instruct-GGUF' or META['license']!='falcon-llm-license' or not 0<META['bytes']<3*base.GIB:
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

def server_args(binary,model):
    args=base.server_args(binary,model)
    # Same context, token and CPU budget; omit the Qwen-specific thinking template parameter.
    i=args.index('--chat-template-kwargs'); del args[i:i+2]
    return args

def payload(data):
    result=dict(data);result.pop('chat_template_kwargs',None)
    return result

def run():
    validate()
    path=os.environ.get('GITHUB_EVENT_PATH')
    if not path or not approved(os.environ,json.loads(Path(path).read_text())):
        print('BLOCKED: exact public hosted first-attempt synthetic gate');return 3
    evidence=ROOT/'evidence';evidence.mkdir(exist_ok=True)
    destination=evidence/'dialogue-falcon3b.json'
    report={'synthetic':True,'model_id':MODEL,'model':META,'runtime_commit':base.CONFIG['llama_commit'],
      'source_commit':os.environ['GITHUB_SHA'],'corpus_sha256':CORPUS_SHA,
      'quality_approval':'MANUAL_REVIEW_REQUIRED','status':'UNEXECUTED','turns':[]}
    def save():destination.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    def record(row):report['turns'].append(row);save()
    save()
    try:
      with tempfile.TemporaryDirectory(prefix='musaly-falcon-',dir=os.environ['RUNNER_TEMP']) as d:
        work=Path(d)
        base.disk_gate(work,META['bytes'])
        binary=base.build_runtime(work)
        model=base.download(work,META)
        report.update(model_verified=True,runtime_binary_sha256=base.sha(binary),status='RUNNING');save()
        proc=subprocess.Popen(server_args(binary,model),cwd=work,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,
           preexec_fn=base.child_limits,env={'PATH':os.environ['PATH'],'HOME':str(work),'LANG':'C.UTF-8','LLAMA_OFFLINE':'1'})
        try:
          base.await_ready(proc)
          dialogue.evaluate(lambda data:base.request('/v1/chat/completions',payload(data),base.DURATION),record)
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
