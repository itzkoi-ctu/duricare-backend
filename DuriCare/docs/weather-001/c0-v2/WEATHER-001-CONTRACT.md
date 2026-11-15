# WEATHER-001 — C0-v2 / D01–D08

**PROPOSED, awaiting HUMAN approval.** 2026-11-14 Asia/Bangkok.
Successor for independent review F1/F2; supersedes unapproved C0-v1 packet
`d85ac625a5540d4213be2a4718a5ee395d53cc864b5a5cee6aa1cd1ca6495ff9`.
The old packet/evidence remain unchanged. This revision does not start A–F.
Backend base `24ded99ad8418e057db190bee45b931d0bda2ef2`.
This packet authorizes no production action. Worktree provisioning was approved
separately; implementation A–F starts only after HUMAN approves this exact packet.
Normative companions: API-ADDENDUM.md, SCHEMA-PROPOSAL.sql, PROVIDER-SEMANTICS.md,
WEATHER-001-ACCEPTANCE-MATRIX.md, WEATHER-001-RELEASE-RUNBOOK.md, examples.json,
FIXTURE-MANIFEST.json and SHARED-TASK-RECORD.json. CONTRACT-MANIFEST.json pins
their bytes, listed synthetic fixtures and this file. Reports/source inventory
are review evidence, not additional normative decisions.

## Decisions requested

| ID | Proposed decision for approval |
| --- | --- |
| D01 | Open-Meteo JSON, existing HTTP stack/no new dependency. New capture request uses Forecast API current/hourly + past_days=3/forecast_days=4, requested model `best_match`; delayed archive uses `models=era5`. UTC/epoch time, Celsius/mm. No station-observation ingestion. Free/noncommercial eligibility and provider access remain separate operator enablement gates; no real API calls in this task. |
| D02 | Four immutable kinds: CURRENT_MODEL, FORECAST, HISTORICAL_FORECAST, REANALYSIS. A forecast never changes kind as time passes. New past-day responses are explicitly archived-model estimates, never measured rain. fetchedAt is receipt time; issuedAt/model run/served model remain null when unprovided. |
| D03 | Farm ID + **DB-maintained monotonic coordinate revision** + copied coordinates, normalized coordinate hash and UTC request timezone. An additive Farm revision column/trigger fences A→B→A and old writers too. No new Farm timezone field. Provider-returned grid location is distinct metadata. Zone inherits its farm's weather; no fictitious zone station identity. |
| D04 | Ten weather tables and one additive Farm column/trigger as proposed SQL. Immutable captures/value revisions preserve vintages/corrections. Same attempt event is idempotent. New bounded wx_query_snapshot freezes paginated selections, expires24h; only expired transient query snapshots may be deleted by the restricted cleanup function. Weather acquisitions/audit/evidence remain retained without automatic purge. Query bound365d, backfill90d maximum (historical forecast3d). |
| D05 | History/collector/backfill/AI evidence all OFF by default. Durable short-transaction claims/leases/fencing, no session locks or DB connection across HTTP. Hourly capture, daily ERA5 reconciliation, max5 enrolled farms, bounded backfill and request budgets as below. No collection triggered by public GET/Overview/tool. |
| D06 | Existing REST WeatherResponse and legacy WeatherSnapshot values unchanged. New bounded APIs, ADMIN backfills and one existing-registry getWeatherEvidence tool. First paged history/forecast GET persists a bounded transient selection; subsequent pages are DB reads. No GET/provider fetch or business-data edit. Typed evidence is the rainfall-window source when enabled; legacy is a calendar-day projection. No FE/irrigation algorithm changes. |
| D07 | New hourly precipitation is a water-equivalent **total precipitation** variable, not a rain gauge. Exact UTC windows, no prorating missing/boundary hours; AVAILABLE/PARTIAL/STALE/UNAVAILABLE with total=null unless AVAILABLE. Defaults use latest completed hour for24h history and next complete hour for48h forecast, report those boundaries. Explicit unaligned requests remain exact and normally PARTIAL. |
| D08 | Expand → deterministic catalog/data validation → separately enable. JDBC-only weather persistence, no new JPA entities; OFF before expansion must start without weather-table reads. Keep Hibernate validate/SQL-init never and existing guards. Old image compatibility, LF/CRLF and privilege/catalog-drift tests are required before readiness claims. No real migration, deploy, commit/push or activation. |

## Data semantics and location fencing

