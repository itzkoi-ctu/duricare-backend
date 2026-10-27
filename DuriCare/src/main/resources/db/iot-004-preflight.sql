-- REVIEW-ONLY diagnostics. Caller binds duricare.preflight_schema on an approved connection.
-- No production run authorized. Output contains catalogs/counts only, never reading values or credentials.
BEGIN READ ONLY;
SET LOCAL statement_timeout='5s';
SET LOCAL lock_timeout='1s';
SET LOCAL idle_in_transaction_session_timeout='30s';
DO $$ DECLARE s text:=current_setting('duricare.preflight_schema',true); BEGIN
 IF s IS NULL OR s !~ '^[a-z_][a-z0-9_]{0,62}$' OR to_regnamespace(s) IS NULL THEN
  RAISE EXCEPTION 'IOT004_PREFLIGHT_REQUIRES_EXPLICIT_EXISTING_SCHEMA';
 END IF;
END $$;

SELECT current_database() AS database_name,current_user AS execution_role,current_schema() AS ambient_schema,
 current_setting('duricare.preflight_schema') AS target_schema,current_setting('server_version') AS postgres_version,
 current_setting('transaction_read_only') AS transaction_read_only,current_setting('search_path') AS ambient_search_path;

WITH required(name) AS (VALUES ('app_user'),('farm'),('zone'),('sensor'),('sensor_reading'),
 ('iotlab_stream_mapping'),('iotlab_mapping_progress'),('iotlab_health_notification_state'),('iotlab_run_log'),
 ('alert'),('agent_message'),('source_provider'),('source_node'),('source_stream'),('source_assignment'))
SELECT name,to_regclass(format('%I.%I',current_setting('duricare.preflight_schema'),name)) IS NOT NULL AS present
 FROM required ORDER BY name;

-- Presence of optional third-party ledgers is diagnostic, never an invented IOT-004 migration version.
SELECT name,to_regclass(format('%I.%I',current_setting('duricare.preflight_schema'),name)) IS NOT NULL AS present
 FROM (VALUES ('flyway_schema_history'),('databasechangelog')) v(name);

-- Critical expansion columns. Also compare the complete bounded column inventory below with rehearsal.
WITH expected(tab,col,typ,nullable) AS (VALUES
 ('sensor_reading','identity_version','smallint','NO'),('sensor_reading','source_stream_id','bigint','YES'),
 ('sensor_reading','source_assignment_id','bigint','YES'),('sensor_reading','received_at','timestamp with time zone','YES'),
 ('sensor_reading','accepted_at','timestamp with time zone','YES'),('sensor_reading','receipt_id','uuid','YES'),
 ('sensor_reading','time_basis','character varying','YES'),('sensor_reading','identity_assurance','character varying','YES'),
 ('sensor_reading','observed_unit','character varying','YES'),('sensor_reading','signature_key_id','character varying','YES'),
 ('sensor_reading','identity_evidence_ref','character varying','YES'),
 ('iotlab_stream_mapping','provider_id','bigint','YES'),('iotlab_stream_mapping','source_stream_id','bigint','YES'),
 ('iotlab_stream_mapping','expected_sensor_id','bigint','YES'),('source_stream','iotlab_raw_stream_id','character varying','YES'),
 ('source_assignment','expected_external_sensor_id','character varying','YES'),('source_assignment','version','bigint','NO'),
 ('iotlab_mapping_progress','lease_owner','uuid','YES'),('iotlab_mapping_progress','lease_until','timestamp with time zone','YES'),
 ('iotlab_mapping_progress','fence','bigint','NO'),('iotlab_run_log','provider_id','bigint','YES'),
 ('iotlab_run_log','stats_version','smallint','NO'),('alert','acquisition_evidence','jsonb','YES'),('agent_message','acquisition_evidence','jsonb','YES'))
SELECT e.*,c.data_type AS actual_type,c.is_nullable AS actual_nullable,
 c.column_name IS NOT NULL AND c.data_type=e.typ AND c.is_nullable=e.nullable AS matches
 FROM expected e LEFT JOIN information_schema.columns c ON c.table_schema=current_setting('duricare.preflight_schema')
 AND c.table_name=e.tab AND c.column_name=e.col ORDER BY e.tab,e.col;

SELECT table_name,column_name,data_type,udt_name,character_maximum_length,is_nullable,column_default
 FROM information_schema.columns WHERE table_schema=current_setting('duricare.preflight_schema')
 ORDER BY table_name,ordinal_position LIMIT 500;
SELECT count(*)>500 AS column_inventory_truncated FROM information_schema.columns
 WHERE table_schema=current_setting('duricare.preflight_schema');

