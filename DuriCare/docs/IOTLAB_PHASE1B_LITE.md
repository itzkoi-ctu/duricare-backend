# IoT Lab Phase 1B-lite

The real platform feed is a normal source for its mapped durian zone for **technical validation**, replacing the Wokwi simulator as test input. This does not establish agronomic validity of the remote measurements. No crop/profile model was introduced.

## Reading visibility

All ten source exclusions in SensorReadingRepository and the IOTLAB early return in HardAlertRuleEngine were removed. Overview, reading-history APIs, getSensorData, getMoistureTrend, backtests and scheduler evidence now consume the same zone readings regardless of provenance. Latest selection uses recordAt, then ID for equal timestamps; a later-inserted old backfill cannot replace a more recent measurement. Source/externalId remain the provenance and ingestion-idempotency key.

The mapping enabled flag controls whether subsequent observations feed that zone. Disabling a mapping stops ingestion; it does not remove or hide readings already saved. MQTT ingestion continues through its existing path. If both sources populate the same sensor, the latest timestamp determines its displayed value, and debounce considers both sources.

getSensorData retains temperature/humidity/soilMoisture values and adds temperatureRecordedAt, humidityRecordedAt and soilMoistureRecordedAt. Each timestamp belongs to its own measurement; station times are not joined or synchronized.

## Hard alerts

```text
IOTLAB_EVALUATE_ALERTS=false
IOTLAB_ALERT_MAX_AGE_MINUTES=60
ALERT_MIN_CONSECUTIVE_READINGS=1
```

When evaluate-alerts=true, a fully saved mapping window with no pending/error state evaluates only its newest successfully persisted observation through the existing HardAlertRuleEngine.check transaction. If a resumed window ends with an empty short segment, the evaluator reloads the saved reading at the mapping checkpoint. A duplicate-only window can evaluate that same saved observation again; the existing unresolved HARD alert dedup prevents another alert/notification. Recorded time, not insertion time, determines freshness; the 60-minute boundary is inclusive. Old, future, missing or remapped-to-another-zone readings are skipped. No alert runs in the per-row writer transaction, during partial/paginated windows, or for each history row.

One INFO decision line per completed mapping window reports evaluated, skipped old, skipped disabled, or the precise no-reading/future reason. Disabled mappings do not start windows. An alert-evaluation exception increments run errors and logs failed; already committed observations remain saved. The platform client, result parser, mapping model and execution/zone locking are unchanged.

N=1 keeps immediate existing alert behavior. N>1 queries the last N readings of the same sensor, ordered by recordAt and ID, and evaluates them chronologically. All must violate the applicable alert condition: temperature/humidity outside their configured range, soil all too dry or all too wet, or all implausible for SENSOR_FAULT. Plausibility and stage thresholds still come from ThresholdPolicy. A normal reading breaks the streak. Resolving existing alerts and resolving the opposing soil condition retain their existing immediate rules. N is validated from 1 to 1000. Alert counters are derived from persisted readings and survive restart without adding a separate debounce model.

Hard notifications go to the same Telegram chat as other NotificationSender messages. The existing configuration was confirmed by the user as a test chat for live verification. Historical saves alone do not trigger notifications.

## Cadence configuration review

Nominal measured cadence: station 22 = 16m55s (16.9167 min), station 23 = 17m36s (17.6 min). These feeds are independent.

| Setting | Before | After | Assessment |
|---|---:|---:|---|
| overview.stale-after-minutes | 60 | 60 | About 3.4–3.5 expected intervals; tolerates a few missed reports. |
| iotlab.freshness-warn-minutes | 120 | 120 | About 6.8–7.1 intervals; a lenient operational warning, not a guarantee that the current value is fresh. |
| moisture-trend.expected-interval-minutes | 60 | 17.6 | Hourly assumption overstated coverage for sparse platform data. Use the slower nominal station cadence as the common configured interval. |
| moisture-trend.min-coverage | 0.25 | 0.25 | Minimum quality gate is permissive: 41 usable points in a 48h window (164 expected at 17.6 min). Confidence thresholds and segment checks are unchanged. |
| moisture-trend.min-points | 6 | 6 | At the platform cadence, six adjacent points span about 85–88 minutes. The existing 6h min-span also applies, so six adjacent points alone cannot produce a forecast. |
| moisture-trend.min-span-hours | 6 | 6 | Requires roughly 22–23 regularly spaced points across six hours. |
| moisture-trend.max-reading-age-minutes | 120 | 120 | Same lenient age bound as pipeline freshness. |
| moisture-trend.max-gap-minutes | 360 | 360 | Existing lenient gap gate remains; investigate quality notes when interpreting forecasts. |

Only configuration changed for the analyzer, including the Java properties default; analyzer and backtest algorithms were not edited. Existing hourly synthetic tests explicitly configure 60 minutes. Healthy unsynchronized streams are evaluated independently; no requirement for matching timestamps was added. Local runtime config and observed gap distribution are captured in database-real-evidence.json. The setting is global: other feeds with a different cadence must set the existing env override appropriately. Missing mapped soil data remains insufficient, without a fabricated forecast.

## ADMIN zone name and Tree stage — documentation only

These requests were **not executed** during this task.

1. GET /api/zones/{zoneId} with an ADMIN bearer token. Preserve its farmId, code, area and soilType. Read GET /api/trees/{treeId} for the representative tree's variety and plantingDate; treeId comes from the zone response.
2. PUT /api/zones/{zoneId} with a complete ZoneRequest. Example name: `Sầu riêng — IoT Lab station 22/23 — kiểm thử kỹ thuật`. Preserve the existing code so MQTT/tool references continue working. Preserve variety too: the existing update assigns it even when omitted. Preserve plantingDate and other fields rather than accidentally clearing them.

```http
PUT /api/zones/{zoneId}
Authorization: Bearer <ADMIN token>
Content-Type: application/json

{
  "farmId": <existing farmId>,
  "code": "<existing code>",
  "name": "Sầu riêng — IoT Lab station 22/23 — kiểm thử kỹ thuật",
  "area": <existing area or null>,
  "soilType": "<existing soilType or null>",
  "variety": "<existing tree variety or null>",
  "plantingDate": "<existing YYYY-MM-DD or null>"
}
```

3. PATCH /api/trees/{treeId}/growth-stage with the stage chosen by the project owner for the technical scenario, e.g. `{"growthStage":"PHAT_TRIEN_TRAI"}`. Existing enum values: KIEN_THIET_CO_BAN, XIET_NUOC, RA_HOA, DAU_TRAI, PHAT_TRIEN_TRAI, TRUOC_THU_HOACH, CHIN_THU_HOACH. This uses existing endpoint authorization/scoping; no new endpoint or automatic stage inference was added.
4. GET the zone and tree again to verify the requested metadata. No source/crop/profile field is needed.

## Verification

See verification/iotlab-phase1b-lite/REPORT.md for the pre-edit exclusion list, file manifest/diff, named tests/full-suite totals, actual scheduled sync and Telegram results, overview, agent answer and independent DB comparison. Integration tests use only IOTLAB_TEST_DB_URL; the shared-dev guard from Phase 1A.1' remains in force.


