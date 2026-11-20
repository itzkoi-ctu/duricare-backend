-- FARM-VIS-001 explicit additive expansion; never wire into automatic SQL init.
-- Replace __SCHEMA__ only after validating the operator-chosen SQL identifier.
BEGIN;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='30s';
SET LOCAL search_path=__SCHEMA__,pg_catalog;
DO $$ BEGIN
 IF to_regclass('__SCHEMA__.farm') IS NULL OR to_regclass('__SCHEMA__.app_user') IS NULL
 THEN RAISE EXCEPTION 'FARM_VIS_PREREQUISITES_MISSING'; END IF;
 IF (SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.farm'::regclass)<>(SELECT oid FROM pg_roles WHERE rolname=current_user)
 OR (SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.app_user'::regclass)<>(SELECT oid FROM pg_roles WHERE rolname=current_user)
 THEN RAISE EXCEPTION 'FARM_VIS_OWNER_MISMATCH'; END IF;
 IF to_regclass('__SCHEMA__.farm_visual_layout') IS NOT NULL OR to_regclass('__SCHEMA__.farm_visual_layout_operation') IS NOT NULL
 THEN RAISE EXCEPTION 'FARM_VIS_ALREADY_PRESENT_REVIEW_CATALOG'; END IF;
END $$;

CREATE FUNCTION fv_items_valid(items jsonb) RETURNS boolean LANGUAGE plpgsql IMMUTABLE STRICT SET search_path=pg_catalog AS $$
DECLARE item jsonb; key text; value numeric; seen bigint[]='{}'; zid bigint;
BEGIN
 IF jsonb_typeof(items)<>'array' THEN RETURN false; END IF;
 IF jsonb_array_length(items)>200 OR octet_length(items::text)>65536 THEN RETURN false; END IF;
 FOR item IN SELECT * FROM jsonb_array_elements(items) LOOP
  IF jsonb_typeof(item)<>'object' OR (SELECT count(*) FROM jsonb_object_keys(item))<>6
     OR NOT (item ?& ARRAY['zoneId','x','y','width','height','zIndex']) THEN RETURN false; END IF;
  FOREACH key IN ARRAY ARRAY['zoneId','x','y','width','height','zIndex'] LOOP
   IF jsonb_typeof(item->key)<>'number' OR (item->>key)!~'^(0|[1-9][0-9]*)$' THEN RETURN false; END IF;
   value=(item->>key)::numeric;
   IF key='zoneId' THEN
    IF value<1 OR value>9223372036854775807 THEN RETURN false; END IF;
   ELSIF key IN ('width','height') THEN
    IF value<1 OR value>10000 THEN RETURN false; END IF;
   ELSIF key='zIndex' THEN
    IF value<0 OR value>199 THEN RETURN false; END IF;
   ELSE
    IF value<0 OR value>9999 THEN RETURN false; END IF;
   END IF;
  END LOOP;
  zid=(item->>'zoneId')::bigint;
  IF zid=ANY(seen) THEN RETURN false; END IF;
  seen=array_append(seen,zid);
  IF (item->>'x')::integer+(item->>'width')::integer>10000 OR (item->>'y')::integer+(item->>'height')::integer>10000 THEN RETURN false; END IF;
 END LOOP;
 RETURN true;
END $$;

CREATE TABLE farm_visual_layout (
 farm_id bigint PRIMARY KEY REFERENCES farm(id) ON DELETE CASCADE,
 version bigint NOT NULL CHECK(version>0),items jsonb NOT NULL,
 updated_at timestamptz NOT NULL,updated_by bigint NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
 last_operation_id uuid NOT NULL,
 CONSTRAINT fv_head_items_bound CHECK(__SCHEMA__.fv_items_valid(items)),
 CONSTRAINT fv_head_farm_version UNIQUE(farm_id,version)
);
CREATE TABLE farm_visual_layout_operation (
 farm_id bigint NOT NULL REFERENCES farm_visual_layout(farm_id) ON DELETE CASCADE,
 operation_id uuid NOT NULL,actor_id bigint NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
 request_sha256 varchar(64) NOT NULL CHECK(request_sha256~'^[0-9a-f]{64}$'),
 applied_version bigint NOT NULL CHECK(applied_version>0),applied_at timestamptz NOT NULL,applied_items jsonb NOT NULL,
 CONSTRAINT fv_operation_pk PRIMARY KEY(farm_id,operation_id),
 CONSTRAINT fv_operation_version_unique UNIQUE(farm_id,applied_version),
 CONSTRAINT fv_operation_items_bound CHECK(__SCHEMA__.fv_items_valid(applied_items))
);
ALTER TABLE farm_visual_layout ADD CONSTRAINT fv_head_receipt_fk FOREIGN KEY(farm_id,last_operation_id)
 REFERENCES farm_visual_layout_operation(farm_id,operation_id) DEFERRABLE INITIALLY DEFERRED;

CREATE FUNCTION fv_head_step() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$
DECLARE present boolean;
BEGIN
 IF TG_OP='TRUNCATE' THEN RAISE EXCEPTION 'FV_HEAD_RESET_FORBIDDEN' USING ERRCODE='23514'; END IF;
 IF TG_OP='DELETE' THEN
  EXECUTE format('SELECT EXISTS(SELECT 1 FROM %I.farm WHERE id=$1)',TG_TABLE_SCHEMA) INTO present USING OLD.farm_id;
  IF present THEN RAISE EXCEPTION 'FV_HEAD_RESET_FORBIDDEN' USING ERRCODE='23514'; END IF;
  RETURN OLD;
 END IF;
 IF TG_OP='INSERT' THEN
  IF NEW.version<>1 THEN RAISE EXCEPTION 'FV_HEAD_INITIAL_VERSION' USING ERRCODE='23514'; END IF;
 ELSE
  IF OLD.version=9223372036854775807 THEN RAISE EXCEPTION 'FV_VERSION_EXHAUSTED' USING ERRCODE='23514'; END IF;
  IF NEW.farm_id<>OLD.farm_id OR NEW.version<>OLD.version+1 THEN RAISE EXCEPTION 'FV_HEAD_VERSION_STEP' USING ERRCODE='23514'; END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE FUNCTION fv_receipt_immutable() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$
DECLARE present boolean;
BEGIN
 IF TG_OP='TRUNCATE' OR TG_OP='UPDATE' THEN RAISE EXCEPTION 'FV_RECEIPT_IMMUTABLE' USING ERRCODE='23514'; END IF;
 EXECUTE format('SELECT EXISTS(SELECT 1 FROM %I.farm WHERE id=$1)',TG_TABLE_SCHEMA) INTO present USING OLD.farm_id;
 IF present THEN RAISE EXCEPTION 'FV_RECEIPT_IMMUTABLE' USING ERRCODE='23514'; END IF;
 RETURN OLD;
END $$;
CREATE FUNCTION fv_commit_pair() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$
DECLARE h record; o record; present boolean;
BEGIN
 EXECUTE format('SELECT EXISTS(SELECT 1 FROM %I.farm WHERE id=$1)',TG_TABLE_SCHEMA) INTO present USING NEW.farm_id;
 IF NOT present THEN RETURN NEW; END IF;
 EXECUTE format('SELECT * FROM %I.farm_visual_layout WHERE farm_id=$1',TG_TABLE_SCHEMA) INTO h USING NEW.farm_id;
 IF h.version IS NULL THEN RAISE EXCEPTION 'FV_PAIR_MISSING' USING ERRCODE='23514'; END IF;
 EXECUTE format('SELECT * FROM %I.farm_visual_layout_operation WHERE farm_id=$1 AND operation_id=$2',TG_TABLE_SCHEMA) INTO o USING NEW.farm_id,h.last_operation_id;
 IF o.applied_version IS NULL OR ROW(h.version,h.updated_by,h.updated_at,h.items)
 IS DISTINCT FROM ROW(o.applied_version,o.actor_id,o.applied_at,o.applied_items)
 THEN RAISE EXCEPTION 'FV_PAIR_MISMATCH' USING ERRCODE='23514'; END IF;
 IF TG_TABLE_NAME='farm_visual_layout_operation' THEN
  IF NEW.operation_id<>h.last_operation_id THEN RAISE EXCEPTION 'FV_ORPHAN_RECEIPT' USING ERRCODE='23514'; END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER fv_head_step_rows BEFORE INSERT OR UPDATE OR DELETE ON farm_visual_layout FOR EACH ROW EXECUTE FUNCTION fv_head_step();
CREATE TRIGGER fv_head_no_truncate BEFORE TRUNCATE ON farm_visual_layout FOR EACH STATEMENT EXECUTE FUNCTION fv_head_step();
CREATE TRIGGER fv_receipt_immutable_rows BEFORE UPDATE OR DELETE ON farm_visual_layout_operation FOR EACH ROW EXECUTE FUNCTION fv_receipt_immutable();
CREATE TRIGGER fv_receipt_no_truncate BEFORE TRUNCATE ON farm_visual_layout_operation FOR EACH STATEMENT EXECUTE FUNCTION fv_receipt_immutable();
CREATE CONSTRAINT TRIGGER fv_head_pair AFTER INSERT OR UPDATE ON farm_visual_layout DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fv_commit_pair();
CREATE CONSTRAINT TRIGGER fv_operation_pair AFTER INSERT ON farm_visual_layout_operation DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fv_commit_pair();

ALTER TABLE farm_visual_layout ENABLE ROW LEVEL SECURITY;
ALTER TABLE farm_visual_layout_operation ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON farm_visual_layout,farm_visual_layout_operation FROM PUBLIC;
REVOKE ALL ON FUNCTION fv_items_valid(jsonb),fv_head_step(),fv_receipt_immutable(),fv_commit_pair() FROM PUBLIC;
DO $$ DECLARE role_name text; tab text; col text;
BEGIN
 FOREACH role_name IN ARRAY ARRAY['anon','authenticated'] LOOP
  IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname=role_name) THEN
   FOREACH tab IN ARRAY ARRAY['farm_visual_layout','farm_visual_layout_operation'] LOOP
    EXECUTE format('REVOKE ALL ON %I.%I FROM %I','__SCHEMA__',tab,role_name);
    FOR col IN SELECT attname FROM pg_attribute WHERE attrelid=format('%I.%I','__SCHEMA__',tab)::regclass AND attnum>0 AND NOT attisdropped LOOP
     EXECUTE format('REVOKE ALL (%I) ON %I.%I FROM %I',col,'__SCHEMA__',tab,role_name);
    END LOOP;
   END LOOP;
   EXECUTE format('REVOKE ALL ON FUNCTION __SCHEMA__.fv_items_valid(jsonb),__SCHEMA__.fv_head_step(),__SCHEMA__.fv_receipt_immutable(),__SCHEMA__.fv_commit_pair() FROM %I',role_name);
  END IF;
 END LOOP;
END $$;
COMMIT;
