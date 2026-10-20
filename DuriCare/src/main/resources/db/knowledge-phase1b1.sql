-- GOV-001 / Governance v1.1, K01-K09 only. Explicit PostgreSQL 17 migration.
-- Caller must validate the existing lowercase schema identifier BEFORE substitution.
-- Execute as table owner, stop writers, use ON_ERROR_STOP, and ROLLBACK/close on any error.
-- No data rewrite, core-account grants, role membership change, or automatic startup execution.
BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='30s';
SET LOCAL idle_in_transaction_session_timeout='30s';
SET LOCAL transaction_timeout='120s';
DO $prerequisites$
DECLARE tbl text; relation oid; expected_owner oid; tr record;
BEGIN
    IF '__SCHEMA__' !~ '^[a-z_][a-z0-9_]{0,62}$' OR to_regnamespace('__SCHEMA__') IS NULL
        OR NOT has_schema_privilege(current_user,'__SCHEMA__','USAGE')
        OR NOT has_schema_privilege(current_user,'__SCHEMA__','CREATE') THEN
        RAISE EXCEPTION 'GOV001 invalid or inaccessible target schema';
    END IF;
    expected_owner := (SELECT oid FROM pg_roles WHERE rolname=current_user);
    FOREACH tbl IN ARRAY ARRAY['app_user','expert_profile','expert_status_audit'] LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NULL OR NOT EXISTS(SELECT FROM pg_class WHERE oid=relation AND relkind='r' AND relowner=expected_owner) THEN
            RAISE EXCEPTION 'GOV001 EXPERT prerequisite or table ownership missing';
        END IF;
        EXECUTE format('LOCK TABLE __SCHEMA__.%I IN ACCESS SHARE MODE',tbl);
    END LOOP;
    -- Exact EXPERT prerequisites are checked in the shared catalog verifier below.
    FOREACH tbl IN ARRAY ARRAY['knowledge_source','knowledge_source_revision','knowledge_chunk_revision','knowledge_audit_event'] LOOP
        relation := to_regclass(format('__SCHEMA__.%I',tbl));
        IF relation IS NOT NULL THEN
            IF NOT EXISTS(SELECT FROM pg_class WHERE oid=relation AND relkind='r' AND relowner=expected_owner) THEN
                RAISE EXCEPTION 'GOV001 incompatible existing table owner or kind';
            END IF;
            EXECUTE format('LOCK TABLE __SCHEMA__.%I IN ACCESS EXCLUSIVE MODE',tbl);
        END IF;
    END LOOP;
END $prerequisites$;

-- One read-only catalog contract is shared by migration verification and API readiness.
-- Java checks this function's exact body/security metadata before allowing its execution.
DO $install_catalog$
DECLARE body text := $catalog_body$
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
$catalog_body$; actual record;
BEGIN
    SELECT p.*,l.lanname INTO actual FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
        JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='__SCHEMA__' AND p.proname='kg_schema_problem';
    IF FOUND THEN
        IF (SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            WHERE n.nspname='__SCHEMA__' AND p.proname='kg_schema_problem')<>1
            OR actual.pronargs<>1 OR actual.proargtypes[0]<>'text'::regtype OR actual.prorettype<>'text'::regtype
            OR actual.prokind<>'f' OR actual.prosecdef OR actual.proisstrict OR actual.proretset OR actual.proleakproof
            OR actual.provolatile<>'v' OR actual.proparallel<>'u' OR actual.lanname<>'plpgsql'
            OR actual.proowner<>(SELECT oid FROM pg_roles WHERE rolname=current_user)
            OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=pg_catalog']::text[]
            OR md5(replace(actual.prosrc,E'\r\n',E'\n'))<>md5(body) THEN
            RAISE EXCEPTION 'GOV001 incompatible catalog verification function';
        END IF;
    ELSE
        EXECUTE format('CREATE FUNCTION __SCHEMA__.kg_schema_problem(mode text) RETURNS text LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS %L',body);
    END IF;
END $install_catalog$;
DO $compatible$
DECLARE problem text;
BEGIN
    problem := __SCHEMA__.kg_schema_problem('preflight');
    IF problem IS NOT NULL THEN RAISE EXCEPTION 'GOV001 incompatible schema: %',problem; END IF;
END $compatible$;

CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_source (
    id uuid PRIMARY KEY,
    owner_user_id bigint NOT NULL REFERENCES __SCHEMA__.app_user(id),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 0 CHECK(version>=0),
    latest_revision_id uuid
);
CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_source_revision (
    id uuid PRIMARY KEY,
    source_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_source(id),
    revision_number integer NOT NULL CHECK(revision_number>=1),
    base_revision_id uuid,
    status varchar(32) NOT NULL CHECK(status IN ('DRAFT','SUBMITTED','IN_REVIEW','CHANGES_REQUESTED','APPROVED','REJECTED','WITHDRAWN')),
    version bigint NOT NULL DEFAULT 0 CHECK(version>=0),
    metadata jsonb NOT NULL CHECK(jsonb_typeof(metadata)='object'),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    submitted_at timestamptz,
    closed_at timestamptz,
    submitted_by bigint REFERENCES __SCHEMA__.app_user(id),
    withdrawal_reason text,
    tier_policy_version varchar(255),
    draft_save_sequence bigint NOT NULL DEFAULT 0 CHECK(draft_save_sequence>=0),
    UNIQUE(source_id,revision_number),
    UNIQUE(id,source_id)
);
CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_chunk_revision (
    id uuid PRIMARY KEY,
    revision_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_source_revision(id),
    chunk_id uuid NOT NULL,
    position integer NOT NULL CHECK(position>=0 AND position<20),
    title varchar(200) NOT NULL,
    topic varchar(32) NOT NULL CHECK(topic IN ('IRRIGATION','FERTILIZATION','GENERAL')),
    stage varchar(32) CHECK(stage IN ('KIEN_THIET_CO_BAN','XIET_NUOC','RA_HOA','DAU_TRAI','PHAT_TRIEN_TRAI','TRUOC_THU_HOACH','CHIN_THU_HOACH')),
    content text NOT NULL,
    original_excerpt text NOT NULL,
    locator varchar(500) NOT NULL,
    applicability_notes text,
    measurement_notes text,
    UNIQUE(revision_id,chunk_id),
    UNIQUE(revision_id,position)
);
CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_audit_event (
    id uuid PRIMARY KEY,
    source_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_source(id),
    revision_id uuid,
    assignment_id uuid,
    actor_user_id bigint NOT NULL REFERENCES __SCHEMA__.app_user(id),
    occurred_at timestamptz NOT NULL,
    action varchar(32) NOT NULL,
    previous_status varchar(32),
    new_status varchar(32),
    reason text,
    previous_version bigint,
    new_version bigint,
    metadata jsonb NOT NULL CHECK(jsonb_typeof(metadata)='object')
);


