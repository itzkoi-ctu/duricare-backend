# KIA-OUTPUT-DIAGNOSTICS — READY FOR HUMAN REVIEW

Date: 2026-12-04, Asia/Bangkok. State: Implemented and locally Tested; live diagnosis Unresolved.
Branch: `codex/knowledge-import-ai-output-diagnostics`. Base: `4ca200fd71722051b0b6a19db9f2986fdd267668` (BE main, PR56 merge).
Shared docs: `E:\CTU\LuanVan\duricare-worktrees\docs-rag-origin-chat-quality-20261123`, immutable revision `8a3115ee23976b13f48b54662ed18940917a8d4f`.
All 11 previously approved document blobs were loaded and SHA-256 verified again; the dirty docs checkout is untouched.

## Problem and evidence boundary

The user-observed import failed with public `invalid_output`. The preceding read-only investigation recorded two completed DeepSeek responses (one format-repair attempt), a terminal FAILED job and a released provider slot. The transient content was already scrubbed. This is historical evidence, not a newly repeated provider call.
The old validator collapsed finish, decoding, schema, source-range and size failures into one code. The original rejected field is UNKNOWN. A malformed JSON response, token exhaustion or missing prompt instruction is not established as the cause.

## Final change

- AiFailure keeps its existing public status/code/message and adds a package-private finite Diagnostic enum/field. It carries no raw provider/source value and no cause.
- AiOutput records the failing validation phase: finish/empty/byte cap, strict JSON canonicalization, exact fields/schema/outcome, IDs/membership/order, title/rationale/taxonomy/flags, reconstructed source and size checks. Its acceptance predicates, limits, server-derived spans and public invalid_output behavior stay the same. A phase is the first failing check, not a semantic quality judgement.
- AiWorker logs only typed operation UUID, numeric attempt ordinal and the allowlisted enum. It passes the same INVALID reply with original usage/model metadata to the existing finish state machine. Unclassified failures before output validation use SOURCE_RECHECK_REJECTED rather than claiming bad provider JSON. No exception/stack trace, model name, finish string, unknown field name, title, excerpt, rationale, prompt or response body is logged by this new line.
- Four test files cover rejection categories, real worker control flow, public HTTP error compatibility, and the actual PostgreSQL + loopback SDK path through one repair, final failure, scrubbing and slot release.
- This report and THESIS-PROPOSED.md are the documentation delta for review. The shared docs checkout is not modified.

Example log shape (synthetic identifier):
`Knowledge import AI validation rejected operation=00000000-0000-4000-8000-000000000000 attempt=1 reason=BLOCK_RANGE_ORDER`

Diagnostics remain internal logs, not new API/DTO/receipt/schema fields. No prompt/version, model, fallback, budget, retry, migration, env, MQTT, CI/CD or frontend change. Valid output still uses only server-reconstructed source text. The existing no-Gemini-fallback dedicated import lane is preserved.

## Fresh verification

Latest result per suite, no summing repeated runs: **272 PASS / 0 FAIL / 0 ERROR / 1 SKIP**.
The 48 added cases are 43 validator cases, 3 worker cases, 1 HTTP test iterating all 24 internal categories, and 1 PostgreSQL/loopback test. Iterations and assertions are not counted as extra tests.

| Suite | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| AiBlocksOutputTest | 9 | 0 | 0 | 0 |
| AiCanonicalTest | 32 | 0 | 0 | 0 |
| AiConfigurationTest | 3 | 0 | 0 | 0 |
| AiHttpTest | 7 | 0 | 0 | 0 |
| AiOutputDiagnosticsTest | 43 | 0 | 0 | 0 |
| AiPgIntegrationTest | 33 | 0 | 0 | 0 |
| AiProviderWireTest | 8 | 0 | 0 | 0 |
| AiWorkerDiagnosticsTest | 3 | 0 | 0 | 0 |
| ImportAdmissionPgTest | 15 | 0 | 0 | 0 |
| ImportBoundaryTest | 13 | 0 | 0 | 0 |
| ImportCatalogCompatibilityIntegrationTest | 21 | 0 | 0 | 0 |
| ImportCatalogDumpRestoreIntegrationTest | 0 | 0 | 0 | 1 |
| ImportCatalogRepresentationsTest | 13 | 0 | 0 | 0 |
| ImportDocxHyphenTest | 8 | 0 | 0 | 0 |
| ImportExtractionTest | 33 | 0 | 0 | 0 |
| ImportFormatLimitsTest | 5 | 0 | 0 | 0 |
| ImportNoFetchTest | 1 | 0 | 0 | 0 |
| ImportPreviewBoundaryTest | 11 | 0 | 0 | 0 |
| ImportProcessTest | 7 | 0 | 0 | 0 |
| ImportTopologyTest | 7 | 0 | 0 | 0 |

