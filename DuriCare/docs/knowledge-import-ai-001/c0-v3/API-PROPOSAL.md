# Proposed HTTP/DTO/error/state delta — KIA-1

All routes proposed, not existing application. Prefix P=/api/knowledge/imports.
JWT auth follows current API. ADMIN/eligible VERIFIED EXPERT only; no OWNER.
All responses Cache-Control:no-store; no raw provider diagnostics. No CORS
origins/credentials change; clients rely on body and locally retained UUID,
not Location headers unless explicitly exposed/tested later.

| Method/path | Request | Response |
| --- | --- | --- |
| GET P/{importId}/ai-suggestions/capabilities | no query/body | 200capabilities for owned preview |
| GET P/{importId}/ai-suggestions/source-map | no query/body | 200map metadata/blocks without duplicate full text |
| POST P/{importId}/ai-suggestions | Create below | 202accepted or200same-key replay |
| GET P/{importId}/ai-suggestions/{operationId} | no query/body | 200job/minimal receipt/result if allowed |
| POST P/{importId}/ai-suggestions/{operationId}/cancel | Cancel below | 200idempotent cancel state |

No server apply endpoint: result is a selection plan for the current browser
editor. Explicit local CAS/apply UUID handles buffer apply; confirm remains
POST P/{id}/confirm with its existing requestId/version/review/origin/bindings.
No implicit /agent/ask, /submit, /publish, /activate or embedding request.

Create exact required keys, unknown/duplicate keys rejected, JSON≤16384bytes:
{contractVersion:'KIA-1',operationId:UUIDv4,importVersion:nonnegativeInteger,
 extractionIdentityHash:sha256,blockMapHash:sha256,
 selection:{firstBlockId:string,lastBlockId:string},
 selectionHash:sha256,promptVersion:'KIA-PROMPT-1',
 outputSchemaVersion:'KIA-OUTPUT-1',budgetPolicyVersion:'KIA-BUDGET-1',
 scopeConsentVersion:'KIA-CONSENT-1',externalProcessingConfirmed:true}
No client-selected model, free-form prompt or budget. No raw text in request;
backend derives exact envelope. Hash mismatches409stale_selection, not rebind.
Blank/false consent400consent_required, explicit human action only. Valid JSON
Unicode rejected before SQL on NUL/unpaired surrogate; reject numbers used as
strings, unsafe/fraction/exponent/negative-zero offset/version and duplicate IDs.

Capabilities: {contractVersion,enabled,provider:'DEEPSEEK',model:'deepseek-flash',
promptVersion,outputSchemaVersion,blockMapVersion,budgetPolicyVersion,
externalProcessing:true,manualAvailable:true,limits:{selectionUtf16:16000,
selectionBlocks:320,messageUtf8:32768,maxSuggestions:20,maxAttempts:3,
outputTokens:4096,jobWallSeconds:300,remainingPreviewJobs,remainingActorDayJobs},
sessionExpiresAt,observedAt,readiness:'READY'|'UNAVAILABLE'|'DISABLED'}.
These are support-level limits; primary UI shows human-friendly scope/lượt.
Ownership/current role checked before these fields or disabled flag exposed.

SourceMap: {extractionIdentityHash,textSha256,normalization,blockMapVersion,
blockMapHash,blocks:[{id,ordinal,segmentId,start,end,textSha256,selectable,flags}],
gaps:[{start,end,textSha256}],expiresAt}. Text is already in owned preview;
no extra raw document fetch. Response≤1MiB; map construction overflow explicit.

Job: {operationId,importId,version,state,acceptedAt,updatedAt,deadlineAt,
extractionIdentityHash,blockMapHash,selectionHash,resultHash:null|sha256,
contentAvailable:boolean,applyEligible:boolean,safeReason:null|string,
progress:{phase:QUEUED|SENDING|WAITING_PROVIDER|VALIDATING|FINISHED,attemptsUsed,
maxAttempts:3},provider:{name,requestedModel,returnedModel:null|string},
usage:{inputTokens:null|integer,outputTokens:null|integer,costEstimateUsd:null|string,
costBasis:UNKNOWN|PROVIDER_USAGE_PRICELIST|RESERVATION_ONLY},
result:null|{suggestions:[{suggestionId,clientChunkKey,title,topic:null|enum,
stage:null|enum,originalExcerpt,content,locator,selectedSpans,locatorStatus:
EXACT_SPAN,rationale,reviewFlags}],coverage:{selectedFirstBlockId,
selectedLastBlockId,selectedUtf16,consideredBlocks,suggestedBlocks,
unselectedDocumentUtf16},warnings:[]}}.
All ranges/contents/locators/client keys reconstructed by backend; model response
shape differs deliberately. Null usage stays null. No percent progress.
Stable resultHash excludes current state/eligibility; applies only to content.

