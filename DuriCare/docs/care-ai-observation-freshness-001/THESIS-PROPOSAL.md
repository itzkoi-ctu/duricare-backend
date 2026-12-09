# Proposed thesis follow-up — identical telemetry and care-plan activation

Evidence EVD-CARE-AI-OBSERVATION-FRESHNESS-001-20261209. Task branch
codex/care-ai-observation-freshness-001, base main 21f695eef56fbe2791c2fe976e9bb64c83550d72
(human merge PR #78). Current task has no commit/PR yet; human publication review remains pending.
Approved shared docs: E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123 at
8a3115ee23976b13f48b54662ed18940917a8d4f. Eleven immutable blobs and ten C0 artifacts were loaded/hash-verified.
Canonical shared docs and the protected original checkout were not modified.

Motivation: live Codex-browser smoke after FE PR #43 and BE PR #78 produced proposal
680cda1e-01a5-45f2-b67e-64f233770337, adopted into DRAFT
728d4ca0-1bfe-4eb0-b71c-8d84a0c7ecd4. One activation returned 409 CCPA_STALE_CONTEXT.
Independent readback found zero active tasks, unchanged profile/cycle/history and replacement MQTT
records with identical values/units/quality. This is historical live evidence from the base release;
it is not a live execution of the candidate fix and is not an agronomic accuracy result.

Implementation: keep immutable context/result/draft hashes and evidence. Versioned internal
revalidation permits only semantically identical telemetry repeats; origin record/time, numeric value,
units, source/routing/identity/quality and freshness remain checked. Frozen historical-window statistics
are verified separately so repeat-count/rolling-window churn does not hide historical edits. Profile,
cycle/history/ledger/prior-event/envelope, weather and governed-source guards remain. There is no
agronomic tolerance or raw-soil nutrient conversion. Legacy anchors retain strict behavior. See
IMPLEMENTATION.md for exact policy, size/transaction bounds, compatibility and rollout limits.

Baseline PostgreSQL reproducer: 3/3 failure cases for identical repeats during generation, before
adoption and before activation. An intermediate 72-case candidate run had one failure: historical
backfill timing exposed the need for an explicit captured high-water ID and corrected ageing fixture.
After correction, an intermediate 272/272 run passed. Final safety review then added frozen-history
statistics protection and four more cases; intermediate reports are retained and not final evidence.

Fresh final verification: network-isolated Java 17/PostgreSQL 17.6, 276 PASS / 0 FAIL/ERROR/ABORT/SKIP,
16 classes including actual local HTTP and governed admission/persistence. The 30 new regression cases
cover repeats at all three gates, eight types, 10,000 identical records, pre-existing/late backfills,
intervening changed values, units/source/identity changes, original/historical edits/removal, rolling
window expiry, staleness/TTL and legacy behavior. Final native Maven verify: 2893 total, 1742 PASS,
0 FAIL/ERROR, 1151 SKIP; same main-application exclusion as CI. These runs overlap and are not summed.
Architecture guard/self-test and JAR packaged-class binding PASS. Named results, hashes and full diff
are recorded in the task evidence packet. Disposable containers were removed; existing containers and
volumes were preserved. No real provider/production connection was available to the fixture.

State: Implemented and Tested locally with synthetic data. Live successor generation/adoption/activation,
continuous real-device behavior, numerical fertilizer acceptance and semantic/agronomic quality are
Unresolved. No schema/env/API envelope/dependency/CI or FE change, no production writes/provider calls,
restart/deployment or quota adjustment was performed by this implementation task. Existing production
draft is untouched and will not be silently migrated. After human-approved merge/deploy, use one new
bounded proposal and independent readback; do not blindly replay the old activation.
