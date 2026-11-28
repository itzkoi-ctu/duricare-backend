-- IOTLAB-TARGETED-SYNC-001, approved C0 ed30e1e378eb50163e347b72c5b0dd84382b81f53e0a306ac82aae50f143f8ae.
-- Explicit operator template. Never automatic initialization. New private schema only.
BEGIN;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='5s';
SET LOCAL search_path=pg_catalog;
DO $preflight$
BEGIN
 IF left('__APP_SCHEMA__',2)='__' OR left('__RUNTIME_ROLE__',2)='__' THEN RAISE EXCEPTION 'ITS_EXPLICIT_IDENTIFIERS_REQUIRED'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='__RUNTIME_ROLE__' AND NOT rolsuper AND NOT rolbypassrls AND NOT rolcreaterole AND rolname NOT IN('anon','authenticated')) THEN RAISE EXCEPTION 'ITS_LIMITED_RUNTIME_REQUIRED'; END IF;
 IF to_regclass('__APP_SCHEMA__.source_assignment') IS NULL OR to_regclass('duricare_source_ops.operation') IS NULL THEN RAISE EXCEPTION 'ITS_SOURCE_SCHEMA_REQUIRED'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid=to_regclass('__APP_SCHEMA__.sensor_reading') AND contype='u' AND convalidated AND pg_get_constraintdef(oid)='UNIQUE (source, external_id)') THEN RAISE EXCEPTION 'ITS_LEGACY_UNIQUE_REQUIRED'; END IF;
