-- POSTGRES-CATALOG-COMPAT-001. Explicit operator migration; never startup SQL.
-- Replace __SCHEMA__ with the reviewed schema. Preserves old migration resources.
BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='30s';
DO $pgcat_preflight$
DECLARE owner_id oid;
BEGIN
    SELECT relowner INTO owner_id FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source');
    IF owner_id IS NULL OR current_user<>pg_get_userbyid(owner_id) THEN RAISE EXCEPTION 'PGCAT_OWNER_REQUIRED'; END IF;
    IF NOT EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
      WHERE n.nspname='__SCHEMA__' AND p.oid=to_regprocedure('__SCHEMA__.korg_schema_problem(text)')
      AND p.proowner=owner_id AND NOT p.prosecdef AND p.prokind='f' AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
      AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u'
      AND p.prorettype='text'::regtype AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql')
      AND (SELECT count(*) FROM pg_proc other WHERE other.pronamespace=p.pronamespace AND other.proname=p.proname)=1
      AND NOT EXISTS(SELECT FROM aclexplode(coalesce(p.proacl,acldefault('f',p.proowner))) WHERE grantee<>p.proowner)
      AND md5(replace(p.prosrc,chr(13)||chr(10),chr(10))) IN (md5(replace($trusted_body$
DECLARE
    contract constant jsonb := $contract${
  "expertRoleCheck": "((((role)::text = ANY ((ARRAY['ADMIN'::character varying, 'EXPERT'::character varying])::text[])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))",
  "expertTriggers": [
    {
      "table": "app_user",
      "name": "expert_account_role_guard",
      "type": 19,
      "column": "role",
      "body": "\nBEGIN\n    IF NEW.role<>'EXPERT' AND EXISTS (SELECT FROM __SCHEMA__.expert_profile WHERE user_id=NEW.id) THEN\n        RAISE EXCEPTION 'Account with expert profile must remain EXPERT' USING ERRCODE='23514';\n    END IF;\n    RETURN NEW;\nEND "
    },
    {
      "table": "expert_profile",
      "name": "expert_profile_account_guard",
      "type": 23,
      "column": null,
      "body": "\nBEGIN\n    PERFORM 1 FROM __SCHEMA__.app_user WHERE id=NEW.user_id AND role='EXPERT' AND farm_id IS NULL FOR SHARE;\n    IF NOT FOUND THEN RAISE EXCEPTION 'Only EXPERT accounts may have a profile' USING ERRCODE='23514'; END IF;\n    IF TG_OP='UPDATE' AND NEW.user_id<>OLD.user_id THEN\n        RAISE EXCEPTION 'Expert profile ownership is immutable' USING ERRCODE='23514';\n    END IF;\n    RETURN NEW;\nEND "
    },
    {
      "table": "expert_status_audit",
      "name": "expert_audit_append_only",
      "type": 58,
      "column": null,
      "body": "\nBEGIN\n    RAISE EXCEPTION 'Expert status audit is append-only' USING ERRCODE='23514';\nEND "
    }
  ],
"columns": [
  {"type": "uuid", "table": "knowledge_audit_event", "column": "id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_audit_event", "column": "source_id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_audit_event", "column": "revision_id", "typmod": -1, "not_null": false},
  {"type": "uuid", "table": "knowledge_audit_event", "column": "assignment_id", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_audit_event", "column": "actor_user_id", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_audit_event", "column": "occurred_at", "typmod": -1, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_audit_event", "column": "action", "typmod": 36, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_audit_event", "column": "previous_status", "typmod": 36, "not_null": false},
  {"type": "character varying(32)", "table": "knowledge_audit_event", "column": "new_status", "typmod": 36, "not_null": false},
  {"type": "text", "table": "knowledge_audit_event", "column": "reason", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_audit_event", "column": "previous_version", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_audit_event", "column": "new_version", "typmod": -1, "not_null": false},
  {"type": "jsonb", "table": "knowledge_audit_event", "column": "metadata", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_chunk_revision", "column": "id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_chunk_revision", "column": "revision_id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_chunk_revision", "column": "chunk_id", "typmod": -1, "not_null": true},
  {"type": "integer", "table": "knowledge_chunk_revision", "column": "position", "typmod": -1, "not_null": true},
  {"type": "character varying(200)", "table": "knowledge_chunk_revision", "column": "title", "typmod": 204, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_chunk_revision", "column": "topic", "typmod": 36, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_chunk_revision", "column": "stage", "typmod": 36, "not_null": false},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "content", "typmod": -1, "not_null": true},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "original_excerpt", "typmod": -1, "not_null": true},
  {"type": "character varying(500)", "table": "knowledge_chunk_revision", "column": "locator", "typmod": 504, "not_null": true},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "applicability_notes", "typmod": -1, "not_null": false},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "measurement_notes", "typmod": -1, "not_null": false},
  {"type": "uuid", "table": "knowledge_source", "column": "id", "typmod": -1, "not_null": true},
  {"type": "bigint", "table": "knowledge_source", "column": "owner_user_id", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source", "column": "created_at", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source", "column": "updated_at", "typmod": -1, "not_null": true},
  {"type": "bigint", "table": "knowledge_source", "column": "version", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_source", "column": "latest_revision_id", "typmod": -1, "not_null": false},
  {"type": "uuid", "table": "knowledge_source_revision", "column": "id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_source_revision", "column": "source_id", "typmod": -1, "not_null": true},
  {"type": "integer", "table": "knowledge_source_revision", "column": "revision_number", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_source_revision", "column": "base_revision_id", "typmod": -1, "not_null": false},
  {"type": "character varying(32)", "table": "knowledge_source_revision", "column": "status", "typmod": 36, "not_null": true},
  {"type": "bigint", "table": "knowledge_source_revision", "column": "version", "typmod": -1, "not_null": true},
  {"type": "jsonb", "table": "knowledge_source_revision", "column": "metadata", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "created_at", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "updated_at", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "submitted_at", "typmod": -1, "not_null": false},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "closed_at", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_source_revision", "column": "submitted_by", "typmod": -1, "not_null": false},
  {"type": "text", "table": "knowledge_source_revision", "column": "withdrawal_reason", "typmod": -1, "not_null": false},
  {"type": "character varying(255)", "table": "knowledge_source_revision", "column": "tier_policy_version", "typmod": 259, "not_null": false},
  {"type": "bigint", "table": "knowledge_source_revision", "column": "draft_save_sequence", "typmod": -1, "not_null": true}
],
"requiredConstraints": [
  {"name": "kg_audit_actor_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (actor_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"name": "kg_audit_metadata_object", "type": "c", "table": "knowledge_audit_event", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"name": "kg_audit_revision_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"name": "kg_audit_source_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"name": "kg_chunk_revision_fk", "type": "f", "table": "knowledge_chunk_revision", "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"},
  {"name": "kg_chunk_values", "type": "c", "table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))"},
  {"name": "kg_latest_same_source_fk", "type": "f", "table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id, id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id) DEFERRABLE INITIALLY DEFERRED"},
  {"name": "kg_owner_fk", "type": "f", "table": "knowledge_source", "definition": "FOREIGN KEY (owner_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"name": "kg_source_version", "type": "c", "table": "knowledge_source", "definition": "CHECK (version >= 0)"},
  {"name": "kg_base_same_source_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (base_revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"name": "kg_metadata_object", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"name": "kg_revision_numbers", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1 AND version >= 0 AND draft_save_sequence >= 0)"},
  {"name": "kg_revision_source_unique", "type": "u", "table": "knowledge_source_revision", "definition": "UNIQUE (id, source_id)"},
  {"name": "kg_revision_status", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"name": "kg_source_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"name": "kg_submitter_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (submitted_by) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_audit_event", "name": "kg_audit_previous_status", "type": "c", "definition": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "name": "kg_audit_new_status", "type": "c", "definition": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "name": "kg_audit_action", "type": "c", "definition": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))"}
],
"allowedConstraints": [
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (actor_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_audit_event", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"table": "knowledge_audit_event", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_chunk_revision", "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))"},
  {"table": "knowledge_chunk_revision", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20)"},
  {"table": "knowledge_chunk_revision", "definition": "UNIQUE (revision_id, chunk_id)"},
  {"table": "knowledge_chunk_revision", "definition": "UNIQUE (revision_id, \"position\")"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying, 'DAU_TRAI'::character varying, 'KIEN_THIET_CO_BAN'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'RA_HOA'::character varying, 'TRUOC_THU_HOACH'::character varying, 'XIET_NUOC'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying, 'GENERAL'::character varying, 'IRRIGATION'::character varying]::text[]))"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id, id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id) DEFERRABLE INITIALLY DEFERRED"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (owner_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_source", "definition": "CHECK (version >= 0)"},
  {"table": "knowledge_source", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (base_revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1 AND version >= 0 AND draft_save_sequence >= 0)"},
  {"table": "knowledge_source_revision", "definition": "UNIQUE (id, source_id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (submitted_by) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (draft_save_sequence >= 0)"},
  {"table": "knowledge_source_revision", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1)"},
  {"table": "knowledge_source_revision", "definition": "UNIQUE (source_id, revision_number)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (version >= 0)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"}
],
"indexes": [
  {"name": "kg_audit_actor", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_actor ON __SCHEMA__.knowledge_audit_event USING btree (actor_user_id)"},
  {"name": "kg_audit_history", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_history ON __SCHEMA__.knowledge_audit_event USING btree (source_id, occurred_at DESC, id DESC)"},
  {"name": "kg_audit_revision", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_revision ON __SCHEMA__.knowledge_audit_event USING btree (revision_id)"},
  {"name": "kg_base_revision", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_base_revision ON __SCHEMA__.knowledge_source_revision USING btree (base_revision_id)"},
  {"name": "kg_chunk_identity", "table": "knowledge_chunk_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_chunk_identity ON __SCHEMA__.knowledge_chunk_revision USING btree (revision_id, chunk_id)"},
  {"name": "kg_chunk_logical", "table": "knowledge_chunk_revision", "unique": false, "definition": "CREATE INDEX kg_chunk_logical ON __SCHEMA__.knowledge_chunk_revision USING btree (chunk_id)"},
  {"name": "kg_chunk_position", "table": "knowledge_chunk_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_chunk_position ON __SCHEMA__.knowledge_chunk_revision USING btree (revision_id, \"position\")"},
  {"name": "kg_latest_revision", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_latest_revision ON __SCHEMA__.knowledge_source USING btree (latest_revision_id)"},
  {"name": "kg_one_active_revision", "table": "knowledge_source_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying])::text[]))"},
  {"name": "kg_revision_number", "table": "knowledge_source_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_revision_number ON __SCHEMA__.knowledge_source_revision USING btree (source_id, revision_number)"},
  {"name": "kg_revision_queue", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_revision_queue ON __SCHEMA__.knowledge_source_revision USING btree (status, submitted_at DESC, id DESC)"},
  {"name": "kg_source_created", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_source_created ON __SCHEMA__.knowledge_source USING btree (created_at DESC, id DESC)"},
  {"name": "kg_source_owner_created", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_source_owner_created ON __SCHEMA__.knowledge_source USING btree (owner_user_id, created_at DESC, id DESC)"},
  {"name": "kg_submitted_by", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_submitted_by ON __SCHEMA__.knowledge_source_revision USING btree (submitted_by)"}
],
"triggers": [
  {"name": "kg_audit_immutable", "type": 58, "table": "knowledge_audit_event", "deferred": false, "function": "kg_immutable", "deferrable": false},
  {"name": "kg_chunk_guard", "type": 31, "table": "knowledge_chunk_revision", "deferred": false, "function": "kg_chunk_guard", "deferrable": false},
  {"name": "kg_chunk_no_truncate", "type": 34, "table": "knowledge_chunk_revision", "deferred": false, "function": "kg_immutable", "deferrable": false},
  {"name": "kg_latest_required", "type": 21, "table": "knowledge_source", "deferred": true, "function": "kg_latest_required", "deferrable": true},
  {"name": "kg_revision_guard", "type": 27, "table": "knowledge_source_revision", "deferred": false, "function": "kg_revision_guard", "deferrable": false},
  {"name": "kg_revision_no_truncate", "type": 34, "table": "knowledge_source_revision", "deferred": false, "function": "kg_immutable", "deferrable": false},
  {"name": "kg_source_guard", "type": 31, "table": "knowledge_source", "deferred": false, "function": "kg_source_guard", "deferrable": false},
  {"name": "kg_source_no_truncate", "type": 34, "table": "knowledge_source", "deferred": false, "function": "kg_immutable", "deferrable": false}
],
"functions": [
  {"name": "kg_chunk_guard", "md5": "707d106ccaeb037919884e9de43b357f"},
  {"name": "kg_immutable", "md5": "6fd1749e9b0930c231da5f640ebe5bab"},
  {"name": "kg_latest_required", "md5": "2b2d18d0c80c94b6a7bb7939cebef0e3"},
  {"name": "kg_revision_guard", "md5": "40e858a945038e16f232dbd2cf315acd"},
  {"name": "kg_source_guard", "md5": "5f5fd7c995e307743cc9e65fe432ca9f"}
]
}$contract$::jsonb;
    item jsonb; actual record; relation oid; expected_owner oid; problem text;
    tbl text; definition text; browser record; permission text; function_oid oid; constraint_type "char";
    tables constant text[] := ARRAY['knowledge_source','knowledge_source_revision','knowledge_chunk_revision','knowledge_audit_event'];
BEGIN
    IF mode NOT IN ('preflight','ready') OR mode IS NULL THEN RETURN 'invalid verification mode'; END IF;
    SELECT relowner INTO expected_owner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.expert_profile');
    IF expected_owner IS NULL THEN RETURN 'missing EXPERT prerequisite'; END IF;
    -- Shared by preflight and runtime readiness; no EXPERT DDL or application-row reads.
    FOREACH tbl IN ARRAY ARRAY['app_user','expert_profile','expert_status_audit'] LOOP
        IF NOT EXISTS(SELECT FROM pg_class WHERE oid=to_regclass(format('__SCHEMA__.%I',tbl))
            AND relkind='r' AND relowner=expected_owner) THEN RETURN 'incompatible EXPERT prerequisite table'; END IF;
    END LOOP;
    IF (SELECT count(*) FROM pg_class WHERE oid IN ('__SCHEMA__.expert_profile'::regclass,'__SCHEMA__.expert_status_audit'::regclass)
        AND relrowsecurity AND NOT relforcerowsecurity)<>2
        OR NOT EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid='__SCHEMA__.app_user'::regclass
            AND c.conname='ck_app_user_role_farm' AND c.contype='c' AND c.convalidated
            AND NOT c.connoinherit AND c.conislocal AND c.coninhcount=0
            AND NOT c.condeferrable AND NOT c.condeferred
            AND pg_get_expr(c.conbin,c.conrelid,false)=contract->>'expertRoleCheck') THEN
        RETURN 'incompatible EXPERT role/farm CHECK or RLS prerequisite';
    END IF;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'expertTriggers') LOOP
        relation := format('__SCHEMA__.%I',item->>'table')::regclass;
        IF NOT EXISTS(SELECT FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid
            JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang
            WHERE t.tgrelid=relation AND t.tgname=item->>'name' AND t.tgtype=(item->>'type')::integer
            AND t.tgenabled IN ('O','A') AND NOT t.tgisinternal AND t.tgparentid=0
            AND t.tgqual IS NULL AND t.tgnargs=0 AND octet_length(t.tgargs)=0
            AND t.tgconstraint=0 AND t.tgconstrrelid=0 AND t.tgconstrindid=0
            AND NOT t.tgdeferrable AND NOT t.tginitdeferred AND t.tgoldtable IS NULL AND t.tgnewtable IS NULL
            AND CASE WHEN item->>'column' IS NULL THEN cardinality(t.tgattr::smallint[])=0
                ELSE cardinality(t.tgattr::smallint[])=1 AND t.tgattr[0]=(SELECT a.attnum FROM pg_attribute a
                    WHERE a.attrelid=relation AND a.attname=item->>'column' AND NOT a.attisdropped) END
            AND n.nspname='__SCHEMA__' AND p.proname=item->>'name'
            AND p.oid=to_regprocedure(format('__SCHEMA__.%I()',item->>'name'))
            AND p.proowner=expected_owner AND p.prokind='f' AND NOT p.prosecdef AND p.pronargs=0
            AND p.prorettype='trigger'::regtype AND l.lanname='plpgsql'
            AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u'
            AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
            AND replace(p.prosrc,E'\r\n',E'\n')=item->>'body') THEN
            RETURN 'incompatible EXPERT prerequisite trigger binding';
        END IF;
    END LOOP;
    FOREACH tbl IN ARRAY tables LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NULL THEN
            IF mode='ready' THEN RETURN 'missing Governance table'; END IF;
            CONTINUE;
        END IF;
        SELECT * INTO actual FROM pg_class WHERE oid=relation;
        IF actual.relkind<>'r' OR actual.relpersistence<>'p' OR actual.relowner<>expected_owner
            OR actual.relforcerowsecurity OR actual.relispartition
            OR EXISTS(SELECT FROM pg_inherits WHERE inhrelid=relation OR inhparent=relation) THEN
            RETURN 'incompatible table ownership or kind';
        END IF;
        IF EXISTS(SELECT FROM pg_policy WHERE polrelid=relation) THEN RETURN 'unreviewed Governance policy'; END IF;
        IF EXISTS(SELECT FROM pg_trigger t WHERE t.tgrelid=relation AND NOT t.tgisinternal
            AND NOT (tbl='knowledge_source_revision' AND t.tgname='korg_revision_required')
            AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'triggers') g
                WHERE g->>'table'=tbl AND g->>'name'=t.tgname)) THEN
            RETURN 'unreviewed Governance trigger';
        END IF;
        IF (SELECT count(*) FROM pg_attribute WHERE attrelid=relation AND attnum>0 AND NOT attisdropped)<>
            (SELECT count(*) FROM jsonb_array_elements(contract->'columns') c WHERE c->>'table'=tbl) THEN
            RETURN 'incompatible column inventory';
        END IF;
        IF NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid=relation AND contype='p'
            AND pg_get_constraintdef(oid,true)='PRIMARY KEY (id)' AND NOT condeferrable) THEN
            RETURN 'incompatible UUID primary key';
        END IF;
        -- UUIDs are application assigned. No owned identity/serial sequence belongs to these tables.
        IF EXISTS(SELECT FROM pg_depend d JOIN pg_class s ON s.oid=d.objid
            WHERE d.classid='pg_class'::regclass AND d.refclassid='pg_class'::regclass
            AND d.refobjid=relation AND d.deptype IN ('a','i') AND s.relkind='S') THEN
            RETURN 'unexpected Governance sequence';
        END IF;
        IF mode='ready' THEN
            IF NOT actual.relrowsecurity OR row_security_active(relation)
                OR NOT has_table_privilege(current_user,relation,'SELECT')
                OR NOT has_table_privilege(current_user,relation,'INSERT')
                OR (tbl<>'knowledge_audit_event' AND NOT has_table_privilege(current_user,relation,'UPDATE'))
                OR (tbl='knowledge_chunk_revision' AND NOT has_table_privilege(current_user,relation,'DELETE')) THEN
                RETURN 'backend access or RLS not ready';
            END IF;
            IF EXISTS(SELECT FROM aclexplode(coalesce(actual.relacl,acldefault('r',actual.relowner))) a WHERE a.grantee=0)
                OR EXISTS(SELECT FROM pg_attribute a CROSS JOIN LATERAL aclexplode(a.attacl) x
                    WHERE a.attrelid=relation AND x.grantee=0) THEN RETURN 'PUBLIC table or column privileges remain'; END IF;
            FOR browser IN SELECT r.oid FROM pg_roles r WHERE r.rolname IN ('anon','authenticated')
                OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'SET')) LOOP
                IF has_table_privilege(browser.oid,relation,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER,MAINTAIN')
                    OR has_any_column_privilege(browser.oid,relation,'SELECT,INSERT,UPDATE,REFERENCES') THEN
                    RETURN 'effective browser table or column privileges remain';
                END IF;
            END LOOP;
        END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'columns') LOOP
        relation := to_regclass(format('__SCHEMA__.%I',item->>'table'));
        IF relation IS NULL THEN CONTINUE; END IF;
        SELECT a.*,format_type(a.atttypid,a.atttypmod) AS formatted_type,pg_get_expr(d.adbin,d.adrelid) AS default_expression
            INTO actual FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum
            WHERE a.attrelid=relation AND a.attname=item->>'column' AND NOT a.attisdropped;
        IF NOT FOUND OR actual.attnotnull<>(item->>'not_null')::boolean OR actual.attidentity<>'' OR actual.attgenerated<>''
            OR actual.attcollation<>(SELECT typcollation FROM pg_type WHERE oid=actual.atttypid)
            OR NOT (actual.formatted_type=item->>'type' OR (item->>'type'='timestamp with time zone'
                AND actual.atttypid='timestamptz'::regtype AND actual.atttypmod IN (-1,6))) THEN
            RETURN 'incompatible column type nullability or generation';
        END IF;
        IF actual.default_expression IS NOT NULL AND NOT (item->>'column' IN ('version','draft_save_sequence')
            AND actual.default_expression IN ('0','0::bigint','(0)::bigint')) THEN RETURN 'unreviewed column default'; END IF;
    END LOOP;
    -- Compare deparsed structure, retaining parentheses, literal contents, FK actions and deferrability.
    -- Equivalent generated names are supported; unknown restrictive constraints are not discarded.
    FOREACH tbl IN ARRAY tables LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NULL THEN CONTINUE; END IF;
        FOR actual IN SELECT * FROM pg_constraint WHERE conrelid=relation AND contype<>'t' LOOP
            definition := regexp_replace(pg_get_constraintdef(actual.oid,true),' NOT VALID$','');
            IF NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'allowedConstraints') a
                WHERE a->>'table'=tbl AND a->>'definition'=definition) THEN RETURN 'incompatible existing constraint'; END IF;
            IF mode='ready' AND NOT actual.convalidated THEN RETURN 'unvalidated constraint'; END IF;
            IF actual.conindid<>0 AND actual.contype IN ('p','u') AND NOT EXISTS(SELECT FROM pg_index
                WHERE indexrelid=actual.conindid AND indisvalid AND indisready AND indislive) THEN RETURN 'invalid constraint index'; END IF;
        END LOOP;
    END LOOP;
    -- Enumerate EVERY UNIQUE index, not just expected names. Recognized p/u constraints
    -- require their exact default btree backing representation. Standalone equivalents
    -- may differ ONLY in name from a declared required UNIQUE index; no other rule is inferred.
    FOREACH tbl IN ARRAY tables LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NULL THEN CONTINUE; END IF;
        FOR actual IN SELECT i.*,c.relname,c.relkind,c.relowner,a.amname,
            (SELECT count(*) FROM pg_constraint x WHERE x.conindid=i.indexrelid AND x.contype IN ('p','u')) AS associations
            FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid JOIN pg_am a ON a.oid=c.relam
            WHERE i.indrelid=relation AND i.indisunique LOOP
            IF actual.relkind<>'i' OR actual.relowner<>expected_owner OR actual.amname<>'btree'
                OR NOT actual.indisvalid OR NOT actual.indisready OR NOT actual.indislive OR NOT actual.indimmediate
                OR actual.indisexclusion OR actual.indnullsnotdistinct OR actual.indnatts<>actual.indnkeyatts THEN
                RETURN 'incompatible UNIQUE index metadata';
            END IF;
            IF actual.associations>0 THEN
                SELECT pg_get_constraintdef(c.oid,true),c.contype INTO definition,constraint_type FROM pg_constraint c
                    WHERE c.conindid=actual.indexrelid AND c.conrelid=relation AND c.contype IN ('p','u');
                IF NOT FOUND OR actual.associations<>1 OR actual.indisprimary<>(constraint_type='p')
                    OR NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'allowedConstraints') allowed
                        WHERE allowed->>'table'=tbl AND allowed->>'definition'=definition)
                    OR pg_get_indexdef(actual.indexrelid)<>format('CREATE UNIQUE INDEX %I ON __SCHEMA__.%I USING btree %s',
                        actual.relname,tbl,substring(definition FROM position('(' IN definition))) THEN
                    RETURN 'incompatible UNIQUE constraint backing index';
                END IF;
            ELSE
                IF actual.indisprimary OR NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'indexes') spec
                    WHERE spec->>'table'=tbl AND (spec->>'unique')::boolean
                    AND pg_get_indexdef(actual.indexrelid)=format('CREATE UNIQUE INDEX %I',actual.relname)
                        || substring(spec->>'definition' FROM length(format('CREATE UNIQUE INDEX %I',spec->>'name'))+1)) THEN
                    RETURN 'unrecognized standalone UNIQUE index';
                END IF;
            END IF;
        END LOOP;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'requiredConstraints') LOOP
        relation := to_regclass(format('__SCHEMA__.%I',item->>'table'));
        IF relation IS NULL THEN CONTINUE; END IF;
        IF EXISTS(SELECT FROM pg_constraint WHERE conrelid=relation AND conname=item->>'name'
            AND regexp_replace(pg_get_constraintdef(oid,true),' NOT VALID$','')<>item->>'definition') THEN
            RETURN 'conflicting canonical constraint';
        END IF;
        IF mode='ready' AND NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid=relation AND convalidated
            AND pg_get_constraintdef(oid,true)=item->>'definition') THEN RETURN 'missing required constraint'; END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'indexes') LOOP
        SELECT c.oid,x.* INTO actual FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
            LEFT JOIN pg_index x ON x.indexrelid=c.oid WHERE n.nspname='__SCHEMA__' AND c.relname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing required index'; END IF;
        ELSIF actual.indexrelid IS NULL OR NOT actual.indisvalid OR NOT actual.indisready OR NOT actual.indislive
            OR actual.indisunique<>(item->>'unique')::boolean OR pg_get_indexdef(actual.oid)<>item->>'definition' THEN
            RETURN 'incompatible or invalid index';
        END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'functions') LOOP
        SELECT p.*,l.lanname INTO actual FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='__SCHEMA__' AND p.proname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing guard function'; END IF;
            CONTINUE;
        END IF;
        IF (SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            WHERE n.nspname='__SCHEMA__' AND p.proname=item->>'name')<>1
            OR actual.pronargs<>0 OR actual.prorettype<>'trigger'::regtype OR actual.prokind<>'f'
            OR actual.prosecdef OR actual.proowner<>expected_owner OR actual.lanname<>'plpgsql'
            OR actual.provolatile<>'v' OR actual.proparallel<>'u' OR actual.proisstrict OR actual.proretset OR actual.proleakproof
            OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=__SCHEMA__, pg_catalog, pg_temp']::text[]
            OR md5(replace(actual.prosrc,E'\r\n',E'\n'))<>item->>'md5' THEN RETURN 'incompatible guard function'; END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'triggers') LOOP
        relation := to_regclass(format('__SCHEMA__.%I',item->>'table'));
        IF relation IS NULL THEN CONTINUE; END IF;
        IF EXISTS(SELECT FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
            WHERE n.nspname='__SCHEMA__' AND c.relname=ANY(tables) AND t.tgname=item->>'name' AND t.tgrelid<>relation) THEN
            RETURN 'incompatible trigger table';
        END IF;
        SELECT t.*,p.proname,n.nspname INTO actual FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid
            JOIN pg_namespace n ON n.oid=p.pronamespace WHERE t.tgrelid=relation AND t.tgname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing guard trigger'; END IF;
        ELSIF actual.tgisinternal OR actual.tgenabled NOT IN ('O','A') OR actual.tgtype<>(item->>'type')::integer
            OR actual.proname<>item->>'function' OR actual.nspname<>'__SCHEMA__'
            OR actual.tgnargs<>0 OR cardinality(actual.tgattr::smallint[])<>0 OR actual.tgqual IS NOT NULL
            OR actual.tgoldtable IS NOT NULL OR actual.tgnewtable IS NOT NULL
            OR actual.tgdeferrable<>(item->>'deferrable')::boolean OR actual.tginitdeferred<>(item->>'deferred')::boolean
            OR (actual.tgconstraint<>0)<>(item->>'deferrable')::boolean THEN RETURN 'incompatible trigger binding or firing mode'; END IF;
    END LOOP;
    IF mode='ready' THEN
        IF NOT has_schema_privilege(current_user,'__SCHEMA__','USAGE') THEN RETURN 'backend schema access missing'; END IF;
        FOR actual IN SELECT p.* FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kg_immutable','kg_source_guard','kg_latest_required','kg_revision_guard','kg_chunk_guard','kg_schema_problem') LOOP
            IF EXISTS(SELECT FROM aclexplode(coalesce(actual.proacl,acldefault('f',actual.proowner))) a WHERE a.grantee=0) THEN
                RETURN 'PUBLIC function execution remains';
            END IF;
            FOR browser IN SELECT r.oid FROM pg_roles r WHERE r.rolname IN ('anon','authenticated')
                OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'SET')) LOOP
                IF has_function_privilege(browser.oid,actual.oid,'EXECUTE') THEN RETURN 'effective browser function execution remains'; END IF;
            END LOOP;
        END LOOP;
    END IF;
    RETURN NULL;
