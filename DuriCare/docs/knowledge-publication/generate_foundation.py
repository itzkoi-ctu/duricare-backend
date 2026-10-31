"""Deterministic reviewed SQL builder. Never connects to a database.

Catalog bootstrap is for disposable fixture capture only; release SQL always checks
the pinned PostgreSQL catalog contract. Run from Maven project directory.
"""
from pathlib import Path
import json,re,sys
root=Path(__file__).resolve().parents[2];dest=root/'src/main/resources/db'
tables={
'knowledge_publication_head':'''source_id uuid PRIMARY KEY REFERENCES __SCHEMA__.knowledge_source(id),
version bigint NOT NULL DEFAULT 0 CHECK(version>=0), generation bigint NOT NULL DEFAULT 0 CHECK(generation>=0),
active_publication_id uuid, pending_publication_id uuid, updated_at timestamptz NOT NULL,
CHECK(active_publication_id IS DISTINCT FROM pending_publication_id OR active_publication_id IS NULL)''',
'knowledge_publication':'''id uuid PRIMARY KEY, source_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_source(id),
revision_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_source_revision(id), revision_number integer NOT NULL CHECK(revision_number>0),
generation bigint NOT NULL CHECK(generation>0), approved_revision_version bigint NOT NULL CHECK(approved_revision_version>=0),
decision_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_review_decision(id), tier_policy_version text NOT NULL CHECK(tier_policy_version='DURI-1B-v1'),
assessed_tier text NOT NULL CHECK(assessed_tier IN ('A','B','C','D','E')), approval_binding jsonb NOT NULL, approval_hash varchar(64) NOT NULL CHECK(approval_hash~'^[a-f0-9]{64}$'),
requested_by bigint NOT NULL REFERENCES __SCHEMA__.app_user(id), requested_at timestamptz NOT NULL, request_reason text NOT NULL CHECK(length(btrim(request_reason)) BETWEEN 1 AND 4000),
disclosure_confirmed boolean NOT NULL CHECK(disclosure_confirmed), projection_version integer NOT NULL CHECK(projection_version=1),
manifest jsonb NOT NULL CHECK(manifest->>'sourceUrl' IS NULL OR manifest->>'sourceUrl'~'^https?://'), manifest_hash varchar(64) NOT NULL CHECK(manifest_hash~'^[a-f0-9]{64}$'), chunk_count integer NOT NULL CHECK(chunk_count BETWEEN 1 AND 20),
fingerprint jsonb NOT NULL, fingerprint_hash varchar(64) NOT NULL CHECK(fingerprint_hash~'^[a-f0-9]{64}$'),
status varchar(32) NOT NULL CHECK(status IN ('PENDING','ACTIVE','SUPERSEDED','REVOKED')), accepted_run_id uuid,
activated_at timestamptz, superseded_at timestamptz, revoked_at timestamptz,
UNIQUE(source_id,generation), UNIQUE(id,source_id), UNIQUE(id,revision_id),
CHECK((status='PENDING' AND accepted_run_id IS NULL AND activated_at IS NULL AND superseded_at IS NULL AND revoked_at IS NULL)
 OR (status='REVOKED' AND revoked_at IS NOT NULL) OR (status IN ('ACTIVE','SUPERSEDED') AND accepted_run_id IS NOT NULL AND activated_at IS NOT NULL))''',
'knowledge_publication_job':'''id uuid PRIMARY KEY, publication_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_publication(id),
kind varchar(32) NOT NULL CHECK(kind IN ('INDEX','CLEANUP')), previous_job_id uuid,
status varchar(32) NOT NULL CHECK(status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE','SUCCEEDED','FAILED','CANCELLED')),
phase varchar(32) CHECK(phase IN ('VALIDATE','EMBED','INDEX','VERIFY','ACTIVATE','CLEANUP')),
created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, claim_count bigint NOT NULL DEFAULT 0 CHECK(claim_count BETWEEN 0 AND 5),
max_claims integer NOT NULL DEFAULT 5 CHECK(max_claims=5), next_attempt_at timestamptz, error_code varchar(32),
fence bigint NOT NULL DEFAULT 0 CHECK(fence>=0), lease_owner uuid, lease_until timestamptz, current_run_id uuid, cleanup_target jsonb,
UNIQUE(id,publication_id), FOREIGN KEY(previous_job_id,publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id,publication_id),
CHECK((kind='INDEX' AND cleanup_target IS NULL) OR (kind='CLEANUP' AND cleanup_target IS NOT NULL)),
CHECK((status='RUNNING' AND lease_owner IS NOT NULL AND lease_until IS NOT NULL AND current_run_id IS NOT NULL)
 OR (status<>'RUNNING' AND lease_owner IS NULL AND lease_until IS NULL AND current_run_id IS NULL)),
CHECK(error_code IS NULL OR error_code IN ('EMBEDDING_TIMEOUT','VECTOR_UNAVAILABLE','RATE_LIMITED','MANIFEST_MISMATCH','FINGERPRINT_MISMATCH','LEASE_EXPIRED','CANCELLED','INELIGIBLE_SNAPSHOT','CLEANUP_FAILED','GATE_UNAVAILABLE','RETRY_EXHAUSTED'))''',
'knowledge_publication_run':'''id uuid PRIMARY KEY, job_id uuid NOT NULL, publication_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_publication(id),
fence bigint NOT NULL CHECK(fence>0), status varchar(32) NOT NULL CHECK(status IN ('RUNNING','VERIFIED','SUCCEEDED','FAILED','EXPIRED','CANCELLED')),
started_at timestamptz NOT NULL, finished_at timestamptz, last_lease_until timestamptz NOT NULL,
expected_points integer NOT NULL CHECK(expected_points BETWEEN 0 AND 20), verified_points integer NOT NULL CHECK(verified_points BETWEEN 0 AND 20),
verification_receipt jsonb, receipt_hash varchar(64) CHECK(receipt_hash~'^[a-f0-9]{64}$'), error_code varchar(32),
UNIQUE(job_id,fence), UNIQUE(id,publication_id), FOREIGN KEY(job_id,publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id,publication_id) DEFERRABLE INITIALLY DEFERRED''',
'knowledge_publication_event':'''id uuid PRIMARY KEY, source_id uuid NOT NULL, publication_id uuid NOT NULL, job_id uuid, run_id uuid,
actor_kind varchar(32) NOT NULL CHECK(actor_kind IN ('ADMIN','WORKER')), actor_user_id bigint REFERENCES __SCHEMA__.app_user(id), occurred_at timestamptz NOT NULL,
action varchar(32) NOT NULL CHECK(action IN ('REQUESTED','RETRY_REQUESTED','REVOKED','CLAIMED','LEASE_EXPIRED','VERIFIED','WAITING_GATE','ACTIVATED','SUPERSEDED','JOB_FAILED','CLEANUP_QUEUED','CLEANUP_SUCCEEDED','CANCELLED')),
previous_status varchar(32) CHECK(previous_status IS NULL OR previous_status IN ('PENDING','ACTIVE','SUPERSEDED','REVOKED')),
new_status varchar(32) CHECK(new_status IS NULL OR new_status IN ('PENDING','ACTIVE','SUPERSEDED','REVOKED')), reason text CHECK(reason IS NULL OR length(btrim(reason)) BETWEEN 1 AND 4000),
request_id uuid, request_fingerprint varchar(64), operation varchar(32), response_status integer, response_snapshot jsonb,
FOREIGN KEY(publication_id,source_id) REFERENCES __SCHEMA__.knowledge_publication(id,source_id),
FOREIGN KEY(job_id,publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id,publication_id),
FOREIGN KEY(run_id,publication_id) REFERENCES __SCHEMA__.knowledge_publication_run(id,publication_id),
CHECK((actor_kind='ADMIN' AND actor_user_id IS NOT NULL AND request_id IS NOT NULL AND request_fingerprint IS NOT NULL AND request_fingerprint~'^[a-f0-9]{64}$'
 AND operation IS NOT NULL AND operation IN ('PUBLISH','RETRY_INDEX','REVOKE','RETRY_CLEANUP') AND response_status IS NOT NULL AND response_status IN (200,202) AND response_snapshot IS NOT NULL AND reason IS NOT NULL)
 OR (actor_kind='WORKER' AND actor_user_id IS NULL AND request_id IS NULL AND request_fingerprint IS NULL AND operation IS NULL AND response_status IS NULL AND response_snapshot IS NULL))'''
}
functions={}
functions['kp_canonical']=('value jsonb','text',r'''
DECLARE kind text:=jsonb_typeof(value); result text; item jsonb; k text; keys text[]; ch text; i integer;
BEGIN
 IF kind='object' THEN
  IF value ? 'chunks' THEN keys:=ARRAY['sourceId','revisionId','revisionNumber','sourceTitle','sourceUrl','year','edition','assessedTier','tierPolicyVersion','chunks'];
  ELSIF value ? 'originalExcerpt' THEN RAISE EXCEPTION 'Private projection rejected';
  ELSIF value ? 'chunkTitle' THEN keys:=ARRAY['chunkId','position','chunkTitle','topic','stage','content','locator'];
  ELSIF value ? 'decisionId' THEN keys:=ARRAY['sourceId','revisionId','revisionNumber','approvedRevisionVersion','decisionId','assignmentId','reviewerUserId','contributorUserId','policyVersion','assessedTier','checkedSource','checkedFaithfulness','checkedApplicability','conflictOfInterestDeclared'];
  ELSIF value ? 'embeddingModelId' THEN keys:=ARRAY['projectionVersion','embeddingModelId','embeddingModelRevision','dimension','distance','collection'];
  ELSE RAISE EXCEPTION 'Unknown canonical object'; END IF;
  IF (SELECT count(*) FROM jsonb_object_keys(value))<>cardinality(keys) OR NOT value ?& keys THEN RAISE EXCEPTION 'Canonical key mismatch'; END IF;
  result:='{'; FOREACH k IN ARRAY keys LOOP result:=result||CASE WHEN result='{' THEN '' ELSE ',' END||to_json(k)::text||':'||__SCHEMA__.kp_canonical(value->k); END LOOP; RETURN result||'}';
 ELSIF kind='array' THEN result:='['; FOR item IN SELECT * FROM jsonb_array_elements(value) LOOP result:=result||CASE WHEN result='[' THEN '' ELSE ',' END||__SCHEMA__.kp_canonical(item); END LOOP; RETURN result||']';
 ELSIF kind='string' THEN
  result:='"'; FOR i IN 1..length(value#>>'{}') LOOP ch:=substr(value#>>'{}',i,1); result:=result||CASE WHEN ch IN ('"',E'\\') THEN E'\\'||ch WHEN ascii(ch)<32 THEN E'\\u'||lpad(to_hex(ascii(ch)),4,'0') ELSE ch END; END LOOP; RETURN result||'"';
 ELSIF kind='number' THEN IF value::text !~ '^-?[0-9]+$' THEN RAISE EXCEPTION 'Canonical integer required'; END IF; RETURN value::text;
 ELSE RETURN value::text; END IF;
END
''')
functions['kp_guard']=('','trigger',r'''
DECLARE r record; d record; a record; owner_id bigint; expected jsonb; binding jsonb; chunks jsonb; m jsonb;
BEGIN
 IF TG_OP='DELETE' OR TG_OP='TRUNCATE' THEN RAISE EXCEPTION 'Publication history is retained' USING ERRCODE='23514'; END IF;
 IF TG_TABLE_NAME='knowledge_publication_event' THEN
  IF TG_OP<>'INSERT' THEN RAISE EXCEPTION 'Publication audit is append only' USING ERRCODE='23514'; END IF;
  IF NEW.actor_kind='ADMIN' THEN
   IF NOT EXISTS(SELECT FROM __SCHEMA__.app_user WHERE id=NEW.actor_user_id AND enabled AND role='ADMIN' AND farm_id IS NULL) THEN RAISE EXCEPTION 'Publisher unavailable' USING ERRCODE='23514'; END IF;
   IF NEW.response_snapshot->>'requestId' IS DISTINCT FROM NEW.request_id::text OR NEW.response_snapshot->>'operation' IS DISTINCT FROM NEW.operation
    OR NEW.response_snapshot->>'replayed' IS DISTINCT FROM 'false' OR NEW.response_snapshot#>>'{publication,id}' IS DISTINCT FROM NEW.publication_id::text
    OR NEW.response_snapshot#>>'{publication,sourceId}' IS DISTINCT FROM NEW.source_id::text OR NEW.response_snapshot#>>'{head,sourceId}' IS DISTINCT FROM NEW.source_id::text
    OR NEW.response_snapshot#>>'{publication,status}' IS DISTINCT FROM NEW.new_status OR NEW.response_snapshot#>>'{job,id}' IS DISTINCT FROM NEW.job_id::text
    OR jsonb_typeof(NEW.response_snapshot#>'{head,version}') IS DISTINCT FROM 'number'
    OR NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_head WHERE source_id=NEW.source_id AND version=(NEW.response_snapshot#>>'{head,version}')::bigint)
    OR NEW.response_status<>(CASE WHEN NEW.operation='REVOKE' THEN 200 ELSE 202 END)
    OR NEW.action<>(CASE WHEN NEW.operation='PUBLISH' THEN 'REQUESTED' WHEN NEW.operation='REVOKE' THEN 'REVOKED' ELSE 'RETRY_REQUESTED' END)
    THEN RAISE EXCEPTION 'Incoherent receipt' USING ERRCODE='23514'; END IF;
  END IF; RETURN NEW;
 END IF;
 IF TG_TABLE_NAME='knowledge_publication_head' THEN
  IF TG_OP='UPDATE' AND (NEW.source_id<>OLD.source_id OR NEW.version<>OLD.version+1 OR NEW.generation<OLD.generation OR NEW.generation>OLD.generation+1) THEN RAISE EXCEPTION 'Invalid head transition' USING ERRCODE='23514'; END IF; RETURN NEW;
 END IF;
 IF TG_TABLE_NAME='knowledge_publication' THEN
  IF TG_OP='UPDATE' THEN
   IF (to_jsonb(NEW)-ARRAY['status','accepted_run_id','activated_at','superseded_at','revoked_at']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['status','accepted_run_id','activated_at','superseded_at','revoked_at']) THEN RAISE EXCEPTION 'Immutable manifest' USING ERRCODE='23514'; END IF;
   IF OLD.status IN ('REVOKED','SUPERSEDED') AND NEW.status<>OLD.status AND NOT(OLD.status='SUPERSEDED' AND NEW.status='REVOKED') THEN RAISE EXCEPTION 'Terminal publication' USING ERRCODE='23514'; END IF;
   -- Package A has no verified worker/gate. Reject activation even through direct SQL.
   IF NEW.status='ACTIVE' OR NEW.accepted_run_id IS DISTINCT FROM OLD.accepted_run_id OR NEW.activated_at IS DISTINCT FROM OLD.activated_at THEN RAISE EXCEPTION 'Publication activation not installed' USING ERRCODE='23514'; END IF;
   RETURN NEW;
  END IF;
  SELECT * INTO r FROM __SCHEMA__.knowledge_source_revision WHERE id=NEW.revision_id;
  SELECT * INTO d FROM __SCHEMA__.knowledge_review_decision WHERE id=NEW.decision_id;
  SELECT * INTO a FROM __SCHEMA__.knowledge_review_assignment WHERE id=d.assignment_id;
  SELECT owner_user_id INTO owner_id FROM __SCHEMA__.knowledge_source WHERE id=NEW.source_id AND latest_revision_id=NEW.revision_id;
  IF owner_id IS NULL OR r.source_id<>NEW.source_id OR r.status<>'APPROVED' OR r.version<>NEW.approved_revision_version OR r.revision_number<>NEW.revision_number
   OR d.id IS NULL OR d.revision_id<>r.id OR d.outcome<>'APPROVED' OR a.id IS NULL OR a.revision_id<>r.id OR a.status<>'COMPLETED' OR a.reviewer_user_id<>d.reviewer_user_id OR d.reviewer_user_id=owner_id
   OR NOT d.checked_source OR NOT d.checked_faithfulness OR NOT d.checked_applicability OR d.conflict_of_interest_declared OR d.assessed_tier NOT IN ('A','B','C','D','E') OR length(btrim(coalesce(d.tier_rationale,'')))=0
   OR r.tier_policy_version<>'DURI-1B-v1' OR NEW.assessed_tier<>d.assessed_tier OR NEW.status<>'PENDING' OR NOT EXISTS(SELECT FROM __SCHEMA__.app_user WHERE id=NEW.requested_by AND enabled AND role='ADMIN' AND farm_id IS NULL)
   THEN RAISE EXCEPTION 'Publication ineligible' USING ERRCODE='23514'; END IF;
  SELECT jsonb_agg(jsonb_build_object('chunkId',chunk_id,'position',position,'chunkTitle',title,'topic',topic,'stage',stage,'content',content,'locator',locator) ORDER BY position) INTO chunks FROM __SCHEMA__.knowledge_chunk_revision WHERE revision_id=r.id;
  m:=r.metadata;
  expected:=jsonb_build_object('sourceId',NEW.source_id,'revisionId',r.id,'revisionNumber',r.revision_number,'sourceTitle',m->'title','sourceUrl',m->'sourceUrl','year',m->'year','edition',m->'edition','assessedTier',d.assessed_tier,'tierPolicyVersion',r.tier_policy_version,'chunks',chunks);
  binding:=jsonb_build_object('sourceId',NEW.source_id,'revisionId',r.id,'revisionNumber',r.revision_number,'approvedRevisionVersion',r.version,'decisionId',d.id,'assignmentId',a.id,'reviewerUserId',d.reviewer_user_id,'contributorUserId',owner_id,'policyVersion',r.tier_policy_version,'assessedTier',d.assessed_tier,'checkedSource',d.checked_source,'checkedFaithfulness',d.checked_faithfulness,'checkedApplicability',d.checked_applicability,'conflictOfInterestDeclared',d.conflict_of_interest_declared);
  IF NEW.manifest IS DISTINCT FROM expected OR NEW.approval_binding IS DISTINCT FROM binding OR jsonb_array_length(chunks)<>NEW.chunk_count
   OR NEW.manifest_hash<>encode(sha256(convert_to(__SCHEMA__.kp_canonical(expected),'UTF8')),'hex')
   OR NEW.approval_hash<>encode(sha256(convert_to(E'DURI-PUB-APPROVAL-1\n'||__SCHEMA__.kp_canonical(binding),'UTF8')),'hex')
   OR NEW.fingerprint_hash<>encode(sha256(convert_to(E'DURI-PUB-FINGERPRINT-1\n'||__SCHEMA__.kp_canonical(NEW.fingerprint),'UTF8')),'hex') THEN RAISE EXCEPTION 'Publication binding mismatch' USING ERRCODE='23514'; END IF;
  IF NEW.fingerprint->>'distance'<>'COSINE' OR (NEW.fingerprint->>'dimension')::int NOT BETWEEN 1 AND 65536 OR NEW.fingerprint->>'projectionVersion'<>'1' OR length(coalesce(NEW.fingerprint->>'embeddingModelRevision',''))=0 OR length(coalesce(NEW.fingerprint->>'collection',''))=0 THEN RAISE EXCEPTION 'Invalid fingerprint' USING ERRCODE='23514'; END IF;
  RETURN NEW;
 END IF;
 IF TG_TABLE_NAME='knowledge_publication_job' THEN
  IF TG_OP='INSERT' THEN
   IF NEW.status<>'QUEUED' OR NEW.fence<>0 OR NEW.claim_count<>0 THEN RAISE EXCEPTION 'Invalid initial job' USING ERRCODE='23514'; END IF;
  ELSE
   IF (to_jsonb(NEW)-ARRAY['status','phase','updated_at','claim_count','next_attempt_at','error_code','fence','lease_owner','lease_until','current_run_id']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['status','phase','updated_at','claim_count','next_attempt_at','error_code','fence','lease_owner','lease_until','current_run_id']) THEN RAISE EXCEPTION 'Immutable job identity' USING ERRCODE='23514'; END IF;
   IF NEW.status<>'CANCELLED' OR OLD.status NOT IN ('QUEUED','RETRY_WAIT','WAITING_GATE','RUNNING') OR NEW.fence<>OLD.fence+1 THEN RAISE EXCEPTION 'Worker transitions not installed' USING ERRCODE='23514'; END IF;
  END IF; RETURN NEW;
 END IF;
 IF TG_TABLE_NAME='knowledge_publication_run' THEN RAISE EXCEPTION 'Worker runs not installed' USING ERRCODE='23514'; END IF;
 RAISE EXCEPTION 'Unknown publication table';
END
''')
functions['kp_coherent']=('','trigger',r'''
DECLARE s uuid; h record; publication_row record; event_count integer;
BEGIN
 IF TG_TABLE_NAME='knowledge_publication_head' THEN s:=NEW.source_id;
 ELSIF TG_TABLE_NAME IN ('knowledge_publication','knowledge_publication_event') THEN s:=NEW.source_id;
 ELSE SELECT source_id INTO s FROM __SCHEMA__.knowledge_publication WHERE id=NEW.publication_id; END IF;
 SELECT * INTO h FROM __SCHEMA__.knowledge_publication_head WHERE source_id=s;
 IF h.source_id IS NULL THEN RAISE EXCEPTION 'Missing publication head' USING ERRCODE='23514'; END IF;
 IF h.active_publication_id IS NOT NULL THEN RAISE EXCEPTION 'Activation gate not installed' USING ERRCODE='23514'; END IF;
 IF (SELECT count(*) FROM __SCHEMA__.knowledge_publication WHERE source_id=s AND status='PENDING')<>(CASE WHEN h.pending_publication_id IS NULL THEN 0 ELSE 1 END) OR
 (h.pending_publication_id IS NOT NULL AND NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication WHERE id=h.pending_publication_id AND source_id=s AND status='PENDING')) THEN RAISE EXCEPTION 'Head/publication mismatch' USING ERRCODE='23514'; END IF;
 SELECT count(*) INTO event_count FROM __SCHEMA__.knowledge_publication_event e WHERE e.source_id=s AND e.actor_kind='ADMIN';
 IF event_count<>h.version THEN RAISE EXCEPTION 'Missing receipt/version transition' USING ERRCODE='23514'; END IF;
 IF h.generation<>(SELECT count(*) FROM __SCHEMA__.knowledge_publication WHERE source_id=s) THEN RAISE EXCEPTION 'Generation mismatch' USING ERRCODE='23514'; END IF;
 FOR publication_row IN SELECT * FROM __SCHEMA__.knowledge_publication WHERE source_id=s LOOP
  IF NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_event WHERE publication_id=publication_row.id AND action='REQUESTED' AND operation='PUBLISH') THEN RAISE EXCEPTION 'Missing publish audit' USING ERRCODE='23514'; END IF;
  IF publication_row.status='PENDING' AND NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job WHERE publication_id=publication_row.id AND kind='INDEX') THEN RAISE EXCEPTION 'Missing durable index job' USING ERRCODE='23514'; END IF;
  IF publication_row.status='REVOKED' AND (NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_event WHERE publication_id=publication_row.id AND action='REVOKED' AND operation='REVOKE') OR EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job WHERE publication_id=publication_row.id AND kind='INDEX' AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE'))) THEN RAISE EXCEPTION 'Incoherent revoke' USING ERRCODE='23514'; END IF;
 END LOOP;
 IF EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job j JOIN __SCHEMA__.knowledge_publication p ON p.id=j.publication_id WHERE p.source_id=s AND j.kind='INDEX' AND j.status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE') AND p.status<>'PENDING') THEN RAISE EXCEPTION 'Ineligible live index job' USING ERRCODE='23514'; END IF;
 RETURN NULL;
END
''')
indexes=[('kp_one_pending','knowledge_publication','(source_id) WHERE status=\'PENDING\'',True),('kp_one_active','knowledge_publication','(source_id) WHERE status=\'ACTIVE\'',True),('kp_one_live_job','knowledge_publication_job',"(publication_id) WHERE status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE')",True),('kp_request_key','knowledge_publication_event','(actor_user_id,request_id) WHERE request_id IS NOT NULL',True),('kp_receipt_version','knowledge_publication_event',"(source_id,((response_snapshot#>>'{head,version}')::bigint)) WHERE actor_kind='ADMIN'",True)]
for name,table,cols in [('source','knowledge_publication','source_id,requested_at DESC,id DESC'),('status','knowledge_publication','status,requested_at DESC,id DESC'),('queue','knowledge_publication_job','status,next_attempt_at,id'),('job_history','knowledge_publication_job','publication_id,created_at DESC,id DESC'),('runs','knowledge_publication_run','job_id,started_at DESC,id DESC'),('events','knowledge_publication_event','publication_id,occurred_at DESC,id DESC'),('revision','knowledge_publication','revision_id'),('decision','knowledge_publication','decision_id'),('publisher','knowledge_publication','requested_by'),('event_actor','knowledge_publication_event','actor_user_id'),('event_source','knowledge_publication_event','source_id'),('event_job','knowledge_publication_event','job_id'),('event_run','knowledge_publication_event','run_id'),('previous_job','knowledge_publication_job','previous_job_id')]:indexes.append(('kp_'+name,table,'('+cols+')',False))

