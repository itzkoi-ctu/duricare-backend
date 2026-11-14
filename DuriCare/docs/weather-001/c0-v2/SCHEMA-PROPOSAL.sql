-- WEATHER-001 C0-v2 / D03,D04,D05,D06,D08. PROPOSAL ONLY, NOT A MIGRATION.
-- No SQL in this packet has been executed or parser/integration tested.
-- Schema public is illustrative: implementation must resolve and pin the actual
-- approved application schema, owner and runtime roles, never use search_path.
-- Missing catalog/role/topology facts are release gates, not IF NOT EXISTS bypasses.
-- After C0 approval: generate expansion/precheck/postcheck from reviewed source,
-- test disposable PostgreSQL, then separately approve an exact real target.

ALTER TABLE public.farm ADD COLUMN weather_location_revision bigint NOT NULL DEFAULT 1
    CHECK (weather_location_revision > 0);

CREATE FUNCTION public.wx_farm_revision_guard() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.weather_location_revision <> 1 THEN
            RAISE EXCEPTION 'wx_location_revision_invalid';
        END IF;
    ELSE
        IF NEW.weather_location_revision IS DISTINCT FROM OLD.weather_location_revision THEN
            RAISE EXCEPTION 'wx_location_revision_read_only';
        END IF;
        IF NEW.latitude IS DISTINCT FROM OLD.latitude OR NEW.longitude IS DISTINCT FROM OLD.longitude THEN
            IF OLD.weather_location_revision = 9223372036854775807 THEN
                RAISE EXCEPTION 'wx_location_revision_exhausted';
            END IF;
            NEW.weather_location_revision := OLD.weather_location_revision + 1;
        END IF;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER wx_farm_revision_guard BEFORE INSERT OR UPDATE ON public.farm
    FOR EACH ROW EXECUTE FUNCTION public.wx_farm_revision_guard();

CREATE TABLE public.wx_location_version (
    id uuid PRIMARY KEY,
    farm_id bigint NOT NULL CHECK (farm_id > 0),
    location_revision bigint NOT NULL CHECK (location_revision > 0),
    latitude double precision NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude double precision NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    coordinate_sha256 text NOT NULL CHECK (coordinate_sha256 ~ '^[0-9a-f]{64}$'),
    request_timezone text NOT NULL CHECK (request_timezone = 'UTC'),
    enrolled boolean NOT NULL DEFAULT false,
    enrollment_version bigint NOT NULL DEFAULT 1 CHECK (enrollment_version > 0),
    created_at timestamptz NOT NULL,
    UNIQUE (farm_id, location_revision),
    UNIQUE (id, farm_id, location_revision)
);
-- Only enrollment fields mutable; identity immutable via runtime privileges.
-- No FK to farm: do not add a new restriction/cascade to existing Farm deletion.
-- All access joins an existing authorized farm. No ID reuse is permitted.

CREATE TABLE public.wx_job (
    id uuid PRIMARY KEY,
    location_id uuid NOT NULL REFERENCES public.wx_location_version(id),
    dataset_key text NOT NULL CHECK (dataset_key IN ('OPEN_METEO_FORECAST_V1','OPEN_METEO_ERA5_V1')),
    job_type text NOT NULL CHECK (job_type IN ('POLL','RECONCILE','BACKFILL')),
    dedup_key text NOT NULL UNIQUE,
    requested_by bigint,
    request_sha256 text NOT NULL CHECK (request_sha256 ~ '^[0-9a-f]{64}$'),
    from_time timestamptz NOT NULL,
    to_time timestamptz NOT NULL CHECK (to_time > from_time),
    next_chunk integer NOT NULL DEFAULT 0 CHECK (next_chunk BETWEEN 0 AND 13),
    chunk_count integer NOT NULL CHECK (chunk_count BETWEEN 1 AND 13),
    state text NOT NULL CHECK (state IN ('QUEUED','RUNNING','SUCCEEDED','PARTIAL','FAILED','CANCELLED')),
    version bigint NOT NULL DEFAULT 1 CHECK (version > 0),
    fence_epoch bigint NOT NULL DEFAULT 0 CHECK (fence_epoch >= 0),
    lease_owner uuid,
    lease_until timestamptz,
    next_attempt_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    started_at timestamptz,
    finished_at timestamptz,
    safe_error_code varchar(64),
    CHECK ((lease_owner IS NULL) = (lease_until IS NULL)),
    UNIQUE (id, location_id)
);
CREATE INDEX wx_job_claim ON public.wx_job (next_attempt_at, created_at, id)
    WHERE state IN ('QUEUED','PARTIAL');
