"""Reviewed host-local pilot window. Install only during preparation; no auto-run."""
import argparse,datetime,hashlib,json,os,pathlib,subprocess,time,urllib.request,urllib.error
from diagnostic_capture import before_restore
ROOT=pathlib.Path(__file__).resolve().parent/'NOT_LIVE_BOUND'
CONTRACT_HASH='1262dd4d7907c1d6977f1f362f9c455a64351f1d284025142fee42f2249fde10'
sha=lambda b:hashlib.sha256(b).hexdigest()
def save(name,value):
 temp=ROOT/(name+'.tmp')
 with temp.open('w') as f:os.fchmod(f.fileno(),0o600);json.dump(value,f,indent=2)
 os.replace(temp,ROOT/name)
def load(name):return json.loads((ROOT/name).read_text())
def run(args,timeout=15,data=None):
 raise RuntimeError('UNBOUND_OFFLINE_CANDIDATE_NO_COMMAND_EXECUTION')

def containers():
 plan=load('plan.json');ids=run(['docker','ps','-a','--filter','label=com.docker.compose.project='+plan['project'],'--filter','label=com.docker.compose.service=backend','--format','{{.ID}}']).decode().split()
 assert len(ids)==1,'BACKEND_COUNT_DRIFT'
 return json.loads(run(['docker','inspect',ids[0]]))[0]
def env_of(b):return dict(x.split('=',1) for x in b['Config']['Env'] if '=' in x)
def validate_env(before,current,on):
 expected=dict(before)
 if on:expected['CROP_CARE_AI_ENABLED']='true'
 assert current==expected,'UNRELATED_ENVIRONMENT_DRIFT'
def files_unchanged(plan):
 assert sha(pathlib.Path(plan['envFile']).read_bytes())==plan['envFileSha256'],'ENV_FILE_DRIFT'
 for name,h in plan['composeHashes'].items():assert sha(pathlib.Path(name).read_bytes())==h,'COMPOSE_FILE_DRIFT'
def compose(on):
 plan=load('plan.json');args=['docker','compose','--project-name',plan['project'],'--project-directory',plan['appDirectory'],'--env-file',plan['envFile']]
 for name in plan['composeFiles']:args+=['-f',name]
 if on:args+=['-f',str(ROOT/'pilot.on.yml')]
 return args
def sql(text):
 plan=load('plan.json');raw=run(['docker','exec','-i',plan['postgresId'],'psql','-XqAt','-v','ON_ERROR_STOP=1','-U',plan['adminRole'],'-d',plan['database']],data=("BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;SET LOCAL statement_timeout='5s';SET LOCAL lock_timeout='2s';SET LOCAL search_path=public,pg_catalog;"+text+';ROLLBACK;').encode())
 return [json.loads(s) for s in raw.decode().splitlines() if s.startswith('{')]
def assert_cohort_existing_history_unchanged():
 found=sql("SELECT json_build_object('jobs',(SELECT count(*) FROM ccp_ai_job),'attempts',(SELECT count(*) FROM ccp_ai_attempt),'adoptions',(SELECT count(*) FROM ccp_ai_adoption),'activeJobs',(SELECT count(*) FROM ccp_ai_job WHERE state IN('ACCEPTED','CAPTURING','GENERATING','VALIDATING')),'newJobPresent',(SELECT count(*) FROM ccp_ai_job WHERE actor_id=3 AND proposal_id='32b93880-2c56-4527-86d3-edbfdf48b788'),'priorJobFingerprint',(SELECT md5(row_to_json(j)::text) FROM ccp_ai_job j WHERE actor_id=3 AND proposal_id='1872b42f-6be9-4ea8-adc0-577d845e5978'),'priorAttemptsFingerprint',(SELECT md5(COALESCE(jsonb_agg(to_jsonb(a) ORDER BY kind,ordinal)::text,'')) FROM ccp_ai_attempt a WHERE actor_id=3 AND proposal_id='1872b42f-6be9-4ea8-adc0-577d845e5978'),'profileId',p.id::text,'profileHash',p.snapshot_hash,'count',p.tree_count,'cycleVersion',c.version::text,'cycleProfile',c.profile_revision_id::text,'state',c.state,'history',c.history_epoch::text,'reconciled',c.reconciled_epoch::text) FROM ccp_cycle c JOIN LATERAL(SELECT * FROM ccp_profile_revision WHERE zone_id=c.zone_id ORDER BY revision DESC LIMIT 1)p ON true WHERE c.zone_id=1 AND c.state='OPEN'")
 assert len(found)==1;v=found[0];base=load('baseline.json')
 assert base['aiJobs']==1 and base['aiAttempts']==2 and base['adoptions']==0,'UNREVIEWED_BASELINE_COUNTS'
 assert v['jobs']==base['aiJobs'] and v['attempts']==base['aiAttempts'] and v['adoptions']==0 and v['activeJobs']==0 and v['newJobPresent']==0,'JOB_BUDGET_OR_CONCURRENCY_DRIFT'
 assert v['priorJobFingerprint']==base['priorJobFingerprint'] and v['priorAttemptsFingerprint']==base['priorAttemptsFingerprint'],'PRIOR_RESULT_CHANGED'
 assert v['profileId']==v['cycleProfile']==base['profileId'] and v['profileHash']==base['profileHash'] and v['count']==200 and v['cycleVersion']=='2' and v['state']=='OPEN' and v['history']==v['reconciled']=='0','COHORT_DRIFT'
