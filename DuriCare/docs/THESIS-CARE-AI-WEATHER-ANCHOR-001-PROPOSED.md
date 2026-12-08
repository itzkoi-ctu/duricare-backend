# Proposed thesis record — CARE-AI-WEATHER-ANCHOR-001

EVD-CCPA-R4-WEATHER-ANCHOR-20261208. Motivation: a real R4 completion reached
freshness validation but failed because the persisted weather anchor and original
snapshot request were sampled separately, 51,040 ns apart. R4 remained failed;
prior care data and three old jobs were independently preserved, AI/reminders OFF.
Exactly one embedding/completion RETURNED; provider-reported 8112/887 tokens,
HTTP/cost not measured. No plan/adoption/activation or numeric recommendation.

Source base 6fe6b3c160d043c9089daa731531d94631f5bf43 (PR #73), branch
codex/care-ai-weather-anchor-001 in the existing related task-owned worktree.
Change: single captured Instant used for weatherAsOf and initial snapshot;
hash, source/fact freshness, actor/scope, budget/replay guards unchanged.
No API/schema/env/dependency change. Real-worker PG tests use an advancing clock
and synthetic model/retrieval with actual weather aggregation; they are technical
tests, not calibrated field measurements or AI semantic-quality samples.

Four actual-code offline component probes reproduced the hash mismatch. Three new
worker regressions failed on baseline after a test-clock timezone setup correction.
Final suite results, limitations and full diff are recorded in the review packet
care-ai-weather-anchor-001-20261208. No fresh real-provider acceptance is claimed.
Implementation not committed/pushed/deployed at review preparation.

DOCS_ROOT E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123,
DOCS_REVISION 8a3115ee23976b13f48b54662ed18940917a8d4f; 11 immutable blobs verified,
including thesis/FEATURE_LOG.md and thesis/evidence/README.md. Canonical dirty docs
untouched. Academic conclusions await human approval.

Fresh final Linux cohort: 208 PASS / 0 FAIL / 0 ABORTED / 0 SKIP, including 81 PostgreSQL-bound cases; 3 advancing-clock scenarios added. JAR package and architecture 923-file guard / 12 self-test fixtures PASS. No broad repository suite or new real model pilot run.