CREATE INDEX wx_job_location ON public.wx_job (location_id, created_at DESC, id);

CREATE TABLE public.wx_attempt (
    id uuid PRIMARY KEY,
    job_id uuid NOT NULL REFERENCES public.wx_job(id),
    chunk_index integer NOT NULL CHECK (chunk_index BETWEEN 0 AND 12),
    attempt_no integer NOT NULL CHECK (attempt_no BETWEEN 1 AND 3),
    fence_epoch bigint NOT NULL CHECK (fence_epoch > 0),
    reserved_at timestamptz NOT NULL,
    started_at timestamptz,
    finished_at timestamptz,
    safe_error_code varchar(64),
    http_status integer CHECK (http_status BETWEEN 100 AND 599),
    response_bytes integer CHECK (response_bytes BETWEEN 0 AND 2097152),
    outcome text NOT NULL CHECK (outcome IN ('RESERVED','RECEIVED','FAILED','DISCARDED','PARTIAL','ACCEPTED')),
    UNIQUE (job_id, chunk_index, attempt_no),
    UNIQUE (id, job_id, chunk_index)
);
CREATE INDEX wx_attempt_budget ON public.wx_attempt (reserved_at);
-- Reservation committed before HTTP, includes failed/unused reservations; no refund.

CREATE TABLE public.wx_capture (
    id uuid PRIMARY KEY,
    location_id uuid NOT NULL REFERENCES public.wx_location_version(id),
    job_id uuid NOT NULL,
    chunk_index integer NOT NULL,
    attempt_id uuid NOT NULL,
    provider text NOT NULL CHECK (provider = 'OPEN_METEO'),
    dataset_key text NOT NULL CHECK (dataset_key IN ('OPEN_METEO_FORECAST_V1','OPEN_METEO_ERA5_V1')),
    kind text NOT NULL CHECK (kind IN ('CURRENT_MODEL','FORECAST','HISTORICAL_FORECAST','REANALYSIS')),
    requested_model text NOT NULL,
    returned_model text,
    provider_issued_at timestamptz,
    request_started_at timestamptz NOT NULL,
    fetched_at timestamptz NOT NULL CHECK (fetched_at >= request_started_at),
    from_time timestamptz NOT NULL,
    to_time timestamptz NOT NULL CHECK (to_time >= from_time),
    request_start_date date,
    request_end_date_inclusive date,
    grid_latitude double precision CHECK (grid_latitude BETWEEN -90 AND 90),
    grid_longitude double precision CHECK (grid_longitude BETWEEN -180 AND 180),
    grid_elevation double precision CHECK (grid_elevation > '-Infinity'::float8 AND grid_elevation < 'Infinity'::float8),
    returned_timezone text,
    returned_utc_offset_seconds integer CHECK (returned_utc_offset_seconds BETWEEN -64800 AND 64800),
    adapter_version text NOT NULL CHECK (adapter_version = 'WX-ADAPTER-1'),
    request_sha256 text NOT NULL CHECK (request_sha256 ~ '^[0-9a-f]{64}$'),
    payload_sha256 text NOT NULL CHECK (payload_sha256 ~ '^[0-9a-f]{64}$'),
    content_sha256 text NOT NULL CHECK (content_sha256 ~ '^[0-9a-f]{64}$'),
    quality text NOT NULL CHECK (quality IN ('COMPLETE','PARTIAL')),
    FOREIGN KEY (attempt_id, job_id, chunk_index) REFERENCES public.wx_attempt(id, job_id, chunk_index),
    FOREIGN KEY (job_id, location_id) REFERENCES public.wx_job(id, location_id),
    UNIQUE (job_id, chunk_index, attempt_id, kind),
    UNIQUE (id, location_id, kind, dataset_key),
    CHECK ((dataset_key = 'OPEN_METEO_ERA5_V1' AND kind = 'REANALYSIS' AND requested_model = 'era5')
        OR (dataset_key = 'OPEN_METEO_FORECAST_V1' AND kind <> 'REANALYSIS' AND requested_model = 'best_match')),
    CHECK ((dataset_key = 'OPEN_METEO_ERA5_V1'
            AND request_start_date IS NOT NULL AND request_end_date_inclusive IS NOT NULL
            AND from_time = (request_start_date::timestamp AT TIME ZONE 'UTC')
            AND to_time = (request_end_date_inclusive::timestamp AT TIME ZONE 'UTC')
            AND request_end_date_inclusive - request_start_date BETWEEN 1 AND 7)
        OR (dataset_key = 'OPEN_METEO_FORECAST_V1'
            AND request_start_date IS NULL AND request_end_date_inclusive IS NULL))
);
CREATE INDEX wx_capture_lookup ON public.wx_capture
    (location_id, kind, dataset_key, fetched_at DESC, id DESC);

