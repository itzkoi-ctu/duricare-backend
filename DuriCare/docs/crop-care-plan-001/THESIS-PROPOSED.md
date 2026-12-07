# Proposed thesis implementation record

Evidence ID EVD-CROP-CARE-PLAN-001-BE-20261207. Implementation candidate on codex/crop-care-plan-001,
base82695160f1c5ef016703652b7e0f89fc2249da3e. No commit/PR/merge/deployment is claimed.

The change separates future care tasks from actual work, uses exact nutrient/product arithmetic,
explicit cohort counts and one shared cycle ledger, then creates tasks only after human acceptance.
Immutable receipts support recovery; factual over-budget work is preserved with review status and
corrections remain historical. Existing mutable free-text logs coordinate with this ledger. Personal
Telegram care reminders require independent consent and current Farm/Zone/binding checks.

Technical methods: pure Java arithmetic/canonical vectors, disposable PostgreSQL transaction/trigger/
role/concurrency probes, actual loopback HTTP with explicit fake authentication identity, module-only
Spring OFF/ON configuration startup, fake Telegram transport and affected regression. Exact fresh
counts and named methods are in the task evidence report; overlapping runs are not added together.

Challenges retained: initial JVM native-memory failure; generic PL/pgSQL trigger accessing fields of
other table record types; HTTP fixture bean/security filter order; compile mistakes while wiring
observability; jsonb key ordering in an over-strict HTTP string assertion. Failed runs are preserved.
No synthetic rule approval is described as a real expert's decision. Professional crop-dose validity,
AI quality, field outcomes, latency and real delivery are not measured by these tests.

Approved shared thesis/FEATURE_LOG.md and thesis/evidence/README.md were loaded from revision
8a3115ee23976b13f48b54662ed18940917a8d4f. Shared dirty docs remain untouched; this is a task-local
proposal for later reviewed documentation publication. Final academic conclusions belong to HUMAN.
