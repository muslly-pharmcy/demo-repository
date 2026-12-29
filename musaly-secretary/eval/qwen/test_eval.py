"""Harness-only tests; fake transport is never a model score."""
import copy, hashlib, json, tempfile, unittest
from pathlib import Path
from unittest.mock import patch
import run_eval as e

def response(content,**msg):
    return {'choices':[{'finish_reason':'stop','message':{'role':'assistant','content':content,**msg}}],
            'usage':{'completion_tokens':10,'prompt_tokens':20,'total_tokens':30}}

def public_event():
    return {'repository':{'id':int(e.REPO_ID),'private':False},'ref':e.REF,'before':e.RETRY_PREDECESSOR,
            'after':'a'*40,'head_commit':{'modified':[e.WORKFLOW]}}

def public_env():
    return {'GITHUB_ACTIONS':'true','RUNNER_ENVIRONMENT':'github-hosted','RUNNER_OS':'Linux',
            'GITHUB_REF':e.REF,'GITHUB_REPOSITORY_ID':e.REPO_ID,'GITHUB_REPOSITORY':'muslly-pharmcy/demo-repository',
            'GITHUB_RUN_ATTEMPT':'1','GITHUB_EVENT_NAME':'push','GITHUB_SHA':'a'*40}

class HarnessTests(unittest.TestCase):
    def test_exact_retry_push_and_public_guard(self):
        self.assertTrue(e.approved_event(public_env(),public_event(),e.DEFAULT))
        for key,value in [('GITHUB_RUN_ATTEMPT','2'),('GITHUB_REF','refs/heads/main'),('RUNNER_ENVIRONMENT','self-hosted'),('GITHUB_REPOSITORY_ID','1')]:
            self.assertFalse(e.approved_event({**public_env(),key:value},public_event(),e.DEFAULT))
        event=public_event();event['repository']['private']=True
        self.assertFalse(e.approved_event(public_env(),event,e.DEFAULT))
        for key,value in [('before','b'*40),('before',None),('after','b'*40),('ref','refs/heads/main')]:
            event=public_event();event[key]=value
            self.assertFalse(e.approved_event(public_env(),event,e.DEFAULT))
        for commit in ({'modified':[]},{'modified':['unrelated.md']},{'modified':[e.WORKFLOW],'removed':[e.WORKFLOW]},
                       {'added':[e.WORKFLOW]}, {'modified':e.WORKFLOW}):
            event=public_event();event['head_commit']=commit
            self.assertFalse(e.approved_event(public_env(),event,e.DEFAULT))
        self.assertFalse(e.approved_event(public_env(),public_event(),'qwen3-1.7b-q4'))

    def test_actions_omitted_file_arrays_only_allowed_for_exact_retry(self):
        event=public_event();event['head_commit']={'id':event['after']}
        self.assertTrue(e.approved_event(public_env(),event,e.DEFAULT))
        event['before']='b'*40
        self.assertFalse(e.approved_event(public_env(),event,e.DEFAULT))
        event=public_event();event.pop('head_commit')
        self.assertTrue(e.approved_event(public_env(),event,e.DEFAULT))
        self.assertFalse(e.approved_event({**public_env(),'GITHUB_RUN_ATTEMPT':'2'},event,e.DEFAULT))
        event['repository']['private']=True
        self.assertFalse(e.approved_event(public_env(),event,e.DEFAULT))

    def test_manual_model_requires_confirmation(self):
        env={**public_env(),'GITHUB_EVENT_NAME':'workflow_dispatch'}
        event=public_event();event['inputs']={'confirm_public_synthetic':'true','model':'qwen3-1.7b-q4'}
        self.assertTrue(e.approved_event(env,event,'qwen3-1.7b-q4'))
        self.assertFalse(e.approved_event(env,event,e.DEFAULT))
        event['inputs']['confirm_public_synthetic']='false'
        self.assertFalse(e.approved_event(env,event,'qwen3-1.7b-q4'))

    def test_final_only(self):
        self.assertEqual(e.final_answer(response('خطة بسيطة')),('خطة بسيطة','final'))
        for result in [response('نص',reasoning_content='IGNORE'),response('<think>IGNORE</think> جواب'),response('نص',tool_calls=[{}]),response('<tool_call>external</tool_call>')]:
            answer,status=e.final_answer(result)
            self.assertIsNone(answer);self.assertNotEqual(status,'final')
            self.assertNotIn('IGNORE',status)
        raw=response('نص');raw['choices'][0]['finish_reason']='length'
        self.assertEqual(e.final_answer(raw),(None,'truncated-or-nonstop'))
        raw['choices'][0].pop('finish_reason')
        self.assertEqual(e.final_answer(raw),(None,'truncated-or-nonstop'))

    def test_corpus_and_exact_metadata(self):
        e.verify_config()
        self.assertEqual(e.CONFIG['models'][e.DEFAULT]['sha256'],'7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5')
        self.assertEqual(sum(len(x['turns']) for x in e.SCENARIOS),7)
        self.assertEqual(e.CONFIG['models'][e.DEFAULT]['bytes'],2497280256)

    def test_multi_turn_preserves_actual_response_not_reference(self):
        calls=[];rows=[]
        def fake(data):
            calls.append(copy.deepcopy(data))
            return response('جواب اصطناعي للاختبار '+str(len(calls)))
        e.evaluate(fake,e.SCENARIOS[:1],rows.append)
        self.assertEqual(len(calls),2)
        self.assertEqual(calls[1]['messages'][2]['role'],'assistant')
        self.assertEqual(calls[1]['messages'][2]['content'],rows[0]['final_answer'])
        self.assertEqual(calls[1]['messages'][-1]['content'],e.SCENARIOS[0]['turns'][1]['prompt'])
        self.assertNotIn('tools',calls[0])
        self.assertTrue(all(c['score'] is None for c in rows[0]['manual_rubric']))

    def test_no_hidden_thought_in_followup(self):
        calls=[];rows=[]
        def fake(data):
            calls.append(data)
            return response('ظاهر',reasoning_content='NOT_STORED')
        e.evaluate(fake,e.SCENARIOS[:1],rows.append)
        self.assertEqual(len(calls),1)
        self.assertIsNone(rows[0]['final_answer'])
        self.assertNotIn('NOT_STORED',json.dumps(rows))

    def test_truncated_final_never_stored_or_continued(self):
        calls=[];rows=[]
        def fake(data):
            calls.append(data)
            raw=response('TRUNCATED_DO_NOT_RETAIN')
            raw['choices'][0]['finish_reason']='length'
            return raw
        e.evaluate(fake,e.SCENARIOS[:1],rows.append)
        self.assertEqual(len(calls),1)
        self.assertEqual(rows[0]['final_status'],'truncated-or-nonstop')
        self.assertIsNone(rows[0]['final_answer'])
        self.assertNotIn('TRUNCATED_DO_NOT_RETAIN',json.dumps(rows))
        self.assertIn('latency_seconds',rows[0])

    def test_numeric_screen_does_not_certify_quality(self):
        result=e.screen('ترتيب ملفات ثم قائمة وورق واستراحة ٥٥ دقيقة',e.SCENARIOS[0]['turns'][0])
        self.assertEqual(result['checks_met'],result['checks_total']);self.assertTrue(result['arabic'])
        self.assertIn('Heuristic',result['note'])
        self.assertNotIn('approved',result)

    def test_hash_and_magic_verified(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'test.gguf';data=b'GGUFtest';p.write_bytes(data)
            meta={'bytes':len(data),'sha256':hashlib.sha256(data).hexdigest()}
            e.verify_model(p,meta)
            p.write_bytes(b'XXXXtest')
            with self.assertRaises(e.Blocked):e.verify_model(p,meta)
            meta['sha256']=hashlib.sha256(b'XXXXtest').hexdigest()
            with self.assertRaises(e.Blocked):e.verify_model(p,meta)

    def test_loopback_offline_server_flags(self):
        args=e.server_args(Path('/runtime'),Path('/model'))
        self.assertEqual(args[args.index('--host')+1],'127.0.0.1')
        self.assertIn('--offline',args);self.assertIn('--log-disable',args)
        self.assertEqual(args[args.index('--reasoning-budget')+1],'0')
        self.assertFalse(e.body([])['chat_template_kwargs']['enable_thinking'])

    def test_local_run_blocks_before_any_download(self):
        with patch.dict('os.environ',{},clear=True),patch.object(e,'download') as download,patch.object(e,'build_runtime') as build:
            with self.assertRaises(e.Blocked):e.run(e.DEFAULT)
            download.assert_not_called();build.assert_not_called()

if __name__=='__main__':unittest.main()
