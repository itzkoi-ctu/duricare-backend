# RAG-INT-001 acceptance evidence

Final broad run: {'tests': 905, 'pass': 903, 'fail': 0, 'error': 0, 'skip': 2}. All counts are one run; targeted/probe totals are separate.

| ID | Synthetic criterion | Status |
| --- | --- | --- |
| INT-01 | Flag OFF DTO/call/ranking equivalence | PASS (fixture scope) |
| INT-02 | Valid active publication admitted | PASS (fixture scope) |
| INT-03 | Unapproved/revoked/missing/partial/stale identities rejected | PASS (fixture scope) |
| INT-04 | PG unavailable excludes governed | PASS (fixture scope) |
| INT-05 | Governed outage/legacy failure behavior | PASS (fixture scope) |
| INT-06 | Exact filters/dedup/ties/nonfinite scores | PASS (fixture scope) |
| INT-07 | Bounded stale-candidate refill | PASS (fixture scope) |
| INT-08 | One embedding per retrieval invocation; no shared request cache | PASS (fixture scope) |
| INT-09 | Revoke before A and replacement eligibility | PASS (fixture scope) |
| INT-10 | Revoke/replacement between A/B | PASS (fixture scope) |
| INT-11 | B outage whole-answer refusal/no model retry | PASS (fixture scope) |
| INT-12 | Scheduler rejection suppresses save/send | PASS (fixture scope) |
| INT-13 | Fallback collector identity | PASS (fixture scope) |
| INT-14 | Ordered source locks; no model/notification transaction | PASS (fixture scope) |
| INT-15 | Atomic evidence/messages + historical null | PASS (fixture scope) |
| INT-16 | Authoritative citation/private-field canaries | PASS (fixture scope) |
| INT-17 | Injection remains tool data; deterministic empty guard | PASS (fixture scope) |
| INT-18 | Default/startup/invalid configuration gates | PASS (fixture scope) |
| INT-19 | Explicit migration + old source-built compatibility | PASS (fixture scope) |
| INT-20 | Existing backend regressions | PASS (fixture scope) |

Exact named methods, XML and source-bound results: `verification/rag-int-001/task-acceptance-matrix.json` and `final-regression-results.json`. Frozen RET/PUB/FE/COMPAT oracle mapping is in `acceptance-evidence.json`; an automated subset is not full/live oracle acceptance.

INT-17 tests malicious instructions as tool response data with the unchanged system prompt and a bounded mocked tool loop. No real model resistance is claimed. INT-19 includes separate before/after startup and old-source writer probes; actual image and operational rollback/backup restoration are NOT RUN.

PASS / FAIL / ERROR / SKIP come from raw XML/logs. Live providers, opt-in live tests, deployment, FE tests and real migration are NOT RUN. Prior failed and interrupted runs remain in `run-history.json`.


2026-11-03: current F1/F2 evidence is in [remediation report](RAG-INT-001-REMEDIATION-REPORT.md) and remediation/REMEDIATION-EVIDENCE.json. Prior905 counts above remain historical. RET-02/RET-04/RET-07/RET-12/RET-15 use the fresh remediation regressions and separately approved scheduler display exception. Frozen normative files remain unchanged.
