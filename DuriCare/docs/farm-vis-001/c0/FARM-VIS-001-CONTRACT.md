# FARM-VIS-001 — C0 contract proposal

Status: PROPOSED C0-v2; D01–D08 require HUMAN approval of the exact packet digest.
Supersedes the C0-v1 proposal for D02 only; remediation authorization does not approve A–E.
Owner CODEX_BE; 19 November 2026, Asia/Bangkok. C0 authorizes documentation and
SQL proposals only. No new application, dependency or installed schema exists.
[Source baseline](BASELINE.json) · [API](API-ADDENDUM.md) · [SQL](SCHEMA-PROPOSAL.sql)
· [Authorization](AUTHORIZATION.md) · [Acceptance](ACCEPTANCE.md).

## D01 — One relative layout per Farm

Use two JDBC-owned additive tables: one current `farm_visual_layout` row per Farm,
and immutable `farm_visual_layout_operation` receipts (no lifetime count quota).
No new JPA entities or columns on Zone/Tree/Sensor/Reading. Stable layout identity is the Farm numeric ID exposed
as `layoutId`; a separate canvas UUID adds no identity value. Wire version "0" denotes
never saved (no row); first successful save creates version "1". Empty saved layout
is distinct from never saved. GET never inserts, increments versions, fixes stale
data or reserves operation IDs.

Coordinates use integer grid units 0..10000 relative to the canvas, with top-left
origin. One grid unit is 0.01% of canvas width/height. `x,y` are 0..9999; `width,height`
are 1..10000; x+width and y+height <=10000. No floating input, numeric strings,
null/NaN/Infinity, implicit rounding or physical/GIS units. Coordinates do not
derive from `area`. `zIndex` integer 0..199, ties ordered by numeric zoneId.
Overlaps are permitted and meaningful only as drawing layers, not land overlap.
At most 200 current Zones per supported Farm and 200 placements per save; overflow
returns a named error, never truncates a Farm into a misleading diagram. Existing
Zone creation is not globally capped by this feature. Missing placements are
`unplacedZoneIds`; new Zones are unplaced, not automatically assigned invented geometry.

GET uses a single short read-only REPEATABLE READ transaction for Farm, current
Zones and layout (limit 201 sentinel for zone overflow). Items reference stable
numeric Zone IDs. Resolve only items whose current Zone belongs to the requested
Farm; missing/moved references are omitted, with `omittedPlacementCount`, never
foreign Zone metadata/IDs. Stored data is unchanged. `version` describes saved
layout only, not Zone topology; it does not increment on metadata edits/deletions.
`zoneCatalogHash` independently binds the current Zone ID/code membership set.

## D02 — Full replacement, exact mutation receipt and concurrency

GET `/api/v2/farms/{farmId}/layout` is ADMIN or own-farm OWNER. PUT at that path
is ADMIN only. Full snapshot replacement; omitted placements become unplaced.
Every accepted new operation increments version even if geometry equals the
previous snapshot. Empty items is valid. No partial update or auto-merge.
Request requires `operationId` UUID, `expectedVersion`, `expectedZoneCatalogHash`
and `items`. Each placement requires all six fields; unknown/duplicate JSON keys
and duplicate zoneId are rejected. Maximum decoded request body 65536 UTF-8 bytes;
no content encoding; new routes bound request size before materializing the body.

PUT algorithm (one short READ COMMITTED transaction, lock_timeout2s,
statement_timeout5s, transaction budget10s, no external work):

1. Authenticate enabled ADMIN, validate shape, authorize target Farm and canonicalize.
2. Lock existing Farm row FOR UPDATE (stable first-save serialization; no absent-row
   race). Obtain actor numeric ID from authenticated account, not client fields.
3. Look up `(farmId,operationId)` BEFORE version/catalog comparison. Existing receipt
   with identical actor and canonical request hash returns its original 200 receipt
   without changing head/time/count. Different actor/content returns 409
   `FV_OPERATION_REUSED`. A stale expectedVersion in an identical replay is valid.
4. For a new operation, lock current Farm Zones by ID FOR SHARE, bounded 201 sentinel.
   Check current version and catalog hash; mismatch returns 409 with no receipt/write.
   Validate every selected Zone exists and belongs to this Farm. Locking the Farm
   plus FK-backed creation/transfer and Zone rows must be verified by two-connection
   tests, including old CRUD writers; never substitute a JVM mutex or timestamp.
