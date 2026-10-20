# BE-002 — API Robustness

**BE-002 READY FOR REVIEW.** Recorded 2026-10-21, Asia/Bangkok; owner CODEX_BE. Implementation and focused verification are complete in an uncommitted working tree. Human acceptance is pending.

## Authority and reproducible inputs

- Human task: BE-002 in this conversation; no Issue URL was supplied or created.
- Repository: `itzkoi-ctu/duricare-backend`; base/HEAD `8df237fb802d1c6200f7ccfab2429665d6a94625`.
- Approved worktree: `E:/CTU/LuanVan/duricare-worktrees/be-002-api-robustness`; branch `be/BE-002-api-robustness`.
- `DOCS_ROOT=E:/CTU/LuanVan/docs/ai`; `DOCS_REVISION=8a949d7b2a40ea69932dab5dedc07e01b50910d3`, repository `itzkoi-ctu/duricare-docs`. Required working-file Git blobs matched the supplied revision before coding. The docs checkout HEAD was older (`6bad86501c476a2afa1f0f55958ac50b79bf4c92`); its pre-existing working changes were preserved, not reset or committed.
- Loaded project overview, current status, IoT ingestion, database, API contract, workflow, backend guide, GitHub workflow/MCP, thesis record guidance and backend AGENTS/SKILL. API schemas were checked for the three successful history DTOs.
- Input SHA-256: `API_CONTRACT.md` = `D3748AD21C39624B4816CC1B33CFC8AD8E84E5495899DE6B608D9426CC81AC1D`; `API_SCHEMAS.md` = `09F6FDB2D5D51F02E9597F287BCE4624F9279D1B2D53C896DED75DC1E21E0A13`.
- Frozen Governance domain contract SHA-256 (`docs/knowledge-governance/phase-1b-contract.md`) = `95B3D422B950C99C13F31449738A291A8B7D8483D329E8283F01BC33EBB5C488`.
- Actual frontend caller snapshot: clean checkout at `6fd508d6bc99c2f6dae03adb9e4c531b83317ea0`, already containing the FE-001 merge. Inspected zones/agent API wrappers, reading-range utility and history hooks. No frontend implementation changed.
- Human approved worktree path/branch/base and required all proposed limits to be environment-configurable. The precise preflight delta and conversation overflow consequences were presented before implementation in `E:/CTU/LuanVan/verification/be-002/BE-002-PREFLIGHT.md`.

## Final API behavior

| GET route | Successful response / order | New validation and bounding |
| --- | --- | --- |
| `/api/zones/{zoneCode}/sensors/{type}/readings` | Complete existing `SensorReadingResponse[]`; ascending `recordAt`, then ID for deterministic ties; original `recordAt` and nullable `source` retained | `from <= to`; elapsed range at most configured days when both supplied; each optional bound remains inclusive and independently optional; configured row cap in every form |
| `/api/agent/conversations` | Complete existing `ConversationSummary[]`; descending `updatedAt`, then ID; current user only | Configured cap applied to the current user's rows in the database |
| `/api/agent/conversations/{id}/messages` | Complete existing seven-field `MessageResponse[]`; ascending message ID as before | Ownership checked first; configured cap applied only to that conversation in the database |

The database reads at most **cap + 1** rows. The extra row detects overflow; the service rejects the whole request rather than returning a partial success. No unbounded load followed by Java slicing, separate full count query, new pagination parameter or response wrapper is introduced. Existing repository methods used outside these HTTP histories remain available and unchanged.

Defaults and all four environment overrides:

| `.env` variable | Default | Meaning |
| --- | ---: | --- |
| `API_HISTORY_SENSOR_MAX_DAYS` | 30 | Maximum elapsed days when both sensor bounds are present |
| `API_HISTORY_SENSOR_MAX_RECORDS` | 20000 | Maximum returned readings per zone/type query |
| `API_HISTORY_CONVERSATION_MAX_RECORDS` | 100 | Maximum returned owned conversation summaries |
| `API_HISTORY_MESSAGE_MAX_RECORDS` | 500 | Maximum returned messages per owned conversation |

Bindings/defaults live in `application.yml`; `.env.example` documents them. No operational cap is hard-coded in Java. Positive integer validation fails startup on invalid limits; row caps must also be below `Integer.MAX_VALUE` to reserve the sentinel. Changing configuration requires restart. No actual `.env`, deployment configuration or credentials were edited.

With default configuration, validation/overflow returns HTTP 400 with exactly a safe `{ "message": "..." }` body:

