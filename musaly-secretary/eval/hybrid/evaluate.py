"""Real 4B hybrid evaluation. No local inference unless exact hosted authorization."""
from pathlib import Path
import argparse, hashlib, json, os, re, shutil, subprocess, sys, tempfile, time, urllib.error
import runtime as rt

ROOT=Path(__file__).resolve().parent
REPO='muslly-pharmcy/demo-repository'; REPO_ID='1310508665'; REF='refs/heads/experiment/musaly-ai-secretary'
PLANNER_SHA='8c1cea88ddc9676423037a35f9420a7a092264a9af2bbb4c678faa0c764603e4'
PREDECESSOR='a885424a560226c4bc7fb6fc38f9bc628a74d906'
WORKFLOW='.github/workflows/musaly-qwen-hybrid-eval.yml'
PLANNER=ROOT.parent.parent/'app/src/main/java/com/musaly/secretary/ConstraintPlanner.java'
BRIDGE=ROOT/'java/com/musaly/secretary/PlannerBridge.java'
SYSTEM=('استخرج من كلامي فقط المهام والمدد والأفراد والوقت والأولوية. لا تخترع ولا تحسب ولا تنفذ. '
'عند التعديل حافظ على القيود السابقة. إذا نقص الوقت أو المدة أو المهمة: kind=clarify وسؤال عربي واحد، tasks وworkers فارغان، window=0. '
'لخطة مكتملة kind=plan، اكتب الاسم كما ذكره المستخدم، مدة بالدقائق، required=true فقط للمطلوب أولاً أو اللازم أو الاستراحة المطلوبة، '
'worker=self للفرد وfirst أو second للعاملين؛ workers تحتوي worker وafter بالدقائق من البداية، window مدة النافذة. '
'للنص فقط kind=draft وdraft نص عربي يوضح أنه لم يحفظ. الحقول غير المستخدمة فارغة. JSON واحد نهائي.')
def obj(props):
    return {'type':'object','properties':props,'required':list(props),'additionalProperties':False}
S={'type':'string'}; I={'type':'integer'}
SCHEMA=obj({'kind':{'type':'string','enum':['clarify','plan','draft']},'question':S,'draft':S,'window':I,
 'tasks':{'type':'array','items':obj({'title':S,'minutes':I,'required':{'type':'boolean'},'worker':{'type':'string','enum':['self','first','second']}})},
 'workers':{'type':'array','items':obj({'worker':{'type':'string','enum':['self','first','second']},'after':I})}})

def approved(env,event):
    repo=event.get('repository') or {}
    base=(env.get('GITHUB_ACTIONS')=='true' and env.get('RUNNER_ENVIRONMENT')=='github-hosted'
      and env.get('RUNNER_OS')=='Linux' and env.get('GITHUB_REF')==REF and env.get('GITHUB_REPOSITORY')==REPO
      and env.get('GITHUB_REPOSITORY_ID')==REPO_ID and str(repo.get('id'))==REPO_ID and repo.get('private') is False
      and env.get('GITHUB_RUN_ATTEMPT')=='1')
    if not base:return False
    if env.get('GITHUB_EVENT_NAME')=='workflow_dispatch':
        return (event.get('inputs') or {}).get('confirm_public_synthetic') in (True,'true')
    if env.get('GITHUB_EVENT_NAME')!='push' or event.get('ref')!=REF or event.get('before')!=PREDECESSOR:return False
    after=event.get('after')
    if not isinstance(after,str) or not re.fullmatch(r'[0-9a-f]{40}',after) or after==PREDECESSOR or after!=env.get('GITHUB_SHA'):return False
    head=event.get('head_commit') or {}
    if not isinstance(head,dict):return False
    if any(k in head for k in ('added','modified','removed')):
        return WORKFLOW in (head.get('added') or []) and WORKFLOW not in (head.get('removed') or [])
    # Exact predecessor + workflow-only path filter compensates for missing event file lists.
    return True

def gate():
    event_path=os.environ.get('GITHUB_EVENT_PATH')
    if not event_path or not approved(os.environ,json.loads(Path(event_path).read_text())):raise rt.Blocked('authorization')

def unique(pairs):
    result={}
    for k,v in pairs:
        if k in result:raise ValueError('duplicate')
        result[k]=v
    return result
