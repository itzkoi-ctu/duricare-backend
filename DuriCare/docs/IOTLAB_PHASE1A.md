# IoT Lab Phase 1A — SAVE-ONLY

IoT Lab measurements originate from a rice field in Vinh Long. They are technical integration data, never evidence for DuriCare durian advice. Phase 1B (zone profiles and agricultural context) is deliberately absent.

## Configuration

The application remains disabled by default. Required environment variable names when enabled:

- `IOTLAB_AUTH_URL`: complete token endpoint URL.
- `IOTLAB_API_URL`: API base URL, without query parameters or credentials.
- `IOTLAB_USERNAME`
- `IOTLAB_PASSWORD`
- `IOTLAB_CLIENT_ID`: defaults to `iotlab`.

Optional variables and defaults:

| Variable | Default |
|---|---|
| `IOTLAB_ENABLED` | `false` |
| `IOTLAB_POLL_INTERVAL_MS` | `300000` |
| `IOTLAB_BACKFILL_DAYS` | `3` |
| `IOTLAB_OVERLAP_MINUTES` | `40` |
| `IOTLAB_PAGE_SIZE` | `90` |
| `IOTLAB_MAX_PAGES_PER_RUN` | `50` |
| `IOTLAB_EVALUATE_ALERTS` | `false`, ignored with a warning when true |
| `IOTLAB_CONNECT_TIMEOUT` | `10s` |
| `IOTLAB_REQUEST_TIMEOUT` | `30s` |

Page size is limited to 1–90 because 90 is the verified working size; no larger remote maximum is assumed. Backfills accept 1–30 days, overlap 0–1440 minutes, maximum pages 1–1000, and timeouts greater than zero and at most two minutes. URLs must be absolute HTTP(S) without userinfo, query, or fragment. HTTP is supported exactly as configured and emits a sanitized startup warning. Redirects are disabled to avoid forwarding credentials to another endpoint.

Credentials live only in environment configuration. Do not place secrets in URLs, requests to the ADMIN API, examples, or source control. Hibernate's INFO connection banner is suppressed because an existing JDBC URL may contain credentials.

## ADMIN API

Every `/api/admin/iotlab/**` route requires a DuriCare ADMIN bearer token. OWNER receives 403; anonymous receives 401. Responses are DTOs and never serialize configuration or JPA entities.

| Method | Route | Behavior |
|---|---|---|
| GET | `/api/admin/iotlab/mappings` | All mappings and their safe diagnostics |
| PUT | `/api/admin/iotlab/mappings` | Create if `id` is omitted; update the supplied `id` otherwise |
| DELETE | `/api/admin/iotlab/mappings?id=ID` | Delete a mapping; retain its historical readings |
| POST | `/api/admin/iotlab/mappings/validate` | Read-only grouped station metadata comparison |
| POST | `/api/admin/iotlab/sync?days=N` | Synchronous manual backfill, 1–30 days |
| GET | `/api/admin/iotlab/status` | Enabled/running state, last run, counters, mapping checkpoints/cursors |

PUT body example (operator must supply the actual zone ID; nothing is seeded):

```json
{
  "streamId": 104,
  "stationId": 22,
  "zoneId": 123,
  "sensorType": "TEMPERATURE",
  "expectedSensorId": 1,
  "expectedUnit": "°C",
  "enabled": true
}
```

The local Sensor is resolved using the existing zone + SensorType relationship. `expectedSensorId` is the remote sensor ID, not the local Sensor primary key. Zone access is checked through `CurrentUserContext`. Duplicate stream IDs and invalid zone/sensor references are rejected. Routing, station, expected-sensor or expected-unit changes reset checkpoints/pending windows for a fresh backfill; historical readings remain immutable and external IDs remain globally deduplicated. A previously saved external ID is not reassigned to another zone by changing a mapping.

`TEMPERATURE`, `HUMIDITY`, and `SOIL_MOISTURE` exist. The supplied **station metadata** sample confirms stream 104 → sensor 1 and stream 105 → sensor 4 for station 22. It does **not** contain stream 95. Do not claim station/stream 95 is validated until actual station metadata confirms it. Validation reports `MATCH`, `SENSOR_MISMATCH`, `STREAM_NOT_FOUND`, `STATION_NOT_FOUND`, `STATION_STRUCTURE_UNVERIFIED`, or a fixed safe error code. A MATCH in the mock-backed test is not a live metadata validation.

Unit comparisons trim whitespace, normalize Unicode NFC and compare case-insensitively. There are no physical-unit conversions. A NULL expected unit accepts finite numeric results, emits one warning per mapping per process lifetime, and exposes `lastObservedUnit` as an unverified diagnostic. This does not establish calibration.

