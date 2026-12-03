-- KIA-1 C0 PROPOSAL ONLY. NO EXECUTION AUTHORITY. NO AUTO-INITIALIZATION.
BEGIN;
DO $kia_proposal$ BEGIN
  RAISE EXCEPTION 'KIA_C0_PROPOSAL_NOT_EXECUTABLE';
END $kia_proposal$;
-- Successor must inventory app schema/runtime/owner, render identifiers,
-- finalize complete constraints/catalog and pass disposable migration tests.
CREATE SCHEMA duricare_import_ai;
REVOKE ALL ON SCHEMA duricare_import_ai FROM PUBLIC;
CREATE TABLE duricare_import_ai.operation_key (
  actor_id bigint NOT NULL, operation_id uuid NOT NULL,
  kind text NOT NULL CHECK(kind IN ('CREATE','CANCEL')),
  import_id uuid NOT NULL, target_operation_id uuid,
  request_sha256 bytea NOT NULL CHECK(octet_length(request_sha256)=32),
  minimal_receipt jsonb NOT NULL CHECK(jsonb_typeof(minimal_receipt)='object'
    AND octet_length(minimal_receipt::text)<=2048),
  created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  PRIMARY KEY(actor_id,operation_id),
  CHECK(substring(operation_id::text,15,1)='4'
    AND substring(operation_id::text,20,1) IN ('8','9','a','b'))
);
-- Immutable operation identity/no expiry or reuse; summary separate from content.
CREATE TABLE duricare_import_ai.job (
  actor_id bigint NOT NULL, operation_id uuid NOT NULL, import_id uuid NOT NULL,
  state text NOT NULL CHECK(state IN ('QUEUED','RUNNING','RETRY_WAIT','SUCCEEDED',
    'NO_SUGGESTIONS','FAILED','CANCEL_REQUESTED','CANCELLED_BEFORE_DISPATCH',
    'CANCELLED_AFTER_DISPATCH','OUTCOME_UNKNOWN','EXPIRED','STALE')),
  version bigint NOT NULL DEFAULT 0 CHECK(version>=0),
  extraction_hash bytea NOT NULL CHECK(octet_length(extraction_hash)=32),
  block_map_hash bytea NOT NULL CHECK(octet_length(block_map_hash)=32),
  selection_hash bytea NOT NULL CHECK(octet_length(selection_hash)=32),
  binding jsonb NOT NULL CHECK(octet_length(binding::text)<=8192),
  -- binding holds actor/creating-role, consent/model/prompt/schema/budget pins.
  -- jti SHA/exp, if captured, are separate audit-only fields below, NOT eligibility.
  -- No bearer token or original document.
  creating_jti_sha256 bytea CHECK(creating_jti_sha256 IS NULL OR octet_length(creating_jti_sha256)=32),
  creating_access_expires_at timestamptz,
  accepted_at timestamptz NOT NULL, deadline_at timestamptz NOT NULL,
  content_expires_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
  attempts integer NOT NULL DEFAULT 0 CHECK(attempts BETWEEN 0 AND 3),
  reserved_usd numeric(9,6) NOT NULL CHECK(reserved_usd BETWEEN 0 AND 0.075),
  result_hash bytea CHECK(result_hash IS NULL OR octet_length(result_hash)=32),
  safe_reason varchar(80), summary jsonb CHECK(octet_length(summary::text)<=8192),
  PRIMARY KEY(actor_id,operation_id),
  FOREIGN KEY(actor_id,operation_id) REFERENCES duricare_import_ai.operation_key
    (actor_id,operation_id) ON DELETE RESTRICT,
  CHECK(deadline_at>accepted_at AND deadline_at<=accepted_at+interval '300 seconds'
    AND deadline_at<=content_expires_at)
);
CREATE UNIQUE INDEX kia_actor_active ON duricare_import_ai.job(actor_id)
  WHERE state IN ('QUEUED','RUNNING','RETRY_WAIT','CANCEL_REQUESTED','OUTCOME_UNKNOWN');
