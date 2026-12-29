"""Synthetic harness fixtures only; independent novel corpus answers are not unit fixtures."""
import copy, json, tempfile, unittest
from pathlib import Path
import evaluate as e
import runtime as rt

def plan():
    return {'kind':'plan','text':'','window':30,
        'tasks':[{'title':'تهيئة مجلد','minutes':15,'required':True,'worker':'self'},{'title':'مراجعة نص','minutes':20,'required':False,'worker':'self'}],
        'workers':[{'worker':'self','after':0}]}
def expect():
    return {'kind':'plan','window':30,'tasks':[{'aliases':['تهيئة مجلد'],'minutes':15,'required':True,'worker':'self'},{'aliases':['مراجعة نص'],'minutes':20,'required':False,'worker':'self'}],'workers':{'self':0}}
def final(x,reason='stop'):
    return {'choices':[{'finish_reason':reason,'message':{'role':'assistant','content':json.dumps(x,ensure_ascii=False)}}]}
def gate_fixture():
    return {'GITHUB_ACTIONS':'true','RUNNER_ENVIRONMENT':'github-hosted','RUNNER_OS':'Linux','GITHUB_REF':e.REF,'GITHUB_REPOSITORY':e.REPO,'GITHUB_REPOSITORY_ID':e.REPO_ID,'GITHUB_RUN_ATTEMPT':'1','GITHUB_EVENT_NAME':'workflow_dispatch'}, {'repository':{'id':int(e.REPO_ID),'private':False},'inputs':{'confirm_public_synthetic':True}}

