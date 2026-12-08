# Proposed thesis record — CARE-AI-OUTPUT-DIAGNOSTICS-001

Evidence `EVD-CARE-AI-OUTPUT-DIAGNOSTICS-001-20261208`; 08 December 2026, Asia/Bangkok.
Status: Implemented + Tested offline; not Verified live. No semantic/agronomic accuracy score.
Base `10266bfd1bf1d342b662f36f375abec9aa416d57`, task branch `codex/care-ai-output-diagnostics-001`; no task commit or PR yet.
Shared docs: approved immutable revision `8a3115ee23976b13f48b54662ed18940917a8d4f`.
Canonical dirty docs remain untouched; this is a proposal for human-reviewed integration.

Motivation: check-only production pilot returned INVALID_OUTPUT after a successful provider response.
The exact invalid raw JSON was not retained. This negative result is retained, not reported as acceptance.
The existing RAG/attempt and rollback evidence establishes transport/recovery scope, not usable output.

Decision: preserve strict validation and one-dispatch budgets; add bounded internal reason/field/index
diagnostics and prompt examples tested against the actual decoder/validator. Do not log raw/private data,
auto-repair output or relax fertilizer/irrigation constraints. No API/schema/configuration change.

Changed areas: care AI protocol, validator, failure metadata, provider client/reply and worker logging;
new validation/privacy fixtures and provider/lifecycle regression tests. Feature-first layers are retained.

Method/results: 181 Linux JUnit cases passed, including 74 PostgreSQL-bound and 47 newly added cases;
zero external provider requests/production connections. HTTP tests use real loopback servers and fake ports.
Windows diagnostic unit32, Maven package and architecture/whitespace checks passed. The two failed
Windows combined runs remain recorded (first: new test defects; second: connection/readiness errors).
The first Linux run's cancellation setup timeout (180 PASS/1 FAIL) is retained; the fixture-only
wait was adjusted before the final complete run. The exact reason for slow setup was not measured.
Repeated/subset counts are not summed as independent results.
An intermediate all-passing run needed a controlled fixture stop after writing the complete summary.
That exit143/proof is preserved; the artifact launcher was corrected, then the final full run exited0.

Challenge: Windows JDBC socket exhaustion blocked a clean combined run; the same compiled classes
were executed in an isolated networkless Linux namespace with existing Java/JUnit dependencies.
The later Linux pass is platform-scoped evidence, not a retrospective Windows pass.

Limits: live prompt reliability, source entailment, fertilizer optimality and field effectiveness are
not assessed. No real proposal, care plan, execution, reminder or irrigation command was created by this task.
No new model pilot/deploy was attempted. Link full named cases and source seal from the review packet
before using this record in Chapter 5; the human approves academic conclusions.
