-- C0 PROPOSED SHAPE/GUARDS ONLY. NOT A RELEASE MIGRATION. NOT EXECUTED.
-- PostgreSQL17. __SCHEMA__ must be a verified existing lowercase identifier.
-- No auto substitution/execution. No alterations to existing catalog functions.
-- Post-C0 deliverable must bind exact catalog/pre/postcheck after disposable tests.
BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='30s';
SET LOCAL idle_in_transaction_session_timeout='30s';
SET LOCAL transaction_timeout='120s';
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
ROLLBACK;
