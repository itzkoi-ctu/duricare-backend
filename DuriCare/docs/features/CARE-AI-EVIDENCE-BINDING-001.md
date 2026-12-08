# Care AI evidence binding — CARE-AI-EVIDENCE-BINDING-001

Status: implemented and tested offline in codex/care-ai-evidence-binding-001,
base 412cf334a81cf088333a869ed3f07d5468f28dd5. Not committed, pushed, deployed or real-provider accepted by this
task. Feature admission remains OFF in the last independently accepted runtime;
this implementation performs no runtime operation.

## Problem and change

Real R3 failed with EVIDENCE_UNKNOWN / EVIDENCE_HANDLES at taskIndex 1. A second
task referenced an identifier absent from the captured context. The raw failed
token was not retained. This does not establish the cause of R1/R2 or prove the
model copied the old fictional example.

CareAiEvidenceIndex now supplies one deterministic, immutable index for prompt
binding and validator membership. Only sources, observations and history mint
handles. Server-generated trusted system data lists the exact authorized values
and a format example using the current request's permitted check kind, window
and existing handle. Untrusted objectives/passages never enter that trusted
projection. Unknown references remain a hard rejection for the whole proposal.

CareAiPrompt does not modify the captured context, public DTOs or stored facts/
weather/context hashes. The provider user message remains the original envelope.
The old fictional examples remain legacy decoder/validator fixtures, but are
no longer included in the production system message. For missing evidence or
fertilizer-only requests, the example illustrates NEEDS_INPUT without inventing
a dose; it is not an instruction to disregard an applicable reviewed envelope.

## Bounds and unchanged responsibilities

Existing context limit 49152 UTF-8 bytes, output limit 65536 bytes, one embedding
and one completion reservation, 4096 requested output tokens and existing HTTP
deadline remain. Trusted system text is additionally bounded to 16384 bytes and
the evidence index to 128 distinct handles. Preflight occurs before reserving
completion. The client defensively refuses an invalid/oversized context without
HTTP. There is no paid repair, retry, fallback, handle guessing or deletion.

Public API/schema/configuration/dependencies are unchanged. Validator logic after
index construction, source-citation requirements, reviewed-envelope arithmetic,
budgets, scoping, replay and adoption/activation guards remain. Irrigation remains
an inspection/check, without water volume/duration or equipment commands.

## Fresh technical evidence

Final Linux isolated cohort: 205 PASS / 0 FAIL / 0 ABORTED / 0 SKIP, 13 suites,
including 78 PostgreSQL-bound cases and 24 new cases relative to the prior
181-case cohort. Windows focused subset: 106 PASS, overlapping the Linux cohort.
Actual loopback HTTP stand-ins exercise serialization, exact user context,
one-request transport, success/rejection and response envelope behavior. New
PostgreSQL cases cover full two-task proposal/adoption/activation, foreign and
fictional second-task references with no partial plan or redispatch, and prompt
preflight before completion reservation. Fake source/model/envelope data are
software fixtures, not expert or field validation. No external provider request.

JAR package, architecture check (923 files), checker self-test
(12 fixtures), whitespace and source-correspondence review PASS. The owned
networkless fixtures were removed; existing container/volume inventory preserved.

## Acceptance limits

Real-provider pilot after this code, production release, semantic entailment,
agronomic correctness and fertilizer-dose acceptance remain NOT RUN/NOT ASSESSED.
The whitelist remains necessary: prompt improvement cannot guarantee that all
future model outputs will be valid. Exact original R3 raw output was not replayed;
tests reproduce its rejection category/location using explicit synthetic tokens.
Prior R1/R2/R3 and 181-case evidence remain historical, not fresh passes here.

Evidence ID EVD-CARE-AI-EVIDENCE-BINDING-20261208. Exact diff/source manifest,
205 named results, XML subset, isolated runtime record and thesis proposal are
in the human review packet. No Issue/implementation commit/PR exists yet.
