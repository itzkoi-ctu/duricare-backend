# FARM-VIS-001 proposed API / DTO addendum

PROPOSED C0-v2 — governed by D01–D08 in [contract](FARM-VIS-001-CONTRACT.md).
Existing APIs retain their signatures; one intentional enabled-mode Zone PUT guard
is called out below. New endpoints are bearer authenticated, Cache-Control:no-store.
HTTP authentication 401 `{error:"unauthorized"}` and authorization 403 `{error:"forbidden"}`
remain existing shapes. No CSRF relaxation or new cookie authentication.
New ADMIN routes require HTTP-layer role matchers before DTO binding, plus service
authorization; method annotations alone do not ensure 403 precedes invalid body 400.

## New routes

| Method / path | Role | Response / conditions |
| --- | --- | --- |
| GET `/api/v2/farms/{farmId}/layout` | ADMIN / own OWNER | 200 LayoutView; no writes, including never-saved |
| PUT `/api/v2/farms/{farmId}/layout` | ADMIN | 200 MutationReceipt, same shape on first/replayed operation |
| GET `/api/v2/farms/{farmId}/layout/operations/{operationId}` | ADMIN | 200 MutationReceipt for exact operation; 404 absent; no write/reservation |
| GET `/api/v2/admin/source-providers` | ADMIN | 200 ProviderPage; `afterId=0`, `limit=20`, optional adapterKind, includeRetired=false |
| GET `/api/v2/admin/source-streams` | ADMIN | 200 StreamPage; afterId/limit, optional providerId,nodeId,sensorType, includeRetired=false |
| GET `/api/v2/admin/source-streams/{id}` | ADMIN | 200 StreamDiscovery including latest assignment version (closed or current) |
| GET `/api/v2/admin/source-routing-contract` | ADMIN | 200 safe MQTT grammar/template and support metadata; no secret config |

All positive numeric IDs use the existing Long JSON wire convention (1..Long.MAX_VALUE);
clients must reject unsafe JS integer handling, never round an ID. New FARM-VIS
`version`, `expectedVersion`, `appliedVersion` use canonical decimal JSON strings:
"0" for never-saved/expected; saved/applied "1".."9223372036854775807". Input full-match
ASCII `0|[1-9][0-9]{0,18}` plus exact BIGINT range check; no JSON numeric coercion.
Reject signs/zeros-prefix/whitespace/exponents/fractions/Unicode digits/null/booleans,
numeric JSON or overflow with 400 FV_VERSION_INVALID. FE must preserve exact strings
(optional BigInt comparisons), never Number conversion. Old/source versions including
`latestAssignmentVersion` remain JSON numbers. operationId canonical UUID.
afterId0 allowed for first page, limit1..100.
Bad query/enum/negative/fractional input 400; unknown query/body fields 400 on new routes.
Retired list defaults exclude retired provider, node or stream transitively. Detail
may show retired state for recovery; it never enables assignment. No search text or
unbounded list is introduced. keyset=`id > afterId ORDER BY id ASC LIMIT limit+1`;
nextAfterId is last emitted ID only when sentinel exists. No total or stable-snapshot
promise: concurrent inserts/retirement/assignments can affect later pages. Recheck
chosen detail before mutation; stream locks decide actual assignability.

## LayoutView (200)

JSON fields, all present unless explicitly nullable:

- `contractVersion:"FARM-VIS-001-v1"`, `layoutId`=farmId, `farm:{id,name}`.
- `exists:boolean`, `version`, `updatedAt:Instant|null`, `updatedBy:Long|null`,
  `lastOperationId:UUID|null` (not proof for any other mutation).
- `coordinateSystem:{kind:"RELATIVE_GRID",extent:10000,unitPercent:0.01}`.
- `areaUnit:null` (unverified legacy unit), `zoneCatalogHash` lowercase SHA256.
- `zones`: existing ZoneResponse[] restricted to this Farm, ordered id ASC,
  batched projections (no per-Zone tree queries). No secret/nested entity serialization.
