# Read-only source and cadence DTO metadata

Verified 2026-10-16. Followed DuriCare/SKILL.md. Scope: frontend display metadata only; no business behavior, status thresholds, alert logic, ingestion or existing reading-query filters changed. SHA-256 comparison confirmed SensorReadingRepository and HardAlertRuleEngine are unchanged from the start of this task.

## API contract

- Each overview metric (temperature, humidity, soilMoisture) now includes nullable `source`, copied verbatim from the same latest SensorReading already used for value/recordedAt/status. A missing reading has source=null; stale or invalid readings retain their raw source. No conversion of null to MQTT.
- Each history point from GET /api/zones/{zoneCode}/sensors/{type}/readings includes the same raw source. The shared SensorReadingResponse also adds it to the existing /latest response.
- Each overview zone optionally includes `observedCadenceSeconds`. One farm-scoped aggregate query reads existing IoT Lab mapping progress; no cadence is computed from MQTT readings. With multiple mapping cadences, the largest non-null observedCadenceMillis is divided by 1000.0, preserving milliseconds as fractional seconds. Disabled mappings are included because metadata depends on mapping existence, not current ingestion eligibility.
- No mapping, missing progress or unknown cadence => null in the DTO, omitted in JSON by the existing ZoneOverviewResponse NON_NULL policy. No synthetic default value is invented.
- CurrentUserContext farm checks run before the new query. All existing endpoint access rules remain unchanged. The query batches all zones in the authorized farm and adds no per-zone queries.

[File manifest](file-manifest.txt), [production diff against the pre-task snapshot](important-methods.diff).

## Named tests

One full project `mvn -o test` run on the separate PostgreSQL Docker test database finished 2026-10-16T17:40:00+07:00: **297 total, 291 passed, 6 skipped, 0 failed/errors**. [Totals](full-suite-totals.json), [summary](full-suite-summary.log), [all test names/results](full-suite-test-names.csv).

New tests passed:

- overviewIncludesRawSourceForIotLabMqttAndNullWithoutChangingStatus — raw strings/null and serialized source key; existing value/time/status preserved.
- historyPointsAndLatestPreserveRawIotLabMqttAndNullSource — DTO mapping for both history and latest.
- cadenceIsConvertedFromStoredMillisecondsAndAbsentWithoutMapping — fractional seconds, omitted JSON property without mapping, unknown observed cadence stays null.
- staleAndInvalidReadingsStillExposeTheirRawSource — existing NO_SIGNAL and SENSOR_ERROR behavior retained.
- overviewCadenceUsesStoredSlowestMappingAndScopesToFarmIncludingDisabledMappings — real isolated DB query, two mappings, disabled mapping included, unrelated farm excluded.

Existing overview/controller tests and ScopedRepositoryTest passed, including overviewScopesEveryQueryIncludingTrendsAndInsight (now verifies cadence farm scope) and directForeignOverviewFailsBeforeAnyRepositoryReads (including no cadence query). Six existing external/live opt-in cases remain skipped; details are in the CSV. No integration test used shared dev Supabase. The first sandboxed test attempt stalled at Mockito initialization; the complete authorized run outside the sandbox produced the totals above.

## Actual curl evidence

The local backend used the existing dev data, with ddl-auto=validate, ingestion disabled, health/hard notifications disabled and AI scheduling delayed. MQTT subscribed to an empty task-specific topic. No seed, reading, mapping, zone or growth-stage mutations were performed.

[Actual request paths and HTTP results](curl-requests.txt). Curl was invoked directly by the probe with Authorization supplied over stdin (`--header @-`), never a logged argument. All four requests returned HTTP 200.

```sh
curl --header 'Authorization: Bearer <ADMIN token>' 'http://127.0.0.1:8087/api/overview?farmId=4'
curl --header 'Authorization: Bearer <ADMIN token>' 'http://127.0.0.1:8087/api/zones/TESTTH/sensors/SOIL_MOISTURE/readings?from=2026-10-16T08:53:51.547Z&to=2026-10-16T09:53:51.547Z'
curl --header 'Authorization: Bearer <ADMIN token>' 'http://127.0.0.1:8087/api/overview?farmId=1'
curl --header 'Authorization: Bearer <ADMIN token>' 'http://127.0.0.1:8087/api/zones/zoneA/sensors/SOIL_MOISTURE/readings?from=2026-10-10T03:29:31.685292Z&to=2026-10-10T04:29:31.685292Z'
```

[TESTTH overview](iotlab-overview.json) contains:

```json
{
  "code": "TESTTH",
  "metrics": {
    "temperature": {"value":26.2,"recordedAt":"2026-10-16T09:48:52.767Z","source":"IOTLAB"},
    "humidity": {"value":90.4,"recordedAt":"2026-10-16T09:48:52.767Z","source":"IOTLAB"},
    "soilMoisture": {"value":44.1,"recordedAt":"2026-10-16T09:53:51.547Z","source":"IOTLAB"}
  },
  "observedCadenceSeconds":1056.423
}
```

This is an excerpt; the full file retains every original metric/status field. [TESTTH history](iotlab-readings.json) has four points, all source=IOTLAB, including reading ID 7447/value 44.1 at 09:53:51.547Z.

[MQTT zoneA overview](mqtt-overview.json) shows source=null on all three metrics and **no observedCadenceSeconds property**. [MQTT history](mqtt-readings.json) retains source=null on its points. The live database stores legacy MQTT provenance as null; literal source=MQTT was verified by unit tests without rewriting historical data.

[DB evidence](database-evidence.json), [automated reconciliation](reconciliation.json) confirm each returned metric/history source and value matches the stored row. TESTTH mapping cadences are 1015511, 1015511 and 1056423 milliseconds; MAX/1000 = **1056.423 seconds**, exactly the overview value. zoneA has no IoT Lab mappings. No cadence was calculated from its readings. Existing MQTT timestamps are old and remain NO_SIGNAL under the unchanged policy.

## Cleanup / limits

Synthetic test fixtures used TEST prefixes in the separate database; fixture schemas remaining=0. The test DB container was stopped. The operational probe disconnected its own MQTT client and closed the backend. Real data was preserved; no .env modification, commit or deployment.

Frontend rendering was not exercised. Live MQTT source="MQTT" was not available; the live null-source case and unit tests for explicit MQTT are verified. A zone with multiple cadence values displays the slowest stored mapping interval as documented above; it is display metadata, not an input to any status or alert calculation.
