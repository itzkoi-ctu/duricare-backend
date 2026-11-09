"""Pure-file exact packet builder. Never grants approval, reads env or calls Docker.

SETUP has no unknown UUID fields. Successor generation consumes actual API and
owned-target receipts after separately granted SETUP, and always NOT_GRANTED.
"""
from pathlib import Path
import argparse,copy,json,uuid,shutil,time
from rag_live import BASE,OLD,COUNTERS,load,save,sha,require,local
from rag_live_real import check,proof

TOOLS=Path(__file__).parent
PG='sha256:327daa8fae7178d61f93142f146b098467b345e10997b9eb79f63bd58e5c8f3c'
QD='sha256:e0f50bf8ac92fa03a35e0ca9539fbb038676fad1fd232fb3471c07951e2e7ef5'
TEXTS={'legacy':'TEST legacy matched-pair marker ALPHA. Synthetic technical fixture only.',
       'primary':'TEST governed matched-pair marker BETA. Synthetic technical fixture only.',
       'replacement':'TEST replacement matched-pair marker GAMMA. Synthetic technical fixture only.'}

def driver(out):
    files={p.relative_to(TOOLS).as_posix():sha(p.read_bytes()) for p in sorted(TOOLS.rglob('*')) if p.is_file() and '__pycache__' not in p.parts and (p.suffix in ('.java','.py','.ps1','.json') or p.name=='spring.factories')}
    save(out/'driver-manifest.json',dict(format='RAG-LIVE-DRIVER-2',files=files));return sha((out/'driver-manifest.json').read_bytes())

def approval(out,records,execution,policy):
    save(out/'APPROVAL.json',dict(format='RAG-LIVE-GRANT-2',status='NOT_GRANTED',approver=None,executionId=execution,authorizations={sha(p.read_bytes()):load(p)['commands'] for p in records},validUntilEpochMillis=None,approvalReference=None,identityPolicySha256=policy,allowDerivedReceiptProducerHashes=[]))

