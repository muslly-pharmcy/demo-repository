"""Harness-only tests; fake transport is never a model score."""
import copy, hashlib, json, tempfile, unittest
from pathlib import Path
from unittest.mock import patch
import run_eval as e

def response(content,**msg):
    return {'choices':[{'finish_reason':'stop','message':{'role':'assistant','content':content,**msg}}],
            'usage':{'completion_tokens':10,'prompt_tokens':20,'total_tokens':30}}

def public_event():
    return {'repository':{'id':int(e.REPO_ID),'private':False},'ref':e.REF,'before':e.REVIEWED_PREDECESSOR,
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
                       {'added':['unrelated.md']}, {'modified':e.WORKFLOW}):
            event=public_event();event['head_commit']=commit
            self.assertFalse(e.approved_event(public_env(),event,e.DEFAULT))
        self.assertFalse(e.approved_event(public_env(),public_event(),'qwen3-4b-q4'))
        event=public_event();event['head_commit']={'added':[e.WORKFLOW]}
        self.assertTrue(e.approved_event(public_env(),event,e.DEFAULT))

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

    def test_manual_model_requires_confirmation_and_exact_commit(self):
        env={**public_env(),'GITHUB_EVENT_NAME':'workflow_dispatch'}
        event=public_event();event['inputs']={'confirm_public_synthetic':'true','expected_sha':'a'*40}
        self.assertTrue(e.approved_event(env,event,e.DEFAULT))
        self.assertFalse(e.approved_event(env,event,'qwen3-4b-q4'))
        event['inputs']['expected_sha']='b'*40
        self.assertFalse(e.approved_event(env,event,e.DEFAULT))
        event['inputs']['expected_sha']='a'*40
        event['inputs']['confirm_public_synthetic']='false'
        self.assertFalse(e.approved_event(env,event,e.DEFAULT))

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
        self.assertEqual(e.CONFIG['models'][e.DEFAULT]['sha256'],'d98cdcbd03e17ce47681435b5150e34c1417f50b5c0019dd560e4882c5745785')
        self.assertEqual(sum(len(x['turns']) for x in e.SCENARIOS),7)
        self.assertEqual(e.CONFIG['models'][e.DEFAULT]['bytes'],5027783488)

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

    def test_exact_config_refuses_model_or_corpus_drift(self):
        with patch.dict(e.CONFIG,{'models':{**e.CONFIG['models'],'other':{}}}):
            with self.assertRaises(e.Blocked):e.verify_config()
        with patch.object(e,'EXPECTED_CORPUS_SHA','0'*64):
            with self.assertRaises(e.Blocked):e.verify_config()

    def test_resource_gate_holds_before_build_or_download(self):
        from collections import namedtuple
        usage=namedtuple('Usage','total used free')
        reserve=e.DISK_RESERVE+e.CONFIG['models'][e.DEFAULT]['bytes']
        with patch.object(e.shutil,'disk_usage',return_value=usage(0,0,reserve-1)),patch.object(e,'available_memory',return_value=e.RAM_AVAILABLE_MIN):
            with self.assertRaisesRegex(e.Blocked,'disk-reserve'):e.disk_gate(Path('/fictional'),e.CONFIG['models'][e.DEFAULT]['bytes'])
        with patch.object(e.shutil,'disk_usage',return_value=usage(0,0,reserve)),patch.object(e,'available_memory',return_value=e.RAM_AVAILABLE_MIN-1):
            with self.assertRaisesRegex(e.Blocked,'available-memory'):e.disk_gate(Path('/fictional'),e.CONFIG['models'][e.DEFAULT]['bytes'])
        with patch.object(e.shutil,'disk_usage',return_value=usage(0,0,reserve)),patch.object(e,'available_memory',return_value=e.RAM_AVAILABLE_MIN):
            e.disk_gate(Path('/fictional'),e.CONFIG['models'][e.DEFAULT]['bytes'])
        self.assertEqual(e.ADDRESS_SPACE_CAP,9*e.GIB)
        self.assertEqual(e.RAM_AVAILABLE_MIN,11*e.GIB)
        self.assertEqual(e.DISK_RESERVE,5*e.GIB)

    def test_generation_parameters_are_identical_to_4B(self):
        args=e.server_args(Path('/runtime'),Path('/model'))
        self.assertEqual(args[args.index('-c')+1],'2048')
        self.assertEqual(args[args.index('-n')+1],'384')
        self.assertEqual(args[args.index('-t')+1],'4')
        self.assertEqual(e.DURATION,120)
        payload=e.body([])
        self.assertEqual(payload['max_tokens'],384)
        self.assertEqual((payload['temperature'],payload['top_k'],payload['top_p'],payload['min_p'],payload['seed']),(.2,20,.9,0.0,43))
        self.assertNotIn('tools',payload)
        self.assertFalse(payload['parse_tool_calls'])

    def test_local_run_blocks_before_any_download(self):
        with patch.dict('os.environ',{},clear=True),patch.object(e,'download') as download,patch.object(e,'build_runtime') as build:
            with self.assertRaises(e.Blocked):e.run(e.DEFAULT)
            download.assert_not_called();build.assert_not_called()

if __name__=='__main__':unittest.main()
