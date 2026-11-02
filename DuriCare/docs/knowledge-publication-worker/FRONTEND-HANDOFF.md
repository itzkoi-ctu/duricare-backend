# RAG-PUB-001B — backend worker state handoff

For later HUMAN/FE review only. Prompt04 is not dispatched or authorized here.
Use the unchanged approved API/JSON-schema packet at
`E:/CTU/LuanVan/verification/rag-pub-001-contract`, SHA256
`d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`.
Separate approvals and exact task evidence:
`E:/CTU/LuanVan/verification/rag-pub-001b-worker/SHARED-TASK-RECORD.json`.

## Availability and actual candidate behavior

No route/DTO/error code was added in B; all eleven ADMIN routes from A remain.
Disabled ADMIN bearer remains HTTP401, persisted domain forbidden403 under the
separate HUMAN clarification. Private OWNER/EXPERT/Governance access is unchanged.
API defaults off; worker defaults off; reader/activation opt-in fails startup.
Enabled worker requires explicit verified adapter bindings and B schema readiness.
This candidate is uncommitted and is not evidence of a deployed API.

| Operation/state | Actual behavior in fixtures | UI implication |
| --- | --- | --- |
| Publish202 | Original PENDING/QUEUED receipt, durable job; never an activation acknowledgement | Keep APPROVED separate from publication/job state |
| Claim | New run UUID/fence/claimCount, RUNNING phase; no head.version bump | Poll existing job detail with runPage/runSize; do not infer permission from fence |
| Verified with gate/flag off | WAITING_GATE, phase ACTIVATE, lease cleared, run VERIFIED+receipt hash, publication PENDING | Display waiting, not success/ACTIVE |
| Transient failure | RETRY_WAIT with PG due time and controlled code, max5 claims/job | GET polling only; do not issue mutation/re-key as a timer |
| Permanent/budget failure | FAILED; original manifest/generation retained | Explicit ADMIN retry with current head.version/reason creates linked new job |
| Revoke200 | PG REVOKED/head pointer cleared/index cancelled before vector deletion; cleanup may remain queued/failed | Acknowledge revoke independently of cleanup outcome |
| Cleanup retry202 | New CLEANUP job with same target; no reindex/reactivation | Keep cleanup errors separate from publication status |
| Replacement/ACTIVE | PG transaction logic tested with fixture-only activation flag+gate overrides | This is test-only; current runtime cannot enable governed activation |

Existing endpoints for status/readback:

```text
GET /api/admin/knowledge/publications/{publicationId}
GET /api/admin/knowledge/publications/{publicationId}/jobs?page=0&size=20
GET /api/admin/knowledge/publication-jobs/{jobId}?runPage=0&runSize=20
GET /api/admin/knowledge/publications/{publicationId}/events?page=0&size=20
GET /api/admin/knowledge/publication-operations/{requestId}
```

GETs do not claim/retry jobs. Keep source/revision/head/modal-session binding;
409 requires readback/reconfirmation, never automatic version increment. Timeout
keeps the original requestId/body; operation receipt remains the original commit
snapshot even after worker progress, replacement or revoke. Read current detail/head
separately. SUCCEEDED job does not imply the publication is still ACTIVE.

Fresh synthetic HTTP snapshots are retained per completed run under
`E:/CTU/LuanVan/verification/rag-pub-001b-worker/runs/*/worker-http/`
and `publication-http/`, with JUnit names/source hashes in the run manifest.
Worker assertions also inspect actual PG run/job/head/audit values; they are not
all separate HTTP polling assertions. Fixture ACTIVE/replacement snapshots are
explicitly test-only and must never become mocked evidence of deployed availability.
No vector/proof payload, raw provider error, account identity or lease owner is
added to DTO diagnostics. No browser/visual/localization/FE-003 test was run here;
existing frontend worktrees are preserved, not updated by this handoff.
