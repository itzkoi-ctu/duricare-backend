"""Operator-owned TEST acceptance. Stdlib only; no provider, SQL, SSH or deployment.

Live writes require the exact reviewed record digest AND explicit HUMAN reference.
No automatic sequence retry, ledger reset, cleanup or new operation UUID on failure.
"""
from pathlib import Path
import argparse, copy, getpass, hashlib, json, os, signal, time, urllib.request, urllib.error

ROOT=Path(__file__).resolve().parent
API='https://duricare-api.koictu.id.vn'
def encoded(value): return json.dumps(value,ensure_ascii=False,separators=(',',':'),sort_keys=True).encode('utf-8')
def digest(value): return hashlib.sha256(value).hexdigest()
def durable(path,data):
    with path.open('wb') as f:f.write(data);f.flush();os.fsync(f.fileno())
class Stop(RuntimeError): pass
class UnknownOutcome(Stop): pass
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs): return None
def require(ok,code):
    if not ok: raise Stop(code)
def safe(value):
    if isinstance(value,dict):
        return {k:safe(v) for k,v in value.items() if k.lower() not in ['email','accesstoken','refreshtoken','password','initialpassword','configref','credentialbindingref','message','trace','stacktrace','detail']}
    if isinstance(value,list): return [safe(x) for x in value]
    return value
def canonical_hash(farm,actor,body):
    lines=['FVR1',str(farm),str(actor),body['expectedVersion'],body['expectedZoneCatalogHash']]
    for p in sorted(body['items'],key=lambda p:p['zoneId']):
        lines.append(','.join(str(p[k]) for k in ['zoneId','x','y','width','height','zIndex']))
    return digest(('\n'.join(lines)+'\n').encode())

class Session:
    def __init__(self,folder,record,transport=None,clock=time.monotonic):
        self.folder=Path(folder);self.folder.mkdir(parents=True,exist_ok=False)
        self.record=record;self.clock=clock;self.deadline=None;self.externalDeadline=None;self.hardDeadline=False;self.opener=urllib.request.build_opener(NoRedirect())
        self.transport=transport or self.http
        self.ledger={'attempted':0,'state':'PREFLIGHT','deadlineStarted':False,'steps':[],'bound':{},'final':'NOT_RUN'}
        self.save()
    def save(self):
        p=self.folder/'ledger.json';temp=self.folder/'ledger.json.tmp'
        durable(temp,encoded(self.ledger)+b'\n');temp.replace(p)
        if hasattr(os,'O_DIRECTORY'):
            fd=os.open(self.folder,os.O_DIRECTORY)
            try:os.fsync(fd)
            finally:os.close(fd)
    def start_budget(self):
        require(self.deadline is None,'WINDOW_ALREADY_STARTED')
        remaining=self.record['runtimeSeconds'] if self.externalDeadline is None else self.externalDeadline-self.clock()
        require(remaining>0,'SHARED_OPERATOR_WINDOW_EXPIRED')
        if self.hardDeadline:
            require(hasattr(signal,'setitimer'),'EXECUTION_REQUIRES_LINUX_OPERATOR_TERMINAL')
            signal.signal(signal.SIGALRM,lambda *_:(_ for _ in ()).throw(TimeoutError('GLOBAL_RUNTIME_LIMIT_OUTCOME_MAY_BE_UNKNOWN')))
            signal.setitimer(signal.ITIMER_REAL,remaining)
        self.deadline=self.clock()+remaining;self.ledger['deadlineStarted']=True
        self.ledger['state']='EXECUTING';self.save()
    def http(self,method,path,token,body):
        headers={'Accept':'application/json'}
        if token:headers['Authorization']='Bearer '+token
        if body is not None:headers['Content-Type']='application/json'
        request=urllib.request.Request(API+path,data=body,headers=headers,method=method)
        try:r=self.opener.open(request,timeout=10)
        except urllib.error.HTTPError as e:r=e
        with r:
            raw=r.read(262145)
            require(len(raw)<=262144,'RESPONSE_LIMIT')
            return r.code,raw
    def call(self,name,method,path,token=None,body=None,expected=200):
        require(self.ledger['attempted']<self.record['applicationHttpCap'],'HTTP_BUDGET_EXHAUSTED')
        require(self.deadline is None or self.clock()<self.deadline,'WINDOW_EXPIRED')
        require(self.externalDeadline is None or self.clock()<self.externalDeadline,'SHARED_OPERATOR_WINDOW_EXPIRED')
        require(path.startswith('/api/') and '://' not in path and '\\' not in path,'PATH_NOT_ALLOWED')
        data=None if body is None else encoded(body)
        index=self.ledger['attempted']+1
        prefix=f'{index:03d}-{name}'
        if data is not None:durable(self.folder/(prefix+'-request.json'),data)
        step={'name':name,'method':method,'path':path,'requestBodySha256':None if data is None else digest(data),'status':'SENDING'}
        self.ledger['attempted']=index;self.ledger['steps'].append(step);self.save() # durable reservation BEFORE network
        try:
            code,raw=self.transport(method,path,token,data)
        except Exception as e:
            step.update(status='UNKNOWN_OUTCOME',exceptionClass=type(e).__name__);self.ledger['state']='STOPPED';self.save()
            raise UnknownOutcome(name+': outcome unknown; retain exact body/UUID; do not rerun sequence') from None
        step.update(http=code,responseSha256=digest(raw),status='PASS' if code==expected else 'FAIL')
        value=json.loads(raw.decode('utf-8')) if raw.strip() else None
        (self.folder/(prefix+'-response-sanitized.json')).write_bytes(encoded(safe(value)))
        self.save()
        require(code==expected,name+':HTTP_UNEXPECTED; stop without cleanup')
        return value
    def bind(self,name,value):self.ledger['bound'][name]=value;self.save()
    def receipt(self,name,body,admin,actor):
        r=self.call(name,'PUT','/api/v2/farms/4/layout',admin,body)
        require(r['operationId']==body['operationId'] and r['actorId']==actor and r['farmId']==4,'RECEIPT_IDENTITY')
        require(r['requestSha256']==canonical_hash(4,actor,body),'RECEIPT_REQUEST_HASH')
        require(r['items']==sorted(body['items'],key=lambda x:x['zoneId']),'RECEIPT_ITEMS')
        require(r['appliedVersion']==str(int(body['expectedVersion'])+1),'RECEIPT_SUCCESSOR')
        return r

