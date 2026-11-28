# IOTLAB-TARGETED-SYNC-001 — C0 review checklist

Packet is a proposal. Review all D01–D08 in CONTRACT.md together with API, schema comments,60-case matrix, FE mapping, examples and rollout. Exact aggregate is in ../CONTRACT-MANIFEST.json; it is generated over the11 normative files after all validations. No SQL/application/cloud execution or worktree provisioning has occurred.

Most consequential choices: (1) manual sample while global and mapping pollingOFF, explicitly changing acquisition authority only via a durable manual permit; (2) no scheduled checkpoint updates; (3) a sample is at most10 rows/4 physical provider HTTP/90s, not a full sync; (4) new private run storage with retained idempotency and cross-replica per-mapping slot; (5) no auto retry/resume and truthful partial/legacy collision results.

Approval requested only after the complete packet is prepared: D01–D08 exact hash and permission to provision E:/CTU/LuanVan/duricare-worktrees/iotlab-targeted-sync-001 on be/IOTLAB-TARGETED-SYNC-001 from reverified main d119597. The AGENTS.md rule is explicit: “worktree provisioning requires authorization.” No reuse/reset/stash/clean of other workspaces. Permission does not include actual provider requests, real migration/flag enablement/DB writes, staging/commit/push/PR/merge/deploy; those are later scopes.

If the human only approves C0 review preparation, stay here; do not treat a plan acknowledgement as approval of API/schema/paused-mapping authority. Retained docs root/revision is pinned; request a new shared packet only if HUMAN changes it or verification fails. The full implementation candidate will require its own review and publication approval.
