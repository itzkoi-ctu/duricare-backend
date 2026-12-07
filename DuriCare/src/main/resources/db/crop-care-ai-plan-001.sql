-- CROP-CARE-AI-PLAN-001 explicit additive expansion. Never a startup/init script.
BEGIN;
SET LOCAL lock_timeout='5s';
DO $gate$
BEGIN
 IF current_setting('duricare.care_ai_migration',true) IS DISTINCT FROM 'CCPA-EXPAND-1'
 OR current_setting('duricare.care_ai_runtime_role',true) IS NULL
 OR to_regclass('ccp_cycle') IS NULL OR to_regclass('ccp_ai_job') IS NOT NULL THEN
  RAISE EXCEPTION 'CCPA_EXPLICIT_EXPANSION_REQUIRED';
 END IF;
 IF current_schema() IS NULL OR current_schema() IN('pg_catalog','information_schema') THEN
  RAISE EXCEPTION 'CCPA_INVALID_SCHEMA';
 END IF;
END $gate$;
CREATE TABLE ccp_ai_job (
 actor_id bigint NOT NULL REFERENCES app_user(id), actor_auth_version bigint NOT NULL CHECK(actor_auth_version>=0), proposal_id uuid NOT NULL,
 farm_id bigint NOT NULL REFERENCES farm(id), zone_id bigint NOT NULL REFERENCES zone(id),
 request_hash varchar(64) NOT NULL CHECK(request_hash ~ '^[0-9a-f]{64}$'),
 canonical_request bytea CHECK(octet_length(canonical_request)<=262144),
 request_document jsonb CHECK(octet_length(request_document::text)<=262144),
 admitted_day date NOT NULL, state varchar(32) NOT NULL,
 version bigint NOT NULL CHECK(version>0), fence_epoch bigint NOT NULL CHECK(fence_epoch>0),
 captured_at timestamptz, expires_at timestamptz, lease_until timestamptz,
 context_document jsonb, context_hash varchar(64), result_document jsonb, result_hash varchar(64),
 safe_error varchar(64), created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
 payload_redacted_at timestamptz,
 PRIMARY KEY(actor_id,proposal_id),
 CHECK(state IN('ACCEPTED','CAPTURING','GENERATING','VALIDATING','VALIDATED_DRAFT','ADOPTED',
 'NEEDS_INPUT','BLOCKED_RULE','BLOCKED_EVIDENCE','INVALID_OUTPUT','PROVIDER_FAILED',
 'VALIDATION_FAILED','UNKNOWN','CANCELLED','EXPIRED')),
 CHECK(context_document IS NULL OR octet_length(context_document::text)<=262144),
 CHECK(result_document IS NULL OR octet_length(result_document::text)<=262144),
 CHECK((context_hash IS NULL OR context_hash ~ '^[0-9a-f]{64}$')
 AND(result_hash IS NULL OR result_hash ~ '^[0-9a-f]{64}$'))
);
CREATE INDEX cpa_job_due ON ccp_ai_job(state,created_at,actor_id,proposal_id);
CREATE INDEX cpa_job_budget ON ccp_ai_job(admitted_day,actor_id);
CREATE TABLE ccp_ai_attempt (
 actor_id bigint NOT NULL, proposal_id uuid NOT NULL, kind varchar(16) NOT NULL,
 ordinal integer NOT NULL DEFAULT 1 CHECK(ordinal=1), fence_epoch bigint NOT NULL,
 status varchar(16) NOT NULL CHECK(status IN('RESERVED','RETURNED','FAILED','UNKNOWN')),
 reserved_at timestamptz NOT NULL, settled_at timestamptz,
 returned_model varchar(160), input_tokens bigint CHECK(input_tokens>=0), output_tokens bigint CHECK(output_tokens>=0),
 safe_error varchar(64), PRIMARY KEY(actor_id,proposal_id,kind,ordinal),
 FOREIGN KEY(actor_id,proposal_id) REFERENCES ccp_ai_job(actor_id,proposal_id),
 CHECK(kind IN('EMBEDDING','COMPLETION'))
);
CREATE TABLE ccp_ai_adoption (
 actor_id bigint NOT NULL, proposal_id uuid NOT NULL, farm_id bigint NOT NULL,
 zone_id bigint NOT NULL, result_hash varchar(64) NOT NULL, context_hash varchar(64) NOT NULL,
 draft_plan_id uuid NOT NULL UNIQUE REFERENCES ccp_plan(id) DEFERRABLE INITIALLY DEFERRED,
 operation_id uuid NOT NULL, request_hash varchar(64) NOT NULL,
 command_txid xid8 NOT NULL DEFAULT pg_current_xact_id(), adopted_at timestamptz NOT NULL,
 PRIMARY KEY(actor_id,proposal_id), FOREIGN KEY(actor_id,proposal_id) REFERENCES ccp_ai_job(actor_id,proposal_id),
 FOREIGN KEY(actor_id,operation_id) REFERENCES ccp_operation(actor_id,operation_id) DEFERRABLE INITIALLY DEFERRED
);
CREATE FUNCTION cpa_job_guard() RETURNS trigger LANGUAGE plpgsql AS $body$
BEGIN
 IF TG_OP='DELETE' THEN RAISE EXCEPTION 'CCPA_TOMBSTONE_IMMUTABLE';END IF;
 IF TG_OP='INSERT' THEN
  IF NEW.state<>'ACCEPTED' OR NEW.version<>1 OR NEW.fence_epoch<>1 THEN RAISE EXCEPTION 'CCPA_INITIAL_STATE';END IF;
 ELSE
  IF ROW(NEW.actor_id,NEW.proposal_id,NEW.farm_id,NEW.zone_id,NEW.request_hash,NEW.actor_auth_version,NEW.admitted_day,NEW.created_at)
   IS DISTINCT FROM ROW(OLD.actor_id,OLD.proposal_id,OLD.farm_id,OLD.zone_id,OLD.request_hash,OLD.actor_auth_version,OLD.admitted_day,OLD.created_at)
   OR OLD.version=9223372036854775807 OR NEW.version<>OLD.version+1
   OR NEW.fence_epoch<OLD.fence_epoch OR NEW.fence_epoch>OLD.fence_epoch+1 THEN
    RAISE EXCEPTION 'CCPA_JOB_IMMUTABLE';
  END IF;
  IF ROW(NEW.canonical_request,NEW.request_document) IS DISTINCT FROM ROW(OLD.canonical_request,OLD.request_document)
   AND NOT(NEW.canonical_request IS NULL AND NEW.request_document IS NULL AND NEW.payload_redacted_at IS NOT NULL
    AND OLD.created_at<NEW.updated_at-interval '24 hours') THEN RAISE EXCEPTION 'CCPA_REQUEST_IMMUTABLE';END IF;
  IF OLD.context_hash IS NOT NULL AND ROW(NEW.context_hash,NEW.captured_at,NEW.expires_at)
      IS DISTINCT FROM ROW(OLD.context_hash,OLD.captured_at,OLD.expires_at) THEN RAISE EXCEPTION 'CCPA_CAPTURE_IMMUTABLE';END IF;
  IF OLD.result_hash IS NOT NULL AND NEW.result_hash IS DISTINCT FROM OLD.result_hash THEN
      RAISE EXCEPTION 'CCPA_RESULT_IMMUTABLE';END IF;
  IF OLD.context_document IS NOT NULL AND NEW.context_document IS DISTINCT FROM OLD.context_document
      AND NOT(NEW.context_document IS NULL AND NEW.payload_redacted_at IS NOT NULL) THEN
      RAISE EXCEPTION 'CCPA_CAPTURE_IMMUTABLE';END IF;
  IF OLD.result_document IS NOT NULL AND NEW.result_document IS DISTINCT FROM OLD.result_document
      AND NOT(NEW.result_document IS NULL AND NEW.payload_redacted_at IS NOT NULL) THEN
      RAISE EXCEPTION 'CCPA_RESULT_IMMUTABLE';END IF;
  IF NEW.state<>OLD.state AND NOT(
    (OLD.state='ACCEPTED' AND NEW.state='CAPTURING') OR
    (OLD.state='CAPTURING' AND NEW.state IN('GENERATING','NEEDS_INPUT','BLOCKED_RULE','BLOCKED_EVIDENCE','VALIDATION_FAILED')) OR
    (OLD.state='GENERATING' AND NEW.state IN('VALIDATING','INVALID_OUTPUT','PROVIDER_FAILED','BLOCKED_EVIDENCE','VALIDATION_FAILED')) OR
    (OLD.state='VALIDATING' AND NEW.state IN('VALIDATED_DRAFT','NEEDS_INPUT','INVALID_OUTPUT','VALIDATION_FAILED','BLOCKED_EVIDENCE')) OR
    (OLD.state='VALIDATED_DRAFT' AND NEW.state='ADOPTED') OR
    (OLD.state IN('ACCEPTED','CAPTURING','GENERATING','VALIDATING') AND NEW.state='UNKNOWN') OR
    (OLD.state<>'ADOPTED' AND NEW.state IN('CANCELLED','EXPIRED'))
   ) THEN RAISE EXCEPTION 'CCPA_STATE_TRANSITION';END IF;
 END IF;
 IF TG_OP='INSERT' AND(NEW.canonical_request IS NULL OR NEW.request_document IS NULL) THEN
  RAISE EXCEPTION 'CCPA_REQUEST_REQUIRED';END IF;
 IF (TG_OP='INSERT' OR (NEW.state IS DISTINCT FROM OLD.state AND NEW.state IN('GENERATING','VALIDATING','VALIDATED_DRAFT','ADOPTED')))
 AND NOT EXISTS(SELECT 1 FROM zone z WHERE z.id=NEW.zone_id AND z.farm_id=NEW.farm_id) THEN
   RAISE EXCEPTION 'CCPA_ZONE_SCOPE';END IF;
 RETURN NEW;