def preflight(s,admin,owner,ready=False):
    s.call('public-anonymous-preflight','GET','/api/v2/farms/4/layout',expected=401)
    a=s.call('admin-me','GET','/api/auth/me',admin)
    o=s.call('owner-me','GET','/api/auth/me',owner)
    require(a['role']=='ADMIN' and a.get('farmId') is None and isinstance(a['id'],int),'ADMIN_IDENTITY')
    require(o['role']=='OWNER' and o['farmId']==4,'OWNER_IDENTITY')
    before=s.call('layout-before','GET','/api/v2/farms/4/layout',admin)
    require(before['farm']['id']==4 and isinstance(before['version'],str) and before['version'].isdigit(),'LAYOUT_BINDING')
    require(before['items'] and len(before['zones'])<200,'EMPTY_OR_OVERSIZE_BASELINE')
    if ready:
        routing=s.call('routing-contract','GET','/api/v2/admin/source-routing-contract',admin)
        require(routing['sourceMetadataEnabled'] is True and routing['scopedWriterEnabled'] is False,'SOURCE_GATE')
        require(routing['grammar']=='THREE_LEVEL_EXACT_ZONE' and routing['zoneFilter']=='+','FIXTURE_TOPIC_ISOLATION_UNSUPPORTED')
    else:routing=None
    s.bind('baselineLayout',before);s.bind('adminId',a['id'])
    return a,before,routing

