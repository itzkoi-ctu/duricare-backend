"""Private HUMAN operator for RAG-LIVE v2. check/draft are pure file operations.

No command grants itself authority. execute needs exact SHA + adjacent HUMAN
grant, performs credential/target preflight, THEN opens one fixed window. stop
uses saved IDs after expiry, never deletes volumes. No provider probe exists.
"""
from pathlib import Path
import argparse, contextlib, copy, hashlib, json, os, re, subprocess, time, uuid
import rag_live as core

require, load, local, sha, save = core.require, core.load, core.local, core.sha, core.save
ROOT_KEYS = {'format','executionId','stageId','proofMode','runtime','commands','identityPolicy','inputs','bindings','operator','protocolSha256'}
MODES = {'BOOTSTRAP':'bootstrap','PREPARE':'prepare','PUBLISH':'publish','PREPARE_REPLACEMENT':'prepare-replacement','SEED_LEGACY':'seed-legacy','PAIR_RECEIPT':'pair-receipt','VERIFY_INDEX':'verify','VERIFY_ACTIVE':'verify','VERIFY_REPLACEMENT':'verify','PUBLISH_REPLACEMENT':'publish-replacement','REVOKE_CURRENT':'revoke','SNAPSHOT':'canaries','STATUS':'serve','INIT_LEDGER':'init-ledger'}

def exact(obj, keys, code): require(type(obj) is dict and set(obj)==set(keys), code)
def integer(v, low, high, code): require(type(v) is int and low<=v<=high,code)
def atomic(path,value):
    path=local(path); raw=(json.dumps(value,ensure_ascii=False,indent=2)+'\n').encode('utf8')
    tmp=path.with_name(path.name+'.tmp')
    with tmp.open('xb') as f: f.write(raw);f.flush();os.fsync(f.fileno())
    os.replace(tmp,path)

@contextlib.contextmanager
def locked(path):
    """OS lock, released by process death. No stale PID unlocking heuristic."""
    with local(path).open('a+b') as f:
        f.seek(0);f.write(b'0');f.flush();f.seek(0)
        if os.name=='nt':
            import msvcrt
            msvcrt.locking(f.fileno(),msvcrt.LK_NBLCK,1)
        else:
            import fcntl
            fcntl.flock(f.fileno(),fcntl.LOCK_EX|fcntl.LOCK_NB)
        try: yield
        finally:
            if os.name=='nt':f.seek(0);msvcrt.locking(f.fileno(),msvcrt.LK_UNLCK,1)
            else:fcntl.flock(f.fileno(),fcntl.LOCK_UN)