DO $constraints$
DECLARE item jsonb; existing record; relation oid;
BEGIN
    FOR item IN SELECT * FROM jsonb_array_elements('[{"name": "kg_audit_actor_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (actor_user_id) REFERENCES __SCHEMA__.app_user(id)", "sqlDefinition": "FOREIGN KEY(actor_user_id) REFERENCES __SCHEMA__.app_user(id)"}, {"name": "kg_audit_metadata_object", "type": "c", "table": "knowledge_audit_event", "definition": "CHECK (jsonb_typeof(metadata) = ''object''::text)", "sqlDefinition": "CHECK(jsonb_typeof(metadata)=''object'')"}, {"name": "kg_audit_revision_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)", "sqlDefinition": "FOREIGN KEY(revision_id,source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id,source_id)"}, {"name": "kg_audit_source_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)", "sqlDefinition": "FOREIGN KEY(source_id) REFERENCES __SCHEMA__.knowledge_source(id)"}, {"name": "kg_chunk_revision_fk", "type": "f", "table": "knowledge_chunk_revision", "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)", "sqlDefinition": "FOREIGN KEY(revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"}, {"name": "kg_chunk_values", "type": "c", "table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY[''IRRIGATION''::character varying, ''FERTILIZATION''::character varying, ''GENERAL''::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY[''KIEN_THIET_CO_BAN''::character varying, ''XIET_NUOC''::character varying, ''RA_HOA''::character varying, ''DAU_TRAI''::character varying, ''PHAT_TRIEN_TRAI''::character varying, ''TRUOC_THU_HOACH''::character varying, ''CHIN_THU_HOACH''::character varying]::text[]))))", "sqlDefinition": "CHECK(position>=0 AND position<20 AND topic IN (''IRRIGATION'',''FERTILIZATION'',''GENERAL'') AND (stage IS NULL OR stage IN (''KIEN_THIET_CO_BAN'',''XIET_NUOC'',''RA_HOA'',''DAU_TRAI'',''PHAT_TRIEN_TRAI'',''TRUOC_THU_HOACH'',''CHIN_THU_HOACH'')))"}, {"name": "kg_latest_same_source_fk", "type": "f", "table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id, id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id) DEFERRABLE INITIALLY DEFERRED", "sqlDefinition": "FOREIGN KEY(latest_revision_id,id) REFERENCES __SCHEMA__.knowledge_source_revision(id,source_id) DEFERRABLE INITIALLY DEFERRED"}, {"name": "kg_owner_fk", "type": "f", "table": "knowledge_source", "definition": "FOREIGN KEY (owner_user_id) REFERENCES __SCHEMA__.app_user(id)", "sqlDefinition": "FOREIGN KEY(owner_user_id) REFERENCES __SCHEMA__.app_user(id)"}, {"name": "kg_source_version", "type": "c", "table": "knowledge_source", "definition": "CHECK (version >= 0)", "sqlDefinition": "CHECK(version>=0)"}, {"name": "kg_base_same_source_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (base_revision_id, source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id, source_id)", "sqlDefinition": "FOREIGN KEY(base_revision_id,source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id,source_id)"}, {"name": "kg_metadata_object", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (jsonb_typeof(metadata) = ''object''::text)", "sqlDefinition": "CHECK(jsonb_typeof(metadata)=''object'')"}, {"name": "kg_revision_numbers", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1 AND version >= 0 AND draft_save_sequence >= 0)", "sqlDefinition": "CHECK(revision_number>=1 AND version>=0 AND draft_save_sequence>=0)"}, {"name": "kg_revision_source_unique", "type": "u", "table": "knowledge_source_revision", "definition": "UNIQUE (id, source_id)", "sqlDefinition": "UNIQUE(id,source_id)"}, {"name": "kg_revision_status", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY[''DRAFT''::character varying, ''SUBMITTED''::character varying, ''IN_REVIEW''::character varying, ''CHANGES_REQUESTED''::character varying, ''APPROVED''::character varying, ''REJECTED''::character varying, ''WITHDRAWN''::character varying]::text[]))", "sqlDefinition": "CHECK(status IN (''DRAFT'',''SUBMITTED'',''IN_REVIEW'',''CHANGES_REQUESTED'',''APPROVED'',''REJECTED'',''WITHDRAWN''))"}, {"name": "kg_source_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)", "sqlDefinition": "FOREIGN KEY(source_id) REFERENCES __SCHEMA__.knowledge_source(id)"}, {"name": "kg_submitter_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (submitted_by) REFERENCES __SCHEMA__.app_user(id)", "sqlDefinition": "FOREIGN KEY(submitted_by) REFERENCES __SCHEMA__.app_user(id)"}, {"table": "knowledge_audit_event", "name": "kg_audit_previous_status", "type": "c", "definition": "CHECK (previous_status::text = ANY (ARRAY[''DRAFT''::character varying, ''SUBMITTED''::character varying, ''IN_REVIEW''::character varying, ''CHANGES_REQUESTED''::character varying, ''APPROVED''::character varying, ''REJECTED''::character varying, ''WITHDRAWN''::character varying]::text[]))", "sqlDefinition": "CHECK(previous_status IN (''DRAFT'',''SUBMITTED'',''IN_REVIEW'',''CHANGES_REQUESTED'',''APPROVED'',''REJECTED'',''WITHDRAWN''))"}, {"table": "knowledge_audit_event", "name": "kg_audit_new_status", "type": "c", "definition": "CHECK (new_status::text = ANY (ARRAY[''DRAFT''::character varying, ''SUBMITTED''::character varying, ''IN_REVIEW''::character varying, ''CHANGES_REQUESTED''::character varying, ''APPROVED''::character varying, ''REJECTED''::character varying, ''WITHDRAWN''::character varying]::text[]))", "sqlDefinition": "CHECK(new_status IN (''DRAFT'',''SUBMITTED'',''IN_REVIEW'',''CHANGES_REQUESTED'',''APPROVED'',''REJECTED'',''WITHDRAWN''))"}, {"table": "knowledge_audit_event", "name": "kg_audit_action", "type": "c", "definition": "CHECK (action::text = ANY (ARRAY[''SOURCE_CREATED''::character varying, ''DRAFT_SAVED''::character varying, ''REVISION_CREATED''::character varying, ''SUBMITTED''::character varying, ''WITHDRAWN''::character varying, ''ASSIGNED''::character varying, ''REASSIGNED''::character varying, ''DECIDED''::character varying]::text[]))", "sqlDefinition": "CHECK(action IN (''SOURCE_CREATED'',''DRAFT_SAVED'',''REVISION_CREATED'',''SUBMITTED'',''WITHDRAWN'',''ASSIGNED'',''REASSIGNED'',''DECIDED''))"}]'::jsonb) AS specs(value) ORDER BY CASE WHEN value->>'type'='u' THEN 0 ELSE 1 END LOOP
        relation := format('__SCHEMA__.%I',item->>'table')::regclass;
        IF NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid=relation
            AND regexp_replace(pg_get_constraintdef(oid,true),' NOT VALID$','')=item->>'definition') THEN
            EXECUTE format('ALTER TABLE __SCHEMA__.%I ADD CONSTRAINT %I %s',item->>'table',item->>'name',item->>'sqlDefinition');
        END IF;
    END LOOP;
    FOR existing IN SELECT c.oid,c.conrelid,c.conname FROM pg_constraint c JOIN pg_class t ON t.oid=c.conrelid
        JOIN pg_namespace n ON n.oid=t.relnamespace WHERE n.nspname='__SCHEMA__'
        AND t.relname IN ('knowledge_source','knowledge_source_revision','knowledge_chunk_revision','knowledge_audit_event')
        AND c.contype IN ('c','f') AND NOT c.convalidated LOOP
        EXECUTE format('ALTER TABLE %s VALIDATE CONSTRAINT %I',existing.conrelid::regclass,existing.conname);
    END LOOP;
