-- MQTT-SOIL-001 C0-v1 PROPOSAL ONLY. NOT a migration or startup resource.
-- Entire proposed DDL is commented deliberately. Never strip guards and execute this file.
-- Implementation must generate/review a successor expansion+catalog on disposable PostgreSQL.
DO $$ BEGIN RAISE EXCEPTION 'MS_C0_PROPOSAL_NOT_EXECUTABLE'; END $$;

-- Required additive structure (app schema inventoried; public is a proposal/example only):
-- ALTER TABLE public.source_stream
--   ADD COLUMN data_basis varchar(32) NOT NULL DEFAULT 'UNSPECIFIED',
--   ADD CONSTRAINT ms_stream_basis_ck CHECK
--     (data_basis IN ('UNSPECIFIED','SYNTHETIC_TEST','UNVERIFIED_TELEMETRY'));
-- ALTER TABLE public.sensor_reading
--   ADD COLUMN data_basis varchar(32) NOT NULL DEFAULT 'UNSPECIFIED',
--   ADD CONSTRAINT ms_reading_basis_ck CHECK
--     (data_basis IN ('UNSPECIFIED','SYNTHETIC_TEST','UNVERIFIED_TELEMETRY'));

-- No new table/index/role/receipt/event ID. Keep sensor UNIQUE(zone_id,type),
-- source stream identity keys, IoTLab raw-ID uniqueness, all foreign keys and legacy reading uniqueness.
-- No data UPDATE/backfill: default means unknown acquisition basis, not reclassification.
-- No widening existing runtime grants/RLS/pooler behavior. Browser roles still have no direct DML path.

-- Required successor guards, specified normatively; implementation SQL is NOT supplied at C0:
-- 1) source stream data_basis is immutable from INSERT, even if never assigned.
--    INSERT non-UNSPECIFIED only adapter MQTT / configRef legacy-mqtt / node_id IS NULL.
-- 2) New sensor_reading data_basis non-UNSPECIFIED requires identity_version=1,
--    active MQTT topic stream, matches stream.data_basis exactly, assignment/sensor/type/unit consistent,
--    observed_unit equals Sensor.unit and assignment.expected_unit; retain base stale-route checks.
--    Identity0/non-MQTT readings require UNSPECIFIED. UNSPECIFIED allowed for historical/baseline writers.
--    reading UPDATE/DELETE still forbidden; preserve all original source_reading_guard checks.
-- 3) Sensor.unit UPDATE is forbidden whenever NEW.unit IS DISTINCT FROM OLD.unit;
--    no exception for zero readings. Existing type/Zone guards remain intact.
-- 4) Use additive ms_stream_basis_guard, ms_reading_basis_guard and ms_sensor_unit_guard.
--    Retain original source_identity_immutable/source_registry_guard/source_reading_guard bodies/constraints.
--    Never reformat archived SQL or change its pinned body hash. Successor catalog checks the additional guards.
--    Lock protocol and service revalidation are in CONTRACT D04. DB checks do not authenticate publisher.
-- 5) Successor SourceSchemaCheck/catalog must pin exact new bodies/constraints/triggers and recognize
--    pre-expansion and expanded compatible variants. Do not overwrite frozen IOT-004 catalog hashes.
--    Unrecognized mixed body/catalog is rejected before enabling the lane. No auto-DDL.

-- Migration operational requirements for the implementation packet:
-- explicit BEGIN; inventoried owner/schema/runtime role and exact base catalog precheck;
-- SET LOCAL lock_timeout='2s', statement_timeout='30s'; fail/rollback on mismatch;
-- additive columns/checks/guards; same-transaction postcheck; COMMIT only on expected exact result.
-- Constant defaults and large table rewrite/lock duration must be measured on disposable data,
-- not assumed zero cost. Emit separate read-only target inventory and postcheck SQL later.
-- OFF startup before expansion and ON startup after expansion plus image rollback must be tested.
-- No destructive down migration; keep columns/guards, histories and ZS receipts on image rollback.