END
$trusted_body$,chr(13)||chr(10),chr(10))),md5(replace($trusted_body$
DECLARE
    representations constant jsonb := $pg17_representations${"((((role)::text = ANY (ARRAY[('ADMIN'::character varying)::text, ('EXPERT'::character varying)::text])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))": "((((role)::text = ANY ((ARRAY['ADMIN'::character varying, 'EXPERT'::character varying])::text[])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))", "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying::text, 'FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying::text, 'XIET_NUOC'::character varying::text, 'RA_HOA'::character varying::text, 'DAU_TRAI'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'CHIN_THU_HOACH'::character varying::text]))))": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))", "CHECK (((((actor_kind)::text = 'ADMIN'::text) AND (actor_user_id IS NOT NULL) AND (request_id IS NOT NULL) AND (request_fingerprint IS NOT NULL) AND ((request_fingerprint)::text ~ '^[a-f0-9]{64}$'::text) AND (operation IS NOT NULL) AND ((operation)::text = ANY (ARRAY[('PUBLISH'::character varying)::text, ('RETRY_INDEX'::character varying)::text, ('REVOKE'::character varying)::text, ('RETRY_CLEANUP'::character varying)::text])) AND (response_status IS NOT NULL) AND (response_status = ANY (ARRAY[200, 202])) AND (response_snapshot IS NOT NULL) AND (reason IS NOT NULL)) OR (((actor_kind)::text = 'WORKER'::text) AND (actor_user_id IS NULL) AND (request_id IS NULL) AND (request_fingerprint IS NULL) AND (operation IS NULL) AND (response_status IS NULL) AND (response_snapshot IS NULL))))": "CHECK (((((actor_kind)::text = 'ADMIN'::text) AND (actor_user_id IS NOT NULL) AND (request_id IS NOT NULL) AND (request_fingerprint IS NOT NULL) AND ((request_fingerprint)::text ~ '^[a-f0-9]{64}$'::text) AND (operation IS NOT NULL) AND ((operation)::text = ANY ((ARRAY['PUBLISH'::character varying, 'RETRY_INDEX'::character varying, 'REVOKE'::character varying, 'RETRY_CLEANUP'::character varying])::text[])) AND (response_status IS NOT NULL) AND (response_status = ANY (ARRAY[200, 202])) AND (response_snapshot IS NOT NULL) AND (reason IS NOT NULL)) OR (((actor_kind)::text = 'WORKER'::text) AND (actor_user_id IS NULL) AND (request_id IS NULL) AND (request_fingerprint IS NULL) AND (operation IS NULL) AND (response_status IS NULL) AND (response_snapshot IS NULL))))", "CHECK (((((status)::text = 'PENDING'::text) AND (accepted_run_id IS NULL) AND (activated_at IS NULL) AND (superseded_at IS NULL) AND (revoked_at IS NULL)) OR (((status)::text = 'REVOKED'::text) AND (revoked_at IS NOT NULL)) OR (((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text])) AND (accepted_run_id IS NOT NULL) AND (activated_at IS NOT NULL))))": "CHECK (((((status)::text = 'PENDING'::text) AND (accepted_run_id IS NULL) AND (activated_at IS NULL) AND (superseded_at IS NULL) AND (revoked_at IS NULL)) OR (((status)::text = 'REVOKED'::text) AND (revoked_at IS NOT NULL)) OR (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'SUPERSEDED'::character varying])::text[])) AND (accepted_run_id IS NOT NULL) AND (activated_at IS NOT NULL))))", "CHECK ((((outcome)::text = ANY (ARRAY[('APPROVED'::character varying)::text, ('CHANGES_REQUESTED'::character varying)::text, ('REJECTED'::character varying)::text])) AND ((assessed_tier)::text = ANY (ARRAY[('A'::character varying)::text, ('B'::character varying)::text, ('C'::character varying)::text, ('D'::character varying)::text, ('E'::character varying)::text, ('UNKNOWN'::character varying)::text])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))": "CHECK ((((outcome)::text = ANY ((ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'REJECTED'::character varying])::text[])) AND ((assessed_tier)::text = ANY ((ARRAY['A'::character varying, 'B'::character varying, 'C'::character varying, 'D'::character varying, 'E'::character varying, 'UNKNOWN'::character varying])::text[])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))", "CHECK ((((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('COMPLETED'::character varying)::text, ('REPLACED'::character varying)::text, ('CANCELLED'::character varying)::text])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))": "CHECK ((((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'COMPLETED'::character varying, 'REPLACED'::character varying, 'CANCELLED'::character varying])::text[])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))", "CHECK (((action)::text = ANY (ARRAY[('REQUESTED'::character varying)::text, ('RETRY_REQUESTED'::character varying)::text, ('REVOKED'::character varying)::text, ('CLAIMED'::character varying)::text, ('LEASE_EXPIRED'::character varying)::text, ('VERIFIED'::character varying)::text, ('WAITING_GATE'::character varying)::text, ('ACTIVATED'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('JOB_FAILED'::character varying)::text, ('CLEANUP_QUEUED'::character varying)::text, ('CLEANUP_SUCCEEDED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((action)::text = ANY ((ARRAY['REQUESTED'::character varying, 'RETRY_REQUESTED'::character varying, 'REVOKED'::character varying, 'CLAIMED'::character varying, 'LEASE_EXPIRED'::character varying, 'VERIFIED'::character varying, 'WAITING_GATE'::character varying, 'ACTIVATED'::character varying, 'SUPERSEDED'::character varying, 'JOB_FAILED'::character varying, 'CLEANUP_QUEUED'::character varying, 'CLEANUP_SUCCEEDED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (((actor_kind)::text = ANY (ARRAY[('ADMIN'::character varying)::text, ('WORKER'::character varying)::text])))": "CHECK (((actor_kind)::text = ANY ((ARRAY['ADMIN'::character varying, 'WORKER'::character varying])::text[])))", "CHECK (((error_code IS NULL) OR ((error_code)::text = ANY (ARRAY[('EMBEDDING_TIMEOUT'::character varying)::text, ('VECTOR_UNAVAILABLE'::character varying)::text, ('RATE_LIMITED'::character varying)::text, ('MANIFEST_MISMATCH'::character varying)::text, ('FINGERPRINT_MISMATCH'::character varying)::text, ('LEASE_EXPIRED'::character varying)::text, ('CANCELLED'::character varying)::text, ('INELIGIBLE_SNAPSHOT'::character varying)::text, ('CLEANUP_FAILED'::character varying)::text, ('GATE_UNAVAILABLE'::character varying)::text, ('RETRY_EXHAUSTED'::character varying)::text]))))": "CHECK (((error_code IS NULL) OR ((error_code)::text = ANY ((ARRAY['EMBEDDING_TIMEOUT'::character varying, 'VECTOR_UNAVAILABLE'::character varying, 'RATE_LIMITED'::character varying, 'MANIFEST_MISMATCH'::character varying, 'FINGERPRINT_MISMATCH'::character varying, 'LEASE_EXPIRED'::character varying, 'CANCELLED'::character varying, 'INELIGIBLE_SNAPSHOT'::character varying, 'CLEANUP_FAILED'::character varying, 'GATE_UNAVAILABLE'::character varying, 'RETRY_EXHAUSTED'::character varying])::text[]))))", "CHECK (((kind)::text = ANY (ARRAY[('INDEX'::character varying)::text, ('CLEANUP'::character varying)::text])))": "CHECK (((kind)::text = ANY ((ARRAY['INDEX'::character varying, 'CLEANUP'::character varying])::text[])))", "CHECK (((new_status IS NULL) OR ((new_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text]))))": "CHECK (((new_status IS NULL) OR ((new_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", "CHECK (((phase)::text = ANY (ARRAY[('VALIDATE'::character varying)::text, ('EMBED'::character varying)::text, ('INDEX'::character varying)::text, ('VERIFY'::character varying)::text, ('ACTIVATE'::character varying)::text, ('CLEANUP'::character varying)::text])))": "CHECK (((phase)::text = ANY ((ARRAY['VALIDATE'::character varying, 'EMBED'::character varying, 'INDEX'::character varying, 'VERIFY'::character varying, 'ACTIVATE'::character varying, 'CLEANUP'::character varying])::text[])))", "CHECK (((previous_status IS NULL) OR ((previous_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text]))))": "CHECK (((previous_status IS NULL) OR ((previous_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", "CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[])))", "CHECK (((status)::text = ANY (ARRAY[('QUEUED'::character varying)::text, ('RUNNING'::character varying)::text, ('RETRY_WAIT'::character varying)::text, ('WAITING_GATE'::character varying)::text, ('SUCCEEDED'::character varying)::text, ('FAILED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (((status)::text = ANY (ARRAY[('RUNNING'::character varying)::text, ('VERIFIED'::character varying)::text, ('SUCCEEDED'::character varying)::text, ('FAILED'::character varying)::text, ('EXPIRED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['RUNNING'::character varying, 'VERIFIED'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'EXPIRED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying::text, 'DRAFT_SAVED'::character varying::text, 'REVISION_CREATED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text, 'ASSIGNED'::character varying::text, 'REASSIGNED'::character varying::text, 'DECIDED'::character varying::text]))": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))", "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying::text, 'DAU_TRAI'::character varying::text, 'KIEN_THIET_CO_BAN'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'RA_HOA'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'XIET_NUOC'::character varying::text]))": "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying, 'DAU_TRAI'::character varying, 'KIEN_THIET_CO_BAN'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'RA_HOA'::character varying, 'TRUOC_THU_HOACH'::character varying, 'XIET_NUOC'::character varying]::text[]))", "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying::text, 'XIET_NUOC'::character varying::text, 'RA_HOA'::character varying::text, 'DAU_TRAI'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'CHIN_THU_HOACH'::character varying::text]))": "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))", "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text, 'IRRIGATION'::character varying::text]))": "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying, 'GENERAL'::character varying, 'IRRIGATION'::character varying]::text[]))", "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying::text, 'FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text]))": "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[]))", "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY (ARRAY[('DRAFT'::character varying)::text, ('SUBMITTED'::character varying)::text, ('IN_REVIEW'::character varying)::text]))": "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying])::text[]))", "CREATE UNIQUE INDEX kp_one_live_job ON __SCHEMA__.knowledge_publication_job USING btree (publication_id) WHERE ((status)::text = ANY (ARRAY[('QUEUED'::character varying)::text, ('RUNNING'::character varying)::text, ('RETRY_WAIT'::character varying)::text, ('WAITING_GATE'::character varying)::text]))": "CREATE UNIQUE INDEX kp_one_live_job ON __SCHEMA__.knowledge_publication_job USING btree (publication_id) WHERE ((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying])::text[]))"}$pg17_representations$::jsonb;
    contract constant jsonb := $contract${
  "expertRoleCheck": "((((role)::text = ANY ((ARRAY['ADMIN'::character varying, 'EXPERT'::character varying])::text[])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))",
  "expertTriggers": [
    {
      "table": "app_user",
      "name": "expert_account_role_guard",
      "type": 19,
      "column": "role",
      "body": "\nBEGIN\n    IF NEW.role<>'EXPERT' AND EXISTS (SELECT FROM __SCHEMA__.expert_profile WHERE user_id=NEW.id) THEN\n        RAISE EXCEPTION 'Account with expert profile must remain EXPERT' USING ERRCODE='23514';\n    END IF;\n    RETURN NEW;\nEND "
    },
    {
      "table": "expert_profile",
      "name": "expert_profile_account_guard",
      "type": 23,
      "column": null,
      "body": "\nBEGIN\n    PERFORM 1 FROM __SCHEMA__.app_user WHERE id=NEW.user_id AND role='EXPERT' AND farm_id IS NULL FOR SHARE;\n    IF NOT FOUND THEN RAISE EXCEPTION 'Only EXPERT accounts may have a profile' USING ERRCODE='23514'; END IF;\n    IF TG_OP='UPDATE' AND NEW.user_id<>OLD.user_id THEN\n        RAISE EXCEPTION 'Expert profile ownership is immutable' USING ERRCODE='23514';\n    END IF;\n    RETURN NEW;\nEND "
    },
    {
      "table": "expert_status_audit",
      "name": "expert_audit_append_only",
      "type": 58,
      "column": null,
      "body": "\nBEGIN\n    RAISE EXCEPTION 'Expert status audit is append-only' USING ERRCODE='23514';\nEND "
    }
  ],
"columns": [
  {"type": "uuid", "table": "knowledge_audit_event", "column": "id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_audit_event", "column": "source_id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_audit_event", "column": "revision_id", "typmod": -1, "not_null": false},
  {"type": "uuid", "table": "knowledge_audit_event", "column": "assignment_id", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_audit_event", "column": "actor_user_id", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_audit_event", "column": "occurred_at", "typmod": -1, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_audit_event", "column": "action", "typmod": 36, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_audit_event", "column": "previous_status", "typmod": 36, "not_null": false},
  {"type": "character varying(32)", "table": "knowledge_audit_event", "column": "new_status", "typmod": 36, "not_null": false},
  {"type": "text", "table": "knowledge_audit_event", "column": "reason", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_audit_event", "column": "previous_version", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_audit_event", "column": "new_version", "typmod": -1, "not_null": false},
  {"type": "jsonb", "table": "knowledge_audit_event", "column": "metadata", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_chunk_revision", "column": "id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_chunk_revision", "column": "revision_id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_chunk_revision", "column": "chunk_id", "typmod": -1, "not_null": true},
  {"type": "integer", "table": "knowledge_chunk_revision", "column": "position", "typmod": -1, "not_null": true},
  {"type": "character varying(200)", "table": "knowledge_chunk_revision", "column": "title", "typmod": 204, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_chunk_revision", "column": "topic", "typmod": 36, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_chunk_revision", "column": "stage", "typmod": 36, "not_null": false},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "content", "typmod": -1, "not_null": true},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "original_excerpt", "typmod": -1, "not_null": true},
  {"type": "character varying(500)", "table": "knowledge_chunk_revision", "column": "locator", "typmod": 504, "not_null": true},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "applicability_notes", "typmod": -1, "not_null": false},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "measurement_notes", "typmod": -1, "not_null": false},
  {"type": "uuid", "table": "knowledge_source", "column": "id", "typmod": -1, "not_null": true},
  {"type": "bigint", "table": "knowledge_source", "column": "owner_user_id", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source", "column": "created_at", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source", "column": "updated_at", "typmod": -1, "not_null": true},
  {"type": "bigint", "table": "knowledge_source", "column": "version", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_source", "column": "latest_revision_id", "typmod": -1, "not_null": false},
  {"type": "uuid", "table": "knowledge_source_revision", "column": "id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_source_revision", "column": "source_id", "typmod": -1, "not_null": true},
  {"type": "integer", "table": "knowledge_source_revision", "column": "revision_number", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_source_revision", "column": "base_revision_id", "typmod": -1, "not_null": false},
  {"type": "character varying(32)", "table": "knowledge_source_revision", "column": "status", "typmod": 36, "not_null": true},
  {"type": "bigint", "table": "knowledge_source_revision", "column": "version", "typmod": -1, "not_null": true},
  {"type": "jsonb", "table": "knowledge_source_revision", "column": "metadata", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "created_at", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "updated_at", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "submitted_at", "typmod": -1, "not_null": false},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "closed_at", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_source_revision", "column": "submitted_by", "typmod": -1, "not_null": false},
  {"type": "text", "table": "knowledge_source_revision", "column": "withdrawal_reason", "typmod": -1, "not_null": false},
  {"type": "character varying(255)", "table": "knowledge_source_revision", "column": "tier_policy_version", "typmod": 259, "not_null": false},
  {"type": "bigint", "table": "knowledge_source_revision", "column": "draft_save_sequence", "typmod": -1, "not_null": true}
],
"requiredConstraints": [
  {"name": "kg_audit_actor_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (actor_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"name": "kg_audit_metadata_object", "type": "c", "table": "knowledge_audit_event", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"name": "kg_audit_revision_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"name": "kg_audit_source_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"name": "kg_chunk_revision_fk", "type": "f", "table": "knowledge_chunk_revision", "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"},
  {"name": "kg_chunk_values", "type": "c", "table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))"},
  {"name": "kg_latest_same_source_fk", "type": "f", "table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id, id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id) DEFERRABLE INITIALLY DEFERRED"},
  {"name": "kg_owner_fk", "type": "f", "table": "knowledge_source", "definition": "FOREIGN KEY (owner_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"name": "kg_source_version", "type": "c", "table": "knowledge_source", "definition": "CHECK (version >= 0)"},
  {"name": "kg_base_same_source_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (base_revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"name": "kg_metadata_object", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"name": "kg_revision_numbers", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1 AND version >= 0 AND draft_save_sequence >= 0)"},
  {"name": "kg_revision_source_unique", "type": "u", "table": "knowledge_source_revision", "definition": "UNIQUE (id, source_id)"},
  {"name": "kg_revision_status", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"name": "kg_source_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"name": "kg_submitter_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (submitted_by) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_audit_event", "name": "kg_audit_previous_status", "type": "c", "definition": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "name": "kg_audit_new_status", "type": "c", "definition": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "name": "kg_audit_action", "type": "c", "definition": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))"}
],
"allowedConstraints": [
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (actor_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_audit_event", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"table": "knowledge_audit_event", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_chunk_revision", "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))"},
  {"table": "knowledge_chunk_revision", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20)"},
  {"table": "knowledge_chunk_revision", "definition": "UNIQUE (revision_id, chunk_id)"},
  {"table": "knowledge_chunk_revision", "definition": "UNIQUE (revision_id, \"position\")"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying, 'DAU_TRAI'::character varying, 'KIEN_THIET_CO_BAN'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'RA_HOA'::character varying, 'TRUOC_THU_HOACH'::character varying, 'XIET_NUOC'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying, 'GENERAL'::character varying, 'IRRIGATION'::character varying]::text[]))"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id, id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id) DEFERRABLE INITIALLY DEFERRED"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (owner_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_source", "definition": "CHECK (version >= 0)"},
  {"table": "knowledge_source", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (base_revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1 AND version >= 0 AND draft_save_sequence >= 0)"},
  {"table": "knowledge_source_revision", "definition": "UNIQUE (id, source_id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (submitted_by) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (draft_save_sequence >= 0)"},
  {"table": "knowledge_source_revision", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1)"},
  {"table": "knowledge_source_revision", "definition": "UNIQUE (source_id, revision_number)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (version >= 0)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"}
],
"indexes": [
  {"name": "kg_audit_actor", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_actor ON __SCHEMA__.knowledge_audit_event USING btree (actor_user_id)"},
  {"name": "kg_audit_history", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_history ON __SCHEMA__.knowledge_audit_event USING btree (source_id, occurred_at DESC, id DESC)"},
  {"name": "kg_audit_revision", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_revision ON __SCHEMA__.knowledge_audit_event USING btree (revision_id)"},
  {"name": "kg_base_revision", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_base_revision ON __SCHEMA__.knowledge_source_revision USING btree (base_revision_id)"},
  {"name": "kg_chunk_identity", "table": "knowledge_chunk_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_chunk_identity ON __SCHEMA__.knowledge_chunk_revision USING btree (revision_id, chunk_id)"},
  {"name": "kg_chunk_logical", "table": "knowledge_chunk_revision", "unique": false, "definition": "CREATE INDEX kg_chunk_logical ON __SCHEMA__.knowledge_chunk_revision USING btree (chunk_id)"},
  {"name": "kg_chunk_position", "table": "knowledge_chunk_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_chunk_position ON __SCHEMA__.knowledge_chunk_revision USING btree (revision_id, \"position\")"},
  {"name": "kg_latest_revision", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_latest_revision ON __SCHEMA__.knowledge_source USING btree (latest_revision_id)"},
  {"name": "kg_one_active_revision", "table": "knowledge_source_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying])::text[]))"},
  {"name": "kg_revision_number", "table": "knowledge_source_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_revision_number ON __SCHEMA__.knowledge_source_revision USING btree (source_id, revision_number)"},
  {"name": "kg_revision_queue", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_revision_queue ON __SCHEMA__.knowledge_source_revision USING btree (status, submitted_at DESC, id DESC)"},
  {"name": "kg_source_created", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_source_created ON __SCHEMA__.knowledge_source USING btree (created_at DESC, id DESC)"},
  {"name": "kg_source_owner_created", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_source_owner_created ON __SCHEMA__.knowledge_source USING btree (owner_user_id, created_at DESC, id DESC)"},
  {"name": "kg_submitted_by", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_submitted_by ON __SCHEMA__.knowledge_source_revision USING btree (submitted_by)"}
],
"triggers": [
  {"name": "kg_audit_immutable", "type": 58, "table": "knowledge_audit_event", "deferred": false, "function": "kg_immutable", "deferrable": false},
  {"name": "kg_chunk_guard", "type": 31, "table": "knowledge_chunk_revision", "deferred": false, "function": "kg_chunk_guard", "deferrable": false},
  {"name": "kg_chunk_no_truncate", "type": 34, "table": "knowledge_chunk_revision", "deferred": false, "function": "kg_immutable", "deferrable": false},
  {"name": "kg_latest_required", "type": 21, "table": "knowledge_source", "deferred": true, "function": "kg_latest_required", "deferrable": true},
  {"name": "kg_revision_guard", "type": 27, "table": "knowledge_source_revision", "deferred": false, "function": "kg_revision_guard", "deferrable": false},
  {"name": "kg_revision_no_truncate", "type": 34, "table": "knowledge_source_revision", "deferred": false, "function": "kg_immutable", "deferrable": false},
  {"name": "kg_source_guard", "type": 31, "table": "knowledge_source", "deferred": false, "function": "kg_source_guard", "deferrable": false},
  {"name": "kg_source_no_truncate", "type": 34, "table": "knowledge_source", "deferred": false, "function": "kg_immutable", "deferrable": false}
],
"functions": [
  {"name": "kg_chunk_guard", "md5": "707d106ccaeb037919884e9de43b357f"},
  {"name": "kg_immutable", "md5": "6fd1749e9b0930c231da5f640ebe5bab"},
  {"name": "kg_latest_required", "md5": "2b2d18d0c80c94b6a7bb7939cebef0e3"},
  {"name": "kg_revision_guard", "md5": "40e858a945038e16f232dbd2cf315acd"},
  {"name": "kg_source_guard", "md5": "5f5fd7c995e307743cc9e65fe432ca9f"}
]
}$contract$::jsonb;
    item jsonb; actual record; relation oid; expected_owner oid; problem text;
    tbl text; definition text; browser record; permission text; function_oid oid; constraint_type "char";
    tables constant text[] := ARRAY['knowledge_source','knowledge_source_revision','knowledge_chunk_revision','knowledge_audit_event'];
BEGIN
    IF mode NOT IN ('preflight','ready') OR mode IS NULL THEN RETURN 'invalid verification mode'; END IF;
    SELECT relowner INTO expected_owner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.expert_profile');
    IF expected_owner IS NULL THEN RETURN 'missing EXPERT prerequisite'; END IF;
    -- Shared by preflight and runtime readiness; no EXPERT DDL or application-row reads.
    FOREACH tbl IN ARRAY ARRAY['app_user','expert_profile','expert_status_audit'] LOOP
        IF NOT EXISTS(SELECT FROM pg_class WHERE oid=to_regclass(format('__SCHEMA__.%I',tbl))
            AND relkind='r' AND relowner=expected_owner) THEN RETURN 'incompatible EXPERT prerequisite table'; END IF;
    END LOOP;
    IF (SELECT count(*) FROM pg_class WHERE oid IN ('__SCHEMA__.expert_profile'::regclass,'__SCHEMA__.expert_status_audit'::regclass)
        AND relrowsecurity AND NOT relforcerowsecurity)<>2
        OR NOT EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid='__SCHEMA__.app_user'::regclass
            AND c.conname='ck_app_user_role_farm' AND c.contype='c' AND c.convalidated
            AND NOT c.connoinherit AND c.conislocal AND c.coninhcount=0
            AND NOT c.condeferrable AND NOT c.condeferred
            AND coalesce(representations->>pg_get_expr(c.conbin,c.conrelid,false),pg_get_expr(c.conbin,c.conrelid,false))=contract->>'expertRoleCheck') THEN
        RETURN 'incompatible EXPERT role/farm CHECK or RLS prerequisite';
    END IF;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'expertTriggers') LOOP
        relation := format('__SCHEMA__.%I',item->>'table')::regclass;
        IF NOT EXISTS(SELECT FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid
            JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang
            WHERE t.tgrelid=relation AND t.tgname=item->>'name' AND t.tgtype=(item->>'type')::integer
            AND t.tgenabled IN ('O','A') AND NOT t.tgisinternal AND t.tgparentid=0
            AND t.tgqual IS NULL AND t.tgnargs=0 AND octet_length(t.tgargs)=0
            AND t.tgconstraint=0 AND t.tgconstrrelid=0 AND t.tgconstrindid=0
            AND NOT t.tgdeferrable AND NOT t.tginitdeferred AND t.tgoldtable IS NULL AND t.tgnewtable IS NULL
            AND CASE WHEN item->>'column' IS NULL THEN cardinality(t.tgattr::smallint[])=0
                ELSE cardinality(t.tgattr::smallint[])=1 AND t.tgattr[0]=(SELECT a.attnum FROM pg_attribute a
                    WHERE a.attrelid=relation AND a.attname=item->>'column' AND NOT a.attisdropped) END
            AND n.nspname='__SCHEMA__' AND p.proname=item->>'name'
            AND p.oid=to_regprocedure(format('__SCHEMA__.%I()',item->>'name'))
            AND p.proowner=expected_owner AND p.prokind='f' AND NOT p.prosecdef AND p.pronargs=0
            AND p.prorettype='trigger'::regtype AND l.lanname='plpgsql'
            AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u'
            AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
            AND replace(p.prosrc,E'\r\n',E'\n')=item->>'body') THEN
            RETURN 'incompatible EXPERT prerequisite trigger binding';
        END IF;
    END LOOP;
    FOREACH tbl IN ARRAY tables LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NULL THEN
            IF mode='ready' THEN RETURN 'missing Governance table'; END IF;
            CONTINUE;
        END IF;
        SELECT * INTO actual FROM pg_class WHERE oid=relation;
        IF actual.relkind<>'r' OR actual.relpersistence<>'p' OR actual.relowner<>expected_owner
            OR actual.relforcerowsecurity OR actual.relispartition
            OR EXISTS(SELECT FROM pg_inherits WHERE inhrelid=relation OR inhparent=relation) THEN
            RETURN 'incompatible table ownership or kind';
        END IF;
        IF EXISTS(SELECT FROM pg_policy WHERE polrelid=relation) THEN RETURN 'unreviewed Governance policy'; END IF;
        IF EXISTS(SELECT FROM pg_trigger t WHERE t.tgrelid=relation AND NOT t.tgisinternal
            AND NOT (tbl='knowledge_source_revision' AND t.tgname='korg_revision_required')
            AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'triggers') g
                WHERE g->>'table'=tbl AND g->>'name'=t.tgname)) THEN
            RETURN 'unreviewed Governance trigger';
        END IF;
        IF (SELECT count(*) FROM pg_attribute WHERE attrelid=relation AND attnum>0 AND NOT attisdropped)<>
            (SELECT count(*) FROM jsonb_array_elements(contract->'columns') c WHERE c->>'table'=tbl) THEN
            RETURN 'incompatible column inventory';
        END IF;
        IF NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid=relation AND contype='p'
            AND coalesce(representations->>pg_get_constraintdef(oid,true),pg_get_constraintdef(oid,true))='PRIMARY KEY (id)' AND NOT condeferrable) THEN
            RETURN 'incompatible UUID primary key';
        END IF;
        -- UUIDs are application assigned. No owned identity/serial sequence belongs to these tables.
        IF EXISTS(SELECT FROM pg_depend d JOIN pg_class s ON s.oid=d.objid
            WHERE d.classid='pg_class'::regclass AND d.refclassid='pg_class'::regclass
            AND d.refobjid=relation AND d.deptype IN ('a','i') AND s.relkind='S') THEN
            RETURN 'unexpected Governance sequence';
        END IF;
        IF mode='ready' THEN
            IF NOT actual.relrowsecurity OR row_security_active(relation)
                OR NOT has_table_privilege(current_user,relation,'SELECT')
                OR NOT has_table_privilege(current_user,relation,'INSERT')
                OR (tbl<>'knowledge_audit_event' AND NOT has_table_privilege(current_user,relation,'UPDATE'))
                OR (tbl='knowledge_chunk_revision' AND NOT has_table_privilege(current_user,relation,'DELETE')) THEN
                RETURN 'backend access or RLS not ready';
            END IF;
            IF EXISTS(SELECT FROM aclexplode(coalesce(actual.relacl,acldefault('r',actual.relowner))) a WHERE a.grantee=0)
                OR EXISTS(SELECT FROM pg_attribute a CROSS JOIN LATERAL aclexplode(a.attacl) x
                    WHERE a.attrelid=relation AND x.grantee=0) THEN RETURN 'PUBLIC table or column privileges remain'; END IF;
            FOR browser IN SELECT r.oid FROM pg_roles r WHERE r.rolname IN ('anon','authenticated')
                OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'SET')) LOOP
                IF has_table_privilege(browser.oid,relation,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER,MAINTAIN')
                    OR has_any_column_privilege(browser.oid,relation,'SELECT,INSERT,UPDATE,REFERENCES') THEN
                    RETURN 'effective browser table or column privileges remain';
                END IF;
            END LOOP;
        END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'columns') LOOP
        relation := to_regclass(format('__SCHEMA__.%I',item->>'table'));
        IF relation IS NULL THEN CONTINUE; END IF;
        SELECT a.*,format_type(a.atttypid,a.atttypmod) AS formatted_type,coalesce(representations->>pg_get_expr(d.adbin,d.adrelid),pg_get_expr(d.adbin,d.adrelid)) AS default_expression
            INTO actual FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum
            WHERE a.attrelid=relation AND a.attname=item->>'column' AND NOT a.attisdropped;
        IF NOT FOUND OR actual.attnotnull<>(item->>'not_null')::boolean OR actual.attidentity<>'' OR actual.attgenerated<>''
            OR actual.attcollation<>(SELECT typcollation FROM pg_type WHERE oid=actual.atttypid)
            OR NOT (actual.formatted_type=item->>'type' OR (item->>'type'='timestamp with time zone'
                AND actual.atttypid='timestamptz'::regtype AND actual.atttypmod IN (-1,6))) THEN
            RETURN 'incompatible column type nullability or generation';
        END IF;
        IF actual.default_expression IS NOT NULL AND NOT (item->>'column' IN ('version','draft_save_sequence')
            AND actual.default_expression IN ('0','0::bigint','(0)::bigint')) THEN RETURN 'unreviewed column default'; END IF;
    END LOOP;
    -- Compare deparsed structure, retaining parentheses, literal contents, FK actions and deferrability.
    -- Equivalent generated names are supported; unknown restrictive constraints are not discarded.
    FOREACH tbl IN ARRAY tables LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NULL THEN CONTINUE; END IF;
        FOR actual IN SELECT * FROM pg_constraint WHERE conrelid=relation AND contype<>'t' LOOP
            definition := regexp_replace(coalesce(representations->>pg_get_constraintdef(actual.oid,true),pg_get_constraintdef(actual.oid,true)),' NOT VALID$','');
            IF NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'allowedConstraints') a
                WHERE a->>'table'=tbl AND a->>'definition'=definition) THEN RETURN 'incompatible existing constraint'; END IF;
            IF mode='ready' AND NOT actual.convalidated THEN RETURN 'unvalidated constraint'; END IF;
            IF actual.conindid<>0 AND actual.contype IN ('p','u') AND NOT EXISTS(SELECT FROM pg_index
                WHERE indexrelid=actual.conindid AND indisvalid AND indisready AND indislive) THEN RETURN 'invalid constraint index'; END IF;
        END LOOP;
    END LOOP;
    -- Enumerate EVERY UNIQUE index, not just expected names. Recognized p/u constraints
    -- require their exact default btree backing representation. Standalone equivalents
    -- may differ ONLY in name from a declared required UNIQUE index; no other rule is inferred.
    FOREACH tbl IN ARRAY tables LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NULL THEN CONTINUE; END IF;
        FOR actual IN SELECT i.*,c.relname,c.relkind,c.relowner,a.amname,
            (SELECT count(*) FROM pg_constraint x WHERE x.conindid=i.indexrelid AND x.contype IN ('p','u')) AS associations
            FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid JOIN pg_am a ON a.oid=c.relam
            WHERE i.indrelid=relation AND i.indisunique LOOP
            IF actual.relkind<>'i' OR actual.relowner<>expected_owner OR actual.amname<>'btree'
                OR NOT actual.indisvalid OR NOT actual.indisready OR NOT actual.indislive OR NOT actual.indimmediate
                OR actual.indisexclusion OR actual.indnullsnotdistinct OR actual.indnatts<>actual.indnkeyatts THEN
                RETURN 'incompatible UNIQUE index metadata';
            END IF;
            IF actual.associations>0 THEN
                SELECT coalesce(representations->>pg_get_constraintdef(c.oid,true),pg_get_constraintdef(c.oid,true)),c.contype INTO definition,constraint_type FROM pg_constraint c
                    WHERE c.conindid=actual.indexrelid AND c.conrelid=relation AND c.contype IN ('p','u');
                IF NOT FOUND OR actual.associations<>1 OR actual.indisprimary<>(constraint_type='p')
                    OR NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'allowedConstraints') allowed
                        WHERE allowed->>'table'=tbl AND allowed->>'definition'=definition)
                    OR coalesce(representations->>pg_get_indexdef(actual.indexrelid),pg_get_indexdef(actual.indexrelid))<>format('CREATE UNIQUE INDEX %I ON __SCHEMA__.%I USING btree %s',
                        actual.relname,tbl,substring(definition FROM position('(' IN definition))) THEN
                    RETURN 'incompatible UNIQUE constraint backing index';
                END IF;
            ELSE
                IF actual.indisprimary OR NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'indexes') spec
                    WHERE spec->>'table'=tbl AND (spec->>'unique')::boolean
                    AND coalesce(representations->>pg_get_indexdef(actual.indexrelid),pg_get_indexdef(actual.indexrelid))=format('CREATE UNIQUE INDEX %I',actual.relname)
                        || substring(spec->>'definition' FROM length(format('CREATE UNIQUE INDEX %I',spec->>'name'))+1)) THEN
                    RETURN 'unrecognized standalone UNIQUE index';
                END IF;
            END IF;
        END LOOP;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'requiredConstraints') LOOP
        relation := to_regclass(format('__SCHEMA__.%I',item->>'table'));
        IF relation IS NULL THEN CONTINUE; END IF;
        IF EXISTS(SELECT FROM pg_constraint WHERE conrelid=relation AND conname=item->>'name'
            AND regexp_replace(coalesce(representations->>pg_get_constraintdef(oid,true),pg_get_constraintdef(oid,true)),' NOT VALID$','')<>item->>'definition') THEN
            RETURN 'conflicting canonical constraint';
        END IF;
        IF mode='ready' AND NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid=relation AND convalidated
            AND coalesce(representations->>pg_get_constraintdef(oid,true),pg_get_constraintdef(oid,true))=item->>'definition') THEN RETURN 'missing required constraint'; END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'indexes') LOOP
        SELECT c.oid,x.* INTO actual FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
            LEFT JOIN pg_index x ON x.indexrelid=c.oid WHERE n.nspname='__SCHEMA__' AND c.relname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing required index'; END IF;
        ELSIF actual.indexrelid IS NULL OR NOT actual.indisvalid OR NOT actual.indisready OR NOT actual.indislive
            OR actual.indisunique<>(item->>'unique')::boolean OR coalesce(representations->>pg_get_indexdef(actual.oid),pg_get_indexdef(actual.oid))<>item->>'definition' THEN
            RETURN 'incompatible or invalid index';
        END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'functions') LOOP
        SELECT p.*,l.lanname INTO actual FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='__SCHEMA__' AND p.proname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing guard function'; END IF;
            CONTINUE;
        END IF;
        IF (SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            WHERE n.nspname='__SCHEMA__' AND p.proname=item->>'name')<>1
            OR actual.pronargs<>0 OR actual.prorettype<>'trigger'::regtype OR actual.prokind<>'f'
            OR actual.prosecdef OR actual.proowner<>expected_owner OR actual.lanname<>'plpgsql'
            OR actual.provolatile<>'v' OR actual.proparallel<>'u' OR actual.proisstrict OR actual.proretset OR actual.proleakproof
            OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=__SCHEMA__, pg_catalog, pg_temp']::text[]
            OR md5(replace(actual.prosrc,E'\r\n',E'\n'))<>item->>'md5' THEN RETURN 'incompatible guard function'; END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'triggers') LOOP
        relation := to_regclass(format('__SCHEMA__.%I',item->>'table'));
        IF relation IS NULL THEN CONTINUE; END IF;
        IF EXISTS(SELECT FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
            WHERE n.nspname='__SCHEMA__' AND c.relname=ANY(tables) AND t.tgname=item->>'name' AND t.tgrelid<>relation) THEN
            RETURN 'incompatible trigger table';
        END IF;
        SELECT t.*,p.proname,n.nspname INTO actual FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid
            JOIN pg_namespace n ON n.oid=p.pronamespace WHERE t.tgrelid=relation AND t.tgname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing guard trigger'; END IF;
        ELSIF actual.tgisinternal OR actual.tgenabled NOT IN ('O','A') OR actual.tgtype<>(item->>'type')::integer
            OR actual.proname<>item->>'function' OR actual.nspname<>'__SCHEMA__'
            OR actual.tgnargs<>0 OR cardinality(actual.tgattr::smallint[])<>0 OR actual.tgqual IS NOT NULL
            OR actual.tgoldtable IS NOT NULL OR actual.tgnewtable IS NOT NULL
            OR actual.tgdeferrable<>(item->>'deferrable')::boolean OR actual.tginitdeferred<>(item->>'deferred')::boolean
            OR (actual.tgconstraint<>0)<>(item->>'deferrable')::boolean THEN RETURN 'incompatible trigger binding or firing mode'; END IF;
    END LOOP;
    IF mode='ready' THEN
        IF NOT has_schema_privilege(current_user,'__SCHEMA__','USAGE') THEN RETURN 'backend schema access missing'; END IF;
        FOR actual IN SELECT p.* FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kg_immutable','kg_source_guard','kg_latest_required','kg_revision_guard','kg_chunk_guard','kg_schema_problem') LOOP
            IF EXISTS(SELECT FROM aclexplode(coalesce(actual.proacl,acldefault('f',actual.proowner))) a WHERE a.grantee=0) THEN
                RETURN 'PUBLIC function execution remains';
            END IF;
            FOR browser IN SELECT r.oid FROM pg_roles r WHERE r.rolname IN ('anon','authenticated')
                OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'SET')) LOOP
                IF has_function_privilege(browser.oid,actual.oid,'EXECUTE') THEN RETURN 'effective browser function execution remains'; END IF;
            END LOOP;
        END LOOP;
    END IF;
    RETURN NULL;
END
$trusted_body$,chr(13)||chr(10),chr(10))))) THEN
      RAISE EXCEPTION 'PGCAT_UNTRUSTED_BASE';
    END IF;
    IF NOT EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
      WHERE n.nspname='__SCHEMA__' AND p.oid=to_regprocedure('__SCHEMA__.korg2_schema_problem()')
      AND p.proowner=owner_id AND NOT p.prosecdef AND p.prokind='f' AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
      AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u'
      AND p.prorettype='text'::regtype AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql')
      AND (SELECT count(*) FROM pg_proc other WHERE other.pronamespace=p.pronamespace AND other.proname=p.proname)=1
      AND NOT EXISTS(SELECT FROM aclexplode(coalesce(p.proacl,acldefault('f',p.proowner))) WHERE grantee<>p.proowner)
      AND md5(replace(p.prosrc,chr(13)||chr(10),chr(10))) IN (md5(replace($trusted_body$
DECLARE
contract constant jsonb := $contract${
  "columns": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "revision_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "reviewer_user_id",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assigned_by",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assigned_at",
      "type": "timestamp with time zone",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assignment_reason",
      "type": "text",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "version",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "status",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closed_at",
      "type": "timestamp with time zone",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closed_by",
      "type": "bigint",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closure_reason",
      "type": "text",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "replaces_assignment_id",
      "type": "uuid",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "assignment_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "revision_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "reviewer_user_id",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "decided_at",
      "type": "timestamp with time zone",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "outcome",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "reason",
      "type": "text",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "assessed_tier",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "tier_rationale",
      "type": "text",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "conflict_of_interest_declared",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_source",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_faithfulness",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_applicability",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "chunk_comments",
      "type": "jsonb",
      "not_null": true
    }
  ],
  "constraints": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_actor",
      "definition": "FOREIGN KEY (assigned_by) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_closer",
      "definition": "FOREIGN KEY (closed_by) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_link",
      "definition": "TRIGGER DEFERRABLE INITIALLY DEFERRED"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_previous",
      "definition": "FOREIGN KEY (replaces_assignment_id, revision_id) REFERENCES __SCHEMA__.knowledge_review_assignment(id, revision_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_reviewer",
      "definition": "FOREIGN KEY (reviewer_user_id) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision",
      "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_tuple",
      "definition": "UNIQUE (id, revision_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_state",
      "definition": "CHECK ((((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'COMPLETED'::character varying, 'REPLACED'::character varying, 'CANCELLED'::character varying])::text[])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_tuple",
      "definition": "UNIQUE (id, revision_id, reviewer_user_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "knowledge_review_assignment_pkey",
      "definition": "PRIMARY KEY (id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_assignment",
      "definition": "UNIQUE (assignment_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_link",
      "definition": "TRIGGER DEFERRABLE INITIALLY DEFERRED"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_reviewer",
      "definition": "FOREIGN KEY (reviewer_user_id) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision",
      "definition": "UNIQUE (revision_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision_fk",
      "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_tuple",
      "definition": "FOREIGN KEY (assignment_id, revision_id, reviewer_user_id) REFERENCES __SCHEMA__.knowledge_review_assignment(id, revision_id, reviewer_user_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_values",
      "definition": "CHECK ((((outcome)::text = ANY ((ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'REJECTED'::character varying])::text[])) AND ((assessed_tier)::text = ANY ((ARRAY['A'::character varying, 'B'::character varying, 'C'::character varying, 'D'::character varying, 'E'::character varying, 'UNKNOWN'::character varying])::text[])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "knowledge_review_decision_pkey",
      "definition": "PRIMARY KEY (id)"
    }
  ],
  "indexes": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_actor_index",
      "definition": "CREATE INDEX kg2_assignment_actor_index ON __SCHEMA__.knowledge_review_assignment USING btree (assigned_by)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_closer_index",
      "definition": "CREATE INDEX kg2_assignment_closer_index ON __SCHEMA__.knowledge_review_assignment USING btree (closed_by)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_previous_index",
      "definition": "CREATE INDEX kg2_assignment_previous_index ON __SCHEMA__.knowledge_review_assignment USING btree (replaces_assignment_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_index",
      "definition": "CREATE INDEX kg2_assignment_revision_index ON __SCHEMA__.knowledge_review_assignment USING btree (revision_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_tuple",
      "definition": "CREATE UNIQUE INDEX kg2_assignment_revision_tuple ON __SCHEMA__.knowledge_review_assignment USING btree (id, revision_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_tuple",
      "definition": "CREATE UNIQUE INDEX kg2_assignment_tuple ON __SCHEMA__.knowledge_review_assignment USING btree (id, revision_id, reviewer_user_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_one_active_assignment",
      "definition": "CREATE UNIQUE INDEX kg2_one_active_assignment ON __SCHEMA__.knowledge_review_assignment USING btree (revision_id) WHERE ((status)::text = 'ACTIVE'::text)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_reviewer_queue",
      "definition": "CREATE INDEX kg2_reviewer_queue ON __SCHEMA__.knowledge_review_assignment USING btree (reviewer_user_id, status, assigned_at DESC, id DESC)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "knowledge_review_assignment_pkey",
      "definition": "CREATE UNIQUE INDEX knowledge_review_assignment_pkey ON __SCHEMA__.knowledge_review_assignment USING btree (id)",
      "is_unique": true,
      "is_primary": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_assignment",
      "definition": "CREATE UNIQUE INDEX kg2_decision_assignment ON __SCHEMA__.knowledge_review_decision USING btree (assignment_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_reviewer_index",
      "definition": "CREATE INDEX kg2_decision_reviewer_index ON __SCHEMA__.knowledge_review_decision USING btree (reviewer_user_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision",
      "definition": "CREATE UNIQUE INDEX kg2_decision_revision ON __SCHEMA__.knowledge_review_decision USING btree (revision_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "knowledge_review_decision_pkey",
      "definition": "CREATE UNIQUE INDEX knowledge_review_decision_pkey ON __SCHEMA__.knowledge_review_decision USING btree (id)",
      "is_unique": true,
      "is_primary": true
    }
  ],
  "triggers": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_guard",
      "bits": 31,
      "function": "kg2_assignment_guard",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_link",
      "bits": 21,
      "function": "kg2_workflow_link",
      "deferrable": true,
      "initially_deferred": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_no_truncate",
      "bits": 34,
      "function": "kg_immutable",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_guard",
      "bits": 7,
      "function": "kg2_decision_guard",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_immutable",
      "bits": 58,
      "function": "kg_immutable",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_link",
      "bits": 5,
      "function": "kg2_workflow_link",
      "deferrable": true,
      "initially_deferred": true
    }
  ],
  "functions": [
    {
      "name": "kg2_assignment_guard",
      "hash": "89163a844159e8e304284d4fd4696d69"
    },
    {
      "name": "kg2_decision_guard",
      "hash": "e7a60a8f960f8e823b34032f31cac039"
    },
    {
      "name": "kg2_workflow_link",
      "hash": "d0c045992afaae002c8a52d236be39f3"
    }
  ]
}$contract$;
 t
