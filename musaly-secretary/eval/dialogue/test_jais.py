import unittest,os,subprocess,tempfile
from unittest.mock import patch
from pathlib import Path
import run_jais as f
class JaisGate(unittest.TestCase):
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
  self.assertNotIn('--chat-template-kwargs',a);self.assertEqual(a[a.index('--reasoning-effort')+1],'low');self.assertIn('--offline',a);self.assertIn('--no-agent',a)
  self.assertEqual(a[a.index('--host')+1],'127.0.0.1')
  self.assertEqual(a[a.index('-c')+1],'2048')
  self.assertEqual(a[a.index('-n')+1],'384')
 def test_payload(self):
  b=f.base.body([{'role':'user','content':'صنف تجريبي'}])
  c=f.payload(b); self.assertIn('chat_template_kwargs',b);self.assertEqual(c['chat_template_kwargs'],{'reasoning_effort':'low'}); self.assertEqual(c['tool_choice'],'none')
  self.assertEqual(c['messages'],b['messages']);self.assertFalse(c['parse_tool_calls'])
  self.assertEqual(c['max_tokens'],384)
 def test_k2_native_markers_discarded(self):
  for marker in ('<ifm|think_faster>','<|tool_call_begin|>','<|analysis|>'):
   r={'choices':[{'finish_reason':'stop','message':{'role':'assistant','content':marker+' fixture'}}]}
   self.assertIsNone(f.base.final_answer(f.safe_reply(r))[0])
 def test_reasoning_is_not_returned_by_final_filter(self):
  r={'choices':[{'finish_reason':'stop','message':{'role':'assistant','content':'نص تجريبي','reasoning_content':'hidden fixture'}}]}
  self.assertEqual(f.base.final_answer(f.safe_reply(r)),(None,'reasoning-discarded'))
 def test_build_commands_and_identity(self):
  with tempfile.TemporaryDirectory() as work:
   root=Path(work); calls=[]
   def command(args,cwd,timeout):
    calls.append((args,cwd,timeout))
    if args[:2]==['cmake','--build']:
     binary=cwd/'build/bin/llama-server';binary.parent.mkdir(parents=True);binary.write_text('fixture only')
   with patch.object(f.base,'cmd',side_effect=command),patch.object(f.subprocess,'check_output',return_value=f.RUNTIME+'\n') as identity:
    result=f.build_runtime(root)
   self.assertEqual(result,root/'llama/build/bin/llama-server')
   identity.assert_called_once_with(['git','rev-parse','HEAD'],cwd=root/'llama',text=True,timeout=10)
   self.assertEqual(calls[1][0],['git','-c','protocol.file.allow=never','fetch','--depth=1','https://github.com/ggml-org/llama.cpp.git',f.RUNTIME])
   self.assertEqual(calls[2][0],['git','checkout','--detach','FETCH_HEAD'])
   config=calls[3][0]
   for disabled in ('LLAMA_USE_PREBUILT_UI','LLAMA_BUILD_UI','LLAMA_OPENSSL','LLAMA_SUBPROCESS','LLAMA_CONNECT','LLAMA_BUILD_APP','LLAMA_LLGUIDANCE','GGML_NATIVE','GGML_OPENMP'):
    self.assertIn('-D'+disabled+'=OFF',config)
   self.assertFalse(any('LLAMA_CURL' in arg for arg in config))
   self.assertEqual(calls[4][0],['cmake','--build','build','--target','llama-server','--parallel','4'])
  with tempfile.TemporaryDirectory() as work:
   with patch.object(f.base,'cmd') as command,patch.object(f.subprocess,'check_output',return_value='0'*40):
    with self.assertRaisesRegex(f.base.Blocked,'runtime-commit'):f.build_runtime(Path(work))
   self.assertEqual(command.call_count,3)
 def test_real_nested_checkout(self):
  with tempfile.TemporaryDirectory() as work:
   root=Path(work)
   nested=root/'musaly-secretary/eval/dialogue';nested.mkdir(parents=True)
   def git(*args):
    return subprocess.check_output(['git',*args],cwd=root,text=True).strip()
   git('init','-q')
   git('config','user.email','fixture@example.test');git('config','user.name','Synthetic fixture')
   (nested/'fixture.py').write_text('# synthetic')
   git('add','.');git('commit','-qm','predecessor')
   parent=git('rev-parse','HEAD')
   workflow=root/f.WORKFLOW;workflow.parent.mkdir(parents=True);workflow.write_text('fixture')
   git('add','.');git('commit','-qm','new workflow')
   head=git('rev-parse','HEAD')
   with patch.object(f,'ROOT',nested),patch.object(f,'PREDECESSOR',parent),patch.dict(os.environ,{'GITHUB_SHA':head}):
    f.require_checkout()
   workflow.write_text('modified fixture')
   git('add','.');git('commit','-qm','modify workflow')
   updated=git('rev-parse','HEAD')
   with patch.object(f,'ROOT',nested),patch.object(f,'PREDECESSOR',head),patch.dict(os.environ,{'GITHUB_SHA':updated}):
    with self.assertRaisesRegex(f.base.Blocked,'workflow-not-new'):f.require_checkout()
   with patch.object(f,'ROOT',nested),patch.object(f,'PREDECESSOR',parent),patch.dict(os.environ,{'GITHUB_SHA':updated}):
    with self.assertRaisesRegex(f.base.Blocked,'exact-single-parent-checkout'):f.require_checkout()
if __name__=='__main__':unittest.main()
