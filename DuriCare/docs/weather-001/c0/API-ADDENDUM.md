# WEATHER-001 API/tool proposal — D06/D07

PROPOSED; no endpoints implemented in C0. `/api/**` uses existing bearer/JWT,
current enabled-account and role rules. No browser public API or provider proxy.
Existing `/api/overview`, WeatherResponse, Farm DTOs and legacy getWeather return
shapes/values remain unchanged. New WeatherHistory DTOs are separate plain records.

## Routes

| Method/path | Inputs and bounds | Success |
| --- | --- | --- |
| GET /api/weather/capabilities | Authenticated ADMIN/OWNER; no farm/provider/table access while feature OFF | 200 `{enabled:false,collectorEnabled:false,backfillEnabled:false,aiEvidenceEnabled:false,contractVersion:"WEATHER-001-v1"}` or actual enabled flags; no secrets |
| GET /api/farms/{farmId}/weather/history | required kind=HISTORICAL_FORECAST or REANALYSIS; from/to ISO Instant, from<to, <=31d, to<=now; optional locationRevision (current default); variable allowlist; limit1..500 default200; opaque cursor | 200 WeatherPage, stable limit+1 pagination, explicit nullable values |
| GET /api/farms/{farmId}/weather/summary | required direction=PAST/FUTURE; hours=24/72 for PAST,48 for FUTURE; PAST requires historical kind; optional asOf/knownAt; optional current/old locationRevision | 200 WindowSummary, exact window + coverage + receipt basis; no provider I/O or write |
| GET /api/farms/{farmId}/weather/forecasts | required targetFrom/targetTo <=72h; optional capturedFrom/capturedTo <=31d, knownAt; locationRevision; limit<=100 default50; cursor | 200 ForecastPage, each capture's own vintage, no cross-vintage aggregate |
| POST /api/farms/{farmId}/weather/evidence | required Idempotency-Key UUID; body PAST+FUTURE summary filters, <=256KiB, <=2 windows, <=144 hourly slots total; knownAt server-now default | 201 immutable EvidenceReceipt or200 exact replay; never fetch provider |
| GET /api/farms/{farmId}/weather/evidence/{receiptId} | no raw body or coordinates unless within current farm scope | 200 exact immutable receipt or private404 |
| PUT /api/admin/weather/farms/{farmId}/enrollment | ADMIN only; `{enabled:boolean,expectedLocationRevision:long}`; max5 active, optimistic revision | 200 enrollment state; no provider call; enabling requires history ready and collector or backfill enabled, plus verified location |
| POST /api/admin/weather/farms/{farmId}/backfills | ADMIN only, Idempotency-Key UUID; `{kind,from,to,expectedLocationRevision}`; <=90d, <=13 chunks, queue caps in contract | 202 safe JobSummary or200 replay; no HTTP in request thread |
| GET /api/admin/weather/jobs | ADMIN; optional farm/status, from/to<=31d, limit<=100 default50, cursor | 200 paged JobSummary, no raw URLs/payload/coordinates |
| GET /api/admin/weather/jobs/{jobId} | ADMIN only | 200 job and bounded attempt summaries, safe error codes |
| POST /api/admin/weather/jobs/{jobId}/cancel | ADMIN; expectedVersion; idempotent | 200 cancellation/fencing status; historical data retained |

This phase adds no retention-delete, manual-value-edit or arbitrary-provider URL
endpoint. History queries from before365d are400; empty ranges return empty200,
not fabricated zero. A requested kind is not silently changed to another source.
Ranges/page sizes above maxima reject400; successful arrays are never truncated.
Backfill inputs are complete UTC days [from,to), day-aligned. ERA5 exclusive to
<=startOfTodayUTC−6d; HISTORICAL_FORECAST from>=startOfTodayUTC−3d and to<=today00Z,
limited to3 completed days. No historical-forecast90d provider promise.
knownAt<=server-now; PAST asOf<=server-now and from within365d. Future knownAt and
unbounded/malformed timestamps reject400. Freshness is evaluated at knownAt and
frozen in receipts. Epoch time in provider fixtures is seconds; REST uses UTC ISO
Instants. Provider °C/%/wmo code normalize to celsius/percent/wmo_code; GMT/UTC with
offset0 is UTC-equivalent, not permission to parse ambiguous local timestamps.

## Authorization and errors