oid; owner_id
oid; item
jsonb; tab
text; actual
record; role_row
record;
BEGIN
 owner_id
:=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source'));
 FOREACH
tab IN ARRAY ARRAY['knowledge_review_assignment','knowledge_review_decision'] LOOP
  t:=to_regclass(format('%I.%I','__SCHEMA__',tab));
  IF
t IS NULL OR NOT EXISTS(SELECT FROM pg_class WHERE oid=t AND relkind='r' AND relowner=owner_id AND relrowsecurity AND NOT relforcerowsecurity AND NOT relispartition) THEN RETURN 'missing or incompatible workflow table';
END IF;
  IF
EXISTS(SELECT FROM pg_policy WHERE polrelid=t) THEN RETURN 'unreviewed workflow policy';
END IF;
  IF
EXISTS(SELECT FROM pg_class WHERE oid=t AND EXISTS(SELECT FROM aclexplode(coalesce(relacl,acldefault('r',relowner))) WHERE grantee=0)) THEN RETURN 'public table privilege';
END IF;
FOR role_row IN SELECT role_catalog.oid,role_catalog.rolname,role_catalog.rolsuper FROM pg_roles role_catalog WHERE role_catalog.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,role_catalog.oid,'MEMBER')) LOOP
   IF role_row.rolsuper OR pg_has_role(role_row.oid,owner_id,'MEMBER') OR has_table_privilege(role_row.oid,t,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER,MAINTAIN') OR has_any_column_privilege(role_row.oid,t,'SELECT,INSERT,UPDATE,REFERENCES') THEN RETURN 'browser table privilege';
END IF;
END LOOP;
  IF
(
SELECT count(*)
FROM pg_attribute
WHERE attrelid = t
  AND attnum > 0
  AND NOT attisdropped)<>(SELECT count(*) FROM jsonb_array_elements(contract->'columns') e WHERE e->>'table_name'=tab) THEN RETURN 'unexpected workflow column';
END IF;
  IF
EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid=t AND NOT (tab='knowledge_review_decision' AND c.conname='korg_decision_required' AND c.contype='t') AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'constraints') e WHERE e->>'table_name'=tab AND e->>'name'=c.conname)) THEN RETURN 'unexpected workflow constraint';
END IF;
  IF
