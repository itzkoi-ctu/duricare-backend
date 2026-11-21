# FARM-VIS-001 closure — exact TEST review request

**NOT_GRANTED.** Preparation is complete; execution requires HUMAN review of
`EXECUTION-RECORD.json` SHA-256 `661e4bb63ca08f7158eb941be790367787c12c1d46d6704b92535da35b3295f4`. Do not edit that record to fabricate approval;
store the HUMAN approval reference separately. No window is opened by this handoff.

Target: TEST Farm4, Supabase zvuwxyflrtvbgpjlnbxi/public, public API and UI in the
record. Image release-44677679370 and exact digest/4 Compose file hashes/mount hashes
are pinned. Layout expansion already exists and must NOT run again. Source catalog
mirror checks pass21; actual metadata-enabled TEST startup still NOT RUN.

Proposed operator changes: append only two approved env booleans, recreate same
image without build/pull; keep Knowledge/Import/mount/network/credentials unchanged;
then execute direct role negatives, two harmless layout operations/replays with
original geometry, one isolated synthetic Zone/provider/stream assignment and close
the assignment. No node, live mapping, readings, broker/publisher/provider/LLM call.

One shared1200s window starts immediately before env mutation AFTER public/read-only
preflight. No clock window exists until operator is ready. Runner <=70 HTTP attempts;
all operator allocations <=113 of the120 ceiling including startup/UI/readback.
No reset/refund, full sequence retry or replacement UUID after unknown outcome.

Normal proposed final state: metadata ON persistently, scoped writer OFF; unchanged
existing Farm placements; two receipts retained; synthetic Zone unplaced and source
unassigned with closed version1 history. Keep synthetic provider/stream because no
retire/delete API exists. No SQL cleanup or silent revert of receipts.

Review classification once: local timeout/in-flight probes do not constitute live
injection; actual-image rollback is a separate release gate; physical telemetry and
multi-provider lifecycle belong to FARM-VIS-002. Metadata assignment is not online
sensor acceptance. Final docs integration/visual acceptance remain HUMAN-owned.

Preparation-client public requests returned403 even for public csrf; backend loopback
returned200/401. Operator MUST pass public anonymous401 plus current ADMIN/OWNER200
before any change. No DNS/firewall/credential bypass is authorized. Stop on drift,
failed readiness, unknown outcome, unexpected auth success, non-REGISTRY_ONLY fixture
or budget expiry. Reviewed restore-OFF is separate operator fail-safe and cannot
resume/extend acceptance. If restored OFF, normal runtime enablement remains pending.

First safe operator command after copying reviewed folder, with NO mutation:
`sudo python3 operator_runtime.py`.
Then interactive public preflight:
`python3 acceptance_runner.py --preflight --output ./preflight-evidence`.
Do not execute the enable/acceptance commands until HUMAN approves the exact record.