CREATE TABLE duricare_import_ai.content (
  actor_id bigint NOT NULL, operation_id uuid NOT NULL,
  selected_input jsonb CHECK(octet_length(selected_input::text)<=65536),
  validated_result jsonb CHECK(octet_length(validated_result::text)<=262144),
  expires_at timestamptz NOT NULL, scrubbed_at timestamptz,
  PRIMARY KEY(actor_id,operation_id),
  FOREIGN KEY(actor_id,operation_id) REFERENCES duricare_import_ai.job
    (actor_id,operation_id) ON DELETE RESTRICT
);
CREATE TABLE duricare_import_ai.attempt (
  actor_id bigint NOT NULL, operation_id uuid NOT NULL,
  ordinal integer NOT NULL CHECK(ordinal BETWEEN 1 AND 3), epoch bigint NOT NULL CHECK(epoch>0),
  state text NOT NULL CHECK(state IN ('RESERVED','DISPATCHED','COMPLETED','REJECTED','UNKNOWN')),
  reserved_at timestamptz NOT NULL, completed_at timestamptz,
  usage jsonb CHECK(octet_length(usage::text)<=2048),
  PRIMARY KEY(actor_id,operation_id,ordinal),
  FOREIGN KEY(actor_id,operation_id) REFERENCES duricare_import_ai.job
    (actor_id,operation_id) ON DELETE RESTRICT
);
CREATE TABLE duricare_import_ai.actor_gate (
  actor_id bigint PRIMARY KEY, active_operation uuid
);
CREATE TABLE duricare_import_ai.provider_slot (
  id integer PRIMARY KEY CHECK(id=1), actor_id bigint, operation_id uuid,
  epoch bigint NOT NULL DEFAULT 0 CHECK(epoch>=0),
  quarantined boolean NOT NULL DEFAULT false,
  CHECK((actor_id IS NULL)=(operation_id IS NULL))
);
INSERT INTO duricare_import_ai.provider_slot(id) VALUES(1);
CREATE TABLE duricare_import_ai.budget (
  scope text NOT NULL CHECK(scope IN ('FEATURE_DAY','ACTOR_DAY','PREVIEW')),
  scope_key varchar(150) NOT NULL, jobs integer NOT NULL CHECK(jobs>=0),
  reserved_usd numeric(12,6) NOT NULL CHECK(reserved_usd>=0),
  PRIMARY KEY(scope,scope_key)
);
CREATE INDEX kia_due_job ON duricare_import_ai.job(state,accepted_at,actor_id,operation_id);
CREATE INDEX kia_content_expiry ON duricare_import_ai.content(expires_at);
-- IMPLEMENTATION SUCCESSOR REQUIREMENTS (not falsely claimed implemented SQL):
-- Enable RLS on ALL seven tables, revoke all effective PUBLIC/browser table,
-- column/function/default grants; private schema not Data API exposed.
-- KIA-ROLE-1: existing primary DataSource, explicit PRIVILEGED_COMPAT_V1.
-- Backend may be same postgres as owner with BYPASSRLS/CREATEDB/CREATEROLE;
-- RLS is NOT runtime tenant isolation. App ownership checks remain mandatory.
-- No new credentials/pool/SET ROLE/ALTER ROLE/role creation/membership grants.
-- Feature emits no DDL at runtime; role may technically have DDL privileges.
-- RLS ENABLE on new tables, zero browser policies/grants; verify inherited ACL.
-- Exact profile/evidence property required before ON; see ROLE-CONNECTION-PROFILE.
-- Minimal key immutable guard, job state/attempt/epoch guards, policy-version
-- budget range checks, cascade-free retention, exact read/write/cleanup grants
-- and immutable function catalog required in reviewed explicit migration.
-- Tombstones do not FK preview/user: do not retain deleted previews/accounts.
-- No raw response table, no FK modifying existing import/document/revision.
-- Existing import session/version/TTL and origin/publication tables unchanged.
ROLLBACK;
