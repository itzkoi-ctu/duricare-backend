import importlib.util,unittest,tempfile,json,copy,threading,http.server,sys
from unittest.mock import patch
from pathlib import Path
sys.dont_write_bytecode=True
spec=importlib.util.spec_from_file_location('runner',Path(__file__).with_name('acceptance_runner.py'))
r=importlib.util.module_from_spec(spec);spec.loader.exec_module(r)
RECORD={'applicationHttpCap':70,'runtimeSeconds':1200,'operationA':'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa',
 'operationB':'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb','negativeOperation':'cccccccc-cccc-4ccc-8ccc-cccccccccccc',
 'fixtureCode':'TEST-FVC-LOCAL','syntheticConfigRef':'test-fvc-local'}
class Fake:
 def __init__(self):
  self.head={'farm':{'id':4},'version':'4','zoneCatalogHash':'a'*64,'zones':[{'id':41}],'items':[{'zoneId':41,'x':1,'y':2,'width':100,'height':100,'zIndex':0}],'unplacedZoneIds':[],'lastOperationId':'previous'}
  self.receipts={};self.assignment=None;self.calls=[];self.closed=False
 def transport(self,m,path,token,b):
  self.calls.append((m,path));data=json.loads(b) if b else None
  code,value=self.response(m,path,token,data)
  return code,r.encoded(value) if value is not None else b''
 def response(self,m,path,token,b):
  if token is None:return 401,{'error':'unauthorized'}
  if path=='/api/auth/me':return 200,{'id':11 if token=='admin' else 12,'email':'sensitive@example.invalid','role':'ADMIN' if token=='admin' else 'OWNER','farmId':None if token=='admin' else 4}
  if token=='owner':
   if m=='GET' and path=='/api/v2/farms/4/layout':return 200,copy.deepcopy(self.head)
   return 403,{'error':'forbidden'}
  if path.endswith('source-routing-contract'):return 200,{'grammar':'THREE_LEVEL_EXACT_ZONE','namespace':'orchard','messageKind':'metrics','zoneFilter':'+','sourceMetadataEnabled':True,'scopedWriterEnabled':False}
  if path=='/api/v2/farms/4/layout':
   if m=='GET':return 200,copy.deepcopy(self.head)
   old=self.receipts.get(b['operationId'])
   if old:return (200,old) if old['requestSha256']==r.canonical_hash(4,11,b) else (409,{'code':'FV_OPERATION_REUSED'})
   if self.head['version']!=b['expectedVersion']:return 409,{'code':'FV_LAYOUT_VERSION'}
   receipt={'farmId':4,'actorId':11,'operationId':b['operationId'],'appliedVersion':str(int(b['expectedVersion'])+1),
     'requestSha256':r.canonical_hash(4,11,b),'items':b['items'],'appliedAt':'2026-11-21T00:00:00Z'}
   self.receipts[b['operationId']]=receipt;self.head.update(version=receipt['appliedVersion'],lastOperationId=b['operationId'])
   return 200,receipt
  if '/layout/operations/' in path:
   op=path.split('/')[-1];return (200,self.receipts[op]) if op in self.receipts else (404,{'code':'FV_OPERATION_NOT_FOUND'})
  if path=='/api/zones':
   self.head['zones'].append({'id':52});self.head['unplacedZoneIds'].append(52)
   return 201,{'id':52,'farmId':4,'code':b['code']}
  if path.endswith('/sensors'):return 200,[{'id':71,'type':'TEMPERATURE','unit':'C'},{'id':72,'type':'SOIL_MOISTURE','unit':'%'}]
  if path.endswith('source-providers') and m=='POST':return 201,{'id':81}
  if path.endswith('source-streams') and m=='POST':return 201,{'id':91}
  if path.endswith('source-providers?limit=1') or path.endswith('source-streams?limit=1'):return 200,{'items':[],'page':{'nextAfterId':None}}
  if 'providerId=' in path:return 200,{'items':[{'id':91}],'page':{'nextAfterId':None}}
  if path.endswith('source-streams/91'):return 200,{'id':91,'acquisitionSupport':'REGISTRY_ONLY','latestAssignmentVersion':1 if self.assignment else 0,'currentAssignment':None if self.closed else self.assignment}
  if path.endswith('/assignments'):
   if b['sensorId']==72:return 409,{'error':'SOURCE_TARGET_MISMATCH'}
   if b['expectedVersion']==0 and self.assignment:return 409,{'error':'SOURCE_ASSIGNMENT_VERSION'}
   if b['expectedUnit']!='C':return 409,{'error':'SOURCE_UNIT_MISMATCH'}
   self.assignment={'id':101,'version':1,'zoneId':52,'farmId':4,'sensorId':71,'effectiveTo':None};return 200,self.assignment
  if '/assignments/current?' in path:self.closed=True;return 204,None
  if path.endswith('/sources'):return 200,[{**self.assignment,'effectiveTo':'2026-11-21T01:00:00Z' if self.closed else None}]
  raise AssertionError((m,path))
