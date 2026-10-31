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


## Post-publication documentation follow-up — 2026-10-31

Foundation is implemented, tested and pushed at backend `e078881f6cfa438a36150cbfb4f4a394fb39c8e5` on `be/RAG-PUB-001A-foundation` (42 reviewed files). HUMAN authorized commit/push after review. It is **not merged or deployed**: freshly observed backend main remains `b80d5ccf77dbdb4692b35730ff19b3bcbd353181`. FE main is `d08482238f45d30d87a1f052bf7df84eb50479dd` (R8.6 integrated); docs main remains `3903e3a3adc3e5a7dd74583012bdda32c618b995`. Existing docs commits13705fec/ac9bcae remain reference-only, not integrated.

HUMAN approved D01–D06 of packet `d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`, recorded separately from its frozen proposal files; disabled bearer retains401 and domain forbidden403. No normative file is rewritten. See [foundation source](https://github.com/itzkoi-ctu/duricare-backend/blob/e078881f6cfa438a36150cbfb4f4a394fb39c8e5/DuriCare/docs/knowledge-publication/RAG-PUB-001A-IMPLEMENTATION-REPORT.md) and [current sanitized evidence](E:/CTU/LuanVan/docs/ai/thesis/evidence/RAG-PUB-001A/2026-10-31-summary.json).

Final offline regression: **789 PASS,0 FAIL,0 ERROR,2 SKIP /791**, run20261031-135748-Regression; focused57 PASS/1 SKIP /58. Counts overlap and must not be added. PostgreSQL17.11 disposable loopback DB, non-superuser/non-BYPASSRLS role, mocked providers, stable source hashes. Independent P2 unsupported-media500 defect was reproduced, then corrected to400 invalid_request with red/green regression. Two broad skips: opt-in browser evidence and pristine catalog capture. Live suites, DuriCareApplicationTests, production migration/image/backup restore and deployed acceptance NOT RUN. Prior788 PASS/2 SKIP and Docker-unavailable statements are historical; rerun closed that local test gate.

Worker, activation, governed retrieval and publication FE remain unimplemented; four flags default false. New image requires explicit expansion before startup even with flags off; automatic DDL is forbidden. No production migration or release authority follows. P0 manual16 stays7 PASS/6 PARTIAL/1 SKIP/2 NOT RUN; scientific/semantic RAG quality remains unevaluated. Prompt03/04 require explicit scope authorization and the same pinned contract/foundation; no task was dispatched.

This addendum is a new uncommitted documentation follow-up after e078881. Earlier NOT RUN/uncommitted/Git authority statements above retain their dated scope. Current test and push evidence supersede those old gates; no merge/release or future package authority is inferred.


## CRLF source correction follow-up — 2026-10-31

The generator and release SQL now normalize both actual and expected verifier
text in the three outer authentication checks using chr(13)/chr(10). Embedded
verifier/catalog bodies and security checks are unchanged. A narrow .gitattributes
rule keeps the release SQL at LF; arbitrary whole-script CRLF conversion remains
unsupported because catalog function definitions are pinned. Six new migration
cases cover stored/expected LF/CRLF, CRLF publication-verifier repeat and rejection
of altered bodies. Latest focused suite: 63 PASS/1 SKIP,
0 FAIL/ERROR /64 total, disposable PG; source hashes stable. Broad789
PASS/2 SKIP remains the prior source revision, not a rerun on this correction.
The initial new-test attempt had4 connection errors while Docker was off; retained
separately, not counted as a red behavioral proof. The preceding independent
probe reproduced the original CRLF-script failure and verified the SQL correction.

Corrected public SQL was already applied to HUMAN-confirmed Supabase TEST project
zvuwxyflrtvbgpjlnbxi, migration20261031114530. Catalog verifier returnedNULL;
five new tables have RLS and0 rows; inspected Governance row counts unchanged.
This is TEST expansion evidence, not deployed/backend/production acceptance.
Source/generator correction is currently uncommitted after e078881; requires review
and separate Git approval. Report/diff/evidence:
E:/CTU/LuanVan/verification/rag-pub-001a-crlf-source-fix-2026-10-31/.
No new remote migration, feature activation, provider or deploy in this source task.
