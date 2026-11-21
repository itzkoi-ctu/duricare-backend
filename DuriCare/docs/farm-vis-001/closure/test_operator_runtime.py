"""Operator config helper rehearsal on synthetic files/Compose only, no real Docker."""
import unittest,tempfile,json,copy,importlib.util,io,contextlib,sys
from pathlib import Path
from unittest.mock import patch
sys.dont_write_bytecode=True
spec=importlib.util.spec_from_file_location('op',Path(__file__).with_name('operator_runtime.py'))
op=importlib.util.module_from_spec(spec);spec.loader.exec_module(op)
class OperatorTest(unittest.TestCase):
 def setUp(self):
  self.temp=tempfile.TemporaryDirectory(dir='E:/CTU/LuanVan/verification/farm-vis-001-closure-2026-11-21');self.addCleanup(self.temp.cleanup)
  self.root=Path(self.temp.name);self.env=self.root/'env';self.env.write_bytes(b'UNRELATED_SETTING=TEST\n')
  self.ca=self.root/'ca';self.ca.write_bytes(b'TEST_CA')
  self.before={'Image':'sha256:test','Config':{'Image':'release:test','Entrypoint':['java','-Xms256m','-Xmx1g','-jar','/app/app.jar'],
   'Env':['UNRELATED_SETTING=TEST'],'Labels':{'com.docker.compose.project.config_files':'a,b,c,d'}},
   'NetworkSettings':{'Networks':{'networkA':{},'networkB':{}}},
   'Mounts':[{'Source':str(self.ca),'Destination':x,'RW':False} for x in ['/a','/b','/c','/d']]}
  snapshot=op.snapshot(self.before)
  self.record={'composeFileHashes':{},'baselineEnvFileSha256':op.sha(self.env.read_bytes()),'runtimeSeconds':1200,'imageId':'sha256:test','imageTag':'release:test','composeFiles':['a','b','c','d'],'networks':['networkA','networkB'],
    'mounts':snapshot['mounts'],'readOnlyMountFileHashes':snapshot['readOnlyHashes'],'protectedRuntimeSettings':snapshot['settings'],'inputHashes':{}}
  self.rb=json.dumps(self.record).encode();(self.root/'EXECUTION-RECORD.json').write_bytes(self.rb)
 def invoke(self,mode=None,before=None,after=None,command=None):
  argv=['operator_runtime.py']
  if mode:argv += [mode,'--approved-record-sha256',op.sha(self.rb),'--approval-reference','HUMAN-LOCAL-FAKE']
  class Reply:
   status=200
   def __enter__(self):return self
   def __exit__(self,*a):pass
  with patch.object(op,'ROOT',self.root),patch.object(op,'ENV',self.env),patch('sys.argv',argv),\
   patch.object(op,'inspect',side_effect=[before or self.before,after or self.before]),\
   patch.object(op.subprocess,'run',side_effect=command),patch.object(op.os,'chown',create=True),\
   patch.object(op.urllib.request,'urlopen',return_value=Reply()),contextlib.redirect_stdout(io.StringIO()):
   op.main()
 def test_default_is_readonly(self):
  self.invoke();self.assertEqual(self.env.read_bytes(),b'UNRELATED_SETTING=TEST\n');self.assertFalse((self.root/'operator-state.json').exists())
 def test_enable_and_exact_restore_json_roundtrip(self):
  after=copy.deepcopy(self.before);after['Config']['Env'] += ['SOURCE_IDENTITY_METADATA_ENABLED=true','SOURCE_IDENTITY_SCOPED_WRITER_ENABLED=false']
  commands=[]
  self.invoke('--enable-approved',after=after,command=lambda args,**kw:commands.append(args))
  self.assertIn(b'SOURCE_IDENTITY_METADATA_ENABLED=true',self.env.read_bytes())
  self.assertEqual(len(commands),2);self.assertIn('--pull',commands[-1]);self.assertIn('never',commands[-1]);self.assertIn('--no-deps',commands[-1])
  self.invoke('--restore-off-approved',before=after,after=self.before)
  self.assertEqual(self.env.read_bytes(),b'UNRELATED_SETTING=TEST\n')
 def test_image_drift_refused_before_env_write(self):
  bad=copy.deepcopy(self.before);bad['Image']='sha256:other'
  with self.assertRaises(SystemExit):self.invoke('--enable-approved',before=bad)
  self.assertEqual(self.env.read_bytes(),b'UNRELATED_SETTING=TEST\n')
 def test_existing_key_refused_no_credential_overwrite(self):
  self.env.write_bytes(b'SOURCE_IDENTITY_METADATA_ENABLED=false\n')
  with self.assertRaises(SystemExit):self.invoke('--enable-approved')
  self.assertEqual(self.env.read_bytes(),b'SOURCE_IDENTITY_METADATA_ENABLED=false\n')
 def test_existing_ledger_refused(self):
  (self.root/'operator-state.json').write_text('{}')
  with self.assertRaises(SystemExit):self.invoke('--enable-approved')
 def test_mount_file_drift_refused(self):
  self.ca.write_bytes(b'OTHER')
  with self.assertRaises(SystemExit):self.invoke('--enable-approved')
  self.assertEqual(self.env.read_bytes(),b'UNRELATED_SETTING=TEST\n')
 def test_env_hash_drift_refused_before_write(self):
  self.env.write_bytes(b'UNRELATED_SETTING=CHANGED\n')
  with self.assertRaises(SystemExit):self.invoke('--enable-approved')
  self.assertEqual(self.env.read_bytes(),b'UNRELATED_SETTING=CHANGED\n')
 def test_compose_hash_drift_refused_before_write(self):
  compose=self.root/'compose';compose.write_bytes(b'changed')
  self.record['composeFileHashes']={str(compose):op.sha(b'reviewed')}
  self.rb=json.dumps(self.record).encode();(self.root/'EXECUTION-RECORD.json').write_bytes(self.rb)
  with self.assertRaises(SystemExit):self.invoke('--enable-approved')
  self.assertEqual(self.env.read_bytes(),b'UNRELATED_SETTING=TEST\n')
if __name__=='__main__':unittest.main(verbosity=2)