class RunnerTest(unittest.TestCase):
 def setUp(self):
  self.temp=tempfile.TemporaryDirectory(dir='E:/CTU/LuanVan/verification/farm-vis-001-closure-2026-11-21')
  self.addCleanup(self.temp.cleanup);self.fake=Fake()
 def session(self,record=None,transport=None,clock=None):
  kwargs={'transport':transport or self.fake.transport}
  if clock:kwargs['clock']=clock
  return r.Session(Path(self.temp.name)/'run',record or RECORD,**kwargs)
 def test_complete_metadata_only_flow_and_keep_geometry(self):
  s=self.session();original=copy.deepcopy(self.fake.head['items']);r.execute(s,'admin','owner')
  self.assertEqual(s.ledger['state'],'COMPLETED_API_ONLY');self.assertEqual(len(self.fake.receipts),2)
  self.assertEqual(self.fake.head['version'],'6');self.assertEqual(self.fake.head['items'],original)
  self.assertTrue(self.fake.closed);self.assertLess(s.ledger['attempted'],70)
 def test_lost_response_after_commit_stops_without_retry(self):
  def transport(m,p,t,b):
   result=self.fake.transport(m,p,t,b)
   if m=='PUT' and t=='admin':raise ConnectionError('deliberate local lost response')
   return result
  s=self.session(transport=transport)
  with self.assertRaises(r.UnknownOutcome):r.execute(s,'admin','owner')
  self.assertEqual(len(self.fake.receipts),1);self.assertEqual(s.ledger['steps'][-1]['status'],'UNKNOWN_OUTCOME')
  self.assertTrue(list(s.folder.glob('*operation-A-request.json')))
 def test_lost_response_before_commit_does_not_claim_rollback(self):
  s=self.session(transport=lambda *args:(_ for _ in ()).throw(TimeoutError()))
  with self.assertRaises(r.UnknownOutcome):s.call('unknown','PUT','/api/test','admin',{})
  self.assertEqual(s.ledger['attempted'],1);self.assertEqual(s.ledger['state'],'STOPPED')
 def test_http_cap_reserved_before_network(self):
  s=self.session(record={**RECORD,'applicationHttpCap':1});s.call('first','GET','/api/auth/me','admin')
  with self.assertRaises(r.Stop):s.call('second','GET','/api/auth/me','admin')
  self.assertEqual(len(self.fake.calls),1)
 def test_exact_body_and_attempt_on_disk_before_transport(self):
  holder={}
  def transport(m,p,t,b):
   s=holder['session'];ledger=json.loads((s.folder/'ledger.json').read_bytes())
   self.assertEqual(ledger['attempted'],1);self.assertEqual(ledger['steps'][-1]['status'],'SENDING')
   self.assertEqual(next(s.folder.glob('*-request.json')).read_bytes(),b)
   return 403,b'{"error":"forbidden"}'
  s=self.session(transport=transport);holder['session']=s
  s.call('body-check','PUT','/api/test','owner',{'expectedVersion':'9007199254740993'},403)
 def test_window_expires_no_extension(self):
  now=[0];s=self.session(clock=lambda:now[0]);s.start_budget();now[0]=1201
  with self.assertRaises(r.Stop):s.call('late','GET','/api/auth/me','admin')
  with self.assertRaises(r.Stop):s.start_budget()
 def test_operator_alarm_arms_only_after_preflight(self):
  s=self.session();s.hardDeadline=True
  with patch.object(r.signal,'setitimer',create=True) as timer,patch.object(r.signal,'signal') as install,\
       patch.object(r.signal,'SIGALRM',14,create=True),patch.object(r.signal,'ITIMER_REAL',0,create=True):
   self.assertFalse(timer.called);s.start_budget();timer.assert_called_once_with(0,1200)
   with self.assertRaises(TimeoutError):install.call_args.args[1](14,None)
 def test_shared_operator_deadline_is_not_refunded(self):
  now=[100];s=self.session(clock=lambda:now[0]);s.externalDeadline=150
  s.start_budget();self.assertEqual(s.deadline,150)
  now[0]=151
  with self.assertRaises(r.Stop):s.call('expired','GET','/api/auth/me','admin')
 def test_shared_window_already_expired_cannot_start(self):
  s=self.session(clock=lambda:200);s.externalDeadline=199
  with self.assertRaises(r.Stop):s.start_budget()
 def test_existing_ledger_refused(self):
  s=self.session()
  with self.assertRaises(FileExistsError):r.Session(s.folder,RECORD)
 def test_bad_identity_stops_before_writes(self):
  s=self.session()
  with self.assertRaises(r.Stop):r.execute(s,'owner','admin')
  self.assertEqual(len(self.fake.receipts),0)
 def test_registry_drift_stops_before_writes(self):
  def transport(m,p,t,b):
   if p.endswith('source-providers?limit=1'):return 200,r.encoded({'items':[{'id':5}],'page':{'nextAfterId':None}})
   return self.fake.transport(m,p,t,b)
  s=self.session(transport=transport)
  with self.assertRaises(r.Stop):r.execute(s,'admin','owner')
  self.assertEqual(len(self.fake.receipts),0)
 def test_scoped_gate_refused(self):
  def transport(m,p,t,b):
   c,v=self.fake.transport(m,p,t,b)
   if p.endswith('source-routing-contract'):
    x=json.loads(v);x['scopedWriterEnabled']=True;v=r.encoded(x)
   return c,v
  s=self.session(transport=transport)
  with self.assertRaises(r.Stop):r.execute(s,'admin','owner')
 def test_negative_unexpected_success_stops_immediately(self):
  s=self.session(transport=lambda *a:(200,b'{}'))
  with self.assertRaises(r.Stop):s.call('denied','PUT','/api/test','owner',{},403)
  self.assertEqual(s.ledger['steps'][-1]['status'],'FAIL')
 def test_tokens_and_email_never_persist(self):
  s=self.session();r.preflight(s,'admin','owner')
  text=''.join(x.read_text() for x in s.folder.glob('*.json'))
  self.assertNotIn('sensitive@example.invalid',text);self.assertNotIn('Bearer',text)
 def test_decimal_version_above_js_safe_integer_keeps_precision(self):
  b={'operationId':'test','expectedVersion':'9007199254740993','expectedZoneCatalogHash':'a'*64,'items':[]}
  self.assertNotEqual(r.canonical_hash(4,11,b),r.canonical_hash(4,11,{**b,'expectedVersion':'9007199254740992'}))

