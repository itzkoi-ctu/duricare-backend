# WEATHER-001 source inspection — review evidence

2026-11-14, read-only immutable source. Backend/main and chosen task baseline
24ded99ad8418e057db190bee45b931d0bda2ef2; frontend/main
2b0ed8e7b55595b614e1f1b8c9dca8accb7de5fb. Docs observed main
69a5db9bcf0e7e284387b12b1e3afd58a560222b is not contract approval.
Full paths and raw hashes for32 inspected/exported source inputs are in the
verification directory SOURCE-INSPECTION.json. Relevant implementations and test
cases were read; exporting a file does not mean executing its tests.

Backend paths below start DuriCare/src/main/java/ctu/project/DuriCare/.
Frontend paths start src/. No existing source/FE/docs checkout was edited.

| Consumer / source path | Current fields and meaning | Proposed change / compatibility |
| --- | --- | --- |
| device/service/WeatherService.java → device/dto/WeatherResponse.java | Forecast current model values, daily precipitation sum of first2 days into expectedRainMm48h; provider timezone auto. Nullable response; partial daily numeric behavior. Cache receipt fetchedAt, not model issuance. No persisted history/hourly provenance | Retain exact old calculation/DTO. New independent hourly adapter/store/summary, explicit source/time/coverage; no station claim |
| device/service/OverviewService.java + OverviewDatabaseReader.java → OverviewResponse.java | Own-farm resolution, immutable location snapshot from short DB read. NEVER/active-transaction guard, unused OSIV unbinding/rebind, reject connected session before HTTP. No DB connection held during weather wait | Preserve entire pool fix and legacy optional weather; no new collector dependency/HTTP/history write in Overview |
| WeatherService transport/cache/concurrency | Explicit connect3s/read5s SimpleClientHttpRequestFactory;10min TTL; per-farm coalescing,2s follower wait,8 in-flight slots per instance; stale timestamp preserved, location-bound cache | Keep these existing limits/behavior. New worker has own bounded local2/leased cluster4 controls; no total-duration DNS/trickle guarantee |
| agent/tool/WeatherTool.java → WeatherSnapshot.java | Exact zone authorization → Farm location → existing getForFarm. currentTemperature/rainExpectedNext48h/totalRainfallMm from legacy current/calendar forecast, no past rainfall evidence | New separate typed getWeatherEvidence in same registry; old record fields/types/values unchanged, legacy meaning documented |
| agent/config/DuriCareToolRegistry.java / AuthorizedToolCallback boundary | One shared authorized callback set across entry points; CurrentUserContext checks zone/farm, denies EXPERT operational tools | Extend this registry only when AI flag enabled; retain per-call exact zone checks, no bypass farm/model/URL inputs |
| agent/service/AssessmentEvidenceService.java | Scheduler context includes getWeather alongside sensors, care/trend/knowledge. Not a stored weather-evidence receipt today | Add new receipt and consumer-use link in existing save path; no replacement of knowledge_evidence/Gate A/B/deterministic thresholds |
| agent/config/AgentSystemPrompt.java + agent/conversation/ToolInvocationRecorder.java | Existing prompt recommends getWeather for forecast/irrigation questions; recorder checks three legacy field names for unavailable output | Separate legacy calendar projection from new typed history/forecast; safe unavailable interpretation, no inferred measurements/LLM sums. Preserve raw-readings-only tool behavior |
| device/entity/Farm.java + FarmRequest/FarmResponse + FarmService.java | Long ID, nullable Double coords, no timezone/revision; create/update save coordinates; delete existing cascade behavior | Add DB-maintained revision for every coordinate change, JDBC read only; no Farm DTO field/type change, no new weather FK blocking deletion. New revision explicit reenrollment |
| auth/CurrentUserContext.java | assertFarmAccess ADMIN or own OWNER; EXPERT denied; Overview owner ignores requested farm; zone lookup establishes farm | New farm-path APIs assert exact access, never reuse Overview caller-input substitution as permission; scoped receipt predicate and signed cursor |
| src/main/resources/application.yml and schema-generation guard classes | ddl-auto validate, SQL init never; SourceSchemaGenerationSafety rejects DDL actions; PublicationSchemaGenerationSafety also enforces init never | JDBC-only weather so OFF does not validate nonexistent weather entities. Enabled weather catalog/privilege guard additive; no bypass of existing guards |
| FE components/WeatherCard.tsx + ForecastPanel.tsx | expectedRainMm48h displayed as48h rain; current label suggests field/live weather. ForecastPanel also projects illustrative daily percentages rather than fetching a new hourly history API | No FE edit. Name/label/semantic gaps remain explicit FE follow-up; publish new examples for separate Antigravity task after approval |
| FE types/overview.ts + api/overview.ts + layout/Shell.tsx | Existing WeatherOverview numeric shape and Overview consumption | Old responses unchanged; no new required FE field or endpoint migration |

Inspected existing test source: WeatherTransportTest, WeatherConcurrencyTest,
OverviewWeatherPoolIntegrationTest. They specify stage timeouts, stale-cache/coalescing
and database-pool release behavior, but are **NOT RERUN** in C0. No claim of current
runtime health, deployed image, provider payload availability or PostgreSQL catalog
equivalence follows from this source review. C0 validation is document/fixture
consistency only. Migration/generator/catalog and behavior tests await approval.

Shared context: approved packet3903e3a3adc3e5a7dd74583012bdda32c618b995,18 local file
hashes verified, plus ARCHITECTURE.md fetched at that exact commit through GitHub
MCP. Required project/status/architecture/database/API/backend/IoT/workflow/GitHub/
thesis records read. Historical status/roles in those docs are not substituted for
current source. New WEATHER-001 API/schema is unapproved until exact C0 acceptance.

Final MCP recheck: backend/docs unchanged. Frontend main advanced to
dcc2d94a0d097cf56e9d6cd829d7cd4ad5491198. Re-read the five inspected weather files
through MCP at that exact SHA; each matches the earlier exported bytes and its
Git blob SHA. REMOTE-DRIFT.json records the comparison. This is a weather-consumer
scope check, not a whole-frontend no-change claim. Chosen baselines retained.


## C0-v2 amendment scope

2026-11-14: fresh MCP observations unchanged from final C0-v1 observations. No new application source, API implementation, configuration or SQL resource edited. Prior533 src/pom/instruction hashes and original15-file C0-v1 candidate verified before amendment. F1/F2 are contract defects; revised fixtures/model checks are not Java/PostgreSQL acceptance. New proposal adds upstream read-ahead geometry and one transient query snapshot table/cleanup function. Detailed mappings/bounds are normative in c0-v2; c0-v1 remains superseded and unapproved.
