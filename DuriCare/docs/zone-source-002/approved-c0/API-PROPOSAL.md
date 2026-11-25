# API delta — proposal only

Prefix includes /api. No endpoint below is added in this C0. D01–D08 govern.
Current DTOs/errors remain at pinned source. No onboarding/FE-FARM-SETUP change.
All new responses no-store. IDs/versions in new DTO/commands are canonical decimal
strings 1..9223372036854775807, expectedVersion may be "0". Original APIs retain
numeric contracts; FE rejects unsafe rounded values, never guesses IDs. URLs use
percent-encoded exact zoneCode, no renaming. Body input UTF-8 <=16384 bytes.

## Existing endpoints: reuse and deliberate changes

| Method/path | Auth/scope | Existing request/response and validation | Change/recovery |
| --- | --- | --- | --- |
| GET /zones/{zoneCode}/sensors | ADMIN/own OWNER | Array SensorResponse(id,zoneCode,type,unit); actual persisted IDs | Reuse. No Sensor CRUD. New status handles bounded wizard inventory |
| GET /v2/admin/source-providers | ADMIN | afterId default0, limit20 max100, adapterKind MQTT/IOTLAB_HTTP, includeRetired bool | Reuse bounded live inventory; no provider call/reservation |
| GET /v2/admin/source-streams | ADMIN | Same page bounds; providerId,nodeId,sensorType,includeRetired; public DTO | Reuse; keyset ID live view; refresh detail before submit |
| GET /v2/admin/source-streams/{id} | ADMIN | provider/node, namespace/external ID, latestAssignmentVersion including closed, currentAssignment, acquisitionSupport | Reuse ADMIN-only; compatibility is not readiness/online |
| GET /v2/admin/source-routing-contract | ADMIN | no params; exact grammar/filter, unsigned/auth warning, source flags | Reuse; no request connects broker |
| POST /v2/admin/source-providers | ADMIN | code<=64, adapter kind, configRef<=128, displayName<=200 ->201 ProviderResponse | Keep advanced API; not new wizard/provider-credential UI |
| POST /v2/admin/source-nodes | ADMIN | providerId, kind STATION/DEVICE, externalId<=255, displayName<=200 ->201 NodeResponse | Reuse service inside new command; old keyless endpoint retains no receipt |
| POST /v2/admin/source-streams | ADMIN | providerId,nodeId or exact topic, externalId<=255,sensorType ->201 StreamResponse | Reuse service; same-provider IoTLab raw-ID unique DB authority |
| POST /v2/admin/source-streams/{id}/assignments | ADMIN | sensorId,expectedVersion,expectedUnit<=64,expectedExternalSensorId<=255,mqttTopic<=1024,reason<=1000,reactivatePolling | Preserve response AssignmentResponse/status200. When new gate ON share Sensor FOR NO KEY UPDATE + fresh post-lock ambiguity reads with façade; never claim exact legacy replay |
| DELETE /v2/admin/source-streams/{id}/assignments/current?version= | ADMIN | positive latest current version ->204 | Share close-only retired guard after expansion. Still no legacy operation receipt or close audit |
| PUT /v2/admin/iotlab-mappings/{id}/source-binding | ADMIN | streamId,expectedMappingVersion ->204 | Reuse within initial command transaction; no automatic network validation/enablement |
| GET /v2/zones/{zoneCode}/sources | ADMIN/own OWNER | current+history list cap200, overflow400 | Keep as is; new bounded scoped history below supports wizard |
| GET /v2/zones/{zoneCode}/sensors/{type}/readings and /latest | ADMIN/own OWNER | optional streamId/from/to; SHARED_V1 or SOURCE_DIAGNOSTIC_V1, configured cap/range | Reuse read-only diagnosis; /latest by recordAt is not last receipt |
| /admin/iotlab/mappings, /status | ADMIN | Existing mapping/state DTO; list currently unpaginated | Not polled by new wizard; new bounded local summary below. /validate,/sync,/reset-progress not invoked |

