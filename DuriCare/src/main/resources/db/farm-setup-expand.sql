-- FARM-SETUP-001 approved C0-v2: EXPLICIT expansion only. NEVER auto-initialize.
-- Render __SETUP_SCHEMA__ and __RUNTIME_ROLE__ after the operator has inventoried
-- the actual service role and private/non-exposed schema. No credential or role switch.
-- The application default is duricare_setup. Disposable tests use unique private schemas.
BEGIN;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='5s';
DO $precheck$
BEGIN
  IF left('__SETUP_SCHEMA__',2)='__' OR left('__RUNTIME_ROLE__',2)='__' THEN
    RAISE EXCEPTION 'FS_RENDER_REQUIRES_INVENTORIED_IDENTIFIERS';
  END IF;
  IF NOT EXISTS(SELECT 1 FROM pg_catalog.pg_roles WHERE rolname='__RUNTIME_ROLE__' AND rolname NOT IN('anon','authenticated')) THEN
    RAISE EXCEPTION 'FS_RUNTIME_ROLE_NOT_VERIFIED';
  END IF;
END
$precheck$;
CREATE SCHEMA __SETUP_SCHEMA__;
REVOKE ALL ON SCHEMA __SETUP_SCHEMA__ FROM PUBLIC;
GRANT USAGE ON SCHEMA __SETUP_SCHEMA__ TO __RUNTIME_ROLE__;

CREATE FUNCTION __SETUP_SCHEMA__.fs_snapshot_valid(k text, r bigint, f bigint, v jsonb)
RETURNS boolean LANGUAGE plpgsql IMMUTABLE STRICT SECURITY INVOKER SET search_path=pg_catalog AS $fn$
DECLARE names text[];
BEGIN
  IF jsonb_typeof(v)<>'object' OR r<=0 OR f<=0 THEN RETURN false; END IF;
  SELECT array_agg(key ORDER BY key) INTO names FROM jsonb_object_keys(v) AS keys(key);
  IF k='FARM_CREATE' THEN
    IF names IS DISTINCT FROM ARRAY['area','id','latitude','location','longitude','name','zoneIds'] OR r<>f
       OR v->'zoneIds'<>'[]'::jsonb THEN RETURN false; END IF;
    IF jsonb_typeof(v->'name')<>'string' OR char_length(v->>'name') NOT BETWEEN 1 AND 255 THEN RETURN false; END IF;
    IF jsonb_typeof(v->'location') NOT IN ('string','null') THEN RETURN false; END IF;
    IF jsonb_typeof(v->'location')='string' AND char_length(v->>'location')>255 THEN RETURN false; END IF;
    IF jsonb_typeof(v->'area') NOT IN ('number','null') THEN RETURN false; END IF;
    IF jsonb_typeof(v->'area')='number' AND ((v->>'area')::numeric<=0 OR abs((v->>'area')::numeric)>1.7976931348623157e308) THEN RETURN false; END IF;
    IF jsonb_typeof(v->'latitude') NOT IN ('number','null') OR jsonb_typeof(v->'longitude') NOT IN ('number','null') THEN RETURN false; END IF;
    IF (v->'latitude'='null'::jsonb)<>(v->'longitude'='null'::jsonb) THEN RETURN false; END IF;
    IF jsonb_typeof(v->'latitude')='number' AND ((v->>'latitude')::numeric NOT BETWEEN -90 AND 90 OR (v->>'longitude')::numeric NOT BETWEEN -180 AND 180) THEN RETURN false; END IF;
  ELSIF k='OWNER_CREATE' THEN
    IF names IS DISTINCT FROM ARRAY['createdAt','email','enabled','farmId','farmName','id','role','version']
       OR jsonb_typeof(v->'farmId')<>'number' OR (v->>'farmId')::bigint<>f
       OR v->'role' IS DISTINCT FROM '"OWNER"'::jsonb OR v->'enabled' IS DISTINCT FROM 'true'::jsonb OR v->'version' IS DISTINCT FROM '0'::jsonb
       OR jsonb_typeof(v->'email')<>'string' OR char_length(v->>'email') NOT BETWEEN 1 AND 254
       OR jsonb_typeof(v->'farmName')<>'string' OR jsonb_typeof(v->'createdAt')<>'string' THEN RETURN false; END IF;
  ELSE RETURN false;
  END IF;
  RETURN jsonb_typeof(v->'id')='number' AND (v->>'id')::bigint=r;
