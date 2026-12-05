# MQTT-SOIL-001 â€” local remediation gates completed; ready for human code review

Recorded 2026-12-06 00:08:52 Asia/Bangkok. Base d280db6445c2a87a91010b76608ebb98bdaeb9d8; branch codex/mqtt-soil-001. Uncommitted candidate, default MQTT_SOIL_ENABLED=false. No stage/commit/push, production migration, activation or deployment.

## Result and scope

Docker recovered after operator action; C free capacity recovered to about 7 GiB. Only the exact existing MQTT-SOIL disposable PostgreSQL container was restarted. It completed recovery and accepted connections. New scratch/build copies were placed on E, test cohorts ran sequentially with capped JVM memory, image helpers capped at 900 MiB/one CPU. No volume or historical evidence was deleted.

The application/test source is byte-identical to the final ci-final-03 binding already reviewed. No application, SQL, API, dependency, CI/CD or env change was made during this continuation. This successor adds only a task-local validation/thesis note and evidence. The previous BLOCKED report/seal remains immutable history and is superseded only for the specific gates proven here.

## Actual results; do not add overlapping cohorts

| Evidence | Result | Meaning |
| --- | --- | --- |
| Prior final CI-03, source binding reverified | 1488 PASS / 0 FAIL / 0 ERROR / 1032 SKIP | Previous clean wrapper verify, not rerun this continuation; skipped DB/opt-in cases are not integration PASS |
| Fresh final PostgreSQL cohort | 534 PASS / 0 FAIL / 0 ERROR / 0 SKIP; 46 suites | Source/ZoneSource/MQTT/provision/IoTLab mapping/overview/Soil Profile/history, including strengthened distinct-provider/topic case |
| Fresh candidate consumer control | 17 PASS / 9 FAIL / 0 ERROR / 0 SKIP | Three suites on isolated PostgreSQL |
| Fresh exact-baseline consumer control | 17 PASS / same 9 FAIL / 0 ERROR / 0 SKIP | Same named cases, same clean fixture environment; zero newly failing cases |
| New packaged image helper | exit 0 | Full Spring web context OFF/ON and retained-schema disablement; expected anonymous HTTP 401; no external transport invocation |
| Baseline packaged image helper | exit 0 | Baseline OFF startup before/after additive expansion, pre-expansion receipt byte preservation and replay=true, gate=NONE |

PublicationBindingConfigTest passes in both clean PG controls. The broad suite is not wholly green: nine governed/origin consumer assertion failures remain baseline test maintenance outside this change. Exact names and failures are in CONSUMER-COMPARISON.json; earlier totals are not substituted or double-counted.

The first resumed consumer run recorded 5 PASS / 21 context ERROR because the harness omitted DB_URL, which TestDatabaseGuard reads before installing the test datasource. That failed attempt is retained. A syntactically valid unused dev sentinel at loopback port 1 fixed only the fixture; the actual guarded test DB remains distinct. Identical environment was used for candidate and baseline. No assertion or product configuration was weakened.

## Image proof and its precise limit

New JAR: 7f274d2c8efe3ba8f2cd873aa0ae6fd9134eb4dc4eb42b6d80f37525a220ec1a. Baseline JAR: cfc2a99feadd70db76ad5f4df6b9caf827ea81e136bd6494d749ddaa9818aa49. Both hashes were independently read back from /app/app.jar in the exact images. Linux runs as duricare on the retained internal-only test network. Production classes are extracted solely from each pinned packaged JAR; helpers, test dependencies and a Byte Buddy agent are mounted separately. The unchanged Dockerfile is used, but the entrypoint is replaced by a test-only observer to replace external MQTT/Qdrant/chat/weather/notification beans. This is instrumented packaged-class full-context acceptance, not a normal production entrypoint or live-broker test.

The old-image receipt proof concerns a pre-expansion ZS-1 REGISTER_NODE receipt. It proves preservation/replay of that request across schema expansion. It does not establish replay of every new chemistry/dataBasis command on an old binary. No destructive schema downgrade was run; additive columns and history remain. Recorded embedded helper scope strings retain their original test-source wording; the wrapper image/hash records specify the actual execution context here.

## Acceptance and remaining gates

This continuation closes the interrupted final PG cohort, clean consumer baseline comparison, and the specifically exercised packaged new/old startup and pre-expansion receipt rollback gates. Supplemental evidence is attached to MS45/MS46/MS52/MS80 and startup/rollback protocols without automatically promoting all 100 original protocol statuses. The prior matrix remains 10 PASS / 76 PARTIAL / 14 NOT RUN until each exact protocol is individually reassessed. There is no full phase-closure claim.

FE/Wokwi, live MQTT/reconnect behavior, real-runtime roles/configuration/schema inventory, unexecuted protocol variants and any stronger cross-version chemistry receipt claim remain separate acceptance gates. Runtime feature stays OFF. A production migration/activation is not authorized by this report.

## Traceability and protection

Motivation: complete the three review findings after Docker/disk interruption without sacrificing retained data or source binding. Initial state and decisions are recorded in the original C0, implementation and remediation packets. Stable IDs: MS-RESUME-PG (pg-01), MS-RESUME-IMAGES (IMAGE-RESULTS-1 plus IMAGE-JAR-READBACK), MS-RESUME-CONSUMER-CANDIDATE/BASELINE, MS-RESUME-PROTECTION and MS-RESUME-PATCH. Failed preparation/harness attempts are retained separately. Canonical shared docs are not edited; approved immutable docs revision remains 8a3115ee23976b13f48b54662ed18940917a8d4f. Academic conclusions require human review. No commit/PR/deployment reference is invented.

The 41 original staged paths/diff and all five excluded capture/cleanup outputs remain unchanged; task index is empty. Intended candidate diff excludes those outputs. All exact source/runtime input hashes remain bound to final CI-03. PostgreSQL fixture is stopped at completion with volumes retained. Human reviews the new full inclusion diff and seal before any Git publication.