END $preflight$;
CREATE SCHEMA duricare_iotlab_sample;
REVOKE ALL ON SCHEMA duricare_iotlab_sample FROM PUBLIC;
CREATE TABLE duricare_iotlab_sample.operation (
 actor_id bigint NOT NULL REFERENCES __APP_SCHEMA__.app_user(id) ON DELETE RESTRICT,
 operation_id uuid NOT NULL,
 request_sha256 bytea NOT NULL CHECK(octet_length(request_sha256)=32),
 canonical_body jsonb NOT NULL CHECK(jsonb_typeof(canonical_body)='object' AND octet_length(canonical_body::text)<=4096),
 mapping_id bigint NOT NULL REFERENCES __APP_SCHEMA__.iotlab_stream_mapping(id) ON DELETE RESTRICT,
 source_stream_id bigint NOT NULL REFERENCES __APP_SCHEMA__.source_stream(id) ON DELETE RESTRICT,
 assignment_id bigint NOT NULL REFERENCES __APP_SCHEMA__.source_assignment(id) ON DELETE RESTRICT,
 sensor_id bigint NOT NULL REFERENCES __APP_SCHEMA__.sensor(id) ON DELETE RESTRICT,
 zone_id bigint NOT NULL,
 farm_id bigint NOT NULL,
 expected_mapping_version bigint NOT NULL CHECK(expected_mapping_version>=0),
 expected_assignment_version bigint NOT NULL CHECK(expected_assignment_version>0),
 target_snapshot jsonb NOT NULL CHECK(octet_length(target_snapshot::text)<=4096),
 mapping_snapshot jsonb NOT NULL CHECK(octet_length(mapping_snapshot::text)<=8192),
 progress_snapshot jsonb,
 from_at timestamptz NOT NULL,
 to_at timestamptz NOT NULL,
 reason varchar(500) NOT NULL CHECK(reason=btrim(reason) AND reason<>''),
 created_at timestamptz NOT NULL,
 deadline_at timestamptz NOT NULL,
 claim_token uuid NOT NULL,
 state text NOT NULL CHECK(state IN('ADMITTED','RUNNING','TERMINAL','EXPIRED')),
 outcome text CHECK(outcome IN('COMPLETED_SAMPLE','LIMIT_REACHED','EMPTY','NO_NEW_ROWS','LEGACY_COLLISION','PARTIAL','ABORTED','FAILED','EXPIRED')),
 completed_at timestamptz,
 reserved_http integer NOT NULL DEFAULT 0 CHECK(reserved_http BETWEEN 0 AND 4),
 received_rows integer NOT NULL DEFAULT 0 CHECK(received_rows BETWEEN 0 AND 10),
 inserted integer NOT NULL DEFAULT 0 CHECK(inserted BETWEEN 0 AND 10),
 duplicate integer NOT NULL DEFAULT 0 CHECK(duplicate BETWEEN 0 AND 10),
 skipped integer NOT NULL DEFAULT 0 CHECK(skipped BETWEEN 0 AND 10),
 collision integer NOT NULL DEFAULT 0 CHECK(collision BETWEEN 0 AND 10),
 errors integer NOT NULL DEFAULT 0 CHECK(errors BETWEEN 0 AND 10),
 provider_count bigint CHECK(provider_count BETWEEN 0 AND 9007199254740991),
 truncated boolean NOT NULL DEFAULT false,
 safe_error_code text CHECK(safe_error_code IS NULL OR safe_error_code IN('ITS_AUTH_FAILED','ITS_HTTP_LIMIT','ITS_PROVIDER_REJECTED','ITS_PROVIDER_TIMEOUT','ITS_PROVIDER_RESPONSE_INVALID','ITS_EXPIRED','ITS_LEGACY_COLLISION','ITS_CONTENT_CONFLICT','ITS_TARGET_CHANGED','ITS_RUNTIME_NOT_READY','ITS_REQUEST_INTERRUPTED','ITS_STORE_UNAVAILABLE')),
 PRIMARY KEY(actor_id,operation_id),
 CHECK(substring(operation_id::text,15,1)='4' AND substring(operation_id::text,20,1) IN('8','9','a','b')),
 CHECK(from_at<to_at AND to_at-from_at<=interval '24 hours' AND from_at>=created_at-interval '30 days' AND to_at<=created_at),
 CHECK(deadline_at=created_at+interval '90 seconds'),
 CHECK(inserted+duplicate+skipped+collision+errors<=received_rows),
 CHECK((state='EXPIRED')=(outcome='EXPIRED')),
 CHECK((state IN('ADMITTED','RUNNING') AND outcome IS NULL AND completed_at IS NULL) OR (state IN('TERMINAL','EXPIRED') AND outcome IS NOT NULL AND completed_at IS NOT NULL))
);
CREATE TABLE duricare_iotlab_sample.item (
 actor_id bigint NOT NULL,
 operation_id uuid NOT NULL,
 provider_external_id varchar(255) NOT NULL CHECK(provider_external_id<>''),
 outcome text NOT NULL CHECK(outcome IN('INSERTED','DUPLICATE','SKIPPED_UNIT','SKIPPED_MALFORMED','SKIPPED_UNMAPPED','LEGACY_COLLISION','CONTENT_CONFLICT','REJECTED_WINDOW','ERROR')),
 reading_id bigint REFERENCES __APP_SCHEMA__.sensor_reading(id) ON DELETE RESTRICT,
 record_at timestamptz,
 observed_unit varchar(64),
 content_sha256 bytea NOT NULL CHECK(octet_length(content_sha256)=32),
 PRIMARY KEY(actor_id,operation_id,provider_external_id),
 FOREIGN KEY(actor_id,operation_id) REFERENCES duricare_iotlab_sample.operation ON DELETE RESTRICT,
 CHECK((outcome IN('INSERTED','DUPLICATE'))=(reading_id IS NOT NULL))
);
CREATE TABLE duricare_iotlab_sample.active_slot (
 mapping_id bigint PRIMARY KEY REFERENCES __APP_SCHEMA__.iotlab_stream_mapping(id) ON DELETE RESTRICT,
 actor_id bigint NOT NULL,
 operation_id uuid NOT NULL,
 FOREIGN KEY(actor_id,operation_id) REFERENCES duricare_iotlab_sample.operation ON DELETE RESTRICT
);
CREATE INDEX its_operation_actor_time ON duricare_iotlab_sample.operation(actor_id,created_at,operation_id);
CREATE FUNCTION duricare_iotlab_sample.guard_operation() RETURNS trigger
LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $body$
BEGIN
 IF TG_OP='DELETE' OR TG_OP='TRUNCATE' THEN RAISE EXCEPTION 'ITS_HISTORY_IMMUTABLE'; END IF;
 IF TG_OP='INSERT' THEN
  IF NEW.state<>'ADMITTED' OR NEW.reserved_http<>0 OR NEW.received_rows<>0 OR NEW.provider_count IS NOT NULL THEN RAISE EXCEPTION 'ITS_INITIAL_STATE_INVALID'; END IF;
 ELSE
  IF OLD.state IN('TERMINAL','EXPIRED') OR
   (to_jsonb(NEW)-ARRAY['state','outcome','completed_at','reserved_http','received_rows','inserted','duplicate','skipped','collision','errors','provider_count','truncated','safe_error_code']) IS DISTINCT FROM
   (to_jsonb(OLD)-ARRAY['state','outcome','completed_at','reserved_http','received_rows','inserted','duplicate','skipped','collision','errors','provider_count','truncated','safe_error_code']) THEN RAISE EXCEPTION 'ITS_IDENTITY_IMMUTABLE'; END IF;
  IF NEW.state<>OLD.state AND NOT ((OLD.state='ADMITTED' AND NEW.state IN('RUNNING','TERMINAL','EXPIRED')) OR (OLD.state='RUNNING' AND NEW.state IN('TERMINAL','EXPIRED'))) THEN RAISE EXCEPTION 'ITS_STATE_INVALID'; END IF;
  IF (NEW.reserved_http<>OLD.reserved_http OR NEW.received_rows<>OLD.received_rows OR NEW.provider_count IS DISTINCT FROM OLD.provider_count OR NEW.inserted+NEW.duplicate+NEW.skipped+NEW.collision+NEW.errors<>OLD.inserted+OLD.duplicate+OLD.skipped+OLD.collision+OLD.errors) AND (OLD.state<>'RUNNING' OR NEW.state<>'RUNNING') THEN RAISE EXCEPTION 'ITS_MUTATION_NOT_RUNNING'; END IF;
  IF NEW.reserved_http<OLD.reserved_http OR NEW.reserved_http>OLD.reserved_http+1 OR NEW.received_rows<OLD.received_rows OR NEW.inserted<OLD.inserted OR NEW.duplicate<OLD.duplicate OR NEW.skipped<OLD.skipped OR NEW.collision<OLD.collision OR NEW.errors<OLD.errors OR (OLD.provider_count IS NOT NULL AND (NEW.provider_count IS DISTINCT FROM OLD.provider_count OR NEW.truncated<>OLD.truncated)) THEN RAISE EXCEPTION 'ITS_COUNTER_INVALID'; END IF;
 END IF;
 RETURN NEW;
