# CARE-AI-WEATHER-ANCHOR-001

R4 proposal ca20be04-f492-4238-8a9a-9efe65f9b637 failed CCPA_STALE_CONTEXT after
one returned embedding and one returned completion. The worker sampled its clock
twice: saved weatherAsOf and initial snapshot requestedAsOf differed by 51,040 ns.
Weather hash retains requestedAsOf/window/coverage. Rechecking at the saved anchor
therefore rejected unchanged forecast data. The old fixed-clock / unavailable
weather fixture masked this integration error.

Capture one Instant and reuse it for the saved anchor and first weather snapshot.
Final validation and adoption keep their existing anchor/hash/eligibility checks.
No hash fields are removed, time rounded, changed-weather checks bypassed or model
calls retried. API, schema, env, dependencies, cost and authorization stay unchanged.

New PostgreSQL worker regressions use an advancing clock with shared ticks across
timezones and real WeatherPlanner/WeatherAggregator summaries at the supplied
anchor: unchanged data validates, changed forecast is rejected, unavailable weather
is stable. All cases use a synthetic model/retrieval port and no live provider.
The baseline reproduction and final results are retained in the review report.

This is a technical correctness fix. It does not establish agronomic correctness,
new real-pilot acceptance, adoption, activation, fertilizer doses or irrigation.
Flags stay OFF; no migration or deployment is performed by this change.