Nothing is removed. Existing generic errors include SOURCE_REQUEST_INVALID400,
SOURCE_CONSTRAINT_CONFLICT409, SOURCE_* conflicts, metadata/schema503; no change
to unrelated GlobalExceptionHandler/JWT/CORS origins/credentials. New routes use
new controlled errors; callers rely on status/body, not unexposed headers.

## New GET /v2/admin/source-nodes

ADMIN only; existing discovery gates plus new gate. Query providerId required,
afterId default"0",limit20 max100,includeRetired false. Reject unknown/duplicate
query keys, noncanonical IDs/bools. Response `{items:[{id,providerId,kind,
externalId,displayName,retiredAt}],page:{limit,nextAfterId}}`, IDs strings.
Query only this provider with ID keyset LIMIT limit+1; missing provider404 after
auth/readiness. Retired parent still inspectable includeRetired=true. No write,
provider probe or exact snapshot guarantee. Errors400/401/403/404/503.

## New GET /v2/zones/{zoneCode}/source-status

ADMIN or own OWNER. Params afterSensorId="0",limit20 max100. Rows sorted Sensor
ID with sentinel, returned once per Sensor, not Tree. Unknown/duplicate params
400. Zone missing404, foreign403 before flag/schema details. Response:

```json
{"zoneCode":"TEST-ZS-A","farmId":"101","observedAt":"2026-11-24T03:00:00Z",
 "items":[{"sensorId":"501","sensorType":"SOIL_MOISTURE","unit":"%",
 "currentAssignments":[],"recordingEvidence":[]}],
 "page":{"limit":20,"nextAfterSensorId":null},"view":"LIVE_OPERATIONAL"}
```

Each currentAssignments item has exact assignmentId/streamId/version,
effectiveFrom, public provider/stream label, registryState ACTIVE/RETIRED,
acquisitionSupport REGISTRY_ONLY/LEGACY_MQTT_COMPATIBLE/IOTLAB_BOUND_MAPPING,
and per-assignment recordingEvidence in D05. Parent retirement is reflected.
At most100 current assignment items per Sensor; >100 gives400
ZS_STATUS_OVERFLOW with no partial success. It is a response/query bound, not a
write quota. Zero assignments is valid; legacy rows do not populate these lists.
ADMIN additionally gets public mapping inventory (id, version, enabled, pending
bounds, BLOCKED/state), global latest assignment version and exact topic/expected
fields; OWNER never does. Query batch bounded and Farm-filtered, no N+1.
Maximum serialized status/history/node-list response is262144 UTF-8 bytes;
overflow returns400 ZS_STATUS_OVERFLOW without partial success, not truncation.
Status retrieval fetches at most101 assignment sentinels per returned Sensor
(at most10100 for a100-Sensor page); reject overflowing Sensor before output.
Mapping.enabled and global IOTLAB_ENABLED are separate booleans; no readiness
inference solely from bound=true. No mapping credentials/lastError raw string.
Evidence shape: {assignmentId,streamId,state,readingId,recordAt,receivedAt,
acceptedAt,latestMeasurementAt,receiptTimestampBasis,ageSeconds,
thresholdSeconds:7200,algorithmVersion:"ZS-AGE-1"}; absent values are null.
Freshness is observational, not an atomic cross-page snapshot. No writes.

## New GET /v2/zones/{zoneCode}/source-assignments

ADMIN or own OWNER. Required sensorId (positive decimal string matching this
Zone); optional afterAssignmentId="0",limit20 max100. ORDER BY assignment.id,
predicate a.zone_id=:authorizedZone AND a.farm_id=:authorizedFarm AND sensor_id
plus id>cursor; limit+1. Foreign Sensor produces403 without contents. Response
items: assignmentId,streamId,version,sensorId,effectiveFrom,effectiveTo,
publicProviderLabel,publicStreamLabel,registryState and recordingEvidence of that
exact historical tuple. ADMIN also gets createdBy/reason/expected fields and
close command audit when a receipt exists; old closure audit says UNAVAILABLE.
OWNER fields are redacted per D06; no current foreign destination/global version,
supersedes foreign row disclosure or free-text reason. Changed close timestamp
may become visible between pages; this is live history, not frozen snapshot.
No claim all old keyless actions had actor/close reason. No reads outside Zone
even if the same stream is now assigned to a foreign Farm. Errors as status GET.