END $body$;
CREATE FUNCTION duricare_iotlab_sample.immutable_item() RETURNS trigger
LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $body$
BEGIN RAISE EXCEPTION 'ITS_ITEM_IMMUTABLE'; END $body$;
CREATE FUNCTION duricare_iotlab_sample.guard_slot() RETURNS trigger
LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $body$
DECLARE old_run duricare_iotlab_sample.operation; new_run duricare_iotlab_sample.operation;
BEGIN
 IF TG_OP='DELETE' OR TG_OP='TRUNCATE' THEN RAISE EXCEPTION 'ITS_SLOT_IMMUTABLE'; END IF;
 IF TG_OP='UPDATE' THEN
  SELECT * INTO STRICT old_run FROM duricare_iotlab_sample.operation WHERE actor_id=OLD.actor_id AND operation_id=OLD.operation_id;
  IF NEW.mapping_id<>OLD.mapping_id OR (old_run.state NOT IN('TERMINAL','EXPIRED') AND old_run.deadline_at>clock_timestamp()) THEN RAISE EXCEPTION 'ITS_SLOT_BUSY'; END IF;
 END IF;
 SELECT * INTO STRICT new_run FROM duricare_iotlab_sample.operation WHERE actor_id=NEW.actor_id AND operation_id=NEW.operation_id;
 IF new_run.mapping_id<>NEW.mapping_id OR new_run.state<>'ADMITTED' OR new_run.deadline_at<=clock_timestamp() THEN RAISE EXCEPTION 'ITS_SLOT_INVALID'; END IF;
 RETURN NEW;