CREATE TABLE public.wx_value_revision (
    id uuid PRIMARY KEY,
    location_id uuid NOT NULL REFERENCES public.wx_location_version(id),
    kind text NOT NULL CHECK (kind IN ('CURRENT_MODEL','FORECAST','HISTORICAL_FORECAST','REANALYSIS')),
    dataset_key text NOT NULL CHECK (dataset_key IN ('OPEN_METEO_FORECAST_V1','OPEN_METEO_ERA5_V1')),
    variable text NOT NULL CHECK (variable IN ('temperature_2m','relative_humidity_2m','weather_code','precipitation')),
    unit text NOT NULL,
    time_support text NOT NULL CHECK (time_support IN ('INSTANT','PRECEDING_HOUR')),
    interval_start timestamptz NOT NULL,
    interval_end timestamptz NOT NULL,
    status text NOT NULL CHECK (status IN ('PRESENT','MISSING')),
    value numeric,
    content_sha256 text NOT NULL CHECK (content_sha256 ~ '^[0-9a-f]{64}$'),
    CHECK ((status = 'MISSING' AND value IS NULL) OR
        (status = 'PRESENT' AND value IS NOT NULL AND value > '-Infinity'::numeric AND value < 'Infinity'::numeric)),
    CHECK (value IS NULL OR (abs(value) < 1000000000000 AND scale(value) <= 12)),
    CHECK ((dataset_key = 'OPEN_METEO_ERA5_V1' AND kind = 'REANALYSIS')
        OR (dataset_key = 'OPEN_METEO_FORECAST_V1' AND kind <> 'REANALYSIS')),
    CHECK ((variable = 'precipitation' AND unit = 'mm' AND time_support = 'PRECEDING_HOUR'
            AND interval_end = interval_start + interval '1 hour' AND (value IS NULL OR value >= 0))
        OR (variable = 'temperature_2m' AND unit = 'celsius' AND time_support = 'INSTANT' AND interval_end = interval_start)
        OR (variable = 'relative_humidity_2m' AND unit = 'percent' AND time_support = 'INSTANT'
            AND interval_end = interval_start AND (value IS NULL OR value BETWEEN 0 AND 100))
        OR (variable = 'weather_code' AND unit = 'wmo_code' AND time_support = 'INSTANT'
            AND interval_end = interval_start AND (value IS NULL OR (value = trunc(value) AND value BETWEEN 0 AND 99)))),
    UNIQUE (location_id, kind, dataset_key, variable, interval_start, interval_end, content_sha256),
    UNIQUE (id, location_id, kind, dataset_key),
    UNIQUE (id, location_id, kind, dataset_key, variable, interval_start, interval_end)
);
CREATE INDEX wx_value_range ON public.wx_value_revision
    (location_id, kind, dataset_key, variable, interval_end, id);