def check(path,expected):
    path=local(path);r=load(path);digest=sha(path.read_bytes());require(digest==expected,'EXACT_RECORD_SHA_REQUIRED')
    exact(r,ROOT_KEYS,'REAL_RECORD_KEYS');require(r['format']=='RAG-LIVE-REAL-2' and r['proofMode']=='REAL_TRANSPORT_ONLY','OFFLINE_RECORD_NOT_REAL')
    uuid.UUID(r['executionId']);stage=r['stageId'];require(stage in ('S0','S1','S2','S3','S4','S5A','S5B','S5'),'REAL_STAGE')
    protocol=Path(__file__).parent/'live_runtime/META-INF/rag-live-real-protocol.json'
    require(sha(protocol.read_bytes())==r['protocolSha256'],'PROTOCOL_DRIFT');p=load(protocol)['stages'][stage];v=r['runtime']
    require(v['format']=='RAG-CONTROL-1' and v['scope']=='REAL_TEST' and v['stage']==p['runtimeStage'] and v['flags']==p['flags'],'REAL_STAGE_FLAGS')
    # Reuse the existing complete local namespace/profile validation with an
    # in-memory DISPOSABLE view; no temporary authority file or trusted bypass.
    for field in ('source','target','docker','policy','flags','limits','window','billing','model','provider','fixtures','corpus','queries','queryWhen','credentials'):
        require(field in v,'RUNTIME_FIELD')
    require(set(v)<= {'format','scope','stage','source','target','docker','policy','flags','limits','window','billing','model','provider','fixtures','corpus','queries','queryWhen','credentials','identity','queryBinding'},'RUNTIME_KEYS')
    require(all(type(x) is bool for x in v['flags'].values()),'FLAGS_BOOLEAN')
    exact(v['window'],{'id','limits'},'WINDOW_KEYS');exact(v['window']['limits'],core.COUNTERS,'AGGREGATE_KEYS');require(re.fullmatch(r'[a-f0-9]{64}',v['window']['id']),'WINDOW_ID')
    require(set(r['bindings'])<={'mode','setupRecordSha256','targetManifestSha256','fixturesSha256','creationReceiptSha256','preparationRecordSha256','replacementProducerRecordSha256','providerProofSha256'} and r['bindings']['mode']==('NEW_OWNED' if stage=='S0' else 'BOUND_FROM_SETUP'),'BINDING_KEYS')
    exact(r['operator'],{'driverSha256','groupRecordFiles','wallSeconds','dockerOps','preflightOps','queryTimeoutMillis','entrypoint'},'OPERATOR_KEYS');require(r['operator']['entrypoint']=='ctu.project.DuriCare.knowledge.governance.LiveRuntime','ENTRYPOINT')
    exact(r['inputs'],{'legacy','primary','replacement','queries','legacyPointId'},'INPUT_KEYS')
    require(v['source']['commit']==(core.OLD if stage=='S5' else core.BASE),'SOURCE_BASE')
    exact(v['source'],{'commit','imageId','appJarSha256','helperJarSha256'},'SOURCE_KEYS')
    require(all(re.fullmatch(r'[a-f0-9]{64}',v['source'][k]) for k in ('appJarSha256','helperJarSha256')),'ARTIFACT_HASH')
    require(v['policy']==dict(ddlAuto='validate',sqlInit='never',qdrantInitializeSchema=False,ingestOnStartup=False),'UNSAFE_STARTUP')
    require(v['model']==dict(id='gemini-embedding-001',revision='001',dimension=3072,distance='COSINE'),'MODEL_PROFILE')
    require(v['provider']=={'origin':'https://generativelanguage.googleapis.com:443'} and v.get('queryBinding','NATIVE')=='NATIVE','PROVIDER_PROFILE')
    require(v['billing']=={'mode':'FREE_TIER_ONLY'} and v['limits']['maxCostUsd']=='0','FREE_ONLY')
    exact(v['limits'],set(core.COUNTERS)|{'wallSeconds','maxTokensPerText','maxCostUsd'},'LIMIT_KEYS')
    for k in core.COUNTERS:integer(v['limits'][k],0,10000,'LIMIT');integer(v['window']['limits'][k],0,10000,'AGGREGATE_LIMIT')
    require(v['limits']['llmHttp']==v['limits']['fallbackHttp']==0,'LLM_NOT_APPROVED')
    if p['providerForbidden']:require(all(v['limits'][k]==0 for k in ('providerHttp','embeddingRequests','embeddingTexts','embeddingTokens','documentEmbeddings','queryEmbeddings')),'PROVIDER_FORBIDDEN')
    integer(v['limits']['wallSeconds'],1,600,'WALL');require(v['limits']['maxTokensPerText']==128,'TOKEN_POLICY')
    t=v['target'];exact(t,{'dbName','schema','role','jdbcUrl','vectorHost','vectorPort','apiOrigin','vectorRestOrigin','collection','legacyCollection','pgContainer','vectorContainer','appContainer','budgetVolume','dataVolume'},'TARGET_KEYS')
    for k in ('schema','role','collection','legacyCollection'):require(re.fullmatch(r'rag_control_[a-z0-9_]{1,45}',t[k]),'IDENTIFIER')
    for k in ('pgContainer','vectorContainer','appContainer','budgetVolume','dataVolume'):require(re.fullmatch(r'duricare-rag-live-[a-z0-9-]{4,55}',t[k]),'DOCKER_NAME')
    require(len({t[k] for k in ('pgContainer','vectorContainer','appContainer','budgetVolume','dataVolume')})==5,'DISTINCT_NAMES')
    require(re.fullmatch(r'duricare_rag_control_[a-z0-9_]+_test',t['dbName']) and t['jdbcUrl']=='jdbc:postgresql://127.0.0.1:5432/'+t['dbName'],'LOCAL_DATABASE')
    require(t['apiOrigin']=='http://127.0.0.1:8080' and t['vectorRestOrigin']=='http://127.0.0.1:6333' and t['vectorHost']=='127.0.0.1' and t['vectorPort']==6334 and t['collection']!=t['legacyCollection'],'LOCAL_TARGETS')
    exact(v['docker'],{'postgresImageId','vectorImageId','networkMode'},'DOCKER_KEYS');require(v['docker']['networkMode']=='bridge','NEW_LOCAL_BRIDGE_ONLY')
    for image in (v['source']['imageId'],v['docker']['postgresImageId'],v['docker']['vectorImageId']):require(re.fullmatch(r'sha256:[a-f0-9]{64}',image),'IMMUTABLE_IMAGE')
    exact(v['credentials'],{'database','admin','jwt','embedding','postgres'},'CREDENTIAL_KEYS')
    require(v['credentials']['embedding']=='GEMINI_API_KEY' and all(re.fullmatch(r'[A-Z][A-Z0-9_]{2,80}',x) for x in v['credentials'].values()),'PRIVATE_REFERENCES_ONLY')
    require(v['queries']==[],'NO_REPLAYABLE_STARTUP_QUERIES')
    policy=copy.deepcopy(r['identityPolicy']);ph=policy.pop('policySha256');encoded=json.dumps(policy,sort_keys=True,ensure_ascii=False,separators=(',',':'))
    require(sha(('RAG-LIVE-POLICY-2\n'+encoded).encode('utf8'))==ph,'IDENTITY_POLICY_HASH')
    require(policy==dict(kind='NEW_MATCHED_TEST_PAIR',servedRevisionAssurance='METADATA_ONLY_NO_IMMUTABLE_ATTESTATION',existingLegacyIdentity='UNKNOWN',modelId='gemini-embedding-001',metadataRevision='001',dimension=3072,distance='COSINE',documentTask='RETRIEVAL_DOCUMENT',queryTask='RETRIEVAL_QUERY',maxUtf8Bytes=1024,maxTokensPerText=128,adapter='google-genai-1.65.0/SpringAiPublicationEmbedding'),'IDENTITY_POLICY')
    for name in ('legacy','primary','replacement'):
        x=r['inputs'][name];exact(x,{'text','sha256'},'INPUT_KEYS');require(0<len(x['text'].encode('utf8'))<=1024 and sha(x['text'].encode('utf8'))==x['sha256'],'INPUT_BYTES')
    uuid.UUID(r['inputs']['legacyPointId']);require(type(r['inputs']['queries']) is dict,'QUERIES')
    for k,value in r['inputs']['queries'].items():require(re.fullmatch(r'QUERY_[A-Z_]{1,40}',k) and 0<len(value.encode('utf8'))<=1024,'QUERY_POLICY')
    require(type(r['commands']) is list and len(r['commands'])==len(set(r['commands'])) and set(r['commands'])<=set(MODES)|{'PREFLIGHT','PROVISION','INIT_BUDGET','RESTRICT_ROLE','START_APP','RESUME','STOP','CANCEL','STATUS','VERIFY'}|set(r['inputs']['queries']),'COMMANDS')
    integer(r['operator']['wallSeconds'],1,1800,'OPERATOR_WALL');integer(r['operator']['dockerOps'],1,1000,'DOCKER_CAP');integer(r['operator']['preflightOps'],1,80,'PREFLIGHT_CAP');require(r['operator']['queryTimeoutMillis']==90000,'QUERY_TIMEOUT')
    manifest=path.parent/'driver-manifest.json';require(sha(manifest.read_bytes())==r['operator']['driverSha256'],'DRIVER_MANIFEST_DRIFT')
    for name,d in load(manifest)['files'].items():
        source=(Path(__file__).parent/name).resolve();require(source.is_relative_to(Path(__file__).parent.resolve()) and sha(source.read_bytes())==d,'DRIVER_SOURCE_DRIFT')
    return r,digest

