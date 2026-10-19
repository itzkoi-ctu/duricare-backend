# BE-001 — isolated EXPERT Phase 1A candidate

Review date: 2026-10-19, Asia/Bangkok. Issue: https://github.com/itzkoi-ctu/duricare-backend/issues/9.
State: uncommitted candidate awaiting human review. No staging, commit, push, PR, merge or deployment is authorized by this report.

## Source and approval

- Human authority: "DURICARE — BE-001 IMPLEMENTATION APPROVAL" in the task conversation.
- Worktree: `E:/CTU/LuanVan/duricare-worktrees/be-001-expert-phase1a`.
- Branch: `be/BE-001-expert-phase1a`.
- Reviewed integration base: `f7b8b374e3ac348cdd93b2bcc23e42b07450442b`; verified against GitHub main before provisioning.
- Implementation source: local immutable commit `7386f35d2dfded9b6740ee21641f7bdb9a54e12d`.
- Shared packet: `DOCS_ROOT=E:/CTU/LuanVan/docs/ai`, approved `DOCS_REVISION=aafdb8f2152620a49ae99fd718e7bbe1cf12cc55`.
- The shared checkout HEAD differs, but its tracked tree and working files match the approved revision. One unrelated untracked file was not used.
- No source files or credentials were copied from the protected dirty checkout; imported code came from Git objects.

## Result and contract

ADMIN provisions enabled, farm-less EXPERT users and private profiles. PENDING, VERIFIED and SUSPENDED profiles remain readable by their enabled owner. ADMIN verifies/suspends/reinstates with an expected profile version and a reason. Status and append-only audit commit together. Passwords are hashed and absent from profile responses.

The bearer filter verifies the current enabled account and role/farm agreement. Operational controllers, farm helpers, conversations and AI callbacks deny EXPERT. ADMIN/OWNER farm scope, refresh rotation, CSRF and CORS remain covered by regression.

The approved six routes are preserved: POST/GET `/api/admin/experts`, GET `/api/admin/experts/{id}`, POST `/api/admin/experts/{id}/verify`, POST `/api/admin/experts/{id}/suspend`, and GET `/api/expert/profile`. Administrator route IDs are profile IDs. No governance route, frontend change, invitation, forced password change, publication or new AI tool is included.

The first full regression exposed four unit-test failures/errors from an ADMIN mock that did not stub the new operational-user helper, and a callback compatibility failure inherited from the feature commit. The candidate updates that test helper and preserves the two-argument delegate call (including ToolContext) after authorization succeeds. A real-policy regression proves ADMIN context propagation and refusal for EXPERT/anonymous callers. Existing conversation/tool assertions were retained; no permission check was weakened to make tests pass.

## Included scope and exclusions

The candidate retains the twelve EXPERT classes, seventeen required existing production authorization changes, the foundation/HTTP tests, necessary existing JWT fixtures, and the hardened explicit SQL upgrade. New migration suites verify both legacy and actual Hibernate-created schemas. Integration tests mock MQTT, chat, notifications, Qdrant/vector access and weather as applicable.

Excluded from the original 104-file commit: formatting-only changes, Soil S1 SQL formatting, regenerated historical evidence, local Compose/Mosquitto/launch tooling, ignore-file changes, Governance Phase 1B planning publication, and scheduler/Telegram flags and associated tests/configuration. Staged Governance Phase 1B-1 is not imported. Maven dependencies, CI/CD, production Compose, MQTT implementation, IoT source processing, threshold policies and the tool registry remain at the base revision.

The review packet's `target/be-001/included-files.json` contains the complete candidate manifest and SHA-256 hashes. `excluded-source-files.json` enumerates original-commit exclusions. `candidate.patch` includes tracked and new candidate files without staging. These are local review artifacts, not published commits.

## Explicit migration and rollback boundaries

`src/main/resources/db/expert-phase1a.sql` is a human-operated maintenance script, not an automatic startup migration. It requires an existing schema and application writes stopped. Validate the schema identifier against `^[A-Za-z_][A-Za-z0-9_]*$`, substitute `__SCHEMA__`, and execute as the table owner with error-stop enabled. Do not run it against a shared/production database as part of testing.

The transaction:

- Rejects invalid role/farm rows, non-normalized/duplicate normalized emails and unknown role restrictions without repairing data silently.
- Recognizes only supported legacy/current role checks and installs the EXPERT-compatible invariant.
- Creates missing expert tables; validates existing column types/nullability, identity and primary keys. Incompatible partial tables are rejected for explicit review.
- Repairs each missing foreign key independently, verifies its target/actions, validates existing NOT VALID keys, and rejects conflicting definitions/orphans.
- Verifies existing enum checks, including differently ordered Hibernate enum literals; adds required canonical checks.
- Creates/verifies unique profile ownership, normalized email uniqueness and the audit lookup index. Conflicting existing indexes abort.
- Recreates the three canonical triggers and invoker functions, verifies trigger targets/events/enabled state, enables RLS and revokes PUBLIC/browser table, sequence and function privileges. Effective inherited browser grants cause failure rather than an apparent successful lock-down.

