# WEATHER-001 C0-v2 remediation report

**WEATHER-001 BLOCKED — CONTRACT OR DATA SEMANTICS**

C0-v2 amendments for independent findings F1/F2 are ready for another contract
review. HUMAN D01–D08 approval remains PENDING; A–F is NOT STARTED under prompt§5.
This report covers proposal changes, not application-failure repair or runtime
readiness. No production approval was sought/needed for these C0 edits.

New exact packet: **18 normative files**, SHA256
`5c9f680599d66c050e4eeda69c7ee92c662710b5d19bc7b743894b322856c0e5`.
CONTRACT-MANIFEST.json pins raw hashes/sizes; digest is SHA256 of sorted UTF-8
path+TAB+rawSHA256+LF rows, excluding manifest itself. Review copy:
`E:/CTU/LuanVan/verification/weather-001-c0-v2-remediation-2026-11-14/packet-final`.

Supersedes unapproved C0-v1 `d85ac625a5540d4213be2a4718a5ee395d53cc864b5a5cee6aa1cd1ca6495ff9`. Its11 normative files,15-file
candidate,533 source inputs and30 evidence artifacts were verified before edits;
old c0 directory, old verification evidence and entry snapshot remain unchanged.
New work is isolated under c0-v2 in the same authorized worktree/branch. Exact
authority: current HUMAN independent review message, recorded REVIEW-AUTHORITY.md.

## Baseline / permission / preservation

Fresh connected GitHub MCP entry/final discovery:

| Repository | Observed main / chosen context |
| --- | --- |
| Backend |24ded99ad8418e057db190bee45b931d0bda2ef2 — fixed task baseline retained |
| Docs |69a5db9bcf0e7e284387b12b1e3afd58a560222b — observed only |
| Frontend |dcc2d94a0d097cf56e9d6cd829d7cd4ad5491198 — read-only context |

No remote drift from independent review observations; no pull/rebase/reset. General
approved shared context3903e3a3adc3e5a7dd74583012bdda32c618b995 reused:18 file hashes
plus exact ARCHITECTURE bytes checked. Latest docs main is not weather approval.
Applicable AGENTS/baseline policy/SKILL reloaded. No worktree provision this turn.
Worktree:`E:/CTU/LuanVan/duricare-worktrees/weather-001-history-persistence`; branch be/WEATHER-001-history-persistence; task index0.
533 application/pom/instruction raw hashes unchanged; no tracked source/config/
resource/dependency/test/CI/CD/FE edit. Runtime/image/database/flags NOT INSPECTED.

PROTECTION.json:31 accessible repositories/worktrees unchanged, plus2 external C:
entries marked NOT READ (not claimed source-verified). Original backend41 staged
paths and exact binary staged diff unchanged, SHA256
`9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb`.
Protected73dc/ebc8 excluded without inspection. No staged work altered anywhere.

## F1 — archive read-ahead

Addressed in proposal: logical [from,to) remains1..7 complete UTC days; upstream
inclusive date(from)..date(to) is2..8 UTC dates. Precipitation labels from<t<=to
include the final preceding-hour interval; instant variables use from<=t<to.
Discard unused read-ahead. Logical bounds and upstream dates are stored separately
in proposed capture fields. Do not shift/synthesize rainfall or advance a missing
boundary. Null/absent required final sample stays PARTIAL, max3 attempts per chunk.

Fixture/model checks: complete one-day24 hours, seven-day168, adjacent chunks
disjoint/complete336; missing/null final hour167/168 remains PARTIAL/no checkpoint;
null unused read-ahead does not block a complete chunk. Ninety-day plan13 chunks
(12*7+6),13 calls,103 upstream date-days/2472 raw timestamps/9888 variable slots,
2160 distinct rain intervals through final boundary. Max39 attempts, unchanged
10/min200/day reservations,2MiB/1000-points/5000-slots per response. No extra
boundary-only request/fourteenth chunk/refund. Evaluation clock2026-11-22 is a
declared synthetic fixture clock, not a future execution/event date.

