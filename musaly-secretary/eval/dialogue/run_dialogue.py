"""Isolated synthetic dialogue qualification; no access to phone or real data."""
from pathlib import Path
import argparse, json, os, re, subprocess, sys, tempfile, time, urllib.error
ROOT=Path(__file__).resolve().parent
if (ROOT.parent/'qwen'/'run_eval.py').is_file():
    sys.path.insert(0,str(ROOT.parent/'qwen'))
else:
    sys.path.insert(0,str(ROOT.parent/'musaly-qwen-real-eval-prototype/candidate/musaly-secretary/eval/qwen'))
import run_eval as base
MODEL='qwen3-4b-q4'
REF='refs/heads/experiment/musaly-ai-secretary'
PREDECESSOR='8ff7866c2a3badd9d3d5a3590ae8f06c8b8f4fa3'
WORKFLOW='.github/workflows/musaly-dialogue-only-eval.yml'
SYSTEM=('أنت مساعد محادثة محلي وشريك في التفكير للأعمال العادية. تحدث بالعربية الطبيعية أو اللهجة العدنية المفهومة. '
        'ناقش الخيارات ومزاياها وعيوبها، واسأل سؤالًا محددًا عندما تنقص المعلومات. '
        'تذكر ما قاله المستخدم في هذه المحادثة وصحح فهمك عندما يغير رأيه. '
        'لا تخترع تفاصيل أو مواعيد أو أشخاصًا، ولا تدّع تنفيذ أو حفظ أو إرسال أي شيء. '
        'الجدولة والحسابات الدقيقة تُراجع في مخطط منفصل بعد تأكيد المستخدم. '
        'أجب للمستخدم فقط بإجابة مختصرة طبيعية، ولا تعرض التفكير الداخلي.')
SCENARIOS=json.loads((ROOT/'scenarios.json').read_text())

def approved(env,event):
    repo=event.get('repository'); commit=event.get('head_commit')
    if not isinstance(repo,dict):
        return False
    if commit is None:
        commit={}
    after=event.get('after')
    if not isinstance(commit,dict):
        return False
    added,modified,removed=(commit.get(k) for k in ('added','modified','removed'))
    if any(v is not None and not isinstance(v,list) for v in (added,modified,removed)):
        return False
    return (env.get('GITHUB_ACTIONS')=='true' and env.get('RUNNER_ENVIRONMENT')=='github-hosted'
       and env.get('RUNNER_OS')=='Linux' and env.get('GITHUB_EVENT_NAME')=='push'
       and env.get('GITHUB_RUN_ATTEMPT')=='1' and env.get('GITHUB_REF')==REF
       and env.get('GITHUB_REPOSITORY_ID')=='1310508665'
       and env.get('GITHUB_REPOSITORY')=='muslly-pharmcy/demo-repository'
       and str(repo.get('id'))=='1310508665' and repo.get('private') is False
       and event.get('ref')==REF and event.get('before')==PREDECESSOR
       and isinstance(after,str) and re.fullmatch('[a-f0-9]{40}',after) is not None
       and after==env.get('GITHUB_SHA') and after!=PREDECESSOR
       and (added is None or WORKFLOW in added)
       and WORKFLOW not in (modified or []) and WORKFLOW not in (removed or []))

def validate():
    pins={'run_eval.py': '94a9ac435db2c015283e17da45f09a195c5ebe756474baa09749d6671ce30a2c', 'models.json': '11c866cebd9883704c78d696b82dff3b10d567674705114ed0fa431244dddc82', 'scenarios.json': '7c3343acbb07751fd4f58938d44db6c6f2a5704eb942e2ad6c326238183a7822'}
    if any(base.sha(base.ROOT/name)!=digest for name,digest in pins.items()):
        raise ValueError('canonical evaluator identity')
    base.verify_config()
    if len(SCENARIOS)!=4 or sum(len(s['turns']) for s in SCENARIOS)!=8:
        raise ValueError('corpus size')
    if len({s['id'] for s in SCENARIOS})!=4 or any(len(t['manual'])!=3 for s in SCENARIOS for t in s['turns']):
        raise ValueError('corpus rubric')

