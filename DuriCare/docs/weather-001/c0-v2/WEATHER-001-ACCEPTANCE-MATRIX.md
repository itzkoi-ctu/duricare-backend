# WEATHER-001 acceptance — C0-v2 proposal

All runtime rows below: **NOT RUN**. The matrix is an implementation/test contract,
not evidence that Java, PostgreSQL, startup, provider or AI behavior passed.
No application code is changed in C0. Unit fixtures use an injected clock/local
HTTP server; PG means fresh disposable PostgreSQL with explicit isolated targets,
synthetic roles/data, no production credentials or external service calls.

| ID | Package / behavioral oracle | Method after approval | Status |
| --- | --- | --- | --- |
| T01 | A/C: expired FORECAST never appears in either historical kind query | PG fixtures same target times, explicit kinds, advance clock | NOT RUN |
| T02 | A/E: CURRENT_MODEL/HISTORICAL_FORECAST/REANALYSIS never claim station/rain-gauge measurement | Adapter + serialized REST/tool/prompt fixtures, forbidden assertion checks | NOT RUN |
| T03 | A: null upstream issue time stays null; response processing time never becomes issuedAt; fetchedAt fixed on receipt | Local HTTP + clock and PG round-trip | NOT RUN |
| T04 | A/C: null precipitation remains MISSING;0 PRESENT contributes one covered hour and zero sum | Adapter + PG + aggregation fixtures | NOT RUN |
| T05 | A/C: UTC/units; archive logical1/7 days map to inclusive2/8-date envelope; precip from<t<=to, instants from<=t<to;24/168 final-hour rain slots, no synthetic boundary | Complete one/seven-day local HTTP fixtures, adjacent chunks and genuine missing/null to sample; PG normalized slots | NOT RUN |
| T06 | A/D: A→B→A revisions retained; a pre-knownAt receipt B committed after page1 cannot change stored selected IDs or any subsequent page | Two PG connections/barriers: receive B before knownAt, hold INSERT uncommitted, commit after snapshot/page1; assert original selected value/capture once | NOT RUN |
| T07 | A/B: replay same job/chunk/attempt/kind has one capture; changed payload conflicts; concurrent identical inserts converge | Two independent PG connections + barriers | NOT RUN |
| T08 | A/D: two poll slots retain distinct forecast captures and same target values independently; one-vintage query | PG and API fixtures | NOT RUN |
| T09 | A/D: exact scoped query; materialized pagination emits each logical slot once despite late commits; no open tx between requests | Two independent PG connections + API pages: B fetched11:59:59, commit12:00:02 after page1; assert ordered original IDs, repeat page stable, expiry/tamper/actor/filter/limit denial | NOT RUN |
| T10 | A/B: coordinate A→B→A gets three revisions; historical default current only, explicit older marked; no mixed total | PG real Farm updates, old/new writers | NOT RUN |
| T11 | A/B/D: null/NaN/infinite/out-of-range coordinates cannot enroll/fetch; job safe skip/failure, no HTTP | Service and PG fixtures, request counter0 | NOT RUN |
| T12 | B/D:365d read/31d query;90d ERA5 uses13 logical chunks and13 envelopes,2160 distinct rain hours including final hour;3d historical forecast unchanged | Local HTTP one/seven/adjacent/90d fixtures; verify12*7+6 logical days,103 requested date-days/2472 raw points,<=39 attempts; no acquisition/receipt purge | NOT RUN |
| T13 | C:24 complete slots with known total; exact-zero full coverage AVAILABLE, knownSum and total agree | Synthetic numeric fixtures plus PG query | NOT RUN |
| T14 | C:48 complete future slots from ceil hour; one capture, correct next48h boundaries | Clock + local HTTP capture + summary | NOT RUN |
| T15 | C/E: daily calendar two-day sum differs from hourly48h; legacy field unchanged, no legacy past-rain claims | Legacy/new response + prompt context regression | NOT RUN |
| T16 | C: absent/null/boundary hour => PARTIAL, total null, exact missing seconds; old valid value not borrowed over latest null | Unit and PG latest-revision selection | NOT RUN |
| T17 | C: UTC midnight and UTC+07 local date crossings use elapsed UTC seconds; no daily double count | Fixed clock fixtures | NOT RUN |
| T18 | C: DST spring/fall with explicit UTC epochs still24/48 elapsed hours, repeated/missing local labels irrelevant | America/New_York reference instants; no provider call | NOT RUN |
| T19 | A/C: straddling/uncompleted intervals not past; now advancing cannot relabel a stored forecast | Local HTTP + immutable PG kind + clock | NOT RUN |
| T20 | A: unequal arrays, invalid/out-of-order/duplicate epochs, nonfinite values, negative precipitation, oversize body fail safely | Local HTTP malformed fixture suite, no partial checkpoint | NOT RUN |
| T21 | B/F: all flags OFF no schedule/client/table probe; dependent flag true with history false fails startup | Minimal Spring contexts and request counters | NOT RUN |
| T22 | A/B: restart after data before checkpoint cannot happen (atomic tx); lost response replay stable; failed-job remaining bounds explicit | PG rollback/crash-boundary/restart fixtures | NOT RUN |
| T23 | B: two replicas compete; one active claim/fence;4 valid cluster slots;10/min and200/day reservations enforced | Independent PG workers + synchronized threads | NOT RUN |
| T24 | B: expired/replaced lease, overflow or old epoch cannot insert captures/advance checkpoint even after delayed HTTP | PG + latch-controlled HTTP, lost heartbeat | NOT RUN |
| T25 | A/B: Farm coordinate changes while HTTP waits => LOCATION_CHANGED, no rows/checkpoint from stale worker | PG Farm update + delayed fixture; include A→B→A | NOT RUN |
| T26 | B: connect/read timeout,429/502/503/504 max3 total;5/30s scheduling, Retry-After<=60; other4xx/schema terminal | Fake clock/local HTTP, exact request/attempt counts | NOT RUN |
| T27 | A/B: complete1/7-day/adjacent chunks advance logical checkpoint once; missing/null final required hour stays PARTIAL and cannot advance after3 bounded attempts; unused read-ahead missing is irrelevant | Local HTTP complete/missing boundary fixtures + PG checkpoint/rollback; actual supplied final value only, no preceding→following shift | NOT RUN |
| T28 | B/D:2 local threads,5 enrollments,10/farm50/cluster queued backfills; snapshots3000 entries/512KiB,5/actor20/farm100 cluster,24h fixed TTL; no unexpired eviction/truncation | Multi-worker PG/API parallel admission, cap/timeout/cleanup/restart tests; verify no primary read-only assumption | NOT RUN |
| T29 | B/F: waiting weather HTTP owns no DB tx, connection or session lock; unrelated query acquires one-connection pool | Local delayed HTTP + disposable PG/Hikari1; lease heartbeat separate | NOT RUN |
| T30 | B/F: new provider failure/stall does not block Overview via new collector; old bounded fallback semantics preserved | Existing overview/transport/pool regression + collector fixture | NOT RUN |
| T31 | D: OWNER reads own farm, evidence and old authorized revisions | Authenticated API + scoped repository fixture | NOT RUN |
| T32 | D: forged other farm/path/receipt/cursor rejected before weather data access | Multi-owner API with SQL/request counters | NOT RUN |
| T33 | D: ADMIN explicit target allowed, EXPERT denied, disabled/missing authentication retains existing behavior | Security API fixtures, no role expansion | NOT RUN |
| T34 | D/E: exact zone access then zone→farm; same farm zones share identity; cross-farm denied | Existing AuthorizedToolCallback and tool fixtures | NOT RUN |
| T35 | E: new typed evidence differentiates history/forecast/reanalysis, complete/partial/stale/unknown; Java numbers only | Fixture tool + scheduler/chat model stub, no real LLM | NOT RUN |
| T36 | D/E: missing weather/store OFF retains normal sensor/farm reads and explicit unknown weather; no fabricated zero | Overview + tool + assessment fixtures | NOT RUN |
| T37 | C/D: legacy JSON fields/types/values and calendar-day sum unchanged; cache timestamp/stale behavior preserved | Existing WeatherResponse/Overview/WeatherSnapshot serialization tests | NOT RUN |
| T38 | A/D/E: receipt freezes exact IDs/hashes in one MVCC selection; late commit B fetched before knownAt cannot change replay; independent of transient query-snapshot deletion; consumer link atomic after Gate B | Two PG connections + barriers and receipt/page fixtures; original selection/total retained, no duplicate logical slot; expire/cleanup snapshot then receipt replay; knowledge Gate A/B unchanged | NOT RUN |
| T39 | F: new artifact OFF before expansion starts without new tables; validate/init-never preserved, no automatic DDL | Disposable old schema + SQL statement capture + boot context | NOT RUN |
| T40 | F: expanded OFF/ON starts with correct guards; enabled wrong catalog/roles fail closed before work | Disposable PostgreSQL matrix, schema/table row/hash snapshots | NOT RUN |
| T41 | A/F: expand preserves existing values/IDs/counts, coordinate trigger works for old artifact; disable/image rollback retains data | Baseline and candidate artifacts on same disposable fixture, no real DB | NOT RUN |
| T42 | F: deterministic LF/CRLF/catalog/ACL;10-table catalog plus archive request dates and snapshot cleanup function pinned; runtime cannot update/evict snapshots or delete audit, expiry function removes<=10 expired only | Disposable catalog/role probes incl PUBLIC EXECUTE denied, wrong owner/search_path, unexpired rows and concurrent bounded cleanup; not AST substitution | NOT RUN |
| T43 | B/F: WeatherTransportTest, WeatherConcurrencyTest, OverviewWeatherPoolIntegrationTest including timeout/stale/slot cleanup still pass | Run actual existing test classes offline/disposable | NOT RUN |
| T44 | D/F: relevant overview/auth/scoped tool regressions and full offline backend suite; named skip reasons and source seal | Fresh focused then broad suite on unchanged final inputs | NOT RUN |

Required additions within these IDs: capture/membership composite-FK violation,
duplicate logical slot in one capture, concurrent enrollment/quota admission,
farm deletion audit access, exact numeric sum rounding policy, HMAC cursor tamper,
receipt request replay conflict, disabled flags during in-flight fetch and loss of
the control/heartbeat connection. Failures retain logs and target ownership proof;
do not reset budgets or replace source under a running suite then call it sealed.

Implementation sequence A→B→C→D→E→F; after each compile, focused behavioral tests,
actual diff and compatibility check. A blocked live-provider gate does not block
offline/disposable development after approval. Final readiness requires every
applicable row supported by new named test/run/XML, or explicit named remaining
gate; no claim of zero data loss/universal rollback based on unrun matrix rows.