Cancel exact keys≤1024bytes: {cancelOperationId:UUIDv4,expectedJobVersion:integer}.
Same cancel key/body returns stored outcome; different body409. Operation keys
share actor namespace with create, use kind binding; actor/import ownership
required. Cancellation is job-only, not DELETE preview. Cannot claim zero cost.

Authorization order: JWT filter → allowed operational role/current write status
→ actor-private import ownership (known other actor404) → feature/readiness →
payload/state. Previews owned by another ADMIN are still private. Before import
purge, job lookup cannot bypass existing preview ownership; after preview record
disappearance, lookup can return own minimal tombstone by actor+UUID+importId
only, no result/content/feature details, never another actor's existence.
This minimal GET does not restart a job; capabilities/create/map return404.
Same-actor JWT refresh/re-login allows own result while current role, owner,
READY preview, map/result hash and TTL remain valid. No re-dispatch or autoapply.
Actor change/role mismatch or preview invalidation still deny/fence content.
Any expert eligibility revocation denies result/dispatch without data disclosure;
worker settles accounting privately even if caller now forbidden.

Error envelope matches Import Error shape:
{error:'knowledge_import_ai_error',code,message,fieldErrors:[{field,code,message}]}.
Existing authentication {error:'unauthorized'}401 and forbidden403 retained.
400invalid_request/validation/consent_required/invalid_range;
404import_not_found/job_not_found (precommit404notfinal);
409idempotency_conflict/stale_version/stale_selection/import_consumed/
import_cancelled/stale_result/actor_changed;
410import_expired/result_expired (only after ownership);
413request_too_large/selection_too_large/map_limit;
429actor_busy/queue_full/job_limit/budget_exhausted (Retry-After only finite wait);
503ai_disabled/ai_schema_not_ready/ai_provider_unavailable/ai_recovery_required.
Provider failures after accepted POST are job terminal reasons, not ambiguous
new HTTP503with no readback identity. 5xx/senderror never echoes provider body.

Model output NO_SUGGESTIONS is valid successful no-content outcome, not an
error or fabricated GENERAL chunk. Partial scope is always labeled. Terminal
results after TTL/cancel/consume are never applyEligible even if stored digest
proves they were previously valid. An immutable receipt is not live authority.

## Replay and enabled-state refinement
Hash/replay uses stored original server policy/auth binding; see budget supplement.
Same key after auth refresh returns existing job; rotating jti does not change
request/admission identity. Fresh current eligible same actor can read result
and cancel/apply eligibility before preview expiry with no new provider dispatch. ai_disabled blocks
new create/map/capabilities provider-readiness disclosure after ownership; owned
minimal GET/cancel remains usable when gateOFF and schema is present, without
model initialization. Missing new schema withOFF gives bounded503 only on these
new routes, never breaks manual import.403must not disclose private prior result.
409preview_near_expiry when original job/preview deadline cannot fit65s; access
token nearing expiry alone is handled by normal auth refresh, not new AI job.
Create consent input exact text is the source-map-derived selection and only that
selection; verify all server options/prompt/selection pins before reserving budget.
API UUID namespace is actor-wide across imports and CREATE/CANCEL; duplicate or
wrong-kind ID409, other actor same UUID independent. All integer counters safe
nonnegative bounds; IDs use UUID/decimal string where existing API requires.
Canonical digests use KIA-CANON-2 bytes only; CANONICAL-VECTORS.json binds exact
escapes/key order/integers. Protocol numbers are safe integers; IDs beyond safe
range and fixed-scale monetary values are validated decimal strings.
Server title/rationale strips using existing Java strip before field validation;
empty after strip invalid; hash stores normalized approved suggestion. Source
excerpt itself uses existing import reconstruction, not metadata trimming rules.

## Cancellation response KIA-CANCEL-1
Cancel returns current Job plus cancellation:{nextAttemptPrevented:boolean,
possiblyDispatched:boolean,priorAttemptsUsed:integer,remoteCancellationConfirmed:
false,providerCostStatus:UNKNOWN|PROVIDER_USAGE_PRICELIST}. A queued never-reserved
job can be BEFORE_DISPATCH; a RETRY_WAIT job after prior attempts is AFTER_DISPATCH
even if no current HTTP flight. An uncertain reservation never becomes sent=false
by timeout/lease expiry. See the normative cancellation refinement in budget policy.
