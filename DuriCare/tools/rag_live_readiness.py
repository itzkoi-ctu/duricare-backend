"""Actual-image negative startup before/after explicit disposable expansion."""
from rag_live_rehearsal import *

class Readiness(Rehearsal):
    def catalog(self,op):
        s=op.r['target']['schema']
        return op.sql("BEGIN READ ONLY; SELECT md5(string_agg(c.relname||':'||a.attname||':'||a.atttypid::text,'|' ORDER BY c.relname,a.attnum)) FROM pg_class c JOIN pg_attribute a ON a.attrelid=c.oid WHERE c.relnamespace='"+s+"'::regnamespace AND a.attnum>0 AND NOT a.attisdropped; SELECT md5(string_agg(proname||':'||prosrc,'|' ORDER BY proname)) FROM pg_proc WHERE pronamespace='"+s+"'::regnamespace; SELECT count(*) FROM "+s+".knowledge_publication WHERE status='ACTIVE'; COMMIT;")

    def run(self):
        try:
            r=self.base();op=self.stage(r,'setup');op.provision();self.fake(op);op.init_budget();op.java('LiveFixture','bootstrap-no-evidence');op.restrict_role()
            p=copy.deepcopy(r);p['stage']='PREFLIGHT';p['flags']=dict.fromkeys(('api','worker','reader','activation'),False)
            before=self.catalog(op);op,logs=self.start(p,'pre-expansion',False)
            after=self.catalog(op);save(self.out/'pre-expansion-catalog.json',dict(before=before,after=after))
            self.check('missing_evidence_schema_fails_validate_without_ddl',after==before and 'missing column [knowledge_evidence]' in logs)
            # Explicit approved fixture SQL only. No production datasource.
            setup=Operator(self.out/'setup/record.json',self.out/'state.json');receipt=setup.java('LiveFixture','expand-evidence');save(self.out/'collection-creation.json',receipt)
            op,logs=self.start(p,'post-expansion');self.check('expanded_schema_all_off_actual_image', '"kind":"READY"' in logs);op.stop()
            p['flags'].update(api=True,reader=True)
            p['identity']=dict(status='MATCHED_TEST_ONLY',engine='RAG-LIVE-FAKE-1',legacyCollection=r['target']['legacyCollection'],governedCollection=r['target']['collection'],model=r['model']['id'],revision=r['model']['revision'],dimension=3072,creationReceiptSha256=sha((self.out/'collection-creation.json').read_bytes()))
            for mode in ['MISSING','MISMATCH']:
                p['queryBinding']=mode;before=self.catalog(op);op,logs=self.start(p,mode.lower()+'-query',False)
                after=self.catalog(op);save(self.out/(mode.lower()+'-catalog.json'),dict(before=before,after=after))
                self.check(mode.lower()+'_query_binding_fails_before_provider_or_ddl',after==before and 'GOVERNED_SHARED_FINGERPRINT_BINDING_REQUIRED' in logs)
            # Real native adapter with actual Qdrant outage. Reader construction
            # is metadata-only; first read fails before QUERY embedding.
            p['queryBinding']='NATIVE';p['queries']=[QUERY];p['limits']['vectorRpc']=4
            op.owned(r['target']['vectorContainer']);op.docker('stop','--time','10',r['target']['vectorContainer'])
            op,logs=self.start(p,'vector-outage');end=time.monotonic()+25
            while time.monotonic()<end:
                logs=op.docker('logs',op.r['target']['appContainer'])
                if '"kind":"REFUSED"' in logs:break
                time.sleep(.2)
            require('"kind":"REFUSED"' in logs,'OUTAGE_NOT_REFUSED');(self.out/'vector-outage.log').write_text(logs,encoding='utf8')
            fake=json.loads(op.docker('exec',self.fake_name,'cat','/tmp/fake-evidence.json'));save(self.out/'fake-evidence.json',fake)
            self.check('native_vector_outage_precedes_any_embedding',fake['http']==0 and not any(fake['forbiddenConnections'].values()))
            save(self.out/'result.json',dict(status='PASS',checks=len(self.results),scope='DISPOSABLE_READINESS_ONLY',realProviderCalls=0))
        finally:
            if self.op:
                stopped=[]
                # Reload state: explicit expansion helper is a separate process.
                self.op.state=load(self.out/'state.json')
                for c in reversed(self.op.state['containers']):
                    self.op.owned(c['name'])
                    if self.op.docker('inspect','--format','{{.State.Running}}',c['name']).strip()=='true':self.op.docker('stop','--time','10',c['name'],timeout=25)
                    stopped.append(dict(name=c['name'],id=c['id'],status=self.op.docker('inspect','--format','{{.State.Status}}',c['name']).strip()))
                save(self.out/'stop-evidence.json',dict(containers=stopped,volumesRetained=self.op.state['volumes']))

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--build',required=True);p.add_argument('--output',required=True);a=p.parse_args();Readiness(a.build,a.output).run()