class HttpRunnerTest(RunnerTest):
 # Only these three methods are HTTP tests; inherited tests stay in RunnerTest.
 def server(self,redirect=False):
  fake=self.fake
  class Handler(http.server.BaseHTTPRequestHandler):
   def log_message(self,*args):pass
   def answer(self):
    if redirect:
     self.send_response(302);self.send_header('Location','/api/redirected');self.end_headers();return
    body=self.rfile.read(int(self.headers.get('Content-Length','0'))) or None
    token=self.headers.get('Authorization','').removeprefix('Bearer ') or None
    code,raw=fake.transport(self.command,self.path,token,body)
    self.send_response(code);self.send_header('Content-Type','application/json');self.send_header('Content-Length',str(len(raw)));self.end_headers();self.wfile.write(raw)
   do_GET=do_PUT=do_POST=do_DELETE=answer
  server=http.server.ThreadingHTTPServer(('127.0.0.1',0),Handler)
  thread=threading.Thread(target=server.serve_forever,daemon=True);thread.start()
  old=r.API;r.API='http://127.0.0.1:'+str(server.server_port)
  self.addCleanup(lambda:setattr(r,'API',old));self.addCleanup(server.server_close);self.addCleanup(server.shutdown)
 def test_real_local_http_sequence(self):
  self.server();s=r.Session(Path(self.temp.name)/'http',RECORD)
  r.execute(s,'admin','owner');self.assertEqual(s.ledger['state'],'COMPLETED_API_ONLY')
 def test_real_http_redirect_not_followed(self):
  self.server(True);s=r.Session(Path(self.temp.name)/'http',RECORD)
  with self.assertRaises(r.Stop):s.call('redirect','GET','/api/auth/me','admin')
  self.assertEqual(s.ledger['steps'][-1]['http'],302)
 def test_real_http_401_recorded(self):
  self.server();s=r.Session(Path(self.temp.name)/'http',RECORD)
  s.call('anonymous','GET','/api/v2/farms/4/layout',expected=401)
  self.assertEqual(s.ledger['steps'][-1]['status'],'PASS')

# Prevent duplicate inherited test counts; scopes must remain nonoverlapping.
for _name in list(RunnerTest.__dict__):
 if _name.startswith('test_') and _name not in HttpRunnerTest.__dict__:
  setattr(HttpRunnerTest,_name,None)
if __name__=='__main__':unittest.main(verbosity=2)