- `from must be before or equal to to.`
- `Sensor history range must not exceed 30 days.`
- `Sensor history exceeds 20000 readings; request a smaller time range.`
- `Conversation history exceeds 100 conversations.`
- `Conversation history exceeds 500 messages.`
- Malformed history parameters: `from and to must be valid ISO-8601 timestamps.`, `Invalid sensor type.`, or `Conversation id must be a UUID.`

Numeric messages reflect effective configuration. Exact time equality and exactly the maximum duration are allowed. Open-ended requests keep their existing meaning and have the record cap; no default time bound or silent window truncation is applied.

Role/farm scope and 401/403/404 envelopes are preserved. Foreign/missing conversations still return identical 404 responses before any message query, including for ADMIN. The new conversion advice selects only the two parameterized history methods; `/latest`, `/ask`, deletion and unrelated controller error behavior are not normalized. The shared authorization advice is unchanged. New messages contain no rejected input, SQL, exception details or secrets.

## Compatibility and limits

Today's, last-24-hour and last-seven-day chart requests supply both bounds and fit the default date window. Success request/response types need no frontend changes. The 20,000-row cap does not guarantee seven days of arbitrarily dense data; production cadence/volumes and performance were not measured.

Above the conversation/message caps, the current frontend shows a generic history error. Above 100 conversations it cannot load the list to select/delete a conversation; above 500 messages it cannot open that history. Known owned IDs can still be deleted directly. Ask remains functional and can grow history beyond the retrieval cap. Actionable error display and overflow recovery need a separate Antigravity frontend task, or a separately approved pagination contract. Raising limits is an operator configuration decision, not automatic recovery.

No schema, DTO, migration, dependency, Governance v1.1 K01-K09/six-API, MQTT/IoT policy, AI tool/provider logic, CI/CD or infrastructure source change. Existing original checkout `feature/expert-role` and its 41 staged files were not edited; protected worktrees were not reused.

## Focused verification

Final run **BE-002-04**, completed **2026-10-21T00:18:02+07:00**: **43 PASS, 0 FAIL, 0 ERROR, 0 SKIP**, BUILD SUCCESS, 24.685 seconds.

Environment: Windows 11 amd64, Oracle JDK 17.0.12, Maven 3.9.10, Spring Boot parent 4.1.0, Hibernate 7.4.1.Final, PostgreSQL 17.11, embedded Tomcat 11.0.22. Offline Maven dependencies only. No production env imported. Mockito required execution outside the sandbox because Java agent attach was denied there.

```powershell
mvn -o -B "-Dtest=ApiHistoryLimitsTest,SensorReadingHistoryTest,AgentHistoryServiceTest,ApiHistoryApiTest,HistoryRepositoryIntegrationTest,HistoryHttpSmokeTest,AgentConversationServiceTest,ConversationApiTest,ReadingDisplayMetadataTest" test
```

The test process used only the task's synthetic `IOTLAB_TEST_DB_*` settings for PostgreSQL on loopback 55459 and UTF-8 Java options. `HistoryRepositoryIntegrationTest` uses the existing separate-database guard and a JPA-only context; no application startup jobs or migration runners are instantiated.

| Named suite | PASS | Evidence / scope |
| --- | ---: | --- |
| `ApiHistoryLimitsTest` | 4 | Actual YAML defaults; all four env overrides; invalid/nonpositive limits and sentinel overflow fail fast |
| `SensorReadingHistoryTest` | 6 | Reversed/overlong/exact/equal ranges; all optional-bound forms; full array at cap; overflow; metadata and missing-zone precedence |
| `AgentHistoryServiceTest` | 6 | User scoping; complete owned arrays; sentinel rejection before mapping; foreign 404; empty arrays |
| `ApiHistoryApiTest` | 11 | JWT/security, ADMIN/OWNER farm scope, EXPERT denial, 401/403/404, safe 400s, JSON field compatibility/order, deletion, unrelated conversion errors |
| `HistoryRepositoryIntegrationTest` | 4 | Real PostgreSQL/JPA SQL `fetch first ? rows only` for every bounded query; chronological ties/inclusive bounds; service overflow; user/zone/type filtering and DB-row reconciliation |
| `HistoryHttpSmokeTest` | 1 | Nine actual loopback HTTP GETs: successful arrays, 401/403/404, invalid timestamp/range and overflow; repository mocks, no application jobs |
| `AgentConversationServiceTest` | 4 | Existing mocked ask/memory, model/trace fields, current-zone authorization, ownership and deletion/continue protections |
| `ConversationApiTest` | 3 | Existing agent auth/ownership/ask-validation HTTP compatibility |
| `ReadingDisplayMetadataTest` | 4 | Existing metadata/provenance/latest/display compatibility |

