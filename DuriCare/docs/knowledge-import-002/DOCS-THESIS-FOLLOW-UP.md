# Proposed project/thesis update — KNOWLEDGE-IMPORT-002

This is a reviewable delta proposal, not an edit to the dirty canonical docs
checkout. Historical import implementation reports and the approved C0-v2 packet
are preserved. Do not replace a historical test total with a new one silently.

## CURRENT_STATUS / TASKS / FEATURE_LOG

Backend import was merged at main
`a90d1b0ef6c6abd1a84b7696e458ccee48bc96b4`. Local acceptance now exercises
the packaged production import classes, actual PostgreSQL/JWT/child parser and
two isolated replicas. Explicit expansion preserves the synthetic historical
rows and existing function bodies. Restart and OFF/archived-module retention
rollback preserve the durable import history; subsequent reads identify an
outdated snapshot after a manual save without import hooks.

State this as **local module acceptance**, with counts linked to the current
execution report. Keep full production startup, actual deployment/rollback,
production migration/enablement and FE-to-BE runtime acceptance **NOT RUN**.
The frontend owner's own mocked-browser results are a separate evidence class.
Import defaults OFF; publication/worker/activation/reader permissions are unchanged.

## Thesis methods and results

Describe document ingestion as a draft-authoring aid: TXT/Markdown/text-bearing
PDF/DOCX → bounded extraction → human review/classification/chunk editing → atomic
draft confirmation with import lineage. It does not automatically approve,
publish, retrieve or assert agricultural correctness. OCR and remote URL fetch
are not part of the implemented import contract.

The dataset for this local acceptance is synthetic: the approved C0-v2 one-page
PDF and paragraph/table DOCX, plus short TEST-only UTF-8 plain text and Markdown.
Keep fixture hashes and format names in the evidence manifest. No farmer data,
private document or real agronomic recommendation is used. This is a software
acceptance dataset, not a semantic benchmark or expert-labelled knowledge corpus.

Report startup/schema safety, ownership isolation, deterministic replay,
concurrent confirmation, cross-replica admission/disconnect, retention and
provenance as measured behaviors. Cite named receipts and exact test selections;
do not add totals from overlapping runs or describe assertion counts as unique
user scenarios. The existing extraction/malformed-format tests have different
coverage from the four happy-format image checks.

Limitations: full production application/broker startup, physical deployment
rollback, production topology/TLS/storage, real browser-to-BE integration and
long-lived 30-minute wall-clock preview expiry were not newly exercised by the
module image sequence. Existing controlled-time expiry tests are separately
identified in the import regression evidence. No semantic accuracy, OCR quality,
performance SLA, zero-data-loss or general production-readiness claim follows.

## Next work

Independently review FE remediation against this unchanged contract, then run
an explicitly scoped FE-to-BE local acceptance. Production enablement needs its
own target-specific operational review. OCR is a separate contract/dependency
decision and is not required to close this local acceptance task.