# This query has no effects and returns exact owned catalog metadata, excluding
# the verifier body (which Java/migration authenticate before invocation).
names=','.join("'"+t+"'" for t in tables)
catalog_query=f'''SELECT jsonb_build_object(
'columns',(SELECT jsonb_agg(jsonb_build_array(c.relname,a.attname,format_type(a.atttypid,a.atttypmod),a.attnotnull,pg_get_expr(d.adbin,d.adrelid)) ORDER BY c.relname,a.attnum) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_attribute a ON a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum WHERE n.nspname='__SCHEMA__' AND c.relname IN ({names})),
'constraints',(SELECT jsonb_agg(jsonb_build_array(c.relname,x.conname,pg_get_constraintdef(x.oid,false),x.convalidated) ORDER BY c.relname,x.conname) FROM pg_constraint x JOIN pg_class c ON c.oid=x.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ({names})),
'indexes',(SELECT jsonb_agg(jsonb_build_array(k.relname,pg_get_indexdef(i.indexrelid),i.indisvalid,i.indisready) ORDER BY k.relname) FROM pg_index i JOIN pg_class c ON c.oid=i.indrelid JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_class k ON k.oid=i.indexrelid WHERE n.nspname='__SCHEMA__' AND c.relname IN ({names})),
'triggers',(SELECT jsonb_agg(jsonb_build_array(c.relname,t.tgname,pg_get_triggerdef(t.oid,false),t.tgenabled) ORDER BY c.relname,t.tgname) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ({names}) AND NOT t.tgisinternal),
'functions',(SELECT jsonb_agg(jsonb_build_array(p.proname,p.prosrc,p.prosecdef,p.provolatile,p.proparallel,p.proisstrict,p.proretset,p.proleakproof,l.lanname,p.proconfig,pg_get_function_identity_arguments(p.oid),pg_get_function_result(p.oid)) ORDER BY p.proname) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kp_canonical','kp_guard','kp_coherent'))
)'''
expected_path=dest/'knowledge-publication-catalog.json'
bootstrap='--bootstrap-fixture' in sys.argv
if not expected_path.exists() and not bootstrap:raise SystemExit('Missing pinned catalog; never emit unchecked release SQL')
expected=None if bootstrap else json.loads(expected_path.read_text(encoding='utf8'))
verifier=f'''
DECLARE actual jsonb; expected jsonb:=$expected${json.dumps(expected,ensure_ascii=False)}$expected$::jsonb; owned_table record; b record; f record;
BEGIN
 IF expected IS NULL THEN RETURN 'Catalog contract unavailable'; END IF;
 {catalog_query} INTO actual;
 IF actual IS DISTINCT FROM expected THEN RETURN 'Catalog drift'; END IF;
 FOR owned_table IN SELECT c.* FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ({names}) LOOP
  IF owned_table.relkind<>'r' OR NOT owned_table.relrowsecurity OR owned_table.relforcerowsecurity OR owned_table.relowner<>(SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass) OR EXISTS(SELECT FROM pg_policy WHERE polrelid=owned_table.oid) THEN RETURN 'Owner/RLS/policy drift'; END IF;
  FOR b IN SELECT r.oid,r.rolsuper FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles browser WHERE browser.rolname IN ('anon','authenticated') AND pg_has_role(browser.oid,r.oid,'MEMBER')) LOOP
   IF b.rolsuper OR has_table_privilege(b.oid,owned_table.oid,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') OR has_any_column_privilege(b.oid,owned_table.oid,'SELECT,INSERT,UPDATE,REFERENCES') OR (current_setting('server_version_num')::int>=170000 AND has_table_privilege(b.oid,owned_table.oid,'MAINTAIN')) THEN RETURN 'Browser/parent privilege'; END IF;
  END LOOP;
  IF EXISTS(SELECT FROM aclexplode(coalesce(owned_table.relacl,acldefault('r',owned_table.relowner))) WHERE grantee=0) OR EXISTS(SELECT FROM pg_attribute attr CROSS JOIN LATERAL aclexplode(attr.attacl) acl WHERE attr.attrelid=owned_table.oid AND acl.grantee=0) THEN RETURN 'PUBLIC table/column privilege'; END IF;
 END LOOP;
 FOR f IN SELECT p.* FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kp_canonical','kp_guard','kp_coherent','kp_schema_problem') LOOP
  IF f.proowner<>(SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass) OR EXISTS(SELECT FROM aclexplode(coalesce(f.proacl,acldefault('f',f.proowner))) WHERE grantee=0) THEN RETURN 'Function owner/PUBLIC privilege'; END IF;
  FOR b IN SELECT r.oid FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles browser WHERE browser.rolname IN ('anon','authenticated') AND pg_has_role(browser.oid,r.oid,'MEMBER')) LOOP
   IF has_function_privilege(b.oid,f.oid,'EXECUTE') THEN RETURN 'Browser/parent function privilege'; END IF;
  END LOOP;
 END LOOP;
 RETURN NULL;
END
'''
authenticate=f"""SELECT count(*)=1 AND bool_and(md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=md5(replace($trusted_body${verifier}$trusted_body$,chr(13)||chr(10),chr(10))) AND NOT p.prosecdef AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u' AND p.prokind='f' AND p.pronargs=0 AND p.prorettype='text'::regtype AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.proconfig=ARRAY['search_path=pg_catalog']::text[] AND p.proowner=current_user::regrole) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname='kp_schema_problem'"""
prerequisites=''
for filename,marker,name,args in [('knowledge-phase1b1.sql','catalog_body','kg_schema_problem',1),('knowledge-gov002.sql','kg2_body','kg2_schema_problem',0)]:
    source=(dest/filename).read_text(encoding='utf8').replace('\r\n','\n')
    body=re.search(re.escape('$'+marker+'$')+'(.*?)'+re.escape('$'+marker+'$'),source,re.S).group(1)
    prerequisites+=f"""SELECT count(*)=1 AND bool_and(md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=md5(replace($prerequisite_body${body}$prerequisite_body$,chr(13)||chr(10),chr(10))) AND NOT p.prosecdef AND p.prokind='f' AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u' AND p.pronargs={args} AND p.prorettype='text'::regtype AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.proconfig=ARRAY['search_path=pg_catalog']::text[] AND p.proowner=current_user::regrole) INTO trusted FROM pg_proc p JOIN pg_namespace ns ON ns.oid=p.pronamespace WHERE ns.nspname='__SCHEMA__' AND p.proname='{name}';
IF NOT coalesce(trusted,false) THEN RAISE EXCEPTION 'Untrusted governance prerequisite'; END IF;
"""
sql=f'''-- RAG-PUB-001A explicit expansion only. Replace validated __SCHEMA__, never execute at app startup.
-- Package A deliberately denies worker runs/activation. Future worker requires separate reviewed guard expansion.
BEGIN;
SET LOCAL lock_timeout='5s'; SET LOCAL statement_timeout='60s';
DO $preflight$
DECLARE n integer; trusted boolean;
BEGIN
 IF '__SCHEMA__' !~ '^[a-z_][a-z0-9_]{{0,62}}$' THEN RAISE EXCEPTION 'Invalid schema'; END IF;
 IF current_user::regrole<>(SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass) THEN RAISE EXCEPTION 'Expected governance owner'; END IF;
 {prerequisites}
 IF __SCHEMA__.kg_schema_problem('ready') IS NOT NULL OR __SCHEMA__.kg2_schema_problem() IS NOT NULL THEN RAISE EXCEPTION 'Governance prerequisites not ready'; END IF;
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace ns ON ns.oid=c.relnamespace WHERE ns.nspname='__SCHEMA__' AND c.relname IN ({names});
 IF n<>0 THEN
  IF n<>5 THEN RAISE EXCEPTION 'Partial publication schema'; END IF;
  {authenticate} INTO trusted;
  IF NOT coalesce(trusted,false) THEN RAISE EXCEPTION 'Untrusted publication verifier'; END IF;
  IF __SCHEMA__.kp_schema_problem() IS NOT NULL THEN RAISE EXCEPTION 'Publication catalog drift'; END IF;
 END IF;
END $preflight$;
'''
for name,definition in tables.items():sql+=f'CREATE TABLE IF NOT EXISTS __SCHEMA__.{name} (\n{definition}\n);\n'
# Head and accepted-run identity FKs are deferred to allow insert order.
sql+='''DO $fks$ BEGIN
IF NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid='__SCHEMA__.knowledge_publication_head'::regclass AND conname='kp_head_active') THEN
ALTER TABLE __SCHEMA__.knowledge_publication_head ADD CONSTRAINT kp_head_active FOREIGN KEY(active_publication_id,source_id) REFERENCES __SCHEMA__.knowledge_publication(id,source_id) DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE __SCHEMA__.knowledge_publication_head ADD CONSTRAINT kp_head_pending FOREIGN KEY(pending_publication_id,source_id) REFERENCES __SCHEMA__.knowledge_publication(id,source_id) DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE __SCHEMA__.knowledge_publication ADD CONSTRAINT kp_accepted_run FOREIGN KEY(accepted_run_id,id) REFERENCES __SCHEMA__.knowledge_publication_run(id,publication_id) DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE __SCHEMA__.knowledge_publication_job ADD CONSTRAINT kp_current_run FOREIGN KEY(current_run_id,publication_id) REFERENCES __SCHEMA__.knowledge_publication_run(id,publication_id) DEFERRABLE INITIALLY DEFERRED;
END IF; END $fks$;
'''
for name,table,cols,unique in indexes:sql+=f'CREATE {"UNIQUE " if unique else ""}INDEX IF NOT EXISTS {name} ON __SCHEMA__.{table}{cols};\n'
for name,(args,returns,body) in functions.items():sql+=f'CREATE OR REPLACE FUNCTION __SCHEMA__.{name}({args}) RETURNS {returns} LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $kp_body${body}$kp_body$;\n'
for table in tables:
    sql+=f'''DROP TRIGGER IF EXISTS kp_guard ON __SCHEMA__.{table};
CREATE TRIGGER kp_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.{table} FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_no_truncate ON __SCHEMA__.{table};
CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.{table} FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_coherent ON __SCHEMA__.{table};
CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.{table} DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent();
ALTER TABLE __SCHEMA__.{table} ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __SCHEMA__.{table} FROM PUBLIC;
DO $privacy$ DECLARE b record; BEGIN FOR b IN SELECT rolname FROM pg_roles WHERE rolname IN ('anon','authenticated') LOOP EXECUTE format('REVOKE ALL ON __SCHEMA__.{table} FROM %I',b.rolname); END LOOP; END $privacy$;
'''
sql+=f'CREATE OR REPLACE FUNCTION __SCHEMA__.kp_schema_problem() RETURNS text LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $publication_catalog${verifier}$publication_catalog$;\n'
for name,(args,_,_) in functions.items():
    signature='jsonb' if args else ''
    sql+=f'REVOKE ALL ON FUNCTION __SCHEMA__.{name}({signature}) FROM PUBLIC;\n'
