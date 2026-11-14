# Provider verification — C0 evidence boundary

Read2026-11-14 via web browsing of official documentation only. No weather data
endpoint, real coordinates, account, API key or paid resource was called. Values
in examples are synthetic. Documentation facts below are separate from D01 choices.

| Source | Verified facts relevant to the proposal |
| --- | --- |
| [Forecast documentation](https://open-meteo.com/en/docs) | Forecast/current are model output. Current conditions are15-minute model data. Hourly precipitation is a preceding-hour sum; temperature/humidity/code are instantaneous. `precipitation` includes rain/showers/snow. Forecast supports hourly ranges, past_days and explicit timezone/epoch output. Returned coordinates describe a grid cell; generationtime_ms is processing duration. The documented ordinary JSON has no model issuance timestamp or immutable served revision. Absence in that documented shape is not proof no other API provides one. |
| [Historical weather](https://open-meteo.com/en/docs/historical-weather-api) | /v1/archive exposes model/reanalysis data. ERA5 is global hourly, available back to1940, with a documented five-day update delay. Choosing ERA5 avoids silently accepting a blended best-match dataset; it still is not a farm station reading. A delay statement is not an availability SLA, and provider correction/finality is not guaranteed here. |
| [Historical forecast](https://open-meteo.com/en/docs/historical-forecast-api) | Archived forecasts are a stitched hourly series from forecasts, documented from around2022; not a station-observation archive and not the full issuance/vintage archive. This endpoint is researched context, not an extra collector in D01. |
| [Single runs](https://open-meteo.com/en/docs/single-runs-api) | Dedicated individual-run access exists. Not selected by this proposal; no run-issued identity is invented for ordinary Forecast API captures. |
| [Terms](https://open-meteo.com/en/terms) | Free API is noncommercial, subject to attribution/license and request limits. Noncommercial eligibility must be established for the actual deployment before collector enablement; school/research context does not automatically classify every future use. |
| [Pricing](https://open-meteo.com/en/pricing) | Free advertised caps:600/min,5000/hour,10000/day,300000/month. Commercial use needs an appropriate subscription. New-module budget is deliberately lower and does not prove compliance for combined existing traffic or weighted billing. No purchase/access approval is granted here. |
| [Licence](https://open-meteo.com/en/licence) | Attribution policy reference retained. New responses carry Open-Meteo attribution URL; source-data acknowledgments must be reviewed for the selected actual deployment/plan before release. No legal/commercial compliance certification is made. |

## Proposed profiles (our design, not claims of provider guarantees)

1. FORECAST_V1: HTTPS api.open-meteo.com/v1/forecast, one location/request,
   current=temperature_2m,relative_humidity_2m,weather_code;
   hourly=temperature_2m,relative_humidity_2m,weather_code,precipitation;
   models=best_match, past_days=3, forecast_days=4, timezone=UTC,
   timeformat=unixtime, temperature_unit=celsius, precipitation_unit=mm.
   Split one new payload into FORECAST/CURRENT_MODEL/HISTORICAL_FORECAST captures
   by each variable's explicit time support and requestStartedAt, never by changing
   stored rows. Requested model policy is recorded, returned model stays null
   unless a validated field actually provides it. No assumption that best_match
   always resolves to the same physical model or grid.
2. ERA5_V1: HTTPS archive-api.open-meteo.com/v1/archive, models=era5, same hourly
   variables/units/UTC/unixtime, explicit start_date/end_date <=7 UTC days/chunk.
   Data kind REANALYSIS only; current block not required/consumed. Request end no
   later than now−6 complete days as a conservative schedule, not provider proof.
3. Adapter rejects absent/mismatched unit metadata, unequal array lengths,
   noninteger/out-of-order/duplicate epochs, unexpected intervals/variables,
   nonfinite numbers and negative precipitation. Explicit nulls are MISSING rows;
   not malformed zero. No error body is persisted/logged. Safe failure code only.
4. Provider-knownAt = unknown unless explicitly supplied; our fetchedAt/receipt
   cutoff describes system knowledge. Multiple requests may see corrected history;
   capture membership plus immutable value hashes preserve that change, including
   A→B→A. No final-stable reanalysis promise or forecast accuracy claim.

Unknown / release gate: actual payload from approved runtime, served model/grid
selection changes, immutable upstream revision, issuance, availability of all
selected variables at enrolled coordinates, exact correction/finality policy,
combined legacy quota, eligibility/attribution, actual network/DNS/TLS behavior.
Offline fixtures validate the adapter contract, not those live/provider facts.
No station data, agronomic calibration or measured on-farm rain is established.

Schema design references (documentation review, not PostgreSQL execution):
[PostgreSQL SELECT locking](https://www.postgresql.org/docs/current/sql-select.html)
describes SKIP LOCKED for queue-like consumers;
[numeric types](https://www.postgresql.org/docs/current/datatype-numeric.html)
distinguishes exact numeric from binary floating point;
[constraints](https://www.postgresql.org/docs/current/ddl-constraints.html)
supports composite uniqueness/foreign-key integrity. Supported actual PG version,
catalog and transaction-pool topology still require disposable/target evidence.
