# Thesis evidence proposal — ZONE-SOURCE-002 backend continuation

25 November2026, working-tree evidence only. Shared docs remain approved revision
8a3115ee23976b13f48b54662ed18940917a8d4f. No canonical thesis file was edited.

Requirement: complete source assignment/recovery acceptance and close initial
IoTLab metadata read gaps while preserving existing ingestion/history semantics.
Starting point: HUMAN-committed46-file candidate de95340 with35 composite PASS /
35 NOT RUN, from baseline d21a3d1; independent review had not closed the phase.

Implemented: three approved read-only mapping fields; exact closed assignment
lookup guidance using existing paginated API; narrow per-command SQL diagnostic
protection after actual PG evidence. No new schema, endpoint, role, dependency or
runtime flag. New test classes cover HTTP/security/PG, MQTT switch/fallback,
IoTLab in-flight response fencing, field boundaries, privacy and log restoration.

Tested:754 unique final JUnit PASS,748 stable inputs; separate actual Linux
old/current image startup/missing-schema guards, two-JVM duplicate-operation
serialization, inventory-driven initial binding/CLOSED reopen and nonempty
OFF/old-image rollback. Standalone assertions prove registry-only recording,
preserved multiple legacy Trees without Tree selection and scoped SQL-log safety.

Challenge/evidence: transaction failures and stale dispatch must preserve exact
recovery identity rather than induce automatic retry; classic mapping DTO omitted
the optimistic version/binding; full-image fixtures also require existing OWNER/FV
prerequisites and owner-compatible legacy startup. Failed setup/test attempts are
retained and distinguished from final source-bound passes. Same16 historical
broad failures remain documented, not relabeled or rerun as passing.

Verified scope: local synthetic fixtures, limited-role module tests and owner-mode
full images. Not verified: hosted PostgreSQL/pooler, real migration/config/fleet,
physical publisher authenticity, production behavior or agronomic accuracy.
UI01–15/desktop/mobile and visual approval remain separate by HUMAN decision.
Keep feature/scoped writer OFF in real environments. No commit/push/deploy here.

Evidence IDs: FINAL-TEST-RUNS, NAMED-TEST-RESULTS, EXTRA-PROBE-BINDING,
RUNTIME-PROTOCOLS, IMAGE-MIGRATION, FINAL-ROLLBACK-BEFORE/AFTER,
ACCEPTANCE-EVIDENCE, CANDIDATE-MANIFEST, PATCH-VERIFICATION, FINAL-SEAL.
The external backend completion report supplies exact hashes, image IDs, counts,
file manifest, baseline drift and protected-workspace verification. Future commit/
PR/deployment references must be added only after separately authorized actions.
