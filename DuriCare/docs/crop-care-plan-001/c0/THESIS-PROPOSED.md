# Proposed thesis record for care planning

Evidence ID EVD-CROP-CARE-PLAN-001-C0-20261207. Status Planned; contract under human review. No implementation/experimental fertilizer recommendation or field outcome is claimed.

Motivation: turn supported advice into a reviewed future care schedule while preserving the distinction between annual/event nutrient amounts, planned tasks and actual work. Baseline care logs are mutable free-text observations; Tree count is not a population count; notification routing is currently alert-specific.

Design proposal: deterministic Java calculation from separately reviewed agronomic recipe artifacts; explicit cohort and reconciled shared nutrition cycle; immutable proposal/input/source snapshots; user acceptance; atomic task/reservation/execution/CareLog/receipt; daily evidence review without autonomous dose changes; independent consent for private Telegram reminders. Raw/mocked NPK never calibrated into field dosage.

Source: BE82695160f1c5ef016703652b7e0f89fc2249da3e; FEaf1eac648038b963def702d5e0715b61517abe34; approved shared docs8a3115ee23976b13f48b54662ed18940917a8d4f. No new branch/implementation commit/PR exists. Human approval in chat authorizes C0 preparation only; D01–D08 and future implementation/design/runtime remain distinct gates.

Evidence method: immutable source/document bindings, synthetic canonical/arithmetic fixture reference checks, manifest reconstruction/apply/reverse and protected workspace comparisons. These artifact checks do not establish Java behavior, PostgreSQL atomicity, authorization runtime, AI quality or agronomic accuracy. All runtime protocols in ACCEPTANCE.md are NOT RUN. Historical Wokwi/Telegram/test counts are not counted as fresh tests.

Shared thesis/FEATURE_LOG.md and thesis/evidence/README.md loaded at approved revision; dirty shared docs preserved. This file is task-local text proposed for a later reviewed docs change. Future Chapter5 may describe planned method now, measured behavior only after isolated/runtime acceptance; no quantitative accuracy/yield claim follows from the design.