def execute(s,admin,owner):
    a,before,routing=preflight(s,admin,owner,True)
    # pin empty registry condition immediately before creating any fixture
    for name in ['source-providers','source-streams']:
        page=s.call('empty-'+name,'GET','/api/v2/admin/'+name+'?limit=1',admin)
        require(page['items']==[] and page['page']['nextAfterId'] is None,'REGISTRY_BASELINE_DRIFT')
    if s.deadline is None:s.start_budget()
    s.call('anonymous-layout','GET','/api/v2/farms/4/layout',expected=401)
    own=s.call('owner-layout','GET','/api/v2/farms/4/layout',owner)
    require(own['farm']['id']==4 and own['zones']==before['zones'] and own['items']==before['items'],'OWNER_LAYOUT_SCOPE')
    s.call('owner-foreign','GET','/api/v2/farms/3/layout',owner,expected=403)
    for path in ['/api/v2/admin/source-providers','/api/v2/admin/source-streams','/api/v2/admin/source-routing-contract','/api/v2/admin/source-streams/9223372036854775806',
                 '/api/v2/farms/4/layout/operations/'+s.record['operationA']]:
        s.call('owner-read-denial','GET',path,owner,expected=403)
    owner_body={'operationId':s.record['negativeOperation'],'expectedVersion':before['version'],'expectedZoneCatalogHash':before['zoneCatalogHash'],'items':before['items']}
    s.call('owner-invalid-layout','PUT','/api/v2/farms/4/layout',owner,{},403)
    s.call('owner-valid-layout','PUT','/api/v2/farms/4/layout',owner,owner_body,403)
    # No guessed success: prove current head unchanged after valid negative mutation.
    unchanged=s.call('head-after-denials','GET','/api/v2/farms/4/layout',admin)
    require(unchanged==before,'NEGATIVE_LAYOUT_CHANGED_STATE')
    body={'operationId':s.record['operationA'],'expectedVersion':before['version'],'expectedZoneCatalogHash':before['zoneCatalogHash'],'items':before['items']}
    receiptA=s.receipt('operation-A',body,admin,a['id']);s.bind('operationAReceipt',receiptA)
    replay=s.call('replay-A','PUT','/api/v2/farms/4/layout',admin,body)
    require(replay==receiptA,'REPLAY_CHANGED_RECEIPT')
    readA=s.call('receipt-A','GET','/api/v2/farms/4/layout/operations/'+body['operationId'],admin)
    require(readA==receiptA,'RECEIPT_READBACK')
    bodyB={**body,'operationId':s.record['operationB'],'expectedVersion':receiptA['appliedVersion']}
    receiptB=s.receipt('operation-B',bodyB,admin,a['id']);s.bind('operationBReceipt',receiptB)
    replay=s.call('replay-A-after-B','PUT','/api/v2/farms/4/layout',admin,body)
    require(replay==receiptA,'HISTORICAL_REPLAY_CHANGED')
    conflict=s.call('operation-reused','PUT','/api/v2/farms/4/layout',admin,{**body,'expectedVersion':receiptB['appliedVersion']},409)
    require(conflict['code']=='FV_OPERATION_REUSED','WRONG_REUSE_CODE')
    head=s.call('head-after-B','GET','/api/v2/farms/4/layout',admin)
    require(head['version']==receiptB['appliedVersion'] and head['lastOperationId']==s.record['operationB'] and head['items']==before['items'],'CURRENT_HEAD_NOT_B')
    code=s.record['fixtureCode']
    zone=s.call('create-fixture-zone','POST','/api/zones',admin,{'farmId':4,'code':code,'name':code,'area':1.0,'soilType':'TEST','variety':'TEST','plantingDate':'2026-01-01'},201)
    require(zone['farmId']==4 and zone['code']==code,'FIXTURE_ZONE_BINDING');s.bind('fixtureZone',zone)
    sensors=s.call('fixture-sensors','GET','/api/zones/'+code+'/sensors',admin)
    temp=next(x for x in sensors if x['type']=='TEMPERATURE');wrong=next(x for x in sensors if x['type']=='SOIL_MOISTURE')
    require(temp['unit']=='C','FIXTURE_UNIT');s.bind('fixtureSensor',temp)
    provider=s.call('create-provider','POST','/api/v2/admin/source-providers',admin,{'code':code,'adapterKind':'MQTT','configRef':s.record['syntheticConfigRef'],'displayName':code},201)
    s.bind('fixtureProvider',provider)
    topic=routing['namespace']+'/'+code+'/'+routing['messageKind']
    stream=s.call('create-stream','POST','/api/v2/admin/source-streams',admin,{'providerId':provider['id'],'nodeId':None,'topic':topic,'externalId':'TEMPERATURE','sensorType':'TEMPERATURE'},201)
    sid=stream['id'];s.bind('fixtureStream',stream)
    detail=s.call('stream-before','GET',f'/api/v2/admin/source-streams/{sid}',admin)
    require(detail['acquisitionSupport']=='REGISTRY_ONLY' and detail['latestAssignmentVersion']==0 and detail['currentAssignment'] is None,'FIXTURE_NOT_ISOLATED')
    inventory=s.call('fixture-page','GET','/api/v2/admin/source-streams?providerId='+str(provider['id'])+'&limit=1',admin)
    require(len(inventory['items'])==1 and inventory['items'][0]['id']==sid and inventory['page']['nextAfterId'] is None,'DISCOVERY_PAGE')
    assign={'sensorId':temp['id'],'expectedVersion':0,'expectedUnit':temp['unit'],'expectedExternalSensorId':None,'mqttTopic':topic,'reason':'TEST FARM-VIS closure metadata only','reactivatePolling':False}
    assignment=s.call('assign','POST',f'/api/v2/admin/source-streams/{sid}/assignments',admin,assign)
    require(assignment['zoneId']==zone['id'] and assignment['farmId']==4 and assignment['sensorId']==temp['id'] and assignment['version']==1,'ASSIGNMENT_SCOPE')
    s.bind('fixtureAssignment',assignment)
    for label,payload,expectedCode in [
        ('stale-assignment',assign,'SOURCE_ASSIGNMENT_VERSION'),
        ('wrong-unit',{**assign,'expectedVersion':1,'expectedUnit':'TEST_INVALID_UNIT'},'SOURCE_UNIT_MISMATCH'),
        ('wrong-type',{**assign,'expectedVersion':1,'sensorId':wrong['id']},'SOURCE_TARGET_MISMATCH')]:
        rejected=s.call(label,'POST',f'/api/v2/admin/source-streams/{sid}/assignments',admin,payload,409)
        require(rejected['error']==expectedCode,'WRONG_ASSIGNMENT_REJECTION')
    for label,payload in [('invalid',{}),('valid',{**assign,'expectedVersion':1})]:
        s.call('owner-'+label+'-assignment','POST',f'/api/v2/admin/source-streams/{sid}/assignments',owner,payload,403)
    s.call('owner-disable','DELETE',f'/api/v2/admin/source-streams/{sid}/assignments/current?version=1',owner,expected=403)
    detailAfter=s.call('detail-after-negatives','GET',f'/api/v2/admin/source-streams/{sid}',admin)
    require(detailAfter['currentAssignment']==assignment,'NEGATIVE_ASSIGNMENT_CHANGED_STATE')
    history=s.call('assigned-history','GET',f'/api/v2/zones/{code}/sources',admin)
    require(len(history)==1 and history[0]['id']==assignment['id'] and history[0]['effectiveTo'] is None,'ASSIGNMENT_HISTORY')
    s.call('disable','DELETE',f'/api/v2/admin/source-streams/{sid}/assignments/current?version=1',admin,expected=204)
    detail=s.call('closed-detail','GET',f'/api/v2/admin/source-streams/{sid}',admin)
    require(detail['latestAssignmentVersion']==1 and detail['currentAssignment'] is None and detail['acquisitionSupport']=='REGISTRY_ONLY','CLOSED_VERSION_LOST')
    history=s.call('closed-history','GET',f'/api/v2/zones/{code}/sources',admin)
    require(len(history)==1 and history[0]['effectiveTo'] is not None,'HISTORY_NOT_RETAINED')
    final=s.call('final-layout','GET','/api/v2/farms/4/layout',admin)
    require(final['version']==receiptB['appliedVersion'] and final['items']==before['items'] and zone['id'] in final['unplacedZoneIds'],'FINAL_LAYOUT')
    s.ledger.update(state='COMPLETED_API_ONLY',final='PASS_API_PENDING_SQL_UI_CONFIG_FINAL_CHECK',
        expectedFinal={'newLayoutReceipts':2,'geometryUnchanged':True,'fixtureZoneRetained':True,'fixtureAssignmentClosed':True,
          'fixtureProviderStreamRetained':True,'sourceMetadataEnabled':True,'scopedWriterEnabled':False,'realTelemetryTest':'NOT RUN'})
    s.save()

