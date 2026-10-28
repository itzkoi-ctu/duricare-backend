# GOV-ID-001 local thesis and evidence record

Date: 2026-10-28, Asia/Bangkok. CODEX_BE. Local approved scope: additive
authenticated user ID response for Governance ownership. The user authorized
implementation in the existing worktree and verified formatter restoration.
Repository: itzkoi-ctu/duricare-backend; branch be/GOV-002-review-workflow;
base d986b69a47c79c460a1739649223eaaed94f0c79. Issue/commit/PR: not created.
Approved shared docs 3903e3a3adc3e5a7dd74583012bdda32c618b995, Governance v1.1
unchanged, separate identity addendum ID01–ID12.

Motivation: ADMIN has no ExpertProfile ID; the frontend needs persisted account
identity to compare source.ownerUserId without guessing from names/roles/email.
Initial source: the id mapping was already edited locally, unverified by the
prior Governance run. Implemented: retained that exact mapping, added mapping
and real persisted HTTP/session/ownership tests; tightened existing auth mocks.
No schema, JWT, config, farm scope, IoT or AI logic delta. The current local
candidate is identified by the full/identity patch and file hashes in the report.

Tested/verified: focused 99 PASS; broad 739 selected /
732 PASS / 0 FAIL / 0 ERROR / 7 SKIP;
292 PostgreSQL-backed PASS, 440 other PASS.
Java 17/Maven offline/PostgreSQL 17.11 with synthetic actors and mocked external
providers. Actual login/me identities, token-only rotation, denied/stale/spoofed
sessions and own/other ADMIN / verified/restricted/outsider EXPERT state/versions/
audits checked through loopback HTTP and SQL. Compile and package ran fresh.

Challenges: external formatter corrupted SQL operators; exact prior bytes and
pinned baseline recovered only with explicit user authorization and snapshots.
Restricted socket attempt failed; authorized rerun used local sockets only.
Two initial fixture comparisons exposed PostgreSQL timestamp precision, resolved
by comparing persisted snapshots before/after clone without relaxing content,
state, version or audit checks. Prior failure evidence is retained, not summed.

| Stable evidence ID | Artifact and verified scope |
| --- | --- |
| EVD-GOV-ID-001-01 | target/gov-id-001/entry.json, packet-verification.json, formatter-restoration.json: actual baseline, authorization, packet hashes and preserved entry snapshot |
| EVD-GOV-ID-001-02 | target/gov-id-001/test-results.json and target/gov-002/identity-offline-04 fresh XML/logs: named outcomes, attempts, skips and offline fixture limits |
| EVD-GOV-ID-001-03 | target/gov-id-001/http and broad-workflow-http: actual sanitized HTTP JSON and DB/audit assertions; exact unique schema and cleanup metadata |
| EVD-GOV-ID-001-04 | target/gov-id-001/candidate.patch, identity-vs-reviewed.patch, changed-files.json, validation.json, protected-final.json and deliverable-hashes.json: candidate binding, diff/package/default/protected checks |

Artifacts are local/ignored unless explicitly retained by a later reviewed task;
do not delete target evidence before retention. Historical GOV-002 evidence is
kept at its canonical paths with entry copies; the old totals are not fresh id
evidence. Human review remains pending. Unresolved: ID09/frontend ID11/K39–K44,
real integration, migration-before-deployment/restore rehearsal/compatible image,
published docs and production availability. No agronomic/performance conclusion.
Protected original source files and 41 staged contents/modes remain unchanged;
the original raw-index hash changed during this run (cause unknown), while
concurrent frontend governance edits were observed and left untouched. The exact
entry comparison and exceptions are retained in protected-final.json.