5. For a new operation only, if current version is BIGINT_MAX (9223372036854775807),
   reject 409 `FV_VERSION_EXHAUSTED` before arithmetic or mutation. Otherwise increment
   exactly once using checked BIGINT/Java long arithmetic, replace head and insert
   immutable receipt atomically. Receipt stores request hash and exact applied
   items/version. Failure rolls both back. Release locks/connection at end. Exact
   replays remain readable/replayable at BIGINT_MAX because step 3 precedes this check.

New FARM-VIS fields `version`, `expectedVersion` and `appliedVersion` are JSON
decimal STRINGS, including "0" and "1"; no number-or-string union or numeric coercion.
Accepted input syntax is ASCII `0|[1-9][0-9]{0,18}` with a full-string match, followed
by exact integer range validation 0..9223372036854775807. Stored/applied versions are
1..9223372036854775807; "0" is only the never-saved/expected token. Reject JSON numbers,
signs, leading zeros, whitespace, decimal/exponent notation, Unicode digits, booleans,
null and out-of-range/overlong strings with 400 `FV_VERSION_INVALID`, without writes.
Use Java long/SQL BIGINT internally; validate before conversion and use checked +1.
FE retains strings unchanged for requests/equality; use exact BigInt only if comparison
is needed, never Number/parseInt/float. BigInt is serialized back to canonical text,
not a native JSON BigInt value. Numeric IDs/geometry keep their existing representation;
IOT-004 assignment/latestAssignmentVersion and all older API versions are unchanged.

Canonical hashes use SHA-256 over UTF-8, LF lines, no trailing spaces and one final LF.
Catalog text: `FVC1`, farmId, then each `zoneId:code` sorted by numeric zoneId;
codes are exact strings, no trim/case folding. Request text: `FVR1`, farmId, actorId,
expectedVersion as its validated decimal string content (without JSON quotes),
lowercase expected catalog hash, then `zoneId,x,y,width,height,zIndex` lines sorted
by zoneId, integer base10 without leading zeros. Changing wire 0 to "0" keeps the
existing canonical hash vector bytes unchanged; a large-version vector pins precision.
Operation UUID is the lookup key, not part of its hash. Sorting items/JSON object key order does not
change identity. Valid Zone codes containing line/control characters cannot enter
this catalog: fail 503 `FV_ZONE_CATALOG_UNSUPPORTED`, do not normalize historical codes.

Receipts persist until ordinary successful deletion of the owning Farm; no TTL,
eviction, reuse/reset, archival or background cleanup. There is no business quota
on lifetime successful saves. Version is a monotonic concurrency token, not storage
quota. The signed BIGINT representational boundary is a technical fail-closed limit,
not a promise of absolute unlimited saves. Existing request/item limits remain;
each head/receipt canonical items JSON is <=64KiB. Total receipt rows, payload and
indexes grow with successful operations; there is no fixed per-Farm total-size bound.
Replays insert nothing. Operators must track storage/index growth and available
capacity; no new monitoring feature or automatic storage action is proposed here.
Actual database/storage failures roll back the atomic pair and use store-busy/unknown
outcome recovery, never silently prune receipts or treat a failed write as success.
Future retention/archival requires a separate contract and must preserve the stated
exact-replay/recovery guarantees; deleting history merely to continue is prohibited.

On timeout/unknown commit outcome, keep the operation UUID/body; GET
`/api/v2/farms/{farmId}/layout/operations/{operationId}` (ADMIN only) returns the
receipt of that exact mutation or 404. A 404 while the original is in flight does
not prove rollback: retry the SAME PUT. Never retry with a fresh UUID or infer
success from version+1. Receipt projection `APPLIED_SNAPSHOT` is historical; current
layout may already have changed and must be reread separately. Do not overwrite a
newer editor state with an old receipt. Lock/serialization/deadlock failures return
503 `FV_STORE_BUSY`; the client resolves outcome with the same operation, not auto-merge.

## D03 — Zone metadata and lifecycle