## F2 — freeze selected results

Addressed in proposal: wx_query_snapshot adds a tenth table. First paged history/
forecast request takes a short READ COMMITTED transaction, control-row0 admission,
then one MVCC INSERT...SELECT materializes full ordered IDs. Commit before page1;
all pages read that immutable selection by ordinal, never re-run latest-under-
knownAt. No open DB transaction/connection across requests, no renamed fetchedAt
or pre-commit UUID/sequence/timestamp claimed as a visibility watermark. A new
cursorless query may differ under the same knownAt after a late commit.

Snapshot caps3000 entries/512KiB,5/actor20/farm100 physical rows;24h fixed expiry,
no extension or unexpired eviction. First paged GET needs primary read-write DB
for transient storage; no provider/business-data mutation. Cursor binds actor,
farm/location/filter/knownAt/snapshot/hash/limit/ordinal/expiry and is reauthorized
on every page. Defaults stay pinned, including after coordinate change. Capacity
429, excessive selection400/no prefix truncation, expired cursor400/no automatic
new selection, integrity/store failure503. Lock250ms/statement2s bounds proposed.

Restricted definer function deletes only<=10 expired query snapshots/call under
control row0, at most once/minute/replica and per first-page admission while history
ON. Pin body/owner/search_path/ACL; PUBLIC EXECUTE revoked and no direct runtime
UPDATE/DELETE/TRUNCATE. Acquisition/audit/evidence retained. Payload cap50MiB excludes
unmeasured storage/index overhead. Receipts own exact IDs/hashes/results; transient
expiry/deletion never changes their replay or Knowledge Gate A/B.

Synthetic F2 schedule reproduces original duplicate (A then late-committed B for
the same logical slot) and demonstrates pinned A/C pages once each,4mm original
receipt versus5mm for a separately started later query. It is a list/clock model,
**not actual two-connection PostgreSQL evidence**. T06/T09/T38 specify that real
late-commit interleaving with independent connections/barriers after approval.

## Actual checks and untested scope

| Check | Result / scope |
| --- | --- |
| Baseline/main/shared/current source/old packet binding | PASS; ENTRY-PROOF, REMOTE-ENTRY/FINAL, PROPOSAL-CHECKS |
| New document/JSON/fixture/arithmetic/interleaving/hash checks | 53 PASS; artifact/model checks only |
| Original C0-v1 synthetic promises | FAIL reproduced:167/168 hours; duplicate logical slot. Reproducer assertions PASS means defect reproduced, not readiness |
| Exact diff/whitespace/apply/reverse/raw reconstruction | Final PASS required and recorded DIFF-CHECKS.json / FINAL-SEAL.json |
| Protected accessible workspaces + original41 staged diff | PASS; PROTECTION.json; external2 source NOT READ |
| Java compile/unit/API/integration/PostgreSQL/two-connection/startup/catalog/role/migration/old-image | NOT RUN; no A–F implementation or contract approval |
| T01–T44 |44 NOT RUN; T05/T12/T27/T06/T09/T38 expanded, T28/T42 supporting bounds/ACL expanded |
| Existing weather/overview/pool/auth/broad regressions | NOT RUN this remediation; no historical results credited |
| Provider data/LLM/MQTT/IoTLab/Telegram/live DB/deployment | NOT RUN,0 data/service calls |
| SKIP | None of the artifact checks skipped; runtime checks are NOT RUN, not SKIP/PASS |

Official archive/PG isolation documentation reviewed only. Sources cited in
PROVIDER-SEMANTICS.md. Fixtures are synthetic, not captured upstream payloads.
No weather accuracy, station measurement, agronomic efficacy, actual MVCC/query
performance, schema safety or capacity claim follows. SQL remains docs-only,
not a generated/executed migration; no catalog hash learned from a real DB.