EXISTS(SELECT FROM pg_index i JOIN pg_class k ON k.oid=i.indexrelid WHERE i.indrelid=t AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'indexes') e WHERE e->>'table_name'=tab AND e->>'name'=k.relname)) THEN RETURN 'unexpected workflow index';
END IF;
  IF
EXISTS(SELECT FROM pg_trigger g WHERE g.tgrelid=t AND NOT g.tgisinternal AND NOT (tab='knowledge_review_decision' AND g.tgname='korg_decision_required') AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'triggers') e WHERE e->>'table_name'=tab AND e->>'name'=g.tgname)) THEN RETURN 'unexpected workflow trigger';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'columns') LOOP IF NOT EXISTS(SELECT FROM pg_attribute a WHERE a.attrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND a.attname=item->>'name'
    AND format_type(a.atttypid,a.atttypmod)=item->>'type' AND a.attnotnull=(item->>'not_null')::boolean AND a.attnum>0 AND NOT a.attisdropped AND a.attgenerated='' AND a.attidentity=''
    AND NOT EXISTS(SELECT FROM pg_attrdef d WHERE d.adrelid=a.attrelid AND d.adnum=a.attnum)) THEN RETURN 'workflow column drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'constraints') LOOP IF NOT EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND c.conname=item->>'name' AND c.convalidated AND c.conislocal AND c.coninhcount=0 AND pg_get_constraintdef(c.oid,false)=item->>'definition') THEN RETURN 'workflow constraint drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'indexes') LOOP IF NOT EXISTS(SELECT FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid WHERE i.indrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND c.relname=item->>'name'
   AND i.indisvalid AND i.indisready AND i.indislive AND i.indisunique=(item->>'is_unique')::boolean AND i.indisprimary=(item->>'is_primary')::boolean AND NOT i.indnullsnotdistinct AND pg_get_indexdef(i.indexrelid)=item->>'definition') THEN RETURN 'workflow index drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'functions') LOOP
SELECT p.*, l.lanname
INTO actual
FROM pg_proc p
         JOIN pg_namespace n ON n.oid = p.pronamespace
         JOIN pg_language l ON l.oid = p.prolang
WHERE n.nspname = '__SCHEMA__'
  AND p.proname = item ->>'name';
IF
NOT FOUND THEN RETURN 'workflow function missing';
END IF;
  IF
actual.pronargs<>0 OR actual.prorettype<>'trigger'::regtype OR actual.prosecdef OR actual.prokind<>'f' OR actual.lanname<>'plpgsql' OR actual.proowner<>owner_id
   OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=__SCHEMA__, pg_catalog, pg_temp']::text[]
   OR md5(replace(replace(actual.prosrc,chr(13)||chr(10),chr(10)),'__SCHEMA__',repeat(chr(95),2)||'SCHEMA'||repeat(chr(95),2)))<>item->>'hash' THEN RETURN 'workflow function drift';
END IF;
  IF
EXISTS(SELECT FROM aclexplode(coalesce(actual.proacl,acldefault('f',actual.proowner))) WHERE grantee=0) THEN RETURN 'public function privilege';
END IF;
FOR role_row IN SELECT role_catalog.oid,role_catalog.rolname,role_catalog.rolsuper FROM pg_roles role_catalog WHERE role_catalog.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,role_catalog.oid,'MEMBER')) LOOP
   IF has_function_privilege(role_row.oid,actual.oid,'EXECUTE') THEN RETURN 'browser function privilege';
END IF;
END LOOP;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'triggers') LOOP IF NOT EXISTS(SELECT FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid WHERE t.tgrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name'))
   AND t.tgname=item->>'name' AND t.tgtype=(item->>'bits')::int AND t.tgenabled IN ('O','A') AND t.tgqual IS NULL AND t.tgnargs=0 AND t.tgattr=''::int2vector
   AND t.tgdeferrable=(item->>'deferrable')::boolean AND t.tginitdeferred=(item->>'initially_deferred')::boolean AND t.tgparentid=0 AND t.tgoldtable IS NULL AND t.tgnewtable IS NULL
   AND p.pronamespace='__SCHEMA__'::regnamespace AND p.proname=item->>'function' AND p.pronargs=0) THEN RETURN 'workflow trigger drift';
