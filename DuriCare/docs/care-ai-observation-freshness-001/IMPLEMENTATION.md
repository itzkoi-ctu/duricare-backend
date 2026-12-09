# CARE-AI-OBSERVATION-FRESHNESS-001 — bounded identical-telemetry policy

Task authorization: user requested correction after live smoke proved that repeating identical MQTT
measurements prevented activation. Branch codex/care-ai-observation-freshness-001, base
21f695eef56fbe2791c2fe976e9bb64c83550d72, existing clean task worktree reused. No worktree provisioned.

Keep the existing contextHash, resultHash, draftHash, original factsHash and captured evidence unchanged.
New captures append internal revalidation metadata with policy IDENTICAL_TELEMETRY_1, capture instant,
a hash of all non-observation decision facts, and at most eight compact observation anchors. An anchor
contains the original record identity/time, per-type captured maximum ID, a semantic/provenance hash
and a digest of the captured historical count/minimum/maximum/mean.
It stores no raw source identity evidence, private origin text or raw telemetry values in the adopted
anchor. The original private job context still contains the original observations and raw seven-day
summary that the model actually saw; no count or average is silently recalculated in that snapshot.

The original factsHash continues to cover raw observations. Only new internal revalidation metadata is
excluded from factsHash; the complete contextHash and adopted draftHash cover that metadata. Before final
job persistence, draft adoption and activation, the service re-collects the authorized current context.
All non-observation decision facts must match exactly: cohort/profile, cycle/history versions, ledger,
effective prior events, rules/envelope, request window and quality constraints. Existing exact-anchored
weather revalidation and governed source admission/locks remain separate and unchanged.

Telemetry is checked by one parameterized read returning at most one original row per captured type.
Original record basis/time must still match. Every newly visible record after the original observation,
or admitted after the captured per-type maximum ID, must have identical numeric value, sensor ID, unit,
observed unit, data basis, identity assurance/version, source/stream/assignment, time basis and signature/
identity-evidence references. Numeric spelling 65, 65.0 and 65.00 is normalized without numerical tolerance. Floating-point values
first retain their round-trip text before numeric normalization, so a genuinely different value below
display rounding is not collapsed by the float-to-numeric cast.
A changed value followed by the original value and a different late historical backfill still block.
Backfills already present at capture belong to the original evidence; the captured maximum ID prevents
misclassifying them as newly arrived data. Different/new/missing types, sensor routing/provenance changes,
original-row changes/removal and freshness-category changes remain stale. The guard is bounded to the
same 30-minute capture window. Rolling raw point counts/averages changing solely because identical
samples accumulate or the historical window advances do not invalidate the plan; they remain labelled
historical descriptive evidence, never calibrated measurements or a fertilizer deficit calculation.
The original seven-day window and captured maximum ID are used to re-read those same historical
statistics: edits/removal affecting the captured summary are detected, while new identical samples
and normal window expiry are excluded from that comparison. Numeric aggregate inputs are normalized
as numeric before averaging so the integrity digest does not depend on float summation order.

An exact comparison is deliberately conservative: even a small actual value change blocks. No invented
agronomic tolerance, averaging rule, unit conversion or soil calibration is added. Inserts after the
bounded transaction read are outside that read snapshot, as with the existing transaction design; this
is not an assertion of serializing future MQTT writes with a human acceptance forever.

Legacy captures/drafts lacking this policy retain strict original factsHash comparison. They are not
mutated, repaired or silently upgraded. A new proposal after rollout is required for the new behavior;
existing draft 728d4ca0-1bfe-4eb0-b71c-8d84a0c7ecd4 is left untouched in production.

No endpoint, request/response envelope, public error code, SQL object/migration, dependency, env, flag,
CI workflow or frontend code change. Only internal immutable capture/draft metadata is additive.
No LLM/provider retry, automatic adoption/activation, production pause/restart/deploy or quota reset.
There is no new actuator or numerical irrigation feature. Numeric fertilizer remains subject to a
professionally approved envelope and existing Java validation; its live gate is not closed by this fix.
