"""One isolated local evaluation of an exact public multilingual Jais artifact."""
from pathlib import Path
import argparse,json,os,re,resource,subprocess,sys,tempfile,urllib.error,time
ROOT=Path(__file__).resolve().parent
if not (ROOT/'run_dialogue.py').is_file():
    sys.path.insert(0,str(ROOT.parent/'musaly-dialogue-only-review'))
if not (ROOT/'run_jais.py').is_file():
    sys.path.insert(0,str(ROOT.parent/'musaly-jais-dialogue-review'))
if not (ROOT/'run_jais_heldout.py').is_file():
    sys.path.insert(0,str(ROOT.parent/'musaly-jais-heldout-review'))
import run_jais_heldout as previous
import run_jais as prior
import run_dialogue as dialogue
base=dialogue.base
META={'repository':'IFM/Jais-3-3.7B-GGUF','revision':'36c8c13837060e79094f4ffcc768a5444ba5110f',
'filename':'Jais-3-3.7B-Q4_K_M.gguf','bytes':3156606176,
'sha256':'d2039e169049f0646f79bc27aec82ffc0842ff9af1bf75bfc16628929636e09a','license':'Apache-2.0'}
MODEL='jais-3-3.7b-q4'
RUNTIME='2da0b02475e852c933bc6613ca86b9a2161440ee'
REF=dialogue.REF
PREDECESSOR='b88eff4bd673e8f89078e6cb9d6ce3a5bbbd7d0b'
WORKFLOW='.github/workflows/musaly-jais-confirmed-facts-eval.yml'
CORPUS_SHA='2f8e3f985d0efe192acdf5aa695742cb85cb5cccbbd186ee23a83908044668ce'
PRIOR_SHA='29ffeb47051fda747dc2bfc209e1d19134418aa223734c63b34a8881d7a8192d'
PREVIOUS_SHA='1cada2f049f21890502a838e9add33e5104ce157bb34f06a6e947a409667a4a5'
SCENARIOS=json.loads((ROOT/'confirmed_scenarios.json').read_text())
SYSTEM=previous.SYSTEM+' آخر بطاقة حقائق أكدها المستخدم هي المرجع الحالي، وليست خطة منفذة. لا تستخرج أرقامًا أو مددًا أو مهام جديدة من إجاباتك السابقة. اعرض نصيحة عربية قصيرة ومفيدة (جملتان إلى أربع): ما المؤكد وما المجهول إذا وجد، ثم خطوة مناسبة. الحساب والحالة في البطاقة من مخطط حتمي؛ لا تغيرهما أو تخلط عدد العناصر مع الدقائق. عند عدم اكتمال المدخلات لا تقطع بإمكان إنهاء كل العمل.'
DIALOGUE_SHA='1291e0480d14474537a0b23760925c14ec4ed8fa5fb6097d727ab7dfee04f91f'
def validate():
    previous.validate()
    if base.sha(Path(previous.__file__))!=PREVIOUS_SHA:raise ValueError('previous benchmark identity')
    if base.sha(Path(prior.__file__))!=PRIOR_SHA or base.sha(ROOT/'confirmed_scenarios.json')!=CORPUS_SHA:
        raise ValueError('heldout comparison identity')
    if META!=prior.META or RUNTIME!=prior.RUNTIME:
        raise ValueError('candidate identity')
    if len(SCENARIOS)!=4 or len({s['id'] for s in SCENARIOS})!=4 or any(len(s['turns'])!=2 for s in SCENARIOS):
        raise ValueError('heldout corpus shape')
    turns=[t for sc in SCENARIOS for t in sc['turns']]
    if len({t['prompt'] for t in turns})!=8 or any(len(t['manual'])!=3 for t in turns):
        raise ValueError('heldout rubric shape')
    original={t['prompt'] for corpus in (dialogue.SCENARIOS,previous.SCENARIOS) for sc in corpus for t in sc['turns']}
    for t in turns: snapshot(t)
    if original.intersection(t['prompt'] for t in turns):
        raise ValueError('heldout overlap')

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

# Prior source identity and all model/runtime/sampling flags are unchanged.
build_runtime=prior.build_runtime
server_args=prior.server_args
payload=prior.payload
safe_reply=prior.safe_reply

def bounded_int(value,limit):
    return value is None or type(value) is int and 1<=value<=limit