END $body$;
CREATE TRIGGER cpa_job_guard BEFORE INSERT OR UPDATE OR DELETE ON ccp_ai_job
 FOR EACH ROW EXECUTE FUNCTION cpa_job_guard();
CREATE FUNCTION cpa_attempt_guard() RETURNS trigger LANGUAGE plpgsql AS $body$
BEGIN
 IF TG_OP='DELETE' THEN RAISE EXCEPTION 'CCPA_ATTEMPT_IMMUTABLE';END IF;
 IF TG_OP='UPDATE' AND(OLD.status<>'RESERVED' OR NEW.status='RESERVED'
 OR ROW(NEW.actor_id,NEW.proposal_id,NEW.kind,NEW.ordinal,NEW.fence_epoch,NEW.reserved_at)
 IS DISTINCT FROM ROW(OLD.actor_id,OLD.proposal_id,OLD.kind,OLD.ordinal,OLD.fence_epoch,OLD.reserved_at)) THEN
 RAISE EXCEPTION 'CCPA_ATTEMPT_IMMUTABLE';END IF;
 RETURN NEW;
END $body$;
CREATE TRIGGER cpa_attempt_guard BEFORE UPDATE OR DELETE ON ccp_ai_attempt
 FOR EACH ROW EXECUTE FUNCTION cpa_attempt_guard();
