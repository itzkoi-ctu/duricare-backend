# Thesis feature record proposal — care AI evidence binding

EVD-CARE-AI-EVIDENCE-BINDING-20261208, 8 December 2026 (Asia/Bangkok).
Human approved remediation after real R3 identified EVIDENCE_UNKNOWN on task 2.
Initial source: main 412cf334a81cf088333a869ed3f07d5468f28dd5, including PR #72's helper archive. Worktree reused
with permission; dedicated branch codex/care-ai-evidence-binding-001. No new
worktree, Issue, implementation commit or PR was created.

Implemented one immutable handle index shared by trusted prompt binding and
validation, context-bound format examples, bounded preflight before completion
reservation and defensive no-dispatch client checks. Original context/facts/
weather hashes, schema/API/env and numerical/authorization/adoption logic remain.
Unknown evidence is still rejected, rather than repaired into guessed proof.

Fresh final tests: Linux 205 PASS / 0 FAIL/ABORTED/SKIP, including 78
PostgreSQL-bound cases; 24 newly added cases. Windows 106 PASS is an overlapping
subset. Actual local HTTP + isolated PG tested two valid tasks through draft
adoption/activation and rejected unknown second-task handles without partial
writes or replay calls. UTF-8/context/index boundaries and missing evidence
are covered. JAR, architecture/Java conventions and diff checks PASS.

Challenges: retain the failed real-pilot evidence while improving model guidance,
keep trusted system data separate from untrusted text, avoid changing persisted
hashes, and enforce size/admission limits without another paid request. Earlier
internal 104/203 passes were followed by two additional boundary cases and final
106/205 reruns; counts are not additive. No failed paid pilot was repeated here.

State: Implemented, Tested offline; not Verified with the real provider or in
production. Semantic quality/entailment/field efficacy and fertilizer dosing are
not assessed. No API/schema/migration/deploy/provider call in this task. Canonical
shared docs remain unchanged; approved immutable docs revision is
8a3115ee23976b13f48b54662ed18940917a8d4f. Academic conclusions need human review.