- Hourly `precipitation` labelled at epoch t represents [t−3600s,t); temperature,
  humidity and weather code are instant samples at t. Current points retain
  current.time; no invented hourly averaging. Only precipitation is summed.
- For a day-aligned archive logical chunk [from,to),1..7 completed UTC days,
  send start_date=UTC date(from), end_date=UTC date(to), both inclusive upstream.
  The upstream envelope is [from,to+1d):2..8 dates,48..192 hourly timestamps,
  <=768 four-variable slots. Keep precipitation only when from<t<=to; keep
  instant samples only when from<=t<to. Extra envelope samples are discarded,
  never checkpointed into an adjacent chunk. Thus the final rain hour ends at to.
  Logical completeness is checked after filtering, not against the unused envelope.
  Missing/null required boundary stays PARTIAL; never synthesize or shift it.
  HISTORICAL_FORECAST uses its existing past3/future4 envelope, which already
  includes the to=today00Z sample; apply the same time-support filter to backfills.
- Forecast ingestion stores only intervals whose start >= requestStartedAt (or
  future instant points). Completed past intervals returned by a **new** request
  are HISTORICAL_FORECAST. Intervals straddling requestStartedAt are omitted with
  explicit coverage gaps. ERA5 past intervals are REANALYSIS. No conversion of
  an existing FORECAST row into either history kind, including during backfill.
- Each dataset has a versioned adapter identity, requested_model and nullable
  returned_model/provider_issued_at. `best_match` is a requested selection policy,
  not proof of the actual served model. Source kind/model basis travels with
  every query value, total and receipt. Provider revisions are not guessed.
- Capture stores requestStartedAt, fetchedAt, UTC bounds, requested coordinates,
  returned grid coordinates/elevation/timezone/offset when supplied, schema version,
  allowlisted request hash, normalized content hash and raw-body SHA256. Do not
  persist raw provider bodies, URLs with coordinates, credentials or API keys.
  Archive capture bounds are logical [from,to); separately store explicit upstream
  request_start_date/request_end_date_inclusive and include both in the request
  hash. These request dates are null for relative Forecast profile parameters,
  whose requested past_days/forecast_days remain fixed in the adapter profile.
- Value revisions are immutable and content-deduplicated per location/kind/dataset/
  variable/time support. A later capture may point to existing content (A→B→A),
  preserving **when each version was seen** through capture membership. Query
  selection uses capture receipt order, not MAX(value) or a presumed model issue.
  Same job/chunk/attempt/kind is one immutable event; replay is idempotent. A
  bounded retry may create a distinct capture, including after a PARTIAL result.
  No second capture for one attempt can replace its original payload/hash.
- Schema expansion adds `farm.weather_location_revision` default1, increments on
  every actual latitude/longitude change, rejects arbitrary revision updates and
  overflow. Weather location versions snapshot that revision. No historic location
  path is invented for pre-expansion data; revision1 means the expansion snapshot.
  Coordinate fingerprint uses versioned bytes: UTF-8 farmId/revision/UTC prefix,
  then big-endian IEEE754 latitude/longitude, normalize negative zero to zero;
  reject nonfinite/invalid ranges. No arbitrary decimal rounding or geocoding.
- Capture commit locks/reads the existing Farm row and verifies current revision,
  exact coordinates and active lease fence in the same short transaction. Farm
  edits and commits serialize on that row. A stale worker cannot write/checkpoint
  after location change, including A→B→A. Never take that lock during HTTP.
- New weather rows retain farm ID without a FK to Farm: preserve existing Farm
  deletion behavior and retain weather audit. No writes/ordinary reads after Farm
  deletion; service joins a current authorized Farm. IDs are not reassigned to a
  different farm. New weather tables use composite FKs internally. A new coordinate
  revision starts unenrolled; an ADMIN must explicitly enroll it again. Old jobs
  fail LOCATION_CHANGED without automatically reenrolling the new location.
- Defaults query only current location revision. Explicit older revisions require
  the same current farm access and return `currentLocation=false`; never aggregate
  revisions together. Historic estimates for new coordinates describe that place,
  not proof that the physical farm occupied it at that earlier time.

## Collection and backfill bounds

