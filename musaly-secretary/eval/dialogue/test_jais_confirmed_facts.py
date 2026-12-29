import copy,unittest
from unittest.mock import patch
import run_jais_confirmed_facts as h

def response(text='إجابة اصطناعية فقط',**extra):
    return {'choices':[{'finish_reason':'stop','message':{'role':'assistant','content':text,**extra}}]}

class Facts(unittest.TestCase):
    def test_validate_previous_corpus_and_pin(self):
        h.validate()
        self.assertEqual(len(h.SCENARIOS),4)
        self.assertEqual(sum(len(s['turns']) for s in h.SCENARIOS),8)
        self.assertEqual(h.META,h.prior.META)
        self.assertEqual(h.RUNTIME,h.prior.RUNTIME)

    def test_new_exact_gate(self):
        env={'GITHUB_ACTIONS':'true','RUNNER_ENVIRONMENT':'github-hosted','RUNNER_OS':'Linux','GITHUB_EVENT_NAME':'push','GITHUB_RUN_ATTEMPT':'1','GITHUB_REF':h.REF,'GITHUB_REPOSITORY_ID':'1310508665','GITHUB_REPOSITORY':'muslly-pharmcy/demo-repository','GITHUB_SHA':'a'*40}
        event={'repository':{'id':1310508665,'private':False},'ref':h.REF,'before':h.PREDECESSOR,'after':'a'*40,'head_commit':{'added':[h.WORKFLOW]}}
        self.assertTrue(h.approved(env,event))
        self.assertFalse(h.approved(env,{**event,'before':h.previous.PREDECESSOR}))
        self.assertFalse(h.approved({**env,'GITHUB_RUN_ATTEMPT':'2'},event))
        self.assertFalse(h.approved(env,{**event,'head_commit':{'modified':[h.WORKFLOW]}}))
        self.assertFalse(h.approved({**env,'RUNNER_ENVIRONMENT':'self-hosted'},event))

    def test_exact_known_unknown_totals(self):
        expected=[
            ('CLARIFY',30,None,None),('FITS',65,65,10),
            ('OVER_BUDGET',65,65,-15),('FITS',65,65,5),
            ('CLARIFY',0,None,None),('CLARIFY',0,None,None),
            ('CLARIFY',40,40,None),('OVER_BUDGET',40,40,-5)
        ]
        rows=[h.snapshot(t) for s in h.SCENARIOS for t in s['turns']]
        self.assertEqual([(p['state'],p['known_minutes'],p['total_minutes'],p['difference_minutes']) for p in rows],expected)
        self.assertTrue(all(not p['action_allowed'] and not p['persistence_allowed'] for p in rows))

    def test_fail_closed_inputs(self):
        original=h.SCENARIOS[0]['turns'][0]
        for field,value in [('confirmed',False),('confirmed',1),('available_minutes',True),('available_minutes',0),('available_minutes',1441),('tasks',[]),('tasks',[{'label':'x','minutes':20,'count':3}])]:
            invalid=copy.deepcopy(original);invalid[field]=value
            with self.assertRaises(ValueError):h.snapshot(invalid)
        for field,value in [('minutes',-1),('minutes',True),('count',False),('count',1001),('label','bad\\nlabel')]:
            invalid=copy.deepcopy(original);invalid['tasks'][0][field]=value
            with self.assertRaises(ValueError):h.snapshot(invalid)
        invalid=copy.deepcopy(original);invalid['tasks'].append(invalid['tasks'][0])
        with self.assertRaises(ValueError):h.snapshot(invalid)

    def test_new_snapshot_replaces_previous_no_model_authority(self):
        calls=[];rows=[]
        def fixture(data):
            calls.append(data);return response('Model text says 99999 minutes, not a confirmed fact.')
        orig=copy.deepcopy(h.SCENARIOS)
        h.evaluate(fixture,rows.append)
        self.assertEqual(h.SCENARIOS,orig)
        self.assertEqual([len(x['messages']) for x in calls],[2,4]*4)
        for i,row in enumerate(rows):
            self.assertEqual(row['confirmed_snapshot'],h.snapshot(orig[i//2]['turns'][i%2]))
            self.assertIn(row['rendered_snapshot'],calls[i]['messages'][-1]['content'])
            self.assertNotIn('99999',row['rendered_snapshot'])
            self.assertTrue(all(c['score'] is None for c in row['manual_rubric']))
        self.assertNotIn(rows[0]['rendered_snapshot'],calls[1]['messages'][-3]['content'])
        self.assertTrue(all(x['max_tokens']==384 and not x['parse_tool_calls'] for x in calls))

    def test_invalid_prior_turn_blocks_and_discards_reasoning(self):
        calls=[];rows=[]
        def fixture(data):
            calls.append(data);return response('fixture',reasoning_content='private synthetic trace')
        h.evaluate(fixture,rows.append)
        self.assertEqual(len(calls),1)
        self.assertEqual([x['final_status'] for x in rows],['reasoning-discarded']+['blocked-by-stop-gate']*7)
        self.assertTrue(all(x['final_answer'] is None for x in rows))
        self.assertNotIn('private synthetic trace',str(rows))

    def test_latency_hold_stops_remaining_inference(self):
        calls=[];rows=[]
        def fixture(data):
            calls.append(data);return response()
        with patch.object(h.time,'monotonic',side_effect=[0,60.1]):
            h.evaluate(fixture,rows.append)
        self.assertEqual(len(calls),1)
        self.assertEqual([r['final_status'] for r in rows],['latency-hold']+['blocked-by-stop-gate']*7)
        self.assertTrue(all(r['final_answer'] is None for r in rows))

if __name__=='__main__':unittest.main()