## New POST /v2/admin/source-operations

ADMIN only, required enabled database identity. No owner/expert mutations.
No query params. New gate/schema required; independent of frontend worktree.
Routing commands reject REGISTRY_ONLY capability except the explicit initial
IoTLab binding path described below. REPLACE requires new state NONE or CLOSED;
an already-open new stream conflicts even if it targets this same Sensor.
Body is strict discriminated union with contractVersion="ZS-1", UUIDv4
operationId, kind, and fields listed below. Unknown or duplicate JSON fields,
malformed UTF-8/unpaired surrogates/NUL are400 before business SQL. No silently
trimmed identifiers or altered request identity. reason/displayName may contain
ordinary Unicode; reason must be nonblank and <=1000 UTF-16 units. All user
identifiers reject ISO controls, unpaired surrogates, blank/oversize exactly as
source registry; displayName optional <=200, reject NUL/unpaired surrogate.
reason also rejects ISO controls (including tab/newline), matching existing
SourceRoutingService.identifier(reason,1000); return400, never sanitize it.
Topic must satisfy current validator: three literal levels, middle exact Zone,
configured namespace/final segment and +/-filter membership, no #/+ in topic.
No regex is a publisher authentication mechanism.

| kind | Required/optional kind fields | Effects |
| --- | --- | --- |
| REGISTER_NODE | providerId, nodeKind, externalId; optional displayName | Existing active provider and allowed kind; create one metadata node, no hardware claim |
| REGISTER_STREAM | providerId, externalId,sensorType; either nodeId or mqttTopic | Existing registry namespace rules; create one stream, no polling/assignment |
| ASSIGN | zoneCode,sensorId,newStreamId,newExpectedVersion,expectedCurrentAssignmentId (nullable),expectedCurrentState OPEN/NONE/CLOSED,expectedUnit (nullable),expectedExternalSensorId (nullable),mqttTopic (nullable),reason,reactivatePolling bool | Same-stream current expectation exact; create/reconfigure/no-op, no hidden steal |
| REPLACE | same target/new fields as ASSIGN but expectedCurrentAssignmentId/state refer new stream; oldStreamId,oldAssignmentId,oldExpectedVersion | Close selected old + assign new atomically, preserve other streams |
| DISABLE | zoneCode,sensorId,oldStreamId,oldAssignmentId,oldExpectedVersion,reason | Close current + disable bound mapping; never device/broker stop |

REGISTER_* also require reason (audit, no credentials). IoTLab ASSIGN/REPLACE
add mappingId,expectedMappingVersion,bindIfUnbound boolean. All are required for
IoTLab; otherwise forbidden (not null aliases). Bound mapping must match source
and target; unbound mapping must be disabled and bindIfUnbound=true. MQTT must
have reactivatePolling=false, expectedExternalSensorId=null, mqttTopic exact.
IoTLab topic=null; external sensor expectation null or canonical positive bigint
string. Units exact logical Sensor value; null allowed only where legacy stream
expectation is deliberately unverified and displayed so; no hidden conversion.
New commands do not auto-create mapping or Sensor. Stream with historical other
IoTLab target is409 ZS_HANDOFF_REVIEW_REQUIRED. Retired parents reject open;
closing retired is allowed after reviewed guard expansion only.

