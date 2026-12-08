# Thesis evidence proposal — Care AI pilot R2

EVD-CARE-AI-R2-CAPTURE-20261208; 8 December 2026, Asia/Bangkok.

Motivation: obtain a reviewable check-only care proposal for 200 homogeneous Ri6
trees at zoneA, preserving human acceptance before any plan creation. Initial
deployed code includes PR #71 diagnostics (main c0997165ac03b5b2a7838750fb3d158b99be92ea;
task commit 9dfaad4bc46b75d3a0297279a5526d6481b259d9).

Actual pilot R2 returned INVALID_OUTPUT after one embedding and one DeepSeek
completion. Provider-reported token usage 8105/1585; cost and transport HTTP count
not measured. Recovery and bounded data-scope readback passed; no adoption,
activation, irrigation actuation or fertilizer schedule was produced.

Challenge: container recreation removed access to the diagnostic before the
operator harvested it. Exact invalid field remains unknown. A task-local
metadata-only collector and derived recovery candidate now capture before
recreation and preserve OFF recovery on collection failure. Application, API,
schema and production configuration were not changed during this correction.

State: pilot attempted / functional acceptance failed; recovery verified within
named checks; helper implemented and tested offline, not production-verified.
Fresh tests: 37 Python PASS plus separate local Docker lifecycle PASS. These are
technical checks, not agronomic quality or efficacy results. Earlier 181 JUnit
results remain historical. Exact failed/intermediate records are retained.

No new branch, commit or PR for this artifact-only investigation. Canonical docs
unchanged. Next live attempt and academic conclusions require separate review.
See REVIEW-REPORT.md and sealed task-local evidence for actual bindings.
