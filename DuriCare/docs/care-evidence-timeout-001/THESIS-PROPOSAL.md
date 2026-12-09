# Care evidence timeout — proposed thesis record

Evidence ID EVD-CARE-EVIDENCE-TIMEOUT-001-20261209. Branch codex/care-evidence-timeout-001,
base e9bf011e6af3c7fe4586e67b773078315ae554a9. Approved shared docs revision
8a3115ee23976b13f48b54662ed18940917a8d4f; canonical shared docs remain untouched.

Motivation: a human-operated OWNER pilot over a valid cycle window reached the model successfully but
failed final evidence admission. The job retained no result or calendar. A PostgreSQL statement timeout
was observed immediately before its terminal CCPA_SCHEMA_NOT_READY result. This safe code covers
transaction errors and does not independently establish missing schema or invalid agronomic quantities.

Design: preserve governed publication receipt/hash checks, source/head locks, revocation rejection and
atomic persistence. Measure the real adapter with separate PostgreSQL and a synthetic corpus before
claiming improvement. Keep internal diagnostic labels bounded and omit SQL, parameters and provider text.
No new API, schema, environment or production timeout setting is proposed by the backend patch.

Planned verification: baseline-versus-candidate snapshot work, actual eligible/revoked/forged evidence,
persistence rollback, care AI regression, bounded diagnostic privacy, Java architecture and packaged JAR.
Results and exact named cases belong to the final review report; no test outcome is asserted here.

Limitations: synthetic performance results are not production latency or semantic AI accuracy. No live
proposal/adoption/activation success is established. Numeric fertilizer generation remains dependent on
a separately approved agronomic envelope. The frontend presentation is assigned separately to Antigravity.
Human review is required before staging, commit or push. PR, commit and live deployment references are
unavailable until separately performed and verified.

## Implemented and tested candidate

- Shared governed active-publication query filters candidates in a MATERIALIZED CTE and uses the INDEX
  receipt verifier once. That verifier still performs snapshot, approval, fingerprint and receipt checks.
  Source/head locks and atomic persistence remain unchanged; no cache, schema or timeout migration.
- Added bounded internal transaction phase/category/SQLSTATE diagnostics. Public error contract unchanged.
- Six new tests/scenarios at JUnit method level (two real-adapter integration cases and four diagnostic
  cases) are included in 246 fresh PASS, 0 FAIL/ERROR/ABORT/SKIP across 16 classes. The original care
  cohort contributes 225 cases, the full governed-gate class 17, and diagnostics 4.
- Baseline regression deliberately failed with 2 snapshot calls for one publication. Candidate makes 1.
  Observed local single-run elapsed values were 273.256 ms versus 166.672 ms. A synthetic three-publication,
  24-chunk corpus made 3 snapshot calls in 365.971 ms under a 10-second transaction/statement budget.
  These are local synthetic observations, not a production latency estimate or broad benchmark.
- Real SQL timeout and injected persistence error both roll back output; revoked evidence is refused.
  Existing forged-reference, replacement and source-lock/revocation tests passed.
- Offline JAR packaging and byte binding of modified packaged classes PASS. Java architecture guard and
  self-test, diff whitespace check, full patch apply/reverse and protected-workspace checks are recorded
  in the external review packet. Broad repository suite and live pilot were not run.

Evidence packet: care-evidence-timeout-001-20261209, with IMPLEMENTATION-REPORT.md,
VERIFICATION.json, NAMED-TEST-RESULTS.csv, candidate.patch and SOURCE-MANIFEST.json.
Status: Implemented and Tested in isolated fixtures; production verification and full calendar acceptance
remain Unresolved. No staging, commit, push, migration, configuration change or production restart.
