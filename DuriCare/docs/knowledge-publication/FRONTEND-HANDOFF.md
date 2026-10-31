# RAG-PUB-001A — API handoff for later review, not Prompt 04 dispatch

Frozen contract hash:
`d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`.
Schemas/routes/errors remain the approved nine-file packet at
`E:/CTU/LuanVan/verification/rag-pub-001-contract/`.
Separate approval/shared task record:
`E:/CTU/LuanVan/verification/rag-pub-001a-foundation/`.
No frontend chat was messaged, no FE code changed and Prompt 04 is not authorized.

## Implemented foundation surfaces

Enabled ADMIN bearer only; request-level role matcher runs before binding.
All new routes have no-store responses. API defaults off (503 after auth/role),
including empty/malformed body/path/query requests once the route matches. With API
enabled, schema readiness and persisted enabled ADMIN are checked; no client actor.
Refresh/logout CSRF and existing CORS/identity/legacy admin routes are unchanged.

Exact approved eleven routes are implemented in `PublicationController`:
head GET, publish POST, publication list/detail, retry/revoke POST, jobs list,
job detail with runPage/runSize, cleanup retry POST, events list and own-operation
receipt GET. Lists use database pagination/filter/count with deterministic sort.
Strict body fields/types, duplicate JSON keys/trailing documents, 16KiB body,
UTF-16 reason, safe expected versions and query multiplicity are validated locally.
401/403 keep existing auth envelopes; module errors use approved sanitized envelope.
Separate HUMAN clarification confirms disabled ADMIN JWT returns HTTP401 while
the persisted account/domain check returns403. The frozen acceptance packet is
unchanged; see HUMAN-AUTH-CLARIFICATION.json in the foundation evidence root.

Publish returns 202 with Location, exact PENDING manifest summary and QUEUED job;
it never means indexed/ACTIVE. Normal job runs are empty in A. Revoke returns200
after PG transaction, REVOKED/head clear and no cleanup job when no run existed.
Existing decision/review audit remains intact. Retry/cleanup-retry routes need
eligible FAILED history; normal A cannot generate such history by running a worker.
Status and diagnostics do not expose secrets/lease owner/private review data.

## Client recovery contract

- Use source head.version, separate revisionVersion and UUID requestId, not source
  Governance version or actor IDs. Read v0 head without causing a DB write.
- Keep exact requestId/body across uncertainty. Query own operation receipt or
  explicitly resend identical request; do not re-key/auto-increment/retry on409.
- Replay returns original status/IDs/snapshots with replayed=true, even after revoke.
  GET current head/detail before opening another action. Accepted202 is not ACTIVE.
- Preserve reason and modal/source/revision/session binding. Show stale/unknown
  state safely. Never route publication through legacy ingest or call embeddings.
- Separate APPROVED, PENDING, job state, REVOKED, cleanup failure and later ACTIVE.
  No new identity alias/source capability/user-selected actor or private OWNER API.

Fresh synthetic HTTP evidence/typed response fixtures live under
`E:/CTU/LuanVan/verification/rag-pub-001a-foundation/runs/20261030-120957-Regression/publication-http/`.
Use actual request/response fixture snapshots bound by the evidence manifest;
hash examples in the approved packet are specification data, not server receipts.
Current backend APIs are implemented in this uncommitted candidate, not available
in a released image. BE/FE agreement on the same approved packet still requires
explicit FE acknowledgement in its later authorized task. FE-003 remains independent.
