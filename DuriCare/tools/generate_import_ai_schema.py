from pathlib import Path
import re,sys,hashlib
W=Path(__file__).resolve().parents[1]
source=(W/'docs/knowledge-import-ai-001/c0-v3/SCHEMA-PROPOSAL.sql').read_text(encoding='utf-8')
assert hashlib.sha256((W/'docs/knowledge-import-ai-001/c0-v3/SCHEMA-PROPOSAL.sql').read_bytes()).hexdigest()=='6a74192a406aa14b4c51258c6d2eb914992f3b50195cbddfae48f7161afc97ac','Approved C0 schema source drift'
tables=source[source.index('CREATE SCHEMA duricare_import_ai;'):source.index('-- IMPLEMENTATION SUCCESSOR REQUIREMENTS')].replace('duricare_import_ai','__AI_SCHEMA__')
header="""-- KNOWLEDGE-IMPORT-AI-001 C0-v3 explicit expansion. NEVER auto-run at startup.
-- Render inventoried __AI_SCHEMA__, __APP_SCHEMA__, __OWNER__ identifiers for review.
BEGIN;
SET LOCAL lock_timeout='1s';
SET LOCAL statement_timeout='10s';
DO $precheck$ BEGIN
 IF current_user<>'__OWNER__' OR session_user<>current_user
 OR to_regnamespace('__AI_SCHEMA__') IS NOT NULL
 OR to_regclass('__APP_SCHEMA__.knowledge_import_session') IS NULL
 OR NOT EXISTS(SELECT FROM pg_roles WHERE rolname=current_user AND NOT rolsuper AND rolbypassrls)
 THEN RAISE EXCEPTION 'KIA_PRECHECK_IDENTITY_OR_BASELINE_NOT_VERIFIED'; END IF;
END $precheck$;
"""
guards="""
ALTER TABLE __AI_SCHEMA__.job ADD CONSTRAINT kia_job_binding_shape CHECK(jsonb_typeof(binding)='object' AND (summary IS NULL OR jsonb_typeof(summary)='object'));
ALTER TABLE __AI_SCHEMA__.content ADD CONSTRAINT kia_content_scrub_shape CHECK(scrubbed_at IS NULL OR (selected_input IS NULL AND validated_result IS NULL));
ALTER TABLE __AI_SCHEMA__.actor_gate ADD CONSTRAINT kia_gate_uuid CHECK(active_operation IS NULL OR substring(active_operation::text,15,1)='4');
ALTER TABLE __AI_SCHEMA__.provider_slot ADD CONSTRAINT kia_slot_shape CHECK((actor_id IS NOT NULL OR NOT quarantined) AND (actor_id IS NULL OR epoch>0));
ALTER TABLE __AI_SCHEMA__.budget ADD CONSTRAINT kia_budget_caps CHECK(
 (scope='FEATURE_DAY' AND jobs<=20 AND reserved_usd<=1.500000) OR
 (scope='ACTOR_DAY' AND jobs<=6 AND reserved_usd<=0.450000) OR
 (scope='PREVIEW' AND jobs<=3 AND reserved_usd<=0.225000));
CREATE FUNCTION __AI_SCHEMA__.kia_key_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $fn$
BEGIN
 IF TG_OP='DELETE' OR (to_jsonb(OLD)-'minimal_receipt') IS DISTINCT FROM (to_jsonb(NEW)-'minimal_receipt')
 OR OLD.minimal_receipt ? 'compacted' OR NEW.minimal_receipt->>'compacted' IS DISTINCT FROM 'true'
 OR NEW.minimal_receipt - ARRAY['compacted','state','version','acceptedAt','updatedAt','attemptsUsed','resultHash','policyHash'] <> '{}'::jsonb
 THEN RAISE EXCEPTION 'KIA_IMMUTABLE_OPERATION'; END IF;
 RETURN NEW;
END $fn$;
CREATE TRIGGER kia_key_immutable BEFORE UPDATE OR DELETE ON __AI_SCHEMA__.operation_key FOR EACH ROW EXECUTE FUNCTION __AI_SCHEMA__.kia_key_guard();
CREATE FUNCTION __AI_SCHEMA__.kia_job_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $fn$
BEGIN
 IF TG_OP='DELETE' THEN
  IF OLD.state IN ('QUEUED','RUNNING','RETRY_WAIT','CANCEL_REQUESTED','OUTCOME_UNKNOWN') OR OLD.updated_at>clock_timestamp()-interval '30 days' THEN RAISE EXCEPTION 'KIA_RETENTION_GUARD'; END IF;
  RETURN OLD;
 END IF;
 IF (to_jsonb(OLD)-ARRAY['state','version','updated_at','attempts','result_hash','safe_reason','summary']) IS DISTINCT FROM
    (to_jsonb(NEW)-ARRAY['state','version','updated_at','attempts','result_hash','safe_reason','summary'])
 OR NEW.version<>OLD.version+1 OR NEW.attempts<OLD.attempts OR NEW.attempts>OLD.attempts+1
 OR (OLD.state IN ('SUCCEEDED','NO_SUGGESTIONS','FAILED','CANCELLED_BEFORE_DISPATCH','CANCELLED_AFTER_DISPATCH','EXPIRED','STALE') AND NEW.state<>OLD.state)
 OR (OLD.state='OUTCOME_UNKNOWN' AND NEW.state NOT IN('OUTCOME_UNKNOWN','CANCEL_REQUESTED','SUCCEEDED','NO_SUGGESTIONS','FAILED','CANCELLED_AFTER_DISPATCH','STALE'))
 OR (OLD.result_hash IS NOT NULL AND NEW.result_hash IS DISTINCT FROM OLD.result_hash)
 THEN RAISE EXCEPTION 'KIA_JOB_GUARD'; END IF;
 RETURN NEW;
END $fn$;
CREATE TRIGGER kia_job_guard BEFORE UPDATE OR DELETE ON __AI_SCHEMA__.job FOR EACH ROW EXECUTE FUNCTION __AI_SCHEMA__.kia_job_guard();
CREATE FUNCTION __AI_SCHEMA__.kia_attempt_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $fn$
BEGIN
 IF NEW.actor_id<>OLD.actor_id OR NEW.operation_id<>OLD.operation_id OR NEW.ordinal<>OLD.ordinal OR NEW.epoch<>OLD.epoch OR NEW.reserved_at<>OLD.reserved_at
 OR (OLD.state IN('COMPLETED','REJECTED') AND NEW IS DISTINCT FROM OLD)
 THEN RAISE EXCEPTION 'KIA_ATTEMPT_GUARD'; END IF;
 RETURN NEW;
END $fn$;
CREATE TRIGGER kia_attempt_guard BEFORE UPDATE ON __AI_SCHEMA__.attempt FOR EACH ROW EXECUTE FUNCTION __AI_SCHEMA__.kia_attempt_guard();
CREATE FUNCTION __AI_SCHEMA__.kia_slot_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $fn$
BEGIN
 IF OLD.actor_id IS NULL AND NEW.actor_id IS NOT NULL THEN
  IF NEW.epoch<>OLD.epoch+1 THEN RAISE EXCEPTION 'KIA_SLOT_EPOCH'; END IF;
 ELSIF NEW.epoch<>OLD.epoch THEN RAISE EXCEPTION 'KIA_SLOT_EPOCH'; END IF;
 IF OLD.actor_id IS NOT NULL AND NEW.actor_id IS NOT NULL AND (OLD.actor_id<>NEW.actor_id OR OLD.operation_id<>NEW.operation_id) THEN RAISE EXCEPTION 'KIA_SLOT_OCCUPIED'; END IF;
 RETURN NEW;
END $fn$;
CREATE TRIGGER kia_slot_guard BEFORE UPDATE ON __AI_SCHEMA__.provider_slot FOR EACH ROW EXECUTE FUNCTION __AI_SCHEMA__.kia_slot_guard();
"""
tail=''
for t in ('operation_key','job','content','attempt','actor_gate','provider_slot','budget'):
 tail+=f'ALTER TABLE __AI_SCHEMA__.{t} ENABLE ROW LEVEL SECURITY;\nREVOKE ALL ON __AI_SCHEMA__.{t} FROM PUBLIC;\n'
tail+="""REVOKE ALL ON ALL FUNCTIONS IN SCHEMA __AI_SCHEMA__ FROM PUBLIC;
-- No role creation, membership grants or changes to existing schema privileges.
-- Remove any inherited/default browser grants on these NEW objects only.
DO $browser$ DECLARE r text; BEGIN
 FOREACH r IN ARRAY ARRAY['anon','authenticated'] LOOP
  IF EXISTS(SELECT FROM pg_roles WHERE rolname=r) THEN
   EXECUTE format('REVOKE ALL ON SCHEMA __AI_SCHEMA__ FROM %I',r);
   EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA __AI_SCHEMA__ FROM %I',r);
   EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA __AI_SCHEMA__ FROM %I',r);
  END IF;
 END LOOP;
END $browser$;
COMMIT;
"""
target=W/'src/main/resources/db/knowledge-import-ai-expand.sql';generated=(header+tables+guards+tail).encode('utf-8')
if '--check' in sys.argv:assert target.read_bytes()==generated,'Generated SQL drift'
else:target.write_bytes(generated)
print('Generated explicit seven-table expansion from approved C0-v3; not executed')
