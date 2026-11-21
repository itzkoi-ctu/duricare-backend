"""HUMAN/operator only. Default is read-only. Never run by the agent for setup.
Preserves current image, all four reviewed Compose files, mounts and networks.
"""
from pathlib import Path
import argparse,hashlib,json,os,subprocess,time,urllib.request
ROOT=Path(__file__).resolve().parent
ENV=Path('/opt/duricare/duricare-backend/DuriCare/.env.production')
def run(*args):return subprocess.check_output(args,stderr=subprocess.DEVNULL)
def sha(b):return hashlib.sha256(b).hexdigest()
def require(ok,msg):
    if not ok:raise SystemExit(msg)
def inspect():return json.loads(run('sudo','-n','docker','inspect','duricare-backend-1'))[0]
def snapshot(c):
    env=dict(x.split('=',1) for x in c['Config'].get('Env',[]) if '=' in x)
    return {'image':c['Image'],'tag':c['Config']['Image'],'entrypoint':c['Config']['Entrypoint'],
        'composeFiles':c['Config']['Labels'].get('com.docker.compose.project.config_files','').split(','),
        'networks':sorted(c['NetworkSettings']['Networks']),
        'mounts':sorted([[x['Source'],x['Destination'],x['RW']] for x in c['Mounts']]),
        'readOnlyHashes':{x['Destination']:sha(Path(x['Source']).read_bytes()) for x in c['Mounts'] if not x['RW']},
        'protectedEnvHash':sha('\n'.join(sorted(x for x in c['Config']['Env'] if not x.startswith(('SOURCE_IDENTITY_METADATA_ENABLED=','SOURCE_IDENTITY_SCOPED_WRITER_ENABLED=')))).encode()),
        'settings':{k:env.get(k) for k in ['FARM_VIS_ENABLED','SPRING_JPA_HIBERNATE_DDL_AUTO','SPRING_SQL_INIT_MODE',
          'KNOWLEDGE_IMPORT_ENABLED','KNOWLEDGE_PUBLICATION_WORKER_ENABLED','KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED',
          'KNOWLEDGE_GOVERNED_RETRIEVAL_ENABLED','KNOWLEDGE_PUBLICATION_BINDINGS_ENABLED','IOTLAB_ENABLED']},
        'sourceMetadataEnv':env.get('SOURCE_IDENTITY_METADATA_ENABLED'),'scopedEnv':env.get('SOURCE_IDENTITY_SCOPED_WRITER_ENABLED')}
