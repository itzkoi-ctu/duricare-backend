# GOV-ID-001 acceptance — additive current-user id

<!-- GOV-NEXT-SYNC-20261029 -->

## Latest FE remediation and next-phase reconciliation — 2026-10-29

The latest R8.6 candidate passed independent local/mock review with no remaining blocking finding in the reviewed scope. Its exact tested sources are now committed on the remote task branch at `a2386d1c4f9df95e2f795aa8803745f98a28d092` (MCP verified); FE main remains `de1fec81d7e8a59a57762a48220cc8de37ca1caa`. Merge/deployed R8.6 acceptance is not established. Earlier integrated FE/main deployment and this remediation are separate milestones.

The earlier open-FE/no-manual-evidence statements in this document are historical. Latest scoped manual/mock results and limits are centralized in [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md).

See the local shared packet `DOCS_ROOT/KNOWLEDGE-NEXT-PHASES-2026-10-29.md` and `DOCS_ROOT/thesis/evidence/GOV-002/2026-10-29-R86-CLOSURE.md`. These new docs are local/unpublished; approved DOCS_REVISION remains 3903e3a3. No new contract approval or release permission.


## Later status — 2026-10-29

BE and FE are merged and deployed per human confirmation; see [dated deployment
evidence](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md). The matrix below retains its
original backend-run scope. No ID09/frontend ID11 or live integration PASS is
added from deployment alone. FE mock evidence and the two still-open delayed-
callback failures are recorded separately; K39–K44 are not closed by this update.

Date: 2026-10-28, Asia/Bangkok. IDs supplement K01–K46 without renumbering that matrix.
Fresh backend verification: identity-focused-03 (99 PASS) and identity-offline-04
(739 selected / 732 PASS / 7 SKIP / 0 FAIL / 0 ERROR).
Synthetic PostgreSQL/local HTTP only. Earlier documentation-only observations are historical.

| ID | Required verification | Required result | Current evidence |
| --- | --- | --- | --- |
| ID01 | Real UserSummary.from fixture for ADMIN, OWNER and EXPERT | id equals app_user.id; existing fields unchanged | PASS — backend: UserSummaryTest.ID01_persistedAccountIdAndExistingFieldsAreMappedForEveryRole (3 roles) |
| ID02 | Isolated real HTTP login and /me for each role | Non-null numeric id; same persisted account; stable across the two responses | PASS — backend: GovernanceIdentityIntegrationTest.ID02_loginAndMeReturnTheSamePersistedIdentityForEveryRole (3 roles) |
| ID03 | Refresh rotation followed by authenticated /me | Refresh response remains token-only; /me retains the same user id; prior rotation/security checks pass | PASS — backend: GovernanceIdentityIntegrationTest.ID03_refreshIsTokenOnlyRotatesAndMeKeepsAccountIdentity (3 roles); AuthEndpointsTest; RefreshTokenRotationTest |
| ID04 | Disabled/stale/anonymous authentication | Existing 401/error behavior; no account identity returned through a denied request | PASS — backend: GovernanceIdentityIntegrationTest.ID04_disabledAnonymousAndStaleSessionsExposeNoIdentity; JwtServiceTest; AuthEndpointsTest |
| ID05 | Conflicting client-provided identity | Input cannot choose another actor or override returned id; parser rejection/ignore follows existing contract | PASS — backend: GovernanceIdentityIntegrationTest.ID05_spoofedIdentityCannotSelectAccountOrGovernanceActor |
| ID06 | ADMIN owns a source; isolated HTTP workflow | Submit, permitted withdrawal and next revision succeed with actual versions; atomic audit/history | PASS — backend: GovernanceIdentityIntegrationTest.ID06_ID08_actualOwnerIdentitySupportsSubmitWithdrawAndNextRevision (ADMIN) |
| ID07 | Different ADMIN accesses that source | Read per contract; author mutations forbidden and no partial writes/audit | PASS — backend: GovernanceIdentityIntegrationTest.ID07_anotherAdminReadsButCannotMutateOrWithdrawTheOwnersSource |
| ID08 | EXPERT owns source, then VERIFIED/PENDING/SUSPENDED and outsider cases | Existing owner/status/read/write rules retained; denied mutations leave data unchanged | PASS — backend: GovernanceIdentityIntegrationTest.ID06_ID08_actualOwnerIdentitySupportsSubmitWithdrawAndNextRevision (EXPERT); ID08_restrictedExpertKeepsOwnReadButEveryAuthorMutationLeavesWorkflowUnchanged (PENDING/SUSPENDED); ID08_outsiderExpertCannotUseTheirOwnIdentityForAnotherSource |
| ID09 | FE consumes actual login and /me envelopes | user.id is the sole session identity field; no userId/capability/name fallback; safe failure when id absent/invalid | NOT RUN — FE owner: No frontend implementation or browser/integration run by CODEX_BE |
| ID10 | Auth/farm/Expert/Governance/IOT/Agent regressions | No new authority, JWT claims, cookie/CSRF behavior, farm scope, source flags or provider calls | PASS — backend: Fresh broad offline run: auth/farm/Expert/Governance/BE-002/IOT-003/IOT-004/Agent suites; full names and skipped cases in test-results.json |
| ID11 | All revised HTTP mocks and fixtures | Match actual backend response keys; expected own IDs differ from ExpertProfile/farm IDs; no invented capability | PASS — backend; NOT RUN — frontend: UserSummaryTest exact keys; AuthEndpointsTest updated login/me and token-only refresh; GovernanceIdentityIntegrationTest exact HTTP keys and profile/farm/account ID distinctions |
| ID12 | Full candidate and packaging evidence | Fresh compile/package/tests, exact file/hash manifest, full diff and whitespace check; original staged work preserved | PASS — backend: Fresh compile/package, full/identity/entry diffs, exact manifests/hashes, whitespace/patch checks, source/default preservation and protected-workspace comparisons |

## Test conditions

Use synthetic persisted users and an isolated application HTTP runtime with the
existing TestDatabaseGuard and disposable PostgreSQL. Mock MQTT, IoTLab,
Telegram, embedding, Qdrant and model clients. Never load real .env credentials
or call real providers. Do not weaken tests to accept either the old or new
identity shape when the purpose is to prove this addendum.

For authorization cases assert HTTP status, persisted actor/source ownership,
versions and unchanged DB/audit on denial; do not rely only on UI visibility.
No production smoke test follows from authorization to run fixture tests.

## Separate frontend regressions still required

Retain the FE review findings independently of this identity delta:

- A mutation committed before its response is lost must be recognized on reload;
  updating a version alone must not reopen an invalid action.
- Reload returns fresh records, waits for successful completion and preserves
  uncertainty on failed/aborted reads; closing/reopening cannot bypass the lock.
- Switching sourceId resets source-specific selected revision and pending state;
  verify revision.sourceId matches the displayed source before author actions.
- Test same-mounted-instance assignment transitions, genuine two-session 409,
  reviewer revocation, and 375/768/1440 light/dark evidence where required.

Backend identity tests do not mark those frontend cases PASS. Complete K39–K44
requires the corresponding real integration/browser evidence. Keep mock PASS,
backend PASS, integration NOT RUN, FAIL and SKIP distinguishable.
