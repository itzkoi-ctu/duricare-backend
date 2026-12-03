# Proposed evaluation and thesis record

Task KNOWLEDGE-IMPORT-AI-001, C0 on3December2026. Motivation: reduce repetitive
excerpt/title/topic/stage entry while retaining reviewed source/provenance.
Source: existing deterministic extraction/manual editor creates DRAFT; no AI
selection lane yet. Planned contribution: source-block selection with server
reconstruction and explicit finite async/privacy/apply boundaries. Decisions
D01–D08, proposed API/private schema/design brief are not implementation results.

Status: Investigated/proposed. Java/PostgreSQL/provider/browser/performance/
semantic improvement NOT RUN. No Issue/PR/implementation commit assigned.
Stable IDs EVD-KIA-C0-BASELINE, -SOURCE, -FIXTURES, -BINDING, -DIFF, -SEAL
identify static artifacts, not expert-reviewed agricultural correctness.

Planned paired evaluation:7document strata (simple prose, multi-stage, fertilizer
tables/units, continuation conditions/exceptions, repeated headers/TOC,
multi-column extraction, unsuitable material). Use licensed/synthetic nonprivate
corpus, same exact extraction/selection, at least2reviewers and14document tasks
(2per stratum) as an initial pilot, counterbalance manual-first vs AI-first;
separate held-out files and reviewers' prior familiarity. These sample counts
are pilot proposals, not a claim statistical generalizability.

Collect per task raw start/end timestamps, pauses, completion time, metadata
fields typed/corrected, suggested excerpts accepted/edited/rejected, dropped
conditions/units, wrong classification/source selection, reviewer notes and
satisfaction1..5. Compare paired times as descriptive median/differences with
individual rows; report failures/exclusions, no invented percentage reduction.
Actual provider model/attempts/tokens/latency and measured/estimated/unknown cost
separately. Preserve canceled/no-suggestion/expired/invalid output tasks rather
than removing unfavorable results. Source exactness rate and semantic support
are separate metrics. Human experts produce gold labels only after actual
blinded review; C0 fixtures labeled PROVISIONAL_SYNTHETIC, not HUMAN_GOLD.

Future docs delta for same shared-doc owner: FEATURE_LOG new dated entry;
evidence/KNOWLEDGE-IMPORT-AI-001 README with exact source/base/contract/design/
test/production scope; API_CONTRACT/DATABASE/BACKEND_GUIDE planned addendum only
after approval, CURRENT_STATUS distinguishes contract/implemented/tested/released.
Canonical docs not edited here. No thesis claim of new agronomic knowledge,
automated expert validation, general PDF comprehension or quantified savings.

C0-v3 challenge/update: independent review found ambiguous escaping in canonical
JSON, incomplete shared-buffer CAS across tabs and role/RLS deployment mismatch.
Proposed remediation fixes exact byte vectors, shared read/compare/write IDB
transaction and explicit existing privileged-connection profile with honest RLS
limits. JWT refresh UX now preserves same-actor results before original TTL.
Status remains Proposed, runtime/model/semantic evaluation NOT RUN; findings are
contract gaps, not application regressions reproduced on an implementation.
