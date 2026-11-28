-- Explicit operator-only template RUNTIME-ROLE-001. No password or automatic initialization.
BEGIN;
SET LOCAL lock_timeout='2s';SET LOCAL statement_timeout='5s';SET LOCAL search_path=pg_catalog;
DO $guard$ BEGIN
 IF left('__APP_SCHEMA__',2)='__' OR left('__SAMPLE_ROLE__',2)='__' THEN RAISE EXCEPTION 'RR_EXPLICIT_IDENTIFIERS_REQUIRED'; END IF;
 IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='__SAMPLE_ROLE__') THEN RAISE EXCEPTION 'RR_UNKNOWN_EXISTING_ROLE'; END IF;
 IF to_regclass('__APP_SCHEMA__.source_stream') IS NULL OR to_regclass('__APP_SCHEMA__.sensor_reading') IS NULL THEN RAISE EXCEPTION 'RR_SOURCE_SCHEMA_REQUIRED'; END IF;
END $guard$;
CREATE ROLE __SAMPLE_ROLE__ NOLOGIN NOINHERIT NOSUPERUSER NOBYPASSRLS NOCREATEROLE NOCREATEDB NOREPLICATION;
-- Human operator assigns a strong private password and LOGIN through a separate secret-safe step.
GRANT USAGE ON SCHEMA __APP_SCHEMA__ TO __SAMPLE_ROLE__;
GRANT SELECT ON __APP_SCHEMA__.app_user,__APP_SCHEMA__.zone,__APP_SCHEMA__.sensor,__APP_SCHEMA__.source_provider,__APP_SCHEMA__.source_node,__APP_SCHEMA__.source_stream,__APP_SCHEMA__.source_assignment,__APP_SCHEMA__.iotlab_stream_mapping,__APP_SCHEMA__.iotlab_mapping_progress,__APP_SCHEMA__.sensor_reading TO __SAMPLE_ROLE__;
GRANT UPDATE(id) ON __APP_SCHEMA__.app_user,__APP_SCHEMA__.zone,__APP_SCHEMA__.sensor,__APP_SCHEMA__.source_provider,__APP_SCHEMA__.source_node,__APP_SCHEMA__.source_stream,__APP_SCHEMA__.iotlab_stream_mapping TO __SAMPLE_ROLE__;
GRANT INSERT ON __APP_SCHEMA__.sensor_reading TO __SAMPLE_ROLE__;
DO $sequence$ DECLARE seq text;BEGIN
 seq:=pg_get_serial_sequence('__APP_SCHEMA__.sensor_reading','id');IF seq IS NULL THEN RAISE EXCEPTION 'RR_READING_SEQUENCE_REQUIRED'; END IF;
 EXECUTE format('GRANT USAGE,SELECT ON SEQUENCE %s TO %I',seq,'__SAMPLE_ROLE__');
END $sequence$;
CREATE POLICY rr_sample_read ON __APP_SCHEMA__.source_provider FOR SELECT TO __SAMPLE_ROLE__ USING(true);
CREATE POLICY rr_sample_read ON __APP_SCHEMA__.source_node FOR SELECT TO __SAMPLE_ROLE__ USING(true);
CREATE POLICY rr_sample_read ON __APP_SCHEMA__.source_stream FOR SELECT TO __SAMPLE_ROLE__ USING(true);
CREATE POLICY rr_sample_read ON __APP_SCHEMA__.source_assignment FOR SELECT TO __SAMPLE_ROLE__ USING(true);
CREATE POLICY rr_sample_lock ON __APP_SCHEMA__.source_provider FOR UPDATE TO __SAMPLE_ROLE__ USING(true) WITH CHECK(true);
CREATE POLICY rr_sample_lock ON __APP_SCHEMA__.source_node FOR UPDATE TO __SAMPLE_ROLE__ USING(true) WITH CHECK(true);
CREATE POLICY rr_sample_lock ON __APP_SCHEMA__.source_stream FOR UPDATE TO __SAMPLE_ROLE__ USING(true) WITH CHECK(true);
-- Deliberately no GRANT on existing private receipt schemas, primary role membership or owner privilege.
COMMIT;