- `items:[{zoneId,x,y,width,height,zIndex}]` currently renderable placements,
  ordered zIndex then zoneId; `unplacedZoneIds:Long[]` sorted ASC and
  `omittedPlacementCount:nonnegative integer`.
- `editPolicy:{codeChange:"COORDINATION_REQUIRED",farmTransfer:"COORDINATION_REQUIRED"}`.

Never-saved Farm: exists=false/version "0"/items[]/updated*null/lastOperationId=null;
all current Zone IDs are unplaced. Saved empty: exists=true/version "1" or greater/items[].
Zone detail, timestamps, readings and alert state stay in existing zone/overview/
sensor APIs; layout is not a new aggregator or weather/provider fetch.

Example shape (catalog hash placeholders are explanatory; runnable synthetic values
are in [examples.json](examples.json)):

```json
{"operationId":"cc16eb38-cb12-42a5-a145-71bd6cc49031","expectedVersion":"0",
 "expectedZoneCatalogHash":"<64 lowercase hex from latest LayoutView>",
 "items":[{"zoneId":41,"x":1000,"y":1000,"width":3000,"height":2000,"zIndex":0}]}
```

`MutationReceipt`: `contractVersion`, `farmId`, `layoutId`, `operationId`,
`requestSha256`, `actorId`, `appliedVersion`, `appliedAt`, `view:"APPLIED_SNAPSHOT"`,
`items` exact canonical saved array. It is not current Zone metadata or a rendering
authorization for foreign/deleted Zones. ADMIN can inspect its historical IDs;
OWNER cannot access this receipt route. Hash/actor/time are server generated.

## Source discovery allowlists

`ProviderPage={items:ProviderDiscovery[],page:{limit,nextAfterId}}`.
ProviderDiscovery is existing ProviderResponse plus `adapterSupport` enum
`LEGACY_CONFIGURED` or `REGISTRY_ONLY`. Internally only exact existing legacy binding
config references qualify; the references themselves are not returned. Configured
means recognized adapter contract, not a successful connectivity/credential test.

`StreamPage={items:StreamDiscovery[],page:{limit,nextAfterId}}`.
StreamDiscovery fields: `id,providerId,nodeId,externalNamespace,externalId,sensorType,
retiredAt,provider:ProviderResponse,node:NodeSummary|null,latestAssignmentVersion,
currentAssignment:AssignmentResponse|null,acquisitionSupport`.
NodeSummary=`id,providerId,kind,externalId,displayName,retiredAt`.
Existing AssignmentResponse fields stay unchanged. latestAssignmentVersion=0 only
when no assignment ever existed; if last version 7 is closed and current=null, use7.
`acquisitionSupport` enums are LEGACY_MQTT_COMPATIBLE (legacy MQTT provider, active
topic stream without node, current validator accepts its exact topic, and one of
TEMPERATURE/HUMIDITY/SOIL_MOISTURE actually emitted by the existing payload),
IOTLAB_BOUND_MAPPING (recognized legacy provider and existing bound mapping) or
REGISTRY_ONLY. Mapping enabled/BLOCKED is not inferred
from this enum. Node-based MQTT cannot be represented as verified device ingestion.
Pages preload related records in bounded queries; no N+1 discovery or provider calls.
Proposed assignment delta: lock/recheck selected node retirement in SourceRoutingService
with SOURCE_NODE_RETIRED 409; provider/stream retirement guards already exist.

RoutingContract fields: `grammar:"THREE_LEVEL_EXACT_ZONE"`, `namespace`,
`messageKind`, `zoneFilter` ("+" or configured literal), `zoneCaseSensitive:true`,
`publisherAuthentication:"NOT_ESTABLISHED_BY_TOPIC_VALIDATION"`,
`legacyUnsignedAccepted:true`, `sourceMetadataEnabled`, `scopedWriterEnabled:false`.
Values are derived from the SAME mqtt.topic-filter/MqttRoutingValidator as subscription;
do not hardcode `durian`/`sensors`. Unsupported grammar prevents MQTT initialization
with existing MQTT_ROUTING_CONTRACT_UNSUPPORTED; no attempt to widen subscription.

