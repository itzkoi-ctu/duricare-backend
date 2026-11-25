-- ZONE-SOURCE-002 approved C0-v2 a426efbef55602d8420b1eb3dc60c2e001912426f13bc15fd5afd2f96689c885.
-- EXPLICIT operator template only. Never automatic initialization; no role creation.
BEGIN;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='5s';
SET LOCAL search_path=__APP_SCHEMA__,pg_catalog;
DO $zs_expand$
BEGIN
 IF left('__APP_SCHEMA__',2)='__' OR left('__RUNTIME_ROLE__',2)='__' THEN
  RAISE EXCEPTION 'ZS_EXPLICIT_IDENTIFIERS_REQUIRED';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='__RUNTIME_ROLE__' AND rolname NOT IN ('anon','authenticated')) THEN
  RAISE EXCEPTION 'ZS_RUNTIME_ROLE_UNVERIFIED';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid=to_regclass('__APP_SCHEMA__.sensor_reading') AND contype='u' AND convalidated AND pg_get_constraintdef(oid)='UNIQUE (source, external_id)') THEN
  RAISE EXCEPTION 'ZS_LEGACY_UNIQUENESS_REQUIRED';
 END IF;

 -- Required preflight in an IMPLEMENTATION successor: baseline source catalog,
 -- exact role/schema/owner, no existing unknown object, no duplicate Sensors,
 -- legacy unique intact, no browser grants or Data API exposure, bounded locks.
 CREATE SCHEMA duricare_source_ops;
 REVOKE ALL ON SCHEMA duricare_source_ops FROM PUBLIC;
 CREATE TABLE duricare_source_ops.operation (
  actor_id bigint NOT NULL REFERENCES __APP_SCHEMA__.app_user(id) ON DELETE RESTRICT,
  operation_id uuid NOT NULL,
  contract_version text NOT NULL CHECK(contract_version='ZS-1'),
  kind text NOT NULL CHECK(kind IN ('REGISTER_NODE','REGISTER_STREAM','ASSIGN','REPLACE','DISABLE')),
  request_sha256 bytea NOT NULL CHECK(octet_length(request_sha256)=32),
  reason varchar(1000) NOT NULL CHECK(btrim(reason)<>''),
  applied_at timestamptz NOT NULL,
  zone_id bigint,
  sensor_id bigint,
  before_snapshot jsonb NOT NULL CHECK(jsonb_typeof(before_snapshot)='object'),
  after_snapshot jsonb NOT NULL CHECK(jsonb_typeof(after_snapshot)='object'),
  effects jsonb NOT NULL CHECK(jsonb_typeof(effects)='object'),
  PRIMARY KEY(actor_id,operation_id),
  CHECK(substring(operation_id::text,15,1)='4' AND substring(operation_id::text,20,1) IN ('8','9','a','b')),
  CHECK((kind IN ('REGISTER_NODE','REGISTER_STREAM') AND zone_id IS NULL AND sensor_id IS NULL)
     OR (kind IN ('ASSIGN','REPLACE','DISABLE') AND zone_id IS NOT NULL AND sensor_id IS NOT NULL AND zone_id>0 AND sensor_id>0)),
  CHECK(octet_length(before_snapshot::text)+octet_length(after_snapshot::text)+octet_length(effects::text)<=32768)
 );
 -- Exact final HTTP receipt bytes additionally <=32768 in application, before commit.
 -- Zone/Sensor no FK here: immutable historic result must not change with live resources.
 CREATE INDEX zs_operation_zone_time ON duricare_source_ops.operation(zone_id,applied_at,operation_id);
 CREATE INDEX zs_operation_actor_time ON duricare_source_ops.operation(actor_id,applied_at,operation_id);
 ALTER TABLE duricare_source_ops.operation ENABLE ROW LEVEL SECURITY;
 REVOKE ALL ON duricare_source_ops.operation FROM PUBLIC;
 GRANT USAGE ON SCHEMA duricare_source_ops TO __RUNTIME_ROLE__;
 GRANT SELECT,INSERT ON duricare_source_ops.operation TO __RUNTIME_ROLE__;
 CREATE POLICY zs_runtime_select ON duricare_source_ops.operation FOR SELECT TO __RUNTIME_ROLE__ USING(true);
 CREATE POLICY zs_runtime_insert ON duricare_source_ops.operation FOR INSERT TO __RUNTIME_ROLE__ WITH CHECK(true);
 -- Shared backend role: application performs actor/Zone authorization. This is
 -- browser exclusion/defense in depth, NOT per-user database tenant isolation.
 EXECUTE $fn$
 CREATE FUNCTION duricare_source_ops.immutable_operation() RETURNS trigger
 LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $body$
 BEGIN RAISE EXCEPTION 'ZS_OPERATION_IMMUTABLE'; END
 $body$
 $fn$;
 REVOKE ALL ON FUNCTION duricare_source_ops.immutable_operation() FROM PUBLIC;
 CREATE TRIGGER zs_operation_immutable BEFORE UPDATE OR DELETE OR TRUNCATE
 ON duricare_source_ops.operation FOR EACH STATEMENT
 EXECUTE FUNCTION duricare_source_ops.immutable_operation();
 -- Successor must revoke effective anon/authenticated table/column/schema/function
 -- grants and default privileges if roles exist; no browser grant is ever added.
 -- Full exact catalog/owner/ACL verification is mandatory. No trusted verifier
 -- or SECURITY DEFINER bypass, no runtime UPDATE/DELETE/TRUNCATE/schema CREATE.

 -- Sole amendment to existing source guard: allow close-only on retired stream.
 -- Every remaining sequence/immutability/overlap predicate is copied unchanged.
 -- Successor must qualify schema and freeze search_path to the reviewed app schema.
 EXECUTE $guardDDL$
