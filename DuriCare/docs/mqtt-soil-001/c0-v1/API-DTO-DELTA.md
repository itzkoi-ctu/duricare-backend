# Proposed API/DTO delta — MQTT-SOIL-001

Status PROPOSED; routes not implemented. Existing authentication/epoch/disabled-user behavior and 401/403 envelopes
remain unchanged. No origins/credentials/CORS broadening, no OWNER/EXPERT write permission.

## New ADMIN Sensor resource

PUT /api/v2/admin/zones/{zoneCode}/sensors/{sensorType}

Body exactly `{"unit":"mg/kg","reason":"Prepare test chemistry sensor"}`; no extra fields/duplicates.
sensorType one of SOIL_PH/SOIL_EC/SOIL_N/SOIL_P/SOIL_K; case-sensitive. unit exact canonical (CONTRACT D02).
zoneCode uses existing literal/lookup rules. reason strip,1..1000 UTF-16 units; reject NUL, ISO controls except LF/TAB,
and unpaired surrogates before SQL; unit has no strip/coercion. Body UTF-8≤4096bytes, depth≤4.
Actor from JWT/current account only, never body/systemInvocation. ADMIN DB row/epoch validated in transaction;
CurrentUserContext.assertZoneAccess on actual Zone; anonymous401, OWNER/EXPERT403, disabled ADMIN old401 behavior.
201 created or200 existing exact Sensor; response `{"id":42,"zoneCode":"TEST-WOKWI-SOIL","type":"SOIL_N","unit":"mg/kg","created":true}`.
IDs retain SensorMetadata numeric representation (safe-integer guard on FE); do not mix with decimal-string ZS IDs.
201 Location points to existing GET `/api/zones/TEST-WOKWI-SOIL/sensors` (collection, not a nonexistent detail endpoint).
FE relies on body + GET, no new required browser-readable response header or idempotency key.
200 created=false with original ID; reason does not replace prior creation audit. Timeout recovery described in CONTRACT D03.

Errors new endpoint: envelope `{"error":"mqtt_soil_error","code":"MS_UNIT_MISMATCH","fieldErrors":[]}`;
400 MS_VALIDATION with `{field,message}` array;404 MS_ZONE_NOT_FOUND;409 MS_UNIT_MISMATCH;
503 MS_DISABLED/MS_SCHEMA_NOT_READY/MS_SENSOR_CATALOG_INVALID/MS_STORE_UNAVAILABLE (retry via GET/natural key).
Do not return503 for deterministic invalid body. Authentication responses retain global format.
Database rollback includes no orphan business/audit success. Safe logs may record failure class, not body/raw SQL.

## Existing ZS-1 registration extension

No new operation kind or receipt schema. REGISTER_STREAM accepts optional `dataBasis` on topic MQTT only:
SYNTHETIC_TEST or UNVERIFIED_TELEMETRY. Missing means UNVERIFIED_TELEMETRY for NEW topic-MQTT stream;
non-MQTT/node stream omission leaves UNSPECIFIED, explicit dataBasis rejected400 ZS_VALIDATION.
Historical stream columns default UNSPECIFIED; never infer from provider/Zone name. No update-classification API.
Existing required externalId, reason, operationId, providerId, nodeId/mqttTopic identity/validation remain unchanged.
Existing canonical ZS hash is UNCHANGED: optional dataBasis participates if supplied, absence is not expanded into a
default before hashing. Old stored request/receipt bytes replay unchanged; do receipt lookup before new admission.
Same UUID + changed presence/value →409 ZS_OPERATION_CONFLICT using existing identity rules.
Same registry identity with another UUID remains ZS_IDENTITY_CONFLICT; use existing discovery/recovery, do not generate another ID blindly.
Legacy registration endpoint without basis creates UNSPECIFIED; such stream remains ineligible for new chemistry.
Feature OFF accepts/replays prior operations, rejects a newly supplied dataBasis with503 MS_DISABLED; no unknown-field
rejection before valid stored replay. New chemistry assignment OFF is refused, normal existing three-metric operations continue.
Receipt after.stream/registered stream gains dataBasis only in new receipts. Existing snapshots remain byte-identical.
Current stream detail/discovery/status supplies live basis; historical receipt remains HISTORICAL_APPLIED, not live state.

