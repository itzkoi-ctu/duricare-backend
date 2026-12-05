# MQTT-SOIL-001 remediation — BLOCKED

This successor records the user-requested review remediation. It grants no publication or runtime authority. Original C0 and prior implementation seal stay unchanged.

## Review findings

1. **Catalog-per-metric correction implemented and tested.** Full MQTT catalog and ZONE-SOURCE catalog verification runs during `MqttSoilPolicy.afterPropertiesSet`. `requireReady` now checks immutable configuration and startup verification only. Initialization failure leaves admission closed. Five-metric callbacks and 100 policy admissions are covered; actual PostgreSQL callback test also closes N and proves it refuses the next N observation while four valid siblings commit. Routing/assignment checks, live write locks, trigger enforcement and the baseline `SourceSchemaCheck` write checks are retained. This is not a claim of zero catalog queries throughout the pre-existing writer.
2. **CI selection/lifecycle rerun on exact final source: PASS.** Windows Maven wrapper 3.9.16, Java 17, offline cached dependencies, `--batch-mode -Dtest=!DuriCareApplicationTests verify`; no inherited application env or `.env`. Final result: **1488 PASS / 0 FAIL / 0 ERROR / 1032 SKIP**. Skips are explicit database/opt-in conditions; not integration PASS. No CI workflow, dependency or assertion changed. `PublicationBindingConfigTest` passes on candidate and unchanged baseline with clean environment. Prior harness globally set QDRANT_INITIALIZE_SCHEMA=false, contradicting the test's default=true assertion; its separate null result was not reproduced under the clean final environment and remains historical, not explained away.
3. **Additional backend protocols implemented; final disposable/image acceptance still incomplete.** Cross-provider same-topic new/new and new/legacy exclusion, distinct topics plus canonical bound IoTLab, both writer/admission lock orders, and full Spring web startup OFF/ON are implemented. Completed PG XML before interruption records **386 PASS / 0 FAIL / 0 ERROR / 0 SKIP** across completed classes. This is an incomplete cohort, not a passed verify. A final test-only strengthening makes the valid second topic use a distinct provider; it compiles under final CI, but requires fresh PG execution. The 100 protocol statuses remain conservative: {"PARTIAL": 76, "PASS": 10, "NOT RUN": 14}. **No phase closure.**

## Fresh startup and deployment limits

Full application context, actual disposable PostgreSQL, actual anonymous HTTP 401: base/OFF; base/ON refused before transport; expanded/OFF; expanded/ON; expanded rollback/OFF. External MQTT/Qdrant/vector/weather/chat/notification beans are replaced in the test only; calls are asserted absent except local settings injection. New columns are absent before explicit fixture expansion and preserved afterward; new guard function bodies stay unchanged. Existing baseline conversation/IoTLab privacy initializers still execute their existing SQL; no claim of universally read-only startup. Full-app fixture binds receipts to its exact startup owner role because baseline owner-only initializers require it; restricted-role routing/write concurrency is tested separately. This does not approve production role changes.

**Image and old-image/schema/receipt rollback: NOT RUN to completion.** First new-image harness failed Mockito self-attach in the JRE; explicit test-agent successor was blocked by Docker before completing. No SQL/schema/catalog was weakened. The internal test network attempt and requested fixture stop remain unconfirmed while Docker is unresponsive; no volume was deleted. Do not blindly rerun queued orchestration. Verify owned IDs/state before resuming. Old image guard refusal, if any, must be reported as a gate, not bypassed.

## Infrastructure attempts and recovery

Consumer PG clean run: FAIL at JVM startup (native memory allocation; zero tests), not a business assertion result. Final-02 copy attempt: FAIL (C disk full). Four derived duplicate JARs only were hash-recorded and pruned to free space; source, captures, XML/logs, final CI JAR and Docker volumes preserved. Final CI-03 ran sequentially with capped JVM memory. Docker became unresponsive (PG COMMIT socket wait; Docker status/stop commands also wait). Owned verification runners were stopped to prevent automatic continuation; whole Docker Desktop was not restarted because other tasks may use it. Operator restart/recovery is pending.

## Exact source, inclusion and evidence

Base `d280db6445c2a87a91010b76608ebb98bdaeb9d8`, branch `codex/mqtt-soil-001`. `COMMIT-INCLUSION-MANIFEST.json` names intended paths. Three HTTP captures and two cleanup outputs remain in the workspace and entry snapshot; excluded from intended commit. `candidate.patch` is the intended full candidate; `workspace-full.patch` additionally records retained out-of-scope output. `remediation-only.patch` compares to this remediation's entry snapshot. Patch reconstruction/apply/reverse and checks are recorded in `VERIFICATION.json`. Source binding is to final CI-03; old broad totals are not substituted.

## Remaining gates

- Recover Docker/local disk capacity, verify task-owned targets and settle pending stop/network state; keep every volume.
- Run final PG cohort sequentially on exact final inputs, including distinct-provider/different-topic case and the interrupted source/ZoneSource remainder.
- Rerun PG consumer controls with capped memory to distinguish historical nine failures on candidate/baseline; neither clean offline skips nor earlier baseline evidence closes this.
- Complete new/old packaged image startup and receipt replay/rollback on retained additive schema with no real external calls; pin exact JAR/helper/image hashes.
- Update successor matrix/evidence and reseal ready only after those gates. HUMAN review of exact inclusion diff is still required before staging/commit/push. Runtime MQTT_SOIL_ENABLED remains OFF; no real migration, broker/provider/LLM calls, activation, commit/push or deploy authorized.
