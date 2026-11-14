# WEATHER-001 C0-v2 API/tool proposal — D06/D07

PROPOSED; no endpoints implemented in C0. `/api/**` uses existing bearer/JWT,
current enabled-account and role rules. No browser public API or provider proxy.
Existing `/api/overview`, WeatherResponse, Farm DTOs and legacy getWeather return
shapes/values remain unchanged. New WeatherHistory DTOs are separate plain records.

## Routes

| Method/path | Inputs and bounds | Success |
| --- | --- | --- |
| GET /api/weather/capabilities | Authenticated ADMIN/OWNER; no farm/provider/table access while feature OFF | 200 `{enabled:false,collectorEnabled:false,backfillEnabled:false,aiEvidenceEnabled:false,contractVersion:"WEATHER-001-v1"}` or actual enabled flags; no secrets |
| GET /api/farms/{farmId}/weather/history | required kind=HISTORICAL_FORECAST or REANALYSIS; from/to ISO Instant, from<to, <=31d, to<=now; optional locationRevision (current default); variable allowlist; limit1..500 default200; opaque cursor | 200 WeatherPage; first request freezes complete bounded selection; subsequent pages use ordinals; explicit nullable values |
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
  400 query_result_limit/query_snapshot_expired;
  409 idempotency_conflict/location_changed/version_conflict;
  413 evidence_request_too_large;
  429 weather_queue_full (with retry hint; public reads do not enqueue);
  429 weather_query_snapshot_capacity (no eviction of unexpired selections);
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
providerIssuedAt,contentHash}; page {limit,nextCursor,knownAt,querySnapshotId,
selectionSha256,expiresAt}. No cursor on first request. Server performs scoped
authorization and creates wx_query_snapshot, containing the complete ordered
{captureId,valueId} selection, before page1. Stable order is intervalEnd, variable,
valueId after latest-per-logical-slot selection; duplicates of a logical slot
are invalid. All pages read only those stored IDs in original ordinal order.

Selection procedure is normative: a short READ COMMITTED read-write transaction,
lock worker control row0; bounded expired cleanup and fresh quota counts; one
INSERT...SELECT statement computes latest-under-knownAt from that statement's MVCC
view and stores its ordered IDs. Only then read page1 from the stored selection,
commit and return. Do not select page1 independently, reselect during later pages,
or use a pre-commit UUID/sequence/createdAt as a visibility watermark. fetchedAt
remains HTTP receipt time. snapshot createdAt is storage metadata, not commit time.
No provider call or transaction/connection spans HTTP requests. A new cursorless
request is a new selection, even with the same knownAt. Snapshot results are not
an assertion about all commits that existed at the historic knownAt instant.

Cursor WX-CURSOR-2 is opaque base64url, HMAC-signed with existing server signing
capability; decoded fields <=1024 bytes. Bind actor_ref, farmId, locationRevision,
queryType, filterHash, knownAt, snapshot UUID/hash, fixed page limit, nextOrdinal
and fixed expiresAt. Each call reauthorizes the current actor/farm; location is the
snapshot's explicit revision, currentLocation computed honestly. Changed filters,
actor, limit, signature or invalid ordinal =>400 invalid_cursor after auth; absent/
expired selection =>400 query_snapshot_expired without falling back to a new query.
Counterpart farm access is still403; token IDs do not grant access. Advancing pages
does not extend expiry or create another selection. No unbounded OFFSET scans;
array traversal is bounded by3000 stored entries. Missing referenced immutable
row/hash mismatch =>503 weather_store_unavailable (integrity failure), never refill
from another capture.
Defaults (knownAt, current location, captured range) resolve only on the first
request. Subsequent calls with the cursor reuse those pinned defaults, never
silently move to a new location revision or server-now. An explicitly supplied
different value conflicts with the cursor. Farm deletion/access loss still denies
the request, regardless of snapshot existence.

Storage bounds: <=3000 selected entries and <=512KiB canonical JSON per snapshot,
<=5 physical snapshots/actor,20/farm,100 cluster-wide including expired rows until
removed. Use limit3001 sentinel and measured serialized size; excess =>400
query_result_limit with no persisted snapshot, never truncate selection. All first
page admissions lock row0 before counts/insertion; use subsequent READ COMMITTED
statements for counts after obtaining the lock. Lock timeout250ms, statement
timeout2s; failure rolls back and returns503, no automatic unbounded retry. Local
query snapshot writes are explicit side effects of paged GET (not weather/business
data edits); they require primary read-write DB access, not a read-only replica.

TTL is24 elapsed hours from stored creation time, absolute and nonrenewable. A
snapshot's createdAt is assigned from database statement time during materialization;
expiresAt=createdAt+86400 seconds, expiry checked using database time. These are
storage/expiry times, never commit-visibility evidence. A
restricted SECURITY DEFINER function may delete only expired wx_query_snapshot
rows, at most10/call, under control row0. Run at most once per minute per replica
while history ON and once per first-page admission; all deletes serialized. No
direct runtime DELETE/UPDATE/TRUNCATE privilege. No unexpired eviction, audit/data
purge or reference from evidence receipts to this transient table. If history OFF,
cleanup stops; physical100-row cap still bounds retained transient data. Logical
payload cap is50MiB cluster-wide plus unmeasured row/index/storage overhead, not
a production sizing result. Expired space may remain until a bounded sweep.

`ForecastPage`: items {captureId,fetchedAt,providerIssuedAt,returnedModel,kind,
datasetKey,locationRevision,targetFrom,targetTo,payloadSha256,values:[bounded...]};
target<=72h and four variables bound nested arrays<=292 items/capture; page<=100
and serialized response<=2MiB, reject a request exceeding deterministic estimated
bound with400 instead of truncating. Caller may use limit<=10 for full arrays.
Default listing returns capture metadata only; `includeValues=true` caps limit10.
Forecast listing uses the same snapshot lifecycle/bounds/cursor, storing ordered
capture IDs (fetchedAt DESC,captureId DESC), then reading their immutable contents.
The captured range is required and <=31d (a missing bound defaults to knownAt and
knownAt−31d). Late commit cannot appear on later pages. The transient snapshot is
not an evidence receipt. ADMIN job listing remains a live operational keyset view
(createdAt,id), with mutable current states; no frozen status/selection promise.
Its separate signed live cursor binds ADMIN actor/filterHash/limit/last(createdAt,id)
and fixed expiry24h; it is not a WX-CURSOR-2 snapshot token. It must not be used to
claim an immutable history/forecast selection.

`EvidenceReceipt`: receiptId,createdAt,farmId,locationRevision,queryHash,
knownAt,windows (<=2 WindowSummary), selectedValues (<=576 IDs/hashes with selection
captureIds),algorithmVersion,receiptSha256. Bound256KiB; exact replay freezes original
times/numbers. Same UUID with changed canonical request409, no new receipt.
Receipt creation uses one MVCC statement to materialize all required selections
and computes/stores its exact IDs/hashes/results within the same short transaction.
Replay loads that receipt, never re-runs latest-under-knownAt. It survives late
commits and query-snapshot expiry/deletion. Separate new queries/receipts sharing
knownAt are not guaranteed identical; their snapshot/receipt IDs pin the selection.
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
