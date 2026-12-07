# CHAT-EVIDENCE-DIAGNOSTICS-001

Internal diagnostics only. Current user-visible refusals, API/DTOs, authorization, provider selection/fallback, dispatch budgets, database schema, stored evidence bundle and environment settings are unchanged. Do not weaken the governed gate to make a chat answer appear.

## Motivation and observed baseline

The 2026-12-07 18:28–18:29 Asia/Bangkok ADMIN trace read zoneA's profile/sensors/history/weather successfully, returned three named VietGAP excerpts and completed DeepSeek generation. The displayed result was the shared governed refusal. The supplied log did not identify whether source eligibility, citation projection, snapshot validation or persistence failed. Later OWNER screenshot displayed an UNKNOWN attribution; it does not prove the two requests selected the same evidence, or that ADMIN needs ownership. Current authorization allows ADMIN Farm/Zone reads and keeps each user's conversation private.

## New safe log fields

`Agent evidence rejected requestId=<UUID> phase=<fixed enum> reason=<fixed enum> failureKind=<fixed enum> sqlState=<5 uppercase alphanumeric chars or NONE> references=<count>`

- Request ID comes from the existing Java-created ToolInvocationRecorder. The same trusted collector survives model-provider fallback. Invalid correlation strings become `untracked`.
- Fixed phases distinguish MODEL_DISPATCH, ANSWER_GROUNDING, ANSWER_ADMISSION, SCHEMA_CHECK, REFERENCE_LOCK, REFERENCE_CHECK, SNAPSHOT_CHECK, BUNDLE, PERSISTENCE, TRANSACTION and CONVERSATION.
- First specific reason is retained across later wrappers. Reasons include missing fresh retrieval, unsupported source/tier citation, stale publication reference, snapshot mismatch, collector conflicts/limits, and validation/bundle/persistence/transaction failures.
- Exception messages, causes' text/stack traces, model drafts, question text, SQL queries, URLs, credentials, authors and excerpts are not included in the new diagnostic logger. SQLSTATE inspection stops after eight cause links and accepts only the bounded code shape. Existing legacy logs are not reclassified as sanitized by this task.
- `Agent evidence retrieved` logs requestId and counts: total, governed, legacy, UNKNOWN tier. It logs no additional source/content fields. This distinguishes evidence mixes when comparing ADMIN/OWNER attempts without logging the generated draft.
- Diagnostic metadata is request-local, never added to stored `knowledge_evidence`, public citation DTOs or tool arguments. There is no new cache or schema/table.

## Behavior preservation

No guard is bypassed; validation order and transaction boundaries stay the same. Callback errors still propagate exactly once; DataAccessException/TransactionException retain the existing rejected/refusal handling. Committed source checks and persistence are not automatically retried. The `TRANSACTION` phase covers both transaction begin/commit failures; the inner phase identifies a callback/read stage when that stage fails. Multiple log records for one request are wrappers, not additional model calls or independent incidents.

## How to diagnose after HUMAN merge/deploy

1. Run one bounded approved UI question and retain its requestId from existing tool logs. No live question was sent by this implementation task.
2. Filter new log records to the same requestId. Do not compare two different ADMIN/OWNER requests as identical inputs unless their retrieved evidence is also verified.
3. `UNSUPPORTED_CITATION`: inspect a controlled synthetic reproduction of formatter/source matching; it does not establish a stale database publication.
4. `REFERENCE_NOT_ELIGIBLE` or `SNAPSHOT_MISMATCH`: independently inspect publication head/run/receipt/origin state read-only; do not blindly republish/reindex.
5. `PERSISTENCE_FAILED`, `TRANSACTION_FAILED` or stage-specific failures: use phase, failureKind and SQLSTATE to select a narrow DB/transaction diagnosis. Do not disable readiness/permission checks, add grants or restart services solely because the shared refusal appears.
6. `unknownTierHits` greater than zero explains a legacy/unknown evidence component, not its agronomic correctness or expert approval.

Runtime acceptance remains a separate gate. This change itself does not resolve the previously observed production refusal.