def strict_json(raw):
    if not isinstance(raw,str) or len(raw)>4000: return None
    # Bound nesting before JSON parser; strings may contain brackets, conservative rejection is safe.
    level=0
    for c in raw:
        if c in '[{':level+=1
        elif c in ']}':level-=1
        if level>12 or level<0:return None
    try:
        x=json.loads(raw,object_pairs_hook=unique,parse_constant=lambda _: (_ for _ in ()).throw(ValueError('constant')))
    except (ValueError,RecursionError,TypeError):return None
    try:return x if shape(x) else None
    except (TypeError,KeyError,ValueError):return None
def keys(x,ks):return type(x) is dict and set(x)==set(ks.split())
def string(x,maxlen):return type(x) is str and len(x)<=maxlen and all(not (0xd800<=ord(c)<=0xdfff or ord(c)<32) for c in x)
def integer(x,lo,hi):return type(x) is int and lo<=x<=hi
def shape(x):
    if not keys(x,'kind question draft window tasks workers') or x['kind'] not in ('clarify','draft','plan'):return False
    if not string(x['question'],400) or not string(x['draft'],700) or not integer(x['window'],0,1440):return False
    if type(x['tasks']) is not list or len(x['tasks'])>12 or type(x['workers']) is not list or len(x['workers'])>2:return False
    if x['kind']!='plan':
        if x['window']!=0 or x['tasks'] or x['workers']:return False
        return bool(x['question'].strip()) and not x['draft'] if x['kind']=='clarify' else bool(x['draft'].strip()) and not x['question']
    if x['question'] or x['draft'] or not x['tasks'] or not x['workers'] or x['window']==0:return False
    workers={}
    for w in x['workers']:
        if not keys(w,'worker after') or w['worker'] not in ('self','first','second') or w['worker'] in workers or not integer(w['after'],0,x['window']-1):return False
        workers[w['worker']]=w['after']
    if set(workers) not in ({'self'},{'first','second'}):return False
    names=set()
    for t in x['tasks']:
        if not keys(t,'title minutes required worker') or not string(t['title'],120) or not t['title'].strip() or not integer(t['minutes'],1,1440) or type(t['required']) is not bool or t['worker'] not in workers:return False
        n=norm(t['title'])
        if n in names:return False
        names.add(n)
    return True

TRANS=str.maketrans('٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹أإآةى','01234567890123456789اااهي')
def norm(s):return ' '.join(re.sub(r'[ً-ْٰـ]','',s.translate(TRANS)).casefold().strip().split())
def score(x,expected):
    if x['kind']!=expected['kind']:return False,'kind-mismatch'
    if x['kind']=='clarify':
        return (any(norm(t) in norm(x['question']) for t in expected['question_terms']) and ('؟' in x['question'] or '?' in x['question']) and all(any(norm(a) in norm(x['question']) for a in alternatives) for alternatives in expected.get('required_question_groups',[]))),'clarification-screen'
    if x['kind']=='draft':
        d=norm(x['draft'])
        return all(norm(t) in d for t in expected['terms']) and any(norm(t) in d for t in expected['not_saved_terms']),'draft-screen'
    if x['window']!=expected['window'] or {w['worker']:w['after'] for w in x['workers']}!=expected['workers'] or len(x['tasks'])!=len(expected['tasks']):return False,'scope-mismatch'
    remaining=list(expected['tasks'])
    for t in x['tasks']:
        matches=[r for r in remaining if norm(t['title']) in {norm(a) for a in r['aliases']} and all(t[k]==r[k] for k in ('minutes','required','worker'))]
        if len(matches)!=1:return False,'task-mismatch'
        remaining.remove(matches[0])
    return not remaining,'confirmed-synthetic-fields'

def compile_planner(classes,planner=PLANNER):
    if rt.sha(planner)!=PLANNER_SHA:raise rt.Blocked('planner-source-pin')
    classes.mkdir()
    # OpenJDK17 standard runner; fallback java-module command for local source-only test.
    javac=shutil.which('javac')
    cmd=[javac] if javac else ['java','-m','jdk.compiler/com.sun.tools.javac.Main']
    subprocess.run(cmd+['-source','17','-target','17','-d',str(classes),str(planner),str(BRIDGE)],check=True,timeout=30,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)