def main():
    p=argparse.ArgumentParser();p.add_argument('--preflight',action='store_true');p.add_argument('--execute-approved',action='store_true')
    p.add_argument('--readback-operation',choices=['A','B'])
    p.add_argument('--operator-state',type=Path)
    p.add_argument('--approved-record-sha256');p.add_argument('--approval-reference');p.add_argument('--output',type=Path,required=True)
    args=p.parse_args();recordBytes=(ROOT/'EXECUTION-RECORD.json').read_bytes();record=json.loads(recordBytes)
    require(sum([args.preflight,args.execute_approved,bool(args.readback_operation)])==1,'CHOOSE_EXACTLY_ONE_MODE')
    if args.execute_approved:
        require(args.approved_record_sha256==digest(recordBytes) and bool(args.approval_reference),'EXACT_HUMAN_APPROVAL_REQUIRED')
        require(hasattr(signal,'setitimer'),'EXECUTION_REQUIRES_LINUX_OPERATOR_TERMINAL')
        require(args.operator_state is not None,'SHARED_OPERATOR_LEDGER_REQUIRED')
        operator=json.loads(args.operator_state.read_bytes())
        require(operator['recordSha256']==digest(recordBytes) and operator['status']=='METADATA_ON_PERSISTED','OPERATOR_STATE_MISMATCH')
        require(time.monotonic()<operator['deadlineMonotonic'] and time.time()<operator['deadlineUnix'],'SHARED_OPERATOR_WINDOW_EXPIRED')
        for name,h in record['inputHashes'].items():require(digest((ROOT/name).read_bytes())==h,'INPUT_HASH_DRIFT:'+name)
    if args.readback_operation:
        require(args.output.is_dir() and (args.output/'ledger.json').is_file(),'ORIGINAL_EXECUTION_LEDGER_REQUIRED')
        original=json.loads((args.output/'ledger.json').read_bytes())
        require(original.get('recordSha256')==digest(recordBytes),'ORIGINAL_RECORD_MISMATCH')
        require(any(x['name']=='operation-'+args.readback_operation for x in original['steps']),'OPERATION_NOT_ATTEMPTED')
    admin=getpass.getpass('ADMIN access token (hidden): ');owner=getpass.getpass('OWNER Farm4 access token (hidden): ')
    s=Session(args.output/'readback' if args.readback_operation else args.output,
              {**record,'applicationHttpCap':3} if args.readback_operation else record)
    s.hardDeadline=args.execute_approved
    if args.execute_approved:
        s.externalDeadline=operator['deadlineMonotonic']
    try:
        if args.readback_operation:
            s.start_budget()
            me=s.call('admin-me','GET','/api/auth/me',admin);require(me['role']=='ADMIN','ADMIN_REQUIRED')
            path='/api/v2/farms/4/layout/operations/'+record['operation'+args.readback_operation]
            # 404 is deliberately an unresolved result; never a rollback assertion.
            r=s.call('exact-receipt-readback','GET',path,admin)
            s.ledger['final']='RECEIPT_FOUND_REVIEW_EXACT_BODY_HASH_BEFORE_CONTINUING';s.bind('receipt',r)
        elif args.preflight:
            preflight(s,admin,owner,False);s.ledger['final']='READONLY_PREFLIGHT_PASS_NOT_EXECUTION_APPROVAL';s.save()
        else:
            s.ledger['approvalReference']=args.approval_reference;s.ledger['recordSha256']=digest(recordBytes);s.save()
            s.start_budget();execute(s,admin,owner)
    except Exception as error:
        s.ledger['state']='STOPPED';s.ledger['final']=type(error).__name__;s.save()
        print('STOP:',str(error) if isinstance(error,Stop) else type(error).__name__)
        raise SystemExit(1)
    finally:
        if s.hardDeadline:signal.setitimer(signal.ITIMER_REAL,0)
        admin=owner=None
    print(json.dumps({'state':s.ledger['final'],'requests':s.ledger['attempted'],'tokensPersisted':False}))
if __name__=='__main__': main()