def setup(artifacts,out):
    out=local(out);require(not out.exists(),'NEW_PACKET_REQUIRED');out.mkdir(parents=True);artifacts=local(artifacts);images=load(artifacts)['images'];image=next(x for x in images if x['label']=='accepted')
    execution=str(uuid.uuid4());tag=execution.replace('-','')[:12];prefix='duricare-rag-live-'+tag+'-'
    policy=dict(kind='NEW_MATCHED_TEST_PAIR',servedRevisionAssurance='METADATA_ONLY_NO_IMMUTABLE_ATTESTATION',existingLegacyIdentity='UNKNOWN',modelId='gemini-embedding-001',metadataRevision='001',dimension=3072,distance='COSINE',documentTask='RETRIEVAL_DOCUMENT',queryTask='RETRIEVAL_QUERY',maxUtf8Bytes=1024,maxTokensPerText=128,adapter='google-genai-1.65.0/SpringAiPublicationEmbedding')
    policy['policySha256']=sha(('RAG-LIVE-POLICY-2\n'+json.dumps(policy,ensure_ascii=False,sort_keys=True,separators=(',',':'))).encode('utf8'))
    limits=dict.fromkeys(COUNTERS,0);limits.update(vectorRest=8,vectorRpc=4,apiHttp=80,maxCostUsd='0',wallSeconds=600,maxTokensPerText=128)
    t=dict(dbName='duricare_rag_control_'+tag+'_test',schema='rag_control_'+tag,role='rag_control_'+tag,jdbcUrl='jdbc:postgresql://127.0.0.1:5432/duricare_rag_control_'+tag+'_test',vectorHost='127.0.0.1',vectorPort=6334,apiOrigin='http://127.0.0.1:8080',vectorRestOrigin='http://127.0.0.1:6333',collection='rag_control_'+tag+'_governed',legacyCollection='rag_control_'+tag+'_legacy',pgContainer=prefix+'pg',vectorContainer=prefix+'q',appContainer=prefix+'setup',budgetVolume=prefix+'setup-budget',dataVolume=prefix+'data')
    runtime=dict(format='RAG-CONTROL-1',scope='REAL_TEST',stage='SETUP',source=dict(commit=BASE,**{k:image[k] for k in ('imageId','appJarSha256','helperJarSha256')}),target=t,docker=dict(postgresImageId=PG,vectorImageId=QD,networkMode='bridge'),policy=dict(ddlAuto='validate',sqlInit='never',qdrantInitializeSchema=False,ingestOnStartup=False),flags=dict(api=True,worker=False,reader=False,activation=False),limits=limits,window=dict(id=sha((execution+'SETUP').encode()),limits={k:limits[k] for k in COUNTERS}),billing=dict(mode='FREE_TIER_ONLY'),model=dict(id='gemini-embedding-001',revision='001',dimension=3072,distance='COSINE'),provider=dict(origin='https://generativelanguage.googleapis.com:443'),fixtures=[],corpus=[dict(content=TEXTS['primary'],contentSha256=sha(TEXTS['primary'].encode()))],queries=[],queryWhen='READY',queryBinding='NATIVE',credentials=dict(database='RAG_LIVE_DB_PASSWORD',admin='RAG_LIVE_ADMIN_PASSWORD',jwt='RAG_LIVE_JWT_SECRET',embedding='GEMINI_API_KEY',postgres='RAG_LIVE_PG_PASSWORD'))
    inputs={k:dict(text=v,sha256=sha(v.encode())) for k,v in TEXTS.items()};inputs.update(legacyPointId=str(uuid.uuid4()),queries={k:'TEST matched pair markers ALPHA BETA GAMMA' for k in ('QUERY_PENDING','QUERY_ACTIVE','QUERY_REPLACEMENT','QUERY_REVOKED')})
    r=dict(format='RAG-LIVE-REAL-2',executionId=execution,stageId='S0',proofMode='REAL_TRANSPORT_ONLY',runtime=runtime,commands=['PREFLIGHT','PROVISION','INIT_BUDGET','INIT_LEDGER','BOOTSTRAP','RESTRICT_ROLE','START_APP','STATUS','RESUME','PREPARE','PUBLISH','PREPARE_REPLACEMENT','VERIFY','STOP','CANCEL'],identityPolicy=policy,inputs=inputs,bindings=dict(mode='NEW_OWNED'),operator=dict(driverSha256=driver(out),groupRecordFiles=['setup.json'],wallSeconds=600,dockerOps=240,preflightOps=20,queryTimeoutMillis=90000,entrypoint='ctu.project.DuriCare.knowledge.governance.LiveRuntime'),protocolSha256=sha((TOOLS/'live_runtime/META-INF/rag-live-real-protocol.json').read_bytes()))
    save(out/'setup.json',r);shutil.copyfile(artifacts,out/'artifacts.json');approval(out,[out/'setup.json'],execution,policy['policySha256']);write_commands(out,[out/'setup.json']);check(out/'setup.json',sha((out/'setup.json').read_bytes()));return r