SELECT c.relname AS table_name,k.conname,k.contype,k.convalidated,pg_get_constraintdef(k.oid) AS definition
 FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace
 WHERE n.nspname=current_setting('duricare.preflight_schema') AND
 (c.relname LIKE 'source_%' OR c.relname LIKE 'iotlab_%' OR c.relname IN ('sensor','sensor_reading','zone'))
 ORDER BY c.relname,k.conname LIMIT 150;
SELECT tablename,indexname,indexdef FROM pg_indexes WHERE schemaname=current_setting('duricare.preflight_schema')
 AND (tablename LIKE 'source_%' OR tablename LIKE 'iotlab_%' OR tablename IN ('sensor','sensor_reading','zone'))
 ORDER BY tablename,indexname LIMIT 150;
SELECT EXISTS(SELECT 1 FROM pg_constraint k WHERE k.conrelid=to_regclass(format('%I.sensor_reading',current_setting('duricare.preflight_schema')))
 AND k.contype='u' AND k.convalidated AND pg_get_constraintdef(k.oid)='UNIQUE (source, external_id)') AS full_legacy_reading_uniqueness;

SELECT c.relname,c.relrowsecurity,c.relforcerowsecurity,pg_get_userbyid(c.relowner) AS table_owner,
 c.reltuples::bigint AS estimated_rows,pg_total_relation_size(c.oid) AS total_bytes
 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
 WHERE n.nspname=current_setting('duricare.preflight_schema') AND c.relkind='r' ORDER BY c.relname LIMIT 100;
SELECT rolname,rolsuper,rolbypassrls FROM pg_roles WHERE rolname IN (current_user,'anon','authenticated') ORDER BY rolname;
SELECT r.rolname,c.relname,has_table_privilege(r.oid,c.oid,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') AS any_effective_table_privilege,
 has_table_privilege(r.oid,c.oid,'SELECT') AS can_select,has_table_privilege(r.oid,c.oid,'INSERT') AS can_insert,
 has_table_privilege(r.oid,c.oid,'UPDATE') AS can_update,r.oid=c.relowner AS is_table_owner
 FROM pg_roles r CROSS JOIN pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
 WHERE r.rolname IN (current_user,'anon','authenticated') AND n.nspname=current_setting('duricare.preflight_schema')
 AND c.relkind='r' AND (c.relname LIKE 'source_%' OR c.relname LIKE 'iotlab_%' OR c.relname IN ('sensor_reading','alert','agent_message'))
 ORDER BY r.rolname,c.relname LIMIT 100;
SELECT c.relname,a.privilege_type AS public_privilege FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
 CROSS JOIN LATERAL aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) a
 WHERE n.nspname=current_setting('duricare.preflight_schema') AND c.relkind='r' AND a.grantee=0
 AND c.relname LIKE 'source_%' ORDER BY c.relname,a.privilege_type LIMIT 50;
SELECT r.rolname,c.relname,has_sequence_privilege(r.oid,c.oid,'USAGE,SELECT,UPDATE') AS any_effective_sequence_privilege
 FROM pg_roles r CROSS JOIN pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
 WHERE r.rolname IN ('anon','authenticated') AND n.nspname=current_setting('duricare.preflight_schema')
 AND c.relkind='S' AND c.relname LIKE 'source_%' ORDER BY r.rolname,c.relname LIMIT 50;

SELECT c.relname,t.tgname,t.tgenabled,pg_get_triggerdef(t.oid) AS definition,p.proname,md5(replace(p.prosrc,chr(13)||chr(10),chr(10))) AS body_md5,p.prosecdef,p.proconfig
 FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_proc p ON p.oid=t.tgfoid
 WHERE n.nspname=current_setting('duricare.preflight_schema') AND NOT t.tgisinternal
 AND (t.tgname LIKE 'source_%' OR t.tgname LIKE 'iotlab_source_%') ORDER BY c.relname,t.tgname LIMIT 50;

