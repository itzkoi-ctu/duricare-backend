# ZONE-SOURCE-002 protocol successor — 25 November 2026

The approved eleven-file C0-v2 packet remains unchanged:
`a426efbef55602d8420b1eb3dc60c2e001912426f13bc15fd5afd2f96689c885`.
This successor continues the independent review of the initial 41-file candidate;
it does not replace that reviewed packet or assert full activation readiness.

## Three reproduced gaps corrected

- Foreign Sensor history authorization now runs against existing Sensor/Zone/Farm
  tables before feature/schema disclosure, and repeats inside the read transaction.
  The former Gate-OFF 503 for a foreign Sensor now returns 403.
- An IoTLab stream whose latest current or closed assignment belongs to another
  Sensor returns the required `ZS_HANDOFF_REVIEW_REQUIRED` conflict. No pending
  observations are reassigned and no administrator reactivation is inferred.
- A request waiting for target locks compares the original Farm with the fresh
  locked target Farm. A concurrently moved Zone yields a target conflict and no
  assignment/receipt. The previous implementation could accept the changed Farm.

These fixes change only ZoneSourceReader and ZoneSourceService. No API field,
dependency, schema, catalog hash, ingestion algorithm or runtime setting changed.

## New test structure and evidence

ZoneSourceProtocolHttpTest uses real security/JWT/controllers/services plus
disposable PostgreSQL. ZoneSourceProtocolConcurrencyTest records actual backend
PIDs, row-lock SQL and numeric binds across new/legacy assignment, configuration,
no-op, disable and binding paths. ZoneSourceProtocolRecoveryTest injects failures
after actual writes, creates real PostgreSQL deadlocks, terminates only its own
fixture backend and models an acknowledgement lost after a real commit.
ZoneSourceProtocolSupport contains only test instrumentation. The existing
integration fixture gains an overridable test-only Hikari pool constructor.

The loopback response-loss test bridges to MockMvc and deliberately drops the
socket after commit. It does not start the production servlet container. Two
independent service objects and actual PostgreSQL connections are used for the
same-actor/UUID race; two deployed JVM replicas were not started. The oversized
receipt test injects an invalid server-side DTO after a real registry insert to
prove rollback; it does not claim a legal client request produces that size.
Test snapshots exclude PostgreSQL sequences; no rollback of sequence increments
is claimed. There are no real provider, broker, Telegram or LLM requests.

The source-bound final ZoneSource cohort has 132 PASS, 0 FAIL/ERROR/SKIP,
including 72 new cases and the original 60. Fresh FARM-SETUP has 122 PASS and
Source/MQTT/IoTLab/security/Farm Visual/OWNER regression has 393 PASS.
Further consumer/JAR results, named XML, full diff, manifest, composite acceptance
status and exact hashes are in the external successor report/seal. Earlier failed
development runs are retained separately and never counted as a passing final run.

## Remaining gates

Keep `ZONE_SOURCE_ENABLED=false`. Partial composites stay NOT RUN in the
successor matrix even when some assertions pass. Complete acquisition-dispatch
and MQTT switch barriers, remaining privacy/validation/recovery permutations,
actual prior/current image OFF/ON migration/rollback, real writer inventory/drain,
single-poller acceptance and FE UI01–15 remain separate gates. A Maven JAR build
does not satisfy image or runtime acceptance. The historical broad run has
1623 PASS / 16 FAIL / 14 SKIP, with the same sixteen failures on the baseline;
it is not rerun or relabeled green by this continuation.

The expansion SQL and rollback runbook remain inert approved-review artifacts.
No real migration, runtime activation, stage, commit, push, deployment, shared-doc
edit or volume deletion is authorized or performed. The original backend's
41 staged entries must remain byte-identical.
