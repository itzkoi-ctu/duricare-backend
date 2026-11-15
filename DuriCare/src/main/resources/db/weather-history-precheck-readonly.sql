-- REVIEW TEMPLATE ONLY. Bind exact approved lower-case schema/role identifiers.
-- No migration, repair, grants or provider calls. Run against a separately approved target.
BEGIN READ ONLY;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='2s';
DO $$
DECLARE farm_oid oid; owner_oid oid; runtime_oid oid;
BEGIN
    IF current_setting('server_version_num')::int/10000 <> 17 THEN
        RAISE EXCEPTION 'wx_precheck_unsupported_postgres_major';
    END IF;
    farm_oid:=to_regclass('__SCHEMA__.farm');
    SELECT oid INTO owner_oid FROM pg_roles WHERE rolname='__OWNER__';
    SELECT oid INTO runtime_oid FROM pg_roles WHERE rolname='__RUNTIME__';
    IF farm_oid IS NULL OR owner_oid IS NULL OR runtime_oid IS NULL OR owner_oid=runtime_oid THEN
        RAISE EXCEPTION 'wx_precheck_identity_not_verified';
    END IF;
    IF NOT EXISTS(SELECT 1 FROM pg_class WHERE oid=farm_oid AND relkind='r' AND relowner=owner_oid) THEN
        RAISE EXCEPTION 'wx_precheck_farm_owner_or_type';
    END IF;
    IF (SELECT count(*) FROM pg_attribute WHERE attrelid=farm_oid AND NOT attisdropped AND
        ((attname='id' AND atttypid='int8'::regtype) OR
         (attname IN ('latitude','longitude') AND atttypid='float8'::regtype))) <> 3 THEN
        RAISE EXCEPTION 'wx_precheck_farm_columns';
    END IF;
    IF EXISTS(SELECT 1 FROM pg_attribute WHERE attrelid=farm_oid AND attname='weather_location_revision' AND NOT attisdropped)
       OR EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname LIKE 'wx\_%' ESCAPE '\')
       OR EXISTS(SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname LIKE 'wx\_%' ESCAPE '\')
       OR EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid=farm_oid AND tgname='wx_farm_revision_guard') THEN
        RAISE EXCEPTION 'wx_precheck_preexisting_weather_objects';
    END IF;
    IF EXISTS(SELECT 1 FROM pg_roles WHERE oid=runtime_oid AND (rolsuper OR rolbypassrls OR rolcreaterole))
       OR has_schema_privilege(runtime_oid,'__SCHEMA__','CREATE') OR pg_has_role(runtime_oid,owner_oid,'MEMBER') THEN
        RAISE EXCEPTION 'wx_precheck_unsafe_runtime_role';
    END IF;
END;
$$;
ROLLBACK;