END $constraints$;
-- Validate rows even when tables originated from Hibernate (which may lack these checks).
DO $rows$
BEGIN
    IF EXISTS(SELECT 1 FROM __SCHEMA__.knowledge_source s JOIN __SCHEMA__.app_user u ON u.id=s.owner_user_id
        WHERE u.role NOT IN ('ADMIN','EXPERT')) OR
       EXISTS(SELECT 1 FROM __SCHEMA__.knowledge_source WHERE latest_revision_id IS NULL OR version<0) OR
       EXISTS(SELECT 1 FROM __SCHEMA__.knowledge_chunk_revision WHERE position<0 OR position>=20
        OR topic NOT IN ('IRRIGATION','FERTILIZATION','GENERAL')
        OR (stage IS NOT NULL AND stage NOT IN ('KIEN_THIET_CO_BAN','XIET_NUOC','RA_HOA','DAU_TRAI','PHAT_TRIEN_TRAI','TRUOC_THU_HOACH','CHIN_THU_HOACH'))) THEN
        RAISE EXCEPTION 'Invalid existing knowledge rows; upgrade aborted';
    END IF;
END $rows$;
CREATE UNIQUE INDEX IF NOT EXISTS kg_one_active_revision ON __SCHEMA__.knowledge_source_revision(source_id)
    WHERE status IN ('DRAFT','SUBMITTED','IN_REVIEW');
