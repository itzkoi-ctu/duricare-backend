# WEATHER-001 shared docs/thesis follow-up — proposed additions only

No dirty canonical docs checkout was edited. `shared-docs.patch` in the verification directory is an append-only proposal against approved context3903e3a3adc3e5a7dd74583012bdda32c618b995, NOT a patch automatically applicable to latest docs main69a5db9bcf0e7e284387b12b1e3afd58a560222b. Reconcile newer docs in a separately reviewed follow-up. No published status, commit or PR is claimed.

C0 exact normative packet: `d85ac625a5540d4213be2a4718a5ee395d53cc864b5a5cee6aa1cd1ca6495ff9`. All entries below are Planned; only document/source/hash evidence is Verified. A-F implementation and runtime tests remain NOT RUN.

### CURRENT_STATUS.md

Planned: WEATHER-001 C0-v1 proposed, not approved or implemented. Existing weather remains model-based current plus two-calendar-day forecast/cache. No new history store/collector/runtime flag enabled.

### DATABASE.md

Proposal only: nine JDBC weather tables, additive Farm coordinate revision/trigger, immutable captures/value revisions/receipts and fenced jobs. No migration generated/applied/tested; retain existing schema until explicit contract and target approvals.

### ARCHITECTURE.md

Proposal only: bounded collector HTTP outside transactions, transaction-based lease/fence and location revision; separate typed history/forecast evidence. No new service/process has been started and no current architecture change claimed.

### API_CONTRACT.md

Proposal only: separate farm-scoped history/summary/forecast/evidence and ADMIN job routes in C0 API-ADDENDUM. Existing Overview/WeatherResponse/WeatherSnapshot and FE remain unchanged. D01-D08 exact-packet approval is still pending.

### BACKEND_GUIDE.md

Proposed WEATHER_HISTORY_ENABLED/COLLECTOR_ENABLED/BACKFILL_ENABLED/AI_EVIDENCE_ENABLED defaults false. Not implemented on current baseline; no env update required for C0. JDBC-only safe-OFF startup and catalog/role validation must be behavior-tested after approval.

### thesis/FEATURE_LOG.md

WEATHER-001 / Planned and Unresolved. Motivation: legacy daily sums cannot establish completed24h rainfall. C0 source/provider documentation investigation and synthetic fixtures completed; backend baseline24ded99ad8418e057db190bee45b931d0bda2ef2, branch be/WEATHER-001-history-persistence, uncommitted docs only. No Issue/PR/implementation/deployment date invented. C0 approval and A-F behavioral evidence remain pending.

### thesis/PROJECT_CHRONOLOGY.md

Event recorded2026-11-14 Asia/Bangkok: HUMAN permitted isolated WEATHER-001 worktree provisioning. C0-v1 proposal prepared for review; this is a planning/investigation milestone, not implementation, merge or deployment. Exact approval time UNKNOWN.

### thesis/TEST_RESULTS.md

EVD-WEATHER-001-C0-03: document/JSON/synthetic arithmetic/hash consistency checks only (PACKET-CHECKS.json). T01-T44 and Java/PG/startup/broad suites NOT RUN at C0. Earlier FIX-WEATHER-POOL results are historical, not rerun and not WEATHER-001 test results.

### thesis/EVALUATION.md

No forecast-accuracy, station-observation, agronomic validity, irrigation improvement, production capacity or performance conclusion established. Synthetic payloads test example consistency only; model/reanalysis remains distinct from measured on-farm rain. Live provider/target readiness not evaluated.

### thesis/evidence/README.md

EVD-WEATHER-001-C0-01 baseline/shared/source provenance; -02 exact normative packet; -03 artifact checks/diff reconstruction; -04 protected workspace/index proof. Evidence root verification/weather-001-c0-2026-11-14. No secrets/provider bodies from real calls; examples synthetic. Runtime acceptance evidence not yet available.
