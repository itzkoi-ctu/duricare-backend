# Shared thesis update proposal

## POSTGRES-CATALOG-COMPAT-001 — 02/12/2026

Status: Implemented / Tested locally; production migration and cutover NOT RUN.

Motivation: a logical restore of Supabase PostgreSQL 17.6 into the VPS PostgreSQL 17.12 rehearsal retained data but changed deparsed varchar-array CHECK/index representations, causing strict origin/catalog guards to refuse readiness. This is a representation/round-trip compatibility problem, not evidence of lost rows or a claim that minor version alone causes it.

Implementation: new explicit owner-run expansion/rollback resources replace only korg/korg2 verifier bodies, preserving historical SQL files. A finite 29-entry whole-definition map is generated offline from reviewed contracts; runtime never strips arbitrary casts or predicates. Java accepts only old/new reviewed body hashes and normalizes publication constraint/index definitions while retaining owner, RLS, ACL, trigger, uniqueness and other catalog checks. No API, DTO, table, environment flag or CI/CD change.

Verification: PostgreSQL 17.6 focused 33 PASS; PostgreSQL 17.12 related suites 227 PASS / 1 SKIP, using latest result of each class without adding reruns. The skip is the opt-in pristine catalog capture helper. Real pg_dump/pg_restore of a synthetic 18-table/3-row fixture across 17.6→17.12 reproduces refusal before the compatibility migration, accepts after it, closes readiness after rollback, and accepts after reapply; independent row hashes match. Negative tests cover semantic/privilege drift; an owner without superuser/BYPASSRLS can migrate and pass active checks. CRLF operator scripts, atomic rollback and exact legacy-body restoration are tested. Offline JAR package PASS. Earlier fixture/configuration failures are retained and not relabeled as passes.

Limits: whole-repository broad suite NOT RUN; local HTTP regressions use guarded Spring contexts and mocked providers. The actual VPS backend has not been booted with this patch/DB; no live migration, provider call, deploy or cutover in this task. Prior 61-table/397704-row rehearsal is separate historical evidence, not rerun here. No AI accuracy conclusion.

References: branch codex/postgres-catalog-compat-001; base 4194eac0f0af0253c5a2a447cf9a21c1000f6e05; no task commit/PR yet. Approved DOCS_REVISION 8a3115ee23976b13f48b54662ed18940917a8d4f. Evidence ID POSTGRES-CATALOG-COMPAT-001-20261202; review packet postgres-catalog-compat-001-20261202 with REPORT.md, TEST-SUMMARY.json, candidate.patch, CANDIDATE-MANIFEST.json and FINAL-SEAL.json. Original 41 staged paths/diff retained; new task index remains empty.
