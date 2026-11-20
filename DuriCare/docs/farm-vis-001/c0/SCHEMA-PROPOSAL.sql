-- FARM-VIS-001 C0 SQL PROPOSAL. NOT APPROVED/NOT EXECUTED.
-- This file is deliberately NOT a runnable migration. Remove the unconditional
-- stop only in a separately reviewed A implementation artifact after C0 approval.
BEGIN;
DO $$ BEGIN RAISE EXCEPTION 'FARM_VIS_C0_PROPOSAL_NOT_EXECUTABLE'; END $$;

-- Assumes operator-verified schema/search_path and existing farm/app_user BIGINT
-- PKs; never infer live target, role or ownership from names. No new PostgreSQL
-- extensions, roles, provider calls, legacy identity updates or unique-key switch.
-- JDBC owned, not scanned by JPA and not wired into schema.sql / SQL init.

CREATE TABLE farm_visual_layout (
 farm_id bigint PRIMARY KEY REFERENCES farm(id) ON DELETE CASCADE,
 version bigint NOT NULL CHECK(version > 0),
 items jsonb NOT NULL,
 updated_at timestamptz NOT NULL,
 updated_by bigint NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
 last_operation_id uuid NOT NULL,
 CONSTRAINT fv_head_items_bound CHECK (
   CASE WHEN jsonb_typeof(items)='array'
     THEN jsonb_array_length(items)<=200 AND octet_length(items::text)<=65536
     ELSE false END),
 CONSTRAINT fv_head_farm_version UNIQUE(farm_id,version)
);

CREATE TABLE farm_visual_layout_operation (
 farm_id bigint NOT NULL REFERENCES farm_visual_layout(farm_id) ON DELETE CASCADE,
 operation_id uuid NOT NULL,
 actor_id bigint NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
 request_sha256 varchar(64) NOT NULL CHECK(request_sha256 ~ '^[0-9a-f]{64}$'),
 applied_version bigint NOT NULL CHECK(applied_version > 0),
 applied_at timestamptz NOT NULL,
 applied_items jsonb NOT NULL,
 CONSTRAINT fv_operation_pk PRIMARY KEY(farm_id,operation_id),
 CONSTRAINT fv_operation_version_unique UNIQUE(farm_id,applied_version),
 CONSTRAINT fv_operation_items_bound CHECK (
   CASE WHEN jsonb_typeof(applied_items)='array'
     THEN jsonb_array_length(applied_items)<=200 AND octet_length(applied_items::text)<=65536
     ELSE false END)
);

-- In A: add deferred FK (farm_id,last_operation_id) from head to operation PK;
-- INITIALLY DEFERRED so the atomic head+receipt pair can be created in one tx.
-- Receipt history deliberately has no FK to the *current* head version: prior
-- receipts remain valid after later saves. No FK/cascade to Zone/Sensor/Reading.
ALTER TABLE farm_visual_layout ADD CONSTRAINT fv_head_receipt_fk
 FOREIGN KEY(farm_id,last_operation_id)
 REFERENCES farm_visual_layout_operation(farm_id,operation_id)
 DEFERRABLE INITIALLY DEFERRED;

-- A must add a schema-local IMMUTABLE strict item validator used by both CHECKs:
-- exact keys zoneId,x,y,width,height,zIndex; JSON numeric integral values only;
-- positive BIGINT zoneId, no duplicate zoneId; finite bounded grid; x+w/y+h<=10000.
-- It must reject booleans/null/string numerics/unknown keys and handle non-arrays
-- without cast exceptions. Do not install a partial guard as complete readiness.
-- No live membership assertion belongs in an IMMUTABLE CHECK: membership is
-- checked/locked in service transaction, reads always scope current references.
-- New function bodies will be pinned in the A catalog/check fixtures; this C0
-- records required semantics, not an already tested implementation.

-- A must add head/receipt consistency and receipt mutation guards:
-- 1. deferred consistency at commit: head points to matching actor/time/items/
--    applied_version; initial version1, subsequent version exactly old+1;
--    check old < 9223372036854775807 BEFORE adding (no overflow/reset/wrap);
--    each new operation matches that version and is inserted in the same tx;
--    no extra/orphan receipts can be inserted after head advances.
-- 2. receipt UPDATE/DELETE forbidden except ordinary owning-Farm deletion cascade;
--    distinguish real FK cascade from ad-hoc direct delete. Never permit a general
--    client/session GUC to disable a guard. Tests must cover forged bypass attempts.
-- 3. no head DELETE/reset to version0 while owning Farm exists; normal Farm deletion
--    retains legacy semantics. BIGINT has only its technical signed range,
--    not a lifetime save quota. Exact replay is checked before version exhaustion.
-- These triggers/functions are planned SQL, NOT installed or verified at C0.

ALTER TABLE farm_visual_layout ENABLE ROW LEVEL SECURITY;
ALTER TABLE farm_visual_layout_operation ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON farm_visual_layout,farm_visual_layout_operation FROM PUBLIC;
-- A reviewed migration revokes anon/authenticated TABLE and COLUMN grants if those
-- roles exist; also revoke function EXECUTE for browser/PUBLIC on private helpers.
-- No permissive browser policies. Verify effective inherited privileges and owners.
-- Use existing approved backend role/ownership profile; do not silently switch
-- runtime roles, grant BYPASSRLS, CREATE, broad default privileges or credential access.
-- No identity sequence needed: Farm ID, UUID operation key and BIGINT version.
-- No receipt-count limit or TTL/cleanup. PK/unique indexes cover current lookup,
-- operation recovery and growing version history; operators track storage/index
-- growth. Per-head/receipt JSON bounds do not cap total Farm storage. No GIN/items
-- or reading index justified. No base-table rewrite/backfill. Wire versions are
-- canonical decimal JSON strings; internal database versions stay BIGINT.

ROLLBACK; -- even illustrative proposal ends without a schema commit
