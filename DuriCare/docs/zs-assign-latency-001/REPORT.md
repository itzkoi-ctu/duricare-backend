# BE-ZS-ASSIGN-LATENCY-001 — implementation ready for human review

Date: 2026-11-27, Asia/Bangkok. Branch: `be/ZS-ASSIGN-LATENCY-001`.
Base / remote main verified with GitHub MCP: `c6770df85c8eb19dc8f7de941ee8d5a80dcd3fd7`.
Worktree: `E:/CTU/LuanVan/duricare-worktrees/zs-assign-latency-001`.
No implementation commit, Issue or PR reference has been invented. No Git publication authorization is assumed.

## Requirement and actual initial state

The operator paused the existing TEST IoTLab mapping, then received HTTP 503 on initial source ASSIGN.
The incident evidence independently observed a paused/unbound mapping and no persisted assignment or operation receipt.
The error body was withheld, and historical logs did not identify its exact exception. This fix does not retroactively prove the live failure cause.
Incident evidence remains at `zs-n-assign-503-20261127/REPORT.md` beside this evidence directory. The old operation identity/body and results were not retried, reset or overwritten.

Reproduction uses synthetic SOIL_N / mg/kg data, a paused unbound mapping with retained pending/BLOCKED progress, the production services, real JPA/JDBC transaction manager and disposable PostgreSQL 17.11.
On unchanged application code, 0 ms delay succeeded (135 SQL/commit events); 125 ms delay failed after 10671 ms with `ZS_STORE_UNAVAILABLE`. Full business state was unchanged after failure.
Thus cumulative round-trip pressure is a reproduced local failure mechanism, rather than a proven diagnosis of the exact historical VPS request.

## Final implementation