def successors(setup_path,out,provider_proof=None):
    setup_path=local(setup_path);out=local(out);require(not out.exists(),'NEW_SUCCESSOR_REQUIRED');r=load(setup_path);setup_hash=sha(setup_path.read_bytes());require(r['stageId']=='S0','SETUP_REQUIRED')
    parent=setup_path.parent;completion=load(parent/'SETUP-COMPLETE.json');fixtures=load(parent/'fixtures.json');targets=load(parent/'TARGETS.json');state=load(parent/'operator-state.json')
    creation=load(parent/'creation-receipt.json')
    require(targets.get('format')=='RAG-LIVE-TARGETS-2' and targets.get('scope')=='REAL_TEST' and targets.get('executionId')==r['executionId'] and creation.get('scope')=='REAL_TEST' and creation.get('engine')=='GOOGLE_GENAI_TEST_PAIR_PROFILE' and creation.get('executionId')==r['executionId'] and creation.get('producerRecordSha256')==setup_hash and creation.get('identityPolicySha256')==r['identityPolicy']['policySha256'],'FAKE_OR_FOREIGN_SETUP_RECEIPT_REFUSED')
    require(completion['recordSha256']==setup_hash and completion['fixturesSha256']==sha((parent/'fixtures.json').read_bytes()) and completion['inventorySha256']==sha((parent/'SETUP-INVENTORY.json').read_bytes()) and targets['producerRecordSha256']==setup_hash,'SETUP_RECEIPT_BINDING')
    inventory=load(parent/'SETUP-INVENTORY.json');require(len(inventory['jobs'])==len(inventory['publications'])==1 and inventory['jobs'][0]['claim_count']==0 and inventory['jobs'][0]['status']=='QUEUED' and inventory['publications'][0]['status']=='PENDING','SETUP_UNCLAIMED_REQUIRED')
    rev=fixtures['revision'];rec=fixtures['receipt'];require(rec['publication']['sourceId']==rev['sourceId'] and rec['publication']['revisionId']==rev['id'] and rec['job']['kind']=='INDEX','API_FIXTURE_BINDING')
    for value in (rev['sourceId'],rev['id'],rec['publication']['id'],rec['job']['id']):uuid.UUID(value)
    require(rev['sourceId']!='4bac40a8-d176-4d1d-b225-2568cbb83d0e','ANTIN_EXCLUDED')
    require(all(c['content']==r['inputs']['primary']['text'] for c in rev['chunks']) and all(c['content']==r['inputs']['replacement']['text'] for c in fixtures['replacementRevision']['chunks']),'EXACT_API_CORPUS')
    require(fixtures['replacementRevision']['sourceId']==rev['sourceId'],'REPLACEMENT_SOURCE')
    require(provider_proof is not None,'CURRENT_HUMAN_PROJECT_PROOF_REQUIRED_BEFORE_FINAL_SUCCESSORS')
    provider_proof=local(provider_proof)
    out.mkdir(parents=True)
    for name in ('fixtures.json','creation-receipt.json','TARGETS.json','driver-manifest.json','artifacts.json','SETUP-COMPLETE.json','SETUP-INVENTORY.json'):shutil.copyfile(parent/name,out/name)
    shutil.copyfile(provider_proof,out/'FREE-TIER-PROJECT.json')
    aggregate=dict.fromkeys(COUNTERS,0);aggregate.update(providerHttp=40,embeddingRequests=16,embeddingTexts=16,embeddingTokens=2048,documentEmbeddings=8,queryEmbeddings=8,vectorRpc=160,vectorRest=24,apiHttp=180)
    records=[];prep=None;replacement=None
    stages=('S1','S2','S3','S4','S5A','S5B','S5')
    for stage in stages:
        next_record=copy.deepcopy(r);v=next_record['runtime'];v['target']['appContainer']=r['runtime']['target']['appContainer'][:-5]+stage.lower();v['target']['budgetVolume']=r['runtime']['target']['budgetVolume'].replace('-setup-budget','-runtime-budget')
        profile=load(TOOLS/'live_runtime/META-INF/rag-live-real-protocol.json')['stages'][stage];v['flags']=profile['flags'];v['stage']=profile['runtimeStage'];v['window']=dict(id=sha((r['executionId']+'RUNTIME').encode()),limits=aggregate)
        v['fixtures']=[dict(sourceId=rev['sourceId'],revisionId=rev['id'],publicationId=rec['publication']['id'],jobId=rec['job']['id'],kind='INDEX',chunks=[dict(chunkId=c['chunkId'],content=c['content'],contentSha256=sha(c['content'].encode())) for c in rev['chunks']])]
        limits=dict.fromkeys(COUNTERS,0);limits.update(vectorRest=8 if stage=='S1' else 4,vectorRpc=40,apiHttp=40,maxCostUsd='0',wallSeconds=600,maxTokensPerText=128)
        docs={'S1':4,'S2':0,'S3':2,'S4':2,'S5A':0,'S5B':0,'S5':0}[stage];queries={'S1':0,'S2':2,'S3':0,'S4':6,'S5A':0,'S5B':0,'S5':0}[stage];limits.update(documentEmbeddings=docs,queryEmbeddings=queries,embeddingRequests=docs+queries,embeddingTexts=docs+queries,embeddingTokens=(docs+queries)*128,providerHttp=(docs+queries)*2+2 if docs+queries else 0);v['limits']=limits
        commands=['PREFLIGHT','INIT_BUDGET','INIT_LEDGER','START_APP','STATUS','RESUME','VERIFY','STOP','CANCEL']
        commands+=dict(S1=['SEED_LEGACY','VERIFY_INDEX','PAIR_RECEIPT'],S2=['QUERY_PENDING'],S3=['VERIFY_ACTIVE'],S4=['QUERY_ACTIVE','PUBLISH_REPLACEMENT','VERIFY_REPLACEMENT','QUERY_REPLACEMENT','REVOKE_CURRENT','QUERY_REVOKED'],S5A=[],S5B=[],S5=['SNAPSHOT'])[stage]
        if stage=='S5':
            old=next(x for x in load(out/'artifacts.json')['images'] if x['label']=='rollback');v['source']=dict(commit=OLD,**{k:old[k] for k in ('imageId','appJarSha256','helperJarSha256')});v['limits'].update(vectorRpc=4)
        next_record.update(stageId=stage,commands=commands,bindings=dict(mode='BOUND_FROM_SETUP',setupRecordSha256=setup_hash,targetManifestSha256=sha((out/'TARGETS.json').read_bytes()),fixturesSha256=sha((out/'fixtures.json').read_bytes()),creationReceiptSha256=sha((out/'creation-receipt.json').read_bytes()),providerProofSha256=sha((out/'FREE-TIER-PROJECT.json').read_bytes()),**({'preparationRecordSha256':prep} if prep else {}),**({'replacementProducerRecordSha256':replacement} if replacement else {})))
        next_record['operator'].update(wallSeconds=1800,dockerOps=1000,preflightOps=80,groupRecordFiles=[x+'.json' for x in stages])
        path=out/(stage+'.json');save(path,next_record);check(path,sha(path.read_bytes()));
        if v['limits']['providerHttp']:proof(path,next_record,int(time.time()*1000))
        records.append(path)
        if stage=='S1':prep=sha(path.read_bytes())
        if stage=='S4':replacement=sha(path.read_bytes())
    save(out/'operator-state.json',state);approval(out,records,r['executionId'],r['identityPolicy']['policySha256']);write_commands(out,records)
    save(out/'READINESS.json',dict(status='NOT_GRANTED',proof='CURRENT_PROJECT_FREE_TIER_BILLING_DISABLED_ATTESTATION_REQUIRED',allowDerivedReceiptProducerHashesToReview=[prep,replacement],realProviderCalls=0));return records

def write_commands(out,records):
    ps=TOOLS/'Invoke-RagLive.ps1';lines=['# NOT_GRANTED. HUMAN reviews exact record and writes a separate grant first.']
    for path in records:
        h=sha(path.read_bytes());cmd='setup' if load(path)['stageId']=='S0' else 'run-stage'
        for action in ('check',cmd,'status','verify','stop','cancel'):
            lines.append("& '"+str(ps).replace("'","''")+"' -Command "+action+" -Record '"+str(path).replace("'","''")+"' -RecordSha "+h+(' -ReadPrivateReferences' if action==cmd else ''))
    (out/'OPERATOR-COMMANDS.ps1').write_text('\n'.join(lines)+'\n',encoding='utf8')

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('mode',choices=['setup','successors']);p.add_argument('--input',required=True);p.add_argument('--output',required=True);p.add_argument('--provider-proof');a=p.parse_args()
    setup(a.input,a.output) if a.mode=='setup' else successors(a.input,a.output,a.provider_proof)
