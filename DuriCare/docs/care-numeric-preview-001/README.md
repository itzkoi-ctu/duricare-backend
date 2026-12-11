# CARE-NUMERIC-PREVIEW-001

Backend read projection for reviewing a numeric care proposal or saved draft before the cycle has a bound ceiling.

Approved C0 packet SHA-256: `a988f90d3520ba02adc73a6b69bdf01e8e4904d8c66610e810f0d64fdc70d44f`.
Base: `97d4fc8207f035961a6fedb4aab7487e53e1551c`.
The five copied C0 files are immutable historical contract artifacts; their original review-state wording is retained.
Implementation status and fresh test results belong in the implementation report, not in those copies.

## Behavior

- GET AI proposal adds typed top-level `prospectiveBudget`; POST/replay/cancel views keep it null.
- GET plan detail adds the same projection. Optional `replacingPlanId` selects a scoped ACTIVE target.
- Authorized read-only REPEATABLE READ transactions hold the existing DTO and its projection in one snapshot.
- Java computes completed + scheduled reservations - the selected target's scheduled reservations + candidate.
- Adoption releases nothing. Superseding never releases completed contributions.
- A reviewed rule can provide `UNBOUND_RULE` before activation. A matching bound cycle reports `BOUND_CYCLE`.
- No projection is persisted; result/context/draft hashes, receipts, TTL, reservations and cycle state remain unchanged.
- Eligibility uses the existing governed repository without source admission locks or retrieval/provider dispatch.
- Read-specific rule eligibility propagates database/catalog failures to the outer safe 503 boundary. Existing
  mutation eligibility policy and admission locks are preserved.
- Mutation revalidation remains authoritative. READY is not a receipt, activation promise or agronomic certification.

## Files

- `CONTRACT.md`: approved semantics and compatibility.
- `prospective-budget.schema.json`: exact versioned wire contract.
- `API-EXAMPLES.json`: synthetic approved contract examples, not live responses.
- `FE-INTEGRATION.md`: frontend gates, bindings and read recovery.
- `TEST-MATRIX.md`: original C0 protocols; actual execution is reported separately.
- `THESIS-PROPOSAL.md`: task-local traceability proposal for human review.
- `VERIFICATION.json`: final named cohort counts and hashes of the JUnit evidence.

## Verification

Use Java 17 and existing Maven dependencies. Run `mvn -o -Dtest=Care*Test test` only with a disposable, separately
guarded PostgreSQL datasource. No production credentials, real providers, MQTT or Telegram are needed.
New cohorts are `CareBudgetPreviewTest`, `CareAiBudgetPreviewTest`, `CareBudgetEvidenceReadTest` and
`CareBudgetPreviewPostgresTest`; existing AI/plan PostgreSQL and loopback HTTP cohorts contain additional cases.
The governed integration case `careEvidenceAdmissionVerifiesLargeSnapshotOnceAndPersistsAtomically` also exercises
the real adapter's read-only eligibility before and after isolated source revocation.

The shared documentation checkout is preserved. Fresh evidence, full patch and report are held in the reviewed task
packet; no claim of production deployment or frontend acceptance follows from these local tests.
