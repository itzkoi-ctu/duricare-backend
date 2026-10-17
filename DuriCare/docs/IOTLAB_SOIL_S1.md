# Phase S1 — raw soil chemistry observations

S1 adds SOIL_PH, SOIL_EC, SOIL_N, SOIL_P, SOIL_K and BATTERY_VOLTAGE. The original
TEMPERATURE/HUMIDITY/SOIL_MOISTURE ingestion, targets, MQTT payload and default
zone provisioning remain unchanged. A newly created zone still gets exactly
those three sensors and one representative Tree.

Only an authenticated ADMIN can create/update an IoT Lab mapping. For a new
sensor type, the mapping operation creates the zone's missing Sensor inside the
existing mapping transaction/execution gate. It stores expectedUnit as its unit
and emits one `sensor-created` audit after commit (admin ID, mapping ID, zone ID,
type). Repeating the update reuses the Sensor. Mapping deletion never removes
the Sensor or readings. No general Sensor CRUD endpoint is added.

## Actual platform metadata verified on 2026-10-17

All six streams below belong to station 23. Values are raw technical feed data,
not independently calibrated agronomic measurements.

| Stream | Type | expectedSensorId | expectedUnit |
|---|---|---|---|
| 96 | SOIL_EC | 8 | µS/cm |
| 97 | SOIL_PH | 9 | NONE |
| 99 | SOIL_N | 11 | mg/kg |
| 100 | SOIL_P | 12 | mg/kg |
| 101 | SOIL_K | 13 | mg/kg |
| 102 | BATTERY_VOLTAGE | 14 | V |

Do not substitute stream IDs for expectedSensorId. Validate against the actual
station metadata before using another station. Example request, with the real
target zone ID selected by ADMIN:

```http
PUT /api/admin/iotlab/mappings
Authorization: Bearer <ADMIN token>
Content-Type: application/json

{"streamId":97,"stationId":23,"zoneId":<zoneId>,"sensorType":"SOIL_PH","expectedSensorId":9,"expectedUnit":"NONE","enabled":true}
```

Include `id` to update an existing mapping. New types require expectedUnit.
`NONE` is a parser sentinel: it accepts a bare numeric result, such as `9`,
and rejects any suffix, including literal `NONE`. A bare number is rejected
for any other expectedUnit, including null. For legacy mappings, null still
allows numbers with an unverified, nonempty unit, with the existing warning.
No unit conversion occurs: mg/kg does not match g/kg, and µS/cm does not match
mS/cm. Existing Unicode/case/whitespace unit normalization remains.

The Sensor stores unit `NONE`; display/tool DTOs expose a null pH unit to
represent a unitless measurement. Literal units are otherwise preserved.

## Thresholds and alerts

ThresholdPolicy remains the single plausibility policy for overview and hard
alerts. New types have no agronomic threshold, high/low band or fertilizer
recommendation. HardAlertRuleEngine may raise only the existing deduplicated
SENSOR_FAULT for an implausible reading, subject to the existing debounce,
notification and recovery behavior. Existing zone-level SENSOR_FAULT dedup
semantics are retained. Live S1 evidence deliberately disables alert evaluation
and health notifications; fault handling is tested with controlled fixtures.

| Environment setting | Default |
|---|---|
| SOIL_PH_PLAUSIBLE_MIN / MAX | 0 / 14 |
| SOIL_EC_PLAUSIBLE_MIN / MAX | 0 / Double.MAX_VALUE |
| SOIL_N_PLAUSIBLE_MIN / MAX | 0 / Double.MAX_VALUE |
| SOIL_P_PLAUSIBLE_MIN / MAX | 0 / Double.MAX_VALUE |
| SOIL_K_PLAUSIBLE_MIN / MAX | 0 / Double.MAX_VALUE |
| BATTERY_VOLTAGE_PLAUSIBLE_MIN / MAX | 0 / 60 |

Double.MAX_VALUE is 1.7976931348623157E308: no practical upper band on finite
EC/N/P/K values by default. Null, NaN and infinities are not plausible.

## Read contracts

GET /api/overview?farmId=... adds optional zone.soilProfile when at least one
soil chemistry Sensor exists. It contains ph/ec/n/p/k, each with exactly
value/unit/recordedAt/status/source. Missing or stale readings are NO_SIGNAL;
a fresh implausible reading is SENSOR_ERROR; a fresh plausible reading is
NO_TARGET. A future timestamp is NO_SIGNAL. Staleness uses the existing
OVERVIEW_STALE_AFTER_MINUTES (60). Missing fields are not fabricated as zero.
Battery is available through the existing sensor readings/latest endpoints,
not the five-field soilProfile. Existing metrics and their statuses are unchanged.

The farm's existing batched sensors/latest-readings queries supply soilProfile;
there is no extra query per zone. Zones without chemistry Sensors omit the
soilProfile JSON property. No crop/profile model or interpretation bands are added.

getSoilProfile(zoneCode) is registered once in DuriCareToolRegistry, so both AI
clients use the same authorized callback and ToolInvocationRecorder. The tool
and service assert zone access before reading data. The output contains the
exact zone and inclusive seven-day [from,to] bounds, and ph/ec/n/p/k with latest
raw DTO and sevenDays {points,min,max,mean}. Java computes those statistics from
all finite numeric points stored in that window, including implausible raw
values; they are not cleaned or converted into fertilizer targets. Empty data
has points=0 and null statistics. A seven-day query does not claim seven days of
coverage: the available point count and timestamps must be reported.

Use getSoilProfile for pH/EC/nutrients/fertilizer questions. Use getSensorData for
the original three types. The prompt and tool description forbid interpreting
chemistry or recommending fertilizer without relevant knowledge evidence.
The existing scheduler's moisture evidence selection is unchanged.

GET /api/zones/{zoneCode}/sensors/{type}/readings and /latest accept all enum
types, preserve source and use the existing farm authorization. No new export
endpoint is required. OWNER cannot read another farm; anonymous gets 401.

## Existing database compatibility and deployment

Existing VARCHAR enum CHECK constraints may still list only the three original
values even after Hibernate ddl-auto=update. After JPA initializes,
SoilSensorDatabaseCompatibility runs the atomic, repeatable
src/main/resources/db/soil-sensor-types.sql against the validated Hibernate
default schema. It expands only single-column enum checks containing the three
original values on sensor.type and iotlab_stream_mapping.sensor_type. Existing
constraint names/data and all authorization rules are retained; no search_path
change or new migration framework is introduced. Fresh schema checks already
containing all nine types are left alone. DB user needs the existing DDL rights.

PostgreSQL CHECK behavior reference:
https://www.postgresql.org/docs/17/ddl-constraints.html#DDL-CONSTRAINTS-CHECK-CONSTRAINTS

Deploy the S1-capable backend before creating new-type mappings in the shared
database. An older backend cannot deserialize the new enum strings. All backend
instances sharing the database must understand S1 before new Sensor rows exist.
Preserve the CI/CD release-image override when recreating a container for env
changes. This task does not deploy, commit or change VPS .env.

## Verification

See [the verification report](../verification/soil-s1/REPORT.md).
Automated fixtures use the separate PostgreSQL
test datasource guarded against the dev URL. Real HTTP/source/AI evidence also
uses that separate database with TEST-S1-LIVE data; no shared dev/VPS data is
modified. See the report for full suite totals, named tests, exact requests,
platform-count and value reconciliation, and limits.
