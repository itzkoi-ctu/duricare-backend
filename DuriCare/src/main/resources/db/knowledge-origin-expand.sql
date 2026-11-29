-- RAG-ORIGIN-001. Explicit owner-run expansion after writer quiescence.
-- Substitute a validated schema identifier. Execute only on an approved target.
BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='30s';
DO $precheck$
BEGIN
 IF '__SCHEMA__' !~ '^[a-z_][a-z0-9_]{0,62}$' THEN RAISE EXCEPTION 'origin_invalid_schema'; END IF;
 IF EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname LIKE 'knowledge_%origin%')
 THEN RAISE EXCEPTION 'origin_expansion_already_present'; END IF;
 IF (SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass)<>(SELECT oid FROM pg_roles WHERE rolname=current_user)
 THEN RAISE EXCEPTION 'origin_owner_required'; END IF;
END $precheck$;
LOCK TABLE __SCHEMA__.knowledge_source, __SCHEMA__.knowledge_source_revision,
 __SCHEMA__.knowledge_review_decision, __SCHEMA__.knowledge_publication IN SHARE ROW EXCLUSIVE MODE;
CREATE TABLE __SCHEMA__.knowledge_revision_origin(
 revision_id uuid PRIMARY KEY REFERENCES __SCHEMA__.knowledge_source_revision(id),
 draft_save_sequence bigint NOT NULL CHECK(draft_save_sequence>=0),
 metadata_hash text NOT NULL CHECK(metadata_hash~'^[a-f0-9]{64}$'),
 public_origin jsonb NOT NULL, origin_hash text CHECK(origin_hash~'^[a-f0-9]{64}$'),
 declaration jsonb NOT NULL, updated_at timestamptz NOT NULL
);
CREATE TABLE __SCHEMA__.knowledge_decision_origin(
 decision_id uuid PRIMARY KEY REFERENCES __SCHEMA__.knowledge_review_decision(id),
 revision_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_source_revision(id),
 origin_hash text NOT NULL CHECK(origin_hash~'^[a-f0-9]{64}$'),
 checked_origin boolean NOT NULL CHECK(checked_origin), reviewed_at timestamptz NOT NULL
);
CREATE INDEX korg_decision_revision ON __SCHEMA__.knowledge_decision_origin(revision_id);
CREATE TABLE __SCHEMA__.knowledge_publication_origin(
 publication_id uuid PRIMARY KEY REFERENCES __SCHEMA__.knowledge_publication(id),
 revision_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_source_revision(id),
 decision_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_review_decision(id),
 manifest_hash text NOT NULL CHECK(manifest_hash~'^[a-f0-9]{64}$'),
 public_origin jsonb NOT NULL, origin_hash text NOT NULL CHECK(origin_hash~'^[a-f0-9]{64}$'),
 created_at timestamptz NOT NULL
);
CREATE INDEX korg_publication_revision ON __SCHEMA__.knowledge_publication_origin(revision_id);
CREATE TABLE __SCHEMA__.knowledge_origin_legacy_publication(
 publication_id uuid PRIMARY KEY REFERENCES __SCHEMA__.knowledge_publication(id),
 manifest_hash text NOT NULL CHECK(manifest_hash~'^[a-f0-9]{64}$')
);
INSERT INTO __SCHEMA__.knowledge_origin_legacy_publication SELECT id,manifest_hash FROM __SCHEMA__.knowledge_publication;

CREATE FUNCTION __SCHEMA__.korg_public_hash(v jsonb) RETURNS text LANGUAGE sql IMMUTABLE SET search_path=pg_catalog AS $body$
 SELECT encode(sha256(convert_to('{"originClass":'||(v->'originClass')::text||',"authorState":'||(v->'authorState')::text||',"publicAuthorName":'||(v->'publicAuthorName')::text||'}','UTF8')),'hex')
$body$;