Existing ZoneRequest fields remain `farmId,code,name,area,soilType,variety,plantingDate`.
ZoneResponse stays `id,farmId,farmName,code,name,area,soilType,representativeTreeId,growthStage`.
No tree count, depth, GPS, editable growth-stage field or mutation-specific version
is added. Zone create provisions exactly the existing representative Tree and three
Sensors. Create plantingDate=null uses server LocalDate.now; update null retains
the representative Tree's existing date. Metadata updates preserve IDs/history and
growth stage. Existing representative-tree selection remains unchanged; ambiguity
must not be silently repaired by layout code. ADMIN can prefill variety/date from
existing Tree detail; OWNER does not gain access to ADMIN Tree CRUD.

Source has `Double area` with no unit invariant, and current FE form also says only
“Diện tích”. The mockup's ha is unverified. Preserve numeric values with `areaUnit:null`
in the new layout envelope, display “đơn vị chưa xác nhận”; no conversion, relabeling
as ha/m², new area column or unit backfill. HUMAN may instead request a separately
scoped unit decision before enabling that label.

New Zones appear unplaced; metadata/name/area edits do not move rectangles. On a
successful legacy delete the next GET suppresses stale placement; a stale editor's
next save conflicts on catalog hash. Existing FK/append-only guards may refuse
deletion or transfer when history/assignments exist; do not cascade/remove them to
make layout work. No new hard-delete endpoint. GET does not claim stored orphan
references were physically cleaned. Existing Farm delete cascades these new tables
only if the original delete itself succeeds; a deleted Farm's receipt becomes 404.

## D04 — Minimal source registry discovery

Preserve existing POST registry/routing/binding and zone-scoped source history GETs.
Add ADMIN-only provider list, stream list/detail and routing-contract GET specified
in API-ADDENDUM. Keyset pages are bounded live inventories, not immutable snapshots;
assignment state is rechecked by SourceRoutingService at mutation time. No new
ingestion pipeline, provider calls or device registration wizard.

Allowlist DTOs omit `configRef`, credentials, node credentialBindingRef and connection
URLs. A registered provider is not proof its adapter is configured/running. Distinguish
`LEGACY_MQTT_COMPATIBLE`, `IOTLAB_BOUND_MAPPING`, `REGISTRY_ONLY`; none means publisher
authenticated, live freshness or polling enabled. MQTT compatibility requires the current exact topic contract and
one of the three legacy MQTT metric types; registration alone cannot add payload metrics.
Independent provider namespaces remain supported as identities; the existing live adapters do not automatically poll
every registered provider. Return latest assignment version even when it is closed,
so a client never guesses expectedVersion0 for a previously assigned stream.

## D05 — Assignment versus Zone code

Assignment remains POST `/api/v2/admin/source-streams/{id}/assignments` through
SourceRoutingService. `expectedVersion` refers to the selected stream's latest
assignment, not a Zone/Sensor version. One current assignment per stream; several
independent streams may target one logical Sensor. Changing stream B does not
implicitly disable A, prioritize B or filter mixed-source consumers. To replace A
exclusively requires explicit reviewed disable-A then assign-B operations; those
are not an atomic multi-stream swap and may leave a recoverable gap. The UI must
state each actual operation and never call the result “only source” merely because
one assignment succeeded. Existing disable requires the current version.

Same stream retry after lost response uses latest assignment/history readback and
comparison, not automatic new writes. Existing assignment API has no operation
receipt, so it cannot prove a specific request succeeded if indistinguishable
intervening changes occurred. Preserve uncertainty and require ADMIN review then.
Unchanged effective assignment is a no-op at its current expectedVersion. Retired
provider/node/stream or mismatched type/unit/topic cannot be presented as selectable.
Baseline SourceRoutingService rechecks retired provider/stream but does not recheck
node retirement; D04/D05 propose a narrow node-retirement check/row lock under its
existing stream transaction, with SOURCE_NODE_RETIRED 409 and a concurrent retirement
fixture. This is an implementation delta for approval, not an existing guarantee.
Do not claim a stale selector is a reservation.
IoTLab projection retains mapping.enabled unless `reactivatePolling:true` was explicit;
the UI must default false. Mapping version changes fence stale metadata workers;
pending windows, checkpoints and BLOCKED history are preserved, not reset.