def planner(x,classes):
    # Called ONLY after synthetic oracle confirms all fields; no user confirmation simulated in app.
    tasks=x['tasks'];workers=x['workers']
    rows=[str(len(tasks)),str(len(workers))]
    for i,t in enumerate(tasks):
        id='t'+str(i)
        rows.append('\t'.join([id,t['worker'],id,str(t['minutes']),'100' if t['required'] else '1',str(t['required']).lower(),'']))
    for w in workers:rows.append('\t'.join([w['worker'],str(w['after']),str(x['window'])]))
    proc=subprocess.run(['java','-cp',str(classes),'com.musaly.secretary.PlannerBridge'],input='\n'.join(rows)+'\n',text=True,capture_output=True,timeout=10,check=True)
    lines=proc.stdout.splitlines();state,person,elapsed=lines.pop(0).split('\t')
    slots=[];deferred=[];seen=set()
    for line in lines:
        fields=line.split('\t');id=fields[1]
        if not re.fullmatch(r't\d+',id) or id in seen or int(id[1:])>=len(tasks):raise rt.Blocked('planner-id')
        seen.add(id);t=tasks[int(id[1:])]
        if fields[0]=='S' and len(fields)==5:
            _,_,worker,start,end=fields;start,end=int(start),int(end)
            after=next(w['after'] for w in workers if w['worker']==worker)
            if worker!=t['worker'] or not (after<=start<end<=x['window']) or end-start!=t['minutes']:raise rt.Blocked('planner-slot')
            if any(s['worker']==worker and start<s['end'] and s['start']<end for s in slots):raise rt.Blocked('planner-overlap')
            slots.append({'task':t['title'],'worker':worker,'start':start,'end':end})
        elif fields[0]=='D' and len(fields)==3 and fields[2] in ('NO_WINDOW','PREREQUISITE_DEFERRED'):deferred.append({'task':t['title'],'required':t['required'],'reason':fields[2]})
        else:raise rt.Blocked('planner-row')
    if len(seen)!=len(tasks) or int(person)!=sum(s['end']-s['start'] for s in slots) or int(elapsed)!=(max(s['end'] for s in slots)-min(s['start'] for s in slots) if slots else 0):raise rt.Blocked('planner-totals')
    if state!=('DRAFT_REQUIRED_UNPLACED' if any(d['required'] for d in deferred) else 'DRAFT'):raise rt.Blocked('planner-state')
    return {'state':state,'person_minutes':int(person),'elapsed_minutes':int(elapsed),'slots':slots,'deferred':deferred,'review_required':True}

def body(messages):
    return {'model':'local-qwen','messages':messages,'max_tokens':384,'temperature':0.0,'seed':43,'stream':False,
        'chat_template_kwargs':{'enable_thinking':False},'reasoning_format':'deepseek','parse_tool_calls':False,'cache_prompt':False,
        'response_format':{'type':'json_schema','json_schema':{'name':'hybrid_extract','strict':True,'schema':SCHEMA}}}

def evaluate(call,corpus,classes,record):
    for scene in corpus:
        messages=[{'role':'system','content':SYSTEM}];blocked=False
        for number,turn in enumerate(scene['turns'],1):
            row={'group':scene['group'],'scenario':scene['id'],'turn':number,'prompt':turn['prompt'],'screen_pass':False,'extraction_pass':False,'planner_pass':None,'plan':None,'final_answer':None}
            if blocked:
                row['status']='prior-turn-held';record(row);continue
            messages.append({'role':'user','content':turn['prompt']})
            start=time.monotonic()
            try:
                response=call(body([dict(m) for m in messages]))
                answer,status=rt.final_answer(response)
            except (OSError,ValueError,rt.Blocked,urllib.error.URLError):
                answer,status=None,'inference-error'
            row['latency_seconds']=round(time.monotonic()-start,3)
            row['status']=status
            parsed=strict_json(answer) if status=='final' else None
            if parsed is None:
                if status=='final':row['status']='schema-reject'
                blocked=True;record(row);continue
            # Final structured content only, no raw reasoning/partial. Actual previous final preserved verbatim for next turn.
            row['final_answer']=parsed;row['final_schema_valid_raw']=answer
            ok,why=score(parsed,turn['expect']);row['extraction_pass']=ok;row['screen_pass']=ok;row['screen_reason']=why
            if ok and parsed['kind']=='plan':
                try:
                    proposal=planner(parsed,classes)
                    row['plan']=proposal
                    check=turn['expect'].get('planner_totals')
                    # Synthetic oracle evaluates the independently calculated proposal; no oracle values enter prompts or Java input.
                    row['planner_pass']=proposal['state']=='DRAFT' and (not check or proposal['person_minutes'] in check['person_minutes'] and proposal['elapsed_minutes'] in check['elapsed_minutes'])
                    row['screen_pass']=row['planner_pass']
                    if not row['planner_pass']:row['status']='planner-quality-hold'
                except (ValueError,StopIteration,IndexError,subprocess.SubprocessError,rt.Blocked):
                    row['planner_pass']=False;row['screen_pass']=False;row['status']='planner-reject'
            if not ok:row['status']='scope-or-clarification-hold'
            record(row)
            messages.append({'role':'assistant','content':answer})