EXCEPTION WHEN others THEN RETURN false;
END
$fn$;
CREATE FUNCTION __SETUP_SCHEMA__.fs_immutable()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $fn$
BEGIN
  RAISE EXCEPTION 'FS_RECEIPT_IMMUTABLE' USING ERRCODE='23514';
END
$fn$;
REVOKE ALL ON FUNCTION __SETUP_SCHEMA__.fs_snapshot_valid(text,bigint,bigint,jsonb),__SETUP_SCHEMA__.fs_immutable() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION __SETUP_SCHEMA__.fs_snapshot_valid(text,bigint,bigint,jsonb),__SETUP_SCHEMA__.fs_immutable() TO __RUNTIME_ROLE__;

CREATE TABLE __SETUP_SCHEMA__.admin_setup_operation (
  actor_id bigint NOT NULL,
  operation_id uuid NOT NULL,
  kind text NOT NULL,
  contract_version text NOT NULL,
  request_sha256 text NOT NULL,
  resource_id bigint NOT NULL,
  farm_id bigint NOT NULL,
  applied_at timestamptz NOT NULL,
  resource_snapshot jsonb NOT NULL,
  CONSTRAINT fs_operation_pk PRIMARY KEY(actor_id,operation_id),
  CONSTRAINT fs_actor_positive CHECK(actor_id>0),
  CONSTRAINT fs_operation_v4 CHECK(operation_id::text ~ '^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$'),
  CONSTRAINT fs_kind CHECK(kind IN ('FARM_CREATE','OWNER_CREATE')),
  CONSTRAINT fs_contract CHECK(contract_version='FARM-SETUP-001-v1'),
  CONSTRAINT fs_hash CHECK(request_sha256 ~ '^[0-9a-f]{64}$'),
  CONSTRAINT fs_resource_positive CHECK(resource_id>0 AND farm_id>0),
  CONSTRAINT fs_snapshot CHECK(__SETUP_SCHEMA__.fs_snapshot_valid(kind,resource_id,farm_id,resource_snapshot)),
  -- Deterministic conservative envelope bound: public DTO jsonb text +1024 bytes
  -- covers fixed protocol fields, UUID, two bigint IDs, UTC time and resourcePath.
  -- The Java writer separately bounds the actual serialized Receipt to16384 bytes.
  CONSTRAINT fs_envelope_bound CHECK(octet_length(convert_to(resource_snapshot::text,'UTF8'))+1024<=16384)
);
CREATE TRIGGER fs_receipt_immutable BEFORE UPDATE OR DELETE OR TRUNCATE ON __SETUP_SCHEMA__.admin_setup_operation
  FOR EACH STATEMENT EXECUTE FUNCTION __SETUP_SCHEMA__.fs_immutable();
ALTER TABLE __SETUP_SCHEMA__.admin_setup_operation ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE __SETUP_SCHEMA__.admin_setup_operation FROM PUBLIC;
GRANT SELECT,INSERT ON TABLE __SETUP_SCHEMA__.admin_setup_operation TO __RUNTIME_ROLE__;
CREATE POLICY fs_service_read ON __SETUP_SCHEMA__.admin_setup_operation FOR SELECT TO __RUNTIME_ROLE__ USING(true);
CREATE POLICY fs_service_insert ON __SETUP_SCHEMA__.admin_setup_operation FOR INSERT TO __RUNTIME_ROLE__ WITH CHECK(true);
-- No browser grants, FK cascades, sequence, expiry, backfill or business-table DDL.
COMMIT;