Named new checks: rejectsEntireOutputWithSafeInternalCategory (38 parameter fixtures), rangesMustStayWithinSelectionInOrderWithoutOverlap, reconstructedExcerptLimitsRemainEnforced, excessiveSpansAreRejectedByExistingSourceValidator, longMixedLocatorIsRejected, acceptedResultStillReconstructsOnlySourceAndNullTaxonomy; realOutputValidationCategorySurvivesWorkerAndNoExtraCallIsMade, sourceRecheckFailureIsNotMisreportedAsBadModelJson, successfulValidationKeepsOriginalReplyAndResultWithoutRejectionLog; internalRejectionCategoriesNeverChangePublicErrorBody; invalidOutputWorkerLogsSafeCategoryAndKeepsSingleRepairAndScrub.

Source-reconstruction span overflow is caught by the existing span validator and reports SOURCE_RECONSTRUCTION. The later defensive SPAN_LIMIT/RESULT_SERIALIZATION/RESULT_BYTES_LIMIT branches are retained, not individually demonstrated through an admitted live source; all enum values are tested for HTTP non-disclosure. No claim that every defensive branch has production-reachable fixture coverage.

PostgreSQL 17.12 was run only in the task-owned loopback container from a cached image. AI tests used a non-superuser BYPASSRLS compatibility role; legacy import tests used a separate non-superuser/non-BYPASSRLS role. Provider tests used local HTTP servers and synthetic documents only. Both task-created containers are stopped and volumes retained. The opt-in real dump/restore test is SKIP; no restore was performed for this change. Production DB, provider and app startup were not used.

JAR packaging PASS; package command skipped tests intentionally after the separately executed test runs. Full-project broad regression, a live authenticated AI request and agronomic/semantic quality scoring are NOT RUN.

## Earlier failed attempts, retained

The first worktree checkout hit Windows long paths; Git removed that failed checkout. The same approved path/branch was created using per-command core.longpaths=true, without changing global config. A baseline helper first failed while printing Unicode; rerun with UTF-8 succeeded. Initial test compile used long literals for Integer fixture fields, then corrected. The next HTTP test failed when a repeated Mockito when() evaluated its previous throwing stub; changed to doThrow(). Final runs above are green. The first disposable PG setup detected the temporary initialization socket too early; switched readiness to TCP and retained the stopped failed fixture. A first packet build hit another Windows long-path limit while copying a snapshot; final packet uses short flat snapshot filenames and an owned temporary reconstruction directory, without changing global settings. These are harness/setup corrections, not proof of additional production faults. Logs remain in the evidence folder.

## Preservation and remaining gate

41 original staged entries and their diff hash are checked before/after. The three dirty files in the earlier feature worktree and the approved docs revision are checked unchanged. Task index remains empty; no commit/push/PR/deploy or live model call.
The full candidate patch, exact raw/canonical file manifest, normalized patch apply/reverse/reconstruction checks, original failed logs, JUnit cases and final seal are in the adjacent investigation evidence directory. See DIAGNOSTICS-BASELINE.json and TEST-RESULTS.json.

This improves diagnosis; it does not repair or retrospectively identify the original live rejection. Stop for HUMAN review. After reviewed code is merged/deployed by the human, a separately approved bounded real pilot can establish the actual failing category. Do not rerun the old job or weaken validation to force success.
