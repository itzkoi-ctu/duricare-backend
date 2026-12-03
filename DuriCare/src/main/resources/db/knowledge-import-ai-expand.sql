-- KNOWLEDGE-IMPORT-AI-001 C0-v3 explicit expansion. NEVER auto-run at startup.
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
CREATE SCHEMA __AI_SCHEMA__;
REVOKE ALL ON SCHEMA __AI_SCHEMA__ FROM PUBLIC;
CREATE TABLE __AI_SCHEMA__.operation_key (
  actor_id bigint NOT NULL, operation_id uuid NOT NULL,
  kind text NOT NULL CHECK(kind IN ('CREATE','CANCEL')),
  import_id uuid NOT NULL, target_operation_id uuid,
  request_sha256 bytea NOT NULL CHECK(octet_length(request_sha256)=32),
  minimal_receipt jsonb NOT NULL CHECK(jsonb_typeof(minimal_receipt)='object'
    AND octet_length(minimal_receipt::text)<=2048),
  created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  PRIMARY KEY(actor_id,operation_id),
  CHECK(substring(operation_id::text,15,1)='4'
    AND substring(operation_id::text,20,1) IN ('8','9','a','b'))
);
-- Immutable operation identity/no expiry or reuse; summary separate from content.
CREATE TABLE __AI_SCHEMA__.job (
  actor_id bigint NOT NULL, operation_id uuid NOT NULL, import_id uuid NOT NULL,
  state text NOT NULL CHECK(state IN ('QUEUED','RUNNING','RETRY_WAIT','SUCCEEDED',
    'NO_SUGGESTIONS','FAILED','CANCEL_REQUESTED','CANCELLED_BEFORE_DISPATCH',
    'CANCELLED_AFTER_DISPATCH','OUTCOME_UNKNOWN','EXPIRED','STALE')),
  version bigint NOT NULL DEFAULT 0 CHECK(version>=0),
  extraction_hash bytea NOT NULL CHECK(octet_length(extraction_hash)=32),
  block_map_hash bytea NOT NULL CHECK(octet_length(block_map_hash)=32),
  selection_hash bytea NOT NULL CHECK(octet_length(selection_hash)=32),
  binding jsonb NOT NULL CHECK(octet_length(binding::text)<=8192),
  -- binding holds actor/creating-role, consent/model/prompt/schema/budget pins.
  -- jti SHA/exp, if captured, are separate audit-only fields below, NOT eligibility.
  -- No bearer token or original document.
  creating_jti_sha256 bytea CHECK(creating_jti_sha256 IS NULL OR octet_length(creating_jti_sha256)=32),
  creating_access_expires_at timestamptz,
  accepted_at timestamptz NOT NULL, deadline_at timestamptz NOT NULL,
  content_expires_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
  attempts integer NOT NULL DEFAULT 0 CHECK(attempts BETWEEN 0 AND 3),
  reserved_usd numeric(9,6) NOT NULL CHECK(reserved_usd BETWEEN 0 AND 0.075),
  result_hash bytea CHECK(result_hash IS NULL OR octet_length(result_hash)=32),
  safe_reason varchar(80), summary jsonb CHECK(octet_length(summary::text)<=8192),
  PRIMARY KEY(actor_id,operation_id),
  FOREIGN KEY(actor_id,operation_id) REFERENCES __AI_SCHEMA__.operation_key
    (actor_id,operation_id) ON DELETE RESTRICT,
  CHECK(deadline_at>accepted_at AND deadline_at<=accepted_at+interval '300 seconds'
    AND deadline_at<=content_expires_at)
);
CREATE UNIQUE INDEX kia_actor_active ON __AI_SCHEMA__.job(actor_id)
  WHERE state IN ('QUEUED','RUNNING','RETRY_WAIT','CANCEL_REQUESTED','OUTCOME_UNKNOWN');
CREATE TABLE __AI_SCHEMA__.content (
  actor_id bigint NOT NULL, operation_id uuid NOT NULL,
  selected_input jsonb CHECK(octet_length(selected_input::text)<=65536),
  validated_result jsonb CHECK(octet_length(validated_result::text)<=262144),
  expires_at timestamptz NOT NULL, scrubbed_at timestamptz,
  PRIMARY KEY(actor_id,operation_id),
  FOREIGN KEY(actor_id,operation_id) REFERENCES __AI_SCHEMA__.job
    (actor_id,operation_id) ON DELETE RESTRICT
);
CREATE TABLE __AI_SCHEMA__.attempt (
  actor_id bigint NOT NULL, operation_id uuid NOT NULL,
  ordinal integer NOT NULL CHECK(ordinal BETWEEN 1 AND 3), epoch bigint NOT NULL CHECK(epoch>0),
  state text NOT NULL CHECK(state IN ('RESERVED','DISPATCHED','COMPLETED','REJECTED','UNKNOWN')),
  reserved_at timestamptz NOT NULL, completed_at timestamptz,
  usage jsonb CHECK(octet_length(usage::text)<=2048),
  PRIMARY KEY(actor_id,operation_id,ordinal),
  FOREIGN KEY(actor_id,operation_id) REFERENCES __AI_SCHEMA__.job
    (actor_id,operation_id) ON DELETE RESTRICT
);
CREATE TABLE __AI_SCHEMA__.actor_gate (
  actor_id bigint PRIMARY KEY, active_operation uuid
);
CREATE TABLE __AI_SCHEMA__.provider_slot (
  id integer PRIMARY KEY CHECK(id=1), actor_id bigint, operation_id uuid,
  epoch bigint NOT NULL DEFAULT 0 CHECK(epoch>=0),
  quarantined boolean NOT NULL DEFAULT false,
  CHECK((actor_id IS NULL)=(operation_id IS NULL))
);
INSERT INTO __AI_SCHEMA__.provider_slot(id) VALUES(1);
CREATE TABLE __AI_SCHEMA__.budget (
  scope text NOT NULL CHECK(scope IN ('FEATURE_DAY','ACTOR_DAY','PREVIEW')),
  scope_key varchar(150) NOT NULL, jobs integer NOT NULL CHECK(jobs>=0),
  reserved_usd numeric(12,6) NOT NULL CHECK(reserved_usd>=0),
  PRIMARY KEY(scope,scope_key)
);
CREATE INDEX kia_due_job ON __AI_SCHEMA__.job(state,accepted_at,actor_id,operation_id);
CREATE INDEX kia_content_expiry ON __AI_SCHEMA__.content(expires_at);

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
ALTER TABLE __AI_SCHEMA__.operation_key ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __AI_SCHEMA__.operation_key FROM PUBLIC;
ALTER TABLE __AI_SCHEMA__.job ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __AI_SCHEMA__.job FROM PUBLIC;
ALTER TABLE __AI_SCHEMA__.content ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __AI_SCHEMA__.content FROM PUBLIC;
ALTER TABLE __AI_SCHEMA__.attempt ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __AI_SCHEMA__.attempt FROM PUBLIC;
ALTER TABLE __AI_SCHEMA__.actor_gate ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __AI_SCHEMA__.actor_gate FROM PUBLIC;
ALTER TABLE __AI_SCHEMA__.provider_slot ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __AI_SCHEMA__.provider_slot FROM PUBLIC;
ALTER TABLE __AI_SCHEMA__.budget ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __AI_SCHEMA__.budget FROM PUBLIC;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA __AI_SCHEMA__ FROM PUBLIC;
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