sql+='''REVOKE ALL ON FUNCTION __SCHEMA__.kp_schema_problem() FROM PUBLIC;
DO $function_privacy$ DECLARE f record; b record; BEGIN
FOR f IN SELECT p.oid::regprocedure AS identity FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kp_canonical','kp_guard','kp_coherent','kp_schema_problem') LOOP
FOR b IN SELECT rolname FROM pg_roles WHERE rolname IN ('anon','authenticated') LOOP EXECUTE format('REVOKE ALL ON FUNCTION %s FROM %I',f.identity,b.rolname); END LOOP; END LOOP; END $function_privacy$;
'''
sql+=('DO $verify$ BEGIN IF __SCHEMA__.kp_schema_problem() IS NOT NULL THEN RAISE EXCEPTION \'Publication schema verification failed: %\',__SCHEMA__.kp_schema_problem(); END IF; END $verify$;\n' if expected is not None else '-- BOOTSTRAP FIXTURE ONLY: no pinned catalog; release gate not ready.\n')
sql+='COMMIT;\n'
output=root/'target/publication/bootstrap-foundation.sql' if bootstrap else dest/'knowledge-publication-foundation.sql'
output.parent.mkdir(parents=True,exist_ok=True);output.write_bytes(sql.encode())
(root/'docs/knowledge-publication/catalog-query.sql.txt').write_bytes(catalog_query.encode())
print('Generated foundation SQL; pinned catalog:',expected is not None)