- Proposed env: WEATHER_HISTORY_ENABLED, WEATHER_COLLECTOR_ENABLED,
  WEATHER_BACKFILL_ENABLED, WEATHER_AI_EVIDENCE_ENABLED, all false by default.
  Collector/backfill/AI true requires history true; contradictory configuration
  fails startup before scheduling. No new weather requirement while all OFF.
  Collector controls POLL/RECONCILE jobs; backfill controls manual enqueue and
  BACKFILL execution. History alone allows DB reads/receipts, never provider I/O.
  Every replica must use the approved flags; local OFF is not a cluster-wide kill
  switch. Job cancellation uses DB state/version fencing across replicas.
- Explicit ADMIN farm enrollment after enablement; at most5 active farms. Forecast
  tick hourly, past3/calendar UTC days + future4 days (window filtering above);
  one eligible job per farm/location/dataset/scheduled UTC slot. Daily ERA5 job
  reconciles [startOfTodayUTC−30d,startOfTodayUTC−6d), in <=7-day chunks. Provider
  delay is not a guarantee; gaps stay missing. No automatic initial backfill.
- ADMIN backfill: required Idempotency-Key UUID, dataset explicitly chosen, max90
  completed days/request, <=7-day chunks, <=13 chunks, <=10 queued requests/farm,
  <=50 cluster queued requests. Reject over-bound work; do not truncate silently.
  HISTORICAL_FORECAST backfill is limited to the last3 completed UTC days through
  the same Forecast profile (past_days=3); no90d promise for that endpoint/profile.
  ERA5 supports the90d maximum and exclusive end <= startOfTodayUTC−6d.
  Failed jobs retain checkpoints;
  resumption is an explicit new bounded request for remaining intervals, not an
  automatic reset/refund of attempts in the failed job.
  Ninety ERA5 days remain13 logical chunks (12*7d+6d),13 upstream calls without
  retries,2472 raw timestamps/9888 variable slots total including read-ahead.
  At most39 calls with3 attempts/chunk, still within10/min200/day admission,
  <=2MiB/body,1000 timestamps/5000 slots per response. No extra boundary-only
  request, fourteenth chunk or per-HTTP-attempt refund is permitted.
- Existing timeout fix is preserved: connect3s/read5s; no hard total deadline
  claim for DNS/trickled bodies. New workers max2 synchronous threads/replica,
  zero unbounded queue, streaming body cap2MiB, <=1000 time points/response and
  <=5000 sample slots. No new dependencies or TLS/network-family overrides.
- Four durable worker-slot rows limit **valid leased writers**, not a claim that
  expired workers' physical network calls disappear. Lease90s, heartbeat15s in
  independent short transactions; monotonically increasing fence token. Local
  concurrency remains2 even after a network stall. Lost-lease work is discarded.
- Claim via row locks/SKIP LOCKED then commit; HTTP and backoff outside transaction.
  Retry connect/read/429/502/503/504 or valid PARTIAL missing logical slots,
  max3 attempts total per chunk, delays5s then30s.
  Honor Retry-After up to60s by scheduling next_attempt_at, releasing worker slot.
  Invalid schema/units/timestamps/4xx other than429 are terminal. No hidden retry.
- Durable request reservations cap new WEATHER-001 traffic at10/minute,200/UTC day
  across replicas, including retry/backfill attempts; never refund failed calls.
  These budgets do not measure existing legacy WeatherService traffic; operator
  must assess the combined provider quota before enabling any collector.
- Run records expose queued/running/succeeded/partial/failed/cancelled, attempt
  count, safe error code, lease/fence, requested bounds, capture/row counts and
  checkpoint. A chunk capture/membership and successful checkpoint commit atomically.
  Missing expected values produce PARTIAL and no chunk advancement; retries are
  bounded; exhaustion leaves a resumable failed job without false completion.
  Cancellation/disable drain and lease expiry stop future commits, not DB history.

## Aggregation and consumer policy

- Hour-aligned defaults: history end=floor(now UTC hour), previous24h/72h;
  forecast start=ceil(now UTC hour), next48h. Explicit asOf Instant is not silently
  rounded. Response includes requestedAsOf, effective window and alignment note.
- Only fully contained nonoverlapping one-hour precipitation slots count. An
  unaligned boundary is an uncovered duration; no interpolation/proration. UTC
  elapsed seconds define24h/48h, never local calendar dates (including DST).
  Parse numbers as BigDecimal, persist PostgreSQL numeric, sum without binary
  float rounding or intermediate display rounding. Canonical hashes strip decimal
  trailing zeros and normalize zero. API numbers carry exact decimal sum; a future
  UI may format it but must not change stored/audited results. Reject nonfinite
  values and numeric tokens over64 characters rather than silently rounding;
  require normalized scale<=12, precision<=32 and absolute value<10^12 before
  canonicalization (reject extreme exponents). Weather codes are integers0..99.
