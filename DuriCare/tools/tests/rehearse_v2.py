"""Actual image + private offline v2 entry + TLS fake. No real command/grant.

Test classes are separately compiled/mounted, never in the companion image.
Every target is fresh network-none and all fake receipts remain OFFLINE scope.
"""
from pathlib import Path
import argparse,copy,json,os,subprocess,sys,time,uuid,zipfile
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from rag_live import Operator,load,save,sha,require,COUNTERS
from rag_live_rehearsal import Rehearsal,TEXT,QUERY
import rag_live_packet as packet

class OfflineOperator(Operator):
    def __init__(self,path,state,jar,tls):
        self.record_path=Path(path);self.plan=load(path);require(self.plan['proofMode']=='OFFLINE_REHEARSAL','TEST_ONLY');self.hash=sha(self.record_path.read_bytes());self.r=copy.deepcopy(self.plan['runtime']);self.r['scope']='DISPOSABLE'
        self.state_path=Path(state);self.out=self.state_path.parent;self.state=load(state);self.serial=len(list(self.out.glob('operation-*.json')));self.jar=jar;self.tls=tls
    def refresh(self):require(sha(self.record_path.read_bytes())==self.hash and self.plan['proofMode']=='OFFLINE_REHEARSAL','OFFLINE_RECORD_DRIFT')
    def credential_env(self,purposes):
        purposes=list(purposes)
        if (self.r['flags']['worker'] or self.r['flags']['reader']) and 'embedding' not in purposes:purposes.append('embedding')
        return super().credential_env(purposes)
    def create(self,name,args):
        args=list(args)
        if '-Dloader.path=/app/worker-control.jar' in args:
            i=args.index('--entrypoint');args[i:i]=['--mount','type=bind,src='+str(self.jar)+',dst=/test/offline.jar,readonly','--mount','type=bind,src='+str(self.tls)+',dst=/test/tls.p12,readonly']
            args[args.index('-Dloader.path=/app/worker-control.jar')]='-Dloader.path=/app/worker-control.jar,/test/offline.jar'
            for i,v in enumerate(args):
                if v in ('-Dloader.main=ctu.project.DuriCare.knowledge.governance.LiveRuntime','-Dloader.main=ctu.project.DuriCare.knowledge.governance.LiveFixture'):args[i]='-Dloader.main=ctu.project.DuriCare.knowledge.governance.OfflineLiveEntry'
        return super().create(name,args)
    def sql(self,statement):
        self.refresh();self.namespace();require(statement.startswith('BEGIN READ ONLY;'),'OFFLINE_INSPECTOR_READ_ONLY')
        return self.docker('exec','--env','PGAPPNAME=rag-live/'+self.plan['executionId']+'/operator-ro','--interactive',self.r['target']['pgContainer'],'psql','-X','-A','-t','-q','-v','ON_ERROR_STOP=1','-U','postgres','-d',self.r['target']['dbName'],secret_input=statement.encode())

