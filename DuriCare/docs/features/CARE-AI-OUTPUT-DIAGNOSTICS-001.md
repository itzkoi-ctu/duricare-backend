# CARE-AI-OUTPUT-DIAGNOSTICS-001

Status: implemented and tested offline; human review pending. Evidence: `EVD-CARE-AI-OUTPUT-DIAGNOSTICS-001-20261208`.
Branch `codex/care-ai-output-diagnostics-001`, base `10266bfd1bf1d342b662f36f375abec9aa416d57` (merged PR #70).

## Problem and verified boundary

The independently read-back check-only pilot `1872b42f-6be9-4ea8-adc0-577d845e5978`
finished INVALID_OUTPUT after one returned DeepSeek completion. Input/output usage was
7558/1336 provider-reported tokens. The failed raw completion was not retained, so its exact
violating field cannot be recovered or asserted. No proposal was adopted, no plan activated.
AI/reminders were independently restored OFF by the prior pilot; this implementation makes no live call.

## Change

`CareAiOutputDiagnostic` carries fixed reason/field enums and a bounded task index (-1 or 0..19).
Worker diagnostics contain only actor/proposal identity, pre-transition job version, epoch,
COMPLETION attempt kind, UTF-8 content length and SHA-256. They never log raw JSON, prompt,
source text, arbitrary property names, model-authored values, provider error messages or stack traces.
Provider-envelope diagnostics have unavailable content length/hash. No new database retention is introduced.

Decode distinguishes byte/UTF-8/JSON/depth/array/text/scalar failures. Task validation distinguishes
shape/value/ID/kind/handle/nonnumeric/date errors. Existing status/code and validation requirements
are preserved. Nested domain errors may still use DOMAIN_VALIDATION; diagnostics do not prove semantics.
Logging is confined to provider envelope or candidate decode/validation; later source/freshness failures
are not relabeled as invalid model output. Raw failed content remains unpersisted.

The system prompt now states the actual field limits, requested-kind restriction, ID/date/handle/text
rules and complete fictional check-only/NEEDS_INPUT examples. Example handles are not authority:
they must be replaced with exact handles present in the actual context. There is no repair, trimming,
normalization, silent field omission, retry, fallback or numerical-safety relaxation.

API DTOs/routes, SQL/migrations, catalog checks, authorization, quotas, cancellation fences,
adoption/activation confirmation and feature defaults remain unchanged. The internal model reply
adds optional diagnostic metadata; the existing five-argument constructor is retained for adapters.
No dependency, configuration, broker, Telegram, weather, RAG ranking or infrastructure change.

## Fresh verification

Linux Java17/PostgreSQL17.6: **181 PASS / 0 FAIL / 0 ERROR / 0 SKIP**, 12 JUnit classes.
47 new cases are included in that total; 74 cases use the isolated PostgreSQL fixture.
The existing compiled classes run on JUnit Platform 6.0.3 with a local launcher and cached dependencies.
Both Docker fixtures share a networkless namespace. Source and Maven cache are mounted read-only.
External provider requests and production connections: zero. Fixture containers are stopped, volumes retained.

Windows final diagnostic unit: 32 PASS; offline Maven package PASS. Architecture guard/self-test
and whitespace checks PASS. Windows combined regression is not clean: an initial run had 1 failure/3 errors
in newly authored fixture tests (corrected); the later run had 9 errors amid connection exhaustion,
including five explicit BindExceptions and four wrapped readiness/store failures. Its 172 successes
do not replace the Linux run. The first Linux run had 180 PASS/1 FAIL: the new cancellation test
did not observe request arrival within its two-second setup wait. Only that fixture wait/timeout
was changed (not the application's deadline), then all 181 cases reran. Preserve every failed report;
do not count repeated cohorts twice.
An intermediate 181/181-successful JUnit run required a controlled container stop because the local launcher
left library background threads alive. Its actual exit143 and saved completion proof are retained.
Only the artifact launcher was changed to exit after its summary; the final complete run exits0 normally.

Full named cases, runtime/image IDs, source hashes and failure history are in the operator-held
review packet `care-ai-output-diagnostics-001-20261208` (IMPLEMENTATION-REPORT.md,
LINUX-JUNIT-RESULTS.json, LINUX-EXECUTION.json, FINAL-BUILD-CHECKS.json, SOURCE-MANIFEST.json).

## Limits and next gate

No full application/image startup, live model/RAG call, production migration, flag change or deployment
was performed. The new prompt's real output reliability and agronomic quality remain unmeasured.
The old live pilot remains failed; a separately approved bounded post-deploy pilot is required.
Numeric fertilizer proposals still need a professionally reviewed applicable envelope; none is installed here.
Human review of this diff precedes staging/commit/push. PR creation, merge and deployment remain human-owned.