CREATE OR REPLACE FUNCTION source_assignment_guard() RETURNS trigger LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE previous source_assignment; BEGIN
 IF TG_OP='DELETE' THEN RAISE EXCEPTION 'SOURCE_ASSIGNMENT_DELETE_FORBIDDEN'; END IF;
 IF NEW.version<=0 OR btrim(NEW.reason)='' OR (NEW.effective_to IS NOT NULL AND NEW.effective_to<=NEW.effective_from)
    OR (NEW.mqtt_topic IS NOT NULL AND (NEW.mqtt_topic='' OR NEW.mqtt_topic ~ '[+#[:cntrl:]]')) THEN RAISE EXCEPTION 'SOURCE_ASSIGNMENT_INVALID'; END IF;
 PERFORM 1 FROM source_stream WHERE id=NEW.source_stream_id FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'SOURCE_STREAM_UNAVAILABLE'; END IF;
 IF TG_OP='INSERT' AND EXISTS(SELECT 1 FROM source_stream WHERE id=NEW.source_stream_id AND retired_at IS NOT NULL) THEN RAISE EXCEPTION 'SOURCE_STREAM_UNAVAILABLE'; END IF;
 IF TG_OP='UPDATE' THEN
  IF OLD.effective_to IS NOT NULL OR NEW.effective_to IS NULL
    OR (to_jsonb(NEW)-'effective_to') IS DISTINCT FROM (to_jsonb(OLD)-'effective_to') THEN RAISE EXCEPTION 'SOURCE_ASSIGNMENT_IMMUTABLE'; END IF;
 ELSE
  IF NEW.expected_external_sensor_id IS NOT NULL AND EXISTS(SELECT 1 FROM source_stream s JOIN source_provider p ON p.id=s.provider_id WHERE s.id=NEW.source_stream_id AND p.adapter_kind='IOTLAB_HTTP') THEN
   IF NEW.expected_external_sensor_id !~ '^[1-9][0-9]{0,18}$' THEN RAISE EXCEPTION 'SOURCE_EXPECTED_SENSOR_INVALID'; END IF;
   IF NEW.expected_external_sensor_id::numeric>9223372036854775807 THEN RAISE EXCEPTION 'SOURCE_EXPECTED_SENSOR_INVALID'; END IF;
  END IF;
  SELECT * INTO previous FROM source_assignment WHERE source_stream_id=NEW.source_stream_id ORDER BY version DESC LIMIT 1;
  IF FOUND AND (previous.effective_to IS NULL OR NEW.version<>previous.version+1 OR NEW.supersedes_id IS DISTINCT FROM previous.id OR NEW.effective_from<previous.effective_to)
     OR NOT FOUND AND (NEW.version<>1 OR NEW.supersedes_id IS NOT NULL) THEN RAISE EXCEPTION 'SOURCE_ASSIGNMENT_SEQUENCE'; END IF;
 END IF;
 IF EXISTS(SELECT 1 FROM source_assignment a WHERE a.source_stream_id=NEW.source_stream_id AND a.id<>NEW.id
    AND tstzrange(a.effective_from,a.effective_to,'[)') && tstzrange(NEW.effective_from,NEW.effective_to,'[)')) THEN RAISE EXCEPTION 'SOURCE_ASSIGNMENT_OVERLAP'; END IF;
 RETURN NEW;
END $$;
$guardDDL$;
 -- Exclude default grants inherited from hosted configurations as well.
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='anon') THEN
  REVOKE ALL ON SCHEMA duricare_source_ops FROM anon;
  REVOKE ALL ON ALL TABLES IN SCHEMA duricare_source_ops FROM anon;
  REVOKE ALL ON ALL FUNCTIONS IN SCHEMA duricare_source_ops FROM anon;
 END IF;
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='authenticated') THEN
  REVOKE ALL ON SCHEMA duricare_source_ops FROM authenticated;
  REVOKE ALL ON ALL TABLES IN SCHEMA duricare_source_ops FROM authenticated;
  REVOKE ALL ON ALL FUNCTIONS IN SCHEMA duricare_source_ops FROM authenticated;
 END IF;

END
$zs_expand$;
COMMIT;