END $body$;
CREATE FUNCTION duricare_iotlab_sample.check_fence(a bigint,op uuid) RETURNS void
LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $body$
DECLARE r duricare_iotlab_sample.operation;
BEGIN
 SELECT * INTO STRICT r FROM duricare_iotlab_sample.operation WHERE actor_id=a AND operation_id=op;
 IF r.deadline_at<=clock_timestamp() THEN RAISE EXCEPTION 'ITS_EXPIRED'; END IF;
 IF NOT EXISTS(SELECT 1 FROM duricare_iotlab_sample.active_slot s WHERE s.mapping_id=r.mapping_id AND s.actor_id=a AND s.operation_id=op) THEN RAISE EXCEPTION 'ITS_SLOT_LOST'; END IF;
 IF NOT EXISTS(SELECT 1 FROM __APP_SCHEMA__.app_user u WHERE u.id=a AND u.enabled AND u.role='ADMIN' AND u.farm_id IS NULL) THEN RAISE EXCEPTION 'ITS_ACTOR_CHANGED'; END IF;
 IF (SELECT to_jsonb(m) FROM __APP_SCHEMA__.iotlab_stream_mapping m WHERE m.id=r.mapping_id) IS DISTINCT FROM r.mapping_snapshot OR
    (SELECT to_jsonb(p) FROM __APP_SCHEMA__.iotlab_mapping_progress p WHERE p.mapping_id=r.mapping_id) IS DISTINCT FROM r.progress_snapshot THEN RAISE EXCEPTION 'ITS_MAPPING_CHANGED'; END IF;
 IF NOT EXISTS(SELECT 1 FROM __APP_SCHEMA__.source_assignment x JOIN __APP_SCHEMA__.sensor s ON s.id=x.sensor_id JOIN __APP_SCHEMA__.zone z ON z.id=s.zone_id JOIN __APP_SCHEMA__.source_stream t ON t.id=x.source_stream_id JOIN __APP_SCHEMA__.source_provider p ON p.id=t.provider_id JOIN __APP_SCHEMA__.source_node n ON n.id=t.node_id
  WHERE x.id=r.assignment_id AND x.version=r.expected_assignment_version AND x.source_stream_id=r.source_stream_id AND x.effective_to IS NULL AND x.sensor_id=r.sensor_id AND x.zone_id=r.zone_id AND x.farm_id=r.farm_id AND s.zone_id=r.zone_id AND z.farm_id=r.farm_id AND z.code=r.canonical_body->>'zoneCode' AND x.sensor_type=s.type AND t.sensor_type=s.type AND t.retired_at IS NULL AND p.retired_at IS NULL AND n.retired_at IS NULL AND p.adapter_kind='IOTLAB_HTTP' AND p.config_ref='legacy-iotlab' AND n.provider_id=p.id AND n.kind='STATION' AND x.expected_unit=r.target_snapshot->>'expectedUnit' AND x.expected_external_sensor_id IS NOT DISTINCT FROM (r.target_snapshot->>'expectedExternalSensorId')) THEN RAISE EXCEPTION 'ITS_TARGET_CHANGED'; END IF;
END $body$;
CREATE FUNCTION duricare_iotlab_sample.deferred_operation() RETURNS trigger
LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $body$
DECLARE r duricare_iotlab_sample.operation;
BEGIN
 IF TG_OP='INSERT' OR NEW.state='RUNNING' AND OLD.state='ADMITTED' OR NEW.reserved_http<>OLD.reserved_http OR NEW.received_rows<>OLD.received_rows OR NEW.inserted+NEW.duplicate+NEW.skipped+NEW.collision+NEW.errors<>OLD.inserted+OLD.duplicate+OLD.skipped+OLD.collision+OLD.errors THEN
  PERFORM duricare_iotlab_sample.check_fence(NEW.actor_id,NEW.operation_id);
 END IF;
 SELECT * INTO STRICT r FROM duricare_iotlab_sample.operation WHERE actor_id=NEW.actor_id AND operation_id=NEW.operation_id;
 IF r.inserted<>(SELECT count(*) FROM duricare_iotlab_sample.item WHERE actor_id=r.actor_id AND operation_id=r.operation_id AND outcome='INSERTED') OR r.duplicate<>(SELECT count(*) FROM duricare_iotlab_sample.item WHERE actor_id=r.actor_id AND operation_id=r.operation_id AND outcome='DUPLICATE') OR r.collision<>(SELECT count(*) FROM duricare_iotlab_sample.item WHERE actor_id=r.actor_id AND operation_id=r.operation_id AND outcome='LEGACY_COLLISION') OR r.skipped<>(SELECT count(*) FROM duricare_iotlab_sample.item WHERE actor_id=r.actor_id AND operation_id=r.operation_id AND outcome IN('SKIPPED_UNIT','SKIPPED_MALFORMED','SKIPPED_UNMAPPED','REJECTED_WINDOW')) OR r.errors<>(SELECT count(*) FROM duricare_iotlab_sample.item WHERE actor_id=r.actor_id AND operation_id=r.operation_id AND outcome IN('CONTENT_CONFLICT','ERROR')) THEN RAISE EXCEPTION 'ITS_LEDGER_MISMATCH'; END IF;
 RETURN NULL;