## Persistence and SAVE-ONLY boundaries

`sensor_reading` gains nullable `source` and `external_id` columns with `UNIQUE (source, external_id)`. Existing readings retain NULL values, and MQTT continues through the unchanged `SensorIngestService` and MQTT listener. IoT Lab writes use `source=IOTLAB`, the original external ID, and `recordAt=parsed resultTime`.

`IotLabReadingWriter` persists each accepted row in a separate `REQUIRES_NEW` transaction. `existsBySourceAndExternalId` avoids most duplicate attempts; the database constraint handles races. A failed insert is rolled back before ingestion continues. Only a constraint error followed by a confirmed existing external ID is treated as a duplicate; other failures count as errors.

The new ingestion path has no alert/notification/AI/event-publication dependencies. Additionally:

- HardAlertRuleEngine returns immediately for `IOTLAB`, before locks, thresholds, alerts, or notifications.
- Existing business repository queries exclude `IOTLAB` before selecting latest readings or computing aggregates. Filtering the latest row afterward would incorrectly hide valid MQTT readings.
- SensorDataTool, overview, moisture analytics/backtests, and scheduled AI evidence therefore cannot consume IoT Lab readings through their current repository paths.
- Inspection found no SensorReading entity listeners, persistence callbacks, Spring event consumers, or database business triggers. New ingestion publishes no domain events.

Future consumers must maintain this boundary. Generic inherited repository methods such as `findAll()` remain available for internal raw inspection; they must not be used to feed agricultural decisions. Ordinary sensor APIs continue to return business data only. Technical readings can be inspected directly in the database by an authorized operator.

`ddl-auto=update` is retained; no migration framework was added. After Hibernate initializes the schema, `IotLabDatabaseSafety` verifies an actual validated PostgreSQL uniqueness constraint on the required columns. Startup fails if it is missing. The mapping table enables RLS and revokes PUBLIC/anon/authenticated access, following the existing backend-only conversation-table policy. DuriCare JWT accounts are not Supabase Auth users.

Schema inspection/RLS SQL names the configured Hibernate schema explicitly (public by default). Native sensor aggregates use Hibernate's `{h-schema}` placeholder. Test evidence SQL also qualifies every business table: a session `SET search_path` cannot provide reliable isolation through a transaction pooler.

PostgreSQL's default unique constraints allow multiple rows with NULL constrained values. See the [PostgreSQL constraint documentation](https://www.postgresql.org/docs/current/ddl-constraints.html). A real database test also verifies this behavior and legacy-row preservation.

## Polling, pagination and durable recovery

Each run captures one fixed UTC run start. New scheduled windows begin at `lastResultTime - overlap`, or run start minus backfill days on the first run, and end at that run start. Compatible mappings with exactly equal retrieval windows share one bulk POST. Different windows remain independent, so a newer checkpoint cannot shrink another mapping's required history.

Manual and scheduled runs share a JVM lock. Mapping writes acquire that same lock through transaction commit. Manual calls return 409 with `BUSY` if occupied, or 409 with `DISABLED` when ingestion is disabled. Polling is fixed-delay and disabled unless explicitly enabled. There is **no distributed lock**: use one ingesting instance, or add distributed coordination before enabling several instances. The unique reading constraint and mapping optimistic version protect persistence, but do not replace distributed execution control.

Pages use `top`, `skip`, and `count=true`, POST a numeric stream-ID array, and keep the run's window fixed. Raw fetched rows are counted, external IDs are deduplicated across pages, and accepted rows are sorted by source time then external ID before insertion. Repeated/overlapping pages, changing counts, unexpectedly empty/truncated pages, network errors, malformed pages, and out-of-window observations cannot advance a checkpoint.

The global page budget is shared across independent window groups, including failed page attempts. A process-local rotation prevents one large/dense backfill from monopolizing every run. Groups with no remaining page budget retain their exact window and report `PAGE_BUDGET_WAITING`; an unattempted range is never narrowed. Rotation is in memory, while all recovery windows remain durable across restarts.

Each mapping stores three nullable durable fields:

- `pendingFrom`: oldest unsynchronized inclusive boundary.
- `pendingTo`: original frozen end of this backfill.
- `pendingEnd`: current subwindow end.

The window is saved before fetching. If the run reaches its **global** page budget or detects unstable pagination, successfully fetched rows may be saved but the measurement checkpoint stays unchanged. The next run narrows `pendingEnd` to the midpoint, processing the older half first. A completed older subwindow moves `pendingFrom` to that inclusive end and retries the remaining window. Replaying boundary timestamps preserves tied observations through idempotency. Restarting reloads all three fields from the database.

