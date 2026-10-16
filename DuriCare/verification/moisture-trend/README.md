# Moisture trend — deterministic correctness verification

This folder contains synthetic correctness evidence, **not evidence of field prediction accuracy**.
The verification server runs locally against the existing PostgreSQL/Qdrant/cloud LLM services.
No deployment to the production VPS is performed by this change.

## Calculation and limits

- Java owns the calculation. `MoistureTrendAnalyzer` takes immutable readings, stage and canonical
  `ThresholdPolicy` limits, and an injected `Clock`. Unit tests fix the clock at `2026-10-07T00:00:00Z`.
- The live service reads the same lowest-id representative tree as overview/getZoneProfile.
- Windows are inclusive `[asOf - windowHours, asOf]`; future observations never enter the fit.
- Sort by timestamp; duplicate identical points count once; conflicting timestamps are discarded.
- Values outside 0–100 or non-finite values are excluded. Points jumping more than `spike-points`
  from the last accepted value are excluded. A legitimate very large watering step can therefore
  be indistinguishable from a fault: the analyzer flags it and refuses a forecast if the latest
  observation was excluded. It does not claim to identify the physical cause.
- A positive rise >=5 points from an accepted point within two hours identifies a possible wetting
  event. Fit starts at the latest rise endpoint; a descending point after a jump is not a new event.
  Consecutive detected rising endpoints form one event. No rain-vs-irrigation attribution is made.
- OLS uses actual elapsed hours. Slope units are **percentage points/hour**, R² is clipped to [0,1].
  A non-stuck constant series has R²=1 by convention, state NOT_DRYING and no crossing forecast.
- The full-window coverage is unique accepted points / `(floor(window / expected interval)+1)`,
  capped at 1. Segment coverage uses segment duration. Coverage is a count-based indicator, not
  a guarantee of uniform sampling; max gap is reported and independently gated for the fitted segment.
- Stuck means >=8 exactly identical consecutive accepted values in the fitted segment.
- INSUFFICIENT_DATA: unknown target/stage, invalid latest point, age>120m, stuck, fewer than 6
  fit points, span<6h, either coverage<.25, fitted segment gap>360m, or R²<.6.
  Slope, R², hoursToLower and projectedAt are null. Actual current/target/quality values remain visible.
- HIGH: R²>=.9, span>=24h, both coverages>=.8, no exclusions/duplicates. MEDIUM: R²>=.75,
  span>=12h, both coverages>=.5, spikes<=5% and no invalid/conflicting values. Otherwise LOW
  if all minimum gates pass. These labels are explicit quality rules, **not calibrated probabilities**.
- `hoursToLower = (currentValue - targetMin) / abs(slopePerHour)` starts at **currentReadingAt**.
  `projectedAt = currentReadingAt + hoursToLower`. It is NOT silently rebased to the request time.
- Prediction assumes the current stage and drying rate continue with no new rain/watering.
  ALREADY_BELOW and NOT_DRYING have no future crossing time. Near-zero slopes (>=-1e-9) are
  treated as not drying to avoid unstable numerical division.

## Configuration

`application.yml` documents all `moisture-trend.*` properties. Their environment forms start
`MOISTURE_TREND_`: WINDOW_HOURS (48), EXPECTED_INTERVAL_MINUTES (60), MIN_POINTS (6),
MIN_SPAN_HOURS (6), MIN_R2 (.6), MIN_COVERAGE (.25), STUCK_CONSECUTIVE (8), SPIKE_POINTS (20),
EVENT_RISE_POINTS (5), EVENT_WINDOW_HOURS (2), MAX_READING_AGE_MINUTES (120), MAX_GAP_MINUTES (360).
**Set the expected interval to the real field reporting cadence before interpreting coverage.**

`AGENTIC_ALERT_HORIZON_HOURS` defaults to 24. Scheduler evidence contains the real trend object;
DRYING under the horizon permits (does not force) a pre-emptive assessment. If an alert is saved,
a Java-generated forecast summary preserves the computed numbers and confidence in its message.
The existing dedup, system-farm authorization, model provenance and shared provider flow remain.

## API / authorization

```sh
curl -H "Authorization: Bearer $ACCESS_TOKEN" \
  "$BASE/api/zones/$ZONE/analytics/moisture-trend?windowHours=48"

curl -X POST -H "Authorization: Bearer $ACCESS_TOKEN" -H 'Content-Type: application/json' \
  "$BASE/api/agent/ask" \
  -d '{"question":"Khi nào zone TEST-DRY-20261007 cần tưới?","zoneCode":"TEST-DRY-20261007"}'

# ADMIN only. Supply real ISO timestamps in the past.
curl -X POST -H "Authorization: Bearer $ACCESS_TOKEN" -H 'Content-Type: application/json' \
  "$BASE/api/admin/analytics/backtest" \
  -d '{"zoneCode":"TEST-DRY-20261007","from":"2026-10-05T17:36:26Z","to":"2026-10-06T17:36:26Z","stepHours":6}'
```

Window 1–168h; backtest <=90 days, <=1000 steps, step 0.25–168h. Queries cap at 50,001
rows and reject >50,000 rather than silently truncate. GET/service enforce `assertZoneAccess`.
Tool callback uses the existing Spring AI 2.0.1 `ToolCallbacks` / `AuthorizedToolCallback`
with trusted ToolContext and recorder; tools never accept an authorization bypass argument.
Recorder stores name, zoneCode, optional windowHours, OK/DENIED/EMPTY; no sensor payloads.

Backtest MAE uses the first accepted future observation <=lower within `to`, so it is an
observation-time upper bound rather than a continuous ground-truth crossing. Missing crossings
are censored (excluded from MAE, explicitly counted). `coverage` is predictions/steps;
`evaluationCoverage` is evaluated/predictions. Current stage is used throughout because stage
history is unavailable. Later watering/rain can invalidate the assumed trajectory and remains
part of the measured error. The response includes these limitations and the synthetic-data warning.

## Reproducible fixture

[MoistureFixture.java](MoistureFixture.java) contains the exact parameterized SQL/seed and cleanup.
It is a manually invoked utility, not an application startup runner. Credentials come from environment.
`seed` refuses an existing fixture farm. It creates a TEST farm, two TEST zones, representative
trees at PHAT_TRIEN_TRAI (60–80%), one soil sensor each, and one random-password TEST admin.
The dry series has 193 quarter-hour points over 48h, values 90 →66, slope -.5. The sparse series
has only 2 points. Cleanup deletes those exact fixtures and their conversations/tokens in one transaction.

```powershell
# Use existing Maven dependency classpath; never put credentials in command history.
java -cp $dependencyClasspath verification/moisture-trend/MoistureFixture.java seed
# Run authenticated GET and ask against the verification server, then always clean up:
java -cp $dependencyClasspath verification/moisture-trend/MoistureFixture.java cleanup
```

Evidence JSON files contain full HTTP responses without credentials. The 48h window moves while
the live verification runs, so pointsUsed may be below 193; rate and projection origin stay exact.
Unit tests use a fixed Clock; HTTP runs use the normal injected UTC system clock.

Build/test command: `mvn -o -B "-Dtest=!DuriCareApplicationTests" verify`.
The application context smoke test requires external environment and is excluded from that command;
the live verification starts the full application against real services separately. Conditional live
diagnostic tests are reported as skipped, not counted as passes. `tests.txt` lists actual test names
and results from Surefire. `tool-log.txt` contains only selected audit/provider lines.