## Files and full diff

23 new c0-v2 document/fixture paths, alongside15 unchanged c0-v1 paths;
full baseline candidate is38 untracked docs/fixtures,0 staged and0 tracked edits.
CHANGED-FILES.json pins all38 raw hashes; NEW-C0-V2-FILES.json isolates23 additions.
candidate.patch is the full38-file diff; c0-v2-additions.patch isolates additions;
contract-v1-to-v2.patch is a normative semantic comparison on a virtual packet
(not a patch to apply over the actual old c0 directory). Exact hashes/reconstruction
are in DIFF-CHECKS.json and FINAL-SEAL.json. All verification outputs under:
`E:/CTU/LuanVan/verification/weather-001-c0-v2-remediation-2026-11-14`.

- `DuriCare/docs/weather-001/c0-v2/API-ADDENDUM.md`
- `DuriCare/docs/weather-001/c0-v2/CONTRACT-MANIFEST.json`
- `DuriCare/docs/weather-001/c0-v2/DOCS-THESIS-FOLLOWUP.md`
- `DuriCare/docs/weather-001/c0-v2/FIXTURE-MANIFEST.json`
- `DuriCare/docs/weather-001/c0-v2/PROVIDER-SEMANTICS.md`
- `DuriCare/docs/weather-001/c0-v2/REMEDIATION-RESPONSE.md`
- `DuriCare/docs/weather-001/c0-v2/SCHEMA-PROPOSAL.sql`
- `DuriCare/docs/weather-001/c0-v2/SHARED-TASK-RECORD.json`
- `DuriCare/docs/weather-001/c0-v2/SOURCE-INSPECTION.md`
- `DuriCare/docs/weather-001/c0-v2/WEATHER-001-ACCEPTANCE-MATRIX.md`
- `DuriCare/docs/weather-001/c0-v2/WEATHER-001-CONTRACT.md`
- `DuriCare/docs/weather-001/c0-v2/WEATHER-001-IMPLEMENTATION-REPORT.md`
- `DuriCare/docs/weather-001/c0-v2/WEATHER-001-RELEASE-RUNBOOK.md`
- `DuriCare/docs/weather-001/c0-v2/examples.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/archive-90-day-plan.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-adjacent.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-boundary-absent.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-boundary-null.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-one-day.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-synthetic.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-unused-null.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/forecast-synthetic.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/pagination-late-commit.json`

## Remaining gates / compatibility / handoff

Independent review of new exact18-file packet, then HUMAN D01–D08 approval needed
before A–F. F1/F2 addressed at proposal level only; actual behavior unverified.
Keep import/Knowledge/IoT/legacy weather/API/FE behavior and pool fix untouched.
Four weather flags still proposed false/unimplemented; **no env addition needed
for C0**. Reader/collector/backfill/AI runtime activation not performed.

After exact approval, continue already-authorized local A–F/offline/disposable
work in this worktree. Need10-table schema/catalog/generator/LF-CRLF/ACL matrix,
actual two-connection late-commit snapshot/receipt tests, boundary/chunk/checkpoint
HTTP fixtures, preserved legacy/pool/auth/broad regressions. Real release still
needs target/topology/role/storage/provider-plan/attribution/quota evidence and
separate exact migration/deployment/enablement authorization. No claim of universal
rollback or zero data loss; disable/drain/fence all writers, keep additive schema,
acquisition/evidence/history and use only a compatibility-tested old image.

DOCS-THESIS-FOLLOWUP.md and shared-docs.patch contain10 append-only proposals against
approved3903e3a3… context, not automatic edits to latest main or dirty docs checkout.
New EVD-WEATHER-001-C0-V2 IDs preserve prior evidence history. No stage/commit/push,
PR/merge, provider probe, application start, real migration/backfill, deployment,
volume deletion or canonical docs edit. Next is review of the exact new hash.