END $body$;
CREATE FUNCTION duricare_iotlab_sample.deferred_item() RETURNS trigger
LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $body$
DECLARE r duricare_iotlab_sample.operation;
BEGIN
 PERFORM duricare_iotlab_sample.check_fence(NEW.actor_id,NEW.operation_id);
 SELECT * INTO STRICT r FROM duricare_iotlab_sample.operation WHERE actor_id=NEW.actor_id AND operation_id=NEW.operation_id;
 IF r.inserted+r.duplicate+r.skipped+r.collision+r.errors<>(SELECT count(*) FROM duricare_iotlab_sample.item WHERE actor_id=r.actor_id AND operation_id=r.operation_id) THEN RAISE EXCEPTION 'ITS_ITEM_COUNTER_MISMATCH'; END IF;
 IF r.state<>'RUNNING' OR (NEW.reading_id IS NOT NULL AND NOT EXISTS(SELECT 1 FROM __APP_SCHEMA__.sensor_reading q WHERE q.id=NEW.reading_id AND q.source_stream_id=r.source_stream_id AND q.source_assignment_id=r.assignment_id AND q.sensor_id=r.sensor_id AND q.source='IOTLAB' AND q.external_id=NEW.provider_external_id AND q.observed_unit=NEW.observed_unit AND q.record_at=NEW.record_at AND q.record_at>=r.from_at AND q.record_at<=r.to_at)) THEN RAISE EXCEPTION 'ITS_READING_MISMATCH'; END IF;
 RETURN NULL;
END $body$;
CREATE TRIGGER its_operation_guard BEFORE INSERT OR UPDATE OR DELETE ON duricare_iotlab_sample.operation FOR EACH ROW EXECUTE FUNCTION duricare_iotlab_sample.guard_operation();
CREATE TRIGGER its_operation_no_truncate BEFORE TRUNCATE ON duricare_iotlab_sample.operation FOR EACH STATEMENT EXECUTE FUNCTION duricare_iotlab_sample.immutable_item();
CREATE CONSTRAINT TRIGGER its_operation_deferred AFTER INSERT OR UPDATE ON duricare_iotlab_sample.operation DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION duricare_iotlab_sample.deferred_operation();
CREATE TRIGGER its_item_guard BEFORE UPDATE OR DELETE OR TRUNCATE ON duricare_iotlab_sample.item FOR EACH STATEMENT EXECUTE FUNCTION duricare_iotlab_sample.immutable_item();
CREATE CONSTRAINT TRIGGER its_item_deferred AFTER INSERT ON duricare_iotlab_sample.item DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION duricare_iotlab_sample.deferred_item();
CREATE TRIGGER its_slot_guard BEFORE INSERT OR UPDATE OR DELETE ON duricare_iotlab_sample.active_slot FOR EACH ROW EXECUTE FUNCTION duricare_iotlab_sample.guard_slot();
CREATE TRIGGER its_slot_no_truncate BEFORE TRUNCATE ON duricare_iotlab_sample.active_slot FOR EACH STATEMENT EXECUTE FUNCTION duricare_iotlab_sample.immutable_item();
ALTER TABLE duricare_iotlab_sample.operation ENABLE ROW LEVEL SECURITY;
ALTER TABLE duricare_iotlab_sample.item ENABLE ROW LEVEL SECURITY;
ALTER TABLE duricare_iotlab_sample.active_slot ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON ALL TABLES IN SCHEMA duricare_iotlab_sample FROM PUBLIC;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA duricare_iotlab_sample FROM PUBLIC;
GRANT USAGE ON SCHEMA duricare_iotlab_sample TO __RUNTIME_ROLE__;
GRANT SELECT,INSERT,UPDATE ON duricare_iotlab_sample.operation,duricare_iotlab_sample.active_slot TO __RUNTIME_ROLE__;
GRANT SELECT,INSERT ON duricare_iotlab_sample.item TO __RUNTIME_ROLE__;
GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA duricare_iotlab_sample TO __RUNTIME_ROLE__;
CREATE POLICY its_operation_runtime ON duricare_iotlab_sample.operation TO __RUNTIME_ROLE__ USING(true) WITH CHECK(true);
CREATE POLICY its_item_runtime ON duricare_iotlab_sample.item TO __RUNTIME_ROLE__ USING(true) WITH CHECK(true);
CREATE POLICY its_slot_runtime ON duricare_iotlab_sample.active_slot TO __RUNTIME_ROLE__ USING(true) WITH CHECK(true);
DO $browser$
DECLARE r text;
BEGIN
 FOR r IN SELECT rolname FROM pg_roles WHERE rolname IN('anon','authenticated') LOOP
  EXECUTE format('REVOKE ALL ON SCHEMA duricare_iotlab_sample FROM %I',r);
  EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA duricare_iotlab_sample FROM %I',r);
  EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA duricare_iotlab_sample FROM %I',r);
 END LOOP;
END $browser$;
COMMIT;