def main():
    p=argparse.ArgumentParser();p.add_argument('--enable-approved',action='store_true');p.add_argument('--restore-off-approved',action='store_true')
    p.add_argument('--approved-record-sha256');p.add_argument('--approval-reference');args=p.parse_args()
    rb=(ROOT/'EXECUTION-RECORD.json').read_bytes();record=json.loads(rb);c=inspect();s=snapshot(c)
    require(s['image']==record['imageId'] and s['tag']==record['imageTag'],'STOP_IMAGE_DRIFT')
    require(s['composeFiles']==record['composeFiles'],'STOP_COMPOSE_DRIFT')
    require(s['networks']==sorted(record['networks']),'STOP_NETWORK_DRIFT')
    require(s['entrypoint']==['java','-Xms256m','-Xmx1g','-jar','/app/app.jar'],'STOP_ENTRYPOINT_DRIFT')
    require(s['mounts']==record['mounts'],'STOP_MOUNT_INVENTORY_DRIFT')
    require(s['readOnlyHashes']==record['readOnlyMountFileHashes'],'STOP_READONLY_MOUNT_CONTENT_DRIFT')
    require(s['settings']==record['protectedRuntimeSettings'],'STOP_PROTECTED_RUNTIME_FLAG_DRIFT')
    for path,h in record['composeFileHashes'].items():require(sha(Path(path).read_bytes())==h,'STOP_COMPOSE_CONTENT_DRIFT')
    require(not (args.enable_approved and args.restore_off_approved),'CHOOSE_ONE_MUTATION')
    if not args.enable_approved and not args.restore_off_approved:
        print(json.dumps({'status':'PREFLIGHT_PASS_NO_MUTATION','imageId':s['image'],'composeFiles':s['composeFiles'],
            'mountDestinations':[x[1] for x in s['mounts']],'sourceMetadataEnv':s['sourceMetadataEnv'],'scopedEnv':s['scopedEnv'],
            'envFileSha256':sha(ENV.read_bytes()),'recordSha256':sha(rb)}));return
    require(args.approved_record_sha256==sha(rb) and bool(args.approval_reference),'EXACT_HUMAN_APPROVAL_REQUIRED')
    for name,h in record['inputHashes'].items():require(sha((ROOT/name).read_bytes())==h,'STOP_INPUT_DRIFT:'+name)
    state=ROOT/'operator-state.json'
    begin=b'\n# FARM-VIS-001-CLOSURE approved metadata-only\n'
    block=begin+b'SOURCE_IDENTITY_METADATA_ENABLED=true\nSOURCE_IDENTITY_SCOPED_WRITER_ENABLED=false\n'
    raw=ENV.read_bytes()
    if args.enable_approved:
        require(sha(raw)==record['baselineEnvFileSha256'],'STOP_BASELINE_ENV_DRIFT')
        require(not state.exists(),'EXISTING_OPERATOR_LEDGER_NO_RESET')
        require(b'SOURCE_IDENTITY_METADATA_ENABLED=' not in raw and b'SOURCE_IDENTITY_SCOPED_WRITER_ENABLED=' not in raw,'STOP_EXISTING_KEY_REQUIRES_REVIEW')
        require(s['sourceMetadataEnv'] is None and s['scopedEnv'] is None,'STOP_BASELINE_NOT_OFF')
        data=raw+block
        ledger={'imageId':s['image'],'beforeEnvSha256':sha(raw),'enabledEnvSha256':sha(data),'before':s,'approvalReference':args.approval_reference,
          'recordSha256':sha(rb),'startedAtUnix':time.time(),'deadlineUnix':time.time()+record['runtimeSeconds'],
          'deadlineMonotonic':time.monotonic()+record['runtimeSeconds'],'status':'ENV_CHANGE_PENDING','startupHttpAttempts':0}
        state.write_text(json.dumps(ledger,indent=2)+'\n',encoding='utf-8');os.chmod(state,0o600)
    else:
        require(state.exists(),'MISSING_ORIGINAL_OPERATOR_LEDGER')
        ledger=json.loads(state.read_text());require(sha(raw)==ledger['enabledEnvSha256'] and raw.endswith(block),'STOP_ENV_DRIFT_NO_OVERWRITE')
        data=raw[:-len(block)];require(sha(data)==ledger['beforeEnvSha256'],'STOP_RESTORE_HASH')
    # Read/modify only the approved appended booleans; no env-file copies or values logged.
    st=ENV.stat();temp=ENV.with_name('.env.farmvis-closure.tmp');require(not temp.exists(),'EXISTING_TEMP')
    with temp.open('xb') as f:f.write(data);f.flush();os.fsync(f.fileno())
    os.chmod(temp,st.st_mode);os.chown(temp,st.st_uid,st.st_gid);temp.replace(ENV)
    ledger['status']='RECREATE_PENDING';state.write_text(json.dumps(ledger,indent=2)+'\n')
    cmd=['sudo','-n','env','DEPLOY_IMAGE='+s['tag'],'docker','compose','--project-name','duricare','--env-file',str(ENV)]
    for file in s['composeFiles']:cmd+=['-f',file]
    # Restore is a separately approved bounded fail-safe, not a fresh acceptance window.
    deadline=ledger['deadlineMonotonic'] if args.enable_approved else time.monotonic()+180
    require(time.monotonic()<deadline,'OPERATOR_WINDOW_EXPIRED')
    subprocess.run(cmd+['config','--quiet'],check=True,timeout=max(1,deadline-time.monotonic()))
    subprocess.run(cmd+['up','-d','--no-build','--pull','never','--no-deps','--force-recreate','backend'],check=True,timeout=max(1,deadline-time.monotonic()))
    for _ in range(15):
        require(time.monotonic()<deadline,'OPERATOR_WINDOW_EXPIRED')
        require(ledger['startupHttpAttempts']<30,'STARTUP_HTTP_CAP')
        ledger['startupHttpAttempts']+=1;state.write_text(json.dumps(ledger,indent=2)+'\n')
        try:
            with urllib.request.urlopen('http://127.0.0.1:8386/api/auth/csrf',timeout=3) as r:
                if r.status==200:break
        except Exception:pass
        time.sleep(min(3,max(0,deadline-time.monotonic())))
    else:raise SystemExit('STARTUP_NOT_READY; preserve state; operator restore-off requires exact approval')
    final=snapshot(inspect());prior=ledger['before']
    require(all(final[k]==prior[k] for k in ['image','entrypoint','composeFiles','networks','mounts','readOnlyHashes','protectedEnvHash']),'STOP_PROTECTED_CONFIG_CHANGED')
    if args.enable_approved:require(final['sourceMetadataEnv']=='true' and final['scopedEnv']=='false','STOP_FLAG_BINDING')
    else:require(final['sourceMetadataEnv'] is None and final['scopedEnv'] is None,'STOP_RESTORE_FLAGS')
    ledger['status']='METADATA_ON_PERSISTED' if args.enable_approved else 'RESTORED_EXACT_OFF_ENV';ledger['final']=final
    state.write_text(json.dumps(ledger,indent=2)+'\n');print(json.dumps({'status':ledger['status'],'imageId':final['image'],'secretsPrinted':False}))
if __name__=='__main__':main()
