# CROP CARE PLAN 001 Proposed contract

Stage C0, 2026-12-07 Asia/Bangkok. Owner CODEX_BE; frontend ANTIGRAVITY_FE. Planning approval in chat authorizes this proposal, not its API/schema decisions or implementation. D01–D08 require HUMAN exact-packet review. No agronomic rule is professionally approved by this packet.

## Decisions for review

| ID | Proposed choice | Consequence |
|---|---|---|
| D01 | MVP: one homogeneous cohort per Zone, manual care calendar plus rule-based fertilizer draft; default 30-day preview, maximum 90 days | Mixed ages/varieties require separate Zones or later cohort feature. Manual scheduling works without AI. No daily fertilizing assumption. |
| D02 | Explicit real tree count/planting date, immutable profile and rule snapshots, one shared nutrition cycle per Zone | A representative Tree is never interpreted as a census. No automatic density-from-area estimate. Missing applicability facts block quantitative advice. |
| D03 | Java BigDecimal calculator; only expert-approved immutable recipe/rule revisions may produce quantities | RAG/LLM cannot select an arbitrary point within a dose range, change limits, invent a recipe or turn raw mg/kg readings into a dose. |
| D04 | Human accepts exact draft hash; atomic activation creates future tasks and nutrient reservations | Approval is a scheduling decision, not proof of agricultural efficacy. Timeout recovery uses same actor/UUID/body. |
| D05 | Dedicated structured execution ledger and append-only corrections, with managed CareLog projection | Scheduled tasks never count as completed. Legacy fertilizer notes require explicit reconciliation; protected managed logs cannot be edited/deleted via legacy API. |
| D06 | Daily deterministic checks propose REVIEW/HOLD, do not silently change dates or quantities | Fresh weather/sensor evidence is contextual; unsupported/missing/synthetic data cannot produce a field-ready decision. No background LLM. |
| D07 | Separate opt-in care reminder subscription/outbox using existing verified private Telegram binding | HARD/AGENTIC contracts remain unchanged. No alert fabrication, common-channel send or delivery exactly-once claim. |
| D08 | Additive explicit migration, new flags OFF, design approval and isolated protocols before runtime | Existing MQTT/IoTLab/alerts/import remain untouched. Pump/valve/fertilizer actuation and simulated command execution are outside this task. |

## Scope and roles

ADMIN and OWNER can read/write plans and record actual work only inside their authorized Farm/Zone. ADMIN must specify Farm explicitly; OWNER cannot override own Farm. Recheck persisted actor/account authorization inside every transaction and after queued work. EXPERT retains knowledge governance access, gains no Farm access from this feature. Agronomic review is a separate signed artifact/rule preparation workflow, not a new EXPERT operational endpoint.

Care activities: FERTILIZE, IRRIGATION_CHECK, INSPECT, OTHER. IRRIGATION_CHECK means a reminder to inspect/decide; no computed watering volume or actuation. Manual OTHER/INSPECT tasks may be scheduled without a fertilizer rule; numeric fertilizer scheduling requires the approved rule path. No pesticide/lime/foliar/organic fertilizer prescription in MVP. No automatic hourly fertigation or mixed-age optimization.

One Zone has at most one open nutrition cycle; cycle interval [startDate, startDate.plusYears(1)) in Asia/Ho_Chi_Minh, leap day clamped by Java LocalDate.plusYears semantics. This is a documented bookkeeping interval, not a new biological law. An adjacent new cycle never restores last year's consumed allowance inside the old cycle. All plans in a cycle share reservations/actual totals. A 30-day preview is only a window over this cycle, never a newly replenished annual budget.

## Profile and nutrition inputs