- All farm service entry points assert exact farm access through CurrentUserContext
  before weather queries. OWNER path farmId different from their farm is403 (unlike
  Overview's existing own-farm resolution, not a new caller-input override).
  ADMIN must supply a positive path farmId; EXPERT denied403. Missing farm404.
- Zone tool first assertZoneAccess and resolve that zone's farm in a short read;
  same-farm zones share weather location/capture identity. No weather DB access
  before denial. Farm ownership/zone routing is revalidated at query/receipt/link
  commit; no stale async user identity reused.
- Receipt lookup includes farm/location scope in its repository predicate. Another
  farm's/missing receipt returns404 to an authorized farm reader. A forbidden farm
  path still403; an opaque UUID is not authorization. No timestamps/amounts leaked.
- Existing auth envelopes remain401/403. New module errors:
  `{error,code,message,fieldErrors:[]}`; finite allowlisted safe strings only.
  400 invalid_range/invalid_kind/invalid_cursor/invalid_location;
  409 idempotency_conflict/location_changed/version_conflict;
  413 evidence_request_too_large;
  429 weather_queue_full (with retry hint; public reads do not enqueue);
  503 weather_feature_disabled/weather_schema_not_ready/weather_store_unavailable.
- OFF new data/command routes return503 after existing auth/farm resolution, never
  connect weather tables, enqueue or contact provider. Capabilities remains200
  without expansion. Missing provider values are successful UNAVAILABLE data,
  distinct from a broken enabled store (503). Existing Overview remains usable.

## DTO shapes and pagination

`WindowSummary`:
farmId, locationRevision, currentLocation, source {provider,datasetKey,kind,
requestedModel,returnedModel,providerIssuedAt,attribution,dataBasis}, variable,
unit, requestedAsOf, knownAt, windowStart, windowEnd, alignment, status, totalMm,
knownSumMm, coverage {expectedSeconds,coveredSeconds,expectedSlots,validSlots,
missingIntervals}, freshness {oldestFetchedAt,newestFetchedAt,isStale,maxAgeSeconds},
captureIds, algorithmVersion="WX-SUM-1". Coordinates are not in ordinary summaries.
PRESENT value0 contributes a covered interval; MISSING null does not.

`WeatherPage`: items of {valueId,captureId,farmId,locationRevision,kind,datasetKey,
variable,unit,intervalStart,intervalEnd,timeSupport,value,status,fetchedAt,
providerIssuedAt,contentHash}; page {limit,nextCursor,knownAt}. Cursor is versioned
opaque base64url of bounded fields, HMAC-signed with existing server signing
capability (no new key copied into source), binds actor/farm/location/filterHash,
knownAt and last key. Changed filters, signature or expiry24h =>400. Stable order
intervalEnd then variable then valueId; histories select latest capture under
the initial knownAt first. Inserting a newly fetched revision does not change
later pages at that knownAt. No unbounded offset scans.

`ForecastPage`: items {captureId,fetchedAt,providerIssuedAt,returnedModel,kind,
datasetKey,locationRevision,targetFrom,targetTo,payloadSha256,values:[bounded...]};
target<=72h and four variables bound nested arrays<=292 items/capture; page<=100
and serialized response<=2MiB, reject a request exceeding deterministic estimated
bound with400 instead of truncating. Caller may use limit<=10 for full arrays.
Default listing returns capture metadata only; `includeValues=true` caps limit10.

`EvidenceReceipt`: receiptId,createdAt,farmId,locationRevision,queryHash,
knownAt,windows (<=2 WindowSummary), selectedValues (<=576 IDs/hashes with selection
captureIds),algorithmVersion,receiptSha256. Bound256KiB; exact replay freezes original
times/numbers. Same UUID with changed canonical request409, no new receipt.
New responses include source/freshness/coverage even when unavailable; errors never
claim zero rainfall. Synthetic examples in examples.json are not provider evidence.

## AI integration boundaries

Add `getWeatherEvidence(zoneCode)` only to existing DuriCareToolRegistry when
WEATHER_AI_EVIDENCE_ENABLED=true. No LLM-selected farmId, provider/model, arbitrary
range, timezone or URL. Server chooses current location, HISTORICAL_FORECAST last24h
and single-capture next48h with contract alignment; optional ERA5 requires explicit
separate supported tool parameter in a future contract (not guessed fallback).
Result: farm-scoped receipt or WEATHER_UNAVAILABLE safe reason. Denial uses existing
tool refusal text. No weather dependency affects raw-readings-only requests.

Scheduler adds the same receipt to prompt evidence, without altering deterministic
thresholds, care/trend/knowledge logic. Prompt says archived forecast/reanalysis is
model-derived, distinguishes future/history, forbids expired forecasts as past-rain
proof and forbids unsupported irrigation conclusions. Legacy getWeather is marked
`LEGACY_CALENDAR_2D` in description/context, without changing its DTO or values.
When AI evidence flag ON, new evidence is the sole allowed rainfall-time-window
claim source; legacy fields cannot be cited as rolling48h or measured rain. A
missing receipt produces an explicit unknown, never a legacy automatic substitute.

Weather receipt is committed before callback/model input. On successful chat/alert
save, append wx_evidence_use within that save transaction, after existing Gate B
checks, linking receipt to message/alert identifier and PROVIDED_TO_MODEL status.
It proves supplied evidence, not internal LLM reasoning. Failed save rolls back
the link; orphan query receipts are truthful retained acquisition/query history.
No reuse/overwrite of knowledge_evidence JSON. Gate A/B and knowledge source IDs
remain exactly intact; fixture tests must assert this. No real LLM call at C0/A–F.
Receipt idempotency scopes actor_ref: USER:<actual authenticated User Long ID>,
resolved by current identity inside the scoped transaction; trusted scheduler
CurrentUserContext.systemFarm uses SYSTEM_FARM:<farmId>. No synthetic account ID,
LLM-provided actor or global scheduler identity bypass. Neither actor_ref nor auth
claims are returned in public receipts. Farm authorization still applies on replay.