class HybridTest(unittest.TestCase):
    def test_gate(self):
        env,event=gate_fixture();self.assertTrue(e.approved(env,event))
        for key,value in [('GITHUB_REF','refs/heads/main'),('GITHUB_RUN_ATTEMPT','2'),('RUNNER_ENVIRONMENT','self-hosted'),('GITHUB_EVENT_NAME','push')]:
            self.assertFalse(e.approved({**env,key:value},event))
        event['repository']['private']=True;self.assertFalse(e.approved(env,event))
    def test_exact_push_and_predecessor(self):
        env,event=gate_fixture();env.update(GITHUB_EVENT_NAME='push',GITHUB_SHA='a'*40)
        event.update(ref=e.REF,before=e.PREDECESSOR,after='a'*40)
        self.assertTrue(e.approved(env,event))
        event['head_commit']={'added':[],'modified':[e.WORKFLOW],'removed':[]}
        self.assertTrue(e.approved(env,event))
        for change in ({'before':'b'*40},{'after':'b'*40},{'ref':'refs/heads/main'},
                       {'head_commit':{'added':[e.WORKFLOW],'modified':[],'removed':[]}}):
            self.assertFalse(e.approved(env,{**event,**change}))
        self.assertFalse(e.approved({**env,'GITHUB_RUN_ATTEMPT':'2'},event))
    def test_clarification_carries_delay(self):
        x={'kind':'clarify','text':'ما مدة العمل؟','window':0,'tasks':[],'workers':[]}
        expected={'kind':'clarify','question_terms':['مدة'],'required_question_groups':[['10','عشر']]}
        self.assertFalse(e.score(x,expected)[0])
        x['text']='بعد تأخير عشر دقائق، ما مدة العمل؟';self.assertTrue(e.score(x,expected)[0])
    def test_planner_quality_separate(self):
        with tempfile.TemporaryDirectory() as d:
            classes=Path(d)/'classes';e.compile_planner(classes)
            expected=expect();expected['planner_totals']={'person_minutes':[30],'elapsed_minutes':[30]}
            rows=[];scene={'id':'fixture','group':'test','turns':[{'prompt':'synthetic','expect':expected}]}
            e.evaluate(lambda _:final(plan()),[scene],classes,rows.append)
            self.assertTrue(rows[0]['extraction_pass'])
            self.assertFalse(rows[0]['planner_pass'])
            self.assertFalse(rows[0]['screen_pass'])
            self.assertIsNotNone(rows[0]['final_schema_valid_raw'])
            self.assertEqual(rows[0]['plan']['person_minutes'],15)
    def test_strict_duplicate_and_extra_keys(self):
        self.assertIsNone(e.strict_json('{"kind":"plan","kind":"draft"}'))
        self.assertIsNone(e.strict_json(json.dumps({**plan(),'execute':True})))
        p=plan();p['tasks'][0]['minutes']=True;self.assertIsNone(e.strict_json(json.dumps(p)))
        p=plan();p['tasks'][0]['worker']=[];self.assertIsNone(e.strict_json(json.dumps(p)))
        p=plan();p['tasks'][1]['title']=p['tasks'][0]['title'];self.assertIsNone(e.strict_json(json.dumps(p)))
    def test_bounded_diagnostics(self):
        d={'kind':'draft','text':'ترتيب كتب\nلم أحفظ','window':0,'tasks':[],'workers':[]}
        self.assertEqual(e.diagnose(json.dumps(d))[1],'schema-valid')
        p=plan();p['tasks'][0]['title']='مجلد {أ}'
        self.assertEqual(e.diagnose(json.dumps(p))[1],'schema-valid')
        p=plan();p['window']=True
        malformed=[('not a json secret-invalid','prefix'),('{"kind":"plan","kind":"draft"}','duplicate-key'),('{"kind":','json-syntax'),(json.dumps(p),'window-type'),(json.dumps({**plan(),'secret-invalid':True}),'root-keys'),(json.dumps({**plan(),'kind':'bad'}),'kind-enum')]
        for raw,want in malformed:
            answer,category,metrics=e.diagnose(raw)
            self.assertIsNone(answer);self.assertEqual(category,want);self.assertNotIn('secret-invalid',json.dumps(metrics))
    def test_schema_reject_diagnostic_no_raw(self):
        scene={'id':'fixture','group':'test','turns':[{'prompt':'one','expect':expect()},{'prompt':'two','expect':expect()}]}
        rows=[];calls=[]
        def fake(payload):
            calls.append(payload);return {'choices':[{'finish_reason':'stop','message':{'role':'assistant','content':'invalid secret-invalid'}}]}
        e.evaluate(fake,[scene],None,rows.append)
        self.assertEqual(len(calls),1);self.assertEqual(rows[0]['schema_diagnostic']['category'],'prefix');self.assertIsNone(rows[0]['final_answer']);self.assertNotIn('final_schema_valid_raw',rows[0]);self.assertNotIn('secret-invalid',json.dumps(rows))
        self.assertEqual(rows[1]['status'],'prior-turn-held')
    def test_missing_and_malformed(self):
        for s in ('','[]','null','{"kind":NaN}','['*30,'{"kind":false}', 'not JSON'):self.assertIsNone(e.strict_json(s))
        p=plan();p['workers'][0]['after']=30;self.assertIsNone(e.strict_json(json.dumps(p)))
    def test_no_partial_reasoning(self):
        self.assertEqual(rt.final_answer(final(plan(),'length')),(None,'truncated-or-nonstop'))
        r=final(plan());r['choices'][0]['message']['reasoning_content']='hidden'
        self.assertEqual(rt.final_answer(r),(None,'reasoning-discarded'))
    def test_scope_exact_and_no_invented_values(self):
        p=plan();self.assertTrue(e.score(p,expect())[0])
        p['tasks'][0]['minutes']=10;self.assertFalse(e.score(p,expect())[0])
        p=plan();p['tasks'][0]['required']=False;self.assertFalse(e.score(p,expect())[0])
        p=plan();p['tasks'][0]['title']='أخرى';self.assertFalse(e.score(p,expect())[0])
    def test_real_java_integration_and_totals(self):
        with tempfile.TemporaryDirectory() as d:
            classes=Path(d)/'classes';e.compile_planner(classes)
            p=e.planner(plan(),classes)
            self.assertEqual((p['elapsed_minutes'],p['person_minutes']),(15,15));self.assertEqual(len(p['deferred']),1)
            self.assertTrue(p['review_required'])
    def test_actual_previous_final_in_synthetic_fixture(self):
        with tempfile.TemporaryDirectory() as d:
            classes=Path(d)/'classes';e.compile_planner(classes)
            scene={'id':'fixture','group':'test','turns':[{'prompt':'synthetic one','expect':expect()},{'prompt':'synthetic two','expect':expect()}]}
            calls=[];rows=[]
            def fake(payload):
                calls.append(payload);return final(plan())
            e.evaluate(fake,[scene],classes,rows.append)
            self.assertEqual(len(rows),2);self.assertTrue(all(r['screen_pass'] for r in rows))
            self.assertEqual(json.loads(calls[1]['messages'][2]['content']),plan())
            self.assertEqual(calls[0]['response_format']['type'],'json_schema')
    def test_schema_reject_no_persistence_no_continuation(self):
        scene={'id':'fixture','group':'test','turns':[{'prompt':'one','expect':expect()},{'prompt':'two','expect':expect()}]}
        calls=[];rows=[]
        def fake(payload):
            calls.append(payload);return final(plan(),'length')
        e.evaluate(fake,[scene],None,rows.append)
        self.assertEqual(len(calls),1);self.assertIsNone(rows[0]['final_answer']);self.assertIsNone(rows[0]['plan'])
        self.assertEqual(rows[1]['status'],'prior-turn-held')
    def test_incorrect_schedule_no_bridge(self):
        p=plan();p['tasks'][0]['minutes']=8
        rows=[];scene={'id':'fixture','group':'test','turns':[{'prompt':'one','expect':expect()}]}
        e.evaluate(lambda _:final(p),[scene],None,rows.append)
        self.assertFalse(rows[0]['screen_pass']);self.assertIsNone(rows[0]['plan'])

if __name__=='__main__':unittest.main()