## Existing calls deliberately reused

| Need | Actual existing route / restriction |
| --- | --- |
| Farm picker | ADMIN GET `/api/farms`; OWNER uses current auth farmId and new LayoutView farm header |
| Zone create/edit | POST `/api/zones`, PUT `/api/zones/{id}`, ADMIN; unchanged DTO and provisioning |
| Edit variety/date prefill | ADMIN GET `/api/trees/{representativeTreeId}`; don't infer from ZoneResponse |
| Logical sensor choices | GET `/api/zones/{zoneCode}/sensors`, own-farm ADMIN/OWNER |
| Source history/current | GET `/api/v2/zones/{zoneCode}/sources`; current means effectiveTo==null, history is bounded 200 |
| Source assignment | POST `/api/v2/admin/source-streams/{id}/assignments`; existing AssignmentRequest including optional reactivatePolling |
| Disable assignment | DELETE `/api/v2/admin/source-streams/{id}/assignments/current?version=...`; no bulk/exclusive replacement |
| IoTLab mapping bind | PUT `/api/v2/admin/iotlab-mappings/{id}/source-binding`; exact existing mapping version; no metadata provider call |

Zone edit when feature ON: changed code/farm 409 with named FV coordination error;
same-code/same-farm metadata follows existing logic. Duplicate code/create validation
and old CRUD's error envelope remain as inspected: no invented universal 400/409.
Missing tree fields and old endpoint errors are separate from the new strict DTOs.
Existing assignment uses `{error:"SOURCE_..."}`; do not replace with layout envelope.

## New endpoint failures and recovery

New FV layout errors use `{error:"farm_visual_error",code:"FV_...",fieldErrors:[]}`;
fieldErrors contains safe `{field,code}` only, never rejected values/SQL/secrets.
Registry additions retain SourceHttpAdvice `{error:"SOURCE_..."}` for source-domain
failures, and use `{error:"FV_DISABLED"}` when the FARM_VIS gate is OFF.

| HTTP | FV code / rule | Client response |
| --- | --- | --- |
| 400 | FV_REQUEST_INVALID / FV_GEOMETRY_INVALID / FV_ZONE_DUPLICATE / FV_CATALOG_HASH_INVALID / FV_VERSION_INVALID | Fix exact fields; no write |
| 404 | existing not_found for Farm; FV_OPERATION_NOT_FOUND for operation | For unknown operation keep outcome uncertain and same UUID/body |
| 409 | FV_LAYOUT_VERSION / FV_ZONE_CATALOG_CHANGED | Keep edits; reload both tokens; merge manually; fresh operation only after confirmed no prior commit |
| 409 | FV_ZONE_OUTSIDE_FARM / FV_ZONE_NOT_FOUND | No partial save or foreign metadata; missing ID and mixed-body failures atomic |
| 409 | FV_OPERATION_REUSED | Preserve UUID/body; resolve conflicting operation identity |
| 409 | FV_VERSION_EXHAUSTED | New operation at BIGINT_MAX refused before increment; exact old replays still work; no reset/wrap/new-ID workaround |
| 413 | FV_REQUEST_TOO_LARGE | Bound decoded body before parsing |
| 415 | FV_CONTENT_ENCODING_UNSUPPORTED | Send ordinary application/json without compressed body |
| 422 | FV_FARM_ZONE_LIMIT | Show no partial diagram; supported capacity 200; old CRUD unchanged |
| 503 | FV_DISABLED / FV_SCHEMA_NOT_READY / FV_STORE_BUSY / FV_ZONE_CATALOG_UNSUPPORTED | Preserve edits/outcome, no claimed success; never turn flags on from a client |

Source selector unknown/retired/version/type/topic/unit errors are actual existing
SOURCE_* statuses. No server response promises firmware updated, publisher identity
verified, a provider request occurred or a stream will now be polled.
