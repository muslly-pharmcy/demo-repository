"""Real 4B hybrid evaluation. No local inference unless exact hosted authorization."""
from pathlib import Path
import argparse, hashlib, json, os, re, shutil, subprocess, sys, tempfile, time, urllib.error
import runtime as rt

ROOT=Path(__file__).resolve().parent
REPO='muslly-pharmcy/demo-repository'; REPO_ID='1310508665'; REF='refs/heads/experiment/musaly-ai-secretary'
PLANNER_SHA='8c1cea88ddc9676423037a35f9420a7a092264a9af2bbb4c678faa0c764603e4'
PREDECESSOR='1d46a065f42cd7e9cea4d9e1e26833663d4d227f'
WORKFLOW='.github/workflows/musaly-qwen-hybrid-eval.yml'
PLANNER=ROOT.parent.parent/'app/src/main/java/com/musaly/secretary/ConstraintPlanner.java'
BRIDGE=ROOT/'java/com/musaly/secretary/PlannerBridge.java'
SYSTEM=('استخرج فقط ما ذكره المستخدم، ولا تخترع ولا تحسب ولا تنفذ. احفظ القيود السابقة. '
'أخرج JSON نهائياً: kind,text,window,tasks,workers. إذا نقصت معلومة: kind=clarify، text سؤال عربي، window=0 وقائمتان فارغتان. '
'للنص فقط: kind=draft، text المسودة مع توضيح أنها لم تحفظ، window=0 وقائمتان فارغتان. '
'للخطة: kind=plan، text فارغ، window بالدقائق، tasks: title,minutes,required,worker (self/first/second)، required للمطلوب أولاً أو اللازم أو الاستراحة المطلوبة فقط. '
'workers: worker,after بالدقائق من البداية.')
def obj(props):
    return {'type':'object','properties':props,'required':list(props),'additionalProperties':False}
S={'type':'string'}; I={'type':'integer'}
SCHEMA=obj({'kind':{'type':'string','enum':['clarify','plan','draft']},'text':S,'window':I,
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
        return WORKFLOW in (head.get('modified') or []) and WORKFLOW not in (head.get('added') or []) and WORKFLOW not in (head.get('removed') or [])
    # Exact predecessor + workflow-only path filter compensates for missing event file lists.
    return True

def gate():
    event_path=os.environ.get('GITHUB_EVENT_PATH')
    if not event_path or not approved(os.environ,json.loads(Path(event_path).read_text())):raise rt.Blocked('authorization')

class Duplicate(ValueError): pass
class Constant(ValueError): pass
def unique(pairs):
    d={}
    for k,v in pairs:
        if k in d: raise Duplicate()
        d[k]=v
    return d
def reject_constant(_): raise Constant()
def bounded_text(x,n,multiline=False):
    return type(x) is str and len(x)<=n and all(not(0xd800<=ord(c)<=0xdfff or (ord(c)<32 and not(multiline and c in '\n\t'))) for c in x)
def diagnose(raw):
    m={}
    def fail(code): return None,code,m
    if type(raw) is not str: return fail('raw-type')
    m['chars']=min(len(raw),4001)
    if len(raw)>4000: return fail('raw-size')
    s=raw.lstrip()
    m['prefix']='empty' if not s else 'object' if s[0]=='{' else 'array' if s[0]=='[' else 'fence' if s.startswith(chr(96)*3) else 'other'
    if m['prefix']!='object': return fail('prefix')
    depth=peak=0; quoted=escaped=False
    for c in raw:
        if quoted:
            if escaped: escaped=False
            elif c=='\\': escaped=True
            elif c=='"': quoted=False
        elif c=='"': quoted=True
        elif c in '[{':
            depth+=1; peak=max(peak,depth)
            if peak>12: m['depth']=13; return fail('depth')
        elif c in ']}': depth-=1
    m['depth']=peak
    try: x=json.loads(raw,object_pairs_hook=unique,parse_constant=reject_constant)
    except Duplicate: return fail('duplicate-key')
    except Constant: return fail('nonfinite')
    except (ValueError,RecursionError,TypeError): return fail('json-syntax')
    if type(x) is not dict: return fail('root-type')
    expected={'kind','text','window','tasks','workers'}
    m.update(root_keys=len(x),missing_keys=len(expected-set(x)),extra_keys=len(set(x)-expected))
    if set(x)!=expected: return fail('root-keys')
    kind=x['kind']
    if type(kind) is not str: return fail('kind-type')
    if kind not in ('clarify','plan','draft'): return fail('kind-enum')
    if type(x['text']) is not str: return fail('text-type')
    if not bounded_text(x['text'],700,True): return fail('text-bounds')
    window=x['window']
    if type(window) is not int: return fail('window-type')
    if not 0<=window<=1440: return fail('window-range')
    ts,ws=x['tasks'],x['workers']
    if type(ts) is not list or type(ws) is not list: return fail('array-type')
    m['task_count']=len(ts); m['worker_count']=len(ws)
    if len(ts)>12 or len(ws)>2: return fail('array-count')
    if kind!='plan':
        if window or ts or ws or not x['text'].strip(): return fail('nonplan-contract')
        return x,'schema-valid',m
    if x['text'] or not ts or not ws or window==0: return fail('plan-contract')
    workers={}
    for w in ws:
        if type(w) is not dict: return fail('worker-type')
        if set(w)!={'worker','after'}: return fail('worker-keys')
        who=w['worker']
        if type(who) is not str: return fail('worker-name-type')
        if who not in ('self','first','second'): return fail('worker-enum')
        if who in workers: return fail('worker-duplicate')
        if type(w['after']) is not int: return fail('worker-after-type')
        if not 0<=w['after']<window: return fail('worker-after-range')
        workers[who]=w['after']
    if set(workers) not in ({'self'},{'first','second'}): return fail('worker-scope')
    names=set()
    for t in ts:
        if type(t) is not dict: return fail('task-type')
        if set(t)!={'title','minutes','required','worker'}: return fail('task-keys')
        if not bounded_text(t['title'],120) or not t['title'].strip(): return fail('task-title')
        if type(t['minutes']) is not int: return fail('task-minutes-type')
        if not 1<=t['minutes']<=1440: return fail('task-minutes-range')
        if type(t['required']) is not bool: return fail('task-required-type')
        if type(t['worker']) is not str or t['worker'] not in workers: return fail('task-worker')
        n=norm(t['title'])
        if n in names: return fail('task-duplicate')
        names.add(n)
    return x,'schema-valid',m
def strict_json(raw): return diagnose(raw)[0]

TRANS=str.maketrans('٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹أإآةى','01234567890123456789اااهي')
def norm(s):return ' '.join(re.sub(r'[ً-ْٰـ]','',s.translate(TRANS)).casefold().strip().split())
def score(x,expected):
    if x['kind']!=expected['kind']:return False,'kind-mismatch'
    if x['kind']=='clarify':
        return (any(norm(t) in norm(x['text']) for t in expected['question_terms']) and ('؟' in x['text'] or '?' in x['text']) and all(any(norm(a) in norm(x['text']) for a in alternatives) for alternatives in expected.get('required_question_groups',[]))),'clarification-screen'
    if x['kind']=='draft':
        d=norm(x['text'])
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
        'chat_template_kwargs':{'enable_thinking':False},'reasoning_format':'deepseek','tool_choice':'none','parse_tool_calls':False,'cache_prompt':False,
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
            parsed,reason,metrics=diagnose(answer) if status=='final' else (None,'not-final',{})
            if status=='final':row['schema_diagnostic']={'category':reason,'metrics':metrics}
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
