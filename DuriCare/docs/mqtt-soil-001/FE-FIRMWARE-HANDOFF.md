# Antigravity and firmware handoff

Use the unchanged approved c0-v1/FE-FIRMWARE-BINDING.md and exact approved docs revision
8a3115ee23976b13f48b54662ed18940917a8d4f. No frontend source was changed in this backend task.

ADMIN PUT /api/v2/admin/zones/{zoneCode}/sensors/{sensorType} accepts exact body {unit,reason}.
Only five chemistry types are supported; pH storage NONE, EC µS/cm (micro sign U+00B5), N/P/K mg/kg.
201 means newly created, 200 existing same natural key. Response body contains actual numeric Sensor id,
zoneCode,type,unit,created. For unknown HTTP outcome GET existing Zone Sensor collection then retry same PUT;
do not delete, fabricate IDs, or retry by creating another Zone. No new receipt or idempotency header is required.

ZS-1 REGISTER_STREAM accepts optional dataBasis on topic MQTT. Absence participates in hashing as absence,
not an inserted default. Replaying the same UUID with newly explicit dataBasis conflicts under existing ZS rules.
Existing ZS_REQUEST_INVALID and ZS_OPERATION_BODY_CONFLICT names remain the source-derived existing errors;
the new Sensor endpoint uses its separate mqtt_soil_error/code/fieldErrors envelope.
Registry support, OPEN assignment, and actual RECORDED_RECENTLY are separate states.
Stream dataBasis is distinct from recordingEvidence.dataBasis; NEVER_RECORDED has no actual-reading basis.

Read DTOs add dataBasis; Sensor reading history/latest adds lineage IDs as decimal strings, observedUnit,
timeBasis and identityAssurance. Seven-day stats add dataBases,containsSynthetic,unitAssurance without filtering
or changing means/counts. Missing old-API basis means unknown. SYNTHETIC_TEST must not be labeled physical/verified.

MQTT fields soil_ph,soil_ec,soil_n,soil_p,soil_k are optional numeric values with exact matching soil_units keys.
Missing/null is not zero. No conversion from mS/cm,dS/m,ppm or Greek mu. Unknown extras do not establish provenance.
Timestamp is not authenticated device time; accepted readings use server processing time and ROUTING_ONLY identity.
Duplicate non-retained deliveries may create separate observations. New retained values are refused.

The approved six-pot diagram is copied unchanged in c0-v1/wokwi-diagram.json. This is demonstration mapping,
not a simulated chemical sensor or calibrated field measurement. Firmware build/serial/publish buffer checks,
browser/mobile/light/dark screenshots and a separately approved live broker run remain NOT RUN here.