def evaluate(call,record):
    for scenario in SCENARIOS:
        messages=[{'role':'system','content':SYSTEM}]
        previous_valid=True
        for index,turn in enumerate(scenario['turns'],1):
            row={'scenario':scenario['id'],'turn':index,'prompt':turn['prompt'],
                 'manual_rubric':[{'criterion':c,'score':None} for c in turn['manual']]}
            if not previous_valid:
                row.update(final_status='blocked-by-invalid-previous-turn',final_answer=None)
                record(row)
                continue
            messages.append({'role':'user','content':turn['prompt']})
            start=time.monotonic()
            result=call(base.body([dict(m) for m in messages]))
            answer,status=base.final_answer(result)
            row.update(final_status=status,final_answer=answer,latency_seconds=round(time.monotonic()-start,3))
            record(row)
            previous_valid=status=='final'
            if previous_valid:
                messages.append({'role':'assistant','content':answer})

def run():
    validate()
    path=os.environ.get('GITHUB_EVENT_PATH')
    if not path or not approved(os.environ,json.loads(Path(path).read_text())):
        print('BLOCKED: exact first-attempt public hosted synthetic gate')
        return 3
    meta=base.CONFIG['models'][MODEL]; evidence=ROOT/'evidence'; evidence.mkdir(exist_ok=True)
    destination=evidence/'dialogue-4b.json'
    report={'synthetic':True,'model_id':MODEL,'model':meta,'runtime_commit':base.CONFIG['llama_commit'],
      'source_commit':os.environ['GITHUB_SHA'],'corpus_sha256':base.sha(ROOT/'scenarios.json'),
      'quality_approval':'MANUAL_REVIEW_REQUIRED','status':'UNEXECUTED','turns':[]}
    def save(): destination.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    def record(row): report['turns'].append(row); save()
    save()
    try:
        with tempfile.TemporaryDirectory(prefix='musaly-dialogue-',dir=os.environ['RUNNER_TEMP']) as d:
            work=Path(d)
            base.disk_gate(work,meta['bytes'])
            binary=base.build_runtime(work); model=base.download(work,meta)
            report.update(model_verified=True,runtime_binary_sha256=base.sha(binary),status='RUNNING'); save()
            proc=subprocess.Popen(base.server_args(binary,model),cwd=work,stdout=subprocess.DEVNULL,
                 stderr=subprocess.DEVNULL,preexec_fn=base.child_limits,
                 env={'PATH':os.environ['PATH'],'HOME':str(work),'LANG':'C.UTF-8','LLAMA_OFFLINE':'1'})
            try:
                base.await_ready(proc)
                evaluate(lambda payload:base.request('/v1/chat/completions',payload,base.DURATION),record)
            finally:
                proc.terminate()
                try: proc.wait(timeout=15)
                except subprocess.TimeoutExpired: proc.kill(); proc.wait(timeout=10)
        valid=sum(r['final_status']=='final' for r in report['turns'])
        report.update(final_turns=valid,expected_turns=8,status='INFERENCE_COMPLETED_REVIEW_REQUIRED' if valid==8 else 'INFERENCE_INCOMPLETE_HOLD')
        save(); return 0 if valid==8 else 2
    except (base.Blocked,OSError,urllib.error.URLError,ValueError,subprocess.SubprocessError,KeyError) as e:
        report.update(status='BLOCKED',failure_code=str(e) if isinstance(e,base.Blocked) else type(e).__name__)
        save(); return 2

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--run',action='store_true'); args=p.parse_args()
    if args.run: sys.exit(run())
    validate(); print('SOURCE CONFIG VALID; no inference')