CREATE TABLE public.wx_capture_value (
    capture_id uuid NOT NULL,
    value_id uuid NOT NULL,
    location_id uuid NOT NULL,
    kind text NOT NULL,
    dataset_key text NOT NULL,
    variable text NOT NULL,
    interval_start timestamptz NOT NULL,
    interval_end timestamptz NOT NULL,
    PRIMARY KEY (capture_id, value_id),
    UNIQUE (capture_id, variable, interval_start, interval_end),
    FOREIGN KEY (capture_id, location_id, kind, dataset_key)
        REFERENCES public.wx_capture(id, location_id, kind, dataset_key),
    FOREIGN KEY (value_id, location_id, kind, dataset_key, variable, interval_start, interval_end)
        REFERENCES public.wx_value_revision(id, location_id, kind, dataset_key, variable, interval_start, interval_end)
);
CREATE INDEX wx_capture_value_reverse ON public.wx_capture_value (value_id, capture_id);

CREATE TABLE public.wx_evidence_receipt (
    id uuid PRIMARY KEY,
    location_id uuid NOT NULL REFERENCES public.wx_location_version(id),
    actor_ref varchar(128) NOT NULL CHECK (actor_ref ~ '^(USER|SYSTEM_FARM):[1-9][0-9]*$'),
    idempotency_key uuid NOT NULL,
    request_sha256 text NOT NULL CHECK (request_sha256 ~ '^[0-9a-f]{64}$'),
    receipt_sha256 text NOT NULL CHECK (receipt_sha256 ~ '^[0-9a-f]{64}$'),
    known_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    algorithm_version text NOT NULL CHECK (algorithm_version = 'WX-SUM-1'),
    receipt jsonb NOT NULL CHECK (jsonb_typeof(receipt) = 'object' AND octet_length(receipt::text) <= 262144),
    UNIQUE (actor_ref, idempotency_key)
);
CREATE INDEX wx_receipt_location ON public.wx_evidence_receipt (location_id, created_at DESC, id);
-- Receipt JSON includes exact selected capture/value IDs+hashes; writer validates
-- all IDs belong to location and reads them in the receipt transaction snapshot.

CREATE TABLE public.wx_worker_slot (
    id smallint PRIMARY KEY CHECK (id BETWEEN 0 AND 4),
    lease_owner uuid,
    lease_until timestamptz,
    fence_epoch bigint NOT NULL DEFAULT 0 CHECK (fence_epoch >= 0),
    CHECK ((lease_owner IS NULL) = (lease_until IS NULL)),
    CHECK (id <> 0 OR (lease_owner IS NULL AND lease_until IS NULL))
);
-- Seed rows0..4 in generated expansion. Row0 serializes admission/enrollment and
-- counts durable request reservations for10/min +200/UTC day; rows1..4 lease slots.
-- Runtime cannot insert/delete these rows or rewind fences. Lock control before
-- slot/job/farm in a fixed order; external HTTP never owns any of these locks.

CREATE TABLE public.wx_evidence_use (
    id uuid PRIMARY KEY,
    receipt_id uuid NOT NULL REFERENCES public.wx_evidence_receipt(id),
    target_kind text NOT NULL CHECK (target_kind IN ('ALERT','CHAT_MESSAGE')),
    target_id text NOT NULL CHECK (length(target_id) BETWEEN 1 AND 128),
    use_status text NOT NULL CHECK (use_status = 'PROVIDED_TO_MODEL'),
    created_at timestamptz NOT NULL,
    UNIQUE (receipt_id, target_kind, target_id)
);
-- Existing target entity key types/table names must be bound by implementation's
-- post-Gate-B save hooks; no guessed FK/cascade into legacy alert/chat tables.