Earlier retained attempts: BE-002-01 failed compilation on a test-only ambiguous Role import, corrected; BE-002-02 was blocked/interrupted by sandbox Mockito attach; BE-002-03 ran 41 cases with 39 PASS / 2 FAIL, corrected test assumptions (message DTO has seven fields; PostgreSQL has microsecond timestamp precision). Final totals are one run, not pooled with retries.

EVD-BE-002-01 identifies the reviewed working-tree diff and manifests. EVD-BE-002-02 identifies named JUnit results, SQL-bound assertions and test logs. EVD-BE-002-03 identifies the sanitized nine-request HTTP capture and cleanup. Local evidence is under `DuriCare/target/be-002/`: `run-01.log` through `run-04.log`, `tests.json`, `test-summary.json`, `http-smoke.json`, `cleanup.txt`, `included-files.json`, `candidate.patch`, `numstat.txt` and `evidence-hashes.json`. Target files are ignored/local-only; do not treat them as published immutable evidence. The minimized review package is also retained under `E:/CTU/LuanVan/verification/be-002/`.

Cleanup verified **zero remaining `test_be002_%` schemas and zero public tables**. Synthetic transactions were rolled back; the task test schema was dropped. The task PostgreSQL container was stopped and retained; no volumes were deleted. The smoke HTTP server stopped during test cleanup.

SKIP / not run by scope: full GOV-001 regression, full application context/startup, production/browser E2E, load/soak tests, live IoT/Telegram/LLM, real provider fallback and deployment. JSON/security were exercised via real MVC and loopback HTTP; real database checks were separate JPA tests. There is no production or agronomic verification claim.

## Actual changed backend files

19 files (10 modified, 9 new), including this report:

```text
DuriCare/.env.example
DuriCare/docs/api-robustness/BE-002-REVIEW.md
DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/AgentConversationRepository.java
DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/AgentConversationService.java
DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/AgentMessageRepository.java
DuriCare/src/main/java/ctu/project/DuriCare/config/ApiHistoryLimits.java
DuriCare/src/main/java/ctu/project/DuriCare/config/HistoryParameterAdvice.java
DuriCare/src/main/java/ctu/project/DuriCare/device/repository/SensorReadingRepository.java
DuriCare/src/main/java/ctu/project/DuriCare/device/service/SensorReadingQueryService.java
DuriCare/src/main/resources/application.yml
DuriCare/src/test/java/ctu/project/DuriCare/agent/conversation/AgentConversationServiceTest.java
DuriCare/src/test/java/ctu/project/DuriCare/agent/conversation/AgentHistoryServiceTest.java
DuriCare/src/test/java/ctu/project/DuriCare/agent/conversation/ConversationApiTest.java
DuriCare/src/test/java/ctu/project/DuriCare/config/ApiHistoryApiTest.java
DuriCare/src/test/java/ctu/project/DuriCare/config/ApiHistoryLimitsTest.java
DuriCare/src/test/java/ctu/project/DuriCare/config/HistoryHttpSmokeTest.java
DuriCare/src/test/java/ctu/project/DuriCare/config/HistoryRepositoryIntegrationTest.java
DuriCare/src/test/java/ctu/project/DuriCare/device/service/ReadingDisplayMetadataTest.java
DuriCare/src/test/java/ctu/project/DuriCare/device/service/SensorReadingHistoryTest.java
```

Significant method diffs are retained in `candidate.patch`: all four sensor history branches now pass a database sentinel page; conversation listing stays repository-scoped to the current user; message ownership is checked before bounded retrieval. Ask and delete bodies are unchanged. New conversion handling checks the matched controller method before returning a fixed message. `git diff --check` passes; nothing is staged. The complete patch/numstat includes untracked additions without staging them.

Shared documentation adds concise BE-002 entries to `thesis/FEATURE_LOG.md`, `thesis/TEST_RESULTS.md`, and `thesis/evidence/README.md` for review. Their task-only diff is against approved docs revision `8a949d7...`, preserving the packet's pre-existing modifications. The historical preflight report receives a separate resolution addendum outside both repositories.

Rollback: revert only the reviewed task patch/config bindings; no database rollback is needed. This restores the former unbounded history behavior. A rollback is not executed here.

Proposed human PR title: `BE-002: validate and bound API history queries`. Description: Sensor and conversation history now use configurable database caps and reject invalid ranges/overflow with safe HTTP 400 messages while preserving successful arrays, order and ownership. Focused verification: 43 PASS, including real PostgreSQL query limits and loopback HTTP; no production/LLM calls. No PR was created.

**Awaiting human approval; nothing staged, committed, pushed or published by this task.** No merge or deployment. Implementation commit/PR references remain unavailable until separately authorized human Git review.