CREATE FUNCTION __SCHEMA__.korg_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $body$
DECLARE r record; d record; p record; o record; v jsonb; decl jsonb; expert bigint; field_name text;
BEGIN
 IF TG_OP='TRUNCATE' THEN RAISE EXCEPTION 'origin_truncate_forbidden' USING ERRCODE='23514'; END IF;
 IF TG_TABLE_NAME='knowledge_origin_legacy_publication' THEN RAISE EXCEPTION 'origin_legacy_inventory_frozen' USING ERRCODE='23514'; END IF;
 IF TG_TABLE_NAME<>'knowledge_revision_origin' AND TG_OP<>'INSERT' THEN RAISE EXCEPTION 'origin_snapshot_immutable' USING ERRCODE='23514'; END IF;
 IF TG_TABLE_NAME='knowledge_revision_origin' THEN
  SELECT * INTO r FROM __SCHEMA__.knowledge_source_revision WHERE id=coalesce(NEW.revision_id,OLD.revision_id) FOR UPDATE;
  IF r.status<>'DRAFT' THEN RAISE EXCEPTION 'origin_draft_only' USING ERRCODE='23514'; END IF;
  IF TG_OP='DELETE' THEN RETURN OLD; END IF;
  v:=NEW.public_origin; decl:=NEW.declaration;
  IF NEW.draft_save_sequence<>r.draft_save_sequence OR NEW.metadata_hash<>encode(sha256(convert_to(r.metadata::text,'UTF8')),'hex')
  THEN RAISE EXCEPTION 'origin_stale_binding' USING ERRCODE='23514'; END IF;
  IF jsonb_typeof(decl)<>'object' OR (SELECT count(*) FROM jsonb_object_keys(decl))<>8 OR NOT decl ?& ARRAY['originClass','authorState','publicAuthorName','declarationConfirmed','displayAuthorized','authorshipEvidence','displayAuthorizationEvidence','originalExpertUserId']
  THEN RAISE EXCEPTION 'origin_declaration_shape' USING ERRCODE='23514'; END IF;
  FOREACH field_name IN ARRAY ARRAY['originClass','authorState','publicAuthorName','authorshipEvidence','displayAuthorizationEvidence'] LOOP
   IF decl->field_name<>'null'::jsonb AND jsonb_typeof(decl->field_name)<>'string'
   THEN RAISE EXCEPTION 'origin_declaration_type' USING ERRCODE='23514'; END IF;
  END LOOP;
  IF decl->>'publicAuthorName' IS NOT NULL AND ((decl->>'publicAuthorName')<>normalize(btrim(decl->>'publicAuthorName'),NFC)
    OR (decl->>'publicAuthorName')~'[[:cntrl:]]')
   THEN RAISE EXCEPTION 'origin_public_name_invalid' USING ERRCODE='23514'; END IF;
  IF decl->>'authorState' IN ('UNKNOWN','WITHHELD') AND (decl->>'publicAuthorName' IS NOT NULL OR decl->'displayAuthorized'='true'::jsonb)
   THEN RAISE EXCEPTION 'origin_display_permission_mismatch' USING ERRCODE='23514'; END IF;
  IF (decl->>'publicAuthorName' IS NOT NULL AND length(decl->>'publicAuthorName')>300)
   OR length(coalesce(decl->>'authorshipEvidence',''))>2000 OR length(coalesce(decl->>'displayAuthorizationEvidence',''))>2000
   OR (decl->'declarationConfirmed'<>'null'::jsonb AND jsonb_typeof(decl->'declarationConfirmed')<>'boolean')
   OR (decl->'displayAuthorized'<>'null'::jsonb AND jsonb_typeof(decl->'displayAuthorized')<>'boolean')
  THEN RAISE EXCEPTION 'origin_declaration_values' USING ERRCODE='23514'; END IF;
  IF v IS DISTINCT FROM jsonb_build_object('originClass',coalesce(decl->>'originClass','UNDETERMINED'),'authorState',coalesce(decl->>'authorState','UNKNOWN'),'publicAuthorName',CASE WHEN decl->>'authorState'='NAMED' THEN decl->>'publicAuthorName' ELSE NULL END)
  THEN RAISE EXCEPTION 'origin_projection_mismatch' USING ERRCODE='23514'; END IF;
  IF decl->>'originalExpertUserId' IS NOT NULL THEN
   IF jsonb_typeof(decl->'originalExpertUserId')<>'number' OR decl->>'originalExpertUserId' !~ '^[1-9][0-9]*$'
   THEN RAISE EXCEPTION 'origin_expert_id_invalid' USING ERRCODE='23514'; END IF;
   expert:=(decl->>'originalExpertUserId')::bigint;
   IF decl->'declarationConfirmed'='true'::jsonb AND NOT EXISTS(SELECT FROM __SCHEMA__.app_user u JOIN __SCHEMA__.expert_profile e ON e.user_id=u.id WHERE u.id=expert AND u.enabled AND u.role='EXPERT' AND u.farm_id IS NULL AND e.verification_status='VERIFIED')
   THEN RAISE EXCEPTION 'origin_expert_not_verified' USING ERRCODE='23514'; END IF;
  END IF;
  IF (decl->>'originClass' IS NULL OR decl->>'authorState' IS NULL OR (decl->>'authorState'='NAMED' AND decl->>'publicAuthorName' IS NULL)) THEN
   IF NEW.origin_hash IS NOT NULL THEN RAISE EXCEPTION 'origin_incomplete_hash' USING ERRCODE='23514'; END IF;
  ELSIF NEW.origin_hash IS DISTINCT FROM __SCHEMA__.korg_public_hash(v) THEN RAISE EXCEPTION 'origin_hash_mismatch' USING ERRCODE='23514'; END IF;
 ELSIF TG_TABLE_NAME='knowledge_decision_origin' THEN
  SELECT * INTO d FROM __SCHEMA__.knowledge_review_decision WHERE id=NEW.decision_id;
  SELECT * INTO o FROM __SCHEMA__.knowledge_revision_origin WHERE revision_id=NEW.revision_id;
  IF d.revision_id IS DISTINCT FROM NEW.revision_id OR d.outcome<>'APPROVED' OR o.origin_hash IS DISTINCT FROM NEW.origin_hash OR (o.declaration->>'originalExpertUserId')::bigint=d.reviewer_user_id
  THEN RAISE EXCEPTION 'origin_decision_mismatch' USING ERRCODE='23514'; END IF;
 ELSIF TG_TABLE_NAME='knowledge_publication_origin' THEN
  SELECT * INTO p FROM __SCHEMA__.knowledge_publication WHERE id=NEW.publication_id;
  SELECT * INTO o FROM __SCHEMA__.knowledge_revision_origin WHERE revision_id=NEW.revision_id;
  IF p.revision_id IS DISTINCT FROM NEW.revision_id OR p.decision_id IS DISTINCT FROM NEW.decision_id OR p.manifest_hash IS DISTINCT FROM NEW.manifest_hash
   OR o.public_origin IS DISTINCT FROM NEW.public_origin OR o.origin_hash IS DISTINCT FROM NEW.origin_hash
   OR NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_decision_origin WHERE decision_id=NEW.decision_id AND revision_id=NEW.revision_id AND origin_hash=NEW.origin_hash)
  THEN RAISE EXCEPTION 'origin_publication_mismatch' USING ERRCODE='23514'; END IF;
  v:=NEW.public_origin;
 END IF;
 IF v IS NOT NULL AND (jsonb_typeof(v)<>'object' OR (SELECT count(*) FROM jsonb_object_keys(v))<>3 OR NOT v ?& ARRAY['originClass','authorState','publicAuthorName']
  OR v->>'originClass' NOT IN ('EXPERT_AUTHORED','EXTERNAL_REFERENCE','UNDETERMINED') OR v->>'authorState' NOT IN ('NAMED','UNKNOWN','WITHHELD')
  OR (v->>'authorState'<>'NAMED' AND v->>'publicAuthorName' IS NOT NULL))
 THEN RAISE EXCEPTION 'origin_public_shape' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $body$;