END IF;
END LOOP;
RETURN NULL;
END $trusted_body$,chr(13)||chr(10),chr(10))),md5(replace($trusted_body$
DECLARE
    representations constant jsonb := $pg17_representations${"((((role)::text = ANY (ARRAY[('ADMIN'::character varying)::text, ('EXPERT'::character varying)::text])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))": "((((role)::text = ANY ((ARRAY['ADMIN'::character varying, 'EXPERT'::character varying])::text[])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))", "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying::text, 'FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying::text, 'XIET_NUOC'::character varying::text, 'RA_HOA'::character varying::text, 'DAU_TRAI'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'CHIN_THU_HOACH'::character varying::text]))))": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))", "CHECK (((((actor_kind)::text = 'ADMIN'::text) AND (actor_user_id IS NOT NULL) AND (request_id IS NOT NULL) AND (request_fingerprint IS NOT NULL) AND ((request_fingerprint)::text ~ '^[a-f0-9]{64}$'::text) AND (operation IS NOT NULL) AND ((operation)::text = ANY (ARRAY[('PUBLISH'::character varying)::text, ('RETRY_INDEX'::character varying)::text, ('REVOKE'::character varying)::text, ('RETRY_CLEANUP'::character varying)::text])) AND (response_status IS NOT NULL) AND (response_status = ANY (ARRAY[200, 202])) AND (response_snapshot IS NOT NULL) AND (reason IS NOT NULL)) OR (((actor_kind)::text = 'WORKER'::text) AND (actor_user_id IS NULL) AND (request_id IS NULL) AND (request_fingerprint IS NULL) AND (operation IS NULL) AND (response_status IS NULL) AND (response_snapshot IS NULL))))": "CHECK (((((actor_kind)::text = 'ADMIN'::text) AND (actor_user_id IS NOT NULL) AND (request_id IS NOT NULL) AND (request_fingerprint IS NOT NULL) AND ((request_fingerprint)::text ~ '^[a-f0-9]{64}$'::text) AND (operation IS NOT NULL) AND ((operation)::text = ANY ((ARRAY['PUBLISH'::character varying, 'RETRY_INDEX'::character varying, 'REVOKE'::character varying, 'RETRY_CLEANUP'::character varying])::text[])) AND (response_status IS NOT NULL) AND (response_status = ANY (ARRAY[200, 202])) AND (response_snapshot IS NOT NULL) AND (reason IS NOT NULL)) OR (((actor_kind)::text = 'WORKER'::text) AND (actor_user_id IS NULL) AND (request_id IS NULL) AND (request_fingerprint IS NULL) AND (operation IS NULL) AND (response_status IS NULL) AND (response_snapshot IS NULL))))", "CHECK (((((status)::text = 'PENDING'::text) AND (accepted_run_id IS NULL) AND (activated_at IS NULL) AND (superseded_at IS NULL) AND (revoked_at IS NULL)) OR (((status)::text = 'REVOKED'::text) AND (revoked_at IS NOT NULL)) OR (((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text])) AND (accepted_run_id IS NOT NULL) AND (activated_at IS NOT NULL))))": "CHECK (((((status)::text = 'PENDING'::text) AND (accepted_run_id IS NULL) AND (activated_at IS NULL) AND (superseded_at IS NULL) AND (revoked_at IS NULL)) OR (((status)::text = 'REVOKED'::text) AND (revoked_at IS NOT NULL)) OR (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'SUPERSEDED'::character varying])::text[])) AND (accepted_run_id IS NOT NULL) AND (activated_at IS NOT NULL))))", "CHECK ((((outcome)::text = ANY (ARRAY[('APPROVED'::character varying)::text, ('CHANGES_REQUESTED'::character varying)::text, ('REJECTED'::character varying)::text])) AND ((assessed_tier)::text = ANY (ARRAY[('A'::character varying)::text, ('B'::character varying)::text, ('C'::character varying)::text, ('D'::character varying)::text, ('E'::character varying)::text, ('UNKNOWN'::character varying)::text])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))": "CHECK ((((outcome)::text = ANY ((ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'REJECTED'::character varying])::text[])) AND ((assessed_tier)::text = ANY ((ARRAY['A'::character varying, 'B'::character varying, 'C'::character varying, 'D'::character varying, 'E'::character varying, 'UNKNOWN'::character varying])::text[])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))", "CHECK ((((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('COMPLETED'::character varying)::text, ('REPLACED'::character varying)::text, ('CANCELLED'::character varying)::text])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))": "CHECK ((((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'COMPLETED'::character varying, 'REPLACED'::character varying, 'CANCELLED'::character varying])::text[])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))", "CHECK (((action)::text = ANY (ARRAY[('REQUESTED'::character varying)::text, ('RETRY_REQUESTED'::character varying)::text, ('REVOKED'::character varying)::text, ('CLAIMED'::character varying)::text, ('LEASE_EXPIRED'::character varying)::text, ('VERIFIED'::character varying)::text, ('WAITING_GATE'::character varying)::text, ('ACTIVATED'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('JOB_FAILED'::character varying)::text, ('CLEANUP_QUEUED'::character varying)::text, ('CLEANUP_SUCCEEDED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((action)::text = ANY ((ARRAY['REQUESTED'::character varying, 'RETRY_REQUESTED'::character varying, 'REVOKED'::character varying, 'CLAIMED'::character varying, 'LEASE_EXPIRED'::character varying, 'VERIFIED'::character varying, 'WAITING_GATE'::character varying, 'ACTIVATED'::character varying, 'SUPERSEDED'::character varying, 'JOB_FAILED'::character varying, 'CLEANUP_QUEUED'::character varying, 'CLEANUP_SUCCEEDED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (((actor_kind)::text = ANY (ARRAY[('ADMIN'::character varying)::text, ('WORKER'::character varying)::text])))": "CHECK (((actor_kind)::text = ANY ((ARRAY['ADMIN'::character varying, 'WORKER'::character varying])::text[])))", "CHECK (((error_code IS NULL) OR ((error_code)::text = ANY (ARRAY[('EMBEDDING_TIMEOUT'::character varying)::text, ('VECTOR_UNAVAILABLE'::character varying)::text, ('RATE_LIMITED'::character varying)::text, ('MANIFEST_MISMATCH'::character varying)::text, ('FINGERPRINT_MISMATCH'::character varying)::text, ('LEASE_EXPIRED'::character varying)::text, ('CANCELLED'::character varying)::text, ('INELIGIBLE_SNAPSHOT'::character varying)::text, ('CLEANUP_FAILED'::character varying)::text, ('GATE_UNAVAILABLE'::character varying)::text, ('RETRY_EXHAUSTED'::character varying)::text]))))": "CHECK (((error_code IS NULL) OR ((error_code)::text = ANY ((ARRAY['EMBEDDING_TIMEOUT'::character varying, 'VECTOR_UNAVAILABLE'::character varying, 'RATE_LIMITED'::character varying, 'MANIFEST_MISMATCH'::character varying, 'FINGERPRINT_MISMATCH'::character varying, 'LEASE_EXPIRED'::character varying, 'CANCELLED'::character varying, 'INELIGIBLE_SNAPSHOT'::character varying, 'CLEANUP_FAILED'::character varying, 'GATE_UNAVAILABLE'::character varying, 'RETRY_EXHAUSTED'::character varying])::text[]))))", "CHECK (((kind)::text = ANY (ARRAY[('INDEX'::character varying)::text, ('CLEANUP'::character varying)::text])))": "CHECK (((kind)::text = ANY ((ARRAY['INDEX'::character varying, 'CLEANUP'::character varying])::text[])))", "CHECK (((new_status IS NULL) OR ((new_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text]))))": "CHECK (((new_status IS NULL) OR ((new_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", "CHECK (((phase)::text = ANY (ARRAY[('VALIDATE'::character varying)::text, ('EMBED'::character varying)::text, ('INDEX'::character varying)::text, ('VERIFY'::character varying)::text, ('ACTIVATE'::character varying)::text, ('CLEANUP'::character varying)::text])))": "CHECK (((phase)::text = ANY ((ARRAY['VALIDATE'::character varying, 'EMBED'::character varying, 'INDEX'::character varying, 'VERIFY'::character varying, 'ACTIVATE'::character varying, 'CLEANUP'::character varying])::text[])))", "CHECK (((previous_status IS NULL) OR ((previous_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text]))))": "CHECK (((previous_status IS NULL) OR ((previous_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", "CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[])))", "CHECK (((status)::text = ANY (ARRAY[('QUEUED'::character varying)::text, ('RUNNING'::character varying)::text, ('RETRY_WAIT'::character varying)::text, ('WAITING_GATE'::character varying)::text, ('SUCCEEDED'::character varying)::text, ('FAILED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (((status)::text = ANY (ARRAY[('RUNNING'::character varying)::text, ('VERIFIED'::character varying)::text, ('SUCCEEDED'::character varying)::text, ('FAILED'::character varying)::text, ('EXPIRED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['RUNNING'::character varying, 'VERIFIED'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'EXPIRED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying::text, 'DRAFT_SAVED'::character varying::text, 'REVISION_CREATED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text, 'ASSIGNED'::character varying::text, 'REASSIGNED'::character varying::text, 'DECIDED'::character varying::text]))": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))", "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying::text, 'DAU_TRAI'::character varying::text, 'KIEN_THIET_CO_BAN'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'RA_HOA'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'XIET_NUOC'::character varying::text]))": "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying, 'DAU_TRAI'::character varying, 'KIEN_THIET_CO_BAN'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'RA_HOA'::character varying, 'TRUOC_THU_HOACH'::character varying, 'XIET_NUOC'::character varying]::text[]))", "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying::text, 'XIET_NUOC'::character varying::text, 'RA_HOA'::character varying::text, 'DAU_TRAI'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'CHIN_THU_HOACH'::character varying::text]))": "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))", "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text, 'IRRIGATION'::character varying::text]))": "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying, 'GENERAL'::character varying, 'IRRIGATION'::character varying]::text[]))", "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying::text, 'FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text]))": "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[]))", "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY (ARRAY[('DRAFT'::character varying)::text, ('SUBMITTED'::character varying)::text, ('IN_REVIEW'::character varying)::text]))": "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying])::text[]))", "CREATE UNIQUE INDEX kp_one_live_job ON __SCHEMA__.knowledge_publication_job USING btree (publication_id) WHERE ((status)::text = ANY (ARRAY[('QUEUED'::character varying)::text, ('RUNNING'::character varying)::text, ('RETRY_WAIT'::character varying)::text, ('WAITING_GATE'::character varying)::text]))": "CREATE UNIQUE INDEX kp_one_live_job ON __SCHEMA__.knowledge_publication_job USING btree (publication_id) WHERE ((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying])::text[]))"}$pg17_representations$::jsonb;
contract constant jsonb := $contract${
  "columns": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "revision_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "reviewer_user_id",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assigned_by",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assigned_at",
      "type": "timestamp with time zone",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assignment_reason",
      "type": "text",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "version",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "status",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closed_at",
      "type": "timestamp with time zone",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closed_by",
      "type": "bigint",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closure_reason",
      "type": "text",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "replaces_assignment_id",
      "type": "uuid",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "assignment_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "revision_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "reviewer_user_id",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "decided_at",
      "type": "timestamp with time zone",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "outcome",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "reason",
      "type": "text",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "assessed_tier",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "tier_rationale",
      "type": "text",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "conflict_of_interest_declared",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_source",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_faithfulness",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_applicability",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "chunk_comments",
      "type": "jsonb",
      "not_null": true
    }
  ],
  "constraints": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_actor",
      "definition": "FOREIGN KEY (assigned_by) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_closer",
      "definition": "FOREIGN KEY (closed_by) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_link",
      "definition": "TRIGGER DEFERRABLE INITIALLY DEFERRED"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_previous",
      "definition": "FOREIGN KEY (replaces_assignment_id, revision_id) REFERENCES __SCHEMA__.knowledge_review_assignment(id, revision_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_reviewer",
      "definition": "FOREIGN KEY (reviewer_user_id) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision",
      "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_tuple",
      "definition": "UNIQUE (id, revision_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_state",
      "definition": "CHECK ((((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'COMPLETED'::character varying, 'REPLACED'::character varying, 'CANCELLED'::character varying])::text[])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_tuple",
      "definition": "UNIQUE (id, revision_id, reviewer_user_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "knowledge_review_assignment_pkey",
      "definition": "PRIMARY KEY (id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_assignment",
      "definition": "UNIQUE (assignment_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_link",
      "definition": "TRIGGER DEFERRABLE INITIALLY DEFERRED"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_reviewer",
      "definition": "FOREIGN KEY (reviewer_user_id) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision",
      "definition": "UNIQUE (revision_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision_fk",
      "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_tuple",
      "definition": "FOREIGN KEY (assignment_id, revision_id, reviewer_user_id) REFERENCES __SCHEMA__.knowledge_review_assignment(id, revision_id, reviewer_user_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_values",
      "definition": "CHECK ((((outcome)::text = ANY ((ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'REJECTED'::character varying])::text[])) AND ((assessed_tier)::text = ANY ((ARRAY['A'::character varying, 'B'::character varying, 'C'::character varying, 'D'::character varying, 'E'::character varying, 'UNKNOWN'::character varying])::text[])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "knowledge_review_decision_pkey",
      "definition": "PRIMARY KEY (id)"
    }
  ],
  "indexes": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_actor_index",
      "definition": "CREATE INDEX kg2_assignment_actor_index ON __SCHEMA__.knowledge_review_assignment USING btree (assigned_by)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_closer_index",
      "definition": "CREATE INDEX kg2_assignment_closer_index ON __SCHEMA__.knowledge_review_assignment USING btree (closed_by)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_previous_index",
      "definition": "CREATE INDEX kg2_assignment_previous_index ON __SCHEMA__.knowledge_review_assignment USING btree (replaces_assignment_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_index",
      "definition": "CREATE INDEX kg2_assignment_revision_index ON __SCHEMA__.knowledge_review_assignment USING btree (revision_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_tuple",
      "definition": "CREATE UNIQUE INDEX kg2_assignment_revision_tuple ON __SCHEMA__.knowledge_review_assignment USING btree (id, revision_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_tuple",
      "definition": "CREATE UNIQUE INDEX kg2_assignment_tuple ON __SCHEMA__.knowledge_review_assignment USING btree (id, revision_id, reviewer_user_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_one_active_assignment",
      "definition": "CREATE UNIQUE INDEX kg2_one_active_assignment ON __SCHEMA__.knowledge_review_assignment USING btree (revision_id) WHERE ((status)::text = 'ACTIVE'::text)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_reviewer_queue",
      "definition": "CREATE INDEX kg2_reviewer_queue ON __SCHEMA__.knowledge_review_assignment USING btree (reviewer_user_id, status, assigned_at DESC, id DESC)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "knowledge_review_assignment_pkey",
      "definition": "CREATE UNIQUE INDEX knowledge_review_assignment_pkey ON __SCHEMA__.knowledge_review_assignment USING btree (id)",
      "is_unique": true,
      "is_primary": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_assignment",
      "definition": "CREATE UNIQUE INDEX kg2_decision_assignment ON __SCHEMA__.knowledge_review_decision USING btree (assignment_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_reviewer_index",
      "definition": "CREATE INDEX kg2_decision_reviewer_index ON __SCHEMA__.knowledge_review_decision USING btree (reviewer_user_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision",
      "definition": "CREATE UNIQUE INDEX kg2_decision_revision ON __SCHEMA__.knowledge_review_decision USING btree (revision_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "knowledge_review_decision_pkey",
      "definition": "CREATE UNIQUE INDEX knowledge_review_decision_pkey ON __SCHEMA__.knowledge_review_decision USING btree (id)",
      "is_unique": true,
      "is_primary": true
    }
  ],
  "triggers": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_guard",
      "bits": 31,
      "function": "kg2_assignment_guard",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_link",
      "bits": 21,
      "function": "kg2_workflow_link",
      "deferrable": true,
      "initially_deferred": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_no_truncate",
      "bits": 34,
      "function": "kg_immutable",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_guard",
      "bits": 7,
      "function": "kg2_decision_guard",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_immutable",
      "bits": 58,
      "function": "kg_immutable",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_link",
      "bits": 5,
      "function": "kg2_workflow_link",
      "deferrable": true,
      "initially_deferred": true
    }
  ],
  "functions": [
    {
      "name": "kg2_assignment_guard",
      "hash": "89163a844159e8e304284d4fd4696d69"
    },
    {
      "name": "kg2_decision_guard",
      "hash": "e7a60a8f960f8e823b34032f31cac039"
    },
    {
      "name": "kg2_workflow_link",
      "hash": "d0c045992afaae002c8a52d236be39f3"
    }
  ]
}$contract$;
 t
oid; owner_id
oid; item
jsonb; tab
text; actual
record; role_row
record;
BEGIN
 owner_id
:=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source'));
 FOREACH
tab IN ARRAY ARRAY['knowledge_review_assignment','knowledge_review_decision'] LOOP
  t:=to_regclass(format('%I.%I','__SCHEMA__',tab));
  IF
t IS NULL OR NOT EXISTS(SELECT FROM pg_class WHERE oid=t AND relkind='r' AND relowner=owner_id AND relrowsecurity AND NOT relforcerowsecurity AND NOT relispartition) THEN RETURN 'missing or incompatible workflow table';
END IF;
  IF
EXISTS(SELECT FROM pg_policy WHERE polrelid=t) THEN RETURN 'unreviewed workflow policy';
END IF;
  IF
EXISTS(SELECT FROM pg_class WHERE oid=t AND EXISTS(SELECT FROM aclexplode(coalesce(relacl,acldefault('r',relowner))) WHERE grantee=0)) THEN RETURN 'public table privilege';
END IF;
FOR role_row IN SELECT role_catalog.oid,role_catalog.rolname,role_catalog.rolsuper FROM pg_roles role_catalog WHERE role_catalog.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,role_catalog.oid,'MEMBER')) LOOP
   IF role_row.rolsuper OR pg_has_role(role_row.oid,owner_id,'MEMBER') OR has_table_privilege(role_row.oid,t,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER,MAINTAIN') OR has_any_column_privilege(role_row.oid,t,'SELECT,INSERT,UPDATE,REFERENCES') THEN RETURN 'browser table privilege';
END IF;
END LOOP;
  IF
(
SELECT count(*)
FROM pg_attribute
WHERE attrelid = t
  AND attnum > 0
  AND NOT attisdropped)<>(SELECT count(*) FROM jsonb_array_elements(contract->'columns') e WHERE e->>'table_name'=tab) THEN RETURN 'unexpected workflow column';
END IF;
  IF
EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid=t AND NOT (tab='knowledge_review_decision' AND c.conname='korg_decision_required' AND c.contype='t') AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'constraints') e WHERE e->>'table_name'=tab AND e->>'name'=c.conname)) THEN RETURN 'unexpected workflow constraint';
END IF;
  IF
EXISTS(SELECT FROM pg_index i JOIN pg_class k ON k.oid=i.indexrelid WHERE i.indrelid=t AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'indexes') e WHERE e->>'table_name'=tab AND e->>'name'=k.relname)) THEN RETURN 'unexpected workflow index';
END IF;
  IF
EXISTS(SELECT FROM pg_trigger g WHERE g.tgrelid=t AND NOT g.tgisinternal AND NOT (tab='knowledge_review_decision' AND g.tgname='korg_decision_required') AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'triggers') e WHERE e->>'table_name'=tab AND e->>'name'=g.tgname)) THEN RETURN 'unexpected workflow trigger';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'columns') LOOP IF NOT EXISTS(SELECT FROM pg_attribute a WHERE a.attrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND a.attname=item->>'name'
    AND format_type(a.atttypid,a.atttypmod)=item->>'type' AND a.attnotnull=(item->>'not_null')::boolean AND a.attnum>0 AND NOT a.attisdropped AND a.attgenerated='' AND a.attidentity=''
    AND NOT EXISTS(SELECT FROM pg_attrdef d WHERE d.adrelid=a.attrelid AND d.adnum=a.attnum)) THEN RETURN 'workflow column drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'constraints') LOOP IF NOT EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND c.conname=item->>'name' AND c.convalidated AND c.conislocal AND c.coninhcount=0 AND coalesce(representations->>pg_get_constraintdef(c.oid,false),pg_get_constraintdef(c.oid,false))=item->>'definition') THEN RETURN 'workflow constraint drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'indexes') LOOP IF NOT EXISTS(SELECT FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid WHERE i.indrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND c.relname=item->>'name'
   AND i.indisvalid AND i.indisready AND i.indislive AND i.indisunique=(item->>'is_unique')::boolean AND i.indisprimary=(item->>'is_primary')::boolean AND NOT i.indnullsnotdistinct AND coalesce(representations->>pg_get_indexdef(i.indexrelid),pg_get_indexdef(i.indexrelid))=item->>'definition') THEN RETURN 'workflow index drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'functions') LOOP
SELECT p.*, l.lanname
INTO actual
FROM pg_proc p
         JOIN pg_namespace n ON n.oid = p.pronamespace
         JOIN pg_language l ON l.oid = p.prolang
WHERE n.nspname = '__SCHEMA__'
  AND p.proname = item ->>'name';
IF
NOT FOUND THEN RETURN 'workflow function missing';
END IF;
  IF
actual.pronargs<>0 OR actual.prorettype<>'trigger'::regtype OR actual.prosecdef OR actual.prokind<>'f' OR actual.lanname<>'plpgsql' OR actual.proowner<>owner_id
   OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=__SCHEMA__, pg_catalog, pg_temp']::text[]
   OR md5(replace(replace(actual.prosrc,chr(13)||chr(10),chr(10)),'__SCHEMA__',repeat(chr(95),2)||'SCHEMA'||repeat(chr(95),2)))<>item->>'hash' THEN RETURN 'workflow function drift';
END IF;
  IF
EXISTS(SELECT FROM aclexplode(coalesce(actual.proacl,acldefault('f',actual.proowner))) WHERE grantee=0) THEN RETURN 'public function privilege';
END IF;
FOR role_row IN SELECT role_catalog.oid,role_catalog.rolname,role_catalog.rolsuper FROM pg_roles role_catalog WHERE role_catalog.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,role_catalog.oid,'MEMBER')) LOOP
   IF has_function_privilege(role_row.oid,actual.oid,'EXECUTE') THEN RETURN 'browser function privilege';
END IF;
END LOOP;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'triggers') LOOP IF NOT EXISTS(SELECT FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid WHERE t.tgrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name'))
   AND t.tgname=item->>'name' AND t.tgtype=(item->>'bits')::int AND t.tgenabled IN ('O','A') AND t.tgqual IS NULL AND t.tgnargs=0 AND t.tgattr=''::int2vector
   AND t.tgdeferrable=(item->>'deferrable')::boolean AND t.tginitdeferred=(item->>'initially_deferred')::boolean AND t.tgparentid=0 AND t.tgoldtable IS NULL AND t.tgnewtable IS NULL
   AND p.pronamespace='__SCHEMA__'::regnamespace AND p.proname=item->>'function' AND p.pronargs=0) THEN RETURN 'workflow trigger drift';
END IF;
END LOOP;
RETURN NULL;
END $trusted_body$,chr(13)||chr(10),chr(10))))) THEN
      RAISE EXCEPTION 'PGCAT_UNTRUSTED_BASE';
    END IF;
