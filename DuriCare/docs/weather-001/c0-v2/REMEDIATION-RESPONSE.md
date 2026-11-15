# WEATHER-001 C0-v2 — response to independent F1/F2 review

Review evidence, not an extra normative decision. The authoritative changes are
in the manifest-listed contract/API/schema/provider/matrix/runbook/fixtures/record.
Original unapproved C0-v1 SHA
`d85ac625a5540d4213be2a4718a5ee395d53cc864b5a5cee6aa1cd1ca6495ff9`
and its15-file candidate/evidence remain byte-identical. New C0-v2 awaits review
and HUMAN D01–D08; no A–F code or real target action has started.

| Finding | C0-v2 correction | Evidence boundary |
| --- | --- | --- |
| F1/P2, archive final-hour gap | Logical [from,to) remains1..7 UTC days; upstream inclusive date(from)..date(to) covers2..8 dates. Rain from<t<=to, instantaneous from<=t<to. Store logical bounds and upstream dates separately; unused read-ahead discarded. Same body/attempt/quota caps | One-day/seven-day/adjacent fixtures complete, real missing/null final sample PARTIAL, unused-null sample irrelevant;90-day13-chunk plan. Synthetic geometry checks, not provider/PG execution |
| F2/P2, late commit changes later pages | New wx_query_snapshot stores the entire bounded ordered chosen IDs in one MVCC statement before page1; pages use stored ordinals, no reselect. Honest receipt time retained. Snapshot has explicit actor/farm/location/filter/hash/TTL/capacity; narrow expired cleanup | Synthetic two-session schedule reproduces old duplicate and preserves new pinned A/C selection. Actual two-PG-connection/barrier T06/T09/T38 tests remain NOT RUN |

Schema scope grows9→10 tables. Archive captures add explicit upstream start/end
dates; query snapshot table and restricted expiry function are proposals only.
First paged GET creates a bounded local snapshot on primary read-write DB; other
GET behavior/provider no-I/O and legacy wire contract remain unchanged. No
transaction/connection is held across page requests, no fetchedAt rename or
pre-commit sequence/timestamp watermark. First pages may legitimately differ
under the same knownAt after a late commit; their IDs pin exact selections.

Bounds: query snapshots3000 entries/512KiB,5/actor20/farm100 physical cluster rows,
24h nonrenewable expiry; cleanup only expired snapshots<=10/call, pinned owner/
search_path/ACL and no runtime direct DELETE/UPDATE/TRUNCATE. Snapshot limits may
return429; exceeding result/byte limits rejects400 without truncation. Payload cap
50MiB is not measured disk capacity. Acquisition/audit/receipts remain retained.
Evidence receipts own exact selected IDs/hashes/results and never depend on
transient snapshots, so expiry does not remove evidence.

Acceptance amended: T05/T12/T27 for provider envelope/boundaries/90-day completion;
T06/T09/T38 for pre-knownAt B received before page1, uncommitted until afterward,
once-only slots/original selection/receipt replay. T28/T42 also cover snapshot
admission/expiry/roles. All44 runtime rows remain NOT RUN. No AST/document model
check is presented as a PostgreSQL, startup, migration or application PASS.

No implementation defect closure claimed. Next is independent review of the new
exact packet, then HUMAN exact-packet D01–D08 approval for local A–F implementation.