Zone.code is an exact routing key, distinct from numeric Zone ID and source-stream
identity. Safest MVP proposal: when FARM_VIS_ENABLED=true, ZoneService.update rejects
ALL code changes (`FV_ZONE_CODE_CHANGE_REQUIRES_COORDINATION`) and Farm transfers
(`FV_ZONE_TRANSFER_REQUIRES_COORDINATION`) with 409 before any mutation. This applies
to the existing PUT as well as the new UI; same code/farm metadata saves still work.
When OFF its legacy behavior remains; no database trigger is added to alter all
historical writers. This narrowly changed error behavior requires explicit D03/D05
approval. Do not relax existing IOT-004 guards in either state. Enablement requires
all Zone-writing instances to have this guard; a mixed old-writer rollout is not safe
for the UI's rename promise. Generic concurrent legacy updates remain last-write-wins;
layout version is not a metadata concurrency token.

Create can still set a new Zone code. A used Zone code rename, cross-farm transfer,
firmware/broker change or zero-gap source swap is a separate coordinated operation,
NOT IMPLEMENTED by A–E. Expose locked code/farm in edit and clear gate explanation.
This is a proposed design-binding adjustment, not silent approval of a visual change.
No false success on old/new topic continuity is permitted.

MQTT filter remains `literal-namespace/(+ or exact-zone)/literal-message-kind` with
three levels, exact case-sensitive topic/payload Zone matching. Unsigned messages,
original metric names and server receipt timestamps remain supported. Disabling a
metadata assignment does NOT block legacy unsigned ingestion: it can fall back to
null provenance. No physical device identity, broker ACL or publisher authentication
can be inferred from topic validity/registry membership. Historical null provenance,
Sensor IDs and reading IDs stay untouched. SHARED_V1 latest/history/hourly/hard-alert/
AI semantics continue across sources with no priority, simulation or averaging policy.

## D06 — Backend authorization

Use current enabled identity and OWNER-001 epoch validation, CurrentUserContext and
repository-side Farm scoping. ADMIN reads/mutates supported resources; OWNER reads
only own Farm layout and existing own-Zone source/read APIs. EXPERT gets no farm
capability. Foreign OWNER Farm URLs return 403 before resource/schema detail; disabled,
stale OWNER session or anonymous returns 401 at the HTTP boundary. Domain unauthenticated
role checks are not substitutes for filter behavior. ADMIN mixed-Farm layout bodies
return 409 without partial write; no data from the foreign Farm is returned.
[Full matrix](AUTHORIZATION.md). No change to existing `/api/farms` ADMIN restriction.

## D07 — Explicit expansion and startup

New flag `FARM_VIS_ENABLED=false` / property `farm-visual.enabled=false`. This does
not toggle SOURCE_IDENTITY metadata or scoped writer. New registry APIs additionally
require source-identity metadata ON and SourceSchemaCheck success. Layout may work
with source metadata OFF; display source metadata as unavailable rather than inventing it.

Use JDBC ownership so Hibernate validate does not demand new layout tables with
flag OFF. OFF + baseline schema: existing startup unchanged; no new-table read/DDL.
OFF + expanded schema: unchanged and layout endpoints 503 FV_DISABLED. ON + missing/
wrong expansion: fail startup `FARM_VIS_SCHEMA_NOT_READY` before exposing feature
HTTP readiness; deterministic same 503 if schema disappears while running. Enforce
sql.init.mode=never and no schema-generation database/scripts action for the feature;
existing SourceSchemaGenerationSafety still rejects Hibernate update/create globally.
Readiness validates exact table/constraint/index/trigger/function shapes and privacy
ACLs, not just table names. No Flyway/Liquibase or dependency addition.

Important baseline limit: IotLabDatabaseSafety and ConversationDatabasePrivacy still
execute existing RLS/revoke DDL; SoilSensorDatabaseCompatibility runs its existing
compatibility SQL. Thus “no FARM-VIS automatic DDL” must not be reported as “entire
app startup read-only”. Disposable checks compare new-object catalog delta separately
and keep existing source-guard function hashes unchanged. Old image and explicit
expansion compatibility must be tested before any live release claim.

## D08 — Evidence and rollout boundary

[Acceptance matrix](ACCEPTANCE.md) retains stable FV-T01–FV-T64 and adds
FV-T19a–FV-T19f (70 rows); all application/PG cases remain NOT RUN at C0. [Rollout](ROLLOUT-ROLLBACK.md) separates local contract approval,
implementation tests, schema review, image rollback and external firmware/broker gates.
No production SQL, real MQTT/IoTLab/Telegram/LLM or source-scoped uniqueness switch.
Readiness, actual binary binding and UI screenshot acceptance remain explicit gates.
Do not call a proposal Tested/Verified because its text/JSON parses or hashes match.