Existing assign/replace/disable use same command shapes, versions, locks, polling controls and recovery as ZS-1.
New admission failures map400/409/503 through the existing ZoneSourceFailure body, using code in `error` as today;
do not silently replace all existing ZS responses with the new endpoint envelope.
409 MS_UNIT_HISTORY_UNVERIFIED / MS_UNIT_MISMATCH,503 MS_DISABLED / MS_SCHEMA_NOT_READY, existing route/type conflicts retained.

## Additive read fields

Stream detail/list: dataBasis. Routing contract: mqttSoilEnabled, mqttSoilReady, mqttSoilSupportedTypes,
mqttSoilCanonicalUnits. Existing grammar/exact-zone/authentication disclaimer unchanged.
Source-status/current/history: streamDataBasis separately from actual recordingEvidence.dataBasis;
null actual basis for NEVER_RECORDED. No acquisitionSupport enum renaming; eligible five types use existing
LEGACY_MQTT_COMPATIBLE. Distinguish support from OPEN and from RECORDED_RECENTLY as today.
Reading latest/history DTO: dataBasis (UNSPECIFIED default), sourceStreamId/sourceAssignmentId (decimal strings|null),
observedUnit,timeBasis,identityAssurance (string|null). Numeric reading id/sensorId and `source` fields unchanged.
SoilMetric/overview latest projection adds dataBasis. Seven-day metric stats adds sorted dataBases, containsSynthetic,
unitAssurance VERIFIED_UNIFORM|UNVERIFIED. Zero count: empty bases,false,UNVERIFIED.
Current count/min/max/mean, windows, range bounds, freshness, access control and source-inclusive selection unchanged.
AI SoilProfileTool returns those same public fields with a warning; saved tool/evidence projections retain basis rather
than recomputing against current stream later. New fields absent on old API must render unknown, never physical/verified.

## MQTT diagnostics (no HTTP acknowledgement)

MS_DISABLED,MS_METADATA_DISABLED,MS_SOURCE_CONFIG_DISABLED,MS_SCHEMA_NOT_READY,MS_SCOPED_MODE_UNREVIEWED,
MS_PAYLOAD_TOO_LARGE,MS_INVALID_JSON,MS_ENVELOPE_INVALID,MS_VALUE_INVALID,MS_UNIT_MISMATCH,
MS_SENSOR_MISSING,MS_ROUTE_MISSING,MS_TARGET_MISMATCH,MS_SOURCE_RETIRED,MS_UNIT_UNVERIFIED,
MS_RETAINED_UNSUPPORTED; retain SOURCE_STALE_ASSIGNMENT/SOURCE_MQTT_CHANNEL_AMBIGUOUS.
Configuration uses exact existing property paths source-identity.metadata-enabled=true,
source-identity.scoped-writer-enabled=false, zone-source.enabled=true (ZONE_SOURCE_ENABLED),
farm-visual.enabled=true (FARM_VIS_ENABLED), and the new mqtt.soil.enabled with explicit MQTT_SOIL_ENABLED binding.
Do not invent an existing SOURCE_IDENTITY_ENABLED alias or change effective env/Compose here.
Check effective resolved configuration in disposable startup, not merely the presence of an env variable.
CurrentUserContext/Spring Security JWTs remain application identity; no Supabase Auth migration is proposed.

Safe structured fields: bounded reason code, metric enum, internal Sensor/stream IDs if already scoped; no raw payload,
topic credentials, tokens, SQL body or exception message. Logs are not operation receipts or provider delivery confirmation.