Fresh201 or exact replay200 returns same envelope fields, `replayed` differs:
{operationId,kind,appliedAt,reason,resultSemantics:"HISTORICAL_APPLIED",
before,after,effects,replayed}. Snapshots use explicit allowlist, string IDs/
versions, microsecond timestamps. REGISTER result includes new resource ID and
public fields; routing before/after includes only selected streams/assignments
and mapping enabled/version/binding snapshots, never configRef or raw row JSON.
effects contains assignmentClosed,assignmentOpened,pollingStateChanged,
legacyMqttMayContinue and `deviceOrBrokerStopped:false`. No-op can have receipt
without a new assignment; actual actor records one command, not a fabricated
version increment. Semantic identity includes all normalized optional fields;
omitted optional and explicit null normalize identically only when documented
optional. Required nullable fields must be present. Strict booleans, strings,
canonical numbers; no coercion, floating IDs, NaN or Infinity.

Canonical binding ZS-CANON-1: omit operationId, include contractVersion/kind;
all listed fields with explicit optional normalization, sort object keys by
Unicode code point (keys ASCII), no arrays in request, no Unicode normalization,
no insignificant spaces; UTF-8 JSON string escaping quote/backslash and controls
as lowercase \u00xx, other Unicode scalar values literal. IDs already canonical
strings; booleans/null literal. SHA256 exact bytes. Store only digest and curated
result, not raw request. Canonicalization validation occurs before receipt use.

200 replay is historical, not success of a new current state. If body/command
kind differs under same actor UUID =>409 ZS_OPERATION_BODY_CONFLICT. Duplicate
resource identity under another operation =>409 ZS_IDENTITY_CONFLICT (no
look-alike recovery). GET receipt then explicit refresh is recovery; preserve
operation/body on timeout, never retry with a fresh UUID automatically.

## New GET /v2/admin/source-operations/{operationId}

Current enabled ADMIN and actor-private lookup, no query params. 200 envelope
historic result, 404 ZS_OPERATION_NOT_FOUND for absent/other actor; auth denial
401/403 first. No side effect, no waiting on an open transaction. 404 may precede
another connection's commit; it does not certify rollback. Even if resource is
now retired/assignment closed, entitled actor can read their historic result.
No operation list/global actor disclosure. DELETE/PUT receipts not supported.

## New error catalogue and request bounds

Body `{error:"ZS_...",fieldErrors:[{field,code}]}`; never SQL/body/token/foreign
details.401/403 keep existing auth envelopes. All errors have no success receipt.
400 ZS_REQUEST_INVALID, ZS_STATUS_OVERFLOW; field errors for deterministic input.
404 ZS_ZONE_NOT_FOUND / ZS_SOURCE_NOT_FOUND / ZS_OPERATION_NOT_FOUND.
409 ZS_ASSIGNMENT_CONFLICT (stale version/id/state), ZS_SOURCE_RETIRED,
ZS_TARGET_MISMATCH, ZS_UNIT_MISMATCH, ZS_TRANSPORT_MISMATCH,
ZS_MQTT_CHANNEL_AMBIGUOUS, ZS_MAPPING_CONFLICT, ZS_HANDOFF_REVIEW_REQUIRED,
ZS_OPERATION_BODY_CONFLICT, ZS_IDENTITY_CONFLICT, ZS_ASSIGNMENT_TIME,
ZS_VERSION_EXHAUSTED.
503 ZS_DISABLED / ZS_SCHEMA_NOT_READY / ZS_STORE_UNAVAILABLE. Retryable storage
failure is uncertainty, not a deterministic validation result. Preserve body/key.
All reads SQL deadline5s, pool acquire<=5s. Writes have D07 timeouts. FE API
timeout >=15s but timeout itself never signals failure/rollback. No background
probe, auto-poll/retry loop or provider call is added. Limit=20, max100 for every
new list; reject duplicate/unknown params. Max100 per-Sensor status fanout and
32KiB command receipt bound enforced before business effects commit.

Examples and negative fixtures are in fixtures.json; acceptance in ACCEPTANCE.json.
No production command is supplied or authorized by this proposal.

## Curated response examples (synthetic, not captured HTTP)