-- Dynamic identifiers are quoted, predicates are fixed, and the transaction enforces read-only.
-- Counts can require scans: a timeout/incomplete check is UNKNOWN/NO-GO, never a pass.
DO $$ DECLARE s text:=current_setting('duricare.preflight_schema');n bigint;q text; BEGIN
 IF to_regclass(format('%I.sensor',s)) IS NOT NULL THEN
  EXECUTE format('select count(*) from (select zone_id,type from %I.sensor group by zone_id,type having count(*)>1) d',s) INTO n;
  RAISE NOTICE 'IOT004_PREFLIGHT duplicate_sensor_groups=%',n;
  EXECUTE format('select count(*) from %I.sensor where zone_id is null or type is null',s) INTO n;
  RAISE NOTICE 'IOT004_PREFLIGHT unscoped_sensors=%',n;
 END IF;
 IF to_regclass(format('%I.zone',s)) IS NOT NULL THEN
  EXECUTE format('select count(*) from %I.zone where farm_id is null',s) INTO n;
  RAISE NOTICE 'IOT004_PREFLIGHT unscoped_zones=%',n;
 END IF;
 FOREACH q IN ARRAY ARRAY['iotlab_mapping_progress','iotlab_health_notification_state'] LOOP
  IF to_regclass(format('%I.%I',s,q)) IS NOT NULL AND to_regclass(format('%I.iotlab_stream_mapping',s)) IS NOT NULL THEN
   EXECUTE format('select count(*) from %I.%I p left join %I.iotlab_stream_mapping m on m.id=p.mapping_id where m.id is null',s,q,s) INTO n;
   RAISE NOTICE 'IOT004_PREFLIGHT %_orphans=%',q,n;
  END IF;
 END LOOP;
 IF to_regclass(format('%I.source_stream',s)) IS NOT NULL AND to_regclass(format('%I.source_provider',s)) IS NOT NULL THEN
  EXECUTE format('select count(*) from (select s.provider_id,s.external_id from %I.source_stream s join %I.source_provider p on p.id=s.provider_id where p.adapter_kind=''IOTLAB_HTTP'' group by s.provider_id,s.external_id having count(*)>1) d',s,s) INTO n;
  RAISE NOTICE 'IOT004_PREFLIGHT ambiguous_iotlab_address_groups=%',n;
 END IF;
 IF to_regclass(format('%I.source_assignment',s)) IS NOT NULL THEN
  EXECUTE format('select count(*) from %I.source_assignment a join %I.iotlab_stream_mapping m on m.source_stream_id=a.source_stream_id where a.effective_to is null and (m.zone_id is distinct from a.zone_id or m.sensor_type is distinct from a.sensor_type or m.expected_unit is distinct from a.expected_unit or m.expected_sensor_id::text is distinct from a.expected_external_sensor_id)',s,s) INTO n;
  RAISE NOTICE 'IOT004_PREFLIGHT active_projection_drift=%',n;
  EXECUTE format('select count(*) from %I.source_assignment a join %I.source_stream s on s.id=a.source_stream_id join %I.source_provider p on p.id=s.provider_id where p.adapter_kind=''IOTLAB_HTTP'' and a.effective_to is null and a.expected_external_sensor_id is not null and not (case when a.expected_external_sensor_id ~ ''^[1-9][0-9]{0,18}$'' then a.expected_external_sensor_id::numeric<=9223372036854775807 else false end)',s,s,s) INTO n;
  RAISE NOTICE 'IOT004_PREFLIGHT active_invalid_iotlab_expected_ids=%',n;
 END IF;
 IF to_regclass(format('%I.iotlab_stream_mapping',s)) IS NOT NULL THEN
  EXECUTE format('select count(*) from %I.iotlab_stream_mapping where (pending_from is null)<>(pending_to is null) or pending_from>pending_to or pending_to>pending_end',s) INTO n;
  RAISE NOTICE 'IOT004_PREFLIGHT inconsistent_pending_windows=%',n;
  IF to_regclass(format('%I.zone',s)) IS NOT NULL THEN
   EXECUTE format('select count(*) from %I.iotlab_stream_mapping m left join %I.zone z on z.id=m.zone_id where z.id is null',s,s) INTO n;
   RAISE NOTICE 'IOT004_PREFLIGHT orphan_mapping_zones=%',n;
  END IF;
 END IF;
END $$;

-- Do not expose pg_stat_activity.query, client addresses, connection URLs or observation payloads.
SELECT pid,usename,state,clock_timestamp()-xact_start AS transaction_age,wait_event_type,wait_event,
 pg_blocking_pids(pid) AS blocking_pids FROM pg_stat_activity
 WHERE datname=current_database() AND pid<>pg_backend_pid() AND xact_start<clock_timestamp()-interval '30 seconds'
 ORDER BY xact_start LIMIT 25;
SELECT l.pid,c.relname,l.mode,l.granted FROM pg_locks l JOIN pg_class c ON c.oid=l.relation
 JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=current_setting('duricare.preflight_schema')
 AND l.pid<>pg_backend_pid() ORDER BY l.granted,l.pid,c.relname LIMIT 50;
ROLLBACK;
