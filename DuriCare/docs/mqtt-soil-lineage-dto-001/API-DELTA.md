# MQTT-SOIL-LINEAGE-DTO-001 — additive read API delta

Approved scope: remaining FE MQTT-SOIL F2/F3, implemented on BE base `b6319490ace731ce74050e2ad89d236bbf24c40f`.

## Metric lineage (F2)

Affected existing payloads: `GET /api/overview` → `zones[].metrics.{temperature,humidity,soilMoisture}` and `zones[].soilProfile.{ph,ec,n,p,k}`. The existing internal `getSoilProfile` tool result also reuses SoilMetricResponse at `{ph,ec,n,p,k}.latest`; there is no standalone soil-profile HTTP route on this baseline, and none is added.

`MetricResponse` and `SoilMetricResponse` each add six nullable keys:

| Key | JSON type | Meaning |
| --- | --- | --- |
| sourceStreamId | number or null | Stored lineage ID on the selected reading |
| sourceAssignmentId | number or null | Stored assignment ID on the same reading |
| publicProviderLabel | string or null | Current public provider displayName, falling back to code if null |
| publicStreamLabel | string or null | Safe generated label `SENSOR_TYPE #streamId`; never external namespace/topic |
| timeBasis | string or null | Stored time basis, unchanged |
| identityAssurance | string or null | Stored identity assurance, unchanged; ROUTING_ONLY is not sensor accuracy |

Source IDs retain the existing approved nullable Java Long / JSON-number representation in this additive proposal. No existing API ID/version representation is changed. General IDs beyond JavaScript safe integer remain a legacy wire limitation; do not use arithmetic/coerce IDs in FE. This task does not claim to remediate that wider issue.

Public labels are looked up only for reading IDs returned by the existing authorized Farm/Zone query. The join also checks exact reading→stream→assignment, assignment Sensor/Zone/Farm/type, and stream type. It does not infer from timestamp, latest active assignment, matching measurement value, or zone name. Closed assignments and retired streams/providers remain eligible for historical identity lookup. A mismatch/missing registry match yields null labels; raw stored IDs/time/assurance and prior metric semantics remain unchanged. Labels reflect the registry at read time, not an immutable historical spelling snapshot.

Lookup uses the existing SOURCE_IDENTITY_METADATA_ENABLED flag: OFF means no registry query and null public labels. Stored lineage scalars can still be returned from a selected reading. ON uses batches of at most 512 distinct reading IDs, rather than one query per sensor. This is not a throughput benchmark or new cache. The existing enabled-flag/schema contract still applies; DB faults propagate normally rather than pretending a valid source label exists.

Prior constructors remain available. Source, dataBasis, values, unit conventions (including pH NONE→null on soil projection), timestamps, status, target thresholds, latest-row selection and seven-day statistics are preserved. Standalone history/latest reading DTOs, IoTLab APIs and trend aggregate shapes are not changed.

## Historical alert evidence (F3)

Affected existing routes: `GET /api/alerts`, `GET /api/zones/{zoneCode}/alerts` and existing resolve response. `AlertResponse` adds nullable `dataBasis` and nullable typed `acquisitionEvidence`.

The evidence object exposes only: `schemaVersion`, `evidenceScope`, `readingId`, `sensorId`, `zoneCode`, `value`, `recordAt`, `source`, `streamId`, `assignmentId`, `timeBasis`, `identityAssurance`, `dataBasis`.

Read the stored SourceEvidenceJson.Trigger only: schemaVersion 1, selectionSemantics SHARED_V1, scope TRIGGER_ONLY, exact alert-zone match. IDs must be positive integral signed Long values; stream/assignment must be a valid pair or both absent. Finite numeric value and a valid Instant are required. Optional source allows MQTT/IOTLAB or null; timeBasis allows SERVER_RECEIVED_TIME/PROVIDER_RESULT_TIME or null; assurance allows ROUTING_ONLY/PROVIDER_AUTH or null; dataBasis allows UNSPECIFIED/SYNTHETIC_TEST/UNVERIFIED_TELEMETRY or null. Reject unknown keys, duplicate JSON keys, trailing JSON, wrong types, control strings and raw payloads over 16,384 characters.

Invalid, missing, legacy or unsupported evidence yields both new fields null, without returning raw JSON or failing the authorized alert list. No synthetic label is inferred from TEST/WOKWI names. Top-level dataBasis comes only from validated trigger.dataBasis. AGENTIC Snapshot envelopes are not Trigger evidence and remain unknown in this projection. Historical trigger evidence is not the current state of every sensor and does not establish agronomic accuracy or calibrated physical measurement.

Existing role/Farm/Zone checks remain before projection. No public raw MQTT topic, external address, provider configRef, assignment reason/createdBy, credential, receipt or signature key is added. There are no new routes, schema changes, migrations, environment variables, writes, provider calls or background jobs.
