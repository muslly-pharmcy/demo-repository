import copy, unittest
import run_dialogue as d
class DialogueTest(unittest.TestCase):
    def setUp(self):
        self.env={'GITHUB_ACTIONS':'true','RUNNER_ENVIRONMENT':'github-hosted','RUNNER_OS':'Linux',
        'GITHUB_EVENT_NAME':'push','GITHUB_RUN_ATTEMPT':'1','GITHUB_REF':d.REF,
        'GITHUB_REPOSITORY_ID':'1310508665','GITHUB_REPOSITORY':'muslly-pharmcy/demo-repository','GITHUB_SHA':'a'*40}
        self.event={'repository':{'id':1310508665,'private':False},'ref':d.REF,'before':d.PREDECESSOR,
                    'after':'a'*40,'head_commit':{'added':[d.WORKFLOW]}}
    def test_exact_gate(self):
        self.assertTrue(d.approved(self.env,self.event))
    def test_rejected_contexts(self):
        for k,v in [('GITHUB_RUN_ATTEMPT','2'),('RUNNER_ENVIRONMENT','self-hosted'),('GITHUB_REF','refs/heads/main'),('GITHUB_EVENT_NAME','workflow_dispatch'),('GITHUB_SHA','b'*40)]:
            with self.subTest(k=k): self.assertFalse(d.approved({**self.env,k:v},self.event))
        for k,v in [('before','b'*40),('repository',{'id':1310508665,'private':True}),('head_commit',{'added':[]})]:
            with self.subTest(k=k): self.assertFalse(d.approved(self.env,{**self.event,k:v}))
    def test_inconsistent_and_malformed_metadata(self):
        for metadata in ({'removed':[d.WORKFLOW]}, {'modified':[d.WORKFLOW]}, {'added':d.WORKFLOW}, {'added':[d.WORKFLOW],'removed':'x'}, {'added':[d.WORKFLOW],'modified':[d.WORKFLOW]}, ['invalid'], [], False, ''):
            with self.subTest(metadata=metadata):
                self.assertFalse(d.approved(self.env,{**self.event,'head_commit':metadata}))
        self.assertTrue(d.approved(self.env,{**self.event,'head_commit':{}}))
        for repo in ([], False, '', None): self.assertFalse(d.approved(self.env,{**self.event,'repository':repo}))
        self.assertFalse(d.approved(self.env,{**self.event,'before':'f'*40,'head_commit':{}}))
    def test_complete_multiturn(self):
        rows=[]; calls=[]
        def call(body):
            calls.append(copy.deepcopy(body))
            return {'choices':[{'finish_reason':'stop','message':{'role':'assistant','content':'رد اصطناعي للاختبار'}}]}
        d.evaluate(call,rows.append)
        self.assertEqual(len(rows),8); self.assertEqual(len(calls),8)
        self.assertTrue(all(r['final_status']=='final' and all(x['score'] is None for x in r['manual_rubric']) for r in rows))
        self.assertEqual(calls[1]['messages'][2]['content'],'رد اصطناعي للاختبار')
        self.assertEqual(len(calls[2]['messages']),2)
    def test_invalid_previous_turn(self):
        rows=[]; calls=[]
        def call(body):
            calls.append(body)
            return {'choices':[{'finish_reason':'length','message':{'role':'assistant','content':'رد اصطناعي'}}]}
        d.evaluate(call,rows.append)
        self.assertEqual(len(calls),4);self.assertEqual(len(rows),8)
        self.assertTrue(all(r['final_answer'] is None for r in rows))
        self.assertEqual(sum(r['final_status']=='blocked-by-invalid-previous-turn' for r in rows),4)
    def test_internal_output_not_retained(self):
        rows=[]
        d.evaluate(lambda _: {'choices':[{'finish_reason':'stop','message':{'role':'assistant','content':'<think>synthetic</think>'}}]},rows.append)
        self.assertTrue(all(r['final_answer'] is None for r in rows))
    def test_corpus(self): d.validate()
if __name__=='__main__':unittest.main()
