import unittest
from pathlib import Path
import run_falcon as f
class FalconGate(unittest.TestCase):
 def setUp(self):
  self.env={'GITHUB_ACTIONS':'true','RUNNER_ENVIRONMENT':'github-hosted','RUNNER_OS':'Linux','GITHUB_EVENT_NAME':'push','GITHUB_RUN_ATTEMPT':'1','GITHUB_REF':f.REF,'GITHUB_REPOSITORY_ID':'1310508665','GITHUB_REPOSITORY':'muslly-pharmcy/demo-repository','GITHUB_SHA':'a'*40}
  self.event={'repository':{'id':1310508665,'private':False},'ref':f.REF,'before':f.PREDECESSOR,'after':'a'*40,'head_commit':{'added':[f.WORKFLOW]}}
 def test_validate_exact_corpus(self):f.validate()
 def test_gate(self):
  self.assertTrue(f.approved(self.env,self.event))
  for k,v in [('GITHUB_RUN_ATTEMPT','2'),('RUNNER_ENVIRONMENT','self-hosted'),('GITHUB_EVENT_NAME','workflow_dispatch'),('GITHUB_SHA','b'*40)]:
   self.assertFalse(f.approved({**self.env,k:v},self.event))
  for k,v in [('before','b'*40),('repository',{'id':1310508665,'private':True}),('head_commit',{'removed':[f.WORKFLOW]}),('head_commit',{'modified':[f.WORKFLOW]}),('head_commit',[]),('head_commit',False)]:
   self.assertFalse(f.approved(self.env,{**self.event,k:v}))
 def test_native_arguments(self):
  a=f.server_args(Path('/tmp/example-runtime'),Path('/tmp/example-weights'))
  self.assertNotIn('--chat-template-kwargs',a);self.assertIn('--offline',a)
  self.assertEqual(a[a.index('--host')+1],'127.0.0.1')
  self.assertEqual(a[a.index('-c')+1],'2048')
  self.assertEqual(a[a.index('-n')+1],'384')
 def test_payload(self):
  b=f.base.body([{'role':'user','content':'صنف تجريبي'}])
  c=f.payload(b); self.assertIn('chat_template_kwargs',b);self.assertNotIn('chat_template_kwargs',c)
  self.assertEqual(c['messages'],b['messages']);self.assertFalse(c['parse_tool_calls'])
  self.assertEqual(c['max_tokens'],384)
if __name__=='__main__':unittest.main()