CREATE FUNCTION cpa_adoption_guard() RETURNS trigger LANGUAGE plpgsql AS $body$
DECLARE j ccp_ai_job; p ccp_plan; r ccp_operation;
BEGIN
 IF TG_OP<>'INSERT' THEN RAISE EXCEPTION 'CCPA_ADOPTION_IMMUTABLE';END IF;
 SELECT * INTO j FROM ccp_ai_job WHERE actor_id=NEW.actor_id AND proposal_id=NEW.proposal_id;
 SELECT * INTO p FROM ccp_plan WHERE id=NEW.draft_plan_id;
 SELECT * INTO r FROM ccp_operation WHERE actor_id=NEW.actor_id AND operation_id=NEW.operation_id;
 IF j.actor_id IS NULL OR j.state IS DISTINCT FROM 'ADOPTED'
 OR j.result_hash IS DISTINCT FROM NEW.result_hash OR j.context_hash IS DISTINCT FROM NEW.context_hash
 OR j.farm_id IS DISTINCT FROM NEW.farm_id OR j.zone_id IS DISTINCT FROM NEW.zone_id
 OR p.farm_id<>NEW.farm_id OR p.zone_id<>NEW.zone_id OR p.id IS NULL OR r.operation_id IS NULL
 OR r.kind<>'ADOPT_AI_PROPOSAL' OR r.farm_id<>NEW.farm_id OR r.zone_id<>NEW.zone_id
 OR r.request_hash<>NEW.request_hash OR r.command_txid<>NEW.command_txid
 OR NEW.command_txid<>pg_current_xact_id() THEN RAISE EXCEPTION 'CCPA_ADOPTION_RECEIPT_MISMATCH';END IF;
 RETURN NEW;
END $body$;
CREATE CONSTRAINT TRIGGER cpa_adoption_receipt AFTER INSERT ON ccp_ai_adoption
 DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION cpa_adoption_guard();
CREATE FUNCTION cpa_immutable_guard() RETURNS trigger LANGUAGE plpgsql AS $body$
BEGIN RAISE EXCEPTION 'CCPA_ADOPTION_IMMUTABLE';END $body$;
CREATE TRIGGER cpa_adoption_immutable BEFORE UPDATE OR DELETE ON ccp_ai_adoption
 FOR EACH ROW EXECUTE FUNCTION cpa_immutable_guard();
DO $privileges$
DECLARE n text;role_name text:=current_setting('duricare.care_ai_runtime_role');
BEGIN
 IF NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname=role_name) THEN RAISE EXCEPTION 'CCPA_ROLE_NOT_FOUND';END IF;
 FOREACH n IN ARRAY ARRAY['ccp_ai_job','ccp_ai_attempt','ccp_ai_adoption'] LOOP
  EXECUTE format('REVOKE ALL ON TABLE %I.%I FROM PUBLIC',current_schema(),n);
  EXECUTE format('GRANT SELECT,INSERT,UPDATE ON TABLE %I.%I TO %I',current_schema(),n,role_name);
  IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='anon') THEN EXECUTE format('REVOKE ALL ON TABLE %I.%I FROM anon',current_schema(),n);END IF;
  IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='authenticated') THEN EXECUTE format('REVOKE ALL ON TABLE %I.%I FROM authenticated',current_schema(),n);END IF;
 END LOOP;
 FOREACH n IN ARRAY ARRAY['cpa_job_guard','cpa_attempt_guard','cpa_adoption_guard','cpa_immutable_guard'] LOOP
  EXECUTE format('ALTER FUNCTION %I.%I() SET search_path TO %I,pg_catalog',current_schema(),n,current_schema());
  EXECUTE format('REVOKE ALL ON FUNCTION %I.%I() FROM PUBLIC',current_schema(),n);
  EXECUTE format('GRANT EXECUTE ON FUNCTION %I.%I() TO %I',current_schema(),n,role_name);
 END LOOP;
END $privileges$;
COMMIT;
