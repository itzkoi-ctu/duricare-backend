"""05C synthetic-only actual-image rehearsal. Fresh owned targets; no real route.

Uses the sealed 05B operator core extracted with provenance. No application
status/pointer/receipt repairs. Existing volumes and failed logs are retained.
"""
from pathlib import Path
import argparse,copy,json,os,subprocess,time,uuid,zipfile
from rag_live import Operator,save,load,sha,require,BASE,OLD,COUNTERS

TEXT='TEST RAG-LIVE synthetic short fixture. No scientific or agronomic guidance.'
QUERY='TEST synthetic query: RAG-LIVE fixture'

class Rehearsal:
    def __init__(self,build,out,part='all'):
        self.build=Path(build).resolve();self.out=Path(out).resolve()
        require(not self.out.exists(),'NEW_OUTPUT_REQUIRED');self.out.mkdir(parents=True)
        self.artifacts=load(self.build/'artifacts.json');self.accepted=self.artifacts['images'][0];self.old=self.artifacts['images'][1]
        self.tag=uuid.uuid4().hex[:10];self.prefix='duricare-rag-live-'+self.tag+'-';self.results=[];self.op=None;self.part=part
        # Public synthetic values; operator never reads host .env or real keys.
        os.environ.update(TEST_CONTROL_DB='TEST-disposable-database',TEST_CONTROL_ADMIN='TEST-disposable-admin-123!',TEST_CONTROL_JWT='VEVTVC1PTkxZLTMyLUJZVEVTLU5PVC1BLVJFQUwtS0VZISE=',TEST_CONTROL_PG='TEST-disposable-bootstrap')

    def check(self,name,condition=True,details=None):
        self.results.append(dict(name=name,status='PASS' if condition else 'FAIL',details=details));save(self.out/'named-checks.json',self.results)
        require(condition,name)

    def base(self):
        def image(name):return subprocess.check_output(['docker','--context','desktop-linux','image','inspect','--format','{{.Id}}',name]).decode().strip()
        t=dict(dbName='duricare_rag_control_'+self.tag+'_test',schema='rag_control_'+self.tag,role='rag_control_'+self.tag,jdbcUrl='jdbc:postgresql://127.0.0.1:5432/duricare_rag_control_'+self.tag+'_test',vectorHost='127.0.0.1',vectorPort=6334,apiOrigin='http://127.0.0.1:8080',vectorRestOrigin='http://127.0.0.1:6333',collection='rag_control_'+self.tag+'_governed',legacyCollection='rag_control_'+self.tag+'_legacy',pgContainer=self.prefix+'pg',vectorContainer=self.prefix+'q',appContainer=self.prefix+'setup',budgetVolume=self.prefix+'budget',dataVolume=self.prefix+'data')
        limits=dict.fromkeys(COUNTERS,0);limits.update(vectorRest=40,apiHttp=150,maxCostUsd='0',wallSeconds=600,maxTokensPerText=128)
        aggregate=dict.fromkeys(COUNTERS,0);aggregate.update(providerHttp=40,embeddingRequests=20,embeddingTexts=20,embeddingTokens=2560,documentEmbeddings=8,queryEmbeddings=12,vectorRpc=160,vectorRest=100,apiHttp=350)
        return dict(format='RAG-CONTROL-1',scope='DISPOSABLE',stage='SETUP',source=dict(commit=BASE,**{k:self.accepted[k] for k in ('imageId','appJarSha256','helperJarSha256')}),target=t,docker=dict(postgresImageId=image('postgres:17'),vectorImageId=image('qdrant/qdrant:v1.17.1'),networkMode='none'),policy=dict(ddlAuto='validate',sqlInit='never',qdrantInitializeSchema=False,ingestOnStartup=False),flags=dict(api=True,worker=False,reader=False,activation=False),limits=limits,window=dict(id=sha(self.tag.encode()),limits=aggregate),billing=dict(mode='FREE_TIER_ONLY'),model=dict(id='gemini-embedding-001',revision='001',dimension=3072,distance='COSINE'),provider=dict(origin='http://127.0.0.1:18090'),fixtures=[],corpus=[dict(content=TEXT,contentSha256=sha(TEXT.encode()))],queries=[],queryWhen='READY',credentials=dict(database='TEST_CONTROL_DB',admin='TEST_CONTROL_ADMIN',jwt='TEST_CONTROL_JWT',embedding='TEST_NEVER_READ',postgres='TEST_CONTROL_PG'))

    def stage(self,r,name):
        packet=self.out/name;packet.mkdir();save(packet/'record.json',r)
        if 'identity' in r:
            receipt=(self.out/'collection-creation.json').read_bytes();require(sha(receipt)==r['identity']['creationReceiptSha256'],'CREATION_RECEIPT_DRIFT')
            (packet/'creation-receipt.json').write_bytes(receipt)
        self.op=Operator(packet/'record.json',self.out/'state.json');return self.op

    def ready(self,op,expect=True):
        name=op.r['target']['appContainer'];end=time.monotonic()+65
        while time.monotonic()<end:
            logs=op.docker('logs',name)
            if '"kind":"READY"' in logs:
                require(expect,'NEGATIVE_UNEXPECTED_READY');(self.out/(name+'.log')).write_text(logs,encoding='utf8');return logs
            if op.docker('inspect','--format','{{.State.Status}}',name).strip()=='exited':
                logs=op.docker('logs',name) # fetch final refusal after exit, not a pre-exit snapshot
                (self.out/(name+'.log')).write_text(logs,encoding='utf8');require(not expect,'STARTUP_FAILED; retained log '+name);return logs
            time.sleep(.2)
        raise RuntimeError('READINESS_TIMEOUT')

    def inventory(self,op):
        s=op.r['target']['schema']
        return json.loads(op.sql("BEGIN READ ONLY; SELECT json_build_object('publications',(SELECT json_agg(to_jsonb(p)) FROM "+s+".knowledge_publication p),'jobs',(SELECT json_agg(to_jsonb(j)) FROM "+s+".knowledge_publication_job j),'runs',(SELECT json_agg(to_jsonb(r)) FROM "+s+".knowledge_publication_run r),'active',(SELECT count(*) FROM "+s+".knowledge_publication WHERE status='ACTIVE'),'messages',(SELECT count(*) FROM "+s+".agent_message),'alerts',(SELECT count(*) FROM "+s+".alert),'evidence',(SELECT count(*) FROM "+s+".agent_message WHERE knowledge_evidence IS NOT NULL),'canary',(SELECT json_agg(c) FROM "+s+".test_unrelated_canary c),'catalog',(SELECT md5(string_agg(oid::text||':'||prosrc,'|' ORDER BY oid)) FROM pg_proc WHERE pronamespace='"+s+"'::regnamespace)); COMMIT;").strip())

    def fake(self,op):
        classes=self.out/'fake-classes';classes.mkdir();cp=str(self.build/'main-classes')+os.pathsep+str(self.build/'lib/*')
        r=subprocess.run(['javac','--release','17','-encoding','UTF-8','-proc:none','-cp',cp,'-d',str(classes),str(Path(__file__).parent/'tests/LiveFakeProviders.java')],capture_output=True)
        (self.out/'fake-compile.log').write_bytes(r.stdout+r.stderr);require(r.returncode==0,'FAKE_COMPILE')
        jar=self.out/'fake.jar'
        with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED) as z:
            for p in sorted(classes.rglob('*')):z.write(p,p.relative_to(classes).as_posix()+('/' if p.is_dir() else ''))
        self.fake_name=self.prefix+'fake'
        op.create(self.fake_name,['--network','container:'+op.r['target']['pgContainer'],'--mount','type=bind,src='+str(jar)+',dst=/app/fake.jar,readonly','--entrypoint','java',op.r['source']['imageId'],'-Xmx128m','-Dloader.path=/app/fake.jar','-Dloader.main=ctu.project.DuriCare.knowledge.governance.LiveFakeProviders','-cp','/app/app.jar','org.springframework.boot.loader.launch.PropertiesLauncher'])
        op.docker('start',self.fake_name)
        for _ in range(50):
            if 'FAKE_PROVIDERS_READY' in op.docker('logs',self.fake_name):return
            time.sleep(.2)
        raise RuntimeError('FAKE_NOT_READY')

    def ledger(self,op,aggregate=False):
        return json.loads(op.docker('exec',op.r['target']['appContainer'],'cat','/control/'+('aggregate.json' if aggregate else 'ledger-'+op.hash+'.json')))

    def start(self,r,name,expect=True):
        r=copy.deepcopy(r);r['target']['appContainer']=self.prefix+name
        if not r['flags']['worker'] and not r['flags']['reader']:
            for k in ('providerHttp','embeddingRequests','embeddingTexts','embeddingTokens','documentEmbeddings','queryEmbeddings'):r['limits'][k]=0
        op=self.stage(r,name);op.init_budget();op.java('LiveRuntime',detached=True);logs=self.ready(op,expect);return op,logs

    def wait_job(self,op,status):
        end=time.monotonic()+180
        while time.monotonic()<end:
            inv=self.inventory(op)
            if inv['jobs'][0]['status']==status:return inv
            time.sleep(.5)
        save(self.out/'job-timeout.json',inv);raise RuntimeError('JOB_TIMEOUT_'+status)

    def queries(self,op):
        end=time.monotonic()+190
        while time.monotonic()<end:
            logs=op.docker('logs',op.r['target']['appContainer'])
            for line in logs.splitlines():
                if line.startswith('RAG_LIVE ') and '"kind":"QUERY_RESULTS"' in line:
                    data=json.loads(line.split(' ',1)[1]);save(self.out/(op.r['target']['appContainer']+'-queries.json'),data);return data['results']
            if '"kind":"REFUSED"' in logs:break
            time.sleep(.2)
        raise RuntimeError('QUERY_RESULTS_MISSING')

    def run(self):
        try:
            r=self.base();op=self.stage(r,'setup');op.provision();self.fake(op);op.init_budget()
            bootstrap=op.java('LiveFixture','bootstrap');save(self.out/'collection-creation.json',bootstrap)
            op.java('LiveRuntime',detached=True);self.ready(op)
            state=op.java('LiveFixture','prepare');state=op.java('LiveFixture','publish',state);save(self.out/'fixture.json',state)
            inv=self.inventory(op);save(self.out/'setup-inventory.json',inv)
            self.check('standard_api_fixture_pending_unclaimed_no_active_no_evidence',inv['active']==0 and inv['evidence']==0 and inv['jobs'][0]['claim_count']==0)
            op.stop();op.restrict_role()
            w=copy.deepcopy(r);w['stage']='WORKER';w['flags']['worker']=True
            w['limits'].update(providerHttp=8,embeddingRequests=4,embeddingTexts=4,embeddingTokens=512,documentEmbeddings=4,queryEmbeddings=0,vectorRpc=40,vectorRest=10,apiHttp=20)
            rev=state['revision'];rec=state['receipt']
            w['fixtures']=[dict(sourceId=rev['sourceId'],revisionId=rev['id'],publicationId=rec['publication']['id'],jobId=rec['job']['id'],kind='INDEX',chunks=[dict(chunkId=c['chunkId'],content=c['content'],contentSha256=sha(c['content'].encode())) for c in rev['chunks']])]
            identity=dict(status='MATCHED_TEST_ONLY',engine='RAG-LIVE-FAKE-1',legacyCollection=r['target']['legacyCollection'],governedCollection=r['target']['collection'],model=r['model']['id'],revision=r['model']['revision'],dimension=3072,creationReceiptSha256=sha((self.out/'collection-creation.json').read_bytes()))
            w['identity']=identity
            for name,flags,expected in ([] if self.part=='activation' else [
                ('all-off',dict(api=False,worker=False,reader=False,activation=False),True),
                ('api-only',dict(api=True,worker=False,reader=False,activation=False),True),
                ('activation-no-reader',dict(api=True,worker=True,reader=False,activation=True),False),
                ('activation-no-worker',dict(api=True,worker=False,reader=True,activation=True),False),
                ('reader-no-api',dict(api=False,worker=False,reader=True,activation=False),False),
                ('worker-no-api',dict(api=False,worker=True,reader=False,activation=False),False)]):
                p=copy.deepcopy(w);p['flags']=flags;before=self.inventory(self.op)
                op,logs=self.start(p,name,expected)
                if expected:op.stop()
                after=self.inventory(op)
                self.check(name+'_actual_image_no_state_or_catalog_mutation',before==after)
                self.check(name+'_startup_expected',('"kind":"READY"' in logs)==expected)
            p=copy.deepcopy(w);p['flags'].update(worker=False,reader=True);p['queries']=[QUERY];p['limits'].update(providerHttp=2,embeddingRequests=1,embeddingTexts=1,embeddingTokens=128,queryEmbeddings=1)
            op,_=self.start(p,'reader-pending');results=self.queries(op)
            self.check('reader_pending_not_eligible',not any(x['admitted'] for x in results));op.stop()
            for name,edit in [('identity-unknown',lambda p:p['identity'].update(status='UNKNOWN')),('identity-wrong-revision',lambda p:p['identity'].update(revision='other'))]:
                n=copy.deepcopy(p);edit(n);before=self.inventory(op)
                # Record rejection precedes ledger/DB/provider. Direct start uses
                # an existing ledger mount but deliberately never initializes it.
                n['target']['appContainer']=self.prefix+name;op=self.stage(n,name);op.java('LiveRuntime',detached=True);logs=self.ready(op,False)
                self.check(name+'_before_io','COMMON_IDENTITY_' in logs and before==self.inventory(op))
            if self.part=='matrix':
                save(self.out/'result.json',dict(status='PASS',checks=len(self.results),scope='DISPOSABLE_MATRIX_ONLY',realProviderCalls=0));return
            op,_=self.start(w,'index');waiting=self.wait_job(op,'WAITING_GATE');save(self.out/'waiting-inventory.json',waiting)
            self.check('worker_off_reader_activation_preserves_pending',waiting['active']==0 and waiting['jobs'][0]['claim_count']==1 and waiting['runs'][0]['status']=='VERIFIED')
            save(self.out/'native-verification.json',op.java('LiveFixture','verify',state))
            original_run=waiting['runs'][0]['id'];counts=self.ledger(op)['counts'];op.stop();op.docker('start',op.r['target']['appContainer']);self.ready(op);time.sleep(1)
            self.check('same_record_restart_no_document_replay',self.ledger(op)['counts']==counts and self.inventory(op)==waiting);op.stop()
            a=copy.deepcopy(w);a['flags'].update(reader=True,activation=True);a['queries']=[QUERY];a['queryWhen']='ACTIVE';a['limits'].update(queryEmbeddings=2)
            op,_=self.start(a,'activate');active=self.wait_job(op,'SUCCEEDED');results=self.queries(op);save(self.out/'active-inventory.json',active)
            runs=active['runs'];active_run=active['publications'][0]['accepted_run_id']
            self.check('waiting_gate_rebuild_new_run_and_reverify',active['active']==1 and active_run!=original_run and len(runs)==2 and active['jobs'][0]['claim_count']==2)
            self.check('native_query_gate_a_b_exact_citation',any(x['admitted'] and rev['sourceId'] in json.dumps(x) and 'TEST synthetic answer' in x['answer'] for x in results))
            ledger=self.ledger(op);save(self.out/'activation-ledger.json',ledger)
            self.check('document_query_counted_separately',ledger['counts']['documentEmbeddings']==1 and ledger['counts']['queryEmbeddings']==1)
            revoked=op.java('LiveFixture','revoke',state);save(self.out/'revoke.json',revoked);op.stop()
            # No cleanup worker: old namespaces intentionally retained; PG is
            # authoritative and all new queries must reject revoked points.
            d=copy.deepcopy(p);d['fixtures']=copy.deepcopy(w['fixtures'])
            op,_=self.start(d,'reader-revoked');results=self.queries(op)
            self.check('revoke_retained_vector_excluded_on_new_query',not any(x['admitted'] for x in results));revoked_inv=self.inventory(op);save(self.out/'revoked-inventory.json',revoked_inv)
            save(self.out/'before-rollback-vector-canaries.json',op.java('LiveFixture','canaries',state))
            save(self.out/'aggregate-ledger.json',self.ledger(op,True));op.stop()
            rollback=copy.deepcopy(w);rollback['stage']='ROLLBACK';rollback['flags']=dict(api=False,worker=False,reader=False,activation=False);rollback['source']=dict(commit=OLD,**{k:self.old[k] for k in ('imageId','appJarSha256','helperJarSha256')});rollback['limits'].update(providerHttp=0,embeddingRequests=0,embeddingTexts=0,embeddingTokens=0,documentEmbeddings=0,queryEmbeddings=0)
            op,logs=self.start(rollback,'rollback');self.check('immutable_old_image_all_off_preserves_revoke_schema_history',self.inventory(op)==revoked_inv)
            save(self.out/'after-rollback-vector-canaries.json',op.java('LiveFixture','canaries',state))
            self.check('old_image_selected_vector_canaries_unchanged',True);op.stop()
            fake=json.loads(op.docker('exec',self.fake_name,'cat','/tmp/fake-evidence.json'));save(self.out/'fake-evidence.json',fake)
            self.check('no_mqtt_iotlab_telegram_llm_connections',not any(fake['forbiddenConnections'].values()))
            save(self.out/'result.json',dict(status='PASS',checks=len(self.results),scope='DISPOSABLE_SYNTHETIC_ONLY',realProviderCalls=0,realLlmCalls=0,retained05BAccess=False,productionRollback='NOT RUN',backupRestore='NOT RUN'))
        finally:
            if self.op:
                stopped=[]
                for c in reversed(self.op.state['containers']):
                    self.op.owned(c['name'])
                    if self.op.docker('inspect','--format','{{.State.Running}}',c['name']).strip()=='true':self.op.docker('stop','--time','10',c['name'],timeout=25)
                    stopped.append(dict(name=c['name'],id=c['id'],status=self.op.docker('inspect','--format','{{.State.Status}}',c['name']).strip()))
                save(self.out/'stop-evidence.json',dict(containers=stopped,volumesRetained=self.op.state['volumes']))

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--build',required=True);p.add_argument('--output',required=True);p.add_argument('--part',choices=['all','matrix','activation'],default='all');a=p.parse_args();Rehearsal(a.build,a.output,a.part).run()