CREATE FUNCTION __SCHEMA__.korg_required() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $body$
DECLARE o record;
BEGIN
 IF TG_TABLE_NAME='knowledge_source_revision' THEN
  IF NEW.status IN ('SUBMITTED','IN_REVIEW','APPROVED') THEN
  SELECT * INTO o FROM __SCHEMA__.knowledge_revision_origin WHERE revision_id=NEW.id;
  IF NOT FOUND OR o.draft_save_sequence<>NEW.draft_save_sequence OR o.metadata_hash<>encode(sha256(convert_to(NEW.metadata::text,'UTF8')),'hex')
   OR o.public_origin->>'originClass' NOT IN ('EXPERT_AUTHORED','EXTERNAL_REFERENCE') OR o.declaration->'declarationConfirmed' IS DISTINCT FROM 'true'::jsonb
   OR nullif(btrim(o.declaration->>'authorshipEvidence'),'') IS NULL OR o.origin_hash IS DISTINCT FROM __SCHEMA__.korg_public_hash(o.public_origin)
   OR (o.public_origin->>'authorState'<>'NAMED' AND o.declaration->'displayAuthorized' IS DISTINCT FROM 'false'::jsonb)
   OR (o.public_origin->>'authorState'='NAMED' AND (nullif(btrim(o.public_origin->>'publicAuthorName'),'') IS NULL OR o.declaration->'displayAuthorized' IS DISTINCT FROM 'true'::jsonb OR nullif(btrim(o.declaration->>'displayAuthorizationEvidence'),'') IS NULL))
  THEN RAISE EXCEPTION 'origin_submission_required' USING ERRCODE='23514'; END IF;
  END IF;
 ELSIF TG_TABLE_NAME='knowledge_review_decision' THEN
  IF NEW.outcome='APPROVED' THEN
   IF NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_decision_origin WHERE decision_id=NEW.id AND revision_id=NEW.revision_id) THEN RAISE EXCEPTION 'origin_review_required' USING ERRCODE='23514'; END IF;
  END IF;
 ELSIF TG_TABLE_NAME='knowledge_publication' THEN
  IF NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_origin WHERE publication_id=NEW.id AND manifest_hash=NEW.manifest_hash)
   AND NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_origin_legacy_publication WHERE publication_id=NEW.id AND manifest_hash=NEW.manifest_hash)
  THEN RAISE EXCEPTION 'origin_publication_required' USING ERRCODE='23514'; END IF;
 END IF;
 RETURN NULL;
