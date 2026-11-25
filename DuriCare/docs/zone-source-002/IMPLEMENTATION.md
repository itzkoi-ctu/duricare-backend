# ZONE-SOURCE-002 backend candidate

Implementation successor to the unchanged approved C0-v2 packet in `approved-c0/`.
Approval hash: `a426efbef55602d8420b1eb3dc60c2e001912426f13bc15fd5afd2f96689c885`.
Backend base: `d21a3d102996c511a56b0d39069da990b3c14d21`.
Shared docs remain revision `8a3115ee23976b13f48b54662ed18940917a8d4f`;
observing newer main does not approve a contract change.

## API and consumers

The five new routes and string-ID DTOs follow `approved-c0/API-PROPOSAL.md`.
New source operations are actor-private durable historical results. Save the exact
UUID/body before sending; after uncertainty read that receipt and refresh current
stream detail. A 404 can precede commit. Do not regenerate the UUID automatically.
Existing numeric-ID APIs keep their contracts. No frontend is implemented here.

The shared routing coordinator is enabled only with the new gate. It acquires
streams, providers, nodes, Zones, Sensors and mappings in deterministic order on
the primary JPA/JDBC transaction. Sensors use `FOR NO KEY UPDATE`; membership is
read in separate READ COMMITTED statements after waiting. New and legacy
assignment/binding/disable paths use this coordinator. MQTT conflict detection
spans every eligible legacy provider but permits legitimate independent channels.
The routing/binding service transactions have a ten-second timeout. The new
gate does not change telemetry writers, adapters, source selection, alerts or AI.

`ZS-AGE-1` uses the latest persisted receipt time for the exact identity-v1
Sensor/stream/assignment tuple. It separately reports that row's measurement
time and the maximum measurement time. Recent/old is an observational display,
never an online, hardware-authentication or ingestion-readiness claim. OWNER
responses omit actor/reason/topic/external expectation/global version/mapping.

## Configuration and startup

Default: `ZONE_SOURCE_ENABLED=false` (`zone-source.enabled`). OFF starts without
querying the new receipt schema. New storage is JDBC owned, so it has no JPA
entity and Hibernate cannot create it. Existing automatic-DDL/SQL-init guards
and global `ddl-auto: validate` remain unchanged.

ON requires all of:

- `SOURCE_IDENTITY_METADATA_ENABLED=true` using the existing property binding.
- `SOURCE_IDENTITY_SCOPED_WRITER_ENABLED=false` (the existing startup guard also
  rejects scoped activation).
- `FARM_VIS_ENABLED=true`.
- `SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT` between Hikari's supported
  minimum and 5000 milliseconds, explicitly verified at startup and request time.
- The existing source expansion and the exact new SQL/catalog/role binding.

These are release prerequisites, not instructions to enable a real environment.
The candidate never changes datasource roles, pool settings or runtime flags.
The normal datasource must stay on READ COMMITTED; unsupported pool visibility,
wrong catalog, missing privileges or source flags fail closed. Catalog rendering
pins transaction-local `search_path=pg_catalog` and restores the caller path.
No automatic schema repair, provider probe or business retry exists.

## Explicit migration and rollback gates

`src/main/resources/db/zone-source-expand.sql` is an inert operator template.
Inventory and review exact application schema and runtime role first. Render
`__APP_SCHEMA__` and `__RUNTIME_ROLE__` as allowlisted inventoried identifiers;
never use browser roles. The template deliberately fails with unresolved values.
It creates only the private receipt schema/table, two indexes, RLS SELECT/INSERT
policies and immutable UPDATE/DELETE/TRUNCATE guard, and amends the existing
assignment guard solely to permit close-only on a retired stream. It preserves
the original reading uniqueness and all acquisition/history data.

Before any real migration: verify the old source catalog, object ownership,
effective grants/default privileges, private-schema Data API exclusion, runtime
role, no duplicate logical Sensors, original UNIQUE(source,external_id), and
that no unknown receipt objects already exist. SQL uses bounded lock/statement
timeouts and a single transaction; no `IF NOT EXISTS` adoption of unknown state.
Only disposable execution is authorized in this task.

After a separately approved expansion, inspect the exact catalog with the
runtime connection, not only an owner SQL Editor session. `zone-source-catalog`
resources are the application readiness authority. Do not update their expected
content to accept unexplained drift. Check legacy writers/readers and close-only
retired behavior before enabling the new gate.

Rollback first disables the new gate and stops new setup commands through the
operator's reviewed deployment procedure. Retain receipt schema, all assignments,
readings, mappings and history. Returning to the prior code does not require
deleting the additive storage; old code does not map it. Closed retired rows are
valid preserved history. No destructive down migration, reopening of assignments,
receipt deletion, queue/progress reset or uniqueness switch is proposed. Confirm
the exact old image/catalog pairing separately before a real rollback.

## Limits

Disabling MQTT assignment is not a device/broker stop: legacy unsigned messages
may continue through the established fallback. IoTLab disable fences metadata
workers using mapping version/enabled checks, but metadata-OFF old writers do not
gain that guarantee. Mixed release writers and multiple poller JVMs require the
approved operational gate. No migration of uncertain historical identity is done.
UI/mobile acceptance, live ingestion, broker/firmware behavior and production
startup are separate evidence and must not be inferred from local JUnit results.

Fresh named tests, failed attempts, acceptance coverage, input bindings and the
full candidate patch are delivered in the task's verification report. The
approved packet remains unchanged even where acceptance is still NOT RUN.
