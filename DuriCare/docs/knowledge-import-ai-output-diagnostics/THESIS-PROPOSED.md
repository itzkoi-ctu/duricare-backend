# Proposed thesis record — KIA-OUTPUT-DIAGNOSTICS

This is a reviewable follow-up proposal for shared thesis/FEATURE_LOG.md and thesis/evidence/README.md; neither shared file is edited here.

Evidence ID: KIA-OUTPUT-DIAGNOSTICS-20261204. Date: 2026-12-04 Asia/Bangkok.
Requirement: explain why source-bound import AI output is rejected while preserving strict validation and document privacy.
Initial state: BE main `4ca200fd71722051b0b6a19db9f2986fdd267668`, PR56 merged; the prior live probe found FAILED/invalid_output after two completed responses and no retained raw response. Exact rejection cause remained unknown.
Design: finite internal rejection categories; only operation/attempt/category in worker log; unchanged public error and exact source reconstruction. Existing prompt, budget, admission, one repair, role/schema and privacy lifecycle stay unchanged.
Modules: AiFailure/AiOutput/AiWorker and four test files; no API/database/migration/env/FE delta.
Implemented: internal classification and safe worker log. Tested: 272 PASS, 1 SKIP, no FAIL/ERROR in latest results per suite. PostgreSQL and HTTP were disposable/loopback, not real DeepSeek. New end-to-end fixture demonstrated exactly two requests, unchanged one-repair policy, terminal failure, transient-content scrub, slot release and no provider sentinel in diagnostic logs.
Verified locally: build and tests; full diff and byte manifests are review artifacts. Preserved original41 staged entries and unrelated dirty work. No task commit/PR exists yet.
Unresolved: original production rejection category, real provider success rate, semantic quality, agronomic effectiveness and live diagnostic rollout. The opt-in dump/restore test and full broad regression were not run. Do not interpret synthetic negative tests as AI accuracy or new ingest evidence.
Challenge: generic invalid_output erased the failing stage and privacy correctly prevented raw-response retention. Internal allowlisted diagnostics improve support without retaining source text. Earlier fixture/tooling failures are preserved in REPORT.md and logs.
Stable evidence: DIAGNOSTICS-BASELINE.json, INVESTIGATION.json (historical readback), TEST-RESULTS.json, junit-final/, candidate.patch, CHANGED-FILES.json, VERIFICATION.json and FINAL-SEAL.json in knowledge-import-ai-001-invalid-output-20261204.
Academic conclusions remain HUMAN-approved. Add future commit/PR/runtime references only in a separately reviewed follow-up.