class V2Rehearsal(Rehearsal):
    def build_test(self):
        cp=os.pathsep.join([str(self.build/'worker-control.jar'),str(self.build/'main-classes'),str(self.build/'lib/*')]);classes=self.out/'offline-classes';classes.mkdir()
        sources=[Path(__file__).parent/n for n in ('OfflineLiveEntry.java','OfflineTlsProvider.java')]
        r=subprocess.run(['javac','--release','17','-encoding','UTF-8','-proc:none','-cp',cp,'-d',str(classes),*map(str,sources)],capture_output=True);(self.out/'offline-compile.log').write_bytes(r.stdout+r.stderr);require(r.returncode==0,'OFFLINE_COMPILE')
        self.jar=self.out/'offline-only.jar'
        with zipfile.ZipFile(self.jar,'w',zipfile.ZIP_DEFLATED) as z:
            for p in sorted(classes.rglob('*')):
                if p.is_file():z.write(p,p.relative_to(classes).as_posix())
        self.tls=self.out/'tls.p12'
        r=subprocess.run(['keytool','-genkeypair','-alias','test','-keyalg','RSA','-keysize','2048','-dname','CN=generativelanguage.googleapis.com','-ext','SAN=dns:generativelanguage.googleapis.com','-validity','2','-storetype','PKCS12','-keystore',str(self.tls),'-storepass','TEST-only-password','-keypass','TEST-only-password','-noprompt'],capture_output=True);(self.out/'keytool.log').write_bytes(r.stdout+r.stderr);require(r.returncode==0,'TEST_TLS_KEYTOOL')
        self.template=packet.setup(self.build/'artifacts.json',self.out/'ungranted-template');self.execution=self.template['executionId'];os.environ['GEMINI_API_KEY']='TEST-ONLY-NOT-A-REAL-KEY'
    def v2(self,stage,base,state,bindings=None):
        root=copy.deepcopy(self.template);root.update(stageId=stage,proofMode='OFFLINE_REHEARSAL');r=copy.deepcopy(base);r['scope']='REAL_TEST';profile=load(Path(__file__).resolve().parents[1]/'live_runtime/META-INF/rag-live-real-protocol.json')['stages'][stage];r['stage']=profile['runtimeStage'];r['flags']=profile['flags'];r['queries']=[];r['target']['appContainer']=self.prefix+stage.lower();r['target']['budgetVolume']=self.prefix+'v2-budget';r['credentials']['embedding']='GEMINI_API_KEY';r['window']['id']=sha((self.execution+'offline-runtime').encode());r['window']['limits'].update(providerHttp=80,embeddingRequests=32,embeddingTexts=32,embeddingTokens=4096,documentEmbeddings=16,queryEmbeddings=16,vectorRpc=240,vectorRest=80,apiHttp=300)
        r['limits'].update(providerHttp=30,embeddingRequests=15,embeddingTexts=15,embeddingTokens=1920,documentEmbeddings=8,queryEmbeddings=7,vectorRpc=100,vectorRest=20,apiHttp=80)
        if stage in ('S5A','S5B','S5'):r['limits'].update({k:0 for k in ('providerHttp','embeddingRequests','embeddingTexts','embeddingTokens','documentEmbeddings','queryEmbeddings')})
        if stage=='S5':r['source']=dict(commit='4a5d9bf127175fa33d1f20d149778b01eaf45ac4',**{k:self.old[k] for k in ('imageId','appJarSha256','helperJarSha256')})
        r['provider']['origin']='https://generativelanguage.googleapis.com:443'
        root['runtime']=r;root['operator']['wallSeconds']=1800;root['commands']=['START_APP','INIT_LEDGER','SEED_LEGACY','VERIFY_INDEX','VERIFY_ACTIVE','VERIFY_REPLACEMENT','PUBLISH_REPLACEMENT','REVOKE_CURRENT','QUERY_PENDING','QUERY_ACTIVE','QUERY_REPLACEMENT','QUERY_REVOKED']
        # Same exact fake engine/profile, explicitly not REAL pair acceptance.
        root['inputs']['primary']=dict(text=TEXT,sha256=sha(TEXT.encode()));root['inputs']['replacement']=dict(text=TEXT,sha256=sha(TEXT.encode()));root['inputs']['legacy']=dict(text='TEST synthetic legacy canary',sha256=sha(b'TEST synthetic legacy canary'));root['inputs']['legacyPointId']='aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';root['inputs']['queries']={k:QUERY for k in ('QUERY_PENDING','QUERY_ACTIVE','QUERY_REPLACEMENT','QUERY_REVOKED')}
        root['bindings']=dict(mode='BOUND_FROM_SETUP',fixturesSha256=sha((self.out/'fixtures.json').read_bytes()),**(bindings or {}));root['bindings']['creationReceiptSha256']=sha((self.out/'offline-pair.json').read_bytes());save(self.out/(stage+'.json'),root)
        op=OfflineOperator(self.out/(stage+'.json'),self.out/'state.json',self.jar,self.tls);self.op=op;op.init_budget();return op
    def wait_status(self,op,publication,status):
        # Two accepted 60s cadences plus one bounded retry under a slow fixture.
        # Production scheduling/lease timing is unchanged; own stage cap is600s.
        end=time.monotonic()+360
        while time.monotonic()<end:
            inv=self.inventory(op);jobs=[j for j in inv['jobs'] if j['publication_id']==publication and j['kind']=='INDEX']
            if len(jobs)==1 and jobs[0]['status']==status:return inv
            require(not any(j['status'] in ('FAILED','CANCELLED') for j in jobs),'V2_INDEX_FAILED');time.sleep(2)
        save(self.out/'v2-timeout.json',inv);raise RuntimeError('V2_TIMEOUT')
    def query(self,op,name,expected):
        result=op.java('LiveFixture',name);save(self.out/(name+'.json'),result)
        require(result['admitted']==expected,'V2_ADMISSION_STATE');require(any(h.get('provenance') is None and h['content']=='TEST synthetic legacy canary' for h in result['hits']),'V2_POSITIVE_LEGACY');return result
    def run(self):
        try:
            self.build_test();base=self.base();op=self.stage(base,'setup');op.provision();self.fake(op);op.init_budget();op.java('LiveFixture','bootstrap');op.java('LiveRuntime',detached=True);self.ready(op)
            state=op.java('LiveFixture','prepare');state=op.java('LiveFixture','publish',state);state=op.java('LiveFixture','prepare-replacement',state);save(self.out/'fixtures.json',state)
            self.check('normal_api_replacement_revision_approved_before_runtime',state['replacementRevision']['status']=='APPROVED');op.stop();op.restrict_role()
            rev=state['revision'];receipt=state['receipt'];base['fixtures']=[dict(sourceId=rev['sourceId'],revisionId=rev['id'],publicationId=receipt['publication']['id'],jobId=receipt['job']['id'],kind='INDEX',chunks=[dict(chunkId=c['chunkId'],content=c['content'],contentSha256=sha(c['content'].encode())) for c in rev['chunks']])]
            save(self.out/'offline-pair.json',dict(scope='OFFLINE_REHEARSAL',engine='RAG-LIVE-FAKE-1',legacyCollection=base['target']['legacyCollection'],governedCollection=base['target']['collection']))
            op=self.v2('S1',base,state);tls_name=self.prefix+'tls-fake';op.create(tls_name,['--network','container:'+op.r['target']['pgContainer'],'--entrypoint','java',op.r['source']['imageId'],'-Xmx128m','-Dloader.path=/app/worker-control.jar','-Dloader.main=ctu.project.DuriCare.knowledge.governance.OfflineTlsProvider','-cp','/app/app.jar','org.springframework.boot.loader.launch.PropertiesLauncher']);op.docker('start',tls_name)
            for _ in range(40):
                if 'OFFLINE_TLS_READY' in op.docker('logs',tls_name):break
                time.sleep(.3)
            else:raise RuntimeError('TLS_FAKE_START')
            seed=op.java('LiveFixture','seed-legacy');seed_meta=load(sorted(self.out.glob('helper-*-seed-legacy.json'))[-1]);self.check('v2_helper_reports_actual_seed_provider_attempts',seed_meta['helperProviderCalls']==2);state['vectorCanaries']=seed['vectorCanaries'];op.java('LiveRuntime',detached=True);self.ready(op);self.wait_status(op,receipt['publication']['id'],'WAITING_GATE');verified=op.java('LiveFixture','verify',state);save(self.out/'verified-S1.json',verified);oldrun=verified['jobDetail']['runs']['content'][0]['id'];self.check('v2_tls_worker_waiting_gate_native_verified',True);op.stop()
            op=self.v2('S2',base,state);op.java('LiveRuntime',detached=True);self.ready(op);pending=self.query(op,'QUERY_PENDING',False);self.check('v2_reader_pending_legacy_positive_governed_negative',not pending['evidence']);op.stop()
            op=self.v2('S3',base,state);op.java('LiveRuntime',detached=True);self.ready(op);self.wait_status(op,receipt['publication']['id'],'SUCCEEDED');active=op.java('LiveFixture','verify',state);newrun=active['jobDetail']['runs']['content'][0]['id'];self.check('v2_new_run_rebuild_and_native_receipt_activation',newrun!=oldrun);op.stop()
            op=self.v2('S4',base,state);op.java('LiveRuntime',detached=True);self.ready(op);q=self.query(op,'QUERY_ACTIVE',True);self.check('v2_gate_b_exact_citation',rev['id'] in q['answer'] and newrun in json.dumps(q['evidence']));auth=op.java('LiveFixture','auth');self.check('v2_private_consumer_401_403',auth['unauthenticated']==401 and auth['expert']==403)
            replacement=op.java('LiveFixture','publish-replacement',state);save(self.out/'replacement-receipt.json',replacement);self.wait_status(op,replacement['publication']['id'],'SUCCEEDED');newstate=copy.deepcopy(state);newstate['receipt']=replacement;newstate['revision']=state['replacementRevision'];op.java('LiveFixture','verify',newstate);q=self.query(op,'QUERY_REPLACEMENT',True);self.check('v2_replacement_exact_publication_admission',all(e['publicationId']==replacement['publication']['id'] for e in q['evidence']))
            op.java('LiveFixture','revoke',newstate);q=self.query(op,'QUERY_REVOKED',False);inv=self.inventory(op);self.check('v2_revoke_retains_unclaimed_cleanup_and_no_admission',not q['evidence'] and all(j['claim_count']==0 for j in inv['jobs'] if j['kind']=='CLEANUP'));aggregate=self.ledger(op,True);save(self.out/'v2-aggregate-ledger.json',aggregate);op.stop()
            for phase in ('S5A','S5B'):
                op=self.v2(phase,base,state,dict(replacementProducerRecordSha256=sha((self.out/'S4.json').read_bytes())));op.java('LiveRuntime',detached=True);logs=self.ready(op);self.check('v2_coherent_disable_'+phase,self.inventory(op)==inv and '"knowledge.publication.api-enabled":"true"' in logs and '"knowledge.publication.activation-enabled":"false"' in logs);op.stop()
            op=self.v2('S5',base,state,dict(replacementProducerRecordSha256=sha((self.out/'S4.json').read_bytes())));op.java('LiveRuntime',detached=True);self.ready(op);self.check('v2_old_image_all_off_selected_catalog_rows_equal',self.inventory(op)==inv);op.stop()
            from rag_live_real import RealOperator
            inspection=RealOperator.verify_ledgers(op);self.check('v2_stopped_owned_container_read_only_ledger_inspection',inspection['aggregate.json']['counts']['documentEmbeddings']==4)
            tls=json.loads(op.docker('exec',tls_name,'cat','/tmp/tls-fake-evidence.json'));save(self.out/'tls-evidence.json',tls);self.check('v2_actual_tls_attempts_document_and_query',tls['http']==tls['countTokens']+tls['embeddings'] and tls['embeddings']>=8 and aggregate['counts']['providerHttp']==tls['http'] and aggregate['counts']['documentEmbeddings']==4 and aggregate['counts']['queryEmbeddings']==4)
            fake=json.loads(op.docker('exec',self.fake_name,'cat','/tmp/fake-evidence.json'));save(self.out/'trap-evidence.json',fake);self.check('v2_no_unrelated_transport_connections',not any(fake['forbiddenConnections'].values()))
            save(self.out/'result.json',dict(status='PASS',checks=len(self.results),scope='OFFLINE_V2_TLS_ONLY',realProviderCalls=0,realApprovalGranted=False,testJarSha256=sha(self.jar.read_bytes())))
        finally:
            if self.op:
                stopped=[];failures=[]
                for c in reversed(self.op.state['containers']):
                    try:
                        self.op.owned(c['name'])
                        if self.op.docker('inspect','--format','{{.State.Running}}',c['id']).strip()=='true':self.op.docker('stop','--time','10',c['id'],timeout=60)
                        stopped.append(dict(id=c['id'],status=self.op.docker('inspect','--format','{{.State.Status}}',c['id']).strip()))
                    except Exception as error:failures.append(dict(id=c['id'],errorClass=type(error).__name__))
                save(self.out/'stop-evidence.json',dict(containers=stopped,failures=failures,volumesRetained=self.op.state['volumes']));require(not failures,'OWNED_STOP_NOT_CONFIRMED')

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--build',required=True);p.add_argument('--output',required=True);a=p.parse_args();V2Rehearsal(a.build,a.output).run()
