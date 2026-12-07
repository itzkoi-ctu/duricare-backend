# Proposed thesis evidence — CROP-CARE-AI-PLAN-001

Requirement: let an LLM propose variable fertilizer product quantities and dates from governed knowledge and the
authorized farm context, with exact server validation and separate human adoption/activation.
State: Implemented and targeted Tested; not Verified live and not a professional agronomic validation.

Task branch: codex/crop-care-ai-plan-001. Confirmed base: c17d8bc676ef6d7dea514b18d4578d952f43ed16.
Approved documentation revision: 8a3115ee23976b13f48b54662ed18940917a8d4f.
Approved C0 packet: ae7f088a392de3676cfd8971637bf57663f10aba714bb9297a5b4444301436b8.
Shared FEATURE_LOG/evidence instructions were loaded from that immutable packet; the dirty shared docs checkout
was not edited. This is a task-local proposal for human review, not an automatically published thesis record.

Initial source: manual profiles/cycles/fixed-dose drafts/activation/execution/correction/reminders existed on main.
Design: feature-first layered service/repository/client/worker boundaries; same RAG infrastructure; reviewed variable
envelope; exact BigDecimal checks; actor-scoped bounded asynchronous job; immutable receipt and explicit DRAFT adoption.
Impact: additive read models, proposal API, ADOPT_AI_PROPOSAL command, v2 validation in existing activation/actuals,
three explicit JDBC tables. No existing endpoint/enum rename, provider replacement, production DDL or flag activation.

Evidence IDs:

- EVD-CCPA-BE-UNIT-PG-20261207: canonical/union/dose/ledger/quota/epoch/receipt/expiry/privacy tests; isolated PostgreSQL.
- EVD-CCPA-BE-HTTP-20261207: actual loopback HTTP and Spring authorization/CSRF, plus fake-provider actual-wire checks.
- EVD-CCPA-BE-RAG-REGRESSION-20261207: same ranking/eligibility/citation regression with controlled dependencies.
- EVD-CCPA-BE-ARTIFACT-20261207: JAR, architecture guard, diff, source binding, protected staged diff and C0 checks.

Exact named suites/counts and execution captures are in the implementation review packet. Do not sum reruns of the
same tests or treat a protocol's covered subset as a full PASS. Broad backend suite and real provider/Qdrant/FE/live
acceptance are not asserted. Synthetic quantities test arithmetic only. Semantic quality remains NOT_ASSESSED.
No inference that LLM-chosen doses are agronomically optimal, crop-safe in the field or professionally endorsed.

Challenges documented in the review: catalog manifest/JDBC array mismatch found by real PostgreSQL, Unicode/canonical
parity, cancellation/adoption race boundaries, preventing raw context copying into immutable plans, and narrowing an
overbroad CRLF formatting selection back to exact task files with byte-level transformation proof.
The original staged work is protected; commit/PR/merge/deploy references are not invented and will be recorded only
after separate human approval. No new LLM calls, alerts, MQTT ingestion or live evaluation was used to create evidence.
