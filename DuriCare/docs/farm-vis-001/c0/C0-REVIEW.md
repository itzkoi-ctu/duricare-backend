# FARM-VIS-001 CONTRACT READY FOR HUMAN REVIEW — C0-v2

19 November 2026. This is C0, not A–E implementation. Source was read before the
proposal; no application/dependency/configuration/resource SQL changed, no service
started and no live SQL/provider call occurred. Worktree was expressly authorized
by the HUMAN prompt. No stage/commit/push/PR/merge/deploy.

## Decisions submitted as one exact packet

| Decision | Proposed choice requiring approval |
| --- | --- |
| D01 | One JDBC-owned Farm layout; integer10000 grid, <=200 Zones/items, overlap allowed, no read writes |
| D02 | Full snapshot + BIGINT decimal-string version tokens + exact UUID/actor/request-hash receipt; no lifetime save quota, immutable growing history |
| D03 | Preserve old Zone DTO/provisioning/date/history; neutral unknown area unit; stale references render-filtered; no new delete |
| D04 | Bounded ADMIN provider/stream list/detail and MQTT grammar GET; no secrets or implied adapter/publisher verification |
| D05 | Reuse stream assignment and explicit reactivation; no atomic exclusive swap; enabled-mode code/farm edits return 409 coordination gate |
| D06 | Current enabled ADMIN mutations; OWNER own-farm reads; EXPERT 403; anonymous/disabled/stale session 401 |
| D07 | Explicit additive SQL, JDBC not JPA, FV OFF default, read-only FV catalog guard, no silent FV migration; disclose legacy startup DDL |
| D08 |64 base acceptance IDs plus 6 D02 suffix cases (70 rows), staged local rollout; no live activation, publication or UI visual approval |

Two review-sensitive choices are intentional: area cannot be relabeled ha from a
fixture; existing code/Farm edits are gated while FV is ON rather than claiming a
coordinated firmware rename. HUMAN authorized removal of the C0-v1 lifetime save
cap and preparation of this successor proposal, not implementation approval.
Receipts have no automatic expiry/eviction: total storage/index history grows.
There is no lifetime save quota; technical signed BIGINT exhaustion still refuses
new saves while preserving exact old replays. New FARM-VIS versions are canonical JSON decimal strings; old/source
API versions stay unchanged. Retention/archival needs a separate reviewed contract.

## Completed / pending

- Historical C0-v1 preparation: main discovery all3 repos (no drift vs prompt), protected snapshots,
  new isolated worktree at backend 0b9aefe, source/API/startup inspection, 35 design
  artifact hash checks, immutable shared-doc fetch and relevant-section reading.
- Prepared: contract/API/SQL/authorization/acceptance/FE map/rollout/examples/baseline/
  source-reading index and this review summary. Normative packet file inventory
  and aggregate are sealed separately to avoid self-referential hashes.
- NOT IMPLEMENTED: packages A–E, new endpoints, actual migration/guards/JDBC services.
- NOT RUN: compile, Java tests, PostgreSQL/HTTP/startup/old-image/broad regression,
  real provider/device/LLM/Telegram/runtime/UI screenshot comparisons. Static text/
  JSON/hash checks are not functional acceptance. No production evidence fabricated.

## Compatibility observations

Existing FarmController is ADMIN-only; new own-farm header does not widen it.
ZoneResponse lacks variety/date while existing overview/Tree detail contains them.
Existing Zone service uses last-write-wins and has limited validation/error mapping;
the new layout CAS must not be claimed to solve Zone metadata concurrency.
SourceRegistry is POST-only at baseline; current source history is Zone scoped and
bounded 200. SourceRoutingService already preserves disabled mappings unless explicit
reactivation; latest closed assignment version must be discoverable for selection.
Its node-retirement recheck is a narrow proposed delta, with concurrent tests required.
MQTT disable removes provenance routing, not unsigned ingestion. JPA validate is
already default, while older SKILL and startup comments still mention update.
Some privacy/soil initializers still mutate old catalog; no blanket read-only startup claim.

## Review/release gates

HUMAN approves D01–D08 against the exact normative digest, then A–E may proceed in
this task worktree with offline/disposable tests. Material contract changes require
a successor packet, never rewriting an approved packet under the old digest.
Implementation results need their own exact-diff HUMAN approval before Git. Live
migration/enablement, old-writer coordination and UI design approval remain separate.

Suggested later review decomposition: (1) C0 approved packet, (2) layout/schema/guards,
(3) source discovery and compatibility, (4) regression/evidence/docs follow-up.
No commits or PRs have been created. Historical C0 evidence ID `EVD-FARM-VIS-001-C0-20261119`.
C0-v2 remediation evidence ID `EVD-FARM-VIS-001-C0V2-20261119`; original packet/evidence
is retained separately. All 70 runtime acceptance rows remain NOT RUN.
