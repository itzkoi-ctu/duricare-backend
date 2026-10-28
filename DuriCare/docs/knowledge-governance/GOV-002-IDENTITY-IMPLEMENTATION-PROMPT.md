# DURICARE — GOV-ID-001: Current User ID for Governance Ownership

Owner: CODEX_BE. Mode: IMPLEMENT AND VERIFY THE SCOPED ADDENDUM.

## Objective and authority

Implement/finish the additive user.id response contract in
GOV-002-IDENTITY-ADDENDUM.md so FE can identify the authenticated owner without
guessing. This prompt, when invoked by HUMAN as an implementation request,
authorizes this scoped backend change and disposable offline tests. Merely
reading or reviewing the document does not start implementation.

Do not redesign Governance v1.1 or add publication/RAG functionality.

## Baseline, instructions and existing work

Explicitly read E:/CTU/LuanVan/DURICARE-BASELINE-POLICY.md, applicable AGENTS.md,
DuriCare/AGENTS.md, DuriCare/SKILL.md, the existing approved packet/task-baseline,
Governance v1.1, this addendum, its acceptance matrix and FE handoff.
Resolve relevant remote main SHAs through GitHub MCP and report them; do not ask
HUMAN to manually copy SHAs or silently change an existing task baseline.

Continue the authorized candidate in:
E:/CTU/LuanVan/duricare-worktrees/gov-002-review-workflow
Branch: be/GOV-002-review-workflow.

Verify path/branch/HEAD/status/index first. Preserve the full existing GOV-002
candidate and tests. UserSummary may already contain id; inspect and complete
remaining work rather than overwrite it. Do not provision another worktree or
discard changes. Keep this addendum separately reviewable from the prior
35-file Governance candidate. Protect the original backend and its existing
staged entries, frontend/FE-003/FE-GOV-002, IOT-004 and dirty shared docs.

## Exact implementation

1. Add only Long id to UserSummary; from(User) must use user.getId().
2. Verify POST /api/auth/login nested user and GET /api/auth/me expose the same
   non-null persisted account id for ADMIN, EXPERT and OWNER.
3. Keep POST /api/auth/refresh token-only. Session restoration obtains user
   identity from /me. No new endpoint, JWT claim or request-supplied identity.
4. Preserve email/role/farmId, errors, cache headers, refresh rotation, cookies,
   CSRF, disabled/stale-token handling and farm authorization.
5. Do not add userId aliases or SourceResponse capability flags. Do not infer
   ownership from display names/email. Preserve server ownership enforcement.
6. No database/entity/configuration/dependency change is needed for this response
   delta. Existing GOV-002 migration and startup safety stay intact.

## Tests and verification

Implement ID01–ID12 from GOV-002-IDENTITY-ACCEPTANCE.md, clearly separating FE
responsibilities. Use meaningful mapping and isolated real HTTP tests for login,
/me, refresh-then-/me, disabled/anonymous/stale sessions and spoofed identity.
Update existing response expectations/fixtures consistently, without weakening
ownership, scope, state, audit or version assertions.

Exercise an ADMIN's own source versus another ADMIN's source and VERIFIED versus
restricted EXPERT ownership with real HTTP and DB/audit assertions. Use synthetic
users and guarded disposable PostgreSQL; all external clients remain mocked.
Do not load real .env credentials or call production/providers.

Compile/package and run focused auth/Governance tests, then the relevant broad
offline regressions, including Expert, farm scoping, IOT-003/004 and Agent.
Inspect the complete candidate diff, staged state and whitespace. Old
final-offline-03 counts are historical evidence, not verification of this delta.
Do not claim FE browser/integration PASS without executing it.

## Documentation and evidence

Update the identity acceptance statuses with actual named results, addendum,
frontend handoff, local thesis record and final implementation report. Retain the
original Governance v1.1 contract and matrix unchanged; this addendum is separate.
Prepare shared API_CONTRACT/API_SCHEMAS sync in task-owned docs rather than edit
the dirty shared checkout. Record the delta from the reviewed Governance candidate
and regenerate the full exact file/hash manifest, candidate patch and test ledger.
Do not overwrite historical evidence or manufacture approval references.

Return GOV-ID-001-IMPLEMENTATION-REPORT.md with exact files/diff, code already
present versus completed now, actual PASS/FAIL/SKIP/NOT RUN, backward compatibility,
protected-workspace checks and remaining integration/deployment gates.

Tell FE to consume user.id only after verifying the real finalized response.
Do not modify FE or message another task without HUMAN authorization.

## Restrictions and final status

Do not stage, commit, push, create PRs, merge, deploy, update Project statuses,
execute real migrations or modify CI/CD, Compose, credentials or infrastructure.
Keep Hibernate validate / SQL init never and IOT flags unchanged. The identity
delta needs no SQL, but GOV-002 expansion must still be separately authorized and
verified before auto-deployment can start after merge, or a real hold verified.

Complete the implementation/tests/report, then stop for review. Final status:
GOV-ID-001 READY FOR HUMAN REVIEW
or GOV-ID-001 PARTIAL — INTEGRATION GATES REMAIN.
