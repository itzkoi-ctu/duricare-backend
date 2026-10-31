-- RAG-PUB-001A explicit expansion only. Replace validated __SCHEMA__, never execute at app startup.
-- Package A deliberately denies worker runs/activation. Future worker requires separate reviewed guard expansion.
BEGIN;
SET LOCAL lock_timeout='5s'; SET LOCAL statement_timeout='60s';
DO $preflight$
DECLARE n integer; trusted boolean;
BEGIN
 IF '__SCHEMA__' !~ '^[a-z_][a-z0-9_]{0,62}$' THEN RAISE EXCEPTION 'Invalid schema'; END IF;
 IF current_user::regrole<>(SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass) THEN RAISE EXCEPTION 'Expected governance owner'; END IF;
 SELECT count(*)=1 AND bool_and(md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=md5(replace($prerequisite_body$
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
$prerequisite_body$,chr(13)||chr(10),chr(10))) AND NOT p.prosecdef AND p.prokind='f' AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u' AND p.pronargs=1 AND p.prorettype='text'::regtype AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.proconfig=ARRAY['search_path=pg_catalog']::text[] AND p.proowner=current_user::regrole) INTO trusted FROM pg_proc p JOIN pg_namespace ns ON ns.oid=p.pronamespace WHERE ns.nspname='__SCHEMA__' AND p.proname='kg_schema_problem';
IF NOT coalesce(trusted,false) THEN RAISE EXCEPTION 'Untrusted governance prerequisite'; END IF;
SELECT count(*)=1 AND bool_and(md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=md5(replace($prerequisite_body$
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
END $prerequisite_body$,chr(13)||chr(10),chr(10))) AND NOT p.prosecdef AND p.prokind='f' AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u' AND p.pronargs=0 AND p.prorettype='text'::regtype AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.proconfig=ARRAY['search_path=pg_catalog']::text[] AND p.proowner=current_user::regrole) INTO trusted FROM pg_proc p JOIN pg_namespace ns ON ns.oid=p.pronamespace WHERE ns.nspname='__SCHEMA__' AND p.proname='kg2_schema_problem';
IF NOT coalesce(trusted,false) THEN RAISE EXCEPTION 'Untrusted governance prerequisite'; END IF;

 IF __SCHEMA__.kg_schema_problem('ready') IS NOT NULL OR __SCHEMA__.kg2_schema_problem() IS NOT NULL THEN RAISE EXCEPTION 'Governance prerequisites not ready'; END IF;
 SELECT count(*) INTO n FROM pg_class c JOIN pg_namespace ns ON ns.oid=c.relnamespace WHERE ns.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event');
 IF n<>0 THEN
  IF n<>5 THEN RAISE EXCEPTION 'Partial publication schema'; END IF;
  SELECT count(*)=1 AND bool_and(md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=md5(replace($trusted_body$
DECLARE actual jsonb; expected jsonb:=$expected${"columns": [["knowledge_publication", "id", "uuid", true, null], ["knowledge_publication", "source_id", "uuid", true, null], ["knowledge_publication", "revision_id", "uuid", true, null], ["knowledge_publication", "revision_number", "integer", true, null], ["knowledge_publication", "generation", "bigint", true, null], ["knowledge_publication", "approved_revision_version", "bigint", true, null], ["knowledge_publication", "decision_id", "uuid", true, null], ["knowledge_publication", "tier_policy_version", "text", true, null], ["knowledge_publication", "assessed_tier", "text", true, null], ["knowledge_publication", "approval_binding", "jsonb", true, null], ["knowledge_publication", "approval_hash", "character varying(64)", true, null], ["knowledge_publication", "requested_by", "bigint", true, null], ["knowledge_publication", "requested_at", "timestamp with time zone", true, null], ["knowledge_publication", "request_reason", "text", true, null], ["knowledge_publication", "disclosure_confirmed", "boolean", true, null], ["knowledge_publication", "projection_version", "integer", true, null], ["knowledge_publication", "manifest", "jsonb", true, null], ["knowledge_publication", "manifest_hash", "character varying(64)", true, null], ["knowledge_publication", "chunk_count", "integer", true, null], ["knowledge_publication", "fingerprint", "jsonb", true, null], ["knowledge_publication", "fingerprint_hash", "character varying(64)", true, null], ["knowledge_publication", "status", "character varying(32)", true, null], ["knowledge_publication", "accepted_run_id", "uuid", false, null], ["knowledge_publication", "activated_at", "timestamp with time zone", false, null], ["knowledge_publication", "superseded_at", "timestamp with time zone", false, null], ["knowledge_publication", "revoked_at", "timestamp with time zone", false, null], ["knowledge_publication_event", "id", "uuid", true, null], ["knowledge_publication_event", "source_id", "uuid", true, null], ["knowledge_publication_event", "publication_id", "uuid", true, null], ["knowledge_publication_event", "job_id", "uuid", false, null], ["knowledge_publication_event", "run_id", "uuid", false, null], ["knowledge_publication_event", "actor_kind", "character varying(32)", true, null], ["knowledge_publication_event", "actor_user_id", "bigint", false, null], ["knowledge_publication_event", "occurred_at", "timestamp with time zone", true, null], ["knowledge_publication_event", "action", "character varying(32)", true, null], ["knowledge_publication_event", "previous_status", "character varying(32)", false, null], ["knowledge_publication_event", "new_status", "character varying(32)", false, null], ["knowledge_publication_event", "reason", "text", false, null], ["knowledge_publication_event", "request_id", "uuid", false, null], ["knowledge_publication_event", "request_fingerprint", "character varying(64)", false, null], ["knowledge_publication_event", "operation", "character varying(32)", false, null], ["knowledge_publication_event", "response_status", "integer", false, null], ["knowledge_publication_event", "response_snapshot", "jsonb", false, null], ["knowledge_publication_head", "source_id", "uuid", true, null], ["knowledge_publication_head", "version", "bigint", true, "0"], ["knowledge_publication_head", "generation", "bigint", true, "0"], ["knowledge_publication_head", "active_publication_id", "uuid", false, null], ["knowledge_publication_head", "pending_publication_id", "uuid", false, null], ["knowledge_publication_head", "updated_at", "timestamp with time zone", true, null], ["knowledge_publication_job", "id", "uuid", true, null], ["knowledge_publication_job", "publication_id", "uuid", true, null], ["knowledge_publication_job", "kind", "character varying(32)", true, null], ["knowledge_publication_job", "previous_job_id", "uuid", false, null], ["knowledge_publication_job", "status", "character varying(32)", true, null], ["knowledge_publication_job", "phase", "character varying(32)", false, null], ["knowledge_publication_job", "created_at", "timestamp with time zone", true, null], ["knowledge_publication_job", "updated_at", "timestamp with time zone", true, null], ["knowledge_publication_job", "claim_count", "bigint", true, "0"], ["knowledge_publication_job", "max_claims", "integer", true, "5"], ["knowledge_publication_job", "next_attempt_at", "timestamp with time zone", false, null], ["knowledge_publication_job", "error_code", "character varying(32)", false, null], ["knowledge_publication_job", "fence", "bigint", true, "0"], ["knowledge_publication_job", "lease_owner", "uuid", false, null], ["knowledge_publication_job", "lease_until", "timestamp with time zone", false, null], ["knowledge_publication_job", "current_run_id", "uuid", false, null], ["knowledge_publication_job", "cleanup_target", "jsonb", false, null], ["knowledge_publication_run", "id", "uuid", true, null], ["knowledge_publication_run", "job_id", "uuid", true, null], ["knowledge_publication_run", "publication_id", "uuid", true, null], ["knowledge_publication_run", "fence", "bigint", true, null], ["knowledge_publication_run", "status", "character varying(32)", true, null], ["knowledge_publication_run", "started_at", "timestamp with time zone", true, null], ["knowledge_publication_run", "finished_at", "timestamp with time zone", false, null], ["knowledge_publication_run", "last_lease_until", "timestamp with time zone", true, null], ["knowledge_publication_run", "expected_points", "integer", true, null], ["knowledge_publication_run", "verified_points", "integer", true, null], ["knowledge_publication_run", "verification_receipt", "jsonb", false, null], ["knowledge_publication_run", "receipt_hash", "character varying(64)", false, null], ["knowledge_publication_run", "error_code", "character varying(32)", false, null]], "indexes": [["knowledge_publication_event_pkey", "CREATE UNIQUE INDEX knowledge_publication_event_pkey ON __SCHEMA__.knowledge_publication_event USING btree (id)", true, true], ["knowledge_publication_head_pkey", "CREATE UNIQUE INDEX knowledge_publication_head_pkey ON __SCHEMA__.knowledge_publication_head USING btree (source_id)", true, true], ["knowledge_publication_id_revision_id_key", "CREATE UNIQUE INDEX knowledge_publication_id_revision_id_key ON __SCHEMA__.knowledge_publication USING btree (id, revision_id)", true, true], ["knowledge_publication_id_source_id_key", "CREATE UNIQUE INDEX knowledge_publication_id_source_id_key ON __SCHEMA__.knowledge_publication USING btree (id, source_id)", true, true], ["knowledge_publication_job_id_publication_id_key", "CREATE UNIQUE INDEX knowledge_publication_job_id_publication_id_key ON __SCHEMA__.knowledge_publication_job USING btree (id, publication_id)", true, true], ["knowledge_publication_job_pkey", "CREATE UNIQUE INDEX knowledge_publication_job_pkey ON __SCHEMA__.knowledge_publication_job USING btree (id)", true, true], ["knowledge_publication_pkey", "CREATE UNIQUE INDEX knowledge_publication_pkey ON __SCHEMA__.knowledge_publication USING btree (id)", true, true], ["knowledge_publication_run_id_publication_id_key", "CREATE UNIQUE INDEX knowledge_publication_run_id_publication_id_key ON __SCHEMA__.knowledge_publication_run USING btree (id, publication_id)", true, true], ["knowledge_publication_run_job_id_fence_key", "CREATE UNIQUE INDEX knowledge_publication_run_job_id_fence_key ON __SCHEMA__.knowledge_publication_run USING btree (job_id, fence)", true, true], ["knowledge_publication_run_pkey", "CREATE UNIQUE INDEX knowledge_publication_run_pkey ON __SCHEMA__.knowledge_publication_run USING btree (id)", true, true], ["knowledge_publication_source_id_generation_key", "CREATE UNIQUE INDEX knowledge_publication_source_id_generation_key ON __SCHEMA__.knowledge_publication USING btree (source_id, generation)", true, true], ["kp_decision", "CREATE INDEX kp_decision ON __SCHEMA__.knowledge_publication USING btree (decision_id)", true, true], ["kp_event_actor", "CREATE INDEX kp_event_actor ON __SCHEMA__.knowledge_publication_event USING btree (actor_user_id)", true, true], ["kp_event_job", "CREATE INDEX kp_event_job ON __SCHEMA__.knowledge_publication_event USING btree (job_id)", true, true], ["kp_event_run", "CREATE INDEX kp_event_run ON __SCHEMA__.knowledge_publication_event USING btree (run_id)", true, true], ["kp_event_source", "CREATE INDEX kp_event_source ON __SCHEMA__.knowledge_publication_event USING btree (source_id)", true, true], ["kp_events", "CREATE INDEX kp_events ON __SCHEMA__.knowledge_publication_event USING btree (publication_id, occurred_at DESC, id DESC)", true, true], ["kp_job_history", "CREATE INDEX kp_job_history ON __SCHEMA__.knowledge_publication_job USING btree (publication_id, created_at DESC, id DESC)", true, true], ["kp_one_active", "CREATE UNIQUE INDEX kp_one_active ON __SCHEMA__.knowledge_publication USING btree (source_id) WHERE ((status)::text = 'ACTIVE'::text)", true, true], ["kp_one_live_job", "CREATE UNIQUE INDEX kp_one_live_job ON __SCHEMA__.knowledge_publication_job USING btree (publication_id) WHERE ((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying])::text[]))", true, true], ["kp_one_pending", "CREATE UNIQUE INDEX kp_one_pending ON __SCHEMA__.knowledge_publication USING btree (source_id) WHERE ((status)::text = 'PENDING'::text)", true, true], ["kp_previous_job", "CREATE INDEX kp_previous_job ON __SCHEMA__.knowledge_publication_job USING btree (previous_job_id)", true, true], ["kp_publisher", "CREATE INDEX kp_publisher ON __SCHEMA__.knowledge_publication USING btree (requested_by)", true, true], ["kp_queue", "CREATE INDEX kp_queue ON __SCHEMA__.knowledge_publication_job USING btree (status, next_attempt_at, id)", true, true], ["kp_receipt_version", "CREATE UNIQUE INDEX kp_receipt_version ON __SCHEMA__.knowledge_publication_event USING btree (source_id, (((response_snapshot #>> '{head,version}'::text[]))::bigint)) WHERE ((actor_kind)::text = 'ADMIN'::text)", true, true], ["kp_request_key", "CREATE UNIQUE INDEX kp_request_key ON __SCHEMA__.knowledge_publication_event USING btree (actor_user_id, request_id) WHERE (request_id IS NOT NULL)", true, true], ["kp_revision", "CREATE INDEX kp_revision ON __SCHEMA__.knowledge_publication USING btree (revision_id)", true, true], ["kp_runs", "CREATE INDEX kp_runs ON __SCHEMA__.knowledge_publication_run USING btree (job_id, started_at DESC, id DESC)", true, true], ["kp_source", "CREATE INDEX kp_source ON __SCHEMA__.knowledge_publication USING btree (source_id, requested_at DESC, id DESC)", true, true], ["kp_status", "CREATE INDEX kp_status ON __SCHEMA__.knowledge_publication USING btree (status, requested_at DESC, id DESC)", true, true]], "triggers": [["knowledge_publication", "kp_coherent", "CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent()", "O"], ["knowledge_publication", "kp_guard", "CREATE TRIGGER kp_guard BEFORE INSERT OR DELETE OR UPDATE ON __SCHEMA__.knowledge_publication FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication", "kp_no_truncate", "CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_event", "kp_coherent", "CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_event DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent()", "O"], ["knowledge_publication_event", "kp_guard", "CREATE TRIGGER kp_guard BEFORE INSERT OR DELETE OR UPDATE ON __SCHEMA__.knowledge_publication_event FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_event", "kp_no_truncate", "CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_event FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_head", "kp_coherent", "CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_head DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent()", "O"], ["knowledge_publication_head", "kp_guard", "CREATE TRIGGER kp_guard BEFORE INSERT OR DELETE OR UPDATE ON __SCHEMA__.knowledge_publication_head FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_head", "kp_no_truncate", "CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_head FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_job", "kp_coherent", "CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_job DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent()", "O"], ["knowledge_publication_job", "kp_guard", "CREATE TRIGGER kp_guard BEFORE INSERT OR DELETE OR UPDATE ON __SCHEMA__.knowledge_publication_job FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_job", "kp_no_truncate", "CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_job FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_run", "kp_coherent", "CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_run DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent()", "O"], ["knowledge_publication_run", "kp_guard", "CREATE TRIGGER kp_guard BEFORE INSERT OR DELETE OR UPDATE ON __SCHEMA__.knowledge_publication_run FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_run", "kp_no_truncate", "CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_run FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"]], "functions": [["kp_canonical", "\nDECLARE kind text:=jsonb_typeof(value); result text; item jsonb; k text; keys text[]; ch text; i integer;\nBEGIN\n IF kind='object' THEN\n  IF value ? 'chunks' THEN keys:=ARRAY['sourceId','revisionId','revisionNumber','sourceTitle','sourceUrl','year','edition','assessedTier','tierPolicyVersion','chunks'];\n  ELSIF value ? 'originalExcerpt' THEN RAISE EXCEPTION 'Private projection rejected';\n  ELSIF value ? 'chunkTitle' THEN keys:=ARRAY['chunkId','position','chunkTitle','topic','stage','content','locator'];\n  ELSIF value ? 'decisionId' THEN keys:=ARRAY['sourceId','revisionId','revisionNumber','approvedRevisionVersion','decisionId','assignmentId','reviewerUserId','contributorUserId','policyVersion','assessedTier','checkedSource','checkedFaithfulness','checkedApplicability','conflictOfInterestDeclared'];\n  ELSIF value ? 'embeddingModelId' THEN keys:=ARRAY['projectionVersion','embeddingModelId','embeddingModelRevision','dimension','distance','collection'];\n  ELSE RAISE EXCEPTION 'Unknown canonical object'; END IF;\n  IF (SELECT count(*) FROM jsonb_object_keys(value))<>cardinality(keys) OR NOT value ?& keys THEN RAISE EXCEPTION 'Canonical key mismatch'; END IF;\n  result:='{'; FOREACH k IN ARRAY keys LOOP result:=result||CASE WHEN result='{' THEN '' ELSE ',' END||to_json(k)::text||':'||__SCHEMA__.kp_canonical(value->k); END LOOP; RETURN result||'}';\n ELSIF kind='array' THEN result:='['; FOR item IN SELECT * FROM jsonb_array_elements(value) LOOP result:=result||CASE WHEN result='[' THEN '' ELSE ',' END||__SCHEMA__.kp_canonical(item); END LOOP; RETURN result||']';\n ELSIF kind='string' THEN\n  result:='\"'; FOR i IN 1..length(value#>>'{}') LOOP ch:=substr(value#>>'{}',i,1); result:=result||CASE WHEN ch IN ('\"',E'\\\\') THEN E'\\\\'||ch WHEN ascii(ch)<32 THEN E'\\\\u'||lpad(to_hex(ascii(ch)),4,'0') ELSE ch END; END LOOP; RETURN result||'\"';\n ELSIF kind='number' THEN IF value::text !~ '^-?[0-9]+$' THEN RAISE EXCEPTION 'Canonical integer required'; END IF; RETURN value::text;\n ELSE RETURN value::text; END IF;\nEND\n", false, "v", "u", false, false, false, "plpgsql", ["search_path=pg_catalog"], "value jsonb", "text"], ["kp_coherent", "\nDECLARE s uuid; h record; publication_row record; event_count integer;\nBEGIN\n IF TG_TABLE_NAME='knowledge_publication_head' THEN s:=NEW.source_id;\n ELSIF TG_TABLE_NAME IN ('knowledge_publication','knowledge_publication_event') THEN s:=NEW.source_id;\n ELSE SELECT source_id INTO s FROM __SCHEMA__.knowledge_publication WHERE id=NEW.publication_id; END IF;\n SELECT * INTO h FROM __SCHEMA__.knowledge_publication_head WHERE source_id=s;\n IF h.source_id IS NULL THEN RAISE EXCEPTION 'Missing publication head' USING ERRCODE='23514'; END IF;\n IF h.active_publication_id IS NOT NULL THEN RAISE EXCEPTION 'Activation gate not installed' USING ERRCODE='23514'; END IF;\n IF (SELECT count(*) FROM __SCHEMA__.knowledge_publication WHERE source_id=s AND status='PENDING')<>(CASE WHEN h.pending_publication_id IS NULL THEN 0 ELSE 1 END) OR\n (h.pending_publication_id IS NOT NULL AND NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication WHERE id=h.pending_publication_id AND source_id=s AND status='PENDING')) THEN RAISE EXCEPTION 'Head/publication mismatch' USING ERRCODE='23514'; END IF;\n SELECT count(*) INTO event_count FROM __SCHEMA__.knowledge_publication_event e WHERE e.source_id=s AND e.actor_kind='ADMIN';\n IF event_count<>h.version THEN RAISE EXCEPTION 'Missing receipt/version transition' USING ERRCODE='23514'; END IF;\n IF h.generation<>(SELECT count(*) FROM __SCHEMA__.knowledge_publication WHERE source_id=s) THEN RAISE EXCEPTION 'Generation mismatch' USING ERRCODE='23514'; END IF;\n FOR publication_row IN SELECT * FROM __SCHEMA__.knowledge_publication WHERE source_id=s LOOP\n  IF NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_event WHERE publication_id=publication_row.id AND action='REQUESTED' AND operation='PUBLISH') THEN RAISE EXCEPTION 'Missing publish audit' USING ERRCODE='23514'; END IF;\n  IF publication_row.status='PENDING' AND NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job WHERE publication_id=publication_row.id AND kind='INDEX') THEN RAISE EXCEPTION 'Missing durable index job' USING ERRCODE='23514'; END IF;\n  IF publication_row.status='REVOKED' AND (NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_event WHERE publication_id=publication_row.id AND action='REVOKED' AND operation='REVOKE') OR EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job WHERE publication_id=publication_row.id AND kind='INDEX' AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE'))) THEN RAISE EXCEPTION 'Incoherent revoke' USING ERRCODE='23514'; END IF;\n END LOOP;\n IF EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job j JOIN __SCHEMA__.knowledge_publication p ON p.id=j.publication_id WHERE p.source_id=s AND j.kind='INDEX' AND j.status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE') AND p.status<>'PENDING') THEN RAISE EXCEPTION 'Ineligible live index job' USING ERRCODE='23514'; END IF;\n RETURN NULL;\nEND\n", false, "v", "u", false, false, false, "plpgsql", ["search_path=pg_catalog"], "", "trigger"], ["kp_guard", "\nDECLARE r record; d record; a record; owner_id bigint; expected jsonb; binding jsonb; chunks jsonb; m jsonb;\nBEGIN\n IF TG_OP='DELETE' OR TG_OP='TRUNCATE' THEN RAISE EXCEPTION 'Publication history is retained' USING ERRCODE='23514'; END IF;\n IF TG_TABLE_NAME='knowledge_publication_event' THEN\n  IF TG_OP<>'INSERT' THEN RAISE EXCEPTION 'Publication audit is append only' USING ERRCODE='23514'; END IF;\n  IF NEW.actor_kind='ADMIN' THEN\n   IF NOT EXISTS(SELECT FROM __SCHEMA__.app_user WHERE id=NEW.actor_user_id AND enabled AND role='ADMIN' AND farm_id IS NULL) THEN RAISE EXCEPTION 'Publisher unavailable' USING ERRCODE='23514'; END IF;\n   IF NEW.response_snapshot->>'requestId' IS DISTINCT FROM NEW.request_id::text OR NEW.response_snapshot->>'operation' IS DISTINCT FROM NEW.operation\n    OR NEW.response_snapshot->>'replayed' IS DISTINCT FROM 'false' OR NEW.response_snapshot#>>'{publication,id}' IS DISTINCT FROM NEW.publication_id::text\n    OR NEW.response_snapshot#>>'{publication,sourceId}' IS DISTINCT FROM NEW.source_id::text OR NEW.response_snapshot#>>'{head,sourceId}' IS DISTINCT FROM NEW.source_id::text\n    OR NEW.response_snapshot#>>'{publication,status}' IS DISTINCT FROM NEW.new_status OR NEW.response_snapshot#>>'{job,id}' IS DISTINCT FROM NEW.job_id::text\n    OR jsonb_typeof(NEW.response_snapshot#>'{head,version}') IS DISTINCT FROM 'number'\n    OR NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_head WHERE source_id=NEW.source_id AND version=(NEW.response_snapshot#>>'{head,version}')::bigint)\n    OR NEW.response_status<>(CASE WHEN NEW.operation='REVOKE' THEN 200 ELSE 202 END)\n    OR NEW.action<>(CASE WHEN NEW.operation='PUBLISH' THEN 'REQUESTED' WHEN NEW.operation='REVOKE' THEN 'REVOKED' ELSE 'RETRY_REQUESTED' END)\n    THEN RAISE EXCEPTION 'Incoherent receipt' USING ERRCODE='23514'; END IF;\n  END IF; RETURN NEW;\n END IF;\n IF TG_TABLE_NAME='knowledge_publication_head' THEN\n  IF TG_OP='UPDATE' AND (NEW.source_id<>OLD.source_id OR NEW.version<>OLD.version+1 OR NEW.generation<OLD.generation OR NEW.generation>OLD.generation+1) THEN RAISE EXCEPTION 'Invalid head transition' USING ERRCODE='23514'; END IF; RETURN NEW;\n END IF;\n IF TG_TABLE_NAME='knowledge_publication' THEN\n  IF TG_OP='UPDATE' THEN\n   IF (to_jsonb(NEW)-ARRAY['status','accepted_run_id','activated_at','superseded_at','revoked_at']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['status','accepted_run_id','activated_at','superseded_at','revoked_at']) THEN RAISE EXCEPTION 'Immutable manifest' USING ERRCODE='23514'; END IF;\n   IF OLD.status IN ('REVOKED','SUPERSEDED') AND NEW.status<>OLD.status AND NOT(OLD.status='SUPERSEDED' AND NEW.status='REVOKED') THEN RAISE EXCEPTION 'Terminal publication' USING ERRCODE='23514'; END IF;\n   -- Package A has no verified worker/gate. Reject activation even through direct SQL.\n   IF NEW.status='ACTIVE' OR NEW.accepted_run_id IS DISTINCT FROM OLD.accepted_run_id OR NEW.activated_at IS DISTINCT FROM OLD.activated_at THEN RAISE EXCEPTION 'Publication activation not installed' USING ERRCODE='23514'; END IF;\n   RETURN NEW;\n  END IF;\n  SELECT * INTO r FROM __SCHEMA__.knowledge_source_revision WHERE id=NEW.revision_id;\n  SELECT * INTO d FROM __SCHEMA__.knowledge_review_decision WHERE id=NEW.decision_id;\n  SELECT * INTO a FROM __SCHEMA__.knowledge_review_assignment WHERE id=d.assignment_id;\n  SELECT owner_user_id INTO owner_id FROM __SCHEMA__.knowledge_source WHERE id=NEW.source_id AND latest_revision_id=NEW.revision_id;\n  IF owner_id IS NULL OR r.source_id<>NEW.source_id OR r.status<>'APPROVED' OR r.version<>NEW.approved_revision_version OR r.revision_number<>NEW.revision_number\n   OR d.id IS NULL OR d.revision_id<>r.id OR d.outcome<>'APPROVED' OR a.id IS NULL OR a.revision_id<>r.id OR a.status<>'COMPLETED' OR a.reviewer_user_id<>d.reviewer_user_id OR d.reviewer_user_id=owner_id\n   OR NOT d.checked_source OR NOT d.checked_faithfulness OR NOT d.checked_applicability OR d.conflict_of_interest_declared OR d.assessed_tier NOT IN ('A','B','C','D','E') OR length(btrim(coalesce(d.tier_rationale,'')))=0\n   OR r.tier_policy_version<>'DURI-1B-v1' OR NEW.assessed_tier<>d.assessed_tier OR NEW.status<>'PENDING' OR NOT EXISTS(SELECT FROM __SCHEMA__.app_user WHERE id=NEW.requested_by AND enabled AND role='ADMIN' AND farm_id IS NULL)\n   THEN RAISE EXCEPTION 'Publication ineligible' USING ERRCODE='23514'; END IF;\n  SELECT jsonb_agg(jsonb_build_object('chunkId',chunk_id,'position',position,'chunkTitle',title,'topic',topic,'stage',stage,'content',content,'locator',locator) ORDER BY position) INTO chunks FROM __SCHEMA__.knowledge_chunk_revision WHERE revision_id=r.id;\n  m:=r.metadata;\n  expected:=jsonb_build_object('sourceId',NEW.source_id,'revisionId',r.id,'revisionNumber',r.revision_number,'sourceTitle',m->'title','sourceUrl',m->'sourceUrl','year',m->'year','edition',m->'edition','assessedTier',d.assessed_tier,'tierPolicyVersion',r.tier_policy_version,'chunks',chunks);\n  binding:=jsonb_build_object('sourceId',NEW.source_id,'revisionId',r.id,'revisionNumber',r.revision_number,'approvedRevisionVersion',r.version,'decisionId',d.id,'assignmentId',a.id,'reviewerUserId',d.reviewer_user_id,'contributorUserId',owner_id,'policyVersion',r.tier_policy_version,'assessedTier',d.assessed_tier,'checkedSource',d.checked_source,'checkedFaithfulness',d.checked_faithfulness,'checkedApplicability',d.checked_applicability,'conflictOfInterestDeclared',d.conflict_of_interest_declared);\n  IF NEW.manifest IS DISTINCT FROM expected OR NEW.approval_binding IS DISTINCT FROM binding OR jsonb_array_length(chunks)<>NEW.chunk_count\n   OR NEW.manifest_hash<>encode(sha256(convert_to(__SCHEMA__.kp_canonical(expected),'UTF8')),'hex')\n   OR NEW.approval_hash<>encode(sha256(convert_to(E'DURI-PUB-APPROVAL-1\\n'||__SCHEMA__.kp_canonical(binding),'UTF8')),'hex')\n   OR NEW.fingerprint_hash<>encode(sha256(convert_to(E'DURI-PUB-FINGERPRINT-1\\n'||__SCHEMA__.kp_canonical(NEW.fingerprint),'UTF8')),'hex') THEN RAISE EXCEPTION 'Publication binding mismatch' USING ERRCODE='23514'; END IF;\n  IF NEW.fingerprint->>'distance'<>'COSINE' OR (NEW.fingerprint->>'dimension')::int NOT BETWEEN 1 AND 65536 OR NEW.fingerprint->>'projectionVersion'<>'1' OR length(coalesce(NEW.fingerprint->>'embeddingModelRevision',''))=0 OR length(coalesce(NEW.fingerprint->>'collection',''))=0 THEN RAISE EXCEPTION 'Invalid fingerprint' USING ERRCODE='23514'; END IF;\n  RETURN NEW;\n END IF;\n IF TG_TABLE_NAME='knowledge_publication_job' THEN\n  IF TG_OP='INSERT' THEN\n   IF NEW.status<>'QUEUED' OR NEW.fence<>0 OR NEW.claim_count<>0 THEN RAISE EXCEPTION 'Invalid initial job' USING ERRCODE='23514'; END IF;\n  ELSE\n   IF (to_jsonb(NEW)-ARRAY['status','phase','updated_at','claim_count','next_attempt_at','error_code','fence','lease_owner','lease_until','current_run_id']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['status','phase','updated_at','claim_count','next_attempt_at','error_code','fence','lease_owner','lease_until','current_run_id']) THEN RAISE EXCEPTION 'Immutable job identity' USING ERRCODE='23514'; END IF;\n   IF NEW.status<>'CANCELLED' OR OLD.status NOT IN ('QUEUED','RETRY_WAIT','WAITING_GATE','RUNNING') OR NEW.fence<>OLD.fence+1 THEN RAISE EXCEPTION 'Worker transitions not installed' USING ERRCODE='23514'; END IF;\n  END IF; RETURN NEW;\n END IF;\n IF TG_TABLE_NAME='knowledge_publication_run' THEN RAISE EXCEPTION 'Worker runs not installed' USING ERRCODE='23514'; END IF;\n RAISE EXCEPTION 'Unknown publication table';\nEND\n", false, "v", "u", false, false, false, "plpgsql", ["search_path=pg_catalog"], "", "trigger"]], "constraints": [["knowledge_publication", "knowledge_publication_approval_hash_check", "CHECK (((approval_hash)::text ~ '^[a-f0-9]{64}$'::text))", true], ["knowledge_publication", "knowledge_publication_approved_revision_version_check", "CHECK ((approved_revision_version >= 0))", true], ["knowledge_publication", "knowledge_publication_assessed_tier_check", "CHECK ((assessed_tier = ANY (ARRAY['A'::text, 'B'::text, 'C'::text, 'D'::text, 'E'::text])))", true], ["knowledge_publication", "knowledge_publication_check", "CHECK (((((status)::text = 'PENDING'::text) AND (accepted_run_id IS NULL) AND (activated_at IS NULL) AND (superseded_at IS NULL) AND (revoked_at IS NULL)) OR (((status)::text = 'REVOKED'::text) AND (revoked_at IS NOT NULL)) OR (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'SUPERSEDED'::character varying])::text[])) AND (accepted_run_id IS NOT NULL) AND (activated_at IS NOT NULL))))", true], ["knowledge_publication", "knowledge_publication_chunk_count_check", "CHECK (((chunk_count >= 1) AND (chunk_count <= 20)))", true], ["knowledge_publication", "knowledge_publication_decision_id_fkey", "FOREIGN KEY (decision_id) REFERENCES __SCHEMA__.knowledge_review_decision(id)", true], ["knowledge_publication", "knowledge_publication_disclosure_confirmed_check", "CHECK (disclosure_confirmed)", true], ["knowledge_publication", "knowledge_publication_fingerprint_hash_check", "CHECK (((fingerprint_hash)::text ~ '^[a-f0-9]{64}$'::text))", true], ["knowledge_publication", "knowledge_publication_generation_check", "CHECK ((generation > 0))", true], ["knowledge_publication", "knowledge_publication_id_revision_id_key", "UNIQUE (id, revision_id)", true], ["knowledge_publication", "knowledge_publication_id_source_id_key", "UNIQUE (id, source_id)", true], ["knowledge_publication", "knowledge_publication_manifest_check", "CHECK ((((manifest ->> 'sourceUrl'::text) IS NULL) OR ((manifest ->> 'sourceUrl'::text) ~ '^https?://'::text)))", true], ["knowledge_publication", "knowledge_publication_manifest_hash_check", "CHECK (((manifest_hash)::text ~ '^[a-f0-9]{64}$'::text))", true], ["knowledge_publication", "knowledge_publication_pkey", "PRIMARY KEY (id)", true], ["knowledge_publication", "knowledge_publication_projection_version_check", "CHECK ((projection_version = 1))", true], ["knowledge_publication", "knowledge_publication_request_reason_check", "CHECK (((length(btrim(request_reason)) >= 1) AND (length(btrim(request_reason)) <= 4000)))", true], ["knowledge_publication", "knowledge_publication_requested_by_fkey", "FOREIGN KEY (requested_by) REFERENCES __SCHEMA__.app_user(id)", true], ["knowledge_publication", "knowledge_publication_revision_id_fkey", "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)", true], ["knowledge_publication", "knowledge_publication_revision_number_check", "CHECK ((revision_number > 0))", true], ["knowledge_publication", "knowledge_publication_source_id_fkey", "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)", true], ["knowledge_publication", "knowledge_publication_source_id_generation_key", "UNIQUE (source_id, generation)", true], ["knowledge_publication", "knowledge_publication_status_check", "CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[])))", true], ["knowledge_publication", "knowledge_publication_tier_policy_version_check", "CHECK ((tier_policy_version = 'DURI-1B-v1'::text))", true], ["knowledge_publication", "kp_accepted_run", "FOREIGN KEY (accepted_run_id, id) REFERENCES __SCHEMA__.knowledge_publication_run(id, publication_id) DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication", "kp_coherent", "TRIGGER DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_event", "knowledge_publication_event_action_check", "CHECK (((action)::text = ANY ((ARRAY['REQUESTED'::character varying, 'RETRY_REQUESTED'::character varying, 'REVOKED'::character varying, 'CLAIMED'::character varying, 'LEASE_EXPIRED'::character varying, 'VERIFIED'::character varying, 'WAITING_GATE'::character varying, 'ACTIVATED'::character varying, 'SUPERSEDED'::character varying, 'JOB_FAILED'::character varying, 'CLEANUP_QUEUED'::character varying, 'CLEANUP_SUCCEEDED'::character varying, 'CANCELLED'::character varying])::text[])))", true], ["knowledge_publication_event", "knowledge_publication_event_actor_kind_check", "CHECK (((actor_kind)::text = ANY ((ARRAY['ADMIN'::character varying, 'WORKER'::character varying])::text[])))", true], ["knowledge_publication_event", "knowledge_publication_event_actor_user_id_fkey", "FOREIGN KEY (actor_user_id) REFERENCES __SCHEMA__.app_user(id)", true], ["knowledge_publication_event", "knowledge_publication_event_check", "CHECK (((((actor_kind)::text = 'ADMIN'::text) AND (actor_user_id IS NOT NULL) AND (request_id IS NOT NULL) AND (request_fingerprint IS NOT NULL) AND ((request_fingerprint)::text ~ '^[a-f0-9]{64}$'::text) AND (operation IS NOT NULL) AND ((operation)::text = ANY ((ARRAY['PUBLISH'::character varying, 'RETRY_INDEX'::character varying, 'REVOKE'::character varying, 'RETRY_CLEANUP'::character varying])::text[])) AND (response_status IS NOT NULL) AND (response_status = ANY (ARRAY[200, 202])) AND (response_snapshot IS NOT NULL) AND (reason IS NOT NULL)) OR (((actor_kind)::text = 'WORKER'::text) AND (actor_user_id IS NULL) AND (request_id IS NULL) AND (request_fingerprint IS NULL) AND (operation IS NULL) AND (response_status IS NULL) AND (response_snapshot IS NULL))))", true], ["knowledge_publication_event", "knowledge_publication_event_job_id_publication_id_fkey", "FOREIGN KEY (job_id, publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id, publication_id)", true], ["knowledge_publication_event", "knowledge_publication_event_new_status_check", "CHECK (((new_status IS NULL) OR ((new_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", true], ["knowledge_publication_event", "knowledge_publication_event_pkey", "PRIMARY KEY (id)", true], ["knowledge_publication_event", "knowledge_publication_event_previous_status_check", "CHECK (((previous_status IS NULL) OR ((previous_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", true], ["knowledge_publication_event", "knowledge_publication_event_publication_id_source_id_fkey", "FOREIGN KEY (publication_id, source_id) REFERENCES __SCHEMA__.knowledge_publication(id, source_id)", true], ["knowledge_publication_event", "knowledge_publication_event_reason_check", "CHECK (((reason IS NULL) OR ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000))))", true], ["knowledge_publication_event", "knowledge_publication_event_run_id_publication_id_fkey", "FOREIGN KEY (run_id, publication_id) REFERENCES __SCHEMA__.knowledge_publication_run(id, publication_id)", true], ["knowledge_publication_event", "kp_coherent", "TRIGGER DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_head", "knowledge_publication_head_check", "CHECK (((active_publication_id IS DISTINCT FROM pending_publication_id) OR (active_publication_id IS NULL)))", true], ["knowledge_publication_head", "knowledge_publication_head_generation_check", "CHECK ((generation >= 0))", true], ["knowledge_publication_head", "knowledge_publication_head_pkey", "PRIMARY KEY (source_id)", true], ["knowledge_publication_head", "knowledge_publication_head_source_id_fkey", "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)", true], ["knowledge_publication_head", "knowledge_publication_head_version_check", "CHECK ((version >= 0))", true], ["knowledge_publication_head", "kp_coherent", "TRIGGER DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_head", "kp_head_active", "FOREIGN KEY (active_publication_id, source_id) REFERENCES __SCHEMA__.knowledge_publication(id, source_id) DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_head", "kp_head_pending", "FOREIGN KEY (pending_publication_id, source_id) REFERENCES __SCHEMA__.knowledge_publication(id, source_id) DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_job", "knowledge_publication_job_check", "CHECK (((((kind)::text = 'INDEX'::text) AND (cleanup_target IS NULL)) OR (((kind)::text = 'CLEANUP'::text) AND (cleanup_target IS NOT NULL))))", true], ["knowledge_publication_job", "knowledge_publication_job_check1", "CHECK (((((status)::text = 'RUNNING'::text) AND (lease_owner IS NOT NULL) AND (lease_until IS NOT NULL) AND (current_run_id IS NOT NULL)) OR (((status)::text <> 'RUNNING'::text) AND (lease_owner IS NULL) AND (lease_until IS NULL) AND (current_run_id IS NULL))))", true], ["knowledge_publication_job", "knowledge_publication_job_claim_count_check", "CHECK (((claim_count >= 0) AND (claim_count <= 5)))", true], ["knowledge_publication_job", "knowledge_publication_job_error_code_check", "CHECK (((error_code IS NULL) OR ((error_code)::text = ANY ((ARRAY['EMBEDDING_TIMEOUT'::character varying, 'VECTOR_UNAVAILABLE'::character varying, 'RATE_LIMITED'::character varying, 'MANIFEST_MISMATCH'::character varying, 'FINGERPRINT_MISMATCH'::character varying, 'LEASE_EXPIRED'::character varying, 'CANCELLED'::character varying, 'INELIGIBLE_SNAPSHOT'::character varying, 'CLEANUP_FAILED'::character varying, 'GATE_UNAVAILABLE'::character varying, 'RETRY_EXHAUSTED'::character varying])::text[]))))", true], ["knowledge_publication_job", "knowledge_publication_job_fence_check", "CHECK ((fence >= 0))", true], ["knowledge_publication_job", "knowledge_publication_job_id_publication_id_key", "UNIQUE (id, publication_id)", true], ["knowledge_publication_job", "knowledge_publication_job_kind_check", "CHECK (((kind)::text = ANY ((ARRAY['INDEX'::character varying, 'CLEANUP'::character varying])::text[])))", true], ["knowledge_publication_job", "knowledge_publication_job_max_claims_check", "CHECK ((max_claims = 5))", true], ["knowledge_publication_job", "knowledge_publication_job_phase_check", "CHECK (((phase)::text = ANY ((ARRAY['VALIDATE'::character varying, 'EMBED'::character varying, 'INDEX'::character varying, 'VERIFY'::character varying, 'ACTIVATE'::character varying, 'CLEANUP'::character varying])::text[])))", true], ["knowledge_publication_job", "knowledge_publication_job_pkey", "PRIMARY KEY (id)", true], ["knowledge_publication_job", "knowledge_publication_job_previous_job_id_publication_id_fkey", "FOREIGN KEY (previous_job_id, publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id, publication_id)", true], ["knowledge_publication_job", "knowledge_publication_job_publication_id_fkey", "FOREIGN KEY (publication_id) REFERENCES __SCHEMA__.knowledge_publication(id)", true], ["knowledge_publication_job", "knowledge_publication_job_status_check", "CHECK (((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'CANCELLED'::character varying])::text[])))", true], ["knowledge_publication_job", "kp_coherent", "TRIGGER DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_job", "kp_current_run", "FOREIGN KEY (current_run_id, publication_id) REFERENCES __SCHEMA__.knowledge_publication_run(id, publication_id) DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_run", "knowledge_publication_run_expected_points_check", "CHECK (((expected_points >= 0) AND (expected_points <= 20)))", true], ["knowledge_publication_run", "knowledge_publication_run_fence_check", "CHECK ((fence > 0))", true], ["knowledge_publication_run", "knowledge_publication_run_id_publication_id_key", "UNIQUE (id, publication_id)", true], ["knowledge_publication_run", "knowledge_publication_run_job_id_fence_key", "UNIQUE (job_id, fence)", true], ["knowledge_publication_run", "knowledge_publication_run_job_id_publication_id_fkey", "FOREIGN KEY (job_id, publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id, publication_id) DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_run", "knowledge_publication_run_pkey", "PRIMARY KEY (id)", true], ["knowledge_publication_run", "knowledge_publication_run_publication_id_fkey", "FOREIGN KEY (publication_id) REFERENCES __SCHEMA__.knowledge_publication(id)", true], ["knowledge_publication_run", "knowledge_publication_run_receipt_hash_check", "CHECK (((receipt_hash)::text ~ '^[a-f0-9]{64}$'::text))", true], ["knowledge_publication_run", "knowledge_publication_run_status_check", "CHECK (((status)::text = ANY ((ARRAY['RUNNING'::character varying, 'VERIFIED'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'EXPIRED'::character varying, 'CANCELLED'::character varying])::text[])))", true], ["knowledge_publication_run", "knowledge_publication_run_verified_points_check", "CHECK (((verified_points >= 0) AND (verified_points <= 20)))", true], ["knowledge_publication_run", "kp_coherent", "TRIGGER DEFERRABLE INITIALLY DEFERRED", true]]}$expected$::jsonb; owned_table record; b record; f record;
BEGIN
 IF expected IS NULL THEN RETURN 'Catalog contract unavailable'; END IF;
 SELECT jsonb_build_object(
'columns',(SELECT jsonb_agg(jsonb_build_array(c.relname,a.attname,format_type(a.atttypid,a.atttypmod),a.attnotnull,pg_get_expr(d.adbin,d.adrelid)) ORDER BY c.relname,a.attnum) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_attribute a ON a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event')),
'constraints',(SELECT jsonb_agg(jsonb_build_array(c.relname,x.conname,pg_get_constraintdef(x.oid,false),x.convalidated) ORDER BY c.relname,x.conname) FROM pg_constraint x JOIN pg_class c ON c.oid=x.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event')),
'indexes',(SELECT jsonb_agg(jsonb_build_array(k.relname,pg_get_indexdef(i.indexrelid),i.indisvalid,i.indisready) ORDER BY k.relname) FROM pg_index i JOIN pg_class c ON c.oid=i.indrelid JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_class k ON k.oid=i.indexrelid WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event')),
'triggers',(SELECT jsonb_agg(jsonb_build_array(c.relname,t.tgname,pg_get_triggerdef(t.oid,false),t.tgenabled) ORDER BY c.relname,t.tgname) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event') AND NOT t.tgisinternal),
'functions',(SELECT jsonb_agg(jsonb_build_array(p.proname,p.prosrc,p.prosecdef,p.provolatile,p.proparallel,p.proisstrict,p.proretset,p.proleakproof,l.lanname,p.proconfig,pg_get_function_identity_arguments(p.oid),pg_get_function_result(p.oid)) ORDER BY p.proname) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kp_canonical','kp_guard','kp_coherent'))
) INTO actual;
 IF actual IS DISTINCT FROM expected THEN RETURN 'Catalog drift'; END IF;
 FOR owned_table IN SELECT c.* FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event') LOOP
  IF owned_table.relkind<>'r' OR NOT owned_table.relrowsecurity OR owned_table.relforcerowsecurity OR owned_table.relowner<>(SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass) OR EXISTS(SELECT FROM pg_policy WHERE polrelid=owned_table.oid) THEN RETURN 'Owner/RLS/policy drift'; END IF;
  FOR b IN SELECT r.oid,r.rolsuper FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles browser WHERE browser.rolname IN ('anon','authenticated') AND pg_has_role(browser.oid,r.oid,'MEMBER')) LOOP
   IF b.rolsuper OR has_table_privilege(b.oid,owned_table.oid,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') OR has_any_column_privilege(b.oid,owned_table.oid,'SELECT,INSERT,UPDATE,REFERENCES') OR (current_setting('server_version_num')::int>=170000 AND has_table_privilege(b.oid,owned_table.oid,'MAINTAIN')) THEN RETURN 'Browser/parent privilege'; END IF;
  END LOOP;
  IF EXISTS(SELECT FROM aclexplode(coalesce(owned_table.relacl,acldefault('r',owned_table.relowner))) WHERE grantee=0) OR EXISTS(SELECT FROM pg_attribute attr CROSS JOIN LATERAL aclexplode(attr.attacl) acl WHERE attr.attrelid=owned_table.oid AND acl.grantee=0) THEN RETURN 'PUBLIC table/column privilege'; END IF;
 END LOOP;
 FOR f IN SELECT p.* FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kp_canonical','kp_guard','kp_coherent','kp_schema_problem') LOOP
  IF f.proowner<>(SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass) OR EXISTS(SELECT FROM aclexplode(coalesce(f.proacl,acldefault('f',f.proowner))) WHERE grantee=0) THEN RETURN 'Function owner/PUBLIC privilege'; END IF;
  FOR b IN SELECT r.oid FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles browser WHERE browser.rolname IN ('anon','authenticated') AND pg_has_role(browser.oid,r.oid,'MEMBER')) LOOP
   IF has_function_privilege(b.oid,f.oid,'EXECUTE') THEN RETURN 'Browser/parent function privilege'; END IF;
  END LOOP;
 END LOOP;
 RETURN NULL;
END
$trusted_body$,chr(13)||chr(10),chr(10))) AND NOT p.prosecdef AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u' AND p.prokind='f' AND p.pronargs=0 AND p.prorettype='text'::regtype AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.proconfig=ARRAY['search_path=pg_catalog']::text[] AND p.proowner=current_user::regrole) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname='kp_schema_problem' INTO trusted;
  IF NOT coalesce(trusted,false) THEN RAISE EXCEPTION 'Untrusted publication verifier'; END IF;
  IF __SCHEMA__.kp_schema_problem() IS NOT NULL THEN RAISE EXCEPTION 'Publication catalog drift'; END IF;
 END IF;
END $preflight$;
CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_publication_head (
source_id uuid PRIMARY KEY REFERENCES __SCHEMA__.knowledge_source(id),
version bigint NOT NULL DEFAULT 0 CHECK(version>=0), generation bigint NOT NULL DEFAULT 0 CHECK(generation>=0),
active_publication_id uuid, pending_publication_id uuid, updated_at timestamptz NOT NULL,
CHECK(active_publication_id IS DISTINCT FROM pending_publication_id OR active_publication_id IS NULL)
);
CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_publication (
id uuid PRIMARY KEY, source_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_source(id),
revision_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_source_revision(id), revision_number integer NOT NULL CHECK(revision_number>0),
generation bigint NOT NULL CHECK(generation>0), approved_revision_version bigint NOT NULL CHECK(approved_revision_version>=0),
decision_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_review_decision(id), tier_policy_version text NOT NULL CHECK(tier_policy_version='DURI-1B-v1'),
assessed_tier text NOT NULL CHECK(assessed_tier IN ('A','B','C','D','E')), approval_binding jsonb NOT NULL, approval_hash varchar(64) NOT NULL CHECK(approval_hash~'^[a-f0-9]{64}$'),
requested_by bigint NOT NULL REFERENCES __SCHEMA__.app_user(id), requested_at timestamptz NOT NULL, request_reason text NOT NULL CHECK(length(btrim(request_reason)) BETWEEN 1 AND 4000),
disclosure_confirmed boolean NOT NULL CHECK(disclosure_confirmed), projection_version integer NOT NULL CHECK(projection_version=1),
manifest jsonb NOT NULL CHECK(manifest->>'sourceUrl' IS NULL OR manifest->>'sourceUrl'~'^https?://'), manifest_hash varchar(64) NOT NULL CHECK(manifest_hash~'^[a-f0-9]{64}$'), chunk_count integer NOT NULL CHECK(chunk_count BETWEEN 1 AND 20),
fingerprint jsonb NOT NULL, fingerprint_hash varchar(64) NOT NULL CHECK(fingerprint_hash~'^[a-f0-9]{64}$'),
status varchar(32) NOT NULL CHECK(status IN ('PENDING','ACTIVE','SUPERSEDED','REVOKED')), accepted_run_id uuid,
activated_at timestamptz, superseded_at timestamptz, revoked_at timestamptz,
UNIQUE(source_id,generation), UNIQUE(id,source_id), UNIQUE(id,revision_id),
CHECK((status='PENDING' AND accepted_run_id IS NULL AND activated_at IS NULL AND superseded_at IS NULL AND revoked_at IS NULL)
 OR (status='REVOKED' AND revoked_at IS NOT NULL) OR (status IN ('ACTIVE','SUPERSEDED') AND accepted_run_id IS NOT NULL AND activated_at IS NOT NULL))
);
CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_publication_job (
id uuid PRIMARY KEY, publication_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_publication(id),
kind varchar(32) NOT NULL CHECK(kind IN ('INDEX','CLEANUP')), previous_job_id uuid,
status varchar(32) NOT NULL CHECK(status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE','SUCCEEDED','FAILED','CANCELLED')),
phase varchar(32) CHECK(phase IN ('VALIDATE','EMBED','INDEX','VERIFY','ACTIVATE','CLEANUP')),
created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, claim_count bigint NOT NULL DEFAULT 0 CHECK(claim_count BETWEEN 0 AND 5),
max_claims integer NOT NULL DEFAULT 5 CHECK(max_claims=5), next_attempt_at timestamptz, error_code varchar(32),
fence bigint NOT NULL DEFAULT 0 CHECK(fence>=0), lease_owner uuid, lease_until timestamptz, current_run_id uuid, cleanup_target jsonb,
UNIQUE(id,publication_id), FOREIGN KEY(previous_job_id,publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id,publication_id),
CHECK((kind='INDEX' AND cleanup_target IS NULL) OR (kind='CLEANUP' AND cleanup_target IS NOT NULL)),
CHECK((status='RUNNING' AND lease_owner IS NOT NULL AND lease_until IS NOT NULL AND current_run_id IS NOT NULL)
 OR (status<>'RUNNING' AND lease_owner IS NULL AND lease_until IS NULL AND current_run_id IS NULL)),
CHECK(error_code IS NULL OR error_code IN ('EMBEDDING_TIMEOUT','VECTOR_UNAVAILABLE','RATE_LIMITED','MANIFEST_MISMATCH','FINGERPRINT_MISMATCH','LEASE_EXPIRED','CANCELLED','INELIGIBLE_SNAPSHOT','CLEANUP_FAILED','GATE_UNAVAILABLE','RETRY_EXHAUSTED'))
);
CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_publication_run (
id uuid PRIMARY KEY, job_id uuid NOT NULL, publication_id uuid NOT NULL REFERENCES __SCHEMA__.knowledge_publication(id),
fence bigint NOT NULL CHECK(fence>0), status varchar(32) NOT NULL CHECK(status IN ('RUNNING','VERIFIED','SUCCEEDED','FAILED','EXPIRED','CANCELLED')),
started_at timestamptz NOT NULL, finished_at timestamptz, last_lease_until timestamptz NOT NULL,
expected_points integer NOT NULL CHECK(expected_points BETWEEN 0 AND 20), verified_points integer NOT NULL CHECK(verified_points BETWEEN 0 AND 20),
verification_receipt jsonb, receipt_hash varchar(64) CHECK(receipt_hash~'^[a-f0-9]{64}$'), error_code varchar(32),
UNIQUE(job_id,fence), UNIQUE(id,publication_id), FOREIGN KEY(job_id,publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id,publication_id) DEFERRABLE INITIALLY DEFERRED
);
CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_publication_event (
id uuid PRIMARY KEY, source_id uuid NOT NULL, publication_id uuid NOT NULL, job_id uuid, run_id uuid,
actor_kind varchar(32) NOT NULL CHECK(actor_kind IN ('ADMIN','WORKER')), actor_user_id bigint REFERENCES __SCHEMA__.app_user(id), occurred_at timestamptz NOT NULL,
action varchar(32) NOT NULL CHECK(action IN ('REQUESTED','RETRY_REQUESTED','REVOKED','CLAIMED','LEASE_EXPIRED','VERIFIED','WAITING_GATE','ACTIVATED','SUPERSEDED','JOB_FAILED','CLEANUP_QUEUED','CLEANUP_SUCCEEDED','CANCELLED')),
previous_status varchar(32) CHECK(previous_status IS NULL OR previous_status IN ('PENDING','ACTIVE','SUPERSEDED','REVOKED')),
new_status varchar(32) CHECK(new_status IS NULL OR new_status IN ('PENDING','ACTIVE','SUPERSEDED','REVOKED')), reason text CHECK(reason IS NULL OR length(btrim(reason)) BETWEEN 1 AND 4000),
request_id uuid, request_fingerprint varchar(64), operation varchar(32), response_status integer, response_snapshot jsonb,
FOREIGN KEY(publication_id,source_id) REFERENCES __SCHEMA__.knowledge_publication(id,source_id),
FOREIGN KEY(job_id,publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id,publication_id),
FOREIGN KEY(run_id,publication_id) REFERENCES __SCHEMA__.knowledge_publication_run(id,publication_id),
CHECK((actor_kind='ADMIN' AND actor_user_id IS NOT NULL AND request_id IS NOT NULL AND request_fingerprint IS NOT NULL AND request_fingerprint~'^[a-f0-9]{64}$'
 AND operation IS NOT NULL AND operation IN ('PUBLISH','RETRY_INDEX','REVOKE','RETRY_CLEANUP') AND response_status IS NOT NULL AND response_status IN (200,202) AND response_snapshot IS NOT NULL AND reason IS NOT NULL)
 OR (actor_kind='WORKER' AND actor_user_id IS NULL AND request_id IS NULL AND request_fingerprint IS NULL AND operation IS NULL AND response_status IS NULL AND response_snapshot IS NULL))
);
DO $fks$ BEGIN
IF NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid='__SCHEMA__.knowledge_publication_head'::regclass AND conname='kp_head_active') THEN
ALTER TABLE __SCHEMA__.knowledge_publication_head ADD CONSTRAINT kp_head_active FOREIGN KEY(active_publication_id,source_id) REFERENCES __SCHEMA__.knowledge_publication(id,source_id) DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE __SCHEMA__.knowledge_publication_head ADD CONSTRAINT kp_head_pending FOREIGN KEY(pending_publication_id,source_id) REFERENCES __SCHEMA__.knowledge_publication(id,source_id) DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE __SCHEMA__.knowledge_publication ADD CONSTRAINT kp_accepted_run FOREIGN KEY(accepted_run_id,id) REFERENCES __SCHEMA__.knowledge_publication_run(id,publication_id) DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE __SCHEMA__.knowledge_publication_job ADD CONSTRAINT kp_current_run FOREIGN KEY(current_run_id,publication_id) REFERENCES __SCHEMA__.knowledge_publication_run(id,publication_id) DEFERRABLE INITIALLY DEFERRED;
END IF; END $fks$;
CREATE UNIQUE INDEX IF NOT EXISTS kp_one_pending ON __SCHEMA__.knowledge_publication(source_id) WHERE status='PENDING';
CREATE UNIQUE INDEX IF NOT EXISTS kp_one_active ON __SCHEMA__.knowledge_publication(source_id) WHERE status='ACTIVE';
CREATE UNIQUE INDEX IF NOT EXISTS kp_one_live_job ON __SCHEMA__.knowledge_publication_job(publication_id) WHERE status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE');
CREATE UNIQUE INDEX IF NOT EXISTS kp_request_key ON __SCHEMA__.knowledge_publication_event(actor_user_id,request_id) WHERE request_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS kp_receipt_version ON __SCHEMA__.knowledge_publication_event(source_id,((response_snapshot#>>'{head,version}')::bigint)) WHERE actor_kind='ADMIN';
CREATE INDEX IF NOT EXISTS kp_source ON __SCHEMA__.knowledge_publication(source_id,requested_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS kp_status ON __SCHEMA__.knowledge_publication(status,requested_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS kp_queue ON __SCHEMA__.knowledge_publication_job(status,next_attempt_at,id);
CREATE INDEX IF NOT EXISTS kp_job_history ON __SCHEMA__.knowledge_publication_job(publication_id,created_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS kp_runs ON __SCHEMA__.knowledge_publication_run(job_id,started_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS kp_events ON __SCHEMA__.knowledge_publication_event(publication_id,occurred_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS kp_revision ON __SCHEMA__.knowledge_publication(revision_id);
CREATE INDEX IF NOT EXISTS kp_decision ON __SCHEMA__.knowledge_publication(decision_id);
CREATE INDEX IF NOT EXISTS kp_publisher ON __SCHEMA__.knowledge_publication(requested_by);
CREATE INDEX IF NOT EXISTS kp_event_actor ON __SCHEMA__.knowledge_publication_event(actor_user_id);
CREATE INDEX IF NOT EXISTS kp_event_source ON __SCHEMA__.knowledge_publication_event(source_id);
CREATE INDEX IF NOT EXISTS kp_event_job ON __SCHEMA__.knowledge_publication_event(job_id);
CREATE INDEX IF NOT EXISTS kp_event_run ON __SCHEMA__.knowledge_publication_event(run_id);
CREATE INDEX IF NOT EXISTS kp_previous_job ON __SCHEMA__.knowledge_publication_job(previous_job_id);
CREATE OR REPLACE FUNCTION __SCHEMA__.kp_canonical(value jsonb) RETURNS text LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $kp_body$
DECLARE kind text:=jsonb_typeof(value); result text; item jsonb; k text; keys text[]; ch text; i integer;
BEGIN
 IF kind='object' THEN
  IF value ? 'chunks' THEN keys:=ARRAY['sourceId','revisionId','revisionNumber','sourceTitle','sourceUrl','year','edition','assessedTier','tierPolicyVersion','chunks'];
  ELSIF value ? 'originalExcerpt' THEN RAISE EXCEPTION 'Private projection rejected';
  ELSIF value ? 'chunkTitle' THEN keys:=ARRAY['chunkId','position','chunkTitle','topic','stage','content','locator'];
  ELSIF value ? 'decisionId' THEN keys:=ARRAY['sourceId','revisionId','revisionNumber','approvedRevisionVersion','decisionId','assignmentId','reviewerUserId','contributorUserId','policyVersion','assessedTier','checkedSource','checkedFaithfulness','checkedApplicability','conflictOfInterestDeclared'];
  ELSIF value ? 'embeddingModelId' THEN keys:=ARRAY['projectionVersion','embeddingModelId','embeddingModelRevision','dimension','distance','collection'];
  ELSE RAISE EXCEPTION 'Unknown canonical object'; END IF;
  IF (SELECT count(*) FROM jsonb_object_keys(value))<>cardinality(keys) OR NOT value ?& keys THEN RAISE EXCEPTION 'Canonical key mismatch'; END IF;
  result:='{'; FOREACH k IN ARRAY keys LOOP result:=result||CASE WHEN result='{' THEN '' ELSE ',' END||to_json(k)::text||':'||__SCHEMA__.kp_canonical(value->k); END LOOP; RETURN result||'}';
 ELSIF kind='array' THEN result:='['; FOR item IN SELECT * FROM jsonb_array_elements(value) LOOP result:=result||CASE WHEN result='[' THEN '' ELSE ',' END||__SCHEMA__.kp_canonical(item); END LOOP; RETURN result||']';
 ELSIF kind='string' THEN
  result:='"'; FOR i IN 1..length(value#>>'{}') LOOP ch:=substr(value#>>'{}',i,1); result:=result||CASE WHEN ch IN ('"',E'\\') THEN E'\\'||ch WHEN ascii(ch)<32 THEN E'\\u'||lpad(to_hex(ascii(ch)),4,'0') ELSE ch END; END LOOP; RETURN result||'"';
 ELSIF kind='number' THEN IF value::text !~ '^-?[0-9]+$' THEN RAISE EXCEPTION 'Canonical integer required'; END IF; RETURN value::text;
 ELSE RETURN value::text; END IF;
END
$kp_body$;
CREATE OR REPLACE FUNCTION __SCHEMA__.kp_guard() RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $kp_body$
DECLARE r record; d record; a record; owner_id bigint; expected jsonb; binding jsonb; chunks jsonb; m jsonb;
BEGIN
 IF TG_OP='DELETE' OR TG_OP='TRUNCATE' THEN RAISE EXCEPTION 'Publication history is retained' USING ERRCODE='23514'; END IF;
 IF TG_TABLE_NAME='knowledge_publication_event' THEN
  IF TG_OP<>'INSERT' THEN RAISE EXCEPTION 'Publication audit is append only' USING ERRCODE='23514'; END IF;
  IF NEW.actor_kind='ADMIN' THEN
   IF NOT EXISTS(SELECT FROM __SCHEMA__.app_user WHERE id=NEW.actor_user_id AND enabled AND role='ADMIN' AND farm_id IS NULL) THEN RAISE EXCEPTION 'Publisher unavailable' USING ERRCODE='23514'; END IF;
   IF NEW.response_snapshot->>'requestId' IS DISTINCT FROM NEW.request_id::text OR NEW.response_snapshot->>'operation' IS DISTINCT FROM NEW.operation
    OR NEW.response_snapshot->>'replayed' IS DISTINCT FROM 'false' OR NEW.response_snapshot#>>'{publication,id}' IS DISTINCT FROM NEW.publication_id::text
    OR NEW.response_snapshot#>>'{publication,sourceId}' IS DISTINCT FROM NEW.source_id::text OR NEW.response_snapshot#>>'{head,sourceId}' IS DISTINCT FROM NEW.source_id::text
    OR NEW.response_snapshot#>>'{publication,status}' IS DISTINCT FROM NEW.new_status OR NEW.response_snapshot#>>'{job,id}' IS DISTINCT FROM NEW.job_id::text
    OR jsonb_typeof(NEW.response_snapshot#>'{head,version}') IS DISTINCT FROM 'number'
    OR NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_head WHERE source_id=NEW.source_id AND version=(NEW.response_snapshot#>>'{head,version}')::bigint)
    OR NEW.response_status<>(CASE WHEN NEW.operation='REVOKE' THEN 200 ELSE 202 END)
    OR NEW.action<>(CASE WHEN NEW.operation='PUBLISH' THEN 'REQUESTED' WHEN NEW.operation='REVOKE' THEN 'REVOKED' ELSE 'RETRY_REQUESTED' END)
    THEN RAISE EXCEPTION 'Incoherent receipt' USING ERRCODE='23514'; END IF;
  END IF; RETURN NEW;
 END IF;
 IF TG_TABLE_NAME='knowledge_publication_head' THEN
  IF TG_OP='UPDATE' AND (NEW.source_id<>OLD.source_id OR NEW.version<>OLD.version+1 OR NEW.generation<OLD.generation OR NEW.generation>OLD.generation+1) THEN RAISE EXCEPTION 'Invalid head transition' USING ERRCODE='23514'; END IF; RETURN NEW;
 END IF;
 IF TG_TABLE_NAME='knowledge_publication' THEN
  IF TG_OP='UPDATE' THEN
   IF (to_jsonb(NEW)-ARRAY['status','accepted_run_id','activated_at','superseded_at','revoked_at']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['status','accepted_run_id','activated_at','superseded_at','revoked_at']) THEN RAISE EXCEPTION 'Immutable manifest' USING ERRCODE='23514'; END IF;
   IF OLD.status IN ('REVOKED','SUPERSEDED') AND NEW.status<>OLD.status AND NOT(OLD.status='SUPERSEDED' AND NEW.status='REVOKED') THEN RAISE EXCEPTION 'Terminal publication' USING ERRCODE='23514'; END IF;
   -- Package A has no verified worker/gate. Reject activation even through direct SQL.
   IF NEW.status='ACTIVE' OR NEW.accepted_run_id IS DISTINCT FROM OLD.accepted_run_id OR NEW.activated_at IS DISTINCT FROM OLD.activated_at THEN RAISE EXCEPTION 'Publication activation not installed' USING ERRCODE='23514'; END IF;
   RETURN NEW;
  END IF;
  SELECT * INTO r FROM __SCHEMA__.knowledge_source_revision WHERE id=NEW.revision_id;
  SELECT * INTO d FROM __SCHEMA__.knowledge_review_decision WHERE id=NEW.decision_id;
  SELECT * INTO a FROM __SCHEMA__.knowledge_review_assignment WHERE id=d.assignment_id;
  SELECT owner_user_id INTO owner_id FROM __SCHEMA__.knowledge_source WHERE id=NEW.source_id AND latest_revision_id=NEW.revision_id;
  IF owner_id IS NULL OR r.source_id<>NEW.source_id OR r.status<>'APPROVED' OR r.version<>NEW.approved_revision_version OR r.revision_number<>NEW.revision_number
   OR d.id IS NULL OR d.revision_id<>r.id OR d.outcome<>'APPROVED' OR a.id IS NULL OR a.revision_id<>r.id OR a.status<>'COMPLETED' OR a.reviewer_user_id<>d.reviewer_user_id OR d.reviewer_user_id=owner_id
   OR NOT d.checked_source OR NOT d.checked_faithfulness OR NOT d.checked_applicability OR d.conflict_of_interest_declared OR d.assessed_tier NOT IN ('A','B','C','D','E') OR length(btrim(coalesce(d.tier_rationale,'')))=0
   OR r.tier_policy_version<>'DURI-1B-v1' OR NEW.assessed_tier<>d.assessed_tier OR NEW.status<>'PENDING' OR NOT EXISTS(SELECT FROM __SCHEMA__.app_user WHERE id=NEW.requested_by AND enabled AND role='ADMIN' AND farm_id IS NULL)
   THEN RAISE EXCEPTION 'Publication ineligible' USING ERRCODE='23514'; END IF;
  SELECT jsonb_agg(jsonb_build_object('chunkId',chunk_id,'position',position,'chunkTitle',title,'topic',topic,'stage',stage,'content',content,'locator',locator) ORDER BY position) INTO chunks FROM __SCHEMA__.knowledge_chunk_revision WHERE revision_id=r.id;
  m:=r.metadata;
  expected:=jsonb_build_object('sourceId',NEW.source_id,'revisionId',r.id,'revisionNumber',r.revision_number,'sourceTitle',m->'title','sourceUrl',m->'sourceUrl','year',m->'year','edition',m->'edition','assessedTier',d.assessed_tier,'tierPolicyVersion',r.tier_policy_version,'chunks',chunks);
  binding:=jsonb_build_object('sourceId',NEW.source_id,'revisionId',r.id,'revisionNumber',r.revision_number,'approvedRevisionVersion',r.version,'decisionId',d.id,'assignmentId',a.id,'reviewerUserId',d.reviewer_user_id,'contributorUserId',owner_id,'policyVersion',r.tier_policy_version,'assessedTier',d.assessed_tier,'checkedSource',d.checked_source,'checkedFaithfulness',d.checked_faithfulness,'checkedApplicability',d.checked_applicability,'conflictOfInterestDeclared',d.conflict_of_interest_declared);
  IF NEW.manifest IS DISTINCT FROM expected OR NEW.approval_binding IS DISTINCT FROM binding OR jsonb_array_length(chunks)<>NEW.chunk_count
   OR NEW.manifest_hash<>encode(sha256(convert_to(__SCHEMA__.kp_canonical(expected),'UTF8')),'hex')
   OR NEW.approval_hash<>encode(sha256(convert_to(E'DURI-PUB-APPROVAL-1\n'||__SCHEMA__.kp_canonical(binding),'UTF8')),'hex')
   OR NEW.fingerprint_hash<>encode(sha256(convert_to(E'DURI-PUB-FINGERPRINT-1\n'||__SCHEMA__.kp_canonical(NEW.fingerprint),'UTF8')),'hex') THEN RAISE EXCEPTION 'Publication binding mismatch' USING ERRCODE='23514'; END IF;
  IF NEW.fingerprint->>'distance'<>'COSINE' OR (NEW.fingerprint->>'dimension')::int NOT BETWEEN 1 AND 65536 OR NEW.fingerprint->>'projectionVersion'<>'1' OR length(coalesce(NEW.fingerprint->>'embeddingModelRevision',''))=0 OR length(coalesce(NEW.fingerprint->>'collection',''))=0 THEN RAISE EXCEPTION 'Invalid fingerprint' USING ERRCODE='23514'; END IF;
  RETURN NEW;
 END IF;
 IF TG_TABLE_NAME='knowledge_publication_job' THEN
  IF TG_OP='INSERT' THEN
   IF NEW.status<>'QUEUED' OR NEW.fence<>0 OR NEW.claim_count<>0 THEN RAISE EXCEPTION 'Invalid initial job' USING ERRCODE='23514'; END IF;
  ELSE
   IF (to_jsonb(NEW)-ARRAY['status','phase','updated_at','claim_count','next_attempt_at','error_code','fence','lease_owner','lease_until','current_run_id']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['status','phase','updated_at','claim_count','next_attempt_at','error_code','fence','lease_owner','lease_until','current_run_id']) THEN RAISE EXCEPTION 'Immutable job identity' USING ERRCODE='23514'; END IF;
   IF NEW.status<>'CANCELLED' OR OLD.status NOT IN ('QUEUED','RETRY_WAIT','WAITING_GATE','RUNNING') OR NEW.fence<>OLD.fence+1 THEN RAISE EXCEPTION 'Worker transitions not installed' USING ERRCODE='23514'; END IF;
  END IF; RETURN NEW;
 END IF;
 IF TG_TABLE_NAME='knowledge_publication_run' THEN RAISE EXCEPTION 'Worker runs not installed' USING ERRCODE='23514'; END IF;
 RAISE EXCEPTION 'Unknown publication table';
END
$kp_body$;
CREATE OR REPLACE FUNCTION __SCHEMA__.kp_coherent() RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $kp_body$
DECLARE s uuid; h record; publication_row record; event_count integer;
BEGIN
 IF TG_TABLE_NAME='knowledge_publication_head' THEN s:=NEW.source_id;
 ELSIF TG_TABLE_NAME IN ('knowledge_publication','knowledge_publication_event') THEN s:=NEW.source_id;
 ELSE SELECT source_id INTO s FROM __SCHEMA__.knowledge_publication WHERE id=NEW.publication_id; END IF;
 SELECT * INTO h FROM __SCHEMA__.knowledge_publication_head WHERE source_id=s;
 IF h.source_id IS NULL THEN RAISE EXCEPTION 'Missing publication head' USING ERRCODE='23514'; END IF;
 IF h.active_publication_id IS NOT NULL THEN RAISE EXCEPTION 'Activation gate not installed' USING ERRCODE='23514'; END IF;
 IF (SELECT count(*) FROM __SCHEMA__.knowledge_publication WHERE source_id=s AND status='PENDING')<>(CASE WHEN h.pending_publication_id IS NULL THEN 0 ELSE 1 END) OR
 (h.pending_publication_id IS NOT NULL AND NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication WHERE id=h.pending_publication_id AND source_id=s AND status='PENDING')) THEN RAISE EXCEPTION 'Head/publication mismatch' USING ERRCODE='23514'; END IF;
 SELECT count(*) INTO event_count FROM __SCHEMA__.knowledge_publication_event e WHERE e.source_id=s AND e.actor_kind='ADMIN';
 IF event_count<>h.version THEN RAISE EXCEPTION 'Missing receipt/version transition' USING ERRCODE='23514'; END IF;
 IF h.generation<>(SELECT count(*) FROM __SCHEMA__.knowledge_publication WHERE source_id=s) THEN RAISE EXCEPTION 'Generation mismatch' USING ERRCODE='23514'; END IF;
 FOR publication_row IN SELECT * FROM __SCHEMA__.knowledge_publication WHERE source_id=s LOOP
  IF NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_event WHERE publication_id=publication_row.id AND action='REQUESTED' AND operation='PUBLISH') THEN RAISE EXCEPTION 'Missing publish audit' USING ERRCODE='23514'; END IF;
  IF publication_row.status='PENDING' AND NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job WHERE publication_id=publication_row.id AND kind='INDEX') THEN RAISE EXCEPTION 'Missing durable index job' USING ERRCODE='23514'; END IF;
  IF publication_row.status='REVOKED' AND (NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_event WHERE publication_id=publication_row.id AND action='REVOKED' AND operation='REVOKE') OR EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job WHERE publication_id=publication_row.id AND kind='INDEX' AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE'))) THEN RAISE EXCEPTION 'Incoherent revoke' USING ERRCODE='23514'; END IF;
 END LOOP;
 IF EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job j JOIN __SCHEMA__.knowledge_publication p ON p.id=j.publication_id WHERE p.source_id=s AND j.kind='INDEX' AND j.status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE') AND p.status<>'PENDING') THEN RAISE EXCEPTION 'Ineligible live index job' USING ERRCODE='23514'; END IF;
 RETURN NULL;
END
$kp_body$;
DROP TRIGGER IF EXISTS kp_guard ON __SCHEMA__.knowledge_publication_head;
CREATE TRIGGER kp_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_publication_head FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_no_truncate ON __SCHEMA__.knowledge_publication_head;
CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_head FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_coherent ON __SCHEMA__.knowledge_publication_head;
CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_head DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent();
ALTER TABLE __SCHEMA__.knowledge_publication_head ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __SCHEMA__.knowledge_publication_head FROM PUBLIC;
DO $privacy$ DECLARE b record; BEGIN FOR b IN SELECT rolname FROM pg_roles WHERE rolname IN ('anon','authenticated') LOOP EXECUTE format('REVOKE ALL ON __SCHEMA__.knowledge_publication_head FROM %I',b.rolname); END LOOP; END $privacy$;
DROP TRIGGER IF EXISTS kp_guard ON __SCHEMA__.knowledge_publication;
CREATE TRIGGER kp_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_publication FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_no_truncate ON __SCHEMA__.knowledge_publication;
CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_coherent ON __SCHEMA__.knowledge_publication;
CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent();
ALTER TABLE __SCHEMA__.knowledge_publication ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __SCHEMA__.knowledge_publication FROM PUBLIC;
DO $privacy$ DECLARE b record; BEGIN FOR b IN SELECT rolname FROM pg_roles WHERE rolname IN ('anon','authenticated') LOOP EXECUTE format('REVOKE ALL ON __SCHEMA__.knowledge_publication FROM %I',b.rolname); END LOOP; END $privacy$;
DROP TRIGGER IF EXISTS kp_guard ON __SCHEMA__.knowledge_publication_job;
CREATE TRIGGER kp_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_publication_job FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_no_truncate ON __SCHEMA__.knowledge_publication_job;
CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_job FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_coherent ON __SCHEMA__.knowledge_publication_job;
CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_job DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent();
ALTER TABLE __SCHEMA__.knowledge_publication_job ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __SCHEMA__.knowledge_publication_job FROM PUBLIC;
DO $privacy$ DECLARE b record; BEGIN FOR b IN SELECT rolname FROM pg_roles WHERE rolname IN ('anon','authenticated') LOOP EXECUTE format('REVOKE ALL ON __SCHEMA__.knowledge_publication_job FROM %I',b.rolname); END LOOP; END $privacy$;
DROP TRIGGER IF EXISTS kp_guard ON __SCHEMA__.knowledge_publication_run;
CREATE TRIGGER kp_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_publication_run FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_no_truncate ON __SCHEMA__.knowledge_publication_run;
CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_run FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_coherent ON __SCHEMA__.knowledge_publication_run;
CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_run DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent();
ALTER TABLE __SCHEMA__.knowledge_publication_run ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __SCHEMA__.knowledge_publication_run FROM PUBLIC;
DO $privacy$ DECLARE b record; BEGIN FOR b IN SELECT rolname FROM pg_roles WHERE rolname IN ('anon','authenticated') LOOP EXECUTE format('REVOKE ALL ON __SCHEMA__.knowledge_publication_run FROM %I',b.rolname); END LOOP; END $privacy$;
DROP TRIGGER IF EXISTS kp_guard ON __SCHEMA__.knowledge_publication_event;
CREATE TRIGGER kp_guard BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_publication_event FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_no_truncate ON __SCHEMA__.knowledge_publication_event;
CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_event FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard();
DROP TRIGGER IF EXISTS kp_coherent ON __SCHEMA__.knowledge_publication_event;
CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_event DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent();
ALTER TABLE __SCHEMA__.knowledge_publication_event ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __SCHEMA__.knowledge_publication_event FROM PUBLIC;
DO $privacy$ DECLARE b record; BEGIN FOR b IN SELECT rolname FROM pg_roles WHERE rolname IN ('anon','authenticated') LOOP EXECUTE format('REVOKE ALL ON __SCHEMA__.knowledge_publication_event FROM %I',b.rolname); END LOOP; END $privacy$;
CREATE OR REPLACE FUNCTION __SCHEMA__.kp_schema_problem() RETURNS text LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $publication_catalog$
DECLARE actual jsonb; expected jsonb:=$expected${"columns": [["knowledge_publication", "id", "uuid", true, null], ["knowledge_publication", "source_id", "uuid", true, null], ["knowledge_publication", "revision_id", "uuid", true, null], ["knowledge_publication", "revision_number", "integer", true, null], ["knowledge_publication", "generation", "bigint", true, null], ["knowledge_publication", "approved_revision_version", "bigint", true, null], ["knowledge_publication", "decision_id", "uuid", true, null], ["knowledge_publication", "tier_policy_version", "text", true, null], ["knowledge_publication", "assessed_tier", "text", true, null], ["knowledge_publication", "approval_binding", "jsonb", true, null], ["knowledge_publication", "approval_hash", "character varying(64)", true, null], ["knowledge_publication", "requested_by", "bigint", true, null], ["knowledge_publication", "requested_at", "timestamp with time zone", true, null], ["knowledge_publication", "request_reason", "text", true, null], ["knowledge_publication", "disclosure_confirmed", "boolean", true, null], ["knowledge_publication", "projection_version", "integer", true, null], ["knowledge_publication", "manifest", "jsonb", true, null], ["knowledge_publication", "manifest_hash", "character varying(64)", true, null], ["knowledge_publication", "chunk_count", "integer", true, null], ["knowledge_publication", "fingerprint", "jsonb", true, null], ["knowledge_publication", "fingerprint_hash", "character varying(64)", true, null], ["knowledge_publication", "status", "character varying(32)", true, null], ["knowledge_publication", "accepted_run_id", "uuid", false, null], ["knowledge_publication", "activated_at", "timestamp with time zone", false, null], ["knowledge_publication", "superseded_at", "timestamp with time zone", false, null], ["knowledge_publication", "revoked_at", "timestamp with time zone", false, null], ["knowledge_publication_event", "id", "uuid", true, null], ["knowledge_publication_event", "source_id", "uuid", true, null], ["knowledge_publication_event", "publication_id", "uuid", true, null], ["knowledge_publication_event", "job_id", "uuid", false, null], ["knowledge_publication_event", "run_id", "uuid", false, null], ["knowledge_publication_event", "actor_kind", "character varying(32)", true, null], ["knowledge_publication_event", "actor_user_id", "bigint", false, null], ["knowledge_publication_event", "occurred_at", "timestamp with time zone", true, null], ["knowledge_publication_event", "action", "character varying(32)", true, null], ["knowledge_publication_event", "previous_status", "character varying(32)", false, null], ["knowledge_publication_event", "new_status", "character varying(32)", false, null], ["knowledge_publication_event", "reason", "text", false, null], ["knowledge_publication_event", "request_id", "uuid", false, null], ["knowledge_publication_event", "request_fingerprint", "character varying(64)", false, null], ["knowledge_publication_event", "operation", "character varying(32)", false, null], ["knowledge_publication_event", "response_status", "integer", false, null], ["knowledge_publication_event", "response_snapshot", "jsonb", false, null], ["knowledge_publication_head", "source_id", "uuid", true, null], ["knowledge_publication_head", "version", "bigint", true, "0"], ["knowledge_publication_head", "generation", "bigint", true, "0"], ["knowledge_publication_head", "active_publication_id", "uuid", false, null], ["knowledge_publication_head", "pending_publication_id", "uuid", false, null], ["knowledge_publication_head", "updated_at", "timestamp with time zone", true, null], ["knowledge_publication_job", "id", "uuid", true, null], ["knowledge_publication_job", "publication_id", "uuid", true, null], ["knowledge_publication_job", "kind", "character varying(32)", true, null], ["knowledge_publication_job", "previous_job_id", "uuid", false, null], ["knowledge_publication_job", "status", "character varying(32)", true, null], ["knowledge_publication_job", "phase", "character varying(32)", false, null], ["knowledge_publication_job", "created_at", "timestamp with time zone", true, null], ["knowledge_publication_job", "updated_at", "timestamp with time zone", true, null], ["knowledge_publication_job", "claim_count", "bigint", true, "0"], ["knowledge_publication_job", "max_claims", "integer", true, "5"], ["knowledge_publication_job", "next_attempt_at", "timestamp with time zone", false, null], ["knowledge_publication_job", "error_code", "character varying(32)", false, null], ["knowledge_publication_job", "fence", "bigint", true, "0"], ["knowledge_publication_job", "lease_owner", "uuid", false, null], ["knowledge_publication_job", "lease_until", "timestamp with time zone", false, null], ["knowledge_publication_job", "current_run_id", "uuid", false, null], ["knowledge_publication_job", "cleanup_target", "jsonb", false, null], ["knowledge_publication_run", "id", "uuid", true, null], ["knowledge_publication_run", "job_id", "uuid", true, null], ["knowledge_publication_run", "publication_id", "uuid", true, null], ["knowledge_publication_run", "fence", "bigint", true, null], ["knowledge_publication_run", "status", "character varying(32)", true, null], ["knowledge_publication_run", "started_at", "timestamp with time zone", true, null], ["knowledge_publication_run", "finished_at", "timestamp with time zone", false, null], ["knowledge_publication_run", "last_lease_until", "timestamp with time zone", true, null], ["knowledge_publication_run", "expected_points", "integer", true, null], ["knowledge_publication_run", "verified_points", "integer", true, null], ["knowledge_publication_run", "verification_receipt", "jsonb", false, null], ["knowledge_publication_run", "receipt_hash", "character varying(64)", false, null], ["knowledge_publication_run", "error_code", "character varying(32)", false, null]], "indexes": [["knowledge_publication_event_pkey", "CREATE UNIQUE INDEX knowledge_publication_event_pkey ON __SCHEMA__.knowledge_publication_event USING btree (id)", true, true], ["knowledge_publication_head_pkey", "CREATE UNIQUE INDEX knowledge_publication_head_pkey ON __SCHEMA__.knowledge_publication_head USING btree (source_id)", true, true], ["knowledge_publication_id_revision_id_key", "CREATE UNIQUE INDEX knowledge_publication_id_revision_id_key ON __SCHEMA__.knowledge_publication USING btree (id, revision_id)", true, true], ["knowledge_publication_id_source_id_key", "CREATE UNIQUE INDEX knowledge_publication_id_source_id_key ON __SCHEMA__.knowledge_publication USING btree (id, source_id)", true, true], ["knowledge_publication_job_id_publication_id_key", "CREATE UNIQUE INDEX knowledge_publication_job_id_publication_id_key ON __SCHEMA__.knowledge_publication_job USING btree (id, publication_id)", true, true], ["knowledge_publication_job_pkey", "CREATE UNIQUE INDEX knowledge_publication_job_pkey ON __SCHEMA__.knowledge_publication_job USING btree (id)", true, true], ["knowledge_publication_pkey", "CREATE UNIQUE INDEX knowledge_publication_pkey ON __SCHEMA__.knowledge_publication USING btree (id)", true, true], ["knowledge_publication_run_id_publication_id_key", "CREATE UNIQUE INDEX knowledge_publication_run_id_publication_id_key ON __SCHEMA__.knowledge_publication_run USING btree (id, publication_id)", true, true], ["knowledge_publication_run_job_id_fence_key", "CREATE UNIQUE INDEX knowledge_publication_run_job_id_fence_key ON __SCHEMA__.knowledge_publication_run USING btree (job_id, fence)", true, true], ["knowledge_publication_run_pkey", "CREATE UNIQUE INDEX knowledge_publication_run_pkey ON __SCHEMA__.knowledge_publication_run USING btree (id)", true, true], ["knowledge_publication_source_id_generation_key", "CREATE UNIQUE INDEX knowledge_publication_source_id_generation_key ON __SCHEMA__.knowledge_publication USING btree (source_id, generation)", true, true], ["kp_decision", "CREATE INDEX kp_decision ON __SCHEMA__.knowledge_publication USING btree (decision_id)", true, true], ["kp_event_actor", "CREATE INDEX kp_event_actor ON __SCHEMA__.knowledge_publication_event USING btree (actor_user_id)", true, true], ["kp_event_job", "CREATE INDEX kp_event_job ON __SCHEMA__.knowledge_publication_event USING btree (job_id)", true, true], ["kp_event_run", "CREATE INDEX kp_event_run ON __SCHEMA__.knowledge_publication_event USING btree (run_id)", true, true], ["kp_event_source", "CREATE INDEX kp_event_source ON __SCHEMA__.knowledge_publication_event USING btree (source_id)", true, true], ["kp_events", "CREATE INDEX kp_events ON __SCHEMA__.knowledge_publication_event USING btree (publication_id, occurred_at DESC, id DESC)", true, true], ["kp_job_history", "CREATE INDEX kp_job_history ON __SCHEMA__.knowledge_publication_job USING btree (publication_id, created_at DESC, id DESC)", true, true], ["kp_one_active", "CREATE UNIQUE INDEX kp_one_active ON __SCHEMA__.knowledge_publication USING btree (source_id) WHERE ((status)::text = 'ACTIVE'::text)", true, true], ["kp_one_live_job", "CREATE UNIQUE INDEX kp_one_live_job ON __SCHEMA__.knowledge_publication_job USING btree (publication_id) WHERE ((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying])::text[]))", true, true], ["kp_one_pending", "CREATE UNIQUE INDEX kp_one_pending ON __SCHEMA__.knowledge_publication USING btree (source_id) WHERE ((status)::text = 'PENDING'::text)", true, true], ["kp_previous_job", "CREATE INDEX kp_previous_job ON __SCHEMA__.knowledge_publication_job USING btree (previous_job_id)", true, true], ["kp_publisher", "CREATE INDEX kp_publisher ON __SCHEMA__.knowledge_publication USING btree (requested_by)", true, true], ["kp_queue", "CREATE INDEX kp_queue ON __SCHEMA__.knowledge_publication_job USING btree (status, next_attempt_at, id)", true, true], ["kp_receipt_version", "CREATE UNIQUE INDEX kp_receipt_version ON __SCHEMA__.knowledge_publication_event USING btree (source_id, (((response_snapshot #>> '{head,version}'::text[]))::bigint)) WHERE ((actor_kind)::text = 'ADMIN'::text)", true, true], ["kp_request_key", "CREATE UNIQUE INDEX kp_request_key ON __SCHEMA__.knowledge_publication_event USING btree (actor_user_id, request_id) WHERE (request_id IS NOT NULL)", true, true], ["kp_revision", "CREATE INDEX kp_revision ON __SCHEMA__.knowledge_publication USING btree (revision_id)", true, true], ["kp_runs", "CREATE INDEX kp_runs ON __SCHEMA__.knowledge_publication_run USING btree (job_id, started_at DESC, id DESC)", true, true], ["kp_source", "CREATE INDEX kp_source ON __SCHEMA__.knowledge_publication USING btree (source_id, requested_at DESC, id DESC)", true, true], ["kp_status", "CREATE INDEX kp_status ON __SCHEMA__.knowledge_publication USING btree (status, requested_at DESC, id DESC)", true, true]], "triggers": [["knowledge_publication", "kp_coherent", "CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent()", "O"], ["knowledge_publication", "kp_guard", "CREATE TRIGGER kp_guard BEFORE INSERT OR DELETE OR UPDATE ON __SCHEMA__.knowledge_publication FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication", "kp_no_truncate", "CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_event", "kp_coherent", "CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_event DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent()", "O"], ["knowledge_publication_event", "kp_guard", "CREATE TRIGGER kp_guard BEFORE INSERT OR DELETE OR UPDATE ON __SCHEMA__.knowledge_publication_event FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_event", "kp_no_truncate", "CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_event FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_head", "kp_coherent", "CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_head DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent()", "O"], ["knowledge_publication_head", "kp_guard", "CREATE TRIGGER kp_guard BEFORE INSERT OR DELETE OR UPDATE ON __SCHEMA__.knowledge_publication_head FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_head", "kp_no_truncate", "CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_head FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_job", "kp_coherent", "CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_job DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent()", "O"], ["knowledge_publication_job", "kp_guard", "CREATE TRIGGER kp_guard BEFORE INSERT OR DELETE OR UPDATE ON __SCHEMA__.knowledge_publication_job FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_job", "kp_no_truncate", "CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_job FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_run", "kp_coherent", "CREATE CONSTRAINT TRIGGER kp_coherent AFTER INSERT OR UPDATE ON __SCHEMA__.knowledge_publication_run DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_coherent()", "O"], ["knowledge_publication_run", "kp_guard", "CREATE TRIGGER kp_guard BEFORE INSERT OR DELETE OR UPDATE ON __SCHEMA__.knowledge_publication_run FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"], ["knowledge_publication_run", "kp_no_truncate", "CREATE TRIGGER kp_no_truncate BEFORE TRUNCATE ON __SCHEMA__.knowledge_publication_run FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kp_guard()", "O"]], "functions": [["kp_canonical", "\nDECLARE kind text:=jsonb_typeof(value); result text; item jsonb; k text; keys text[]; ch text; i integer;\nBEGIN\n IF kind='object' THEN\n  IF value ? 'chunks' THEN keys:=ARRAY['sourceId','revisionId','revisionNumber','sourceTitle','sourceUrl','year','edition','assessedTier','tierPolicyVersion','chunks'];\n  ELSIF value ? 'originalExcerpt' THEN RAISE EXCEPTION 'Private projection rejected';\n  ELSIF value ? 'chunkTitle' THEN keys:=ARRAY['chunkId','position','chunkTitle','topic','stage','content','locator'];\n  ELSIF value ? 'decisionId' THEN keys:=ARRAY['sourceId','revisionId','revisionNumber','approvedRevisionVersion','decisionId','assignmentId','reviewerUserId','contributorUserId','policyVersion','assessedTier','checkedSource','checkedFaithfulness','checkedApplicability','conflictOfInterestDeclared'];\n  ELSIF value ? 'embeddingModelId' THEN keys:=ARRAY['projectionVersion','embeddingModelId','embeddingModelRevision','dimension','distance','collection'];\n  ELSE RAISE EXCEPTION 'Unknown canonical object'; END IF;\n  IF (SELECT count(*) FROM jsonb_object_keys(value))<>cardinality(keys) OR NOT value ?& keys THEN RAISE EXCEPTION 'Canonical key mismatch'; END IF;\n  result:='{'; FOREACH k IN ARRAY keys LOOP result:=result||CASE WHEN result='{' THEN '' ELSE ',' END||to_json(k)::text||':'||__SCHEMA__.kp_canonical(value->k); END LOOP; RETURN result||'}';\n ELSIF kind='array' THEN result:='['; FOR item IN SELECT * FROM jsonb_array_elements(value) LOOP result:=result||CASE WHEN result='[' THEN '' ELSE ',' END||__SCHEMA__.kp_canonical(item); END LOOP; RETURN result||']';\n ELSIF kind='string' THEN\n  result:='\"'; FOR i IN 1..length(value#>>'{}') LOOP ch:=substr(value#>>'{}',i,1); result:=result||CASE WHEN ch IN ('\"',E'\\\\') THEN E'\\\\'||ch WHEN ascii(ch)<32 THEN E'\\\\u'||lpad(to_hex(ascii(ch)),4,'0') ELSE ch END; END LOOP; RETURN result||'\"';\n ELSIF kind='number' THEN IF value::text !~ '^-?[0-9]+$' THEN RAISE EXCEPTION 'Canonical integer required'; END IF; RETURN value::text;\n ELSE RETURN value::text; END IF;\nEND\n", false, "v", "u", false, false, false, "plpgsql", ["search_path=pg_catalog"], "value jsonb", "text"], ["kp_coherent", "\nDECLARE s uuid; h record; publication_row record; event_count integer;\nBEGIN\n IF TG_TABLE_NAME='knowledge_publication_head' THEN s:=NEW.source_id;\n ELSIF TG_TABLE_NAME IN ('knowledge_publication','knowledge_publication_event') THEN s:=NEW.source_id;\n ELSE SELECT source_id INTO s FROM __SCHEMA__.knowledge_publication WHERE id=NEW.publication_id; END IF;\n SELECT * INTO h FROM __SCHEMA__.knowledge_publication_head WHERE source_id=s;\n IF h.source_id IS NULL THEN RAISE EXCEPTION 'Missing publication head' USING ERRCODE='23514'; END IF;\n IF h.active_publication_id IS NOT NULL THEN RAISE EXCEPTION 'Activation gate not installed' USING ERRCODE='23514'; END IF;\n IF (SELECT count(*) FROM __SCHEMA__.knowledge_publication WHERE source_id=s AND status='PENDING')<>(CASE WHEN h.pending_publication_id IS NULL THEN 0 ELSE 1 END) OR\n (h.pending_publication_id IS NOT NULL AND NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication WHERE id=h.pending_publication_id AND source_id=s AND status='PENDING')) THEN RAISE EXCEPTION 'Head/publication mismatch' USING ERRCODE='23514'; END IF;\n SELECT count(*) INTO event_count FROM __SCHEMA__.knowledge_publication_event e WHERE e.source_id=s AND e.actor_kind='ADMIN';\n IF event_count<>h.version THEN RAISE EXCEPTION 'Missing receipt/version transition' USING ERRCODE='23514'; END IF;\n IF h.generation<>(SELECT count(*) FROM __SCHEMA__.knowledge_publication WHERE source_id=s) THEN RAISE EXCEPTION 'Generation mismatch' USING ERRCODE='23514'; END IF;\n FOR publication_row IN SELECT * FROM __SCHEMA__.knowledge_publication WHERE source_id=s LOOP\n  IF NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_event WHERE publication_id=publication_row.id AND action='REQUESTED' AND operation='PUBLISH') THEN RAISE EXCEPTION 'Missing publish audit' USING ERRCODE='23514'; END IF;\n  IF publication_row.status='PENDING' AND NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job WHERE publication_id=publication_row.id AND kind='INDEX') THEN RAISE EXCEPTION 'Missing durable index job' USING ERRCODE='23514'; END IF;\n  IF publication_row.status='REVOKED' AND (NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_event WHERE publication_id=publication_row.id AND action='REVOKED' AND operation='REVOKE') OR EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job WHERE publication_id=publication_row.id AND kind='INDEX' AND status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE'))) THEN RAISE EXCEPTION 'Incoherent revoke' USING ERRCODE='23514'; END IF;\n END LOOP;\n IF EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_job j JOIN __SCHEMA__.knowledge_publication p ON p.id=j.publication_id WHERE p.source_id=s AND j.kind='INDEX' AND j.status IN ('QUEUED','RUNNING','RETRY_WAIT','WAITING_GATE') AND p.status<>'PENDING') THEN RAISE EXCEPTION 'Ineligible live index job' USING ERRCODE='23514'; END IF;\n RETURN NULL;\nEND\n", false, "v", "u", false, false, false, "plpgsql", ["search_path=pg_catalog"], "", "trigger"], ["kp_guard", "\nDECLARE r record; d record; a record; owner_id bigint; expected jsonb; binding jsonb; chunks jsonb; m jsonb;\nBEGIN\n IF TG_OP='DELETE' OR TG_OP='TRUNCATE' THEN RAISE EXCEPTION 'Publication history is retained' USING ERRCODE='23514'; END IF;\n IF TG_TABLE_NAME='knowledge_publication_event' THEN\n  IF TG_OP<>'INSERT' THEN RAISE EXCEPTION 'Publication audit is append only' USING ERRCODE='23514'; END IF;\n  IF NEW.actor_kind='ADMIN' THEN\n   IF NOT EXISTS(SELECT FROM __SCHEMA__.app_user WHERE id=NEW.actor_user_id AND enabled AND role='ADMIN' AND farm_id IS NULL) THEN RAISE EXCEPTION 'Publisher unavailable' USING ERRCODE='23514'; END IF;\n   IF NEW.response_snapshot->>'requestId' IS DISTINCT FROM NEW.request_id::text OR NEW.response_snapshot->>'operation' IS DISTINCT FROM NEW.operation\n    OR NEW.response_snapshot->>'replayed' IS DISTINCT FROM 'false' OR NEW.response_snapshot#>>'{publication,id}' IS DISTINCT FROM NEW.publication_id::text\n    OR NEW.response_snapshot#>>'{publication,sourceId}' IS DISTINCT FROM NEW.source_id::text OR NEW.response_snapshot#>>'{head,sourceId}' IS DISTINCT FROM NEW.source_id::text\n    OR NEW.response_snapshot#>>'{publication,status}' IS DISTINCT FROM NEW.new_status OR NEW.response_snapshot#>>'{job,id}' IS DISTINCT FROM NEW.job_id::text\n    OR jsonb_typeof(NEW.response_snapshot#>'{head,version}') IS DISTINCT FROM 'number'\n    OR NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_head WHERE source_id=NEW.source_id AND version=(NEW.response_snapshot#>>'{head,version}')::bigint)\n    OR NEW.response_status<>(CASE WHEN NEW.operation='REVOKE' THEN 200 ELSE 202 END)\n    OR NEW.action<>(CASE WHEN NEW.operation='PUBLISH' THEN 'REQUESTED' WHEN NEW.operation='REVOKE' THEN 'REVOKED' ELSE 'RETRY_REQUESTED' END)\n    THEN RAISE EXCEPTION 'Incoherent receipt' USING ERRCODE='23514'; END IF;\n  END IF; RETURN NEW;\n END IF;\n IF TG_TABLE_NAME='knowledge_publication_head' THEN\n  IF TG_OP='UPDATE' AND (NEW.source_id<>OLD.source_id OR NEW.version<>OLD.version+1 OR NEW.generation<OLD.generation OR NEW.generation>OLD.generation+1) THEN RAISE EXCEPTION 'Invalid head transition' USING ERRCODE='23514'; END IF; RETURN NEW;\n END IF;\n IF TG_TABLE_NAME='knowledge_publication' THEN\n  IF TG_OP='UPDATE' THEN\n   IF (to_jsonb(NEW)-ARRAY['status','accepted_run_id','activated_at','superseded_at','revoked_at']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['status','accepted_run_id','activated_at','superseded_at','revoked_at']) THEN RAISE EXCEPTION 'Immutable manifest' USING ERRCODE='23514'; END IF;\n   IF OLD.status IN ('REVOKED','SUPERSEDED') AND NEW.status<>OLD.status AND NOT(OLD.status='SUPERSEDED' AND NEW.status='REVOKED') THEN RAISE EXCEPTION 'Terminal publication' USING ERRCODE='23514'; END IF;\n   -- Package A has no verified worker/gate. Reject activation even through direct SQL.\n   IF NEW.status='ACTIVE' OR NEW.accepted_run_id IS DISTINCT FROM OLD.accepted_run_id OR NEW.activated_at IS DISTINCT FROM OLD.activated_at THEN RAISE EXCEPTION 'Publication activation not installed' USING ERRCODE='23514'; END IF;\n   RETURN NEW;\n  END IF;\n  SELECT * INTO r FROM __SCHEMA__.knowledge_source_revision WHERE id=NEW.revision_id;\n  SELECT * INTO d FROM __SCHEMA__.knowledge_review_decision WHERE id=NEW.decision_id;\n  SELECT * INTO a FROM __SCHEMA__.knowledge_review_assignment WHERE id=d.assignment_id;\n  SELECT owner_user_id INTO owner_id FROM __SCHEMA__.knowledge_source WHERE id=NEW.source_id AND latest_revision_id=NEW.revision_id;\n  IF owner_id IS NULL OR r.source_id<>NEW.source_id OR r.status<>'APPROVED' OR r.version<>NEW.approved_revision_version OR r.revision_number<>NEW.revision_number\n   OR d.id IS NULL OR d.revision_id<>r.id OR d.outcome<>'APPROVED' OR a.id IS NULL OR a.revision_id<>r.id OR a.status<>'COMPLETED' OR a.reviewer_user_id<>d.reviewer_user_id OR d.reviewer_user_id=owner_id\n   OR NOT d.checked_source OR NOT d.checked_faithfulness OR NOT d.checked_applicability OR d.conflict_of_interest_declared OR d.assessed_tier NOT IN ('A','B','C','D','E') OR length(btrim(coalesce(d.tier_rationale,'')))=0\n   OR r.tier_policy_version<>'DURI-1B-v1' OR NEW.assessed_tier<>d.assessed_tier OR NEW.status<>'PENDING' OR NOT EXISTS(SELECT FROM __SCHEMA__.app_user WHERE id=NEW.requested_by AND enabled AND role='ADMIN' AND farm_id IS NULL)\n   THEN RAISE EXCEPTION 'Publication ineligible' USING ERRCODE='23514'; END IF;\n  SELECT jsonb_agg(jsonb_build_object('chunkId',chunk_id,'position',position,'chunkTitle',title,'topic',topic,'stage',stage,'content',content,'locator',locator) ORDER BY position) INTO chunks FROM __SCHEMA__.knowledge_chunk_revision WHERE revision_id=r.id;\n  m:=r.metadata;\n  expected:=jsonb_build_object('sourceId',NEW.source_id,'revisionId',r.id,'revisionNumber',r.revision_number,'sourceTitle',m->'title','sourceUrl',m->'sourceUrl','year',m->'year','edition',m->'edition','assessedTier',d.assessed_tier,'tierPolicyVersion',r.tier_policy_version,'chunks',chunks);\n  binding:=jsonb_build_object('sourceId',NEW.source_id,'revisionId',r.id,'revisionNumber',r.revision_number,'approvedRevisionVersion',r.version,'decisionId',d.id,'assignmentId',a.id,'reviewerUserId',d.reviewer_user_id,'contributorUserId',owner_id,'policyVersion',r.tier_policy_version,'assessedTier',d.assessed_tier,'checkedSource',d.checked_source,'checkedFaithfulness',d.checked_faithfulness,'checkedApplicability',d.checked_applicability,'conflictOfInterestDeclared',d.conflict_of_interest_declared);\n  IF NEW.manifest IS DISTINCT FROM expected OR NEW.approval_binding IS DISTINCT FROM binding OR jsonb_array_length(chunks)<>NEW.chunk_count\n   OR NEW.manifest_hash<>encode(sha256(convert_to(__SCHEMA__.kp_canonical(expected),'UTF8')),'hex')\n   OR NEW.approval_hash<>encode(sha256(convert_to(E'DURI-PUB-APPROVAL-1\\n'||__SCHEMA__.kp_canonical(binding),'UTF8')),'hex')\n   OR NEW.fingerprint_hash<>encode(sha256(convert_to(E'DURI-PUB-FINGERPRINT-1\\n'||__SCHEMA__.kp_canonical(NEW.fingerprint),'UTF8')),'hex') THEN RAISE EXCEPTION 'Publication binding mismatch' USING ERRCODE='23514'; END IF;\n  IF NEW.fingerprint->>'distance'<>'COSINE' OR (NEW.fingerprint->>'dimension')::int NOT BETWEEN 1 AND 65536 OR NEW.fingerprint->>'projectionVersion'<>'1' OR length(coalesce(NEW.fingerprint->>'embeddingModelRevision',''))=0 OR length(coalesce(NEW.fingerprint->>'collection',''))=0 THEN RAISE EXCEPTION 'Invalid fingerprint' USING ERRCODE='23514'; END IF;\n  RETURN NEW;\n END IF;\n IF TG_TABLE_NAME='knowledge_publication_job' THEN\n  IF TG_OP='INSERT' THEN\n   IF NEW.status<>'QUEUED' OR NEW.fence<>0 OR NEW.claim_count<>0 THEN RAISE EXCEPTION 'Invalid initial job' USING ERRCODE='23514'; END IF;\n  ELSE\n   IF (to_jsonb(NEW)-ARRAY['status','phase','updated_at','claim_count','next_attempt_at','error_code','fence','lease_owner','lease_until','current_run_id']) IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['status','phase','updated_at','claim_count','next_attempt_at','error_code','fence','lease_owner','lease_until','current_run_id']) THEN RAISE EXCEPTION 'Immutable job identity' USING ERRCODE='23514'; END IF;\n   IF NEW.status<>'CANCELLED' OR OLD.status NOT IN ('QUEUED','RETRY_WAIT','WAITING_GATE','RUNNING') OR NEW.fence<>OLD.fence+1 THEN RAISE EXCEPTION 'Worker transitions not installed' USING ERRCODE='23514'; END IF;\n  END IF; RETURN NEW;\n END IF;\n IF TG_TABLE_NAME='knowledge_publication_run' THEN RAISE EXCEPTION 'Worker runs not installed' USING ERRCODE='23514'; END IF;\n RAISE EXCEPTION 'Unknown publication table';\nEND\n", false, "v", "u", false, false, false, "plpgsql", ["search_path=pg_catalog"], "", "trigger"]], "constraints": [["knowledge_publication", "knowledge_publication_approval_hash_check", "CHECK (((approval_hash)::text ~ '^[a-f0-9]{64}$'::text))", true], ["knowledge_publication", "knowledge_publication_approved_revision_version_check", "CHECK ((approved_revision_version >= 0))", true], ["knowledge_publication", "knowledge_publication_assessed_tier_check", "CHECK ((assessed_tier = ANY (ARRAY['A'::text, 'B'::text, 'C'::text, 'D'::text, 'E'::text])))", true], ["knowledge_publication", "knowledge_publication_check", "CHECK (((((status)::text = 'PENDING'::text) AND (accepted_run_id IS NULL) AND (activated_at IS NULL) AND (superseded_at IS NULL) AND (revoked_at IS NULL)) OR (((status)::text = 'REVOKED'::text) AND (revoked_at IS NOT NULL)) OR (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'SUPERSEDED'::character varying])::text[])) AND (accepted_run_id IS NOT NULL) AND (activated_at IS NOT NULL))))", true], ["knowledge_publication", "knowledge_publication_chunk_count_check", "CHECK (((chunk_count >= 1) AND (chunk_count <= 20)))", true], ["knowledge_publication", "knowledge_publication_decision_id_fkey", "FOREIGN KEY (decision_id) REFERENCES __SCHEMA__.knowledge_review_decision(id)", true], ["knowledge_publication", "knowledge_publication_disclosure_confirmed_check", "CHECK (disclosure_confirmed)", true], ["knowledge_publication", "knowledge_publication_fingerprint_hash_check", "CHECK (((fingerprint_hash)::text ~ '^[a-f0-9]{64}$'::text))", true], ["knowledge_publication", "knowledge_publication_generation_check", "CHECK ((generation > 0))", true], ["knowledge_publication", "knowledge_publication_id_revision_id_key", "UNIQUE (id, revision_id)", true], ["knowledge_publication", "knowledge_publication_id_source_id_key", "UNIQUE (id, source_id)", true], ["knowledge_publication", "knowledge_publication_manifest_check", "CHECK ((((manifest ->> 'sourceUrl'::text) IS NULL) OR ((manifest ->> 'sourceUrl'::text) ~ '^https?://'::text)))", true], ["knowledge_publication", "knowledge_publication_manifest_hash_check", "CHECK (((manifest_hash)::text ~ '^[a-f0-9]{64}$'::text))", true], ["knowledge_publication", "knowledge_publication_pkey", "PRIMARY KEY (id)", true], ["knowledge_publication", "knowledge_publication_projection_version_check", "CHECK ((projection_version = 1))", true], ["knowledge_publication", "knowledge_publication_request_reason_check", "CHECK (((length(btrim(request_reason)) >= 1) AND (length(btrim(request_reason)) <= 4000)))", true], ["knowledge_publication", "knowledge_publication_requested_by_fkey", "FOREIGN KEY (requested_by) REFERENCES __SCHEMA__.app_user(id)", true], ["knowledge_publication", "knowledge_publication_revision_id_fkey", "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)", true], ["knowledge_publication", "knowledge_publication_revision_number_check", "CHECK ((revision_number > 0))", true], ["knowledge_publication", "knowledge_publication_source_id_fkey", "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)", true], ["knowledge_publication", "knowledge_publication_source_id_generation_key", "UNIQUE (source_id, generation)", true], ["knowledge_publication", "knowledge_publication_status_check", "CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[])))", true], ["knowledge_publication", "knowledge_publication_tier_policy_version_check", "CHECK ((tier_policy_version = 'DURI-1B-v1'::text))", true], ["knowledge_publication", "kp_accepted_run", "FOREIGN KEY (accepted_run_id, id) REFERENCES __SCHEMA__.knowledge_publication_run(id, publication_id) DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication", "kp_coherent", "TRIGGER DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_event", "knowledge_publication_event_action_check", "CHECK (((action)::text = ANY ((ARRAY['REQUESTED'::character varying, 'RETRY_REQUESTED'::character varying, 'REVOKED'::character varying, 'CLAIMED'::character varying, 'LEASE_EXPIRED'::character varying, 'VERIFIED'::character varying, 'WAITING_GATE'::character varying, 'ACTIVATED'::character varying, 'SUPERSEDED'::character varying, 'JOB_FAILED'::character varying, 'CLEANUP_QUEUED'::character varying, 'CLEANUP_SUCCEEDED'::character varying, 'CANCELLED'::character varying])::text[])))", true], ["knowledge_publication_event", "knowledge_publication_event_actor_kind_check", "CHECK (((actor_kind)::text = ANY ((ARRAY['ADMIN'::character varying, 'WORKER'::character varying])::text[])))", true], ["knowledge_publication_event", "knowledge_publication_event_actor_user_id_fkey", "FOREIGN KEY (actor_user_id) REFERENCES __SCHEMA__.app_user(id)", true], ["knowledge_publication_event", "knowledge_publication_event_check", "CHECK (((((actor_kind)::text = 'ADMIN'::text) AND (actor_user_id IS NOT NULL) AND (request_id IS NOT NULL) AND (request_fingerprint IS NOT NULL) AND ((request_fingerprint)::text ~ '^[a-f0-9]{64}$'::text) AND (operation IS NOT NULL) AND ((operation)::text = ANY ((ARRAY['PUBLISH'::character varying, 'RETRY_INDEX'::character varying, 'REVOKE'::character varying, 'RETRY_CLEANUP'::character varying])::text[])) AND (response_status IS NOT NULL) AND (response_status = ANY (ARRAY[200, 202])) AND (response_snapshot IS NOT NULL) AND (reason IS NOT NULL)) OR (((actor_kind)::text = 'WORKER'::text) AND (actor_user_id IS NULL) AND (request_id IS NULL) AND (request_fingerprint IS NULL) AND (operation IS NULL) AND (response_status IS NULL) AND (response_snapshot IS NULL))))", true], ["knowledge_publication_event", "knowledge_publication_event_job_id_publication_id_fkey", "FOREIGN KEY (job_id, publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id, publication_id)", true], ["knowledge_publication_event", "knowledge_publication_event_new_status_check", "CHECK (((new_status IS NULL) OR ((new_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", true], ["knowledge_publication_event", "knowledge_publication_event_pkey", "PRIMARY KEY (id)", true], ["knowledge_publication_event", "knowledge_publication_event_previous_status_check", "CHECK (((previous_status IS NULL) OR ((previous_status)::text = ANY ((ARRAY['PENDING'::character varying, 'ACTIVE'::character varying, 'SUPERSEDED'::character varying, 'REVOKED'::character varying])::text[]))))", true], ["knowledge_publication_event", "knowledge_publication_event_publication_id_source_id_fkey", "FOREIGN KEY (publication_id, source_id) REFERENCES __SCHEMA__.knowledge_publication(id, source_id)", true], ["knowledge_publication_event", "knowledge_publication_event_reason_check", "CHECK (((reason IS NULL) OR ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000))))", true], ["knowledge_publication_event", "knowledge_publication_event_run_id_publication_id_fkey", "FOREIGN KEY (run_id, publication_id) REFERENCES __SCHEMA__.knowledge_publication_run(id, publication_id)", true], ["knowledge_publication_event", "kp_coherent", "TRIGGER DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_head", "knowledge_publication_head_check", "CHECK (((active_publication_id IS DISTINCT FROM pending_publication_id) OR (active_publication_id IS NULL)))", true], ["knowledge_publication_head", "knowledge_publication_head_generation_check", "CHECK ((generation >= 0))", true], ["knowledge_publication_head", "knowledge_publication_head_pkey", "PRIMARY KEY (source_id)", true], ["knowledge_publication_head", "knowledge_publication_head_source_id_fkey", "FOREIGN KEY (source_id) REFERENCES __SCHEMA__.knowledge_source(id)", true], ["knowledge_publication_head", "knowledge_publication_head_version_check", "CHECK ((version >= 0))", true], ["knowledge_publication_head", "kp_coherent", "TRIGGER DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_head", "kp_head_active", "FOREIGN KEY (active_publication_id, source_id) REFERENCES __SCHEMA__.knowledge_publication(id, source_id) DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_head", "kp_head_pending", "FOREIGN KEY (pending_publication_id, source_id) REFERENCES __SCHEMA__.knowledge_publication(id, source_id) DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_job", "knowledge_publication_job_check", "CHECK (((((kind)::text = 'INDEX'::text) AND (cleanup_target IS NULL)) OR (((kind)::text = 'CLEANUP'::text) AND (cleanup_target IS NOT NULL))))", true], ["knowledge_publication_job", "knowledge_publication_job_check1", "CHECK (((((status)::text = 'RUNNING'::text) AND (lease_owner IS NOT NULL) AND (lease_until IS NOT NULL) AND (current_run_id IS NOT NULL)) OR (((status)::text <> 'RUNNING'::text) AND (lease_owner IS NULL) AND (lease_until IS NULL) AND (current_run_id IS NULL))))", true], ["knowledge_publication_job", "knowledge_publication_job_claim_count_check", "CHECK (((claim_count >= 0) AND (claim_count <= 5)))", true], ["knowledge_publication_job", "knowledge_publication_job_error_code_check", "CHECK (((error_code IS NULL) OR ((error_code)::text = ANY ((ARRAY['EMBEDDING_TIMEOUT'::character varying, 'VECTOR_UNAVAILABLE'::character varying, 'RATE_LIMITED'::character varying, 'MANIFEST_MISMATCH'::character varying, 'FINGERPRINT_MISMATCH'::character varying, 'LEASE_EXPIRED'::character varying, 'CANCELLED'::character varying, 'INELIGIBLE_SNAPSHOT'::character varying, 'CLEANUP_FAILED'::character varying, 'GATE_UNAVAILABLE'::character varying, 'RETRY_EXHAUSTED'::character varying])::text[]))))", true], ["knowledge_publication_job", "knowledge_publication_job_fence_check", "CHECK ((fence >= 0))", true], ["knowledge_publication_job", "knowledge_publication_job_id_publication_id_key", "UNIQUE (id, publication_id)", true], ["knowledge_publication_job", "knowledge_publication_job_kind_check", "CHECK (((kind)::text = ANY ((ARRAY['INDEX'::character varying, 'CLEANUP'::character varying])::text[])))", true], ["knowledge_publication_job", "knowledge_publication_job_max_claims_check", "CHECK ((max_claims = 5))", true], ["knowledge_publication_job", "knowledge_publication_job_phase_check", "CHECK (((phase)::text = ANY ((ARRAY['VALIDATE'::character varying, 'EMBED'::character varying, 'INDEX'::character varying, 'VERIFY'::character varying, 'ACTIVATE'::character varying, 'CLEANUP'::character varying])::text[])))", true], ["knowledge_publication_job", "knowledge_publication_job_pkey", "PRIMARY KEY (id)", true], ["knowledge_publication_job", "knowledge_publication_job_previous_job_id_publication_id_fkey", "FOREIGN KEY (previous_job_id, publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id, publication_id)", true], ["knowledge_publication_job", "knowledge_publication_job_publication_id_fkey", "FOREIGN KEY (publication_id) REFERENCES __SCHEMA__.knowledge_publication(id)", true], ["knowledge_publication_job", "knowledge_publication_job_status_check", "CHECK (((status)::text = ANY ((ARRAY['QUEUED'::character varying, 'RUNNING'::character varying, 'RETRY_WAIT'::character varying, 'WAITING_GATE'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'CANCELLED'::character varying])::text[])))", true], ["knowledge_publication_job", "kp_coherent", "TRIGGER DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_job", "kp_current_run", "FOREIGN KEY (current_run_id, publication_id) REFERENCES __SCHEMA__.knowledge_publication_run(id, publication_id) DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_run", "knowledge_publication_run_expected_points_check", "CHECK (((expected_points >= 0) AND (expected_points <= 20)))", true], ["knowledge_publication_run", "knowledge_publication_run_fence_check", "CHECK ((fence > 0))", true], ["knowledge_publication_run", "knowledge_publication_run_id_publication_id_key", "UNIQUE (id, publication_id)", true], ["knowledge_publication_run", "knowledge_publication_run_job_id_fence_key", "UNIQUE (job_id, fence)", true], ["knowledge_publication_run", "knowledge_publication_run_job_id_publication_id_fkey", "FOREIGN KEY (job_id, publication_id) REFERENCES __SCHEMA__.knowledge_publication_job(id, publication_id) DEFERRABLE INITIALLY DEFERRED", true], ["knowledge_publication_run", "knowledge_publication_run_pkey", "PRIMARY KEY (id)", true], ["knowledge_publication_run", "knowledge_publication_run_publication_id_fkey", "FOREIGN KEY (publication_id) REFERENCES __SCHEMA__.knowledge_publication(id)", true], ["knowledge_publication_run", "knowledge_publication_run_receipt_hash_check", "CHECK (((receipt_hash)::text ~ '^[a-f0-9]{64}$'::text))", true], ["knowledge_publication_run", "knowledge_publication_run_status_check", "CHECK (((status)::text = ANY ((ARRAY['RUNNING'::character varying, 'VERIFIED'::character varying, 'SUCCEEDED'::character varying, 'FAILED'::character varying, 'EXPIRED'::character varying, 'CANCELLED'::character varying])::text[])))", true], ["knowledge_publication_run", "knowledge_publication_run_verified_points_check", "CHECK (((verified_points >= 0) AND (verified_points <= 20)))", true], ["knowledge_publication_run", "kp_coherent", "TRIGGER DEFERRABLE INITIALLY DEFERRED", true]]}$expected$::jsonb; owned_table record; b record; f record;
BEGIN
 IF expected IS NULL THEN RETURN 'Catalog contract unavailable'; END IF;
 SELECT jsonb_build_object(
'columns',(SELECT jsonb_agg(jsonb_build_array(c.relname,a.attname,format_type(a.atttypid,a.atttypmod),a.attnotnull,pg_get_expr(d.adbin,d.adrelid)) ORDER BY c.relname,a.attnum) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_attribute a ON a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event')),
'constraints',(SELECT jsonb_agg(jsonb_build_array(c.relname,x.conname,pg_get_constraintdef(x.oid,false),x.convalidated) ORDER BY c.relname,x.conname) FROM pg_constraint x JOIN pg_class c ON c.oid=x.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event')),
'indexes',(SELECT jsonb_agg(jsonb_build_array(k.relname,pg_get_indexdef(i.indexrelid),i.indisvalid,i.indisready) ORDER BY k.relname) FROM pg_index i JOIN pg_class c ON c.oid=i.indrelid JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_class k ON k.oid=i.indexrelid WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event')),
'triggers',(SELECT jsonb_agg(jsonb_build_array(c.relname,t.tgname,pg_get_triggerdef(t.oid,false),t.tgenabled) ORDER BY c.relname,t.tgname) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event') AND NOT t.tgisinternal),
'functions',(SELECT jsonb_agg(jsonb_build_array(p.proname,p.prosrc,p.prosecdef,p.provolatile,p.proparallel,p.proisstrict,p.proretset,p.proleakproof,l.lanname,p.proconfig,pg_get_function_identity_arguments(p.oid),pg_get_function_result(p.oid)) ORDER BY p.proname) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kp_canonical','kp_guard','kp_coherent'))
) INTO actual;
 IF actual IS DISTINCT FROM expected THEN RETURN 'Catalog drift'; END IF;
 FOR owned_table IN SELECT c.* FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event') LOOP
  IF owned_table.relkind<>'r' OR NOT owned_table.relrowsecurity OR owned_table.relforcerowsecurity OR owned_table.relowner<>(SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass) OR EXISTS(SELECT FROM pg_policy WHERE polrelid=owned_table.oid) THEN RETURN 'Owner/RLS/policy drift'; END IF;
  FOR b IN SELECT r.oid,r.rolsuper FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles browser WHERE browser.rolname IN ('anon','authenticated') AND pg_has_role(browser.oid,r.oid,'MEMBER')) LOOP
   IF b.rolsuper OR has_table_privilege(b.oid,owned_table.oid,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') OR has_any_column_privilege(b.oid,owned_table.oid,'SELECT,INSERT,UPDATE,REFERENCES') OR (current_setting('server_version_num')::int>=170000 AND has_table_privilege(b.oid,owned_table.oid,'MAINTAIN')) THEN RETURN 'Browser/parent privilege'; END IF;
  END LOOP;
  IF EXISTS(SELECT FROM aclexplode(coalesce(owned_table.relacl,acldefault('r',owned_table.relowner))) WHERE grantee=0) OR EXISTS(SELECT FROM pg_attribute attr CROSS JOIN LATERAL aclexplode(attr.attacl) acl WHERE attr.attrelid=owned_table.oid AND acl.grantee=0) THEN RETURN 'PUBLIC table/column privilege'; END IF;
 END LOOP;
 FOR f IN SELECT p.* FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kp_canonical','kp_guard','kp_coherent','kp_schema_problem') LOOP
  IF f.proowner<>(SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass) OR EXISTS(SELECT FROM aclexplode(coalesce(f.proacl,acldefault('f',f.proowner))) WHERE grantee=0) THEN RETURN 'Function owner/PUBLIC privilege'; END IF;
  FOR b IN SELECT r.oid FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles browser WHERE browser.rolname IN ('anon','authenticated') AND pg_has_role(browser.oid,r.oid,'MEMBER')) LOOP
   IF has_function_privilege(b.oid,f.oid,'EXECUTE') THEN RETURN 'Browser/parent function privilege'; END IF;
  END LOOP;
 END LOOP;
 RETURN NULL;
END
$publication_catalog$;
REVOKE ALL ON FUNCTION __SCHEMA__.kp_canonical(jsonb) FROM PUBLIC;
REVOKE ALL ON FUNCTION __SCHEMA__.kp_guard() FROM PUBLIC;
REVOKE ALL ON FUNCTION __SCHEMA__.kp_coherent() FROM PUBLIC;
REVOKE ALL ON FUNCTION __SCHEMA__.kp_schema_problem() FROM PUBLIC;
DO $function_privacy$ DECLARE f record; b record; BEGIN
FOR f IN SELECT p.oid::regprocedure AS identity FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname IN ('kp_canonical','kp_guard','kp_coherent','kp_schema_problem') LOOP
FOR b IN SELECT rolname FROM pg_roles WHERE rolname IN ('anon','authenticated') LOOP EXECUTE format('REVOKE ALL ON FUNCTION %s FROM %I',f.identity,b.rolname); END LOOP; END LOOP; END $function_privacy$;
DO $verify$ BEGIN IF __SCHEMA__.kp_schema_problem() IS NOT NULL THEN RAISE EXCEPTION 'Publication schema verification failed: %',__SCHEMA__.kp_schema_problem(); END IF; END $verify$;
COMMIT;