Required for quantitative drafts: Farm/Zone identity; explicit homogeneous cohort declaration; actual treeCount 1..100000; variety; plantingDate; confirmed current growth stage; ruleRevisionId; nutrition cycle; product label composition and application route required by that rule; completed application baseline for the cycle with reconciliation evidence/confirmedKnownNoApplications. Age uses civil dates and the rule's age convention, not rounded millis/365. Cohort/profile changes invalidate pending drafts. Source unit must explicitly distinguish N, P2O5 and K2O from elemental P/K; no silent conversion.

Lab results, label evidence and field observations retain origin, dates and applicability. Raw telemetry is not equivalent to calibrated lab analysis. SYNTHETIC_TEST/UNSPECIFIED/unknown assurance cannot justify field dosage. A generic published guide alone does not select an exact dose or an arbitrary recurring interval.

Bounds (technical, not agronomic): one Zone/request; 256 KiB request; 100 tasks/plan; 90-day horizon; 1,000 existing tasks scanned per cycle maximum with fail-closed pagination/review if exceeded (not an operations lifetime cap); strings NFC, trim, no NUL/control/unpaired surrogate, title 160 UTF-16, note 2000; up to 20 product lines/task, 20 evidence refs. These proposal limits require D01–D08 approval. No TTL/delete/reset of operation receipts.

## Plan and task lifecycle

Plan DRAFT -> ACTIVE by explicit acceptance; DRAFT may be revised or cancelled; ACTIVE may be cancelled or atomically superseded. Immutable revisions retain approved content, citations, numeric trace and input hashes. ACTIVE future task changes create a new draft and explicit acceptance; no in-place silent edits. Supersession marks only unfinished old tasks cancelled, releases their reservations and creates replacements in one transaction. Completed tasks/executions remain linked to their original revision. Cancelled plans keep completed tasks.

Task states SCHEDULED, COMPLETED, SKIPPED, CANCELLED. Due/overdue/eligibility are computed views, never proof of completion. A reschedule is an explicit same-task date change with new version/audit, within cycle and rule's permitted application window and spacing; otherwise use a revised plan. Skip/cancel release remaining reservation. Completion can occur from SCHEDULED even if overdue; actual time must not be future and must lie in the cycle. Future-work intent cannot use COMPLETE.

Completion records actual product/amount/count, not just the planned quantity. Actuals above planned quantities are recorded truthfully within technical bounds, flag OVER_BUDGET/NEEDS_REVIEW and block further quantitative activation until reconciled; do not discard real work or silently clamp actuals. A completed task cannot be completed twice. Append-only corrections identify the execution being replaced and recompute ledger atomically; no double counting the original and its correction.

## Daily conditions

Eligibility UNASSESSED, REVIEW_REQUIRED, HOLD, NO_BLOCKING_RULE_FOUND. The last label is not a guarantee of safety or an irrigation command. NO_BLOCKING_RULE_FOUND requires a signed rule covering required checks and fresh eligible evidence; otherwise REVIEW_REQUIRED/HOLD. Only existing verified snapshots are read; do not trigger new provider calls as part of the daily loop. Check timestamps, forecast versus observed rain, applicability and provenance. No invented rain/pH thresholds. Weather/day-rule failures never auto-reschedule or increase dose. The scheduled due date and historical completed state remain intact.

Source revocation, rule withdrawal, changed stage/profile, unreconciled legacy fertilizer history and expired evidence suspend future numeric recommendations/reminders needing those facts. Preserve completed records and receipts; display a reason and require revised review.

## Operational boundaries

No success inferred from version+1, transport write or empty operation readback. No transaction/connection spans HTTP calls or model/provider/Telegram I/O. No autonomous creation of ACTIVE plans by chat tools/schedulers. No new scope bypass. Planned feature is not proof of yield improvement or AI accuracy.

Numeric cycle freezes cohort count/identity after first activation. Every reservation/execution retains count, per-tree contribution and total contribution. Compare total consumed/reserved against the cycle's reviewed total ceiling (per-tree ceiling times its frozen actual count); never mix per-tree and Zone totals. A different count requires reviewed transition and cannot erase already consumed nutrients.
