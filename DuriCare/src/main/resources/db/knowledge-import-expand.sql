-- KNOWLEDGE-IMPORT-001 C0-v2 additive PostgreSQL17 expansion.
-- Explicit separately approved operator target only; never automatic startup.
-- Validate schema identifier before token substitution. Stop-on-error/rollback on failure.
BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='30s';
SET LOCAL idle_in_transaction_session_timeout='30s';
SET LOCAL transaction_timeout='120s';
DO $ki_import_baseline$
DECLARE g text := $ki_expected_gov$
DECLARE
    contract constant jsonb := $contract${
  "expertRoleCheck": "((((role)::text = ANY ((ARRAY['ADMIN'::character varying, 'EXPERT'::character varying])::text[])) AND (farm_id IS NULL)) OR (((role)::text = 'OWNER'::text) AND (farm_id IS NOT NULL)))",
  "expertTriggers": [
    {
      "table": "app_user",
      "name": "expert_account_role_guard",
      "type": 19,
      "column": "role",
      "body": "\nBEGIN\n    IF NEW.role<>'EXPERT' AND EXISTS (SELECT FROM @@KI_BASE_SCHEMA@@.expert_profile WHERE user_id=NEW.id) THEN\n        RAISE EXCEPTION 'Account with expert profile must remain EXPERT' USING ERRCODE='23514';\n    END IF;\n    RETURN NEW;\nEND "
    },
    {
      "table": "expert_profile",
      "name": "expert_profile_account_guard",
      "type": 23,
      "column": null,
      "body": "\nBEGIN\n    PERFORM 1 FROM @@KI_BASE_SCHEMA@@.app_user WHERE id=NEW.user_id AND role='EXPERT' AND farm_id IS NULL FOR SHARE;\n    IF NOT FOUND THEN RAISE EXCEPTION 'Only EXPERT accounts may have a profile' USING ERRCODE='23514'; END IF;\n    IF TG_OP='UPDATE' AND NEW.user_id<>OLD.user_id THEN\n        RAISE EXCEPTION 'Expert profile ownership is immutable' USING ERRCODE='23514';\n    END IF;\n    RETURN NEW;\nEND "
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
  {"name": "kg_audit_actor_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (actor_user_id) REFERENCES @@KI_BASE_SCHEMA@@.app_user(id)"},
  {"name": "kg_audit_metadata_object", "type": "c", "table": "knowledge_audit_event", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"name": "kg_audit_revision_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id, source_id)"},
  {"name": "kg_audit_source_fk", "type": "f", "table": "knowledge_audit_event", "definition": "FOREIGN KEY (source_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source(id)"},
  {"name": "kg_chunk_revision_fk", "type": "f", "table": "knowledge_chunk_revision", "definition": "FOREIGN KEY (revision_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id)"},
  {"name": "kg_chunk_values", "type": "c", "table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))"},
  {"name": "kg_latest_same_source_fk", "type": "f", "table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id, id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id, source_id) DEFERRABLE INITIALLY DEFERRED"},
  {"name": "kg_owner_fk", "type": "f", "table": "knowledge_source", "definition": "FOREIGN KEY (owner_user_id) REFERENCES @@KI_BASE_SCHEMA@@.app_user(id)"},
  {"name": "kg_source_version", "type": "c", "table": "knowledge_source", "definition": "CHECK (version >= 0)"},
  {"name": "kg_base_same_source_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (base_revision_id, source_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id, source_id)"},
  {"name": "kg_metadata_object", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"name": "kg_revision_numbers", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1 AND version >= 0 AND draft_save_sequence >= 0)"},
  {"name": "kg_revision_source_unique", "type": "u", "table": "knowledge_source_revision", "definition": "UNIQUE (id, source_id)"},
  {"name": "kg_revision_status", "type": "c", "table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"name": "kg_source_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (source_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source(id)"},
  {"name": "kg_submitter_fk", "type": "f", "table": "knowledge_source_revision", "definition": "FOREIGN KEY (submitted_by) REFERENCES @@KI_BASE_SCHEMA@@.app_user(id)"},
  {"table": "knowledge_audit_event", "name": "kg_audit_previous_status", "type": "c", "definition": "CHECK (previous_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "name": "kg_audit_new_status", "type": "c", "definition": "CHECK (new_status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_audit_event", "name": "kg_audit_action", "type": "c", "definition": "CHECK (action::text = ANY (ARRAY['SOURCE_CREATED'::character varying, 'DRAFT_SAVED'::character varying, 'REVISION_CREATED'::character varying, 'SUBMITTED'::character varying, 'WITHDRAWN'::character varying, 'ASSIGNED'::character varying, 'REASSIGNED'::character varying, 'DECIDED'::character varying]::text[]))"}
],
"allowedConstraints": [
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (actor_user_id) REFERENCES @@KI_BASE_SCHEMA@@.app_user(id)"},
  {"table": "knowledge_audit_event", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id, source_id)"},
  {"table": "knowledge_audit_event", "definition": "FOREIGN KEY (source_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source(id)"},
  {"table": "knowledge_audit_event", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_chunk_revision", "definition": "FOREIGN KEY (revision_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id)"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20 AND (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[])) AND (stage IS NULL OR (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))))"},
  {"table": "knowledge_chunk_revision", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (\"position\" >= 0 AND \"position\" < 20)"},
  {"table": "knowledge_chunk_revision", "definition": "UNIQUE (revision_id, chunk_id)"},
  {"table": "knowledge_chunk_revision", "definition": "UNIQUE (revision_id, \"position\")"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (stage::text = ANY (ARRAY['KIEN_THIET_CO_BAN'::character varying, 'XIET_NUOC'::character varying, 'RA_HOA'::character varying, 'DAU_TRAI'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'TRUOC_THU_HOACH'::character varying, 'CHIN_THU_HOACH'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (topic::text = ANY (ARRAY['IRRIGATION'::character varying, 'FERTILIZATION'::character varying, 'GENERAL'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (stage::text = ANY (ARRAY['CHIN_THU_HOACH'::character varying, 'DAU_TRAI'::character varying, 'KIEN_THIET_CO_BAN'::character varying, 'PHAT_TRIEN_TRAI'::character varying, 'RA_HOA'::character varying, 'TRUOC_THU_HOACH'::character varying, 'XIET_NUOC'::character varying]::text[]))"},
  {"table": "knowledge_chunk_revision", "definition": "CHECK (topic::text = ANY (ARRAY['FERTILIZATION'::character varying, 'GENERAL'::character varying, 'IRRIGATION'::character varying]::text[]))"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id, id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id, source_id) DEFERRABLE INITIALLY DEFERRED"},
  {"table": "knowledge_source", "definition": "FOREIGN KEY (owner_user_id) REFERENCES @@KI_BASE_SCHEMA@@.app_user(id)"},
  {"table": "knowledge_source", "definition": "CHECK (version >= 0)"},
  {"table": "knowledge_source", "definition": "PRIMARY KEY (id)"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (base_revision_id, source_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id, source_id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (jsonb_typeof(metadata) = 'object'::text)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (revision_number >= 1 AND version >= 0 AND draft_save_sequence >= 0)"},
  {"table": "knowledge_source_revision", "definition": "UNIQUE (id, source_id)"},
  {"table": "knowledge_source_revision", "definition": "CHECK (status::text = ANY (ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying, 'CHANGES_REQUESTED'::character varying, 'APPROVED'::character varying, 'REJECTED'::character varying, 'WITHDRAWN'::character varying]::text[]))"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (source_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source(id)"},
  {"table": "knowledge_source_revision", "definition": "FOREIGN KEY (submitted_by) REFERENCES @@KI_BASE_SCHEMA@@.app_user(id)"},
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
  {"table": "knowledge_source", "definition": "FOREIGN KEY (latest_revision_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id)"}
],
"indexes": [
  {"name": "kg_audit_actor", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_actor ON @@KI_BASE_SCHEMA@@.knowledge_audit_event USING btree (actor_user_id)"},
  {"name": "kg_audit_history", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_history ON @@KI_BASE_SCHEMA@@.knowledge_audit_event USING btree (source_id, occurred_at DESC, id DESC)"},
  {"name": "kg_audit_revision", "table": "knowledge_audit_event", "unique": false, "definition": "CREATE INDEX kg_audit_revision ON @@KI_BASE_SCHEMA@@.knowledge_audit_event USING btree (revision_id)"},
  {"name": "kg_base_revision", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_base_revision ON @@KI_BASE_SCHEMA@@.knowledge_source_revision USING btree (base_revision_id)"},
  {"name": "kg_chunk_identity", "table": "knowledge_chunk_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_chunk_identity ON @@KI_BASE_SCHEMA@@.knowledge_chunk_revision USING btree (revision_id, chunk_id)"},
  {"name": "kg_chunk_logical", "table": "knowledge_chunk_revision", "unique": false, "definition": "CREATE INDEX kg_chunk_logical ON @@KI_BASE_SCHEMA@@.knowledge_chunk_revision USING btree (chunk_id)"},
  {"name": "kg_chunk_position", "table": "knowledge_chunk_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_chunk_position ON @@KI_BASE_SCHEMA@@.knowledge_chunk_revision USING btree (revision_id, \"position\")"},
  {"name": "kg_latest_revision", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_latest_revision ON @@KI_BASE_SCHEMA@@.knowledge_source USING btree (latest_revision_id)"},
  {"name": "kg_one_active_revision", "table": "knowledge_source_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_one_active_revision ON @@KI_BASE_SCHEMA@@.knowledge_source_revision USING btree (source_id) WHERE ((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'SUBMITTED'::character varying, 'IN_REVIEW'::character varying])::text[]))"},
  {"name": "kg_revision_number", "table": "knowledge_source_revision", "unique": true, "definition": "CREATE UNIQUE INDEX kg_revision_number ON @@KI_BASE_SCHEMA@@.knowledge_source_revision USING btree (source_id, revision_number)"},
  {"name": "kg_revision_queue", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_revision_queue ON @@KI_BASE_SCHEMA@@.knowledge_source_revision USING btree (status, submitted_at DESC, id DESC)"},
  {"name": "kg_source_created", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_source_created ON @@KI_BASE_SCHEMA@@.knowledge_source USING btree (created_at DESC, id DESC)"},
  {"name": "kg_source_owner_created", "table": "knowledge_source", "unique": false, "definition": "CREATE INDEX kg_source_owner_created ON @@KI_BASE_SCHEMA@@.knowledge_source USING btree (owner_user_id, created_at DESC, id DESC)"},
  {"name": "kg_submitted_by", "table": "knowledge_source_revision", "unique": false, "definition": "CREATE INDEX kg_submitted_by ON @@KI_BASE_SCHEMA@@.knowledge_source_revision USING btree (submitted_by)"}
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
    SELECT relowner INTO expected_owner FROM pg_class WHERE oid=to_regclass('@@KI_BASE_SCHEMA@@.expert_profile');
    IF expected_owner IS NULL THEN RETURN 'missing EXPERT prerequisite'; END IF;
    -- Shared by preflight and runtime readiness; no EXPERT DDL or application-row reads.
    FOREACH tbl IN ARRAY ARRAY['app_user','expert_profile','expert_status_audit'] LOOP
        IF NOT EXISTS(SELECT FROM pg_class WHERE oid=to_regclass(format('@@KI_BASE_SCHEMA@@.%I',tbl))
            AND relkind='r' AND relowner=expected_owner) THEN RETURN 'incompatible EXPERT prerequisite table'; END IF;
    END LOOP;
    IF (SELECT count(*) FROM pg_class WHERE oid IN ('@@KI_BASE_SCHEMA@@.expert_profile'::regclass,'@@KI_BASE_SCHEMA@@.expert_status_audit'::regclass)
        AND relrowsecurity AND NOT relforcerowsecurity)<>2
        OR NOT EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid='@@KI_BASE_SCHEMA@@.app_user'::regclass
            AND c.conname='ck_app_user_role_farm' AND c.contype='c' AND c.convalidated
            AND NOT c.connoinherit AND c.conislocal AND c.coninhcount=0
            AND NOT c.condeferrable AND NOT c.condeferred
            AND pg_get_expr(c.conbin,c.conrelid,false)=contract->>'expertRoleCheck') THEN
        RETURN 'incompatible EXPERT role/farm CHECK or RLS prerequisite';
    END IF;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'expertTriggers') LOOP
        relation := format('@@KI_BASE_SCHEMA@@.%I',item->>'table')::regclass;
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
            AND n.nspname='@@KI_BASE_SCHEMA@@' AND p.proname=item->>'name'
            AND p.oid=to_regprocedure(format('@@KI_BASE_SCHEMA@@.%I()',item->>'name'))
            AND p.proowner=expected_owner AND p.prokind='f' AND NOT p.prosecdef AND p.pronargs=0
            AND p.prorettype='trigger'::regtype AND l.lanname='plpgsql'
            AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u'
            AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
            AND replace(p.prosrc,E'\r\n',E'\n')=item->>'body') THEN
            RETURN 'incompatible EXPERT prerequisite trigger binding';
        END IF;
    END LOOP;
    FOREACH tbl IN ARRAY tables LOOP
        relation := to_regclass(format('@@KI_BASE_SCHEMA@@.%I',tbl));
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
        relation := to_regclass(format('@@KI_BASE_SCHEMA@@.%I',item->>'table'));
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
        relation := to_regclass(format('@@KI_BASE_SCHEMA@@.%I',tbl));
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
        relation := to_regclass(format('@@KI_BASE_SCHEMA@@.%I',tbl));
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
                    OR pg_get_indexdef(actual.indexrelid)<>format('CREATE UNIQUE INDEX %I ON @@KI_BASE_SCHEMA@@.%I USING btree %s',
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
        relation := to_regclass(format('@@KI_BASE_SCHEMA@@.%I',item->>'table'));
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
            LEFT JOIN pg_index x ON x.indexrelid=c.oid WHERE n.nspname='@@KI_BASE_SCHEMA@@' AND c.relname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing required index'; END IF;
        ELSIF actual.indexrelid IS NULL OR NOT actual.indisvalid OR NOT actual.indisready OR NOT actual.indislive
            OR actual.indisunique<>(item->>'unique')::boolean OR pg_get_indexdef(actual.oid)<>item->>'definition' THEN
            RETURN 'incompatible or invalid index';
        END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'functions') LOOP
        SELECT p.*,l.lanname INTO actual FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='@@KI_BASE_SCHEMA@@' AND p.proname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing guard function'; END IF;
            CONTINUE;
        END IF;
        IF (SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            WHERE n.nspname='@@KI_BASE_SCHEMA@@' AND p.proname=item->>'name')<>1
            OR actual.pronargs<>0 OR actual.prorettype<>'trigger'::regtype OR actual.prokind<>'f'
            OR actual.prosecdef OR actual.proowner<>expected_owner OR actual.lanname<>'plpgsql'
            OR actual.provolatile<>'v' OR actual.proparallel<>'u' OR actual.proisstrict OR actual.proretset OR actual.proleakproof
            OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=@@KI_BASE_SCHEMA@@, pg_catalog, pg_temp']::text[]
            OR md5(replace(actual.prosrc,E'\r\n',E'\n'))<>item->>'md5' THEN RETURN 'incompatible guard function'; END IF;
    END LOOP;
    FOR item IN SELECT * FROM jsonb_array_elements(contract->'triggers') LOOP
        relation := to_regclass(format('@@KI_BASE_SCHEMA@@.%I',item->>'table'));
        IF relation IS NULL THEN CONTINUE; END IF;
        IF EXISTS(SELECT FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
            WHERE n.nspname='@@KI_BASE_SCHEMA@@' AND c.relname=ANY(tables) AND t.tgname=item->>'name' AND t.tgrelid<>relation) THEN
            RETURN 'incompatible trigger table';
        END IF;
        SELECT t.*,p.proname,n.nspname INTO actual FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid
            JOIN pg_namespace n ON n.oid=p.pronamespace WHERE t.tgrelid=relation AND t.tgname=item->>'name';
        IF NOT FOUND THEN
            IF mode='ready' THEN RETURN 'missing guard trigger'; END IF;
        ELSIF actual.tgisinternal OR actual.tgenabled NOT IN ('O','A') OR actual.tgtype<>(item->>'type')::integer
            OR actual.proname<>item->>'function' OR actual.nspname<>'@@KI_BASE_SCHEMA@@'
            OR actual.tgnargs<>0 OR cardinality(actual.tgattr::smallint[])<>0 OR actual.tgqual IS NOT NULL
            OR actual.tgoldtable IS NOT NULL OR actual.tgnewtable IS NOT NULL
            OR actual.tgdeferrable<>(item->>'deferrable')::boolean OR actual.tginitdeferred<>(item->>'deferred')::boolean
            OR (actual.tgconstraint<>0)<>(item->>'deferrable')::boolean THEN RETURN 'incompatible trigger binding or firing mode'; END IF;
    END LOOP;
    IF mode='ready' THEN
        IF NOT has_schema_privilege(current_user,'@@KI_BASE_SCHEMA@@','USAGE') THEN RETURN 'backend schema access missing'; END IF;
        FOR actual IN SELECT p.* FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
            WHERE n.nspname='@@KI_BASE_SCHEMA@@' AND p.proname IN ('kg_immutable','kg_source_guard','kg_latest_required','kg_revision_guard','kg_chunk_guard','kg_schema_problem') LOOP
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
$ki_expected_gov$;
 w text := $ki_expected_workflow$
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
      "definition": "FOREIGN KEY (assigned_by) REFERENCES @@KI_BASE_SCHEMA@@.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_closer",
      "definition": "FOREIGN KEY (closed_by) REFERENCES @@KI_BASE_SCHEMA@@.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_link",
      "definition": "TRIGGER DEFERRABLE INITIALLY DEFERRED"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_previous",
      "definition": "FOREIGN KEY (replaces_assignment_id, revision_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_review_assignment(id, revision_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_reviewer",
      "definition": "FOREIGN KEY (reviewer_user_id) REFERENCES @@KI_BASE_SCHEMA@@.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision",
      "definition": "FOREIGN KEY (revision_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id)"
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
      "definition": "FOREIGN KEY (reviewer_user_id) REFERENCES @@KI_BASE_SCHEMA@@.app_user(id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision",
      "definition": "UNIQUE (revision_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision_fk",
      "definition": "FOREIGN KEY (revision_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_source_revision(id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_tuple",
      "definition": "FOREIGN KEY (assignment_id, revision_id, reviewer_user_id) REFERENCES @@KI_BASE_SCHEMA@@.knowledge_review_assignment(id, revision_id, reviewer_user_id)"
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
      "definition": "CREATE INDEX kg2_assignment_actor_index ON @@KI_BASE_SCHEMA@@.knowledge_review_assignment USING btree (assigned_by)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_closer_index",
      "definition": "CREATE INDEX kg2_assignment_closer_index ON @@KI_BASE_SCHEMA@@.knowledge_review_assignment USING btree (closed_by)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_previous_index",
      "definition": "CREATE INDEX kg2_assignment_previous_index ON @@KI_BASE_SCHEMA@@.knowledge_review_assignment USING btree (replaces_assignment_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_index",
      "definition": "CREATE INDEX kg2_assignment_revision_index ON @@KI_BASE_SCHEMA@@.knowledge_review_assignment USING btree (revision_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_tuple",
      "definition": "CREATE UNIQUE INDEX kg2_assignment_revision_tuple ON @@KI_BASE_SCHEMA@@.knowledge_review_assignment USING btree (id, revision_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_tuple",
      "definition": "CREATE UNIQUE INDEX kg2_assignment_tuple ON @@KI_BASE_SCHEMA@@.knowledge_review_assignment USING btree (id, revision_id, reviewer_user_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_one_active_assignment",
      "definition": "CREATE UNIQUE INDEX kg2_one_active_assignment ON @@KI_BASE_SCHEMA@@.knowledge_review_assignment USING btree (revision_id) WHERE ((status)::text = 'ACTIVE'::text)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_reviewer_queue",
      "definition": "CREATE INDEX kg2_reviewer_queue ON @@KI_BASE_SCHEMA@@.knowledge_review_assignment USING btree (reviewer_user_id, status, assigned_at DESC, id DESC)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "knowledge_review_assignment_pkey",
      "definition": "CREATE UNIQUE INDEX knowledge_review_assignment_pkey ON @@KI_BASE_SCHEMA@@.knowledge_review_assignment USING btree (id)",
      "is_unique": true,
      "is_primary": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_assignment",
      "definition": "CREATE UNIQUE INDEX kg2_decision_assignment ON @@KI_BASE_SCHEMA@@.knowledge_review_decision USING btree (assignment_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_reviewer_index",
      "definition": "CREATE INDEX kg2_decision_reviewer_index ON @@KI_BASE_SCHEMA@@.knowledge_review_decision USING btree (reviewer_user_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision",
      "definition": "CREATE UNIQUE INDEX kg2_decision_revision ON @@KI_BASE_SCHEMA@@.knowledge_review_decision USING btree (revision_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "knowledge_review_decision_pkey",
      "definition": "CREATE UNIQUE INDEX knowledge_review_decision_pkey ON @@KI_BASE_SCHEMA@@.knowledge_review_decision USING btree (id)",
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
:=(SELECT relowner FROM pg_class WHERE oid=to_regclass('@@KI_BASE_SCHEMA@@.knowledge_source'));
 FOREACH
tab IN ARRAY ARRAY['knowledge_review_assignment','knowledge_review_decision'] LOOP
  t:=to_regclass(format('%I.%I','@@KI_BASE_SCHEMA@@',tab));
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
EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid=t AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'constraints') e WHERE e->>'table_name'=tab AND e->>'name'=c.conname)) THEN RETURN 'unexpected workflow constraint';
END IF;
  IF
EXISTS(SELECT FROM pg_index i JOIN pg_class k ON k.oid=i.indexrelid WHERE i.indrelid=t AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'indexes') e WHERE e->>'table_name'=tab AND e->>'name'=k.relname)) THEN RETURN 'unexpected workflow index';
END IF;
  IF
EXISTS(SELECT FROM pg_trigger g WHERE g.tgrelid=t AND NOT g.tgisinternal AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'triggers') e WHERE e->>'table_name'=tab AND e->>'name'=g.tgname)) THEN RETURN 'unexpected workflow trigger';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'columns') LOOP IF NOT EXISTS(SELECT FROM pg_attribute a WHERE a.attrelid=to_regclass(format('%I.%I','@@KI_BASE_SCHEMA@@',item->>'table_name')) AND a.attname=item->>'name'
    AND format_type(a.atttypid,a.atttypmod)=item->>'type' AND a.attnotnull=(item->>'not_null')::boolean AND a.attnum>0 AND NOT a.attisdropped AND a.attgenerated='' AND a.attidentity=''
    AND NOT EXISTS(SELECT FROM pg_attrdef d WHERE d.adrelid=a.attrelid AND d.adnum=a.attnum)) THEN RETURN 'workflow column drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'constraints') LOOP IF NOT EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid=to_regclass(format('%I.%I','@@KI_BASE_SCHEMA@@',item->>'table_name')) AND c.conname=item->>'name' AND c.convalidated AND c.conislocal AND c.coninhcount=0 AND pg_get_constraintdef(c.oid,false)=item->>'definition') THEN RETURN 'workflow constraint drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'indexes') LOOP IF NOT EXISTS(SELECT FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid WHERE i.indrelid=to_regclass(format('%I.%I','@@KI_BASE_SCHEMA@@',item->>'table_name')) AND c.relname=item->>'name'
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
WHERE n.nspname = '@@KI_BASE_SCHEMA@@'
  AND p.proname = item ->>'name';
IF
NOT FOUND THEN RETURN 'workflow function missing';
END IF;
  IF
actual.pronargs<>0 OR actual.prorettype<>'trigger'::regtype OR actual.prosecdef OR actual.prokind<>'f' OR actual.lanname<>'plpgsql' OR actual.proowner<>owner_id
   OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=@@KI_BASE_SCHEMA@@, pg_catalog, pg_temp']::text[]
   OR md5(replace(replace(actual.prosrc,chr(13)||chr(10),chr(10)),'@@KI_BASE_SCHEMA@@',repeat(chr(95),2)||'SCHEMA'||repeat(chr(95),2)))<>item->>'hash' THEN RETURN 'workflow function drift';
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
FROM jsonb_array_elements(contract -> 'triggers') LOOP IF NOT EXISTS(SELECT FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid WHERE t.tgrelid=to_regclass(format('%I.%I','@@KI_BASE_SCHEMA@@',item->>'table_name'))
   AND t.tgname=item->>'name' AND t.tgtype=(item->>'bits')::int AND t.tgenabled IN ('O','A') AND t.tgqual IS NULL AND t.tgnargs=0 AND t.tgattr=''::int2vector
   AND t.tgdeferrable=(item->>'deferrable')::boolean AND t.tginitdeferred=(item->>'initially_deferred')::boolean AND t.tgparentid=0 AND t.tgoldtable IS NULL AND t.tgnewtable IS NULL
   AND p.pronamespace='@@KI_BASE_SCHEMA@@'::regnamespace AND p.proname=item->>'function' AND p.pronargs=0) THEN RETURN 'workflow trigger drift';
END IF;
END LOOP;
RETURN NULL;
END $ki_expected_workflow$;
 trusted boolean;
BEGIN
 IF '__SCHEMA__' !~ '^[a-z_][a-z0-9_]{0,62}$' OR to_regnamespace('__SCHEMA__') IS NULL THEN RAISE EXCEPTION 'IMPORT invalid schema'; END IF;
 SELECT count(*)=1 AND coalesce(bool_and(p.pronargs=1 AND p.proargtypes[0]='text'::regtype AND p.prorettype='text'::regtype
 AND p.prokind='f' AND NOT p.prosecdef AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof
 AND p.provolatile='v' AND p.proparallel='u' AND l.lanname='plpgsql' AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
 AND p.proowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source'))
 AND md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=md5(replace(g,'@@KI_BASE_SCHEMA@@','__SCHEMA__'))),false) INTO trusted
 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='__SCHEMA__' AND p.proname='kg_schema_problem';
 IF NOT trusted THEN RAISE EXCEPTION 'IMPORT untrusted GOV verifier'; END IF;
 IF __SCHEMA__.kg_schema_problem('ready') IS NOT NULL THEN RAISE EXCEPTION 'IMPORT GOV not ready'; END IF;
 SELECT count(*)=1 AND coalesce(bool_and(p.pronargs=0 AND p.prorettype='text'::regtype
 AND p.prokind='f' AND NOT p.prosecdef AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof
 AND p.provolatile='v' AND p.proparallel='u' AND l.lanname='plpgsql' AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
 AND p.proowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source'))
 AND md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=md5(replace(w,'@@KI_BASE_SCHEMA@@','__SCHEMA__'))),false) INTO trusted
 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='__SCHEMA__' AND p.proname='kg2_schema_problem';
 IF NOT trusted THEN RAISE EXCEPTION 'IMPORT untrusted GOV002 verifier'; END IF;
 IF __SCHEMA__.kg2_schema_problem() IS NOT NULL THEN RAISE EXCEPTION 'IMPORT GOV002 not ready'; END IF;
END $ki_import_baseline$;

DO $precheck$
DECLARE t text;
BEGIN
 IF '__SCHEMA__' !~ '^[a-z_][a-z0-9_]{0,62}$' OR to_regnamespace('__SCHEMA__') IS NULL THEN
  RAISE EXCEPTION 'IMPORT invalid schema';
 END IF;
 -- Operator must first verify all existing trusted GOV/PUB catalog function
 -- hashes and their ready results, never invoke an untrusted substituted body.
 FOREACH t IN ARRAY ARRAY['app_user','knowledge_source','knowledge_source_revision','knowledge_audit_event'] LOOP
  IF NOT EXISTS(SELECT FROM pg_class WHERE oid=to_regclass(format('__SCHEMA__.%I',t)) AND relkind='r' AND relowner=current_user::regrole) THEN
   RAISE EXCEPTION 'IMPORT baseline owner/table missing';
  END IF;
 END LOOP;
 PERFORM pg_advisory_xact_lock(hashtextextended('__SCHEMA__:KNOWLEDGE-IMPORT-001',0));
 FOREACH t IN ARRAY ARRAY['knowledge_import_session','knowledge_import_document','knowledge_import_revision_snapshot'] LOOP
  IF to_regclass(format('__SCHEMA__.%I',t)) IS NOT NULL THEN
   RAISE EXCEPTION 'IMPORT existing object requires exact catalog review';
  END IF;
 END LOOP;
END $precheck$;

CREATE TABLE __SCHEMA__.knowledge_import_session (
 id uuid PRIMARY KEY,
 owner_user_id bigint NOT NULL REFERENCES __SCHEMA__.app_user(id),
 state varchar(16) NOT NULL CHECK(state IN ('READY','CONSUMED','CANCELLED','EXPIRED')),
 version bigint NOT NULL,
 created_at timestamptz NOT NULL,
 expires_at timestamptz NOT NULL,
 transitioned_at timestamptz,
 purge_after timestamptz NOT NULL,
 file_info jsonb NOT NULL CHECK(jsonb_typeof(file_info)='object' AND octet_length(file_info::text)<=4096),
 preview jsonb,
 request_id uuid,
 request_sha256 varchar(64),
 receipt jsonb,
 source_id uuid REFERENCES __SCHEMA__.knowledge_source(id),
 revision_id uuid,
 document_id uuid,
 CONSTRAINT ki_session_request UNIQUE(owner_user_id,request_id),
 CONSTRAINT ki_session_revision FOREIGN KEY(revision_id,source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id,source_id),
 CONSTRAINT ki_session_times CHECK(expires_at=created_at+interval '30 minutes'),
 CONSTRAINT ki_session_shape CHECK(
  (state='READY' AND version=0 AND transitioned_at IS NULL
   AND purge_after=expires_at+interval '30 days'
   AND preview IS NOT NULL AND jsonb_typeof(preview)='object' AND octet_length(preview::text)<=2097152
   AND request_id IS NULL AND request_sha256 IS NULL AND receipt IS NULL
   AND source_id IS NULL AND revision_id IS NULL AND document_id IS NULL)
  OR
  (state IN ('CONSUMED','CANCELLED','EXPIRED') AND version=1 AND transitioned_at IS NOT NULL
   AND purge_after=transitioned_at+interval '30 days' AND preview IS NULL
   AND ((state='CONSUMED' AND request_id IS NOT NULL AND request_sha256 ~ '^[0-9a-f]{64}$'
         AND request_sha256 IS NOT NULL AND receipt IS NOT NULL AND jsonb_typeof(receipt)='object'
         AND octet_length(receipt::text)<=2097152 AND source_id IS NOT NULL AND revision_id IS NOT NULL AND document_id IS NOT NULL)
        OR (state IN ('CANCELLED','EXPIRED') AND request_id IS NULL AND request_sha256 IS NULL
            AND receipt IS NULL AND source_id IS NULL AND revision_id IS NULL AND document_id IS NULL))))
);
CREATE INDEX ki_session_owner_page ON __SCHEMA__.knowledge_import_session(owner_user_id,created_at DESC,id DESC);
CREATE INDEX ki_session_ready_expiry ON __SCHEMA__.knowledge_import_session(expires_at,id) WHERE state='READY';
CREATE INDEX ki_session_purge ON __SCHEMA__.knowledge_import_session(purge_after,id) WHERE state<>'READY';

CREATE TABLE __SCHEMA__.knowledge_import_document (
 id uuid PRIMARY KEY,
 import_id uuid NOT NULL UNIQUE, -- deliberately no FK to purged temporary session
 source_id uuid NOT NULL UNIQUE REFERENCES __SCHEMA__.knowledge_source(id),
 owner_user_id bigint NOT NULL REFERENCES __SCHEMA__.app_user(id),
 created_at timestamptz NOT NULL DEFAULT transaction_timestamp(),
 file_info jsonb NOT NULL CHECK(jsonb_typeof(file_info)='object' AND octet_length(file_info::text)<=4096),
 original_file_sha256 varchar(64) NOT NULL CHECK(original_file_sha256 ~ '^[0-9a-f]{64}$'),
 parser varchar(32) NOT NULL CHECK(parser IN ('JDK-UTF8','PDFBox','JDK-DOCX')),
 parser_version varchar(80) NOT NULL,
 normalization varchar(32) NOT NULL CHECK(normalization='DURI-IMPORT-TEXT-1'),
 extracted_text text NOT NULL CHECK(length(extracted_text) BETWEEN 1 AND 120000 AND octet_length(extracted_text)<=480000),
 extracted_text_sha256 varchar(64) NOT NULL CHECK(extracted_text_sha256 ~ '^[0-9a-f]{64}$'),
 segments jsonb NOT NULL CHECK(jsonb_typeof(segments)='array' AND jsonb_array_length(segments) BETWEEN 1 AND 2000),
 warnings jsonb NOT NULL CHECK(jsonb_typeof(warnings)='array' AND jsonb_array_length(warnings)<=12),
 counters jsonb NOT NULL CHECK(jsonb_typeof(counters)='object'),
 CONSTRAINT ki_document_tuple UNIQUE(id,source_id),
 CONSTRAINT ki_document_payload CHECK(octet_length(segments::text)+octet_length(extracted_text)+octet_length(warnings::text)+octet_length(counters::text)<=2097152)
);
ALTER TABLE __SCHEMA__.knowledge_import_session ADD CONSTRAINT ki_session_document
 FOREIGN KEY(document_id,source_id) REFERENCES __SCHEMA__.knowledge_import_document(id,source_id);

CREATE TABLE __SCHEMA__.knowledge_import_revision_snapshot (
 id uuid PRIMARY KEY,
 document_id uuid NOT NULL,
 source_id uuid NOT NULL,
 revision_id uuid NOT NULL,
 draft_save_sequence bigint NOT NULL CHECK(draft_save_sequence>=0),
 actor_user_id bigint NOT NULL REFERENCES __SCHEMA__.app_user(id),
 saved_at timestamptz NOT NULL DEFAULT transaction_timestamp(),
 metadata_sha256 varchar(64) NOT NULL CHECK(metadata_sha256 ~ '^[0-9a-f]{64}$'),
 chunks_sha256 varchar(64) NOT NULL CHECK(chunks_sha256 ~ '^[0-9a-f]{64}$'),
 omitted_utf16_units integer CHECK(omitted_utf16_units BETWEEN 0 AND 120000),
 chunk_lineage jsonb NOT NULL CHECK(jsonb_typeof(chunk_lineage)='array' AND jsonb_array_length(chunk_lineage)<=20 AND octet_length(chunk_lineage::text)<=2097152),
 CONSTRAINT ki_snapshot_document FOREIGN KEY(document_id,source_id) REFERENCES __SCHEMA__.knowledge_import_document(id,source_id),
 CONSTRAINT ki_snapshot_revision FOREIGN KEY(revision_id,source_id) REFERENCES __SCHEMA__.knowledge_source_revision(id,source_id),
 CONSTRAINT ki_snapshot_sequence UNIQUE(revision_id,draft_save_sequence)
);
CREATE INDEX ki_snapshot_document_history ON __SCHEMA__.knowledge_import_revision_snapshot(document_id,saved_at,id);

CREATE FUNCTION __SCHEMA__.ki_append_only() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $body$
BEGIN
 RAISE EXCEPTION 'IMPORT provenance is append-only' USING ERRCODE='23514';
END $body$;
CREATE TRIGGER ki_document_immutable BEFORE UPDATE OR DELETE ON __SCHEMA__.knowledge_import_document FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.ki_append_only();
CREATE TRIGGER ki_document_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_import_document FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.ki_append_only();
CREATE TRIGGER ki_snapshot_immutable BEFORE UPDATE OR DELETE ON __SCHEMA__.knowledge_import_revision_snapshot FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.ki_append_only();
CREATE TRIGGER ki_snapshot_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_import_revision_snapshot FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.ki_append_only();
CREATE TRIGGER ki_session_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_import_session FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.ki_append_only();

CREATE FUNCTION __SCHEMA__.ki_session_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $body$
BEGIN
 IF TG_OP='INSERT' THEN
  IF NEW.state<>'READY' OR NEW.version<>0 THEN RAISE EXCEPTION 'IMPORT initial state invalid' USING ERRCODE='23514'; END IF;
  NEW.created_at:=transaction_timestamp(); NEW.expires_at:=NEW.created_at+interval '30 minutes';
  NEW.purge_after:=NEW.expires_at+interval '30 days'; RETURN NEW;
 END IF;
 IF TG_OP='DELETE' THEN
  IF OLD.state='READY' OR OLD.purge_after>clock_timestamp() THEN RAISE EXCEPTION 'IMPORT retention not elapsed' USING ERRCODE='23514'; END IF;
  RETURN OLD;
 END IF;
 IF OLD.state<>'READY' OR NEW.state NOT IN ('CONSUMED','CANCELLED','EXPIRED')
  OR ROW(NEW.id,NEW.owner_user_id,NEW.created_at,NEW.expires_at,NEW.file_info)
     IS DISTINCT FROM ROW(OLD.id,OLD.owner_user_id,OLD.created_at,OLD.expires_at,OLD.file_info) THEN
  RAISE EXCEPTION 'IMPORT illegal session mutation' USING ERRCODE='23514';
 END IF;
 IF (NEW.state IN ('CONSUMED','CANCELLED') AND clock_timestamp()>=OLD.expires_at)
    OR (NEW.state='EXPIRED' AND clock_timestamp()<OLD.expires_at) THEN
  RAISE EXCEPTION 'IMPORT expiry transition invalid' USING ERRCODE='23514';
 END IF;
 NEW.version:=1; NEW.transitioned_at:=clock_timestamp(); NEW.preview:=NULL;
 NEW.purge_after:=NEW.transitioned_at+interval '30 days'; RETURN NEW;
END $body$;
CREATE TRIGGER ki_session_transition BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_import_session FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.ki_session_guard();

CREATE FUNCTION __SCHEMA__.ki_document_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $body$
BEGIN
 PERFORM 1 FROM __SCHEMA__.knowledge_source WHERE id=NEW.source_id AND owner_user_id=NEW.owner_user_id FOR SHARE;
 IF NOT FOUND THEN RAISE EXCEPTION 'IMPORT source owner mismatch' USING ERRCODE='23514'; END IF;
 PERFORM 1 FROM __SCHEMA__.knowledge_import_session WHERE id=NEW.import_id AND owner_user_id=NEW.owner_user_id
  AND state='READY' AND expires_at>clock_timestamp() AND file_info=NEW.file_info FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'IMPORT ready origin missing' USING ERRCODE='23514'; END IF;
 IF NEW.file_info->>'sha256' IS DISTINCT FROM NEW.original_file_sha256 THEN
  RAISE EXCEPTION 'IMPORT file hash mismatch' USING ERRCODE='23514';
 END IF;
 NEW.created_at:=transaction_timestamp(); RETURN NEW;
END $body$;
CREATE TRIGGER ki_document_origin BEFORE INSERT ON __SCHEMA__.knowledge_import_document FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.ki_document_guard();

CREATE FUNCTION __SCHEMA__.ki_snapshot_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $body$
BEGIN
 PERFORM 1 FROM __SCHEMA__.knowledge_source_revision WHERE id=NEW.revision_id AND source_id=NEW.source_id
  AND status='DRAFT' AND draft_save_sequence=NEW.draft_save_sequence FOR SHARE;
 IF NOT FOUND THEN RAISE EXCEPTION 'IMPORT snapshot revision mismatch' USING ERRCODE='23514'; END IF;
 PERFORM 1 FROM __SCHEMA__.knowledge_source WHERE id=NEW.source_id AND owner_user_id=NEW.actor_user_id FOR SHARE;
 IF NOT FOUND THEN RAISE EXCEPTION 'IMPORT snapshot actor mismatch' USING ERRCODE='23514'; END IF;
 NEW.saved_at:=transaction_timestamp(); RETURN NEW;
END $body$;
CREATE TRIGGER ki_snapshot_binding BEFORE INSERT ON __SCHEMA__.knowledge_import_revision_snapshot FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.ki_snapshot_guard();

ALTER TABLE __SCHEMA__.knowledge_import_session ENABLE ROW LEVEL SECURITY;
ALTER TABLE __SCHEMA__.knowledge_import_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE __SCHEMA__.knowledge_import_revision_snapshot ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __SCHEMA__.knowledge_import_session,__SCHEMA__.knowledge_import_document,__SCHEMA__.knowledge_import_revision_snapshot FROM PUBLIC;
REVOKE ALL ON FUNCTION __SCHEMA__.ki_append_only(),__SCHEMA__.ki_session_guard(),__SCHEMA__.ki_document_guard(),__SCHEMA__.ki_snapshot_guard() FROM PUBLIC;
DO $grants$
DECLARE r text;
BEGIN
 FOREACH r IN ARRAY ARRAY['anon','authenticated'] LOOP
  IF EXISTS(SELECT FROM pg_roles WHERE rolname=r) THEN
   EXECUTE format('REVOKE ALL ON __SCHEMA__.knowledge_import_session,__SCHEMA__.knowledge_import_document,__SCHEMA__.knowledge_import_revision_snapshot FROM %I',r);
   EXECUTE format('REVOKE ALL ON FUNCTION __SCHEMA__.ki_append_only(),__SCHEMA__.ki_session_guard(),__SCHEMA__.ki_document_guard(),__SCHEMA__.ki_snapshot_guard() FROM %I',r);
  END IF;
 END LOOP;
END $grants$;
-- No RLS user policy/browser grant. A separate non-owner runtime role would need
-- reviewed narrow SQL grants/policy and disposable proof; never assume it works.
-- Required postchecks: exact new catalog/guards/ACL, existing guard hashes and
-- ready results unchanged, original governance table row/hash inventory unchanged.
-- Deliberately end ROLLBACK: proposal is non-installing even if read accidentally.
DO $ki_import_postcheck$
DECLARE actual jsonb; expected jsonb := $ki_expected_catalog${"tables": [{"rls": true, "kind": "r", "name": "knowledge_import_document", "columns": [{"name": "id", "type": "uuid", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "import_id", "type": "uuid", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "source_id", "type": "uuid", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "owner_user_id", "type": "bigint", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "created_at", "type": "timestamp with time zone", "default": "transaction_timestamp()", "notNull": true, "identity": "", "generated": ""}, {"name": "file_info", "type": "jsonb", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "original_file_sha256", "type": "character varying(64)", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "parser", "type": "character varying(32)", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "parser_version", "type": "character varying(80)", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "normalization", "type": "character varying(32)", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "extracted_text", "type": "text", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "extracted_text_sha256", "type": "character varying(64)", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "segments", "type": "jsonb", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "warnings", "type": "jsonb", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "counters", "type": "jsonb", "default": null, "notNull": true, "identity": "", "generated": ""}], "indexes": [{"live": true, "name": "ki_document_tuple", "ready": true, "valid": true, "unique": true, "primary": false, "exclusion": false, "definition": "CREATE UNIQUE INDEX ki_document_tuple ON @@KI_SCHEMA@@.knowledge_import_document USING btree (id, source_id)"}, {"live": true, "name": "knowledge_import_document_import_id_key", "ready": true, "valid": true, "unique": true, "primary": false, "exclusion": false, "definition": "CREATE UNIQUE INDEX knowledge_import_document_import_id_key ON @@KI_SCHEMA@@.knowledge_import_document USING btree (import_id)"}, {"live": true, "name": "knowledge_import_document_pkey", "ready": true, "valid": true, "unique": true, "primary": true, "exclusion": false, "definition": "CREATE UNIQUE INDEX knowledge_import_document_pkey ON @@KI_SCHEMA@@.knowledge_import_document USING btree (id)"}, {"live": true, "name": "knowledge_import_document_source_id_key", "ready": true, "valid": true, "unique": true, "primary": false, "exclusion": false, "definition": "CREATE UNIQUE INDEX knowledge_import_document_source_id_key ON @@KI_SCHEMA@@.knowledge_import_document USING btree (source_id)"}], "forceRls": false, "triggers": [{"name": "ki_document_immutable", "type": 27, "enabled": "O", "function": "ki_append_only", "definition": "CREATE TRIGGER ki_document_immutable BEFORE DELETE OR UPDATE ON @@KI_SCHEMA@@.knowledge_import_document FOR EACH ROW EXECUTE FUNCTION @@KI_SCHEMA@@.ki_append_only()", "sameNamespace": true}, {"name": "ki_document_no_truncate", "type": 34, "enabled": "O", "function": "ki_append_only", "definition": "CREATE TRIGGER ki_document_no_truncate BEFORE TRUNCATE ON @@KI_SCHEMA@@.knowledge_import_document FOR EACH STATEMENT EXECUTE FUNCTION @@KI_SCHEMA@@.ki_append_only()", "sameNamespace": true}, {"name": "ki_document_origin", "type": 7, "enabled": "O", "function": "ki_document_guard", "definition": "CREATE TRIGGER ki_document_origin BEFORE INSERT ON @@KI_SCHEMA@@.knowledge_import_document FOR EACH ROW EXECUTE FUNCTION @@KI_SCHEMA@@.ki_document_guard()", "sameNamespace": true}], "privateAcl": true, "constraints": [{"name": "ki_document_payload", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((((octet_length((segments)::text) + octet_length(extracted_text)) + octet_length((warnings)::text)) + octet_length((counters)::text)) <= 2097152))"}, {"name": "ki_document_tuple", "type": "u", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "UNIQUE (id, source_id)"}, {"name": "knowledge_import_document_counters_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK ((jsonb_typeof(counters) = 'object'::text))"}, {"name": "knowledge_import_document_extracted_text_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK ((((length(extracted_text) >= 1) AND (length(extracted_text) <= 120000)) AND (octet_length(extracted_text) <= 480000)))"}, {"name": "knowledge_import_document_extracted_text_sha256_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((extracted_text_sha256)::text ~ '^[0-9a-f]{64}$'::text))"}, {"name": "knowledge_import_document_file_info_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((jsonb_typeof(file_info) = 'object'::text) AND (octet_length((file_info)::text) <= 4096)))"}, {"name": "knowledge_import_document_import_id_key", "type": "u", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "UNIQUE (import_id)"}, {"name": "knowledge_import_document_normalization_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((normalization)::text = 'DURI-IMPORT-TEXT-1'::text))"}, {"name": "knowledge_import_document_original_file_sha256_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((original_file_sha256)::text ~ '^[0-9a-f]{64}$'::text))"}, {"name": "knowledge_import_document_owner_user_id_fkey", "type": "f", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "FOREIGN KEY (owner_user_id) REFERENCES @@KI_SCHEMA@@.app_user(id)"}, {"name": "knowledge_import_document_parser_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((parser)::text = ANY ((ARRAY['JDK-UTF8'::character varying, 'PDFBox'::character varying, 'JDK-DOCX'::character varying])::text[])))"}, {"name": "knowledge_import_document_pkey", "type": "p", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "PRIMARY KEY (id)"}, {"name": "knowledge_import_document_segments_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((jsonb_typeof(segments) = 'array'::text) AND ((jsonb_array_length(segments) >= 1) AND (jsonb_array_length(segments) <= 2000))))"}, {"name": "knowledge_import_document_source_id_fkey", "type": "f", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "FOREIGN KEY (source_id) REFERENCES @@KI_SCHEMA@@.knowledge_source(id)"}, {"name": "knowledge_import_document_source_id_key", "type": "u", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "UNIQUE (source_id)"}, {"name": "knowledge_import_document_warnings_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((jsonb_typeof(warnings) = 'array'::text) AND (jsonb_array_length(warnings) <= 12)))"}], "policyCount": 0, "ownerMatchesBaseline": true, "internalTriggersEnabled": true}, {"rls": true, "kind": "r", "name": "knowledge_import_revision_snapshot", "columns": [{"name": "id", "type": "uuid", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "document_id", "type": "uuid", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "source_id", "type": "uuid", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "revision_id", "type": "uuid", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "draft_save_sequence", "type": "bigint", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "actor_user_id", "type": "bigint", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "saved_at", "type": "timestamp with time zone", "default": "transaction_timestamp()", "notNull": true, "identity": "", "generated": ""}, {"name": "metadata_sha256", "type": "character varying(64)", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "chunks_sha256", "type": "character varying(64)", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "omitted_utf16_units", "type": "integer", "default": null, "notNull": false, "identity": "", "generated": ""}, {"name": "chunk_lineage", "type": "jsonb", "default": null, "notNull": true, "identity": "", "generated": ""}], "indexes": [{"live": true, "name": "ki_snapshot_document_history", "ready": true, "valid": true, "unique": false, "primary": false, "exclusion": false, "definition": "CREATE INDEX ki_snapshot_document_history ON @@KI_SCHEMA@@.knowledge_import_revision_snapshot USING btree (document_id, saved_at, id)"}, {"live": true, "name": "ki_snapshot_sequence", "ready": true, "valid": true, "unique": true, "primary": false, "exclusion": false, "definition": "CREATE UNIQUE INDEX ki_snapshot_sequence ON @@KI_SCHEMA@@.knowledge_import_revision_snapshot USING btree (revision_id, draft_save_sequence)"}, {"live": true, "name": "knowledge_import_revision_snapshot_pkey", "ready": true, "valid": true, "unique": true, "primary": true, "exclusion": false, "definition": "CREATE UNIQUE INDEX knowledge_import_revision_snapshot_pkey ON @@KI_SCHEMA@@.knowledge_import_revision_snapshot USING btree (id)"}], "forceRls": false, "triggers": [{"name": "ki_snapshot_binding", "type": 7, "enabled": "O", "function": "ki_snapshot_guard", "definition": "CREATE TRIGGER ki_snapshot_binding BEFORE INSERT ON @@KI_SCHEMA@@.knowledge_import_revision_snapshot FOR EACH ROW EXECUTE FUNCTION @@KI_SCHEMA@@.ki_snapshot_guard()", "sameNamespace": true}, {"name": "ki_snapshot_immutable", "type": 27, "enabled": "O", "function": "ki_append_only", "definition": "CREATE TRIGGER ki_snapshot_immutable BEFORE DELETE OR UPDATE ON @@KI_SCHEMA@@.knowledge_import_revision_snapshot FOR EACH ROW EXECUTE FUNCTION @@KI_SCHEMA@@.ki_append_only()", "sameNamespace": true}, {"name": "ki_snapshot_no_truncate", "type": 34, "enabled": "O", "function": "ki_append_only", "definition": "CREATE TRIGGER ki_snapshot_no_truncate BEFORE TRUNCATE ON @@KI_SCHEMA@@.knowledge_import_revision_snapshot FOR EACH STATEMENT EXECUTE FUNCTION @@KI_SCHEMA@@.ki_append_only()", "sameNamespace": true}], "privateAcl": true, "constraints": [{"name": "ki_snapshot_document", "type": "f", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "FOREIGN KEY (document_id, source_id) REFERENCES @@KI_SCHEMA@@.knowledge_import_document(id, source_id)"}, {"name": "ki_snapshot_revision", "type": "f", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES @@KI_SCHEMA@@.knowledge_source_revision(id, source_id)"}, {"name": "ki_snapshot_sequence", "type": "u", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "UNIQUE (revision_id, draft_save_sequence)"}, {"name": "knowledge_import_revision_snapshot_actor_user_id_fkey", "type": "f", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "FOREIGN KEY (actor_user_id) REFERENCES @@KI_SCHEMA@@.app_user(id)"}, {"name": "knowledge_import_revision_snapshot_chunk_lineage_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((jsonb_typeof(chunk_lineage) = 'array'::text) AND (jsonb_array_length(chunk_lineage) <= 20) AND (octet_length((chunk_lineage)::text) <= 2097152)))"}, {"name": "knowledge_import_revision_snapshot_chunks_sha256_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((chunks_sha256)::text ~ '^[0-9a-f]{64}$'::text))"}, {"name": "knowledge_import_revision_snapshot_draft_save_sequence_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK ((draft_save_sequence >= 0))"}, {"name": "knowledge_import_revision_snapshot_metadata_sha256_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((metadata_sha256)::text ~ '^[0-9a-f]{64}$'::text))"}, {"name": "knowledge_import_revision_snapshot_omitted_utf16_units_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((omitted_utf16_units >= 0) AND (omitted_utf16_units <= 120000)))"}, {"name": "knowledge_import_revision_snapshot_pkey", "type": "p", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "PRIMARY KEY (id)"}], "policyCount": 0, "ownerMatchesBaseline": true, "internalTriggersEnabled": true}, {"rls": true, "kind": "r", "name": "knowledge_import_session", "columns": [{"name": "id", "type": "uuid", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "owner_user_id", "type": "bigint", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "state", "type": "character varying(16)", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "version", "type": "bigint", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "created_at", "type": "timestamp with time zone", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "expires_at", "type": "timestamp with time zone", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "transitioned_at", "type": "timestamp with time zone", "default": null, "notNull": false, "identity": "", "generated": ""}, {"name": "purge_after", "type": "timestamp with time zone", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "file_info", "type": "jsonb", "default": null, "notNull": true, "identity": "", "generated": ""}, {"name": "preview", "type": "jsonb", "default": null, "notNull": false, "identity": "", "generated": ""}, {"name": "request_id", "type": "uuid", "default": null, "notNull": false, "identity": "", "generated": ""}, {"name": "request_sha256", "type": "character varying(64)", "default": null, "notNull": false, "identity": "", "generated": ""}, {"name": "receipt", "type": "jsonb", "default": null, "notNull": false, "identity": "", "generated": ""}, {"name": "source_id", "type": "uuid", "default": null, "notNull": false, "identity": "", "generated": ""}, {"name": "revision_id", "type": "uuid", "default": null, "notNull": false, "identity": "", "generated": ""}, {"name": "document_id", "type": "uuid", "default": null, "notNull": false, "identity": "", "generated": ""}], "indexes": [{"live": true, "name": "ki_session_owner_page", "ready": true, "valid": true, "unique": false, "primary": false, "exclusion": false, "definition": "CREATE INDEX ki_session_owner_page ON @@KI_SCHEMA@@.knowledge_import_session USING btree (owner_user_id, created_at DESC, id DESC)"}, {"live": true, "name": "ki_session_purge", "ready": true, "valid": true, "unique": false, "primary": false, "exclusion": false, "definition": "CREATE INDEX ki_session_purge ON @@KI_SCHEMA@@.knowledge_import_session USING btree (purge_after, id) WHERE ((state)::text <> 'READY'::text)"}, {"live": true, "name": "ki_session_ready_expiry", "ready": true, "valid": true, "unique": false, "primary": false, "exclusion": false, "definition": "CREATE INDEX ki_session_ready_expiry ON @@KI_SCHEMA@@.knowledge_import_session USING btree (expires_at, id) WHERE ((state)::text = 'READY'::text)"}, {"live": true, "name": "ki_session_request", "ready": true, "valid": true, "unique": true, "primary": false, "exclusion": false, "definition": "CREATE UNIQUE INDEX ki_session_request ON @@KI_SCHEMA@@.knowledge_import_session USING btree (owner_user_id, request_id)"}, {"live": true, "name": "knowledge_import_session_pkey", "ready": true, "valid": true, "unique": true, "primary": true, "exclusion": false, "definition": "CREATE UNIQUE INDEX knowledge_import_session_pkey ON @@KI_SCHEMA@@.knowledge_import_session USING btree (id)"}], "forceRls": false, "triggers": [{"name": "ki_session_no_truncate", "type": 34, "enabled": "O", "function": "ki_append_only", "definition": "CREATE TRIGGER ki_session_no_truncate BEFORE TRUNCATE ON @@KI_SCHEMA@@.knowledge_import_session FOR EACH STATEMENT EXECUTE FUNCTION @@KI_SCHEMA@@.ki_append_only()", "sameNamespace": true}, {"name": "ki_session_transition", "type": 31, "enabled": "O", "function": "ki_session_guard", "definition": "CREATE TRIGGER ki_session_transition BEFORE INSERT OR DELETE OR UPDATE ON @@KI_SCHEMA@@.knowledge_import_session FOR EACH ROW EXECUTE FUNCTION @@KI_SCHEMA@@.ki_session_guard()", "sameNamespace": true}], "privateAcl": true, "constraints": [{"name": "ki_session_document", "type": "f", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "FOREIGN KEY (document_id, source_id) REFERENCES @@KI_SCHEMA@@.knowledge_import_document(id, source_id)"}, {"name": "ki_session_request", "type": "u", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "UNIQUE (owner_user_id, request_id)"}, {"name": "ki_session_revision", "type": "f", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "FOREIGN KEY (revision_id, source_id) REFERENCES @@KI_SCHEMA@@.knowledge_source_revision(id, source_id)"}, {"name": "ki_session_shape", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((((state)::text = 'READY'::text) AND (version = 0) AND (transitioned_at IS NULL) AND (purge_after = (expires_at + '30 days'::interval)) AND (preview IS NOT NULL) AND (jsonb_typeof(preview) = 'object'::text) AND (octet_length((preview)::text) <= 2097152) AND (request_id IS NULL) AND (request_sha256 IS NULL) AND (receipt IS NULL) AND (source_id IS NULL) AND (revision_id IS NULL) AND (document_id IS NULL)) OR (((state)::text = ANY ((ARRAY['CONSUMED'::character varying, 'CANCELLED'::character varying, 'EXPIRED'::character varying])::text[])) AND (version = 1) AND (transitioned_at IS NOT NULL) AND (purge_after = (transitioned_at + '30 days'::interval)) AND (preview IS NULL) AND ((((state)::text = 'CONSUMED'::text) AND (request_id IS NOT NULL) AND ((request_sha256)::text ~ '^[0-9a-f]{64}$'::text) AND (request_sha256 IS NOT NULL) AND (receipt IS NOT NULL) AND (jsonb_typeof(receipt) = 'object'::text) AND (octet_length((receipt)::text) <= 2097152) AND (source_id IS NOT NULL) AND (revision_id IS NOT NULL) AND (document_id IS NOT NULL)) OR (((state)::text = ANY ((ARRAY['CANCELLED'::character varying, 'EXPIRED'::character varying])::text[])) AND (request_id IS NULL) AND (request_sha256 IS NULL) AND (receipt IS NULL) AND (source_id IS NULL) AND (revision_id IS NULL) AND (document_id IS NULL))))))"}, {"name": "ki_session_times", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK ((expires_at = (created_at + '00:30:00'::interval)))"}, {"name": "knowledge_import_session_file_info_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((jsonb_typeof(file_info) = 'object'::text) AND (octet_length((file_info)::text) <= 4096)))"}, {"name": "knowledge_import_session_owner_user_id_fkey", "type": "f", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "FOREIGN KEY (owner_user_id) REFERENCES @@KI_SCHEMA@@.app_user(id)"}, {"name": "knowledge_import_session_pkey", "type": "p", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "PRIMARY KEY (id)"}, {"name": "knowledge_import_session_source_id_fkey", "type": "f", "deferred": false, "noInherit": true, "validated": true, "deferrable": false, "definition": "FOREIGN KEY (source_id) REFERENCES @@KI_SCHEMA@@.knowledge_source(id)"}, {"name": "knowledge_import_session_state_check", "type": "c", "deferred": false, "noInherit": false, "validated": true, "deferrable": false, "definition": "CHECK (((state)::text = ANY ((ARRAY['READY'::character varying, 'CONSUMED'::character varying, 'CANCELLED'::character varying, 'EXPIRED'::character varying])::text[])))"}], "policyCount": 0, "ownerMatchesBaseline": true, "internalTriggersEnabled": true}], "functions": [{"set": false, "kind": "f", "name": "ki_append_only", "config": ["search_path=pg_catalog"], "strict": false, "bodyMd5": "5fa9753e825b03efb1d922ab3a6c8944", "returns": "trigger", "language": "plpgsql", "parallel": "u", "arguments": "", "leakproof": false, "privateAcl": true, "volatility": "v", "securityDefiner": false, "ownerMatchesBaseline": true}, {"set": false, "kind": "f", "name": "ki_document_guard", "config": ["search_path=pg_catalog"], "strict": false, "bodyMd5": "d12d5b0d101d6c4bc9c66e1edded1761", "returns": "trigger", "language": "plpgsql", "parallel": "u", "arguments": "", "leakproof": false, "privateAcl": true, "volatility": "v", "securityDefiner": false, "ownerMatchesBaseline": true}, {"set": false, "kind": "f", "name": "ki_session_guard", "config": ["search_path=pg_catalog"], "strict": false, "bodyMd5": "e75d2c88389d9d7314739c7fac514308", "returns": "trigger", "language": "plpgsql", "parallel": "u", "arguments": "", "leakproof": false, "privateAcl": true, "volatility": "v", "securityDefiner": false, "ownerMatchesBaseline": true}, {"set": false, "kind": "f", "name": "ki_snapshot_guard", "config": ["search_path=pg_catalog"], "strict": false, "bodyMd5": "e599cc5b0c03ebd8120ede6be75fb465", "returns": "trigger", "language": "plpgsql", "parallel": "u", "arguments": "", "leakproof": false, "privateAcl": true, "volatility": "v", "securityDefiner": false, "ownerMatchesBaseline": true}]}$ki_expected_catalog$::jsonb;
BEGIN
 SELECT (SELECT jsonb_build_object(
 'tables', (SELECT jsonb_agg(jsonb_build_object(
  'name',c.relname,'kind',c.relkind,'rls',c.relrowsecurity,'forceRls',c.relforcerowsecurity,
  'ownerMatchesBaseline',c.relowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source')),
  'privateAcl',NOT EXISTS(SELECT FROM aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) a WHERE a.grantee<>c.relowner),
  'policyCount',(SELECT count(*) FROM pg_policy p WHERE p.polrelid=c.oid),
  'internalTriggersEnabled',NOT EXISTS(SELECT FROM pg_trigger t WHERE t.tgrelid=c.oid AND t.tgisinternal AND t.tgenabled<>'O'),
  'columns',(SELECT jsonb_agg(jsonb_build_object('name',a.attname,'type',format_type(a.atttypid,a.atttypmod),'notNull',a.attnotnull,
    'identity',a.attidentity,'generated',a.attgenerated,'default',pg_get_expr(d.adbin,d.adrelid)) ORDER BY a.attnum)
    FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum WHERE a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped),
  'constraints',(SELECT jsonb_agg(jsonb_build_object('name',k.conname,'type',k.contype,'definition',replace(pg_get_constraintdef(k.oid),'__SCHEMA__.','@@KI_SCHEMA@@.'),
    'validated',k.convalidated,'deferrable',k.condeferrable,'deferred',k.condeferred,'noInherit',k.connoinherit) ORDER BY k.conname) FROM pg_constraint k WHERE k.conrelid=c.oid),
  'indexes',(SELECT jsonb_agg(jsonb_build_object('name',idx.relname,'definition',replace(pg_get_indexdef(i.indexrelid),'__SCHEMA__.','@@KI_SCHEMA@@.'),
    'valid',i.indisvalid,'ready',i.indisready,'live',i.indislive,'unique',i.indisunique,'primary',i.indisprimary,'exclusion',i.indisexclusion) ORDER BY idx.relname)
    FROM pg_index i JOIN pg_class idx ON idx.oid=i.indexrelid WHERE i.indrelid=c.oid),
  'triggers',(SELECT jsonb_agg(jsonb_build_object('name',t.tgname,'type',t.tgtype,'enabled',t.tgenabled,
    'definition',replace(pg_get_triggerdef(t.oid),'__SCHEMA__.','@@KI_SCHEMA@@.'),'function',p.proname,'sameNamespace',p.pronamespace=c.relnamespace)
    ORDER BY t.tgname) FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid WHERE t.tgrelid=c.oid AND NOT t.tgisinternal)
 ) ORDER BY c.relname) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__'
 AND c.relname IN ('knowledge_import_session','knowledge_import_document','knowledge_import_revision_snapshot')),
 'functions',(SELECT jsonb_agg(jsonb_build_object('name',p.proname,'arguments',pg_get_function_identity_arguments(p.oid),'kind',p.prokind,
  'returns',format_type(p.prorettype,NULL),'securityDefiner',p.prosecdef,'strict',p.proisstrict,'set',p.proretset,'leakproof',p.proleakproof,
  'volatility',p.provolatile,'parallel',p.proparallel,'language',l.lanname,'config',to_jsonb(p.proconfig),
  'ownerMatchesBaseline',p.proowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source')),
  'privateAcl',NOT EXISTS(SELECT FROM aclexplode(coalesce(p.proacl,acldefault('f',p.proowner))) a WHERE a.grantee<>p.proowner),
  'bodyMd5',md5(replace(replace(p.prosrc,chr(13)||chr(10),chr(10)),'__SCHEMA__.','@@KI_SCHEMA@@.'))
 ) ORDER BY p.proname,p.oid) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang
 WHERE n.nspname='__SCHEMA__' AND p.proname IN ('ki_append_only','ki_session_guard','ki_document_guard','ki_snapshot_guard'))
)) INTO actual;
 IF actual IS DISTINCT FROM expected THEN RAISE EXCEPTION 'IMPORT catalog postcheck mismatch'; END IF;
END $ki_import_postcheck$;
COMMIT;
