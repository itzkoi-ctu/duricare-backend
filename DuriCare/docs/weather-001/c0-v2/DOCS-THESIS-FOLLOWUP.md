# WEATHER-001 C0-v2 docs/thesis follow-up — proposal only

Append-only review patch against approved shared context3903e3a3adc3e5a7dd74583012bdda32c618b995, not automatic application to observed latest docs main69a5db9bcf0e7e284387b12b1e3afd58a560222b. No canonical docs checkout edited. New C0-v2 exact packet `5c9f680599d66c050e4eeda69c7ee92c662710b5d19bc7b743894b322856c0e5`; decisions still pending. New source/API/schema work not implemented.

### CURRENT_STATUS.md

WEATHER-001 remains Planned: C0-v2 corrects F1 archive read-ahead and F2 pagination late-commit visibility before contract approval. A-F NOT STARTED; existing weather behavior and runtime settings unchanged.

### DATABASE.md

Proposal only:10 JDBC weather tables (previous C0-v1 proposed9), archive logical/upstream request-date fields, bounded immutable query selections and restricted expiry-only cleanup. No SQL execution or migration/startup/role validation yet.

### ARCHITECTURE.md

Proposal only: archive seven-day logical chunks use eight-date upstream envelopes; paginated history/forecast selects once into bounded transient storage, no transaction/connection across requests. Receipt time is not commit time; immutable receipts independent of transient storage.

### API_CONTRACT.md

Unimplemented C0-v2 API proposal adds snapshotId/hash/expiry and scoped signed ordinal cursors to new weather pages. First paged GET makes a bounded local DB write on primary; no provider I/O. Limits/TTL/error semantics are normative in API-ADDENDUM. Existing Overview/WeatherResponse/WeatherSnapshot unchanged; no FE implementation.

### BACKEND_GUIDE.md

Four proposed weather flags remain false and unimplemented; no C0 env change. Validate10-table catalog, archive date bounds and expiry function owner/body/search_path/ACL only after C0 approval and disposable testing. Runtime has no direct snapshot update/delete/truncate; acquisition/evidence purge remains forbidden.

### thesis/FEATURE_LOG.md

WEATHER-001 C0-v2 / Planned and Unresolved. Independent P2 findings reproduced as synthetic counterexamples:167/168 hours and late-commit duplicate slot. Proposal amended with explicit read-ahead and persisted selection. Verification is document/fixture/model/hash scope only; Java/PG/T01-T44 NOT RUN. No implementation commit/PR/deployment or academic weather-accuracy conclusion.

### thesis/PROJECT_CHRONOLOGY.md

Recorded2026-11-14 Asia/Bangkok: C0-v1 independent REQUEST CHANGES received; successor C0-v2 prepared. This is a contract-remediation milestone, not A-F implementation or contract approval. Original C0-v1 packet/evidence retained byte-identical.

### thesis/TEST_RESULTS.md

EVD-WEATHER-001-C0-V2-03: 53 document/fixture/synthetic interleaving artifact checks PASS (PROPOSAL-CHECKS.json). Old defect reproductions are not readiness PASS. Actual two-PG-connection T06/T09/T38, startup/migrations/provider and full Java regression NOT RUN. No SKIP counted as PASS.

### thesis/EVALUATION.md

Synthetic cases show internal proposal arithmetic/selection consistency, not actual PostgreSQL MVCC, provider availability or production capacity. No forecast skill, measured rain, agronomic/irrigation improvement or runtime throughput established. New exact packet remains unapproved.

### thesis/evidence/README.md

EVD-WEATHER-001-C0-V2-01 entry/remote/source preservation; -02 successor18-file normative packet; -03 synthetic fixture/interleaving/diff checks; -04 protected-workspace proof. Root verification/weather-001-c0-v2-remediation-2026-11-14. Earlier C0-v1 evidence IDs remain historical and unchanged.
