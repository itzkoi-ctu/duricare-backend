# GOV-002 / GOV-ID-001 / FE-GOV-002 deployment status

<!-- GOV-NEXT-SYNC-20261029 -->

## Latest FE remediation and next-phase reconciliation — 2026-10-29

The latest R8.6 candidate passed independent local/mock review with no remaining blocking finding in the reviewed scope. Its exact tested sources are now committed on the remote task branch at `a2386d1c4f9df95e2f795aa8803745f98a28d092` (MCP verified); FE main remains `de1fec81d7e8a59a57762a48220cc8de37ca1caa`. Merge/deployed R8.6 acceptance is not established. Earlier integrated FE/main deployment and this remediation are separate milestones.

The earlier deployment confirmation refers to the baseline release, not an independently verified R8.6 runtime. Manual UI testing subsequently used the HUMAN-confirmed DB-test website and a separate TEST source: 7 PASS / 6 PARTIAL / 1 SKIP / 2 NOT RUN. APPROVED and multi-reviewer/full identity acceptance remain incomplete. Historical backend regression results are not rerun here.

Next work is proposed RAG-PUB-001A/B, Agent integration, RAG-EVAL-001, then import/OCR. Exact API/schema/actor/revoke/legacy-merge contracts require human review; APPROVED still does not mean PUBLISHED. No current API/schema or deployment setting is changed.

See the local shared packet `DOCS_ROOT/KNOWLEDGE-NEXT-PHASES-2026-10-29.md` and `DOCS_ROOT/thesis/evidence/GOV-002/2026-10-29-R86-CLOSURE.md`. These new docs are local/unpublished; approved DOCS_REVISION remains 3903e3a3. No new contract approval or release permission.


Recorded: **2026-10-29, Asia/Bangkok**. Documentation update only. This dated
record supersedes earlier local-only / awaiting-PR status statements for these
tasks; their original implementation, test and review records remain historical.

## Deployment and integration evidence

The human reports: **“đã deploy GOV-ID-001 và FE GOV 002 cập nhập các docs liên quan”**.
Record the backend identity and frontend workflow as **DEPLOYED — HUMAN REPORTED**.
The deployment time, environment/URL, running image or bundle digest and exact
deployed revision were not supplied or independently inspected in this update.
The main revisions below identify integrated code, not verified runtime artifacts.
Independent production acceptance remains **NOT VERIFIED**.

Connected GitHub MCP read-only discovery on 2026-10-29 (Asia/Bangkok) confirmed:

| Repository / task | Integrated feature commit | Human-merged PR / main revision |
| --- | --- | --- |
| Backend GOV-002 + GOV-ID-001 | `0e5b283be8804a4c1d9c8a5599a401d78d5592b5` | [PR #17](https://github.com/itzkoi-ctu/duricare-backend/pull/17), merged 2026-10-28 22:49:24 +07:00; main [`b80d5ccf77dbdb4692b35730ff19b3bcbd353181`](https://github.com/itzkoi-ctu/duricare-backend/commit/b80d5ccf77dbdb4692b35730ff19b3bcbd353181) |
| Frontend FE-GOV-002 | `cac3e2ae5e8b8fe14ea657d596a046d419033594` | [PR #6](https://github.com/itzkoi-ctu/duricare-frontend/pull/6), merged 2026-10-29 00:53:14 +07:00; main [`de1fec81d7e8a59a57762a48220cc8de37ca1caa`](https://github.com/itzkoi-ctu/duricare-frontend/commit/de1fec81d7e8a59a57762a48220cc8de37ca1caa) |
| Shared documentation | Approved existing packet retained | Observed main `3903e3a3adc3e5a7dd74583012bdda32c618b995`; this follow-up is local and unpublished |

Chosen documentation baselines are the integrated BE/FE revisions above. Existing
implementation bases remain BE `d986b69a47c79c460a1739649223eaaed94f0c79` and
FE `2f9aaba9b28d3d4af99a8a55095636e07dafd5c3`; no worktree was rebased or switched.
Governance v1.1 and the approved identity addendum are unchanged. Discovery of
current main does not approve a different contract or a production operation.

## Delivered behavior and boundaries

- GOV-ID-001 supplies persisted `app_user.id` in login's `user.id` and `/api/auth/me`'s
  `id`, with existing email/role/farmId. Refresh stays token-only. Identity itself
  requires no database migration and grants no additional authority.
- GOV-002 implements submission, withdrawal, next revision, ADMIN coordination,
  reviewer assignment/reassignment and immutable professional decisions/audits.
- FE-GOV-002 provides author, ADMIN and assigned-reviewer interfaces using that
  contract. The human reports this frontend deployed.
- `APPROVED` remains a professional review outcome, **not `PUBLISHED`**.
  Publication, embedding/vector writes and making these revisions available to
  RAG are outside GOV-002. No publication phase is implied by deployment.
- Backend source defaults remain `ddl-auto=validate`, SQL initialization `never`,
  `source-identity.metadata-enabled=false`, `scoped-writer-enabled=false`.
  Runtime overrides were not inspected; the IOT-004 scoped switch remains gated.

## Migration evidence has a distinct target

The earlier authorized rehearsal applied `gov002_review_workflow_expansion`,
version `20261028152822`, to project `zvuwxyflrtvbgpjlnbxi`, schema `public`,
which the human explicitly designated as the **test project**. The recorded SQL
SHA-256 is `b93aa622c7ef9a9b5bc90e2f281414f989bb8d547ffbf99d2b0d253df310e126`.
Postchecks passed: schema ready; two new workflow tables, 26 columns,
18 constraints, 13 indexes and six triggers; denied browser grants; seven
existing-table counts/content fingerprints unchanged within that check's scope.

This does not identify the deployed backend's datasource or prove migration on
another environment. No migration was executed or queried again for this update.
See the historical [migration execution report](../../../../../verification/gov-002-supabase-test-run-2026-10-28/GOV-002-MIGRATION-TEST-REPORT.md).
Retain expansion tables, guards and immutable history after application; follow
[the rollout procedure](GOV-002-ROLLOUT.md) for separately authorized recovery.
Exact old-image rollback and zero-data-loss recovery are not established here.

## Test and review evidence

| Check | Recorded result / scope |
| --- | --- |
| Backend `identity-offline-04` | Historical PASS: 732 / 739 selected, 0 FAIL, 0 ERROR, 7 SKIP; 292 PostgreSQL-backed passes. Not rerun for this update |
| Backend `identity-focused-03` | Historical PASS: 99; includes 17 new mapping/persisted-HTTP cases. Not rerun |
| FE independent R8.2 static checks | Historical PASS: workflow 37/37, auth 44/44, sensor contract 119/119 |
| FE independent R8.2 mock browser suite | Historical PASS: nine scenes, including HTTP 500 reload preservation/retry |
| FE late-next-revision callback probe | Historical **FAIL**, exit 1: old source-A success navigates from B back to A |
| FE late-submit callback probe | Historical **FAIL**, exit 1: old source-A success closes B's new withdrawal dialog and loses input |
| FE merged-source inspection in this update | PASS: inspected pinned main modal/page files; the callback pattern behind the two findings is still present. No new browser execution |
| Fresh application build/unit/PG/browser tests | **NOT RUN** — documentation-only update |
| Real combined FE/BE acceptance, K39–K44, ID09/frontend ID11 | **NOT RUN by this update**; no new integration acceptance evidence supplied |
| Live deployed identity, runtime health, DB protections, exact artifact | **NOT VERIFIED independently**; deployment is human-reported |

The two callback reproductions remain an **open P2 follow-up**. In merged FE,
`KnowledgeNewRevisionModal.handleCreate` invokes `onSuccess`, then unconditionally
`onClose` and `navigate`. Submit/withdraw similarly continue to `onClose` after
`onSuccess`. The parent guards late revision updates but its `onClose` callbacks
still clear the current modal. A source guard in `onSuccess` alone does not bind
those other effects to the original operation/modal instance. These are synthetic
browser findings and source observations, not observed production incidents.
Deployment/merge does not close them; retain the existing nine passing scenes and
add both delayed-callback cases when Antigravity fixes this class.

Independent review: [R8.2 findings and evidence](../../../../../verification/fe-gov-002-r8-2-independent-review-2026-10-28/REVIEW.md).
Owner report remains an independent historical artifact, not rewritten by Codex.

## Remaining evidence and documentation handoff

Record the actual deployed BE/FE revision or artifact digest, target environment,
deployment timestamp and authorized smoke evidence when available. Keep real
identity/session/ownership verification and K39–K44 distinct from mocked UI tests.
Do not execute a migration or replay live workflow mutations to fill these gaps
without a separate authorized operational scope.

The shared docs checkout has pre-existing edits and is preserved. The ready-to-
review synchronization text is in [GOV-ID-001-SHARED-DOCS-SYNC.md](GOV-ID-001-SHARED-DOCS-SYNC.md),
covering CURRENT_STATUS, task status, API identity, chronology and thesis evidence.
This follow-up does not publish a new DOCS_REVISION or change board statuses.

Evidence ID: **EVD-GOV-RELEASE-20261029-01**. Local evidence directory:
`E:/CTU/LuanVan/verification/gov-release-docs-2026-10-29/` contains remote
responses, before/after manifests, preservation and documentation checks, plus
the complete documentation diff. Original backend staged contents and all
unrelated workspace files are compared before/after; no Git publication or
deployment action is part of this documentation task.