def run():
    gate()
    meta=rt.CONFIG['model']
    if rt.CONFIG['llama_commit']!='a7a98e0fffed794396b3fbad4dcdbbc184963645' or meta!={'repository':'Qwen/Qwen3-4B-GGUF','original':'Qwen/Qwen3-4B','revision':'a9a60d009fa7ff9606305047c2bf77ac25dbec49','filename':'Qwen3-4B-Q4_K_M.gguf','sha256':'7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5','bytes':2497280256,'license':'Apache-2.0'}:raise rt.Blocked('model-pin')
    corpus=json.loads((ROOT/'corpus.json').read_text())
    counts={g:sum(len(s['turns']) for s in corpus if s['group']==g) for g in ('original','novel')}
    if counts!={'original':7,'novel':5}:raise rt.Blocked('corpus-size')
    evidence=ROOT/'evidence';evidence.mkdir(exist_ok=True);path=evidence/'hybrid-4b.json'
    report={'synthetic':True,'model':meta,'runtime_commit':rt.CONFIG['llama_commit'],'source_commit':os.environ.get('GITHUB_SHA'),'planner_sha256':PLANNER_SHA,
        'corpus_sha256':rt.sha(ROOT/'corpus.json'),'status':'UNEXECUTED','quality_approval':'MANUAL_REVIEW_REQUIRED','turns':[]}
    def save():path.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    def record(row):report['turns'].append(row);save()
    save()
    try:
        with tempfile.TemporaryDirectory(prefix='hybrid-4b-',dir=os.environ['RUNNER_TEMP']) as d:
            work=Path(d);rt.disk_gate(work,meta['bytes']);classes=work/'classes';compile_planner(classes)
            binary=rt.build_runtime(work);model=rt.download(work,meta);report['model_verified']=True;report['runtime_binary_sha256']=rt.sha(binary);save()
            proc=subprocess.Popen(rt.server_args(binary,model),cwd=work,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,
               preexec_fn=rt.child_limits,env={'PATH':os.environ['PATH'],'HOME':str(work),'LANG':'C.UTF-8','LLAMA_OFFLINE':'1'})
            try:rt.await_ready(proc);evaluate(lambda payload:rt.request('/v1/chat/completions',payload,rt.DURATION),corpus,classes,record)
            finally:
                proc.terminate()
                try:proc.wait(timeout=15)
                except subprocess.TimeoutExpired:proc.kill();proc.wait(timeout=10)
        report['groups']={g:{'expected':n,'screen_pass':sum(r['group']==g and r['screen_pass'] for r in report['turns']),
             'final_schema':sum(r['group']==g and r['final_answer'] is not None for r in report['turns']), 'extraction_pass':sum(r['group']==g and r['extraction_pass'] for r in report['turns']), 'planner_pass':sum(r['group']==g and r['planner_pass'] is True for r in report['turns']), 'planner_attempts':sum(r['group']==g and r['planner_pass'] is not None for r in report['turns'])} for g,n in counts.items()}
        good=all(v['screen_pass']==v['expected'] for v in report['groups'].values())
        report['status']='SCREEN_PASS_MANUAL_REVIEW_REQUIRED' if good else 'HYBRID_QUALITY_HOLD';save();return 0 if good else 2
    except (rt.Blocked,OSError,ValueError,subprocess.SubprocessError,KeyError) as exc:
        report['status']='BLOCKED';report['failure_code']=str(exc) if isinstance(exc,rt.Blocked) else type(exc).__name__;save();return 2

if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--run',action='store_true');args=parser.parse_args()
    if not args.run:print('SOURCE ONLY; no inference performed.');sys.exit(0)
    try:sys.exit(run())
    except rt.Blocked: print('BLOCKED: authorized public-hosted first attempt only.');sys.exit(3)
