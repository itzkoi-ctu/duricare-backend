# Care evidence CI fixture compatibility — proposed thesis follow-up

Evidence EVD-CARE-EVIDENCE-TIMEOUT-CI-001-20261209. Branch codex/care-evidence-timeout-ci-001,
base main 90b7f2438cf2a03f6469fac42fbed58d44bec810 after human merge PR #77.
Same approved docs root/revision as CARE-EVIDENCE-TIMEOUT-001: docs-rag-origin-chat-quality-20261123
at 8a3115ee23976b13f48b54662ed18940917a8d4f. Canonical shared docs remain unchanged.

CI run 48250185968 / job 148118362168 on commit 30f7b9a10a43d67f7b7a92e6c603375afdee621e
failed nine URL-preservation cases. The synthetic JDBC adapter recognized only SQL beginning SELECT p.*.
The approved repository optimization uses a materialized CTE, so the fake supplied no authoritative row.
The fixture now recognizes the publication projection in both query forms. Assertions over URL case,
origin mode, current/history citations and exact passage hashes are unchanged. No production class,
SQL migration, dependency, API, timeout, workflow, provider or deployment setting changed.

The nine failures were reproduced before editing the fixture. Afterwards Maven verify with the same
DuriCareApplicationTests exclusion as CI passed: 2,889 total, 1,742 PASS, 0 FAIL/ERROR and 1,147 SKIP.
The skip count matches the failed CI run and remains explicit; no separate test DB was configured.
An additional network-isolated Linux JUnit run recorded 1,742 PASS, 0 FAIL, 980 disabled/skipped
and 8 expected Qdrant assumption aborts. Those exact eight are SKIP in Surefire because no disposable
Qdrant is configured. Every class has the same successful-test count on Linux and native Maven.
The auxiliary launcher exits 1 for assumption aborts; LINUX-REVIEW.json records their reconciliation.
Linux discovery/skip totals are reported separately in VERIFICATION.json; do not add its duplicate
cases to the Maven totals. Prior 246-case PostgreSQL validation is historical, not rerun by this follow-up.

Implemented and Tested locally; remote CI verification remains pending a subsequent human PR/run.
User explicitly approved commit/push after the fix and verification. PR creation/merge remain human-only.
No production writes, model calls, restart or quota resets occurred. The original 41 staged paths remain
protected; publication hashes and remote commit verification are kept in PUBLICATION-RECORD.json.
