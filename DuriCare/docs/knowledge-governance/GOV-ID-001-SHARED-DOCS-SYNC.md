# GOV-ID-001 shared documentation synchronization candidate

<!-- GOV-NEXT-SYNC-20261029 -->

## Latest FE remediation and next-phase reconciliation — 2026-10-29

The latest R8.6 candidate passed independent local/mock review with no remaining blocking finding in the reviewed scope. Its exact tested sources are now committed on the remote task branch at `a2386d1c4f9df95e2f795aa8803745f98a28d092` (MCP verified); FE main remains `de1fec81d7e8a59a57762a48220cc8de37ca1caa`. Merge/deployed R8.6 acceptance is not established. Earlier integrated FE/main deployment and this remediation are separate milestones.

The earlier open-FE/no-manual-evidence statements in this document are historical. Latest scoped manual/mock results and limits are centralized in [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md).

See the local shared packet `DOCS_ROOT/KNOWLEDGE-NEXT-PHASES-2026-10-29.md` and `DOCS_ROOT/thesis/evidence/GOV-002/2026-10-29-R86-CLOSURE.md`. These new docs are local/unpublished; approved DOCS_REVISION remains 3903e3a3. No new contract approval or release permission.


## Current synchronization update — 2026-10-29

This local text is ready for review against shared docs revision
`3903e3a3adc3e5a7dd74583012bdda32c618b995`; it has **not** been applied to the
dirty `E:/CTU/LuanVan/docs/ai` checkout or published. The original 2026-10-28
candidate sections below remain historical. Do not replace earlier dated
evidence or turn historical NOT RUN cases into PASS from deployment alone.
Canonical source: [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md).

### CURRENT_STATUS.md — dated entry to prepend

GOV-002/GOV-ID-001 backend is **Code Integrated** via backend PR #17, feature
`0e5b283be8804a4c1d9c8a5599a401d78d5592b5`, merge/main
`b80d5ccf77dbdb4692b35730ff19b3bcbd353181`. FE-GOV-002 is **Code Integrated**
via frontend PR #6, feature `cac3e2ae5e8b8fe14ea657d596a046d419033594`,
merge/main `de1fec81d7e8a59a57762a48220cc8de37ca1caa`. Human confirmed
GOV-ID-001 and FE-GOV-002 deployed on the documentation date 2026-10-29
(Asia/Bangkok); exact deployment time/environment/artifact was not supplied.
Status: **DEPLOYED — HUMAN REPORTED; independent runtime acceptance NOT VERIFIED**.
The authorized GOV-002 schema run has evidence only for the explicitly
human-designated test project, not an inferred deployed datasource. Two R8.2
mock-browser delayed-callback failures remain an open FE P2 follow-up; merged
source still has the callback pattern. Real combined K39–K44/identity browser
acceptance has no new evidence. APPROVED is not PUBLISHED; publication/RAG
ingestion is outside this release. Evidence: EVD-GOV-RELEASE-20261029-01.

### TASKS.md — status reconciliation, no board mutation

Record GOV-002/GOV-ID-001 and FE-GOV-002 as Code Integrated and deployment
human-reported at the revisions above. Retain the separate integration/runtime
evidence gaps and the two delayed-callback reproductions as open follow-up work.
Do not mark production acceptance, K39–K44, ID09/frontend ID11 or a publication
phase complete from merge/deployment alone. GitHub Project statuses are human
controlled and were not changed by this documentation task.

### thesis/FEATURE_LOG.md and PROJECT_CHRONOLOGY.md — dated entry

- 2026-10-28 22:49:24 +07:00: backend PR #17 merged GOV-002 and GOV-ID-001;
  47 implementation/test/document files, feature/main revisions above.
- 2026-10-29 00:53:14 +07:00: frontend PR #6 merged FE-GOV-002; 26 files,
  feature/main revisions above.
- 2026-10-29: human reports backend identity and FE review workflow deployed;
  deployment time and exact running artifact remain unspecified. Fresh read-only
  GitHub MCP verifies integration, not the running deployment. No new application
  tests, schema writes, runtime operations or agronomic/performance claims.