END $body$;

CREATE TRIGGER korg_revision_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_revision_origin FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.korg_guard();
CREATE TRIGGER korg_decision_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_decision_origin FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.korg_guard();
CREATE TRIGGER korg_publication_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_publication_origin FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.korg_guard();
CREATE TRIGGER korg_legacy_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_origin_legacy_publication FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.korg_guard();
CREATE CONSTRAINT TRIGGER korg_revision_required AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_source_revision DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.korg_required();
CREATE CONSTRAINT TRIGGER korg_decision_required AFTER INSERT ON __SCHEMA__.knowledge_review_decision DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.korg_required();
CREATE CONSTRAINT TRIGGER korg_publication_required AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.korg_required();

DO $privacy$
DECLARE t text; role_name text; f text;
BEGIN
 FOREACH t IN ARRAY ARRAY['knowledge_revision_origin','knowledge_decision_origin','knowledge_publication_origin','knowledge_origin_legacy_publication'] LOOP
  EXECUTE format('CREATE TRIGGER korg_no_truncate BEFORE TRUNCATE ON __SCHEMA__.%I FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.korg_guard()',t);
  EXECUTE format('ALTER TABLE __SCHEMA__.%I ENABLE ROW LEVEL SECURITY',t);
  EXECUTE format('REVOKE ALL ON __SCHEMA__.%I FROM PUBLIC',t);
  -- Revoke only grants on these newly created private tables, including custom
  -- default-privilege grantees. Never change global/default privileges.
  FOR role_name IN
   SELECT DISTINCT r.rolname FROM pg_class c
   CROSS JOIN LATERAL aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) a
   JOIN pg_roles r ON r.oid=a.grantee
   WHERE c.oid=to_regclass('__SCHEMA__.'||t) AND a.grantee<>c.relowner
  LOOP EXECUTE format('REVOKE ALL ON __SCHEMA__.%I FROM %I',t,role_name); END LOOP;
 END LOOP;
 FOREACH f IN ARRAY ARRAY['korg_public_hash(jsonb)','korg_guard()','korg_required()'] LOOP
  EXECUTE 'REVOKE ALL ON FUNCTION __SCHEMA__.'||f||' FROM PUBLIC';
  FOR role_name IN
   SELECT DISTINCT r.rolname FROM pg_proc p
   CROSS JOIN LATERAL aclexplode(coalesce(p.proacl,acldefault('f',p.proowner))) a
   JOIN pg_roles r ON r.oid=a.grantee
   WHERE p.oid=to_regprocedure('__SCHEMA__.'||f) AND a.grantee<>p.proowner
  LOOP EXECUTE 'REVOKE ALL ON FUNCTION __SCHEMA__.'||f||' FROM '||quote_ident(role_name); END LOOP;
 END LOOP;
END $privacy$;
COMMIT;