-- F2: bounded, transient materialized result selection, never a commit watermark.
CREATE TABLE public.wx_query_snapshot (
    id uuid PRIMARY KEY,
    actor_ref varchar(128) NOT NULL CHECK (actor_ref ~ '^USER:[1-9][0-9]*$'),
    farm_id bigint NOT NULL CHECK (farm_id > 0),
    location_id uuid NOT NULL,
    location_revision bigint NOT NULL CHECK (location_revision > 0),
    query_type text NOT NULL CHECK (query_type IN ('HISTORY','FORECAST')),
    filter_sha256 text NOT NULL CHECK (filter_sha256 ~ '^[0-9a-f]{64}$'),
    selection_sha256 text NOT NULL CHECK (selection_sha256 ~ '^[0-9a-f]{64}$'),
    known_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL CHECK (expires_at = created_at + interval '24 hours'),
    result_count integer NOT NULL CHECK (result_count BETWEEN 0 AND 3000),
    selection jsonb NOT NULL CHECK (jsonb_typeof(selection) = 'array'
        AND jsonb_array_length(selection) = result_count
        AND octet_length(selection::text) <= 524288),
    FOREIGN KEY (location_id, farm_id, location_revision)
        REFERENCES public.wx_location_version(id, farm_id, location_revision)
);
CREATE INDEX wx_query_snapshot_expiry ON public.wx_query_snapshot (expires_at, id);
CREATE INDEX wx_query_snapshot_actor ON public.wx_query_snapshot (actor_ref, id);
CREATE INDEX wx_query_snapshot_farm ON public.wx_query_snapshot (farm_id, id);
-- HISTORY selection entries: {captureId,valueId}; FORECAST: {captureId}.
-- Array order is fixed. Validate exact JSON shape, unique logical slots/captures,
-- all references/scopes and full selection hash in the writer. No live reselect.
-- IDs refer to permanently immutable retained acquisition rows; receipt JSON
-- carries its own IDs/hashes and never depends on this ephemeral table.
-- Admission under control row0: READ COMMITTED; lock then count physical rows
-- in a subsequent statement, caps5/actor,20/farm,100 total. One INSERT...SELECT
-- materializes its statement-MVCC selected IDs before page1. >3000 / >512KiB abort;
-- never persist a truncated prefix. Lock timeout250ms/statement timeout2s.

-- Generated migration must CREATE + REVOKE + narrowly GRANT in one transaction.
-- Function owner must be separately pinned, never the runtime role or PUBLIC.
CREATE FUNCTION public.wx_expire_query_snapshots() RETURNS bigint
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    removed bigint;
BEGIN
    PERFORM 1 FROM public.wx_worker_slot WHERE id = 0 FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'wx_control_missing'; END IF;
    WITH expired AS (
        SELECT id FROM public.wx_query_snapshot
        WHERE expires_at <= statement_timestamp()
        ORDER BY expires_at, id LIMIT 10 FOR UPDATE SKIP LOCKED
    )
    DELETE FROM public.wx_query_snapshot q USING expired e WHERE q.id = e.id;
    GET DIAGNOSTICS removed = ROW_COUNT;
    RETURN removed;
END;
$$;
REVOKE ALL ON FUNCTION public.wx_expire_query_snapshots() FROM PUBLIC;
-- Runtime gets SELECT/INSERT wx_query_snapshot and only EXECUTE this function;
-- no direct UPDATE/DELETE/TRUNCATE. Never delete other weather/audit/receipt rows.
-- Cleanup <=10/call, once/minute/replica while history ON + first-page admission.
-- Current counts include expired unswept rows; never evict an unexpired snapshot.

-- Privilege proposal (role names unresolved: do not execute generic GRANTs):
-- runtime: SELECT immutable tables, INSERT through fenced writer/receipt/use path;
-- no UPDATE/DELETE/TRUNCATE capture/value/membership/receipt/use; location UPDATE
-- only enrollment/enrollment_version. Job/attempt/slot updates only via bounded
-- guarded statements or reviewed SECURITY DEFINER functions with fixed search_path.
-- Migration owner separated; runtime must not own schema/tables/functions, have
-- SUPERUSER/BYPASSRLS/CREATE, or DDL inheritance. Revoke PUBLIC function EXECUTE;
-- farm trigger privileges and existing Farm writer compatibility must be tested.
-- Startup guard pins exact columns/types/defaults/checks/keys/index predicates,
-- trigger function source/body, role ownership/ACL and immutable-table protection.
-- Do not replace expected source with pg_get_functiondef output from a drifted DB.
-- LF/CRLF normalize source to LF before generation; pin body bytes before install;
-- test the installed catalog across supported PostgreSQL versions, reject mismatch.
-- Rollback: disable workers/reader and roll back image; retain additive schema and
-- all weather/Farm revision history. No DROP/revision rewind/purge in this packet.