- Nodes GET200: `{"items":[{"id":"201","providerId":"102","kind":"STATION","externalId":"9001","displayName":"TEST station","retiredAt":null}],"page":{"limit":20,"nextAfterId":null}}`.
  Bad repeated limit =>400 `{"error":"ZS_REQUEST_INVALID","fieldErrors":[{"field":"limit","code":"duplicate"}]}`.
- Status GET200: complete minimal example above; zero assignments is valid.
  Feature OFF after scope auth =>503 `{"error":"ZS_DISABLED","fieldErrors":[]}`.
- History GET200: `{"items":[{"assignmentId":"701","streamId":"301","version":"1","sensorId":"501","effectiveFrom":"2026-11-24T02:00:00Z","effectiveTo":null,"publicProviderLabel":"TEST MQTT","publicStreamLabel":"TEST moisture","registryState":"ACTIVE","recordingEvidence":{"state":"NEVER_RECORDED"}}],"page":{"limit":20,"nextAfterAssignmentId":null},"view":"LIVE_OPERATIONAL"}`.
  Foreign owner =>403 `{"error":"forbidden"}`; no items included.
- Command POST201: `{"operationId":"ea630bac-14de-449e-bd8e-862d864975d7","kind":"ASSIGN","appliedAt":"2026-11-24T02:00:00Z","reason":"TEST initial topic assignment","resultSemantics":"HISTORICAL_APPLIED","before":{"currentAssignment":null},"after":{"assignmentId":"701","streamId":"301","sensorId":"501","version":"1","effectiveFrom":"2026-11-24T02:00:00Z"},"effects":{"assignmentClosed":false,"assignmentOpened":true,"pollingStateChanged":false,"legacyMqttMayContinue":true,"deviceOrBrokerStopped":false},"replayed":false}`.
  Stale current ID/version/state =>409 `{"error":"ZS_ASSIGNMENT_CONFLICT","fieldErrors":[]}`; all effects roll back.
- Operation GET200 returns that same historical envelope with replayed=false
  (the flag describes POST replay, not GET). Absent or another actor's UUID =>404
  `{"error":"ZS_OPERATION_NOT_FOUND","fieldErrors":[]}`. Exact POST replay
  returns200 same envelope with replayed=true; a later close does not rewrite it.

The history example abbreviates evidence to state when absent; normative full
recordingEvidence fields are present with null timestamps/IDs, threshold7200,
algorithmVersion ZS-AGE-1. No absent field may be interpreted as a fabricated
reading. All examples refer to independent synthetic fixture contexts.

## C0-v2 P1: common MQTT admission lock and visible errors

The new ASSIGN/same-stream reconfiguration/no-op/REPLACE commands and legacy
assignment POST under ON must share D02/D07's Sensor FOR NO KEY UPDATE helper.
New/legacy DISABLE and standalone bound-source mutation under ON use the same
complete stream→provider→node→Zone→Sensor→mapping order. Exact receipt replay
is read-only with respect to routing and is not a second admission. All IDs in
each class are locked ascending; previous and requested targets are included.
After obtaining every waiting lock, run fresh separate READ COMMITTED assignment
and channel SELECTs; no combined lock/check CTE or stale persistence-context data.
REPLACE membership excludes only its selected close and current candidate self.

New loser409: {"error":"ZS_MQTT_CHANNEL_AMBIGUOUS","fieldErrors":[]}.
Legacy loser409: {"error":"SOURCE_MQTT_CHANNEL_AMBIGUOUS"}; existing legacy
success DTO/status and lack of exact receipt remain. A bounded lock failure is
not an ambiguity decision: preserve key/body on new-command uncertainty, use
the existing legacy reload/manual reconciliation for keyless uncertainty. No
silent fresh key, auto-retry, queue reservation or provider call. No losing
assignment/close/projection/receipt commits on either error path.

The row lock serializes admission across different streams, different operation
IDs and different ADMIN/provider identities; those other locks do not cover the
channel. Eligibility conflict remains exact compatible MQTT topic + Sensor.
Multiple legitimate sources on one Sensor are still allowed. API shape,
canonicalization, auth, historical receipt and default-OFF semantics are unchanged.