### thesis/TEST_RESULTS.md — separate historical and current checks

Backend historical identity-offline-04: 739 selected / 732 PASS / 0 FAIL /
0 ERROR / 7 SKIP, including 292 PostgreSQL-backed PASS; identity-focused-03:
99 PASS. FE independent historical R8.2: static 37/37, auth 44/44, sensor
119/119 and nine mock-browser scenes PASS; two additional delayed-callback
probes FAIL (exit 1 each). These totals are not new tests of deployed artifacts
and must not be summed across runs. Current documentation task: Git/source
inspection and documentation integrity/preservation checks only. Application
build/unit/PG/browser tests NOT RUN; live combined/runtime acceptance NOT VERIFIED.

### thesis/evidence/README.md — evidence registration

**EVD-GOV-RELEASE-20261029-01**: repository-local
`DuriCare/docs/knowledge-governance/GOV-002-DEPLOYMENT-STATUS-2026-10-29.md` and
workstation evidence at
`E:/CTU/LuanVan/verification/gov-release-docs-2026-10-29/`.
Scope: explicit human deployment confirmation; GitHub MCP main/PR/source
responses; before/after file/staged-content preservation; exact docs manifest
and diff. The external evidence directory is local and must be retained
separately; it is not automatically carried by a source commit. Historical
migration and R8.2 review evidence retain their own original target/run scope.

### API_CONTRACT.md / API_SCHEMAS.md / guides

Use the additive identity contract already specified below; implementation is
now merged and deployment human-reported, not merely an uncommitted candidate.
Keep `UserSummary(id,email,role,farmId)`, token-only refresh, ownership checks,
Governance v1.1 and APPROVED/PUBLISHED separation unchanged. Reference the dated
status rather than adding capabilities, aliases, endpoint or schema contracts.
No new DOCS_REVISION or additional contract approval is asserted by this sync text.

## Original synchronization candidate — 2026-10-28 (historical)

Date: 2026-10-28, Asia/Bangkok. Task-owned review text only; the dirty shared
checkout was not edited. Intended docs base: 3903e3a3adc3e5a7dd74583012bdda32c618b995.
Human review/publication of a new shared revision remains separate.

## API_CONTRACT.md — authentication row/addendum

GET /api/auth/me returns UserSummary(id,email,role,farmId), with no-store.
POST /api/auth/login retains LoginResponse(accessToken,user), whose user has the
same additive id. id is a positive persisted app_user.id JSON number, supplied
by the server-authenticated account; it is not ExpertProfile.id/farmId or a
request-supplied actor. Existing errors, permissions, JWT, cookies and CSRF remain.
POST /api/auth/refresh remains AccessTokenResponse(accessToken) only; restoration
resolves /me. No new endpoint, alias or source capability is introduced.

## API_SCHEMAS.md — replace UserSummary declaration only

```java
public record UserSummary(Long id, String email, Role role, Long farmId);
```

LoginResponse(String accessToken,UserSummary user) and
AccessTokenResponse(String accessToken) remain unchanged. Preserve null farmId
and existing Long numeric wire convention; frontend uses safe positive integers
and must fail safely if identity cannot be represented or resolved.

## CURRENT_STATUS.md / thesis sync text

GOV-ID-001 is implemented/tested in the uncommitted be/GOV-002-review-workflow
candidate at fixed backend base d986b69a47c79c460a1739649223eaaed94f0c79.
Fresh offline run identity-offline-04: 739 selected,
732 PASS, 0 FAIL, 0 ERROR, 7 SKIP;
292 PostgreSQL-backed PASS. Focused auth/Governance: 99 PASS.
Compilation/package and exact candidate checks are recorded in the local report.
The id mapping was already present at entry; this task completed verification,
test expectations and review evidence. FE integration/K39–K44 and deployment are
NOT RUN. Governance expansion still needs separate authorized/verified
migration-before-deploy or a human-verified hold. No SQL is needed for id itself.
Use the local thesis record and EVD-GOV-ID-001-01/02/03/04 below; do not claim
merge, production release, scientific validation or published docs from this text.