def grant(path,r,digest,action,now=None):
    now=int(time.time()*1000) if now is None else now;a=load(path.parent/'APPROVAL.json')
    exact(a,{'format','status','approver','executionId','authorizations','validUntilEpochMillis','approvalReference','identityPolicySha256','allowDerivedReceiptProducerHashes'},'GRANT_KEYS')
    require(a['format']=='RAG-LIVE-GRANT-2' and a['status']=='GRANTED' and a['approver']=='HUMAN' and a['executionId']==r['executionId'] and a['identityPolicySha256']==r['identityPolicy']['policySha256'] and bool(a['approvalReference']),'EXECUTION_NOT_AUTHORIZED')
    integer(a['validUntilEpochMillis'],now+1,now+86400000,'GRANT_EXPIRED_OR_TOO_LONG')
    require(action in r['commands'] and action in a['authorizations'].get(digest,[]),'ACTION_NOT_APPROVED');return a

def proof(path,r,now):
    p=load(path.parent/'FREE-TIER-PROJECT.json')
    if r['runtime']['limits']['providerHttp']:require(sha((path.parent/'FREE-TIER-PROJECT.json').read_bytes())==r['bindings'].get('providerProofSha256'),'PROVIDER_PROOF_NOT_PINNED')
    exact(p,{'format','authority','provider','projectRef','credentialReference','usageTier','billingEnabled','checkedAtEpochMillis','attestationReference'},'PROOF_KEYS')
    require(p['format']=='RAG-LIVE-FREE-PROOF-2' and p['authority']=='HUMAN_OPERATOR' and p['provider']=='GOOGLE_GENAI_DEVELOPER_API' and p['credentialReference']=='GEMINI_API_KEY' and p['usageTier']=='FREE' and p['billingEnabled'] is False and bool(p['projectRef']) and bool(p['attestationReference']),'FREE_PROJECT_UNKNOWN')
    integer(p['checkedAtEpochMillis'],now-86400000,now,'PROOF_STALE');return p

def query_assertions(result,inputs,expected_publication=None):
    require(result['llmCalls']==0 and any(x.get('provenance') is None and x['content']==inputs['legacy']['text'] for x in result['hits']),'POSITIVE_LEGACY_CANARY_REQUIRED')
    if expected_publication is None:require(result['admitted'] is False and not result['evidence'],'GOVERNED_NEGATIVE_REQUIRED')
    else:
        require(result['admitted'] is True and result['evidence'] and all(x['publicationId']==expected_publication for x in result['evidence']),'EXACT_GOVERNED_ADMISSION_REQUIRED')
        require('Căn cứ đã xác minh:' in result['answer'] and all(all(str(x[k]) in result['answer'] for k in ('publicationId','sourceId','revisionId','chunkId','locator')) for x in result['evidence']),'EXACT_CITATION_REQUIRED')

