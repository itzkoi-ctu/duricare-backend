# Documentation follow-up proposal — 24 November 2026

Proposed against shared docs revision
`8a3115ee23976b13f48b54662ed18940917a8d4f`. Canonical docs/thesis are not edited.
The approved C0-v2 packet is unchanged. This file is an implementation successor,
not publication, production enablement or an academic efficacy conclusion.

## CURRENT_STATUS / API_CONTRACT / BACKEND_GUIDE

Record backend branch `be/ZONE-SOURCE-002`, base
`d21a3d102996c511a56b0d39069da990b3c14d21`, five opt-in API routes, string IDs,
bounded local evidence, exact actor-private command recovery, shared PostgreSQL
Sensor exclusion and explicit SQL/catalog. Link IMPLEMENTATION.md and the exact
candidate manifest/patch. State that `ZONE_SOURCE_ENABLED` stays false by default;
new source setup does not provision Sensors, replace ingestion or stop devices.
Retain the distinction between metadata, mapping state and recorded evidence.

Add the explicit connection-acquisition prerequisite (at most 5000 ms), checked
before new transactions acquire a connection. Existing default datasource
configuration is not silently changed. Keep actual MQTT unsigned/fallback
behavior, three legacy metrics, server processing time, IoTLab single-poller
and metadata-OFF writer limitations. No scoped uniqueness switch is included.

## FEATURE_LOG proposed entry: F-ZONE-SOURCE-002

Requirement: configure acquisition channels against existing logical Sensors,
preserve history and distinguish operational evidence from hardware identity.
Initial source had registry/routing and acquisition metadata, but no bounded
wizard node/status/history API or durable cross-step command recovery. C0 review
identified that Sensor FOR SHARE would permit two concurrent MQTT admissions.

Implemented: strict ZS-1/ZS-CANON-1 commands, immutable historical receipts,
new/legacy shared FOR NO KEY UPDATE coordinator with fresh post-wait reads,
atomic replacement, explicit IoTLab binding/reactivation, scoped evidence and
redacted OWNER responses. A late-commit GET404 remains nonterminal. Legacy
NULL-provenance readings are not reassigned or promoted to proof of reception.

Challenges: catalog rendering must pin search_path; Hibernate SQL failures need
controlled identity-conflict translation; authorization must be rechecked when
an empty Zone changes Farm between reads; pool bounds must be checked before
connection acquisition. Disposable tests retain their failed intermediate runs.

State: Implemented in an uncommitted isolated backend candidate. Fresh focused
run: 60 new ZONE-SOURCE cases PASS, including 30 PostgreSQL cases, plus 122
FARM-SETUP regression cases PASS. This count is not the number of acceptance IDs
closed. Broad/separate integration outcomes and exact source binding belong to
the final implementation report, not historical C0 artifact-check totals.

Unresolved: full desktop/mobile UI acceptance, the unexecuted portions of the
70-row contract matrix, mixed-release writer inventory, production role/schema
readiness, real adapters, actual device/broker behavior and production rollback.
Do not infer physical publisher authentication, exactly-once ingestion, zero
data loss, agronomic accuracy or production readiness from these local tests.

## Evidence register proposal

- EVD-ZS002-BE-01: approval, immutable C0-v2 and remote/code/docs baseline binding.
- EVD-ZS002-BE-02: exact candidate manifest/full patch, raw source archive and
  strict apply/reverse/reconstruction checks.
- EVD-ZS002-BE-03: fresh named JUnit XML and before/after compiled-input hashes;
  distinguish focused, broad and fixture-role-specific runs.
- EVD-ZS002-BE-04: disposable SQL/catalog, limited runtime privileges, observed
  PostgreSQL lock waits, rollback/recovery and controlled timeout tests.
- EVD-ZS002-BE-05: preserved original 41 staged entries, task index zero,
  contract seals and external workspace comparison.
- EVD-ZS002-BE-06: 70-row acceptance coverage with explicit remaining protocols,
  release/rollback gates and frontend handoff.

Evidence root:
`E:/CTU/LuanVan/verification/zone-source-002-backend-implementation-2026-11-24/`.
No new commit, PR, deployment or live acceptance reference exists in this task.