def wait_health():
 end=time.monotonic()+90;consecutive=0
 while time.monotonic()<end:
  status=[]
  for path in ['/api/auth/csrf','/api/v2/care/capabilities?farmId=1']:
   try:
    with urllib.request.urlopen('http://127.0.0.1:8386'+path,timeout=3) as response:status.append(response.status)
   except urllib.error.HTTPError as e:status.append(e.code)
   except Exception:status.append(0)
  consecutive=consecutive+1 if status==[200,401] else 0
  if consecutive>=2:return {'csrf':200,'anonymousCapabilityDenied':401,'consecutive':2}
  time.sleep(2)
 raise AssertionError('HEALTH_NOT_READY')
def restore(reason):
 # Fence an ON service that was launched but has not acquired the lock yet.
 save('restore-request.json',{'reason':reason,'observedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat()})
 if not (ROOT/'runtime-env.before.json').exists():
  plan=load('plan.json');files_unchanged(plan);b=containers();assert b['Id']==plan['backendId'] and b['State']['Running']
  assert sha(json.dumps(env_of(b),sort_keys=True,separators=(',',':')).encode())==plan['envSha256']
  result={'status':'PILOT_RESTORED_OFF','neverOpened':True,'reason':reason,'aiEnabled':False,'remindersEnabled':False,'health':wait_health(),'observedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat()};save('restoration.json',result);save('window-state.json',result);return result
 plan=load('plan.json');files_unchanged(plan);b=containers();assert b['Image']==plan['imageId'],'IMAGE_DRIFT_REQUIRES_MANUAL_RECOVERY'
 current=env_of(b);before=load('runtime-env.before.json')
 if current==before and b['State']['Running']:
  result={'status':'PILOT_RESTORED_OFF','alreadyOff':True,'reason':reason,'image':plan['image'],'health':wait_health(),'aiEnabled':False,'remindersEnabled':False,'observedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat()};save('restoration.json',result);return result
 validate_env(before,current,True)
 # Capture while the exact ON container still exists; failure never blocks OFF.
 try:before_restore(ROOT,b)
 except Exception:pass
 save('window-state.json',{'status':'RESTORING_ORIGINAL_OFF','reason':reason,'observedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat()})
 run(compose(False)+['up','-d','--no-deps','--force-recreate','--no-build','--pull','never','backend'],timeout=100)
 b=containers();validate_env(before,env_of(b),False);assert b['State']['Running'] and b['Image']==plan['imageId']
 result={'status':'PILOT_RESTORED_OFF','alreadyOff':False,'reason':reason,'image':plan['image'],'health':wait_health(),'aiEnabled':False,'remindersEnabled':False,'observedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat()};save('restoration.json',result);save('window-state.json',result);return result
def open_window():
 raise RuntimeError('UNBOUND_OFFLINE_CANDIDATE_NO_WINDOW')

def main():
 print('{"status":"UNBOUND_OFFLINE_CANDIDATE_NOT_AUTHORIZED_FOR_LIVE"}')
 raise SystemExit(2)
if __name__=='__main__':main()
