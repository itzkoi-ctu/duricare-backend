-- GOV-002 read-only diagnostic. No migration, repair, provider call or row export.
-- Bind duricare.gov002_schema on this same connection before running the whole file.
BEGIN READ ONLY;
SET LOCAL statement_timeout='5s';
SET LOCAL lock_timeout='1s';
SET LOCAL idle_in_transaction_session_timeout='30s';
SET LOCAL search_path=pg_catalog;
DO $target$
DECLARE s text:=current_setting('duricare.gov002_schema',true);
BEGIN
 IF s IS NULL OR s !~ '^[a-z_][a-z0-9_]{0,62}$' OR to_regnamespace(s) IS NULL THEN RAISE EXCEPTION 'GOV002 invalid or missing diagnostic schema'; END IF;
END $target$;
SELECT current_database() AS database,current_user AS execution_role,current_setting('server_version') AS engine_version,
 current_setting('duricare.gov002_schema') AS target_schema,current_setting('transaction_read_only') AS read_only;
SELECT expected.name,c.relkind,c.relrowsecurity,c.relforcerowsecurity,pg_get_userbyid(c.relowner) AS owner,
 c.reltuples AS estimated_rows,CASE WHEN c.oid IS NOT NULL THEN pg_total_relation_size(c.oid) END AS bytes
FROM unnest(ARRAY['app_user','expert_profile','expert_status_audit','knowledge_source','knowledge_source_revision','knowledge_chunk_revision','knowledge_audit_event','knowledge_review_assignment','knowledge_review_decision']) expected(name)
LEFT JOIN pg_class c ON c.oid=to_regclass(format('%I.%I',current_setting('duricare.gov002_schema'),expected.name)) ORDER BY expected.name;
SELECT c.relname,a.attname,format_type(a.atttypid,a.atttypmod) AS column_type,a.attnotnull,a.attidentity,a.attgenerated
FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname=current_setting('duricare.gov002_schema') AND c.relname LIKE 'knowledge_%' AND a.attnum>0 AND NOT a.attisdropped
ORDER BY c.relname,a.attnum LIMIT 150;
SELECT c.relname,x.conname,x.convalidated,pg_get_constraintdef(x.oid,false) AS definition
FROM pg_constraint x JOIN pg_class c ON c.oid=x.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname=current_setting('duricare.gov002_schema') AND c.relname LIKE 'knowledge_%' ORDER BY c.relname,x.conname LIMIT 100;
SELECT c.relname,k.relname AS index_name,pg_get_indexdef(i.indexrelid) AS definition,i.indisvalid,i.indisready,i.indislive
FROM pg_index i JOIN pg_class c ON c.oid=i.indrelid JOIN pg_class k ON k.oid=i.indexrelid JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname=current_setting('duricare.gov002_schema') AND c.relname LIKE 'knowledge_%' ORDER BY c.relname,k.relname LIMIT 100;
SELECT c.relname,t.tgname,t.tgenabled,t.tgtype,t.tgdeferrable,t.tginitdeferred,t.tgqual IS NOT NULL AS conditional,t.tgnargs,t.tgattr::text AS columns,p.proname
FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_proc p ON p.oid=t.tgfoid
WHERE n.nspname=current_setting('duricare.gov002_schema') AND c.relname LIKE 'knowledge_%' AND NOT t.tgisinternal ORDER BY c.relname,t.tgname LIMIT 50;
SELECT p.proname,p.prosecdef,p.proconfig,pg_get_userbyid(p.proowner) AS owner,p.pronargs,p.prorettype::regtype,
 md5(replace(p.prosrc,chr(13)||chr(10),chr(10))) AS body_hash
FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
WHERE n.nspname=current_setting('duricare.gov002_schema') AND p.proname LIKE 'kg%' ORDER BY p.proname LIMIT 30;
SELECT c.relname,r.rolname,r.rolsuper,pg_has_role(r.oid,c.relowner,'MEMBER') AS member_of_owner,
 has_table_privilege(r.oid,c.oid,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER,MAINTAIN') AS table_access,
 has_any_column_privilege(r.oid,c.oid,'SELECT,INSERT,UPDATE,REFERENCES') AS column_access
FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace CROSS JOIN pg_roles r
WHERE n.nspname=current_setting('duricare.gov002_schema') AND c.relname LIKE 'knowledge_%' AND c.relkind='r' AND (r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'MEMBER'))) ORDER BY c.relname,r.rolname LIMIT 30;
SELECT c.relname,has_table_privilege(current_user,c.oid,'SELECT') AS can_select,has_table_privilege(current_user,c.oid,'INSERT') AS can_insert,
 has_table_privilege(current_user,c.oid,'UPDATE') AS can_update,
 EXISTS(SELECT FROM aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) WHERE grantee=0) AS public_grant,
 (SELECT count(*) FROM pg_policy WHERE polrelid=c.oid) AS policies
FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=current_setting('duricare.gov002_schema') AND c.relkind='r' AND c.relname LIKE 'knowledge_%' ORDER BY c.relname LIMIT 20;
-- Inventory counts only; no titles, excerpts, account email, payloads or credentials.
DO $counts$
DECLARE s text:=current_setting('duricare.gov002_schema');count_value bigint;item record;
BEGIN
 FOR item IN SELECT * FROM (VALUES
  ('knowledge_source_revision','duplicate_active_revisions','SELECT count(*) FROM (SELECT source_id FROM %I.knowledge_source_revision WHERE status IN (''DRAFT'',''SUBMITTED'',''IN_REVIEW'') GROUP BY source_id HAVING count(*)>1) q'),
  ('knowledge_source_revision','invalid_submission_markers','SELECT count(*) FROM %I.knowledge_source_revision WHERE status<>''DRAFT'' AND (submitted_at IS NULL OR submitted_by IS NULL OR tier_policy_version IS DISTINCT FROM ''DURI-1B-v1'')'),
  ('knowledge_review_assignment','duplicate_active_assignments','SELECT count(*) FROM (SELECT revision_id FROM %I.knowledge_review_assignment WHERE status=''ACTIVE'' GROUP BY revision_id HAVING count(*)>1) q'),
  ('knowledge_review_assignment','assignment_rows','SELECT count(*) FROM %I.knowledge_review_assignment'),
  ('knowledge_review_decision','decision_rows','SELECT count(*) FROM %I.knowledge_review_decision')
 ) v(table_name,label,query) LOOP
  IF to_regclass(format('%I.%I',s,item.table_name)) IS NULL THEN RAISE NOTICE '%=UNKNOWN_MISSING_TABLE',item.label;
  ELSE EXECUTE format(item.query,s) INTO count_value;RAISE NOTICE '%=%',item.label,count_value;END IF;
 END LOOP;
 IF to_regclass(format('%I.knowledge_review_assignment',s)) IS NOT NULL AND to_regclass(format('%I.knowledge_review_decision',s)) IS NOT NULL THEN
  EXECUTE format('SELECT count(*) FROM %I.knowledge_review_assignment a LEFT JOIN %I.knowledge_source_revision r ON r.id=a.revision_id LEFT JOIN %I.knowledge_review_decision d ON d.assignment_id=a.id WHERE r.id IS NULL OR (a.status=''ACTIVE'' AND r.status<>''IN_REVIEW'') OR (a.status=''COMPLETED'' AND (d.id IS NULL OR r.status<>d.outcome)) OR (a.status=''CANCELLED'' AND r.status<>''WITHDRAWN'')',s,s,s) INTO count_value;
  RAISE NOTICE 'workflow_link_inconsistencies=%',count_value;
 END IF;
END $counts$;
SELECT pid,state,xact_start,wait_event_type,wait_event,pg_blocking_pids(pid) AS blockers
FROM pg_stat_activity WHERE datname=current_database() AND pid<>pg_backend_pid() AND (xact_start<clock_timestamp()-interval '30 seconds' OR cardinality(pg_blocking_pids(pid))>0)
ORDER BY xact_start NULLS LAST LIMIT 25;
-- Counts can scan large tables. Timeout, missing visibility, or a reached LIMIT is UNKNOWN/NO-GO.
ROLLBACK;