1. `SourceSchemaCheck`: one fresh catalog query per invocation, preserving every existing trigger/count, RLS, nullability, projection-body, constraint-definition and browser-role privilege check. No readiness cache across requests or transactions.
2. `ZoneSourceRoutingCoordinator` / `ZoneSourceDatabase`: an internal lock witness is privately constructed only after all locks and fresh membership reads, and bound to this coordinator plus the current Spring connection holder. It covers exact stream/mapping IDs, cannot be reused in another transaction, and contains immutable ID sets.
3. `IotLabSourceBindingService`: initial command binding uses that witness with mandatory transaction propagation. Standalone binding retains admission locking. Role, metadata, schema, mapping CAS, retirement, identity, target, projection and explicit refresh checks remain.
4. `SourceRoutingService`: already locked entities use a reference plus explicit refresh, avoiding the initial duplicate fetch. Tests cover stale managed state and an uninitialized reference. The admission lock order and fresh post-wait decisions are preserved.
5. `ZoneSourceService`: batch only receipt/polling reads, using separate fresh statements before and after mutations. The exposed receipt fields and historical/current-state distinction remain unchanged. Channel admission reads are not folded into the pre-lock snapshot.
6. Transaction-local settings are applied together with `set_config(...,true)`, following [PostgreSQL 17 configuration-function semantics](https://www.postgresql.org/docs/17/functions-admin.html#FUNCTIONS-ADMIN-SET). Java deadline stays 10 s, lock timeout 2 s, statement timeout 5 s, idle-in-transaction timeout 10 s, pool bound <=5 s. A real PG test checks exact settings inside the transaction and reset afterward.
7. `ZoneSourceSqlDiagnostics`: log only fixed error categories and allowlisted SQLSTATE values. No SQL text, bound values, raw exception messages, Throwable, credentials or request payload is logged by this new diagnostic.

The approved ZONE-SOURCE C0/API/schema is unchanged. No migration, dependency, environment-variable, MQTT transport, frontend, Docker Compose or CI/CD change is introduced.

## Fresh verification

Local regression: **548 PASS / 0 FAIL / 0 ERROR / 4 SKIP**, 46 suites.
Named tests and actual skip entries: `TEST-RESULTS.json`; raw final XML: `final-surefire/`.
Overlapping focused counts are not added to regression totals: final focused 16 PASS; catalog security matrix 42 PASS (also rerun in regression).
JUnit coverage includes real concurrency, rollback after actual writes/deferred failure, lost commit acknowledgement, terminated own connection, bounded deadlock, receipt replay, owner scoping, HTTP privacy, standalone/legacy routing and schema migration/startup safety.
Provider live tests remain explicitly disabled. Local HTTP doubles are used by existing protocol/IoTLab tests; no real IoTLab, Gemini, MQTT broker, Qdrant or notification service was invoked by this task's verification.

| Injected delay per SQL execute | Final elapsed | SQL/commit events | Result |
|---|---:|---:|---|
| 0 ms | 1059 ms | 63 | PASS |
| 125 ms | 8731 ms | 63 | PASS |
| 145 ms | 9905 ms | 63 | PASS |

The statement-event reduction is 135 to 63 for this exact initial ASSIGN scenario. Timing values are individual local observations, not p95, throughput, real-network guarantees or a production SLA. End-to-end timing includes the separate read-only actor preflight; only the business transaction has the 10 s deadline. The test-only sleep does not emulate every JDBC/network operation.

JAR packaging: see `BUILD.json` for the exact artifact hash and result. Candidate hash, full changed-file list, patch and byte/apply/reverse/protected-index checks are in `CANDIDATE-MANIFEST.json` and `candidate.patch` after final binding.

| Suite | PASS | FAIL | ERROR | SKIP |
|---|---:|---:|---:|---:|
| IotLabAlertServiceTest | 6 | 0 | 0 | 0 |
| IotLabClientTest | 11 | 0 | 0 | 0 |
| IotLabDatabaseIntegrationTest | 18 | 0 | 0 | 0 |
| IotLabHealthServiceTest | 3 | 0 | 0 | 0 |
| IotLabIngestServiceTest | 6 | 0 | 0 | 0 |
| IotLabLiveTest | 0 | 0 | 0 | 1 |
| IotLabMappingServiceTest | 12 | 0 | 0 | 0 |
| IotLabMultiStationRoutingTest | 8 | 0 | 0 | 0 |
| IotLabPollerTest | 26 | 0 | 0 | 0 |
| IotLabRecoveryLiveTest | 0 | 0 | 0 | 1 |
| IotLabRoutingRepositoryIntegrationTest | 5 | 0 | 0 | 0 |
| IotLabSaveOnlyTest | 6 | 0 | 0 | 0 |
| IotLabSecurityTest | 6 | 0 | 0 | 0 |
| IotLabTimeWindowDiagnosticLiveTest | 0 | 0 | 0 | 2 |
| IotLabTimeWindowTest | 7 | 0 | 0 | 0 |
| ObservationResultParserTest | 29 | 0 | 0 | 0 |
| MqttMessageListenerTest | 7 | 0 | 0 | 0 |
| MqttRoutingValidatorTest | 35 | 0 | 0 | 0 |
| AcquisitionAdapterTest | 11 | 0 | 0 | 0 |
| SourceAcquisitionIntegrationTest | 14 | 0 | 0 | 0 |
| SourceAddressingIntegrationTest | 5 | 0 | 0 | 0 |
| SourceBindingTest | 6 | 0 | 0 | 0 |
| SourceDiagnosticsApiTest | 7 | 0 | 0 | 0 |
| SourceDiscoveryIntegrationTest | 9 | 0 | 0 | 0 |
| SourceDiscoveryUnitTest | 4 | 0 | 0 | 0 |
| SourceEvidenceTest | 4 | 0 | 0 | 0 |
| SourceHardAlertCompatibilityTest | 3 | 0 | 0 | 0 |
| SourcePreflightIntegrationTest | 3 | 0 | 0 | 0 |
| SourceProjectionIntegrationTest | 17 | 0 | 0 | 0 |
| SourceQueryJpaTest | 5 | 0 | 0 | 0 |
| SourceRegistryRoutingTest | 13 | 0 | 0 | 0 |
| SourceSchemaGenerationSafetyTest | 12 | 0 | 0 | 0 |
| SourceSchemaMigrationTest | 19 | 0 | 0 | 0 |
| SourceSchemaReadinessTest | 42 | 0 | 0 | 0 |
| SourceSchemaStartupIntegrationTest | 5 | 0 | 0 | 0 |
| ZoneSourceBoundaryTest | 17 | 0 | 0 | 0 |
| ZoneSourceCodecTest | 19 | 0 | 0 | 0 |
| ZoneSourceCompletionTest | 25 | 0 | 0 | 0 |
| ZoneSourceDiagnosticsTest | 10 | 0 | 0 | 0 |
| ZoneSourceIntegrationTest | 30 | 0 | 0 | 0 |
| ZoneSourceLatencyTest | 6 | 0 | 0 | 0 |
| ZoneSourceProtocolConcurrencyTest | 31 | 0 | 0 | 0 |
| ZoneSourceProtocolHttpTest | 29 | 0 | 0 | 0 |
| ZoneSourceProtocolRecoveryTest | 12 | 0 | 0 | 0 |
| ZoneSourceSqlDiagnosticsTest | 1 | 0 | 0 | 0 |
| ZoneSourceStartupTest | 4 | 0 | 0 | 0 |

## Retained attempts and corrections

- Unchanged baseline reproduction: 1 PASS / 1 intentional regression FAIL, proving a missing latency property.
- Metadata batching alone: 20 PASS / 1 FAIL (125 ms still timed out). Retained `batch-reproduction.log` and `batch-surefire/`.
- First combined attempt: 46 PASS / 1 FAIL (145 ms still timed out); retained `focused.log` and `focused-attempt1-surefire/`. Further duplicate JPA fetches were removed before the final passing run.
- Initial broad local runner: 529 PASS / 1 FAIL / 18 ERROR / 4 SKIP. It omitted Spring Boot placeholders, causing 18 setup errors in `IotLabDatabaseIntegrationTest`; the recovery fixture also assumed a fixed username instead of the configured test user. The attempt is retained in `regression-final.log` / `regression-attempt1-surefire/`.
- First Boot retry was safely refused by `TestDatabaseGuard` because the test URL had also been supplied as the default datasource URL; no connection was opened by that attempt. `boot-retry.log` and `boot-retry-attempt1.xml` retain this refusal. The final runner supplies a distinct loopback default/dev placeholder and lets the unchanged guard install the explicit disposable datasource, as designed.
- The terminated-backend fixture now verifies the trace PID, current database and configured test username before terminating only its own test connection. It does not remove or bypass that ownership guard. `boot-retry02.log` records 29 PASS / 1 ERROR: recovery passed, but an existing IoTLab privilege assertion required the missing `anon`/`authenticated` roles of a Supabase-like fixture.
- Those two roles were added only in the owned disposable container as NOLOGIN, non-superuser, no-bypass roles, with no grants. `LOCAL-ROLE-FIXTURE.json` records the prerequisite. IoTLab, readiness and latency were verified again with the roles present in `boot-retry03.log`. Final totals use the last result of each named suite, without double counting.
- Initial docs-console encoding and immediate Docker port discovery failed during preparation; the docs loader was rerun with UTF-8 and container metadata was recovered after startup. Normal sandbox Docker/Git access required authorized elevation; this did not change other workspaces.
- The tool runtime was replaced while regression Maven continued writing its retained log. Completion was inspected before any subsequent run. A Hikari housekeeper starvation/clock-leap warning was observed; suite wall time is not treated as a performance measurement. Individual command timings remain only local test observations.
- First final-evidence helpers refused on two comparison mistakes: the fixture record stored a 12-character Docker ID while inspect returned its full ID, and the protected diff helper forced a different autocrlf format from the baseline capture. `FINAL-HELPER-DIAGNOSIS.json` proves the intended container identity and that the original-format cached diff still matches exactly. Failed helper versions/partial patch are retained in `helper-attempt1/`. The full inspected ID plus recorded prefix/name/task label were checked before stopping; protected content was never reset or re-baselined.
- An existing Boot test regenerated its tracked synthetic `reading-display/database-http-evidence.json`. That task-generated output was retained separately and the clean task checkout's original Git blob restored; `GENERATED-OUTPUT-RETENTION.json` records both hashes. It is excluded from the source change scope.
- A subsequent reconstruction attempt exceeded the Windows path length when adding a UUID below the long evidence root. Its helper/partial patch is retained in `helper-attempt2/`. Final apply/reverse/byte reconstruction uses a short, unique task-owned temporary directory recorded in the candidate manifest; no existing directory was deleted or reused.

## Compatibility, rollback and limitations

HTTP routes, command/canonical-hash/receipt DTOs, operation retention, schema and flags remain compatible. Immutable receipts and same-UUID/body recovery are preserved; GET 404 is still nonterminal.
Rollback is a separately human-operated image rollback, without deleting/resetting receipts or changing schema; the previous image can retain the latency problem. No deployment/restart/rollback was performed here.
All guarded disposable tests target loopback PostgreSQL and synthetic resources. The fixture container is stopped at handoff, volume/history retained; see `FIXTURE-CLOSURE.json`.
The original backend's 41 staged paths and cached diff bytes must match the recorded baseline; task index must remain empty, as checked in the candidate manifest.
Shared docs were loaded from immutable `8a3115ee23976b13f48b54662ed18940917a8d4f` at the explicitly supplied docs root. `DOCS-INPUTS.json` records the actual loaded paths/hashes. Canonical dirty docs were not edited. `THESIS-RECORD.md` and the shared-docs patch are review proposals.

**NOT RUN:** full repository broad regression, real PgBouncer/role/topology acceptance, VPS startup, live ASSIGN retry, acquisition, FE/browser screenshots and complete ZONE-SOURCE phase closure. Higher latency, larger operations or other workloads can still hit the unchanged deadline and must recover using the exact operation identity. No universal latency/deadlock guarantee is claimed.

Stop for HUMAN review of the complete diff before stage/commit/push. A later live successor needs fresh readback and explicit scope; this report does not authorize replaying the old failed helper or enabling polling.