Any error leaves the transaction requiring ROLLBACK and preserves its pre-run state; tests exercise those boundaries. A successful upgrade has no automatic down migration. Once EXPERT records exist, an ADMIN/OWNER-only image is not a proven rollback target. Keep expert data/audit intact; the human must approve rollout, backup/restore and application-version order separately. Hibernate `ddl-auto=update` alone does not install these protections. Current shared/production schema and privileges remain unknown.

## Test environment and evidence

Tests use only container `duricare-be001-postgres`, PostgreSQL 17 on loopback port 55449, database `duricare_be001_test`, and synthetic random fixture schemas. Browser roles are NOLOGIN fixtures inside that disposable instance. No application `.env` was imported. The runner clears inherited application/provider variables and supplies test-only placeholders; all live switches and browser verification are false.

The local runner is `target/be-001/Run-IsolatedTests.ps1`. It runs Maven offline and captures logs. `DuriCareApplicationTests` is excluded, matching the existing CI selection; it is not safe evidence of a real deployment. Provider/live skips are reported, not treated as passes. An initial sandboxed migration attempt could not connect to loopback; the authorized rerun succeeded. No remote database/provider credentials were used.

Executed intermediate checks: initial migration run 14/14 PASS; focused auth/EXPERT run 59 PASS, 1 browser SKIP; hardened legacy/Hibernate migration run 16/16 PASS; corrected conversation/callback regression 32/32 PASS. The first full run had three assertion failures and two errors, corrected as described above. The next full run passed 339 with seven skips and packaged successfully; three remaining approved acceptance cases were then added before the final full verification. These overlapping runs are not added together as unique test coverage.

Final named results and run summaries are captured in `target/be-001/tests.json`, `tests.md`, `test-summary.json`, and `full-verify-final.log`. The earlier failed full run is retained separately in `full-verify.log`. Synthetic HTTP responses and cleanup evidence are retained under the same review directory. They are not field accuracy, agronomic, browser, production or deployment evidence.

Final verification: `mvn -o -B "-Dtest=!DuriCareApplicationTests" verify` finished 2026-10-19T21:09:35+07:00 with BUILD SUCCESS: **349 cases, 342 PASS, 0 FAIL, 0 ERROR, 7 SKIP**. This includes all 16 migration cases (15 direct PostgreSQL cases and one actual Hibernate-first case). The seven skips are the six external/live opt-in cases and the separate browser fixture case. The excluded application smoke class is not counted as a pass or skip in those totals. The packaged SQL resource matches the reviewed source bytes.

Post-run query in the disposable container found zero `test_%` schemas. Original checkout verification retained HEAD `7386f35`, local main `4ac8e24`, remote-tracking main `f7b8b37`, the same 35 staged paths, three additionally modified instruction files and six untracked templates. Its index SHA-256 remained `D563534FED0ECC3CC15DF108BCA33FB3A83411B91406F75FDD6092E5114831DD`. Neither protected detached worktree was accessed. GitHub main was rechecked after testing and still matched the reviewed base. The candidate index remains untouched.

The task's PostgreSQL container was stopped after that cleanup query and retained for reproducibility. No existing container, volume, production database or deployment was changed. Readiness: ready for human review of the exact local candidate and evidence; release/migration execution and commit/push require their separate approvals.

## Remaining risks

- Frontend implementation/revision is not changed or jointly verified; Antigravity/human must confirm compatibility with EXPERT role landing and these DTOs before release.
- Every valid bearer request now reads the current account. Production load, database outages and concurrent administrative disable behavior beyond the tested request boundaries remain unmeasured.
- Initial passwords are ordinary credentials; invitation delivery and forced rotation are outside this accepted scope.
- Verification status is rechecked through the helper, but future governance mutations still require their own ownership/assignment checks, locks and refreshed state. Phase 1A does not depend on the staged governance code.
- Historical rice SAVE-ONLY versus current 1B-lite policy is unchanged; this candidate supplies no agronomic validation.

## Thesis entry supplied for shared review

Task: BE-001 / backend integration and migration hardening. Motivation: safely integrate pre-workflow EXPERT code without absorbing staged governance or unrelated changes. Initial state: main has ADMIN/OWNER and Soil S1; EXPERT exists only in `7386f35`; governance is staged in a protected checkout. Design: focused commit-derived extraction, current-account authorization, transactional expert status/audit, explicit fail-closed schema upgrade, isolated synthetic verification. API/database impacts are those above; no IoT/LLM/deployment behavior change.

Stable local evidence IDs: `EVD-BE-001-20261019-01` (candidate source manifest/patch), `EVD-BE-001-20261019-02` (named regression and migration results), `EVD-BE-001-20261019-03` (synthetic HTTP and cleanup). Canonical record destinations are shared `thesis/FEATURE_LOG.md`, `thesis/TEST_RESULTS.md` and `thesis/evidence/README.md` at the approved packet. This entry is supplied in the candidate for human/shared-doc review; those pinned files were not edited. Human acceptance, future implementation commit/PR/merge and deployment remain unresolved and must not be invented.