class RealOperator(core.Operator):
    def __init__(self,path,expected,action):
        self.record_path=local(path)
        if action in ('STOP','CANCEL'):
            self.plan=load(self.record_path);self.hash=sha(self.record_path.read_bytes());require(self.hash==expected and self.plan['format']=='RAG-LIVE-REAL-2','STOP_EXACT_RECORD_REQUIRED')
        else:self.plan,self.hash=check(self.record_path,expected)
        self.r=self.plan['runtime'];self.action=action
        self.out=self.record_path.parent;self.state_path=self.out/'operator-state.json';self.journal_path=self.out/('operator-'+self.r['window']['id']+'.json')
        self.state=load(self.state_path) if self.state_path.exists() else dict(containers=[],volumes=[],target=self.r['target'],provisionRecordSha256=self.hash)
        require(all(self.state['target'][k]==v for k,v in self.r['target'].items() if k not in ('appContainer','budgetVolume')),'TARGET_STATE_DRIFT')
        self.serial=len(list(self.out.glob('operation-*.json')));self.preflight_only=False
    def refresh(self):
        check(self.record_path,self.hash);grant(self.record_path,self.plan,self.hash,self.action)
        if not self.preflight_only:self.live_window()
    def live_window(self):
        w=load(self.out/'WINDOW.json');now=int(time.time()*1000)
        require(w['format']=='RAG-LIVE-WINDOW-2' and w['executionId']==self.plan['executionId'] and w['windowId']==self.r['window']['id'] and w['cancelled'] is False and type(w['startedEpochMillis']) is int and w['startedEpochMillis']<=now<w['deadlineEpochMillis'],'WINDOW_EXPIRED_CANCELLED_OR_CLOCK_ROLLBACK')
        require(sha((self.out/'APPROVAL.json').read_bytes())==w['approvalSha256'] and sha((self.out/'PREFLIGHT.json').read_bytes())==w['preflightSha256'],'WINDOW_AUTHORITY_DRIFT')
        require(now>=load(self.journal_path)['lastObservedEpochMillis']-1000,'CLOCK_MOVED_BACKWARDS')
        if self.r['limits']['providerHttp']:proof(self.record_path,self.plan,now)
        return w
    def docker(self,*args,secret_input=None,timeout=120,env=None):
        if not getattr(self,'engine_verified',False) and args[:2]!=('context','inspect'):self.local_engine()
        if self.action in ('STOP','CANCEL'):
            known={x[k] for x in self.state['containers'] for k in ('id','name')}
            safe=args[:2]==('context','inspect') or (args[0]=='inspect' and args[-1] in known) or (args[:3]==('stop','--time','10') and args[-1] in {x['id'] for x in self.state['containers']})
            require(safe and secret_input is None and env is None,'EMERGENCY_STOP_SCOPE')
            # Cleanup does not depend on a healthy/live usage journal. Finite
            # saved IDs only, no provider/API/native attempt and no volume removal.
            return super().docker(*args,timeout=timeout)
        with locked(self.out/'operator.lock'):
            j=load(self.journal_path) if self.journal_path.exists() else dict(format='RAG-LIVE-OPERATOR-2',preflightOps=0,preflightByRecord={},dockerOps=0,lastObservedEpochMillis=int(time.time()*1000),commands={})
            exact(j,{'format','preflightOps','preflightByRecord','dockerOps','lastObservedEpochMillis','commands'},'OPERATOR_JOURNAL_KEYS')
            require(j['format']=='RAG-LIVE-OPERATOR-2' and type(j['preflightByRecord']) is dict and type(j['commands']) is dict,'OPERATOR_JOURNAL_FORMAT')
            for value in (j['preflightOps'],j['dockerOps'],j['lastObservedEpochMillis'],*j['preflightByRecord'].values()):integer(value,0,10**15,'OPERATOR_JOURNAL_INTEGER')
            now=int(time.time()*1000);require(now>=j['lastObservedEpochMillis']-1000,'CLOCK_MOVED_BACKWARDS')
            key='preflightOps' if self.preflight_only else 'dockerOps'
            if self.preflight_only:
                count=j['preflightByRecord'].get(self.hash,0);require(count<self.plan['operator']['preflightOps'],'PREFLIGHT_CALL_CAP');j['preflightByRecord'][self.hash]=count+1
            else:
                maximum=self.plan['operator']['dockerOps']-(0 if self.action in ('STOP','CANCEL') else 60)
                require(j[key]<maximum,'OPERATOR_CALL_CAP_STOP_RESERVE_RETAINED')
            j[key]+=1;j['lastObservedEpochMillis']=max(now,j['lastObservedEpochMillis']);atomic(self.journal_path,j)
        if not self.preflight_only and self.action not in ('STOP','CANCEL','STATUS'):timeout=min(timeout,max(1,(self.live_window()['deadlineEpochMillis']-int(time.time()*1000))/1000))
        return super().docker(*args,secret_input=secret_input,timeout=timeout,env=env)
    def preflight_new_or_owned(self):
        self.preflight_only=True;self.refresh()
        # Approval is verified before these exact private references are read.
        purposes=['database','admin','jwt','postgres'] if self.plan['stageId']=='S0' else ['database','admin','jwt']
        if self.r['limits']['providerHttp']:proof(self.record_path,self.plan,int(time.time()*1000));purposes+=['embedding']
        self.credential_env(purposes);self.local_engine();t=self.r['target']
        for image in (self.r['source']['imageId'],self.r['docker']['postgresImageId'],self.r['docker']['vectorImageId']):require(self.docker('image','inspect','--format','{{.Id}}',image).strip()==image,'IMAGE_DRIFT')
        if self.plan['stageId']=='S0':
            require(not self.state['containers'] and not self.state['volumes'],'SETUP_ALREADY_PROVISIONED')
            names=self.docker('ps','-a','--format','{{.Names}}').splitlines();volumes=self.docker('volume','ls','--format','{{.Name}}').splitlines()
            require(not any(t[k] in names for k in ('pgContainer','vectorContainer','appContainer')) and not any(t[k] in volumes for k in ('budgetVolume','dataVolume')),'TARGET_ALREADY_EXISTS')
        else:
            stage=self.plan['stageId']
            if stage!='S1':
                previous=dict(S2='S1',S3='S2',S4='S3',S5A='S4',S5B='S5A',S5='S5B')[stage];records=self.plan['operator']['groupRecordFiles'];previous_path=self.out/(previous+'.json')
                require(previous_path.name in records,'DEPENDENCY_RECORD_NOT_PINNED');done=load(self.out/('complete-'+previous+'.json'))
                require(done['recordSha256']==sha(previous_path.read_bytes()) and done['stageId']==previous and done['resultSha256']==sha((self.out/('post-'+previous+'.json')).read_bytes()),'PREVIOUS_STAGE_NOT_COMPLETE_OR_DRIFTED')
            self.check_targets();self.preflight()
        return dict(format='RAG-LIVE-PREFLIGHT-2',recordSha256=self.hash,credentials='REFERENCES_PRESENT_NOT_EXPORTED',targets='NEW_ABSENT' if self.plan['stageId']=='S0' else 'OWNED_IDS_VERIFIED',atEpochMillis=int(time.time()*1000))
    def open_window(self):
        require(not (self.out/'WINDOW.json').exists(),'WINDOW_ALREADY_EXISTS_USE_STATUS_OR_RESUME')
        receipt=self.preflight_new_or_owned();now=int(time.time()*1000);a=grant(self.record_path,self.plan,self.hash,self.action,now)
        atomic(self.out/'PREFLIGHT.json',receipt);deadline=min(now+self.plan['operator']['wallSeconds']*1000,a['validUntilEpochMillis'])
        if self.r['limits']['providerHttp']:deadline=min(deadline,proof(self.record_path,self.plan,now)['checkedAtEpochMillis']+86400000)
        atomic(self.out/'WINDOW.json',dict(format='RAG-LIVE-WINDOW-2',executionId=self.plan['executionId'],windowId=self.r['window']['id'],approvalSha256=sha((self.out/'APPROVAL.json').read_bytes()),startedEpochMillis=now,deadlineEpochMillis=deadline,cancelled=False,preflightSha256=sha((self.out/'PREFLIGHT.json').read_bytes())))
        self.preflight_only=False
    def check_targets(self):
        receipt=load(self.out/'TARGETS.json');require(sha((self.out/'TARGETS.json').read_bytes())==self.plan['bindings']['targetManifestSha256'],'TARGET_RECEIPT_DRIFT')
        for kind,key,image in [('postgres','pgContainer','postgresImageId'),('vector','vectorContainer','vectorImageId')]:
            actual=self.owned(self.r['target'][key]);pinned=receipt['targets'][kind]
            require(actual['id']==pinned['id'] and actual['recordSha256']==pinned['ownerRecordSha256'] and self.docker('inspect','--format','{{.Image}}',actual['id']).strip()==self.r['docker'][image],'OWNED_IMAGE_OR_ID_DRIFT')
        for volume in self.state['volumes']:
            require(self.docker('volume','inspect','--format','{{index .Labels "duricare.control"}}',volume['name']).strip()==volume['recordSha256'],'VOLUME_OWNER_DRIFT')
    def preflight(self):
        t=self.r['target'];s=t['schema'];self.check_targets()
        rows=self.sql("BEGIN READ ONLY; SET LOCAL statement_timeout='5s'; SELECT json_build_object('role',rolname,'super',rolsuper,'bypass',rolbypassrls,'createRole',rolcreaterole) FROM pg_roles WHERE rolname='"+t['role']+"'; SELECT json_build_object('jobId',j.id,'sourceId',p.source_id,'publicationId',p.id,'revisionId',p.revision_id,'kind',j.kind,'status',j.status,'claimCount',j.claim_count) FROM "+s+".knowledge_publication_job j JOIN "+s+".knowledge_publication p ON p.id=j.publication_id; SELECT json_build_object('otherPid',pid) FROM pg_stat_activity WHERE datname=current_database() AND pid<>pg_backend_pid(); COMMIT;")
        parsed=[json.loads(x) for x in rows.splitlines() if x.startswith('{')];role=next(x for x in parsed if 'role' in x)
        require(role==dict(role=t['role'],super=False,bypass=False,createRole=False),'RUNTIME_ROLE_NOT_RESTRICTED');require(not any('otherPid' in x for x in parsed),'OTHER_DATABASE_SESSION')
        expected={f['jobId']:f for f in self.r['fixtures']};pubs={f['publicationId'] for f in self.r['fixtures']}
        if self.plan['stageId'] in ('S5A','S5B','S5') and (self.out/'replacement-receipt.json').exists():
            replacement=load(self.out/'replacement-receipt.json');expected[replacement['job']['id']]=dict(jobId=replacement['job']['id'],sourceId=replacement['publication']['sourceId'],publicationId=replacement['publication']['id'],revisionId=replacement['publication']['revisionId'],kind='INDEX');pubs.add(replacement['publication']['id'])
        for j in (x for x in parsed if 'jobId' in x):
            require(j['sourceId']!='4bac40a8-d176-4d1d-b225-2568cbb83d0e' and j['publicationId'] in pubs,'FOREIGN_QUEUE')
            known=j['jobId'] in expected and all(j[k]==expected[j['jobId']][k] for k in ('sourceId','publicationId','revisionId','kind'))
            cleanup=self.plan['stageId'] in ('S5A','S5B','S5') and j['kind']=='CLEANUP' and j['status']=='QUEUED' and j['claimCount']==0
            require(known or cleanup,'FOREIGN_ELIGIBLE_OR_HISTORICAL_JOB')
        if self.plan['stageId'] in ('S1','S2'):self.admission_snapshot()
        atomic(self.out/('preflight-inventory-'+self.hash+'.json'),dict(roleAndQueue=parsed,recordSha256=self.hash))
    def sql(self,statement):
        self.refresh();self.namespace();t=self.r['target']
        setup_write=self.plan['stageId']=='S0' and self.action in ('PROVISION','RESTRICT_ROLE')
        require(setup_write or statement.startswith('BEGIN READ ONLY;'),'OPERATOR_READ_ONLY_SQL_REQUIRED')
        return self.docker('exec','--env','PGAPPNAME=rag-live/'+self.plan['executionId']+'/operator-ro','--interactive',t['pgContainer'],'psql','-X','-q','-A','-t','-v','ON_ERROR_STOP=1','-U','postgres','-d',t['dbName'],secret_input=statement.encode('utf8'))
    def target_receipt(self):
        values={}
        for kind,key,image in [('postgres','pgContainer','postgresImageId'),('vector','vectorContainer','vectorImageId')]:
            x=self.owned(self.r['target'][key]);values[kind]=dict(id=x['id'],name=x['name'],imageId=self.r['docker'][image],ownerRecordSha256=x['recordSha256'],network=x['network'])
        value=dict(format='RAG-LIVE-TARGETS-2',scope='REAL_TEST',executionId=self.plan['executionId'],producerRecordSha256=self.hash,targets=values);atomic(self.out/'TARGETS.json',value)
    def java(self,command,mode=None,body=None,detached=False):
        self.refresh();self.namespace();t=self.r['target']
        require(self.action in self.plan['commands'],'COMMAND_NOT_APPROVED')
        v=next((x for x in self.state['volumes'] if x['name']==t['budgetVolume']),None);require(v is not None and self.docker('volume','inspect','--format','{{index .Labels "duricare.control"}}',t['budgetVolume']).strip()==v['recordSha256'],'BUDGET_VOLUME_DRIFT')
        purposes=['database','admin','jwt']+(['embedding'] if self.r['limits']['providerHttp'] else []);refs,_=self.credential_env(purposes)
        name=t['appContainer'] if detached else 'duricare-rag-live-helper-'+self.hash[:12]+'-'+str(self.serial+1)
        args=['--network','container:'+t['pgContainer'],*refs,'--mount','type=bind,src='+str(self.out)+',dst=/packet,readonly','--mount','type=volume,src='+t['budgetVolume']+',dst=/control','--entrypoint','java',self.r['source']['imageId'],'-Xms64m','-Xmx384m','-Drag.live.command='+self.action,'-Dloader.path=/app/worker-control.jar','-Dloader.main=ctu.project.DuriCare.knowledge.governance.'+command,'-cp','/app/app.jar','org.springframework.boot.loader.launch.PropertiesLauncher','/packet/'+self.record_path.name]
        if mode:args.append(mode)
        if body is not None:args.insert(0,'--interactive')
        self.create(name,args)
        if detached:self.docker('start',name);return self.owned(name)
        output=self.docker('start','--attach',*(('--interactive',) if body is not None else ()),name,secret_input=None if body is None else json.dumps(body,ensure_ascii=False).encode('utf8'))
        line=next((x for x in reversed(output.splitlines()) if x.startswith('RAG_LIVE_RESULT ')),None);require(line is not None,'HELPER_RESULT_MISSING_OUTCOME_UNKNOWN')
        value=json.loads(line[len('RAG_LIVE_RESULT '):]);atomic(self.out/f'helper-{self.serial:04}-{mode}.json',value);return value['result']
    def init_budget(self):
        t=self.r['target']
        if not any(x['name']==t['budgetVolume'] for x in self.state['volumes']):
            self.volume(t['budgetVolume']);name='duricare-rag-live-owner-'+self.hash[:12]
            self.create(name,['--network','none','--user','0:0','--mount','type=volume,src='+t['budgetVolume']+',dst=/control','--entrypoint','chown',self.r['source']['imageId'],'10001:10001','/control']);self.docker('start','--attach',name)
        return self.one_shot('INIT_LEDGER',lambda:self.java('LiveFixture','init-ledger'))
    def one_shot(self,action,fn):
        self.action=action;self.refresh()
        with locked(self.out/'operator.lock'):
            j=load(self.journal_path);key=self.hash+':'+action;require(key not in j['commands'],'COMMAND_ALREADY_STARTED_INSPECT_NO_REPLAY');j['commands'][key]={'status':'STARTED'};atomic(self.journal_path,j)
        result=fn()
        with locked(self.out/'operator.lock'):
            j=load(self.journal_path);j['commands'][key]={'status':'DONE'};atomic(self.journal_path,j)
        return result
    def readiness(self):
        self.action='STATUS';self.refresh();entry=self.owned(self.r['target']['appContainer'])
        while True:
            self.refresh();text=self.docker('logs','--tail','120',entry['id'],timeout=10)
            lines=[json.loads(x[len('RAG_LIVE '):]) for x in text.splitlines() if x.startswith('RAG_LIVE ')]
            ready=next((x for x in lines if x.get('kind')=='READY'),None)
            if ready:
                require(ready['recordSha256']==self.hash,'APP_RECORD_DRIFT');atomic(self.out/('readiness-'+self.hash+'.json'),ready);return ready
            require(self.docker('inspect','--format','{{.State.Running}}',entry['id']).strip()=='true','APP_START_FAILED_OUTPUT_WITHHELD');time.sleep(2)
    def halt(self,cancel=False):
        # Independent of expired grant/window; only saved exact IDs and labels.
        self.action='CANCEL' if cancel else 'STOP';self.preflight_only=False
        cancellation_error=False
        if cancel and (self.out/'WINDOW.json').exists():
            try:w=load(self.out/'WINDOW.json');w['cancelled']=True;atomic(self.out/'WINDOW.json',w)
            except Exception:cancellation_error=True
        result=[]
        for x in self.state['containers']:
            if x['name']==self.r['target']['appContainer'] or x['name'].startswith('duricare-rag-live-helper-'+self.hash[:12]+'-'):
                self.owned(x['name']);result.append(self.docker('stop','--time','10',x['id'],timeout=20).strip())
        atomic(self.out/('stop-'+self.hash+'.json'),dict(recordSha256=self.hash,stoppedIds=result,cancelled=cancel,cancellationSidecarFailed=cancellation_error,volumesDeleted=0,atEpochMillis=int(time.time()*1000)))
    def verify_ledgers(self):
        """Read-only Docker copy, also after expiry; no process start or credential."""
        self.action='VERIFY';self.preflight_only=True;app=self.owned(self.r['target']['appContainer'])
        require(self.docker('inspect','--format','{{.Image}}',app['id']).strip()==self.r['source']['imageId'],'APP_IMAGE_DRIFT')
        result={};stamp=str(time.time_ns())
        for name,digest,limits in [('aggregate.json',self.r['window']['id'],self.r['window']['limits']),('ledger-'+self.hash+'.json',self.hash,{k:self.r['limits'][k] for k in core.COUNTERS})]:
            destination=self.out/('inspection-'+stamp+'-'+name);require(not destination.exists(),'NEW_INSPECTION_ONLY')
            self.docker('cp',app['id']+':/control/'+name,str(destination));value=load(destination)
            require(value['format']=='RAG-CONTROL-BUDGET-1' and value['recordSha256']==digest and value['limits']==limits,'INSPECTION_LEDGER_IDENTITY')
            exact(value['counts'],core.COUNTERS,'INSPECTION_COUNTERS')
            for key in core.COUNTERS:integer(value['counts'][key],0,limits[key],'INSPECTION_COUNTER_RANGE')
            result[name]=dict(rawSha256=sha(destination.read_bytes()),counts=value['counts'],commands=value['commands'],deadlineEpochMillis=value['deadlineEpochMillis'],cancelled=value['cancelled'])
        atomic(self.out/('inspection-'+stamp+'.json'),dict(scope='OWNED_READ_ONLY',recordSha256=self.hash,ledgers=result));return result
    def setup(self):
        require(self.plan['stageId']=='S0','SETUP_ONLY');self.action='PROVISION';self.open_window()
        try:
            self.one_shot('PROVISION',self.provision);self.target_receipt()
            self.action='INIT_BUDGET';self.one_shot('INIT_BUDGET',self.init_budget)
            # init_budget delegates Java INIT_LEDGER; authority still exact.
            self.one_shot('BOOTSTRAP',lambda:atomic(self.out/'creation-receipt.json',self.java('LiveFixture','bootstrap')))
            self.one_shot('RESTRICT_ROLE',self.restrict_role)
            self.one_shot('START_APP',lambda:self.java('LiveRuntime',detached=True));self.readiness()
            state=self.one_shot('PREPARE',lambda:self.java('LiveFixture','prepare'));atomic(self.out/'prepared.json',state)
            state=self.one_shot('PUBLISH',lambda:self.java('LiveFixture','publish',state));atomic(self.out/'published.json',state)
            state=self.one_shot('PREPARE_REPLACEMENT',lambda:self.java('LiveFixture','prepare-replacement',state));atomic(self.out/'fixtures.json',state)
            self.action='VERIFY';self.admission_snapshot();inventory=self.inventory()
            require(len(inventory['jobs'])==1 and inventory['jobs'][0]['kind']=='INDEX' and inventory['jobs'][0]['status']=='QUEUED' and inventory['jobs'][0]['claim_count']==0 and len(inventory['publications'])==1 and inventory['publications'][0]['status']=='PENDING','SETUP_PENDING_UNCLAIMED_REQUIRED')
            atomic(self.out/'SETUP-INVENTORY.json',inventory);atomic(self.out/'SETUP-COMPLETE.json',dict(format='RAG-LIVE-SETUP-COMPLETE-2',recordSha256=self.hash,fixturesSha256=sha((self.out/'fixtures.json').read_bytes()),inventorySha256=sha((self.out/'SETUP-INVENTORY.json').read_bytes()),providerHttp=0,embeddingRequests=0))
        finally:self.halt()

    def inventory(self):
        t=self.r['target'];s=t['schema']
        return json.loads(self.sql("BEGIN READ ONLY; SET LOCAL statement_timeout='5s'; SELECT json_build_object('jobs',(SELECT json_agg(to_jsonb(j)) FROM "+s+".knowledge_publication_job j),'publications',(SELECT json_agg(to_jsonb(p)) FROM "+s+".knowledge_publication p),'runs',(SELECT json_agg(to_jsonb(r)) FROM "+s+".knowledge_publication_run r),'heads',(SELECT json_agg(to_jsonb(h)) FROM "+s+".knowledge_publication_head h),'canary',(SELECT json_agg(to_jsonb(c)) FROM "+s+".test_unrelated_canary c),'catalog',(SELECT md5(string_agg(oid::text||':'||prosrc,'|' ORDER BY oid)) FROM pg_proc WHERE pronamespace='"+s+"'::regnamespace),'rlsAcl',(SELECT md5(string_agg(oid::text||':'||relrowsecurity||':'||coalesce(relacl::text,''),'|' ORDER BY oid)) FROM pg_class WHERE relnamespace='"+s+"'::regnamespace)); COMMIT;").strip())
    def wait_for(self,status,publication):
        # DB-only bounded polling, each Docker attempt charged. Cadences unchanged.
        while True:
            self.refresh();inv=self.inventory();jobs=[x for x in inv['jobs'] if x['publication_id']==publication and x['kind']=='INDEX']
            if len(jobs)==1 and jobs[0]['status']==status:return inv
            require(all(x['status'] not in ('FAILED','CANCELLED') for x in jobs),'INDEX_FAILED_OR_CANCELLED');time.sleep(3)
    def run_stage(self):
        stage=self.plan['stageId'];require(stage!='S0','USE_SETUP');self.action='INIT_BUDGET'
        if not (self.out/'WINDOW.json').exists():self.open_window()
        else:self.preflight_new_or_owned();self.preflight_only=False
        state=load(self.out/'fixtures.json');publication=state['receipt']['publication']['id'];result={}
        if stage in ('S2','S3','S4','S5'):state=load(self.out/'runtime-fixture.json')
        try:
            self.one_shot('INIT_BUDGET',self.init_budget)
            if stage=='S1':
                seed=self.one_shot('SEED_LEGACY',lambda:self.java('LiveFixture','seed-legacy'));atomic(self.out/'legacy-seed.json',seed);state['vectorCanaries']=seed['vectorCanaries']
            self.one_shot('START_APP',lambda:self.java('LiveRuntime',detached=True));self.readiness()
            if stage in ('S1','S3'):
                action='VERIFY_INDEX' if stage=='S1' else 'VERIFY_ACTIVE';self.action=action
                result['inventory']=self.wait_for('WAITING_GATE' if stage=='S1' else 'SUCCEEDED',publication)
                verified=self.one_shot(action,lambda:self.java('LiveFixture','verify',state));atomic(self.out/('verified-'+stage+'.json'),verified)
                if stage=='S1':
                    prepared=self.one_shot('PAIR_RECEIPT',lambda:self.java('LiveFixture','pair-receipt',dict(verified=verified,seed=seed)));atomic(self.out/'prepared-pair.json',prepared);atomic(self.out/'runtime-fixture.json',verified)
                else:
                    old=load(self.out/'verified-S1.json')['jobDetail']['runs']['content'][0]['id'];new=verified['jobDetail']['runs']['content'][0]['id'];require(old!=new,'ACTIVATION_MUST_REBUILD_NEW_RUN');result['newAcceptedRunId']=new
            if stage=='S2':
                result['pendingQuery']=self.one_shot('QUERY_PENDING',lambda:self.java('LiveFixture','QUERY_PENDING'));query_assertions(result['pendingQuery'],self.plan['inputs'])
            if stage=='S4':
                state=load(self.out/'runtime-fixture.json');result['activeQuery']=self.one_shot('QUERY_ACTIVE',lambda:self.java('LiveFixture','QUERY_ACTIVE'));query_assertions(result['activeQuery'],self.plan['inputs'],publication)
                receipt=self.one_shot('PUBLISH_REPLACEMENT',lambda:self.java('LiveFixture','publish-replacement',state));atomic(self.out/'replacement-receipt.json',receipt)
                self.action='VERIFY_REPLACEMENT';self.wait_for('SUCCEEDED',receipt['publication']['id'])
                replacement=copy.deepcopy(state);replacement['revision']=state['replacementRevision'];replacement['receipt']=receipt
                result['replacementVerification']=self.one_shot('VERIFY_REPLACEMENT',lambda:self.java('LiveFixture','verify',replacement))
                result['replacementQuery']=self.one_shot('QUERY_REPLACEMENT',lambda:self.java('LiveFixture','QUERY_REPLACEMENT'))
                query_assertions(result['replacementQuery'],self.plan['inputs'],receipt['publication']['id'])
                result['revocation']=self.one_shot('REVOKE_CURRENT',lambda:self.java('LiveFixture','revoke',replacement))
                result['revokedQuery']=self.one_shot('QUERY_REVOKED',lambda:self.java('LiveFixture','QUERY_REVOKED'))
                query_assertions(result['revokedQuery'],self.plan['inputs'])
            if stage in ('S5A','S5B','S5'):
                self.action='VERIFY';before=load(self.out/'post-S4.json')['inventory'];after=self.inventory()
                require(before==after,'ROLLBACK_SELECTED_DATABASE_OR_CATALOG_CHANGED');result['selectedRetainedDatabaseEqual']=True
                result['coherentFlags']=self.r['flags']
            if stage=='S5':
                result['vectorCanaries']=self.one_shot('SNAPSHOT',lambda:self.java('LiveFixture','canaries',state))
            self.action='VERIFY';result['inventory']=self.inventory();atomic(self.out/('post-'+stage+'.json'),result)
            atomic(self.out/('complete-'+stage+'.json'),dict(format='RAG-LIVE-STAGE-COMPLETE-2',recordSha256=self.hash,stageId=stage,resultSha256=sha((self.out/('post-'+stage+'.json')).read_bytes())))
        finally:self.halt()

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('command',choices=['check','authorize','setup','run-stage','preflight','action','status','verify','resume','stop','cancel']);p.add_argument('--record',required=True);p.add_argument('--record-sha',required=True);p.add_argument('--action');p.add_argument('--input');a=p.parse_args()
    path=local(a.record)
    if a.command in ('stop','cancel'):
        RealOperator(path,a.record_sha,'STOP' if a.command=='stop' else 'CANCEL').halt(a.command=='cancel');return
    r,h=check(path,a.record_sha)
    if a.command=='check':print(json.dumps(dict(status='VALIDATED_NOT_GRANTED',recordSha256=h,stageId=r['stageId'],providerCalls=0)));return
    if a.command=='authorize':
        require(a.action,'ACTION_REQUIRED');grant(path,r,h,a.action);print(json.dumps(dict(status='ACTION_AUTHORIZED_NOT_EXECUTED',recordSha256=h,action=a.action,providerCalls=0)));return
    action={'setup':'PROVISION','run-stage':'INIT_BUDGET','preflight':'PREFLIGHT','resume':'RESUME','status':'STATUS','verify':'VERIFY','stop':'STOP','cancel':'CANCEL'}.get(a.command,a.action);require(action is not None,'ACTION_REQUIRED')
    op=RealOperator(path,h,action)
    if a.command in ('stop','cancel'):op.halt(a.command=='cancel');return
    if a.command not in ('status','verify'):grant(path,r,h,action)
    if a.command=='setup':op.setup()
    elif a.command=='run-stage':op.run_stage()
    elif a.command=='verify':print(json.dumps(op.verify_ledgers(),ensure_ascii=False))
    elif a.command=='preflight':print(json.dumps(op.preflight_new_or_owned()))
    elif a.command=='status':
        # No credential lookup or provider request; exact owned state only.
        op.preflight_only=True;print(json.dumps(dict(window=load(op.out/'WINDOW.json'),journal=load(op.journal_path),containers=[op.identity(x['name']) for x in op.state['containers'] if x['name']==op.r['target']['appContainer']])))
    elif a.command=='resume':
        op.refresh();owned=op.owned(op.r['target']['appContainer']);require(op.docker('inspect','--format','{{.State.Running}}',owned['id']).strip()=='false','APP_ALREADY_RUNNING');op.docker('start',owned['id']);op.readiness()
    else:
        if not (op.out/'WINDOW.json').exists():op.open_window()
        op.refresh();body=load(local(a.input)) if a.input else None
        if action=='START_APP':op.one_shot(action,lambda:op.java('LiveRuntime',detached=True));op.readiness()
        elif action=='INIT_LEDGER':op.one_shot(action,lambda:op.java('LiveFixture','init-ledger'))
        else:
            mode=MODES.get(action,action if action.startswith('QUERY_') else None);require(mode,'ACTION_MODE');result=op.one_shot(action,lambda:op.java('LiveFixture',mode,body));atomic(op.out/('last-'+action+'.json'),result)

if __name__=='__main__':
    try:main()
    except Exception as e:
        print(json.dumps({'status':'REFUSED','code':str(e) if type(e) is RuntimeError else type(e).__name__}));raise SystemExit(2)