- History requires completed intervals end<=query-now and a historical kind.
  API chooses HISTORICAL_FORECAST or REANALYSIS explicitly; **no automatic blend,
  source priority or switch to expired FORECAST**. Reanalysis recent24h normally
  unavailable because of delay. As-known queries use a separate `knownAt` receipt
  cutoff; fetches after that time cannot retroactively become earlier evidence.
- History per-slot selection: latest accepted capture with fetchedAt<=knownAt;
  ties use capture UUID lexical order, documented deterministic tie break. A later
  explicit missing value stays missing instead of borrowing an older valid value.
  Forecast uses one latest capture at/before knownAt for the requested window;
  never patch together several forecast vintages to fabricate full coverage.
- fetchedAt is HTTP receipt time, not commit time. knownAt filters receipt age;
  it cannot freeze transaction visibility. For paged history/forecast results,
  first request materializes the complete bounded ordered selection in new
  wx_query_snapshot using one MVCC selection statement in a short READ COMMITTED
  transaction. Commit that immutable selection before emitting page1; page1 and
  later pages use stored IDs/ordinals, never re-run latest-under-knownAt selection.
  A received-before-knownAt capture committed later cannot enter existing pages.
  No open transaction, exported MVCC snapshot or connection survives a request.
  API-ADDENDUM specifies quotas, expiry, identity scoping, cleanup and errors.
  A new first request may see a different selection with the same knownAt; only
  its persisted snapshot/receipt identifies exactly what was visible/selected.
- Freshness: current<=20min, forecast<=2h, recent archived forecast<=6h since fetch;
  ERA5 last successful reconciliation<=7d. Freshness describes our receipt age,
  not observational truth or provider issue time. No UI claim of automatic update.
  Evaluate receipt age at knownAt (default query server-now), preserve that value
  in receipts so audit replay does not mutate its original freshness judgment.
  knownAt cannot be later than server-now. Freshness across several historical
  captures uses the oldest selected fetchedAt; one stale slot makes a full total
  STALE. Default current knownAt does not imply that old history stays fresh forever.
- `coverage`: expectedSeconds, coveredSeconds, missing interval list, valid slot
  count; `knownSumMm` may be0 or partial, null when there are no valid slots.
  `totalMm` only when full + fresh.
  States: UNAVAILABLE no valid slots; PARTIAL incomplete; STALE full but too old;
  AVAILABLE full and fresh. Missing/null !=0. Stale/partial cannot drive a claimed
  full-window amount. Query generatedAt never changes source fetchedAt/issuedAt.
- Persist immutable weather evidence receipt before a new AI result is emitted:
  farm/location, exact filters/window/knownAt, chosen captures/value IDs/hashes,
  computed numbers, coverage, freshness, algorithm `WX-SUM-1`. Query receipts are
  bounded<=256KiB; failure returns weather unavailable, never unaudited evidence.
  Ordinary paged GETs do not create receipts; AI and explicit evidence POST do.
  Paged GETs create transient query selections, separate from evidence receipts.
  Receipt selection is likewise materialized from one MVCC statement and frozen
  with exact IDs/hashes in its creation transaction. Replays never reselect, even
  after late commits or query-snapshot expiry/deletion; no FK to ephemeral rows.
  An append-only evidence-use table links receipt IDs to a saved alert/message
  in that consumer's save transaction, after existing provenance checks. It records
  PROVIDED_TO_MODEL, not proof of the model's internal reasoning. No change to
  knowledge_evidence shape, Knowledge Gate A/B decisions or existing DTO fields.
- Keep a single registry. With WEATHER_AI_EVIDENCE_ENABLED, chat exposes new tool
  and scheduler adds its structured evidence; old getWeather fields remain wire-
  compatible but prompts/tool descriptions mark them legacy two-calendar-day
  forecasts. No old field can support a past-rain conclusion. Weather evidence
  does not alter Knowledge Gate A/B, threshold/irrigation/actuation algorithms.
- All A–F runtime tests remain NOT RUN at C0. Approval covers this proposal and
  local/disposable implementation only; deployment/provider/migration remain
  separate exact-target approval gates. No station-data capability is approved.