END $pgcat_preflight$;
CREATE OR REPLACE FUNCTION __SCHEMA__.korg_schema_problem(mode text) RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS $origin_bridge$
DECLARE
    representations constant jsonb := $pg17_representations${"((((role)::text = ANY (ARRAY[('ADMIN'::character varying)::text, ('EXPERT'::character varying)::text])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))": "((((role)::text = ANY ((ARRAY['ADMIN'::character varying, 'EXPERT'::character varying])::text[])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))", "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying::text, 'FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying::text, 'XIET_NUOC'::character varying::text, 'RA_HOA'::character varying::text, 'DAU_TRAI'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'CHIN_THU_HOACH'::character varying::text]))))": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))", "CHECK (((((actor_kind)::text = 'ADMIN'::text) AND (actor_user_id IS NOT NULL) AND (request_id IS NOT NULL) AND (request_fingerprint IS NOT NULL) AND ((request_fingerprint)::text ~ '^[a-f0-9]{64}$'::text) AND (operation IS NOT NULL) AND ((operation)::text = ANY (ARRAY[('PUBLISH'::character varying)::text, ('RETRY_INDEX'::character varying)::text, ('REVOKE'::character varying)::text, ('RETRY_CLEANUP'::character varying)::text])) AND (response_status IS NOT NULL) AND (response_status = ANY (ARRAY[200, 202])) AND (response_snapshot IS NOT NULL) AND (reason IS NOT NULL)) OR (((actor_kind)::text = 'WORKER'::text) AND (actor_user_id IS NULL) AND (request_id IS NULL) AND (request_fingerprint IS NULL) AND (operation IS NULL) AND (response_status IS NULL) AND (response_snapshot IS NULL))))": "CHECK (((((actor_kind)::text = 'ADMIN'::text) AND (actor_user_id IS NOT NULL) AND (request_id IS NOT NULL) AND (request_fingerprint IS NOT NULL) AND ((request_fingerprint)::text ~ '^[a-f0-9]{64}$'::text) AND (operation IS NOT NULL) AND ((operation)::text = ANY ((ARRAY['PUBLISH'::character varying, 'RETRY_INDEX'::character varying, 'REVOKE'::character varying, 'RETRY_CLEANUP'::character varying])::text[])) AND (response_status IS NOT NULL) AND (response_status = ANY (ARRAY[200, 202])) AND (response_snapshot IS NOT NULL) AND (reason IS NOT NULL)) OR (((actor_kind)::text = 'WORKER'::text) AND (actor_user_id IS NULL) AND (request_id IS NULL) AND (request_fingerprint IS NULL) AND (operation IS NULL) AND (response_status IS NULL) AND (response_snapshot IS NULL))))", "CHECK (((((status)::text = 'PENDING'::text) AND (accepted_run_id IS NULL) AND (activated_at IS NULL) AND (superseded_at IS NULL) AND (revoked_at IS NULL)) OR (((status)::text = 'REVOKED'::text) AND (revoked_at IS NOT NULL)) OR (((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text])) AND (accepted_run_id IS NOT NULL) AND (activated_at IS NOT NULL))))": "CHECK (((((status)::text = 'PENDING'::text) AND (accepted_run_id IS NULL) AND (activated_at IS NULL) AND (superseded_at IS NULL) AND (revoked_at IS NULL)) OR (((status)::text = 'REVOKED'::text) AND (revoked_at IS NOT NULL)) OR (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'SUPERSEDED'::character varying])::text[])) AND (accepted_run_id IS NOT NULL) AND (activated_at IS NOT NULL))))", "CHECK ((((outcome)::text = ANY (ARRAY[('APPROVED'::character varying)::text, ('CHANGES_REQUESTED'::character varying)::text, ('REJECTED'::character varying)::text])) AND ((assessed_tier)::text = ANY (ARRAY[('A'::character varying)::text, ('B'::character varying)::text, ('C'::character varying)::text, ('D'::character varying)::text, ('E'::character varying)::text, ('UNKNOWN'::character varying)::text])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))": "CHECK ((((outcome)::text = ANY ((ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'REJECTED'::character varying])::text[])) AND ((assessed_tier)::text = ANY ((ARRAY['A'::character varying, 'B'::character varying, 'C'::character varying, 'D'::character varying, 'E'::character varying, 'UNKNOWN'::character varying])::text[])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))", "CHECK ((((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('COMPLETED'::character varying)::text, ('REPLACED'::character varying)::text, ('CANCELLED'::character varying)::text])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))": "CHECK ((((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'COMPLETED'::character varying, 'REPLACED'::character varying, 'CANCELLED'::character varying])::text[])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))", "CHECK (((action)::text = ANY (ARRAY[('REQUESTED'::character varying)::text, ('RETRY_REQUESTED'::character varying)::text, ('REVOKED'::character varying)::text, ('CLAIMED'::character varying)::text, ('LEASE_EXPIRED'::character varying)::text, ('VERIFIED'::character varying)::text, ('WAITING_GATE'::character varying)::text, ('ACTIVATED'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('JOB_FAILED'::character varying)::text, ('CLEANUP_QUEUED'::character varying)::text, ('CLEANUP_SUCCEEDED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((action)::text = ANY ((ARRAY['REQUESTED'::character varying, 'RETRY_REQUESTED'::character varying, 'REVOKED'::character varying, 'CLAIMED'::character varying, 'LEASE_EXPIRED'::character varying, 'VERIFIED'::character varying, 'WAITING_GATE'::character varying, 'ACTIVATED'::character varying, 'SUPERSEDED'::character varying, 'JOB_FAILED'::character varying, 'CLEANUP_QUEUED'::character varying, 'CLEANUP_SUCCEEDED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (((actor_kind)::text = ANY (ARRAY[('ADMIN'::character varying)::text, ('WORKER'::character varying)::text])))": "CHECK (((actor_kind)::text = ANY ((ARRAY['ADMIN'::character varying, 'WORKER'::character varying])::text[])))", "CHECK (((error_code IS NULL) OR ((error_code)::text = ANY (ARRAY[('EMBEDDING_TIMEOUT'::character varying)::text, ('VECTOR_UNAVAILABLE'::character varying)::text, ('RATE_LIMITED'::character varying)::text, ('MANIFEST_MISMATCH'::character varying)::text, ('FINGERPRINT_MISMATCH'::character varying)::text, ('LEASE_EXPIRED'::character varying)::text, ('CANCELLED'::character varying)::text, ('INELIGIBLE_SNAPSHOT'::character varying)::text, ('CLEANUP_FAILED'::character varying)::text, ('GATE_UNAVAILABLE'::character varying)::text, ('RETRY_EXHAUSTED'::character varying)::text]))))": "CHECK (((error_code IS NULL) OR ((error_code)::text = ANY ((ARRAY['EMBEDDING_TIMEOUT'::character varying, 'VECTOR_UNAVAILABLE'::character varying, 'RATE_LIMITED'::character varying, 'MANIFEST_MISMATCH'::character varying, 'FINGERPRINT_MISMATCH'::character varying, 'LEASE_EXPIRED'::character varying, 'CANCELLED'::character varying, 'INELIGIBLE_SNAPSHOT'::character varying, 'CLEANUP_FAILED'::character varying, 'GATE_UNAVAILABLE'::character varying, 'RETRY_EXHAUSTED'::character varying])::text[]))))", "CHECK (((kind)::text = ANY (ARRAY[('INDEX'::character varying)::text, ('CLEANUP'::character varying)::text])))": "CHECK (((kind)::text = ANY ((ARRAY['INDEX'::character varying, 'CLEANUP'::character varying])::text[])))", "CHECK (((new_status IS NULL) OR ((new_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text]))))": "CHECK (((new_status IS NULL) OR ((new_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", "CHECK (((phase)::text = ANY (ARRAY[('VALIDATE'::character varying)::text, ('EMBED'::character varying)::text, ('INDEX'::character varying)::text, ('VERIFY'::character varying)::text, ('ACTIVATE'::character varying)::text, ('CLEANUP'::character varying)::text])))": "CHECK (((phase)::text = ANY ((ARRAY['VALIDATE'::character varying, 'EMBED'::character varying, 'INDEX'::character varying, 'VERIFY'::character varying, 'ACTIVATE'::character varying, 'CLEANUP'::character varying])::text[])))", "CHECK (((previous_status IS NULL) OR ((previous_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text]))))": "CHECK (((previous_status IS NULL) OR ((previous_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", "CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[])))", "CHECK (((status)::text = ANY (ARRAY[('QUEUED'::character varying)::text, ('RUNNING'::character varying)::text, ('RETRY_WAIT'::character varying)::text, ('WAITING_GATE'::character varying)::text, ('SUCCEEDED'::character varying)::text, ('FAILED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (((status)::text = ANY (ARRAY[('RUNNING'::character varying)::text, ('VERIFIED'::character varying)::text, ('SUCCEEDED'::character varying)::text, ('FAILED'::character varying)::text, ('EXPIRED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['RUNNING'::character varying, 'VERIFIED'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'EXPIRED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying::text, 'DRAFT_SAVED'::character varying::text, 'REVISION_CREATED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text, 'ASSIGNED'::character varying::text, 'REASSIGNED'::character varying::text, 'DECIDED'::character varying::text]))": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))", "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying::text, 'DAU_TRAI'::character varying::text, 'KIEN_THIET_CO_BAN'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'RA_HOA'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'XIET_NUOC'::character varying::text]))": "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying, 'DAU_TRAI'::character varying, 'KIEN_THIET_CO_BAN'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'RA_HOA'::character varying, 'TRUOC_THU_HOACH'::character varying, 'XIET_NUOC'::character varying]::text[]))", "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying::text, 'XIET_NUOC'::character varying::text, 'RA_HOA'::character varying::text, 'DAU_TRAI'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'CHIN_THU_HOACH'::character varying::text]))": "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))", "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text, 'IRRIGATION'::character varying::text]))": "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying, 'GENERAL'::character varying, 'IRRIGATION'::character varying]::text[]))", "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying::text, 'FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text]))": "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[]))", "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY (ARRAY[('DRAFT'::character varying)::text, ('SUBMITTED'::character varying)::text, ('IN_REVIEW'::character varying)::text]))": "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying])::text[]))", "CREATE UNIQUE INDEX kp_one_live_job ON __SCHEMA__.knowledge_publication_job USING btree (publication_id) WHERE ((status)::text = ANY (ARRAY[('QUEUED'::character varying)::text, ('RUNNING'::character varying)::text, ('RETRY_WAIT'::character varying)::text, ('WAITING_GATE'::character varying)::text]))": "CREATE UNIQUE INDEX kp_one_live_job ON __SCHEMA__.knowledge_publication_job USING btree (publication_id) WHERE ((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying])::text[]))"}$pg17_representations$::jsonb;
    contract constant jsonb := $contract${
  "expertRoleCheck": "((((role)::text = ANY ((ARRAY['ADMIN'::character varying, 'EXPERT'::character varying])::text[])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))",
  "expertTriggers": [
    {
      "table": "app_user",
      "name": "expert_account_role_guard",
      "type": 19,
      "column": "role",
      "body": "\nBEGIN\n    IF NEW.role<>'EXPERT' AND EXISTS (SELECT FROM __SCHEMA__.expert_profile WHERE user_id=NEW.id) THEN\n        RAISE EXCEPTION 'Account with expert profile must remain EXPERT' USING ERRCODE='23514';\n    END IF;\n    RETURN NEW;\nEND "
    },
    {
      "table": "expert_profile",
      "name": "expert_profile_account_guard",
      "type": 23,
      "column": null,
      "body": "\nBEGIN\n    PERFORM 1 FROM __SCHEMA__.app_user WHERE id=NEW.user_id AND role='EXPERT' AND farm_id IS NULL FOR SHARE;\n    IF NOT FOUND THEN RAISE EXCEPTION 'Only EXPERT accounts may have a profile' USING ERRCODE='23514'; END IF;\n    IF TG_OP='UPDATE' AND NEW.user_id<>OLD.user_id THEN\n        RAISE EXCEPTION 'Expert profile ownership is immutable' USING ERRCODE='23514';\n    END IF;\n    RETURN NEW;\nEND "
    },
    {
      "table": "expert_status_audit",
      "name": "expert_audit_append_only",
      "type": 58,
      "column": null,
      "body": "\nBEGIN\n    RAISE EXCEPTION 'Expert status audit is append-only' USING ERRCODE='23514';\nEND "
    }
  ],
"columns": [
  {"type": "uuid", "table": "knowledge_audit_event", "column": "id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_audit_event", "column": "source_id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_audit_event", "column": "revision_id", "typmod": -1, "not_null": false},
  {"type": "uuid", "table": "knowledge_audit_event", "column": "assignment_id", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_audit_event", "column": "actor_user_id", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_audit_event", "column": "occurred_at", "typmod": -1, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_audit_event", "column": "action", "typmod": 36, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_audit_event", "column": "previous_status", "typmod": 36, "not_null": false},
  {"type": "character varying(32)", "table": "knowledge_audit_event", "column": "new_status", "typmod": 36, "not_null": false},
  {"type": "text", "table": "knowledge_audit_event", "column": "reason", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_audit_event", "column": "previous_version", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_audit_event", "column": "new_version", "typmod": -1, "not_null": false},
  {"type": "jsonb", "table": "knowledge_audit_event", "column": "metadata", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_chunk_revision", "column": "id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_chunk_revision", "column": "revision_id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_chunk_revision", "column": "chunk_id", "typmod": -1, "not_null": true},
  {"type": "integer", "table": "knowledge_chunk_revision", "column": "position", "typmod": -1, "not_null": true},
  {"type": "character varying(200)", "table": "knowledge_chunk_revision", "column": "title", "typmod": 204, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_chunk_revision", "column": "topic", "typmod": 36, "not_null": true},
  {"type": "character varying(32)", "table": "knowledge_chunk_revision", "column": "stage", "typmod": 36, "not_null": false},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "content", "typmod": -1, "not_null": true},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "original_excerpt", "typmod": -1, "not_null": true},
  {"type": "character varying(500)", "table": "knowledge_chunk_revision", "column": "locator", "typmod": 504, "not_null": true},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "applicability_notes", "typmod": -1, "not_null": false},
  {"type": "text", "table": "knowledge_chunk_revision", "column": "measurement_notes", "typmod": -1, "not_null": false},
  {"type": "uuid", "table": "knowledge_source", "column": "id", "typmod": -1, "not_null": true},
  {"type": "bigint", "table": "knowledge_source", "column": "owner_user_id", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source", "column": "created_at", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source", "column": "updated_at", "typmod": -1, "not_null": true},
  {"type": "bigint", "table": "knowledge_source", "column": "version", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_source", "column": "latest_revision_id", "typmod": -1, "not_null": false},
  {"type": "uuid", "table": "knowledge_source_revision", "column": "id", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_source_revision", "column": "source_id", "typmod": -1, "not_null": true},
  {"type": "integer", "table": "knowledge_source_revision", "column": "revision_number", "typmod": -1, "not_null": true},
  {"type": "uuid", "table": "knowledge_source_revision", "column": "base_revision_id", "typmod": -1, "not_null": false},
  {"type": "character varying(32)", "table": "knowledge_source_revision", "column": "status", "typmod": 36, "not_null": true},
  {"type": "bigint", "table": "knowledge_source_revision", "column": "version", "typmod": -1, "not_null": true},
  {"type": "jsonb", "table": "knowledge_source_revision", "column": "metadata", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "created_at", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "updated_at", "typmod": -1, "not_null": true},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "submitted_at", "typmod": -1, "not_null": false},
  {"type": "timestamp with time zone", "table": "knowledge_source_revision", "column": "closed_at", "typmod": -1, "not_null": false},
  {"type": "bigint", "table": "knowledge_source_revision", "column": "submitted_by", "typmod": -1, "not_null": false},
  {"type": "text", "table": "knowledge_source_revision", "column": "withdrawal_reason", "typmod": -1, "not_null": false},
  {"type": "character varying(255)", "table": "knowledge_source_revision", "column": "tier_policy_version", "typmod": 259, "not_null": false},
  {"type": "bigint", "table": "knowledge_source_revision", "column": "draft_save_sequence", "typmod": -1, "not_null": true}
],
"requiredConstraints": [
  {"name": "kg_audit_actor_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (actor_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"name": "kg_audit_metadata_object", "type": "c", "table": "knowledge_audit_event", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"name": "kg_audit_revision_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"name": "kg_audit_source_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"name": "kg_chunk_revision_fk", "type": "f", "table": "knowledge_chunk_revision", "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"},
  {"name": "kg_chunk_values", "type": "c", "table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))"},
  {"name": "kg_latest_same_source_fk", "type": "f", "table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id, id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id) DEFERRABLE INITIALLY DEFERRED"},
  {"name": "kg_owner_fk", "type": "f", "table": "knowledge_source", "definition": "FOREIGN KEY (owner_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"name": "kg_source_version", "type": "c", "table": "knowledge_source", "definition": "CHECK (version >= 0)"},
  {"name": "kg_base_same_source_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (base_revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"name": "kg_metadata_object", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"name": "kg_revision_numbers", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1 AND version >= 0 AND draft_save_sequence >= 0)"},
  {"name": "kg_revision_source_unique", "type": "u", "table": "knowledge_source_revision", "definition": "UNIQUE (id, source_id)"},
  {"name": "kg_revision_status", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"name": "kg_source_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"name": "kg_submitter_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (submitted_by) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_audit_event", "name": "kg_audit_previous_status", "type": "c", "definition": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "name": "kg_audit_new_status", "type": "c", "definition": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "name": "kg_audit_action", "type": "c", "definition": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))"}
],
"allowedConstraints": [
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (actor_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_audit_event", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"table": "knowledge_audit_event", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_chunk_revision", "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))"},
  {"table": "knowledge_chunk_revision", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20)"},
  {"table": "knowledge_chunk_revision", "definition": "UNIQUE (revision_id, chunk_id)"},
  {"table": "knowledge_chunk_revision", "definition": "UNIQUE (revision_id, \"position\")"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying, 'DAU_TRAI'::character varying, 'KIEN_THIET_CO_BAN'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'RA_HOA'::character varying, 'TRUOC_THU_HOACH'::character varying, 'XIET_NUOC'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying, 'GENERAL'::character varying, 'IRRIGATION'::character varying]::text[]))"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id, id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id) DEFERRABLE INITIALLY DEFERRED"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (owner_user_id) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_source", "definition": "CHECK (version >= 0)"},
  {"table": "knowledge_source", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (base_revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1 AND version >= 0 AND draft_save_sequence >= 0)"},
  {"table": "knowledge_source_revision", "definition": "UNIQUE (id, source_id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (submitted_by) REFERENCES __SCHEMA__.app_user(id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (draft_save_sequence >= 0)"},
  {"table": "knowledge_source_revision", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1)"},
  {"table": "knowledge_source_revision", "definition": "UNIQUE (source_id, revision_number)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (version >= 0)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "definition": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"}
],
"indexes": [
  {"name": "kg_audit_actor", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_actor ON __SCHEMA__.knowledge_audit_event USING btree (actor_user_id)"},
  {"name": "kg_audit_history", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_history ON __SCHEMA__.knowledge_audit_event USING btree (source_id, occurred_at DESC, id DESC)"},
  {"name": "kg_audit_revision", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_revision ON __SCHEMA__.knowledge_audit_event USING btree (revision_id)"},
  {"name": "kg_base_revision", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_base_revision ON __SCHEMA__.knowledge_source_revision USING btree (base_revision_id)"},
  {"name": "kg_chunk_identity", "table": "knowledge_chunk_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_chunk_identity ON __SCHEMA__.knowledge_chunk_revision USING btree (revision_id, chunk_id)"},
  {"name": "kg_chunk_logical", "table": "knowledge_chunk_revision", "unique": false, "definition": "CREATE INDEX kg_chunk_logical ON __SCHEMA__.knowledge_chunk_revision USING btree (chunk_id)"},
  {"name": "kg_chunk_position", "table": "knowledge_chunk_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_chunk_position ON __SCHEMA__.knowledge_chunk_revision USING btree (revision_id, \"position\")"},
  {"name": "kg_latest_revision", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_latest_revision ON __SCHEMA__.knowledge_source USING btree (latest_revision_id)"},
  {"name": "kg_one_active_revision", "table": "knowledge_source_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying])::text[]))"},
  {"name": "kg_revision_number", "table": "knowledge_source_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_revision_number ON __SCHEMA__.knowledge_source_revision USING btree (source_id, revision_number)"},
  {"name": "kg_revision_queue", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_revision_queue ON __SCHEMA__.knowledge_source_revision USING btree (status, submitted_at DESC, id DESC)"},
  {"name": "kg_source_created", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_source_created ON __SCHEMA__.knowledge_source USING btree (created_at DESC, id DESC)"},
  {"name": "kg_source_owner_created", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_source_owner_created ON __SCHEMA__.knowledge_source USING btree (owner_user_id, created_at DESC, id DESC)"},
  {"name": "kg_submitted_by", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_submitted_by ON __SCHEMA__.knowledge_source_revision USING btree (submitted_by)"}
],
"triggers": [
  {"name": "kg_audit_immutable", "type": 58, "table": "knowledge_audit_event", "deferred": false, "function": "kg_immutable", "deferrable": false},
  {"name": "kg_chunk_guard", "type": 31, "table": "knowledge_chunk_revision", "deferred": false, "function": "kg_chunk_guard", "deferrable": false},
  {"name": "kg_chunk_no_truncate", "type": 34, "table": "knowledge_chunk_revision", "deferred": false, "function": "kg_immutable", "deferrable": false},
  {"name": "kg_latest_required", "type": 21, "table": "knowledge_source", "deferred": true, "function": "kg_latest_required", "deferrable": true},
  {"name": "kg_revision_guard", "type": 27, "table": "knowledge_source_revision", "deferred": false, "function": "kg_revision_guard", "deferrable": false},
  {"name": "kg_revision_no_truncate", "type": 34, "table": "knowledge_source_revision", "deferred": false, "function": "kg_immutable", "deferrable": false},
  {"name": "kg_source_guard", "type": 31, "table": "knowledge_source", "deferred": false, "function": "kg_source_guard", "deferrable": false},
  {"name": "kg_source_no_truncate", "type": 34, "table": "knowledge_source", "deferred": false, "function": "kg_immutable", "deferrable": false}
],
"functions": [
  {"name": "kg_chunk_guard", "md5": "707d106ccaeb037919884e9de43b357f"},
  {"name": "kg_immutable", "md5": "6fd1749e9b0930c231da5f640ebe5bab"},
  {"name": "kg_latest_required", "md5": "2b2d18d0c80c94b6a7bb7939cebef0e3"},
  {"name": "kg_revision_guard", "md5": "40e858a945038e16f232dbd2cf315acd"},
  {"name": "kg_source_guard", "md5": "5f5fd7c995e307743cc9e65fe432ca9f"}
]
}$contract$::jsonb;
    item jsonb; actual record; relation oid; expected_owner oid; problem text;
    tbl text; definition text; browser record; permission text; function_oid oid; constraint_type "char";
    tables constant text[] := ARRAY['knowledge_source','knowledge_source_revision','knowledge_chunk_revision','knowledge_audit_event'];
BEGIN
    IF mode NOT IN ('preflight','ready') OR mode IS NULL THEN RETURN 'invalid verification mode'; END IF;
    SELECT relowner INTO expected_owner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.expert_profile');
    IF expected_owner IS NULL THEN RETURN 'missing EXPERT prerequisite'; END IF;
    -- Shared by preflight and runtime readiness; no EXPERT DDL or application-row reads.
    FOREACH tbl IN ARRAY ARRAY['app_user','expert_profile','expert_status_audit'] LOOP
        IF NOT EXISTS(SELECT FROM pg_class WHERE oid=to_regclass(format('__SCHEMA__.%I',tbl))
            AND relkind='r' AND relowner=expected_owner) THEN RETURN 'incompatible EXPERT prerequisite table'; END IF;
    END LOOP;
    IF (SELECT count(*) FROM pg_class WHERE oid IN ('__SCHEMA__.expert_profile'::regclass,'__SCHEMA__.expert_status_audit'::regclass)
        AND relrowsecurity AND NOT relforcerowsecurity)<>2
        OR NOT EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid='__SCHEMA__.app_user'::regclass
            AND c.conname='ck_app_user_role_farm' AND c.contype='c' AND c.convalidated
            AND NOT c.connoinherit AND c.conislocal AND c.coninhcount=0
            AND NOT c.condeferrable AND NOT c.condeferred
            AND coalesce(representations->>pg_get_expr(c.conbin,c.conrelid,false),pg_get_expr(c.conbin,c.conrelid,false))=contract->>'expertRoleCheck') THEN
        RETURN 'incompatible EXPERT role/farm CHECK or RLS prerequisite';
    END IF;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'expertTriggers') LOOP
        relation := format('__SCHEMA__.%I',item->>'table')::regclass;
        IF NOT EXISTS(SELECT FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid
            JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang
            WHERE t.tgrelid=relation AND t.tgname=item->>'name' AND t.tgtype=(item->>'type')::integer
            AND t.tgenabled IN ('O','A') AND NOT t.tgisinternal AND t.tgparentid=0
            AND t.tgqual IS NULL AND t.tgnargs=0 AND octet_length(t.tgargs)=0
            AND t.tgconstraint=0 AND t.tgconstrrelid=0 AND t.tgconstrindid=0
            AND NOT t.tgdeferrable AND NOT t.tginitdeferred AND t.tgoldtable IS NULL AND t.tgnewtable IS NULL
            AND CASE WHEN item->>'column' IS NULL THEN cardinality(t.tgattr::smallint[])=0
                ELSE cardinality(t.tgattr::smallint[])=1 AND t.tgattr[0]=(SELECT a.attnum FROM pg_attribute a
                    WHERE a.attrelid=relation AND a.attname=item->>'column' AND NOT a.attisdropped) END
            AND n.nspname='__SCHEMA__' AND p.proname=item->>'name'
            AND p.oid=to_regprocedure(format('__SCHEMA__.%I()',item->>'name'))
            AND p.proowner=expected_owner AND p.prokind='f' AND NOT p.prosecdef AND p.pronargs=0
            AND p.prorettype='trigger'::regtype AND l.lanname='plpgsql'
            AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u'
            AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
            AND replace(p.prosrc,E'\r\n',E'\n')=item->>'body') THEN
            RETURN 'incompatible EXPERT prerequisite trigger binding';
        END IF;
    END LOOP;
    FOREACH tbl IN ARRAY tables LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NULL THEN
            IF mode='ready' THEN RETURN 'missing Governance table'; END IF;
            CONTINUE;
        END IF;
        SELECT * INTO actual FROM pg_class WHERE oid=relation;
        IF actual.relkind<>'r' OR actual.relpersistence<>'p' OR actual.relowner<>expected_owner
            OR actual.relforcerowsecurity OR actual.relispartition
            OR EXISTS(SELECT FROM pg_inherits WHERE inhrelid=relation OR inhparent=relation) THEN
            RETURN 'incompatible table ownership or kind';
        END IF;
        IF EXISTS(SELECT FROM pg_policy WHERE polrelid=relation) THEN RETURN 'unreviewed Governance policy'; END IF;
        IF EXISTS(SELECT FROM pg_trigger t WHERE t.tgrelid=relation AND NOT t.tgisinternal
            AND NOT (tbl='knowledge_source_revision' AND t.tgname='korg_revision_required')
            AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'triggers') g
                WHERE g->>'table'=tbl AND g->>'name'=t.tgname)) THEN
            RETURN 'unreviewed Governance trigger';
        END IF;
        IF (SELECT count(*) FROM pg_attribute WHERE attrelid=relation AND attnum>0 AND NOT attisdropped)<>
            (SELECT count(*) FROM jsonb_array_elements(contract->'columns') c WHERE c->>'table'=tbl) THEN
            RETURN 'incompatible column inventory';
        END IF;
        IF NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid=relation AND contype='p'
            AND coalesce(representations->>pg_get_constraintdef(oid,true),pg_get_constraintdef(oid,true))='PRIMARY KEY (id)' AND NOT condeferrable) THEN
            RETURN 'incompatible UUID primary key';
        END IF;
        -- UUIDs are application assigned. No owned identity/serial sequence belongs to these tables.
        IF EXISTS(SELECT FROM pg_depend d JOIN pg_class s ON s.oid=d.objid
            WHERE d.classid='pg_class'::regclass AND d.refclassid='pg_class'::regclass
            AND d.refobjid=relation AND d.deptype IN ('a','i') AND s.relkind='S') THEN
            RETURN 'unexpected Governance sequence';
        END IF;
        IF mode='ready' THEN
            IF NOT actual.relrowsecurity OR row_security_active(relation)
                OR NOT has_table_privilege(current_user,relation,'SELECT')
                OR NOT has_table_privilege(current_user,relation,'INSERT')
                OR (tbl<>'knowledge_audit_event' AND NOT has_table_privilege(current_user,relation,'UPDATE'))
                OR (tbl='knowledge_chunk_revision' AND NOT has_table_privilege(current_user,relation,'DELETE')) THEN
                RETURN 'backend access or RLS not ready';
            END IF;
            IF EXISTS(SELECT FROM aclexplode(coalesce(actual.relacl,acldefault('r',actual.relowner))) a WHERE a.grantee=0)
                OR EXISTS(SELECT FROM pg_attribute a CROSS JOIN LATERAL aclexplode(a.attacl) x
                    WHERE a.attrelid=relation AND x.grantee=0) THEN RETURN 'PUBLIC table or column privileges remain'; END IF;
            FOR browser IN SELECT r.oid FROM pg_roles r WHERE r.rolname IN ('anon','authenticated')
                OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'SET')) LOOP
                IF has_table_privilege(browser.oid,relation,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER,MAINTAIN')
                    OR has_any_column_privilege(browser.oid,relation,'SELECT,INSERT,UPDATE,REFERENCES') THEN
                    RETURN 'effective browser table or column privileges remain';
                END IF;
            END LOOP;
        END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'columns') LOOP
        relation := to_regclass(format('__SCHEMA__.%I',item->>'table'));
        IF relation IS NULL THEN CONTINUE; END IF;
        SELECT a.*,format_type(a.atttypid,a.atttypmod) AS formatted_type,coalesce(representations->>pg_get_expr(d.adbin,d.adrelid),pg_get_expr(d.adbin,d.adrelid)) AS default_expression
            INTO actual FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum
            WHERE a.attrelid=relation AND a.attname=item->>'column' AND NOT a.attisdropped;
        IF NOT FOUND OR actual.attnotnull<>(item->>'not_null')::boolean OR actual.attidentity<>'' OR actual.attgenerated<>''
            OR actual.attcollation<>(SELECT typcollation FROM pg_type WHERE oid=actual.atttypid)
            OR NOT (actual.formatted_type=item->>'type' OR (item->>'type'='timestamp with time zone'
                AND actual.atttypid='timestamptz'::regtype AND actual.atttypmod IN (-1,6))) THEN
            RETURN 'incompatible column type nullability or generation';
        END IF;
        IF actual.default_expression IS NOT NULL AND NOT (item->>'column' IN ('version','draft_save_sequence')
            AND actual.default_expression IN ('0','0::bigint','(0)::bigint')) THEN RETURN 'unreviewed column default'; END IF;
    END LOOP;
    -- Compare deparsed structure, retaining parentheses, literal contents, FK actions and deferrability.
    -- Equivalent generated names are supported; unknown restrictive constraints are not discarded.
    FOREACH tbl IN ARRAY tables LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NULL THEN CONTINUE; END IF;
        FOR actual IN SELECT * FROM pg_constraint WHERE conrelid=relation AND contype<>'t' LOOP
            definition := regexp_replace(coalesce(representations->>pg_get_constraintdef(actual.oid,true),pg_get_constraintdef(actual.oid,true)),' NOT VALID$','');
            IF NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'allowedConstraints') a
                WHERE a->>'table'=tbl AND a->>'definition'=definition) THEN RETURN 'incompatible existing constraint'; END IF;
            IF mode='ready' AND NOT actual.convalidated THEN RETURN 'unvalidated constraint'; END IF;
            IF actual.conindid<>0 AND actual.contype IN ('p','u') AND NOT EXISTS(SELECT FROM pg_index
                WHERE indexrelid=actual.conindid AND indisvalid AND indisready AND indislive) THEN RETURN 'invalid constraint index'; END IF;
        END LOOP;
    END LOOP;
    -- Enumerate EVERY UNIQUE index, not just expected names. Recognized p/u constraints
    -- require their exact default btree backing representation. Standalone equivalents
    -- may differ ONLY in name from a declared required UNIQUE index; no other rule is inferred.
    FOREACH tbl IN ARRAY tables LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NULL THEN CONTINUE; END IF;
        FOR actual IN SELECT i.*,c.relname,c.relkind,c.relowner,a.amname,
            (SELECT count(*) FROM pg_constraint x WHERE x.conindid=i.indexrelid AND x.contype IN ('p','u')) AS associations
            FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid JOIN pg_am a ON a.oid=c.relam
            WHERE i.indrelid=relation AND i.indisunique LOOP
            IF actual.relkind<>'i' OR actual.relowner<>expected_owner OR actual.amname<>'btree'
                OR NOT actual.indisvalid OR NOT actual.indisready OR NOT actual.indislive OR NOT actual.indimmediate
                OR actual.indisexclusion OR actual.indnullsnotdistinct OR actual.indnatts<>actual.indnkeyatts THEN
                RETURN 'incompatible UNIQUE index metadata';
            END IF;
            IF actual.associations>0 THEN
                SELECT coalesce(representations->>pg_get_constraintdef(c.oid,true),pg_get_constraintdef(c.oid,true)),c.contype INTO definition,constraint_type FROM pg_constraint c
                    WHERE c.conindid=actual.indexrelid AND c.conrelid=relation AND c.contype IN ('p','u');
                IF NOT FOUND OR actual.associations<>1 OR actual.indisprimary<>(constraint_type='p')
                    OR NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'allowedConstraints') allowed
                        WHERE allowed->>'table'=tbl AND allowed->>'definition'=definition)
                    OR coalesce(representations->>pg_get_indexdef(actual.indexrelid),pg_get_indexdef(actual.indexrelid))<>format('CREATE UNIQUE INDEX %I ON __SCHEMA__.%I USING btree %s',
                        actual.relname,tbl,substring(definition FROM position('(' IN definition))) THEN
                    RETURN 'incompatible UNIQUE constraint backing index';
                END IF;
            ELSE
                IF actual.indisprimary OR NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'indexes') spec
                    WHERE spec->>'table'=tbl AND (spec->>'unique')::boolean
                    AND coalesce(representations->>pg_get_indexdef(actual.indexrelid),pg_get_indexdef(actual.indexrelid))=format('CREATE UNIQUE INDEX %I',actual.relname)
                        || substring(spec->>'definition' FROM length(format('CREATE UNIQUE INDEX %I',spec->>'name'))+1)) THEN
                    RETURN 'unrecognized standalone UNIQUE index';
                END IF;
            END IF;
        END LOOP;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'requiredConstraints') LOOP
        relation := to_regclass(format('__SCHEMA__.%I',item->>'table'));
        IF relation IS NULL THEN CONTINUE; END IF;
        IF EXISTS(SELECT FROM pg_constraint WHERE conrelid=relation AND conname=item->>'name'
            AND regexp_replace(coalesce(representations->>pg_get_constraintdef(oid,true),pg_get_constraintdef(oid,true)),' NOT VALID$','')<>item->>'definition') THEN
            RETURN 'conflicting canonical constraint';
        END IF;
        IF mode='ready' AND NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid=relation AND convalidated
            AND coalesce(representations->>pg_get_constraintdef(oid,true),pg_get_constraintdef(oid,true))=item->>'definition') THEN RETURN 'missing required constraint'; END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'indexes') LOOP
        SELECT c.oid,x.* INTO actual FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
            LEFT JOIN pg_index x ON x.indexrelid=c.oid WHERE n.nspname='__SCHEMA__' AND c.relname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing required index'; END IF;
        ELSIF actual.indexrelid IS NULL OR NOT actual.indisvalid OR NOT actual.indisready OR NOT actual.indislive
            OR actual.indisunique<>(item->>'unique')::boolean OR coalesce(representations->>pg_get_indexdef(actual.oid),pg_get_indexdef(actual.oid))<>item->>'definition' THEN
            RETURN 'incompatible or invalid index';
        END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'functions') LOOP
        SELECT p.*,l.lanname INTO actual FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='__SCHEMA__' AND p.proname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing guard function'; END IF;
            CONTINUE;
        END IF;
        IF (SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            WHERE n.nspname='__SCHEMA__' AND p.proname=item->>'name')<>1
            OR actual.pronargs<>0 OR actual.prorettype<>'trigger'::regtype OR actual.prokind<>'f'
            OR actual.prosecdef OR actual.proowner<>expected_owner OR actual.lanname<>'plpgsql'
            OR actual.provolatile<>'v' OR actual.proparallel<>'u' OR actual.proisstrict OR actual.proretset OR actual.proleakproof
            OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=__SCHEMA__, pg_catalog, pg_temp']::text[]
            OR md5(replace(actual.prosrc,E'\r\n',E'\n'))<>item->>'md5' THEN RETURN 'incompatible guard function'; END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'triggers') LOOP
        relation := to_regclass(format('__SCHEMA__.%I',item->>'table'));
        IF relation IS NULL THEN CONTINUE; END IF;
        IF EXISTS(SELECT FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
            WHERE n.nspname='__SCHEMA__' AND c.relname=ANY(tables) AND t.tgname=item->>'name' AND t.tgrelid<>relation) THEN
            RETURN 'incompatible trigger table';
        END IF;
        SELECT t.*,p.proname,n.nspname INTO actual FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid
            JOIN pg_namespace n ON n.oid=p.pronamespace WHERE t.tgrelid=relation AND t.tgname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing guard trigger'; END IF;
        ELSIF actual.tgisinternal OR actual.tgenabled NOT IN ('O','A') OR actual.tgtype<>(item->>'type')::integer
            OR actual.proname<>item->>'function' OR actual.nspname<>'__SCHEMA__'
            OR actual.tgnargs<>0 OR cardinality(actual.tgattr::smallint[])<>0 OR actual.tgqual IS NOT NULL
            OR actual.tgoldtable IS NOT NULL OR actual.tgnewtable IS NOT NULL
            OR actual.tgdeferrable<>(item->>'deferrable')::boolean OR actual.tginitdeferred<>(item->>'deferred')::boolean
            OR (actual.tgconstraint<>0)<>(item->>'deferrable')::boolean THEN RETURN 'incompatible trigger binding or firing mode'; END IF;
    END LOOP;
    IF mode='ready' THEN
        IF NOT has_schema_privilege(current_user,'__SCHEMA__','USAGE') THEN RETURN 'backend schema access missing'; END IF;
        FOR actual IN SELECT p.* FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kg_immutable','kg_source_guard','kg_latest_required','kg_revision_guard','kg_chunk_guard','kg_schema_problem') LOOP
            IF EXISTS(SELECT FROM aclexplode(coalesce(actual.proacl,acldefault('f',actual.proowner))) a WHERE a.grantee=0) THEN
                RETURN 'PUBLIC function execution remains';
            END IF;
            FOR browser IN SELECT r.oid FROM pg_roles r WHERE r.rolname IN ('anon','authenticated')
                OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'SET')) LOOP
                IF has_function_privilege(browser.oid,actual.oid,'EXECUTE') THEN RETURN 'effective browser function execution remains'; END IF;
            END LOOP;
        END LOOP;
    END IF;
    RETURN NULL;
END
$origin_bridge$;
CREATE OR REPLACE FUNCTION __SCHEMA__.korg2_schema_problem() RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS $origin_bridge$
DECLARE
    representations constant jsonb := $pg17_representations${"((((role)::text = ANY (ARRAY[('ADMIN'::character varying)::text, ('EXPERT'::character varying)::text])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))": "((((role)::text = ANY ((ARRAY['ADMIN'::character varying, 'EXPERT'::character varying])::text[])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))", "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying::text, 'FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying::text, 'XIET_NUOC'::character varying::text, 'RA_HOA'::character varying::text, 'DAU_TRAI'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'CHIN_THU_HOACH'::character varying::text]))))": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))", "CHECK (((((actor_kind)::text = 'ADMIN'::text) AND (actor_user_id IS NOT NULL) AND (request_id IS NOT NULL) AND (request_fingerprint IS NOT NULL) AND ((request_fingerprint)::text ~ '^[a-f0-9]{64}$'::text) AND (operation IS NOT NULL) AND ((operation)::text = ANY (ARRAY[('PUBLISH'::character varying)::text, ('RETRY_INDEX'::character varying)::text, ('REVOKE'::character varying)::text, ('RETRY_CLEANUP'::character varying)::text])) AND (response_status IS NOT NULL) AND (response_status = ANY (ARRAY[200, 202])) AND (response_snapshot IS NOT NULL) AND (reason IS NOT NULL)) OR (((actor_kind)::text = 'WORKER'::text) AND (actor_user_id IS NULL) AND (request_id IS NULL) AND (request_fingerprint IS NULL) AND (operation IS NULL) AND (response_status IS NULL) AND (response_snapshot IS NULL))))": "CHECK (((((actor_kind)::text = 'ADMIN'::text) AND (actor_user_id IS NOT NULL) AND (request_id IS NOT NULL) AND (request_fingerprint IS NOT NULL) AND ((request_fingerprint)::text ~ '^[a-f0-9]{64}$'::text) AND (operation IS NOT NULL) AND ((operation)::text = ANY ((ARRAY['PUBLISH'::character varying, 'RETRY_INDEX'::character varying, 'REVOKE'::character varying, 'RETRY_CLEANUP'::character varying])::text[])) AND (response_status IS NOT NULL) AND (response_status = ANY (ARRAY[200, 202])) AND (response_snapshot IS NOT NULL) AND (reason IS NOT NULL)) OR (((actor_kind)::text = 'WORKER'::text) AND (actor_user_id IS NULL) AND (request_id IS NULL) AND (request_fingerprint IS NULL) AND (operation IS NULL) AND (response_status IS NULL) AND (response_snapshot IS NULL))))", "CHECK (((((status)::text = 'PENDING'::text) AND (accepted_run_id IS NULL) AND (activated_at IS NULL) AND (superseded_at IS NULL) AND (revoked_at IS NULL)) OR (((status)::text = 'REVOKED'::text) AND (revoked_at IS NOT NULL)) OR (((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text])) AND (accepted_run_id IS NOT NULL) AND (activated_at IS NOT NULL))))": "CHECK (((((status)::text = 'PENDING'::text) AND (accepted_run_id IS NULL) AND (activated_at IS NULL) AND (superseded_at IS NULL) AND (revoked_at IS NULL)) OR (((status)::text = 'REVOKED'::text) AND (revoked_at IS NOT NULL)) OR (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'SUPERSEDED'::character varying])::text[])) AND (accepted_run_id IS NOT NULL) AND (activated_at IS NOT NULL))))", "CHECK ((((outcome)::text = ANY (ARRAY[('APPROVED'::character varying)::text, ('CHANGES_REQUESTED'::character varying)::text, ('REJECTED'::character varying)::text])) AND ((assessed_tier)::text = ANY (ARRAY[('A'::character varying)::text, ('B'::character varying)::text, ('C'::character varying)::text, ('D'::character varying)::text, ('E'::character varying)::text, ('UNKNOWN'::character varying)::text])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))": "CHECK ((((outcome)::text = ANY ((ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'REJECTED'::character varying])::text[])) AND ((assessed_tier)::text = ANY ((ARRAY['A'::character varying, 'B'::character varying, 'C'::character varying, 'D'::character varying, 'E'::character varying, 'UNKNOWN'::character varying])::text[])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))", "CHECK ((((status)::text = ANY (ARRAY[('ACTIVE'::character varying)::text, ('COMPLETED'::character varying)::text, ('REPLACED'::character varying)::text, ('CANCELLED'::character varying)::text])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))": "CHECK ((((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'COMPLETED'::character varying, 'REPLACED'::character varying, 'CANCELLED'::character varying])::text[])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))", "CHECK (((action)::text = ANY (ARRAY[('REQUESTED'::character varying)::text, ('RETRY_REQUESTED'::character varying)::text, ('REVOKED'::character varying)::text, ('CLAIMED'::character varying)::text, ('LEASE_EXPIRED'::character varying)::text, ('VERIFIED'::character varying)::text, ('WAITING_GATE'::character varying)::text, ('ACTIVATED'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('JOB_FAILED'::character varying)::text, ('CLEANUP_QUEUED'::character varying)::text, ('CLEANUP_SUCCEEDED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((action)::text = ANY ((ARRAY['REQUESTED'::character varying, 'RETRY_REQUESTED'::character varying, 'REVOKED'::character varying, 'CLAIMED'::character varying, 'LEASE_EXPIRED'::character varying, 'VERIFIED'::character varying, 'WAITING_GATE'::character varying, 'ACTIVATED'::character varying, 'SUPERSEDED'::character varying, 'JOB_FAILED'::character varying, 'CLEANUP_QUEUED'::character varying, 'CLEANUP_SUCCEEDED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (((actor_kind)::text = ANY (ARRAY[('ADMIN'::character varying)::text, ('WORKER'::character varying)::text])))": "CHECK (((actor_kind)::text = ANY ((ARRAY['ADMIN'::character varying, 'WORKER'::character varying])::text[])))", "CHECK (((error_code IS NULL) OR ((error_code)::text = ANY (ARRAY[('EMBEDDING_TIMEOUT'::character varying)::text, ('VECTOR_UNAVAILABLE'::character varying)::text, ('RATE_LIMITED'::character varying)::text, ('MANIFEST_MISMATCH'::character varying)::text, ('FINGERPRINT_MISMATCH'::character varying)::text, ('LEASE_EXPIRED'::character varying)::text, ('CANCELLED'::character varying)::text, ('INELIGIBLE_SNAPSHOT'::character varying)::text, ('CLEANUP_FAILED'::character varying)::text, ('GATE_UNAVAILABLE'::character varying)::text, ('RETRY_EXHAUSTED'::character varying)::text]))))": "CHECK (((error_code IS NULL) OR ((error_code)::text = ANY ((ARRAY['EMBEDDING_TIMEOUT'::character varying, 'VECTOR_UNAVAILABLE'::character varying, 'RATE_LIMITED'::character varying, 'MANIFEST_MISMATCH'::character varying, 'FINGERPRINT_MISMATCH'::character varying, 'LEASE_EXPIRED'::character varying, 'CANCELLED'::character varying, 'INELIGIBLE_SNAPSHOT'::character varying, 'CLEANUP_FAILED'::character varying, 'GATE_UNAVAILABLE'::character varying, 'RETRY_EXHAUSTED'::character varying])::text[]))))", "CHECK (((kind)::text = ANY (ARRAY[('INDEX'::character varying)::text, ('CLEANUP'::character varying)::text])))": "CHECK (((kind)::text = ANY ((ARRAY['INDEX'::character varying, 'CLEANUP'::character varying])::text[])))", "CHECK (((new_status IS NULL) OR ((new_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text]))))": "CHECK (((new_status IS NULL) OR ((new_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", "CHECK (((phase)::text = ANY (ARRAY[('VALIDATE'::character varying)::text, ('EMBED'::character varying)::text, ('INDEX'::character varying)::text, ('VERIFY'::character varying)::text, ('ACTIVATE'::character varying)::text, ('CLEANUP'::character varying)::text])))": "CHECK (((phase)::text = ANY ((ARRAY['VALIDATE'::character varying, 'EMBED'::character varying, 'INDEX'::character varying, 'VERIFY'::character varying, 'ACTIVATE'::character varying, 'CLEANUP'::character varying])::text[])))", "CHECK (((previous_status IS NULL) OR ((previous_status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text]))))": "CHECK (((previous_status IS NULL) OR ((previous_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", "CHECK (((status)::text = ANY (ARRAY[('PENDING'::character varying)::text, ('ACTIVE'::character varying)::text, ('SUPERSEDED'::character varying)::text, ('REVOKED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[])))", "CHECK (((status)::text = ANY (ARRAY[('QUEUED'::character varying)::text, ('RUNNING'::character varying)::text, ('RETRY_WAIT'::character varying)::text, ('WAITING_GATE'::character varying)::text, ('SUCCEEDED'::character varying)::text, ('FAILED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (((status)::text = ANY (ARRAY[('RUNNING'::character varying)::text, ('VERIFIED'::character varying)::text, ('SUCCEEDED'::character varying)::text, ('FAILED'::character varying)::text, ('EXPIRED'::character varying)::text, ('CANCELLED'::character varying)::text])))": "CHECK (((status)::text = ANY ((ARRAY['RUNNING'::character varying, 'VERIFIED'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'EXPIRED'::character varying, 'CANCELLED'::character varying])::text[])))", "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying::text, 'DRAFT_SAVED'::character varying::text, 'REVISION_CREATED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text, 'ASSIGNED'::character varying::text, 'REASSIGNED'::character varying::text, 'DECIDED'::character varying::text]))": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))", "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (new_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (previous_status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying::text, 'DAU_TRAI'::character varying::text, 'KIEN_THIET_CO_BAN'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'RA_HOA'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'XIET_NUOC'::character varying::text]))": "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying, 'DAU_TRAI'::character varying, 'KIEN_THIET_CO_BAN'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'RA_HOA'::character varying, 'TRUOC_THU_HOACH'::character varying, 'XIET_NUOC'::character varying]::text[]))", "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying::text, 'XIET_NUOC'::character varying::text, 'RA_HOA'::character varying::text, 'DAU_TRAI'::character varying::text, 'PHAT_TRIEN_TRAI'::character varying::text, 'TRUOC_THU_HOACH'::character varying::text, 'CHIN_THU_HOACH'::character varying::text]))": "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))", "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'DRAFT'::character varying::text, 'IN_REVIEW'::character varying::text, 'REJECTED'::character varying::text, 'SUBMITTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (status::text = ANY (ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'DRAFT'::character varying, 'IN_REVIEW'::character varying, 'REJECTED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying::text, 'SUBMITTED'::character varying::text, 'IN_REVIEW'::character varying::text, 'CHANGES_REQUESTED'::character varying::text, 'APPROVED'::character varying::text, 'REJECTED'::character varying::text, 'WITHDRAWN'::character varying::text]))": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))", "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text, 'IRRIGATION'::character varying::text]))": "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying, 'GENERAL'::character varying, 'IRRIGATION'::character varying]::text[]))", "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying::text, 'FERTILIZATION'::character varying::text, 'GENERAL'::character varying::text]))": "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[]))", "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY (ARRAY[('DRAFT'::character varying)::text, ('SUBMITTED'::character varying)::text, ('IN_REVIEW'::character varying)::text]))": "CREATE UNIQUE INDEX kg_one_active_revision ON __SCHEMA__.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying])::text[]))", "CREATE UNIQUE INDEX kp_one_live_job ON __SCHEMA__.knowledge_publication_job USING btree (publication_id) WHERE ((status)::text = ANY (ARRAY[('QUEUED'::character varying)::text, ('RUNNING'::character varying)::text, ('RETRY_WAIT'::character varying)::text, ('WAITING_GATE'::character varying)::text]))": "CREATE UNIQUE INDEX kp_one_live_job ON __SCHEMA__.knowledge_publication_job USING btree (publication_id) WHERE ((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying])::text[]))"}$pg17_representations$::jsonb;
contract constant jsonb := $contract${
  "columns": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "revision_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "reviewer_user_id",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assigned_by",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assigned_at",
      "type": "timestamp with time zone",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assignment_reason",
      "type": "text",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "version",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "status",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closed_at",
      "type": "timestamp with time zone",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closed_by",
      "type": "bigint",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closure_reason",
      "type": "text",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "replaces_assignment_id",
      "type": "uuid",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "assignment_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "revision_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "reviewer_user_id",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "decided_at",
      "type": "timestamp with time zone",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "outcome",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "reason",
      "type": "text",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "assessed_tier",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "tier_rationale",
      "type": "text",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "conflict_of_interest_declared",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_source",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_faithfulness",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_applicability",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "chunk_comments",
      "type": "jsonb",
      "not_null": true
    }
  ],
  "constraints": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_actor",
      "definition": "FOREIGN KEY (assigned_by) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_closer",
      "definition": "FOREIGN KEY (closed_by) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_link",
      "definition": "TRIGGER DEFERRABLE INITIALLY DEFERRED"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_previous",
      "definition": "FOREIGN KEY (replaces_assignment_id, revision_id) REFERENCES __SCHEMA__.knowledge_review_assignment(id, revision_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_reviewer",
      "definition": "FOREIGN KEY (reviewer_user_id) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision",
      "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_tuple",
      "definition": "UNIQUE (id, revision_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_state",
      "definition": "CHECK ((((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'COMPLETED'::character varying, 'REPLACED'::character varying, 'CANCELLED'::character varying])::text[])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_tuple",
      "definition": "UNIQUE (id, revision_id, reviewer_user_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "knowledge_review_assignment_pkey",
      "definition": "PRIMARY KEY (id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_assignment",
      "definition": "UNIQUE (assignment_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_link",
      "definition": "TRIGGER DEFERRABLE INITIALLY DEFERRED"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_reviewer",
      "definition": "FOREIGN KEY (reviewer_user_id) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision",
      "definition": "UNIQUE (revision_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision_fk",
      "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_tuple",
      "definition": "FOREIGN KEY (assignment_id, revision_id, reviewer_user_id) REFERENCES __SCHEMA__.knowledge_review_assignment(id, revision_id, reviewer_user_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_values",
      "definition": "CHECK ((((outcome)::text = ANY ((ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'REJECTED'::character varying])::text[])) AND ((assessed_tier)::text = ANY ((ARRAY['A'::character varying, 'B'::character varying, 'C'::character varying, 'D'::character varying, 'E'::character varying, 'UNKNOWN'::character varying])::text[])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "knowledge_review_decision_pkey",
      "definition": "PRIMARY KEY (id)"
    }
  ],
  "indexes": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_actor_index",
      "definition": "CREATE INDEX kg2_assignment_actor_index ON __SCHEMA__.knowledge_review_assignment USING btree (assigned_by)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_closer_index",
      "definition": "CREATE INDEX kg2_assignment_closer_index ON __SCHEMA__.knowledge_review_assignment USING btree (closed_by)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_previous_index",
      "definition": "CREATE INDEX kg2_assignment_previous_index ON __SCHEMA__.knowledge_review_assignment USING btree (replaces_assignment_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_index",
      "definition": "CREATE INDEX kg2_assignment_revision_index ON __SCHEMA__.knowledge_review_assignment USING btree (revision_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_tuple",
      "definition": "CREATE UNIQUE INDEX kg2_assignment_revision_tuple ON __SCHEMA__.knowledge_review_assignment USING btree (id, revision_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_tuple",
      "definition": "CREATE UNIQUE INDEX kg2_assignment_tuple ON __SCHEMA__.knowledge_review_assignment USING btree (id, revision_id, reviewer_user_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_one_active_assignment",
      "definition": "CREATE UNIQUE INDEX kg2_one_active_assignment ON __SCHEMA__.knowledge_review_assignment USING btree (revision_id) WHERE ((status)::text = 'ACTIVE'::text)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_reviewer_queue",
      "definition": "CREATE INDEX kg2_reviewer_queue ON __SCHEMA__.knowledge_review_assignment USING btree (reviewer_user_id, status, assigned_at DESC, id DESC)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "knowledge_review_assignment_pkey",
      "definition": "CREATE UNIQUE INDEX knowledge_review_assignment_pkey ON __SCHEMA__.knowledge_review_assignment USING btree (id)",
      "is_unique": true,
      "is_primary": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_assignment",
      "definition": "CREATE UNIQUE INDEX kg2_decision_assignment ON __SCHEMA__.knowledge_review_decision USING btree (assignment_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_reviewer_index",
      "definition": "CREATE INDEX kg2_decision_reviewer_index ON __SCHEMA__.knowledge_review_decision USING btree (reviewer_user_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision",
      "definition": "CREATE UNIQUE INDEX kg2_decision_revision ON __SCHEMA__.knowledge_review_decision USING btree (revision_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "knowledge_review_decision_pkey",
      "definition": "CREATE UNIQUE INDEX knowledge_review_decision_pkey ON __SCHEMA__.knowledge_review_decision USING btree (id)",
      "is_unique": true,
      "is_primary": true
    }
  ],
  "triggers": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_guard",
      "bits": 31,
      "function": "kg2_assignment_guard",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_link",
      "bits": 21,
      "function": "kg2_workflow_link",
      "deferrable": true,
      "initially_deferred": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_no_truncate",
      "bits": 34,
      "function": "kg_immutable",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_guard",
      "bits": 7,
      "function": "kg2_decision_guard",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_immutable",
      "bits": 58,
      "function": "kg_immutable",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_link",
      "bits": 5,
      "function": "kg2_workflow_link",
      "deferrable": true,
      "initially_deferred": true
    }
  ],
  "functions": [
    {
      "name": "kg2_assignment_guard",
      "hash": "89163a844159e8e304284d4fd4696d69"
    },
    {
      "name": "kg2_decision_guard",
      "hash": "e7a60a8f960f8e823b34032f31cac039"
    },
    {
      "name": "kg2_workflow_link",
      "hash": "d0c045992afaae002c8a52d236be39f3"
    }
  ]
}$contract$;
 t
oid; owner_id
oid; item
jsonb; tab
text; actual
record; role_row
record;
BEGIN
 owner_id
:=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source'));
 FOREACH
tab IN ARRAY ARRAY['knowledge_review_assignment','knowledge_review_decision'] LOOP
  t:=to_regclass(format('%I.%I','__SCHEMA__',tab));
  IF
t IS NULL OR NOT EXISTS(SELECT FROM pg_class WHERE oid=t AND relkind='r' AND relowner=owner_id AND relrowsecurity AND NOT relforcerowsecurity AND NOT relispartition) THEN RETURN 'missing or incompatible workflow table';
END IF;
  IF
EXISTS(SELECT FROM pg_policy WHERE polrelid=t) THEN RETURN 'unreviewed workflow policy';
END IF;
  IF
EXISTS(SELECT FROM pg_class WHERE oid=t AND EXISTS(SELECT FROM aclexplode(coalesce(relacl,acldefault('r',relowner))) WHERE grantee=0)) THEN RETURN 'public table privilege';
END IF;
FOR role_row IN SELECT role_catalog.oid,role_catalog.rolname,role_catalog.rolsuper FROM pg_roles role_catalog WHERE role_catalog.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,role_catalog.oid,'MEMBER')) LOOP
   IF role_row.rolsuper OR pg_has_role(role_row.oid,owner_id,'MEMBER') OR has_table_privilege(role_row.oid,t,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER,MAINTAIN') OR has_any_column_privilege(role_row.oid,t,'SELECT,INSERT,UPDATE,REFERENCES') THEN RETURN 'browser table privilege';
END IF;
END LOOP;
  IF
(
SELECT count(*)
FROM pg_attribute
WHERE attrelid = t
  AND attnum > 0
  AND NOT attisdropped)<>(SELECT count(*) FROM jsonb_array_elements(contract->'columns') e WHERE e->>'table_name'=tab) THEN RETURN 'unexpected workflow column';
END IF;
  IF
EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid=t AND NOT (tab='knowledge_review_decision' AND c.conname='korg_decision_required' AND c.contype='t') AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'constraints') e WHERE e->>'table_name'=tab AND e->>'name'=c.conname)) THEN RETURN 'unexpected workflow constraint';
END IF;
  IF
EXISTS(SELECT FROM pg_index i JOIN pg_class k ON k.oid=i.indexrelid WHERE i.indrelid=t AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'indexes') e WHERE e->>'table_name'=tab AND e->>'name'=k.relname)) THEN RETURN 'unexpected workflow index';
END IF;
  IF
EXISTS(SELECT FROM pg_trigger g WHERE g.tgrelid=t AND NOT g.tgisinternal AND NOT (tab='knowledge_review_decision' AND g.tgname='korg_decision_required') AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'triggers') e WHERE e->>'table_name'=tab AND e->>'name'=g.tgname)) THEN RETURN 'unexpected workflow trigger';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'columns') LOOP IF NOT EXISTS(SELECT FROM pg_attribute a WHERE a.attrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND a.attname=item->>'name'
    AND format_type(a.atttypid,a.atttypmod)=item->>'type' AND a.attnotnull=(item->>'not_null')::boolean AND a.attnum>0 AND NOT a.attisdropped AND a.attgenerated='' AND a.attidentity=''
    AND NOT EXISTS(SELECT FROM pg_attrdef d WHERE d.adrelid=a.attrelid AND d.adnum=a.attnum)) THEN RETURN 'workflow column drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'constraints') LOOP IF NOT EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND c.conname=item->>'name' AND c.convalidated AND c.conislocal AND c.coninhcount=0 AND coalesce(representations->>pg_get_constraintdef(c.oid,false),pg_get_constraintdef(c.oid,false))=item->>'definition') THEN RETURN 'workflow constraint drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'indexes') LOOP IF NOT EXISTS(SELECT FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid WHERE i.indrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND c.relname=item->>'name'
   AND i.indisvalid AND i.indisready AND i.indislive AND i.indisunique=(item->>'is_unique')::boolean AND i.indisprimary=(item->>'is_primary')::boolean AND NOT i.indnullsnotdistinct AND coalesce(representations->>pg_get_indexdef(i.indexrelid),pg_get_indexdef(i.indexrelid))=item->>'definition') THEN RETURN 'workflow index drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'functions') LOOP
SELECT p.*, l.lanname
INTO actual
FROM pg_proc p
         JOIN pg_namespace n ON n.oid = p.pronamespace
         JOIN pg_language l ON l.oid = p.prolang
WHERE n.nspname = '__SCHEMA__'
  AND p.proname = item ->>'name';
IF
NOT FOUND THEN RETURN 'workflow function missing';
END IF;
  IF
actual.pronargs<>0 OR actual.prorettype<>'trigger'::regtype OR actual.prosecdef OR actual.prokind<>'f' OR actual.lanname<>'plpgsql' OR actual.proowner<>owner_id
   OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=__SCHEMA__, pg_catalog, pg_temp']::text[]
   OR md5(replace(replace(actual.prosrc,chr(13)||chr(10),chr(10)),'__SCHEMA__',repeat(chr(95),2)||'SCHEMA'||repeat(chr(95),2)))<>item->>'hash' THEN RETURN 'workflow function drift';
END IF;
  IF
EXISTS(SELECT FROM aclexplode(coalesce(actual.proacl,acldefault('f',actual.proowner))) WHERE grantee=0) THEN RETURN 'public function privilege';
END IF;
FOR role_row IN SELECT role_catalog.oid,role_catalog.rolname,role_catalog.rolsuper FROM pg_roles role_catalog WHERE role_catalog.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,role_catalog.oid,'MEMBER')) LOOP
   IF has_function_privilege(role_row.oid,actual.oid,'EXECUTE') THEN RETURN 'browser function privilege';
END IF;
END LOOP;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'triggers') LOOP IF NOT EXISTS(SELECT FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid WHERE t.tgrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name'))
   AND t.tgname=item->>'name' AND t.tgtype=(item->>'bits')::int AND t.tgenabled IN ('O','A') AND t.tgqual IS NULL AND t.tgnargs=0 AND t.tgattr=''::int2vector
   AND t.tgdeferrable=(item->>'deferrable')::boolean AND t.tginitdeferred=(item->>'initially_deferred')::boolean AND t.tgparentid=0 AND t.tgoldtable IS NULL AND t.tgnewtable IS NULL
   AND p.pronamespace='__SCHEMA__'::regnamespace AND p.proname=item->>'function' AND p.pronargs=0) THEN RETURN 'workflow trigger drift';
END IF;
END LOOP;
RETURN NULL;
END $origin_bridge$;
DO $pgcat_postcheck$
BEGIN
    IF __SCHEMA__.korg_schema_problem('ready') IS NOT NULL OR __SCHEMA__.korg2_schema_problem() IS NOT NULL THEN
        RAISE EXCEPTION 'PGCAT_POSTCHECK_FAILED';
    END IF;
END $pgcat_postcheck$;
COMMIT;
