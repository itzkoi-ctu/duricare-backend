"""Pure offline tests. All grants/IDs/credentials here are synthetic test values."""
import copy,json,os,sys,tempfile,time,unittest,uuid
from pathlib import Path
from unittest.mock import patch
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import rag_live_real as real
import rag_live_packet as packet

class RealOperatorChecks(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp=tempfile.TemporaryDirectory(prefix='rag-live-offline-',dir=os.environ.get('RAG_LIVE_OFFLINE_TEST_ROOT',str(Path.cwd())));cls.root=Path(cls.tmp.name)
        cls.art=cls.root/'artifacts.json';source=dict(imageId='sha256:'+'a'*64,appJarSha256='b'*64,helperJarSha256='c'*64)
        real.save(cls.art,dict(images=[dict(label='accepted',**source),dict(label='rollback',**source)]))
    @classmethod
    def tearDownClass(cls):cls.tmp.cleanup()
    def setUp(self):
        self.out=self.root/str(time.time_ns());self.r=packet.setup(self.art,self.out);self.path=self.out/'setup.json';self.h=real.sha(self.path.read_bytes())
    def write(self,r):real.save(self.path,r);self.h=real.sha(self.path.read_bytes())
    def grant(self,actions=None):
        value=real.load(self.out/'APPROVAL.json');value.update(status='GRANTED',approver='HUMAN',validUntilEpochMillis=int(time.time()*1000)+600000,approvalReference='OFFLINE-UNIT-TEST-NOT-A-RUNTIME-GRANT');value['authorizations']={self.h:actions or self.r['commands']};real.save(self.out/'APPROVAL.json',value);return value
    def test_concrete_setup_zero_provider_no_unknown_uuids(self):
        checked,_=real.check(self.path,self.h);self.assertEqual(checked['runtime']['fixtures'],[]);self.assertEqual(checked['runtime']['limits']['providerHttp'],0);self.assertEqual(real.load(self.out/'APPROVAL.json')['status'],'NOT_GRANTED')
    def test_wrong_hash(self):
        with self.assertRaisesRegex(RuntimeError,'EXACT_RECORD_SHA'):real.check(self.path,'0'*64)
    def test_unknown_root(self):
        self.r['future']=True;self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'REAL_RECORD_KEYS'):real.check(self.path,self.h)
    def test_offline_mode_cannot_execute_real(self):
        self.r['proofMode']='OFFLINE_REHEARSAL';self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'OFFLINE_RECORD_NOT_REAL'):real.check(self.path,self.h)
    def test_foreign_endpoint(self):
        self.r['runtime']['target']['apiOrigin']='https://example.invalid';self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'LOCAL_TARGET'):real.check(self.path,self.h)
    def test_foreign_collection(self):
        self.r['runtime']['target']['collection']='production';self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'IDENTIFIER'):real.check(self.path,self.h)
    def test_provider_setup_cap_nonzero(self):
        self.r['runtime']['limits']['providerHttp']=1;self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'PROVIDER_FORBIDDEN'):real.check(self.path,self.h)
    def test_ddl_update(self):
        self.r['runtime']['policy']['ddlAuto']='update';self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'UNSAFE_STARTUP'):real.check(self.path,self.h)
    def test_provider_other_model(self):
        self.r['runtime']['model']['id']='other';self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'MODEL_PROFILE'):real.check(self.path,self.h)
    def test_source_wrong_base(self):
        self.r['runtime']['source']['commit']='0'*40;self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'SOURCE_BASE'):real.check(self.path,self.h)
    def test_llm_cap(self):
        self.r['runtime']['limits']['llmHttp']=1;self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'LLM_NOT_APPROVED'):real.check(self.path,self.h)
    def test_boolean_counter(self):
        self.r['runtime']['limits']['apiHttp']=True;self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'LIMIT'):real.check(self.path,self.h)
    def test_float_counter(self):
        self.r['runtime']['limits']['apiHttp']=0.5;self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'LIMIT'):real.check(self.path,self.h)
    def test_unknown_nested_target(self):
        self.r['runtime']['target']['repairOnStartup']=True;self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'TARGET_KEYS'):real.check(self.path,self.h)
    def test_input_exact_hash(self):
        self.r['inputs']['legacy']['text']+=' changed';self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'INPUT_BYTES'):real.check(self.path,self.h)
    def test_driver_manifest_drift(self):
        (self.out/'driver-manifest.json').write_text('{}')
        with self.assertRaisesRegex(RuntimeError,'DRIVER_MANIFEST_DRIFT'):real.check(self.path,self.h)
    def test_duplicate_json(self):
        self.path.write_text('{"format":1,"format":2}')
        with self.assertRaisesRegex(RuntimeError,'DUPLICATE_JSON_KEY'):real.load(self.path)
    def test_unknown_authorization_before_credentials_or_docker(self):
        op=real.RealOperator(self.path,self.h,'PROVISION')
        with patch.object(op,'credential_env',side_effect=AssertionError('CREDENTIAL_READ')),patch.object(op,'docker',side_effect=AssertionError('DOCKER_IO')):
            with self.assertRaisesRegex(RuntimeError,'EXECUTION_NOT_AUTHORIZED'):op.preflight_new_or_owned()
    def test_expired_grant(self):
        a=self.grant();a['validUntilEpochMillis']=1;real.save(self.out/'APPROVAL.json',a)
        with self.assertRaisesRegex(RuntimeError,'GRANT_EXPIRED'):real.grant(self.path,self.r,self.h,'PROVISION')
    def test_wrong_command(self):
        self.grant(['STATUS'])
        with self.assertRaisesRegex(RuntimeError,'ACTION_NOT_APPROVED'):real.grant(self.path,self.r,self.h,'PROVISION')
    def test_missing_record_grant(self):
        a=self.grant();a['authorizations']={'0'*64:self.r['commands']};real.save(self.out/'APPROVAL.json',a)
        with self.assertRaisesRegex(RuntimeError,'ACTION_NOT_APPROVED'):real.grant(self.path,self.r,self.h,'PROVISION')
    def test_identity_policy_not_dimension_only(self):
        self.r['identityPolicy']['servedRevisionAssurance']='IMMUTABLE_VERIFIED';self.write(self.r)
        with self.assertRaisesRegex(RuntimeError,'IDENTITY_POLICY_HASH'):real.check(self.path,self.h)
    def test_window_starts_after_successful_preflight_once(self):
        self.grant();op=real.RealOperator(self.path,self.h,'PROVISION');events=[]
        def preflight():
            self.assertFalse((self.out/'WINDOW.json').exists());events.append('preflight');return {'fake':'OFFLINE_ONLY'}
        with patch.object(op,'preflight_new_or_owned',side_effect=preflight):op.open_window()
        self.assertEqual(events,['preflight']);w=real.load(self.out/'WINDOW.json');self.assertLessEqual(w['deadlineEpochMillis']-w['startedEpochMillis'],600000)
        with self.assertRaisesRegex(RuntimeError,'WINDOW_ALREADY_EXISTS'):op.open_window()
    def test_preflight_failure_never_opens_window(self):
        self.grant();op=real.RealOperator(self.path,self.h,'PROVISION')
        with patch.object(op,'preflight_new_or_owned',side_effect=RuntimeError('FAKE_MISSING_REFERENCE')):
            with self.assertRaisesRegex(RuntimeError,'FAKE_MISSING_REFERENCE'):op.open_window()
        self.assertFalse((self.out/'WINDOW.json').exists())
    def test_one_shot_no_replay_after_unknown_outcome(self):
        op=real.RealOperator(self.path,self.h,'PROVISION');real.save(op.journal_path,dict(commands={}));calls=[]
        with patch.object(op,'refresh'):
            with self.assertRaisesRegex(RuntimeError,'UNKNOWN'):op.one_shot('PREPARE',lambda:(_ for _ in ()).throw(RuntimeError('UNKNOWN')))
            with self.assertRaisesRegex(RuntimeError,'COMMAND_ALREADY_STARTED'):op.one_shot('PREPARE',lambda:calls.append(1))
        self.assertEqual(calls,[])
    def test_valid_provider_proof_not_redated(self):
        now=int(time.time()*1000);p=dict(format='RAG-LIVE-FREE-PROOF-2',authority='HUMAN_OPERATOR',provider='GOOGLE_GENAI_DEVELOPER_API',projectRef='TEST-only-project',credentialReference='GEMINI_API_KEY',usageTier='FREE',billingEnabled=False,checkedAtEpochMillis=now,attestationReference='TEST-only')
        real.save(self.out/'FREE-TIER-PROJECT.json',p);self.assertEqual(real.proof(self.path,self.r,now),p)
        with self.assertRaisesRegex(RuntimeError,'PROOF_STALE'):real.proof(self.path,self.r,now+86400001)
    def test_billing_enabled(self):
        now=int(time.time()*1000);real.save(self.out/'FREE-TIER-PROJECT.json',dict(format='RAG-LIVE-FREE-PROOF-2',authority='HUMAN_OPERATOR',provider='GOOGLE_GENAI_DEVELOPER_API',projectRef='TEST',credentialReference='GEMINI_API_KEY',usageTier='FREE',billingEnabled=True,checkedAtEpochMillis=now,attestationReference='TEST'))
        with self.assertRaisesRegex(RuntimeError,'FREE_PROJECT_UNKNOWN'):real.proof(self.path,self.r,now)
    def test_positive_canary_required(self):
        with self.assertRaisesRegex(RuntimeError,'POSITIVE_LEGACY'):real.query_assertions(dict(llmCalls=0,hits=[],admitted=False,evidence=[]),self.r['inputs'])
    def test_pending_must_not_admit_governed(self):
        q=dict(llmCalls=0,hits=[dict(content=self.r['inputs']['legacy']['text'])],admitted=True,evidence=[{}])
        with self.assertRaisesRegex(RuntimeError,'GOVERNED_NEGATIVE'):real.query_assertions(q,self.r['inputs'])
    def test_successor_requires_actual_setup_receipt(self):
        with self.assertRaises(FileNotFoundError):packet.successors(self.path,self.out/'successor')
    def test_emergency_stop_survives_driver_drift_and_corrupt_journal(self):
        (self.out/'driver-manifest.json').write_text('{}');real.save(self.out/'operator-state.json',dict(target=self.r['runtime']['target'],containers=[],volumes=[]));op=real.RealOperator(self.path,self.h,'STOP');op.journal_path.write_text('corrupt')
        op.halt();self.assertTrue((self.out/('stop-'+self.h+'.json')).exists())
    def test_setup_restricts_role_before_start_and_stops_on_failure(self):
        op=real.RealOperator(self.path,self.h,'PROVISION');events=[]
        def open_window():real.save(op.journal_path,dict(commands={}))
        def java(command,mode=None,body=None,detached=False):
            events.append(mode or 'app-start')
            if command=='LiveRuntime':raise RuntimeError('TEST_START_FAILURE')
            return {'scope':'OFFLINE_ONLY'}
        def restrict():events.append('restrict-role')
        with patch.object(op,'open_window',side_effect=open_window),patch.object(op,'refresh'),patch.object(op,'provision'),patch.object(op,'target_receipt'),patch.object(op,'init_budget'),patch.object(op,'java',side_effect=java),patch.object(op,'restrict_role',side_effect=restrict),patch.object(op,'halt',side_effect=lambda:events.append('halt')):
            with self.assertRaisesRegex(RuntimeError,'TEST_START_FAILURE'):op.setup()
        self.assertLess(events.index('restrict-role'),events.index('app-start'));self.assertEqual(events[-1],'halt')
    def synthetic_setup_outputs(self):
        source,revision,publication,job,replacement=[str(uuid.uuid4()) for _ in range(5)]
        chunks=lambda name:[dict(chunkId=str(uuid.uuid4()),content=self.r['inputs'][name]['text'])]
        fixtures=dict(revision=dict(sourceId=source,id=revision,chunks=chunks('primary')),receipt=dict(publication=dict(id=publication,sourceId=source,revisionId=revision),job=dict(id=job,kind='INDEX')),replacementRevision=dict(sourceId=source,id=replacement,chunks=chunks('replacement')),replacementRequestId=str(uuid.uuid4()))
        real.save(self.out/'fixtures.json',fixtures);real.save(self.out/'SETUP-INVENTORY.json',dict(jobs=[dict(status='QUEUED',claim_count=0)],publications=[dict(status='PENDING')]))
        real.save(self.out/'SETUP-COMPLETE.json',dict(recordSha256=self.h,fixturesSha256=real.sha((self.out/'fixtures.json').read_bytes()),inventorySha256=real.sha((self.out/'SETUP-INVENTORY.json').read_bytes())))
        # Fabricated structural unit-test objects, never an execution receipt.
        # Docker ownership verification is intentionally not replaced by these tests.
        real.save(self.out/'TARGETS.json',dict(format='RAG-LIVE-TARGETS-2',producerRecordSha256=self.h,scope='REAL_TEST',executionId=self.r['executionId']));real.save(self.out/'creation-receipt.json',dict(scope='REAL_TEST',engine='GOOGLE_GENAI_TEST_PAIR_PROFILE',executionId=self.r['executionId'],producerRecordSha256=self.h,identityPolicySha256=self.r['identityPolicy']['policySha256']));real.save(self.out/'operator-state.json',dict(target=self.r['runtime']['target'],containers=[],volumes=[]))
        proof=self.out/'test-project-proof.json';real.save(proof,dict(format='RAG-LIVE-FREE-PROOF-2',authority='HUMAN_OPERATOR',provider='GOOGLE_GENAI_DEVELOPER_API',projectRef='TEST-not-real-project',credentialReference='GEMINI_API_KEY',usageTier='FREE',billingEnabled=False,checkedAtEpochMillis=int(time.time()*1000),attestationReference='OFFLINE-ONLY'))
        return fixtures,proof
    def test_successors_bind_observed_ids_stage_dependencies_proof_and_remain_ungranted(self):
        fixture,proof=self.synthetic_setup_outputs();records=packet.successors(self.path,self.out/'successor',proof)
        self.assertEqual(len(records),7);a=real.load(self.out/'successor/APPROVAL.json');self.assertEqual(a['status'],'NOT_GRANTED')
        for path in records:
            r=real.load(path);self.assertEqual(r['runtime']['fixtures'][0]['jobId'],fixture['receipt']['job']['id']);self.assertEqual(r['bindings']['providerProofSha256'],real.sha(proof.read_bytes()))
            if r['stageId']!='S1':self.assertEqual(r['bindings']['preparationRecordSha256'],real.sha(records[0].read_bytes()))
        self.assertEqual(real.load(records[-1])['bindings']['replacementProducerRecordSha256'],real.sha(records[3].read_bytes()))
        self.assertEqual([real.load(p)['runtime']['flags'] for p in records[-3:]],[dict(api=True,worker=True,reader=True,activation=False),dict(api=True,worker=False,reader=False,activation=False),dict(api=False,worker=False,reader=False,activation=False)])
    def test_successors_without_new_proof_not_finalized(self):
        self.synthetic_setup_outputs()
        with self.assertRaisesRegex(RuntimeError,'CURRENT_HUMAN_PROJECT_PROOF_REQUIRED'):packet.successors(self.path,self.out/'successor')
    def test_fake_receipt_never_promoted_to_real_successors(self):
        _,proof=self.synthetic_setup_outputs();t=real.load(self.out/'TARGETS.json');t['scope']='DISPOSABLE';real.save(self.out/'TARGETS.json',t)
        with self.assertRaisesRegex(RuntimeError,'FAKE_OR_FOREIGN_SETUP_RECEIPT_REFUSED'):packet.successors(self.path,self.out/'successor',proof)

if __name__=='__main__':unittest.main(verbosity=2)
