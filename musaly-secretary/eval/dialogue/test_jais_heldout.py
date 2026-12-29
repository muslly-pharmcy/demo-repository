import unittest,os,subprocess,tempfile
from pathlib import Path
from unittest.mock import patch
import run_jais_heldout as h

def response(text='إجابة اصطناعية للاختبار', **extra):
    return {'choices':[{'finish_reason':'stop','message':{'role':'assistant','content':text,**extra}}]}

class HeldOut(unittest.TestCase):
    def test_validate_previous_and_heldout(self):
        h.validate()
        self.assertEqual(sum(len(s['turns']) for s in h.SCENARIOS),8)
        self.assertEqual(sum(len(t['manual']) for s in h.SCENARIOS for t in s['turns']),24)
        self.assertEqual(h.META,h.prior.META)
        self.assertEqual(h.RUNTIME,h.prior.RUNTIME)
        self.assertNotEqual(h.CORPUS_SHA,h.prior.CORPUS_SHA)
        self.assertIn(h.dialogue.SYSTEM,h.SYSTEM)
        self.assertIn('داخل الحوار',h.SYSTEM)
        self.assertIn('المجهول والافتراضات',h.SYSTEM)

    def test_all_turns_fresh_context_and_scores_unassigned(self):
        calls=[];rows=[]
        def fixture(data):
            calls.append(data);return response()
        h.evaluate(fixture,rows.append)
        self.assertEqual([len(x['messages']) for x in calls],[2,4]*4)
        self.assertEqual(len(rows),8)
        self.assertTrue(all(x['final_status']=='final' and len(x['manual_rubric'])==3 for x in rows))
        self.assertTrue(all(c['score'] is None for x in rows for c in x['manual_rubric']))
        self.assertTrue(all(x['max_tokens']==384 and not x['parse_tool_calls'] for x in calls))
        self.assertTrue(all(x['messages'][0]['content']==h.SYSTEM for x in calls))

    def test_reasoning_and_raw_marker_never_retained(self):
        rows=[];calls=[]
        def fixture(data):
            calls.append(data)
            return response('<ifm|think_faster> synthetic',reasoning_content='private fixture')
        h.evaluate(fixture,rows.append)
        self.assertEqual(len(calls),4)
        self.assertEqual([x['final_status'] for x in rows],['reasoning-discarded','blocked-by-invalid-previous-turn']*4)
        self.assertTrue(all(x['final_answer'] is None for x in rows))
        self.assertNotIn('private fixture',str(rows))

    def test_host_gate(self):
        env={'GITHUB_ACTIONS':'true','RUNNER_ENVIRONMENT':'github-hosted','RUNNER_OS':'Linux','GITHUB_EVENT_NAME':'push','GITHUB_RUN_ATTEMPT':'1','GITHUB_REF':h.REF,'GITHUB_REPOSITORY_ID':'1310508665','GITHUB_REPOSITORY':'muslly-pharmcy/demo-repository','GITHUB_SHA':'a'*40}
        event={'repository':{'id':1310508665,'private':False},'ref':h.REF,'before':h.PREDECESSOR,'after':'a'*40,'head_commit':{'added':[h.WORKFLOW]}}
        self.assertTrue(h.approved(env,event))
        self.assertFalse(h.approved({**env,'GITHUB_RUN_ATTEMPT':'2'},event))
        self.assertFalse(h.approved({**env,'RUNNER_ENVIRONMENT':'self-hosted'},event))
        self.assertFalse(h.approved(env,{**event,'before':h.prior.PREDECESSOR}))
        self.assertFalse(h.approved(env,{**event,'head_commit':{'modified':[h.WORKFLOW]}}))

    def test_real_nested_checkout(self):
        with tempfile.TemporaryDirectory() as work:
            root=Path(work);nested=root/'musaly-secretary/eval/dialogue';nested.mkdir(parents=True)
            def git(*args):
                return subprocess.check_output(['git',*args],cwd=root,text=True).strip()
            git('init','-q');git('config','user.email','fixture@example.test');git('config','user.name','Synthetic fixture')
            (nested/'fixture.py').write_text('# fixture')
            git('add','.');git('commit','-qm','predecessor');previous=git('rev-parse','HEAD')
            workflow=root/h.WORKFLOW;workflow.parent.mkdir(parents=True);workflow.write_text('fixture')
            git('add','.');git('commit','-qm','new workflow');head=git('rev-parse','HEAD')
            with patch.object(h,'ROOT',nested),patch.object(h,'PREDECESSOR',previous),patch.dict(os.environ,{'GITHUB_SHA':head}):
                h.require_checkout()
            workflow.write_text('changed')
            git('add','.');git('commit','-qm','modify existing workflow');new_head=git('rev-parse','HEAD')
            with patch.object(h,'ROOT',nested),patch.object(h,'PREDECESSOR',head),patch.dict(os.environ,{'GITHUB_SHA':new_head}):
                with self.assertRaisesRegex(h.base.Blocked,'workflow-not-new'):h.require_checkout()

if __name__=='__main__':unittest.main()