def snapshot(turn):
    # Deterministic one-person sequential-budget planner; no dates, inference,
    # storage or action. Every structured input is explicitly user-confirmed in
    # a pinned synthetic fixture. Null means unknown; count is not duration.
    if type(turn) is not dict or set(turn)!={'prompt','confirmed','available_minutes','tasks','manual'} or turn['confirmed'] is not True:
        raise ValueError('unconfirmed-or-malformed')
    available=turn['available_minutes']; tasks=turn['tasks']
    if not bounded_int(available,1440) or type(tasks) is not list or not 1<=len(tasks)<=8:
        raise ValueError('invalid-plan-input')
    labels=set()
    for task in tasks:
        if type(task) is not dict or set(task)!={'label','minutes','count'}:
            raise ValueError('invalid-task')
        label=task['label']
        if not isinstance(label,str) or not re.fullmatch(r'[\u0621-\u064a ]{1,40}',label) or label in labels or label!=label.strip():
            raise ValueError('invalid-task-label')
        labels.add(label)
        if not bounded_int(task['minutes'],1440) or not bounded_int(task['count'],1000):
            raise ValueError('invalid-task-amount')
    known=sum(t['minutes'] for t in tasks if t['minutes'] is not None)
    unknown=[t['label'] for t in tasks if t['minutes'] is None]
    total=None if unknown else known
    difference=None if available is None or total is None else available-total
    state='CLARIFY' if available is None or unknown else 'FITS' if difference>=0 else 'OVER_BUDGET'
    return {'scope':'current_conversation_only','available_minutes':available,
            'tasks':[dict(t) for t in tasks],'known_minutes':known,'total_minutes':total,
            'unknown_task_durations':unknown,'difference_minutes':difference,'state':state,
            'action_allowed':False,'persistence_allowed':False}

def render_snapshot(plan):
    p=plan
    rows=['بطاقة مؤكدة من المستخدم لهذه المحادثة فقط (ليست تنفيذًا ولا حفظًا).',
          'الوقت المتاح: '+('غير معروف' if p['available_minutes'] is None else str(p['available_minutes'])+' دقيقة')]
    for t in p['tasks']:
        rows.append(t['label']+': مدة المهمة '+('غير معروفة' if t['minutes'] is None else str(t['minutes'])+' دقيقة')+
                    ('؛ العدد '+str(t['count']) if t['count'] is not None else ''))
    rows.append('مجموع المدد المعروفة: '+str(p['known_minutes'])+' دقيقة')
    if p['state']=='CLARIFY':
        rows.append('المجموع الكامل أو الوقت المتاح ناقص؛ لا يمكن إثبات أن جميع المهام تناسب الوقت.')
    elif p['state']=='FITS':
        rows.append('مجموع كل المدد '+str(p['total_minutes'])+' دقيقة؛ المتبقي '+str(p['difference_minutes'])+' دقيقة. هذا حساب زمني فقط وليس ترتيبًا مؤكدًا.')
    else:
        rows.append('مجموع كل المدد '+str(p['total_minutes'])+' دقيقة؛ العجز '+str(-p['difference_minutes'])+' دقيقة. لا يمكن إنهاء الكل ضمن الوقت.')
    return '\n'.join(rows)

LATENCY_LIMIT_SECONDS=60

def evaluate(call,record):
    halted=False
    for scenario in SCENARIOS:
        messages=[{'role':'system','content':SYSTEM}]
        valid=True
        for index,turn in enumerate(scenario['turns'],1):
            row={'scenario':scenario['id'],'turn':index,'prompt':turn['prompt'],
                 'manual_rubric':[{'criterion':c,'score':None} for c in turn['manual']]}
            if halted or not valid:
                row.update(final_status='blocked-by-stop-gate' if halted else 'blocked-by-invalid-previous-turn',final_answer=None)
                record(row);continue
            plan=snapshot(turn); row['confirmed_snapshot']=plan
            supplied=render_snapshot(plan)
            row['rendered_snapshot']=supplied
            messages.append({'role':'user','content':turn['prompt']})
            current=[dict(m) for m in messages]; current[-1]['content']+='\n\n'+supplied
            started=time.monotonic()
            result=safe_reply(call(base.body(current)))
            answer,status=base.final_answer(result)
            elapsed=time.monotonic()-started
            if elapsed>LATENCY_LIMIT_SECONDS:
                status='latency-hold';answer=None
            row.update(final_status=status,final_answer=answer,latency_seconds=round(elapsed,3))
            record(row);valid=status=='final'
            if not valid:halted=True
            if valid:messages.append({'role':'assistant','content':answer})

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
    destination=evidence/'dialogue-jais-confirmed-facts.json'
    report={'synthetic':True,'model_id':MODEL,'model':META,'runtime_commit':RUNTIME,'reasoning_effort':'low','context':2048,'max_output_tokens':384,'threads':4,
      'source_commit':os.environ['GITHUB_SHA'],'corpus_sha256':CORPUS_SHA,'prompt_contract':'confirmed-facts-deterministic-budget-v3','original_benchmark_unchanged':True,'desktop_latency_gate_seconds':LATENCY_LIMIT_SECONDS,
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
          evaluate(lambda data:base.request('/v1/chat/completions',payload(data),base.DURATION),record)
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
