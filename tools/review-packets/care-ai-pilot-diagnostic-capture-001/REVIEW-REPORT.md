# Care AI pilot R2 — failure confirmed; offline diagnostic capture ready for review

Recorded 8 December 2026 (Asia/Bangkok). Evidence ID: EVD-CARE-AI-R2-CAPTURE-20261208.

## R2 functional acceptance — FAIL

Proposal `32b93880-2c56-4527-86d3-edbfdf48b788`, actor 3, ended in
`INVALID_OUTPUT / CCPA_INVALID_OUTPUT`, version 5, with no retained result.
The authoritative attempt ledger shows one embedding RETURNED and one completion
RETURNED (`deepseek-flash`), with provider-reported 8,105 input / 1,585 output
tokens. Actual provider HTTP count and cost were NOT MEASURED. Three sources
were captured in an 18,091-byte context. This establishes a rejection during
decode/validation after a provider response, not a valid proposal or a semantic
quality score. No failed provider body is retained; the exact invalid field is
UNKNOWN. No inferred field-level fix is claimed.

## Recovery and scope acceptance — PASS within recorded checks

Independent readback at 10:39:52 UTC / 17:39:52 UTC+7 confirmed AI OFF,
reminders OFF, same image `duricare-backend:release-48026011920`, original env
and files unchanged, health CSRF 200 / anonymous care 401. Previous job and
attempt fingerprints, profile, cycle, care logs and baseline were preserved.
There are two historical AI jobs / four attempts in total, zero active jobs,
zero adoptions, zero plans and zero executions. Human-declared zero fertilizer
history is not a field nutrient measurement. This readback made no business
writes, provider calls, configuration changes or restarts.

## Diagnostic gap — confirmed limitation

R2's OFF recovery recreated the backend before saving the diagnostic from the ON
container. Current logging is Docker `json-file`, without a configured file
sink. Searches of accessible logs found no matching diagnostic; old ON logs were
not recoverable through those checks. No destroy event for the old container was
observed. This capture-order defect explains missing detail, not the invalid AI
output itself. Reusing the old UUID, silently repairing responses, resetting the
daily budget, or another paid retry was not performed.

## Offline helper change — implemented, not staged to VPS

`diagnostic_capture.py` reads at most 2 MiB / 2,000 log lines with a three-second
read deadline (bounded child cleanup can add about one second). It accepts only
the diagnostic logger grammar, exact actor/proposal, fixed Java reason/field
enums, bounded index/length and content digest. It never saves raw logs, model
content, prompt, KB text, credentials or arbitrary fields. A missing match is
NOT_FOUND, never success. Atomic private Linux mode-0600 sidecar writes preserve
a prior CAPTURED record on later empty/failed readback. Matching records are
capped at eight; output outside these limits is not diagnosed by this helper.

`pilot_runtime_candidate.py` is a derived OFF-recovery candidate. Capture occurs
after original image/env/file checks and before recreate. Capture or save failure
does not prevent OFF. Existing drift guards remain. The candidate has no live
command runner or ON implementation; CLI exits 2. It is not an executable R3
operator, has no fresh pilot contract, and was not copied to production.

Changed artifacts only: diagnostic_capture.py, build_candidate.py (derivation),
pilot_runtime_candidate.py (derived candidate), candidate.patch,
test_capture.py, docker_lifecycle_test.py, finalize.py, and task-local evidence
and review documents in this directory. Application/API/DB/config/dependencies
were not changed; no new backend commit or PR was made.

## Fresh checks

- Offline Python suite: **37 PASS / 0 FAIL / 0 ERROR / 0 SKIP** on Windows.
  Actual subprocess timeout, output cap, stderr/nonzero handling; strict parser
  privacy/boundaries and Java enum parity; real local file persistence; injected
  restore order/failure/image/env guards; disabled live runner/window/CLI.
  Restore Docker/API/health operations here are doubles, not production tests.
- Actual local Docker lifecycle: **PASS**. One owned container, cached
  eclipse-temurin:17-jre-jammy image, network none, read-only root, no mounts,
  synthetic diagnostic stdout. Capture succeeded before removal, saved metadata
  survived removal and was not replaced by READ_FAILED. Exact existing container
  and volume inventories were preserved; fixture was removed.
- Current task backend source remains clean. Protected original 41 staged paths
  and binary diff hash match. Original R2 helper and result bytes unchanged.
- Initial 33-case Windows attempt: 1 failure / 7 errors retained separately:
  enum test regex omitted digits; four Linux-fchmod fixture errors and three
  restricted-temp rename errors. Harness regex and Windows fixture save were
  corrected; final tests ran with local temp-file access. A corrected 33-case
  pass preceded the expanded final 37-case suite; counts are not additive.
- Linux execution of the Python helper, VPS integration of the new helper,
  another AI pilot, new proposal adoption/activation, fertilizer dose validation
  and complete system acceptance: **NOT RUN**. Historical 181 JUnit results were
  not rerun and are not included in these counts.

## Next gate

Review this exact helper candidate first. Any subsequent live pilot needs a
fresh approved contract/window/budget and verified pre-OFF capture binding; do
not run R2 again. Keep AI and reminders OFF meanwhile. Application remediation
must be based on an actual diagnostic, not the generic INVALID_OUTPUT label.

Evidence: OFFLINE-TESTS.json, OFFLINE-TESTS-initial-Windows.json,
DOCKER-LIFECYCLE.json, DOCKER-SYNTHETIC-CAPTURE.json, DERIVATION.json,
PROTECTION-CHECK.json and ../care-ai-check-pilot-r2-readback-20261208/INDEPENDENT-READBACK.json.
Shared thesis files were loaded and SHA-256 matched at approved docs revision
8a3115ee23976b13f48b54662ed18940917a8d4f; canonical dirty docs were not edited.