CREATE UNIQUE INDEX IF NOT EXISTS kg_revision_number ON __SCHEMA__.knowledge_source_revision(source_id,revision_number);
CREATE UNIQUE INDEX IF NOT EXISTS kg_chunk_identity ON __SCHEMA__.knowledge_chunk_revision(revision_id,chunk_id);
CREATE UNIQUE INDEX IF NOT EXISTS kg_chunk_position ON __SCHEMA__.knowledge_chunk_revision(revision_id,position);
CREATE INDEX IF NOT EXISTS kg_source_owner_created ON __SCHEMA__.knowledge_source(owner_user_id,created_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS kg_source_created ON __SCHEMA__.knowledge_source(created_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS kg_latest_revision ON __SCHEMA__.knowledge_source(latest_revision_id);
CREATE INDEX IF NOT EXISTS kg_base_revision ON __SCHEMA__.knowledge_source_revision(base_revision_id);
CREATE INDEX IF NOT EXISTS kg_submitted_by ON __SCHEMA__.knowledge_source_revision(submitted_by);
CREATE INDEX IF NOT EXISTS kg_revision_queue ON __SCHEMA__.knowledge_source_revision(status,submitted_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS kg_audit_history ON __SCHEMA__.knowledge_audit_event(source_id,occurred_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS kg_audit_revision ON __SCHEMA__.knowledge_audit_event(revision_id);
CREATE INDEX IF NOT EXISTS kg_audit_actor ON __SCHEMA__.knowledge_audit_event(actor_user_id);
CREATE INDEX IF NOT EXISTS kg_chunk_logical ON __SCHEMA__.knowledge_chunk_revision(chunk_id);


DO $install_guards$
DECLARE item record;
BEGIN
    FOR item IN SELECT * FROM (VALUES
        ('kg_chunk_guard',$guard$
DECLARE target uuid; target_source uuid; state text;
BEGIN
    target=CASE WHEN TG_OP='DELETE' THEN OLD.revision_id ELSE NEW.revision_id END;
    SELECT status,source_id INTO state,target_source FROM knowledge_source_revision WHERE id=target FOR UPDATE;
    IF state IS DISTINCT FROM 'DRAFT' THEN
        RAISE EXCEPTION 'Chunks can only change in DRAFT' USING ERRCODE='23514';
    END IF;
    IF TG_OP='UPDATE' AND ROW(NEW.id,NEW.revision_id,NEW.chunk_id) IS DISTINCT FROM ROW(OLD.id,OLD.revision_id,OLD.chunk_id) THEN
        RAISE EXCEPTION 'Chunk identity is immutable' USING ERRCODE='23514';
    END IF;
    IF TG_OP<>'DELETE' AND EXISTS(SELECT 1 FROM knowledge_chunk_revision c JOIN knowledge_source_revision r ON r.id=c.revision_id
            WHERE c.chunk_id=NEW.chunk_id AND r.source_id<>target_source) THEN
        RAISE EXCEPTION 'Chunk belongs to another source' USING ERRCODE='23514';
    END IF;
    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END $guard$),
        ('kg_immutable',$guard$
BEGIN
    RAISE EXCEPTION 'Knowledge history is immutable' USING ERRCODE='23514';
END $guard$),
        ('kg_latest_required',$guard$
BEGIN
    IF EXISTS(SELECT 1 FROM knowledge_source WHERE id=NEW.id AND latest_revision_id IS NULL) THEN
        RAISE EXCEPTION 'A source requires its latest revision at commit' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END $guard$),
        ('kg_revision_guard',$guard$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Knowledge revisions cannot be deleted' USING ERRCODE='23514'; END IF;
    IF TG_OP='UPDATE' THEN
        IF ROW(NEW.id,NEW.source_id,NEW.revision_number,NEW.base_revision_id,NEW.created_at)
            IS DISTINCT FROM ROW(OLD.id,OLD.source_id,OLD.revision_number,OLD.base_revision_id,OLD.created_at) THEN
            RAISE EXCEPTION 'Revision ancestry is immutable' USING ERRCODE='23514';
        END IF;
        IF OLD.status<>'DRAFT' AND ROW(NEW.metadata,NEW.draft_save_sequence)
            IS DISTINCT FROM ROW(OLD.metadata,OLD.draft_save_sequence) THEN
            RAISE EXCEPTION 'Submitted content is immutable' USING ERRCODE='23514';
        END IF;
        IF OLD.status<>'DRAFT' AND NEW.status='DRAFT' THEN
            RAISE EXCEPTION 'A submitted revision cannot be reopened' USING ERRCODE='23514';
        END IF;
    END IF;
    RETURN NEW;
END $guard$),
        ('kg_source_guard',$guard$
BEGIN
    IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Knowledge sources cannot be deleted' USING ERRCODE='23514'; END IF;
    IF TG_OP='UPDATE' AND (NEW.id<>OLD.id OR NEW.owner_user_id<>OLD.owner_user_id OR NEW.created_at<>OLD.created_at) THEN
        RAISE EXCEPTION 'Knowledge owner and identity are immutable' USING ERRCODE='23514';
    END IF;
    IF TG_OP='INSERT' AND NOT EXISTS(SELECT 1 FROM app_user WHERE id=NEW.owner_user_id AND role IN ('ADMIN','EXPERT')) THEN
        RAISE EXCEPTION 'Invalid knowledge owner' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $guard$)
    ) v(name,body) LOOP
        IF to_regprocedure(format('__SCHEMA__.%I()',item.name)) IS NULL THEN
            EXECUTE format('CREATE FUNCTION __SCHEMA__.%I() RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=__SCHEMA__,pg_catalog,pg_temp AS %L',item.name,item.body);
        END IF;
    END LOOP;
END $install_guards$;
DO $install_triggers$
DECLARE item record;
BEGIN
    FOR item IN SELECT * FROM (VALUES
        ('knowledge_audit_event','kg_audit_immutable',$trigger$CREATE TRIGGER kg_audit_immutable BEFORE UPDATE OR DELETE OR TRUNCATE ON __SCHEMA__.knowledge_audit_event
    FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kg_immutable();$trigger$),
        ('knowledge_source','kg_source_guard',$trigger$CREATE TRIGGER kg_source_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_source
    FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kg_source_guard();$trigger$),
        ('knowledge_source','kg_latest_required',$trigger$CREATE CONSTRAINT TRIGGER kg_latest_required AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_source
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kg_latest_required();$trigger$),
        ('knowledge_source_revision','kg_revision_guard',$trigger$CREATE TRIGGER kg_revision_guard BEFORE UPDATE OR DELETE ON __SCHEMA__.knowledge_source_revision
    FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kg_revision_guard();$trigger$),
        ('knowledge_chunk_revision','kg_chunk_guard',$trigger$CREATE TRIGGER kg_chunk_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_chunk_revision
    FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kg_chunk_guard();$trigger$),
        ('knowledge_source','kg_source_no_truncate',$trigger$CREATE TRIGGER kg_source_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_source
    FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kg_immutable();$trigger$),
        ('knowledge_source_revision','kg_revision_no_truncate',$trigger$CREATE TRIGGER kg_revision_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_source_revision
    FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kg_immutable();$trigger$),
        ('knowledge_chunk_revision','kg_chunk_no_truncate',$trigger$CREATE TRIGGER kg_chunk_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_chunk_revision
    FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kg_immutable();$trigger$)
    ) v(tbl,name,definition) LOOP
        IF NOT EXISTS(SELECT FROM pg_trigger WHERE tgrelid=format('__SCHEMA__.%I',item.tbl)::regclass AND tgname=item.name) THEN
            EXECUTE item.definition;
        END IF;
    END LOOP;
END $install_triggers$;
DO $privacy$
DECLARE tbl text; role_name text;
BEGIN
    FOREACH tbl IN ARRAY ARRAY['knowledge_source','knowledge_source_revision','knowledge_chunk_revision','knowledge_audit_event'] LOOP
        EXECUTE format('ALTER TABLE __SCHEMA__.%I ENABLE ROW LEVEL SECURITY',tbl);
        EXECUTE format('REVOKE ALL ON __SCHEMA__.%I FROM PUBLIC',tbl);
        FOREACH role_name IN ARRAY ARRAY['anon','authenticated'] LOOP
            IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname=role_name) THEN
                EXECUTE format('REVOKE ALL ON __SCHEMA__.%I FROM %I',tbl,role_name);
            END IF;
        END LOOP;
    END LOOP;
END $privacy$;

DO $function_privacy$
DECLARE item record; browser record;
BEGIN
    FOR item IN SELECT p.oid FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
        WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kg_immutable','kg_source_guard','kg_latest_required','kg_revision_guard','kg_chunk_guard','kg_schema_problem') LOOP
        EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC',item.oid::regprocedure);
        FOR browser IN SELECT rolname FROM pg_roles WHERE rolname IN ('anon','authenticated') LOOP
            EXECUTE format('REVOKE ALL ON FUNCTION %s FROM %I',item.oid::regprocedure,browser.rolname);
        END LOOP;
    END LOOP;
END $function_privacy$;
DO $verify$
DECLARE problem text;
BEGIN
    problem := __SCHEMA__.kg_schema_problem('ready');
    IF problem IS NOT NULL THEN RAISE EXCEPTION 'GOV001 verification failed: %',problem; END IF;
END $verify$;
COMMIT;