Time splitting stops when a millisecond boundary cannot reduce the range; status then reports `DENSE_TIMESTAMP_REQUIRES_HIGHER_PAGE_LIMIT`. Increase the configured page budget or reduce the requested streams/window rather than discard old data. Failed pages/row writes retain their current window. A pending backfill resumes before a new manual `days=N` range can start; inspect status and finish it, then request the new range.

`lastResultTime` only advances to the maximum successfully saved/already-existing eligible source timestamp after a fully retrieved, successfully persisted subwindow. No ingestion timestamp is substituted. `lastSuccessAt` changes only when the entire original pending window completes, including a successfully empty window. Empty windows do not invent a measurement checkpoint. Last-run outcomes distinguish NEVER_RUN/RUNNING/COMPLETED/INCOMPLETE/PARTIAL/FAILED; mapping diagnostics expose pending work even if the last-run in-memory statistics are lost on restart.

Fixed end times and defensive page checks cannot establish a remote snapshot guarantee. Offset pagination can still change invisibly if the server replaces data without changing counts or IDs. No snapshot/ordering contract beyond the supplied observations is claimed. The overlap provides a best-effort replay for late arrivals; delays older than the configured overlap require an explicit backfill.

## Running from IntelliJ IDEA

Open `DuriCare/pom.xml` as a Maven project. In **Run → Edit Configurations**, select/create the Spring Boot or Application configuration with:

- Main class: `ctu.project.DuriCare.DuriCareApplication`.
- JRE: Java 17.
- Working directory: `E:/CTU/LuanVan/duricare-backend/DuriCare` (the directory containing `.env` and `pom.xml`).
- Environment variables: `SPRING_PROFILES_ACTIVE=local;IOTLAB_ENABLED=true;DB_SCHEMA=public`.
- VM options, if needed on Windows: `-Dfile.encoding=UTF-8 -Djdk.net.unixdomain.tmpdir=E:/CTU/LuanVan/duricare-backend/DuriCare/target`.

The existing `spring-dotenv` dependency loads the other values from `.env`. Run the configuration and wait for `Started DuriCareApplication` before sending requests to `http://localhost:8386` (the current `.env` port). Stop any older instance using that port first.

Hibernate now explicitly qualifies tables using `DB_SCHEMA` (default `public`), and conversation privacy initialization uses the same configured schema. This avoids relying on a pooled PostgreSQL session's `search_path`, which can point at a previously removed test schema. The privacy checks remain fail-closed; they are not disabled to make startup succeed.

## Verification commands

From `DuriCare`, run focused tests:

```powershell
mvn -o '-Dtest=ObservationResultParserTest,IotLab*Test' test
```

On this Windows environment Java NIO/Mockito needs an accessible IPC directory. Set `JAVA_TOOL_OPTIONS` for the command to `-Dfile.encoding=UTF-8 -Djdk.net.unixdomain.tmpdir=<absolute-workspace-target-directory>` if necessary. It contains no credentials.

The opt-in `IotLabDatabaseIntegrationTest` requires `IOTLAB_DB_TEST=true` plus `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`. It creates a random `test_iotlab_...` schema, preloads a legacy row, runs the full backend on a random localhost HTTP port, mocks MQTT/notifications/LLM, verifies JPA/HTTP, then drops only its own schema. Never point a test at an account without permission to create/drop this temporary schema.

Live IoT Lab smoke test requires `IOTLAB_LIVE_TEST=true`, the authentication environment variables, and `IOTLAB_LIVE_STREAM_IDS` (comma-separated verified stream IDs). It authenticates and requests one small page. It performs no remote writes and is skipped in normal builds. An empty successful response is reported as empty, not evidence of populated measurements.

The broad regression command used here excludes `DuriCareApplicationTests.contextLoads`: that pre-existing test starts the full application against its configured integrations without isolation. Full application startup and actual HTTP/JPA behavior are instead exercised by the isolated database test. Other existing live tests retain their own opt-in conditions.

## Remaining verification

Actual IoT Lab environment credentials were unavailable. No live authentication, live backfill, live station validation, or 72-hour timing analysis has been claimed. `station22-sample.json` contains station metadata, not populated observation history. The example `count=2709` cannot establish cycle counts, duplicate measurements, or timestamp-gap distributions by itself.

Production/public schema has not been migrated by this task; the Hibernate update and uniqueness behavior were verified in temporary schemas. Deployment still needs normal database backup/DDL review, since adding a unique index can lock a large table and existing non-null conflicting source/ID values would prevent constraint creation. No Phase 1B profile, threshold, recommendation, notification, or actuator feature was implemented.
