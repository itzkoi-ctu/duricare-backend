# MQTT-SOIL-001 — C0-v1 proposed contract

Date: 2026-12-05, Asia/Bangkok. Owner CODEX_BE. Status PROPOSED, NOT APPROVED.
This packet authorizes no implementation, schema execution, credentials change or runtime action.
Normative precedence: this contract → API-DTO-DELTA → SQL structure/requirements → sequence → fixtures/matrix.
Any contradiction blocks implementation pending correction/reseal. Decisions D01–D08 are a single review unit.

## D01 — Optional chemistry, existing transport

Current: listener binds three metrics; SensorType/IoTLab/Soil Profile already support five chemistry types.
Propose optional `soil_ph`, `soil_ec`, `soil_n`, `soil_p`, `soil_k` in the existing JSON object.
Keep zone, three old keys, timestamp, topic grammar, broker, credentials and ACLs unchanged.
Missing/null never creates a reading; no auto-Zone/Sensor creation. Numeric zero is a value.
No device/node MQTT acquisition, new signature, irrigation control, nutrient prescription or source priority.
`externalId` remains explicitly supplied by ADMIN for every stream, including topic streams; no automatic ID generation.
It is a registry identity, not a selector read from this MQTT payload and not an event deduplication ID.

Compatibility has four boundaries: old payload remains usable; extended chemistry routing is newly gated;
old persistence/fallback remains for the three old metrics; consumers gain additive provenance labels.
Pinned baseline uses a private Jackson 3.1.4 mapper. Static dependency/bytecode inspection finds
FAIL_ON_UNKNOWN_PROPERTIES=false: extra chemistry/unit keys are ignored by that baseline, not persisted.
This is version-specific static evidence, NOT an old-image runtime result or promise for arbitrary older images.
The old backend may accept the three old values while silently discarding chemistry. Firmware must wait for readiness.

Reason: reuse the real ingestion lane rather than invent an IoTLab mapping or different broker.
Not chosen: a new topic hierarchy or a node-authentication protocol; neither is needed and both change trust semantics.
Impact: payload/firmware and additive discovery/consumer API; schema in D05; FE handoff in D06.
Verify MS01–MS04, MS21, MS44, MS73. HUMAN must approve this bounded compatibility, including no event deduplication.

## D02 — Values, explicit units, bounded parse, partial commits

New values must be JSON number tokens, finite after Double conversion and absolute value ≤1,000,000,000.
No boolean, numeric string, array/object, NaN/Infinity/nonstandard number, overflow or implicit conversion.
An underflowing nonzero token which becomes Double zero is rejected; exact mathematical zero and -0 are accepted as zero.
Technical magnitude cap prevents unbounded values; it is NOT a nutrient/agronomic threshold.
Finite in-cap values outside ThresholdPolicy plausibility (e.g. pH -1 or 15; negative EC/N/P/K)
are saved with their actual value and read as SENSOR_ERROR under the existing policy; no clamping to demo ranges.
Technical SENSOR_FAULT handling may run; no nutrient deficiency/excess alert or new agronomic target is added.

For each nonnull new metric require its unit in optional object `soil_units` using the same lower-case key:

| Metric | Payload unit, exact | Sensor.unit / assignment.expectedUnit / observed_unit | API/UI display |
| --- | --- | --- | --- |
| soil_ph | NONE | NONE | existing unitless null / “pH (không đơn vị)” |
| soil_ec | µS/cm (U+00B5) | µS/cm | µS/cm |
| soil_n, soil_p, soil_k | mg/kg | mg/kg | mg/kg |

No normalization of µ to Greek μ, case, whitespace, ppm, mS/cm or dS/m. No conversion.
No unit required for null/missing metric. An invalid/missing soil_units object rejects all nonnull new metrics only;
one missing/wrong unit entry rejects just that metric. Extra unknown unit keys are ignored, as other unknown fields.
Unknown `simulated`, `deviceId`, timestamp or unit fields never establish trust or change a route.

New parser checks raw UTF-8 body length ≤16,384 bytes BEFORE decoding; depth ≤8; string tokens ≤1,024 UTF-16 units;
number tokens ≤128 characters; root must be one object and no trailing content. Reject invalid UTF-8,
duplicate keys at any object level, malformed Unicode (including unpaired surrogates), and NUL in strings.
These transport bounds/duplicate rejection apply to all messages in the new image, even with feature OFF.
This intentionally narrows previously unbounded/ambiguous input, not a claim of byte-for-byte acceptance for all legacy inputs.
Ordinary existing small three-metric messages stay compatible. No new dependency; use the pinned mapper's constraints.

Parse syntax/envelope errors reject the whole message before any business query/write.
Extract the three legacy fields using the pinned legacy DTO conversion semantics; legacy type/conversion error still
rejects the entire message. Then independently validate chemistry. A chemistry type/unit failure does NOT invalidate
valid old metrics or other valid chemistry. New flag OFF ignores chemistry semantics but keeps envelope checks.
Routing rejection rejects the whole message. Null fields are skipped without fallback zero.

Write order is temperature, humidity, soil_moisture, soil_ph, soil_ec, soil_n, soil_p, soil_k.
Each attempted metric uses the existing independent writer transaction; no message-wide atomicity.
Missing Sensor or expected validation/admission refusal skips that metric and continues. An unexpected database,
schema or alert exception aborts remaining metrics; already committed readings stay. Listener catches/logs safely.
Retry/redelivery of the same payload can create additional readings for already accepted metrics (new random receipt UUID).
No automatic application retry; a stale route is refused without looking up a new route and replaying that sample.
Expected refusal taxonomy is in the API document; unexpected failure is not silently labeled validation.

Reason: isolate new metric validation while preserving real old transaction semantics.
Not chosen: all-or-nothing transaction or event dedup; both need a different reviewed protocol and change legacy alerts.
Impact: parser/DTO split, bounded log codes, per-metric validation; no different broker settings.
Verify MS05–MS23, MS53–MS60. HUMAN approves strict envelope delta and partial-commit semantics.

## D03 — ADMIN Sensor provisioning, natural-key recovery

Current: Zone creation makes three Sensors. IoTLab mapping creation can create a missing chemistry Sensor.
Propose ADMIN-only PUT `/api/v2/admin/zones/{zoneCode}/sensors/{sensorType}` for the five chemistry types only.
Canonical unit and nonblank reason are required; schema/details in API-DTO-DELTA. It never creates a mapping or reading.
One Sensor per (zone_id,type), existing database UNIQUE constraint remains final authority. No new receipt table.
201 newly created, 200 exact compatible Sensor already present; never change its unit/id/type/Zone.
Existing wrong unit →409 even with zero readings. Pre-existing duplicate Sensors →503 MS_SENSOR_CATALOG_INVALID;
stop affected Zone, no selection by first row, merge, delete or repair. No duplicate inventory was run against a real DB.

Both new PUT and IoTLab create-if-missing use one telemetry provisioning service in the caller's transaction.
Before any mapping/stream locks, acquire pg_advisory_xact_lock(hashtextextended('MS-SENSOR-1:' || zoneId || ':' || type,0)).
Hash collision only serializes unrelated keys; it is never identity proof. Then a separate READ COMMITTED statement
locks Zone FOR SHARE, checks current farm scope, reads Sensor and creates if absent. Fresh SELECT after waiting.
No session locks or connection held across HTTP requests. IoTLab whole mapping transaction rolls back a newly created Sensor
if mapping creation fails. New PUT commits only its Sensor. No provision call after taking source/mapping locks.
Provisioner never locks an existing Sensor and then asks for a stream/mapping lock; it returns immutable identity/unit.
Unique violation → rollback and fresh read in a fresh transaction: exact existing Sensor returns200; mismatch409.
Lock/statement timeout →503 retryable, not phantom success. ADMIN DB row/epoch/current scope rechecked before commit.

Timeout after PUT is recovered with existing scoped GET `/api/zones/{zoneCode}/sensors`:
find the exact type/unit/id; absent is nonterminal, retry same natural-key PUT safely. Reason is not resource identity;
repeat with a different nonblank reason still returns the existing Sensor without mutating its original creation.
Audit is a safe structured creation log (actor ID, Sensor/Zone/type/unit, reason; no tokens), not a durable operation receipt.
Do not present PUT response recovery as a ZS operation receipt or permanent audit guarantee.

New PUT always uses canonical units. For IoTLab, existing supported noncanonical units remain legal without an active
new chemistry MQTT route; never rewrite them. IoTLab provisioning now rejects an attempt to use an existing Sensor
with a different requested unit rather than silently changing/reinterpreting it. This is an explicit narrow compatibility change.
Unit is made immutable on an existing Sensor in the expansion; no unit-edit workflow is introduced.

Reason: natural resource identity handles double-submit/recovery; no second permanent UUID receipt system.
Not chosen: false IoTLab mapping, manual SQL workflow, new generic Sensor CRUD or arbitrary unit editing.
Impact: one endpoint/DTO/service/repository; common IoTLab create path; additive immutable-unit guard.
Verify MS24–MS36, MS78. HUMAN approves endpoint, unit immutability and no durable provisioning receipt.

## D04 — One consistent eligibility and lock protocol

Each new metric has its own stream/assignment even on one topic; Sensor.type must equal stream.sensorType.
New chemistry eligible only when MQTT_SOIL_ENABLED=true, metadata/zone-source/farm-visual enabled, expansion ready,
scoped writer OFF with legacy uniqueness intact; provider adapter MQTT/configRef legacy-mqtt, active,
stream active with node_id=null, namespace TOPIC:<exact configured topic>, explicit dataBasis other than UNSPECIFIED,
exact canonical Sensor/assignment/payload units and exact case-sensitive topic Zone == payload Zone == Sensor Zone.
Keep custom `literal/+/literal` or `literal/exact-zone/literal` filter contract; reject #, extra levels or other wildcards.
Node/device MQTT and any different configRef remain REGISTRY_ONLY. No authentication claim from topic validation.
No automatic activation/polling/flags; IoTLab reactivation remains an explicit administrator command.

Discovery, assign/replace (including legacy API paths), source-status, source-routing-contract and runtime adapter
must call the same eligibility policy; do not just widen one enum list. Add supported types/units/flag to routing-contract.
Closed/retired/ineligible assignments remain in historical responses but cannot acquire new chemistry samples.

Keep coordinator lock order: requested stream IDs ascending UPDATE → providers ascending SHARE → nodes SHARE →
Zones SHARE → Sensors ascending NO KEY UPDATE → mappings UPDATE. Admin identity row is checked first as today.
Reread assignments/competitors after all waits, separate READ COMMITTED statement; same guard covers new and legacy assigns.
Two streams for same (topic,Sensor) cannot both be OPEN, including across providers; one wins, other409.
Different topics or compatible IoTLab on the same Sensor remain allowed; no source priority or new averaging.
Use existing assignment versions and actor-private ZS-1 operation receipts. No mutation of prior receipt bytes/hash algorithm.

Writer order: stream UPDATE, active provider/node SHARE recheck, Zone SHARE, Sensor SHARE, then mapping UPDATE if any.
Requery route/target/version/units after locks. Sensor SHARE conflicts with coordinator NO KEY UPDATE;
perform alert logic only after reading commit/lock release. Never invert this order by taking Sensor then stream.
Keep database source_reading_guard as final stale-assignment authority, including accepted_at >= effective_from.
If close/replace committed while writer waited, refuse SOURCE_STALE_ASSIGNMENT and do not fall back/re-target.
If writer wins first, its reading stays attached to old assignment and close follows; this is valid historical ordering.
Provider retirement must use the shared provider locking/revalidation path, not stale pre-lock DTO state.

Reason: preserve reviewed channel exclusion while extending metrics, not trust or addressing.
Not chosen: stream-only checks, FOR SHARE for competing assignments, broad one-source-per-Sensor prohibition.
Impact: shared policy and writer reads/locks; no new source-assignment unique model or source-ID generation.
Verify MS37–MS52, MS61–MS63, MS79. HUMAN approves the writer lock refinement and unit admission boundary below.

### Unit-history admission and concurrent IoTLab

Before opening a new chemistry MQTT assignment, under Sensor NO KEY UPDATE, inspect ALL existing readings for
that Sensor: zero rows is valid; otherwise every row must have identity_version=1 and observed_unit exactly canonical.
Any historical null/different unit →409 MS_UNIT_HISTORY_UNVERIFIED; do not relabel/backfill/drop/average these rows.
Existing enabled or disabled IoTLab mappings for this Sensor must have canonical expectedUnit. Noncanonical or unknown
mapping unit →409 MS_UNIT_MISMATCH. A concurrent IoTLab config change uses the same Sensor exclusion/revalidation.
Use a fresh test Zone for Wokwi; not zoneA. No real inventory/repair is authorized in C0.

While a chemistry MQTT assignment is OPEN, all incoming IoTLab chemistry readings for that Sensor require a bound,
enabled identity route, canonical parsed observation unit, expected unit and Sensor unit, using the same Sensor SHARE
barrier in its transaction. Unbound/legacy identity-0 IoTLab acquisition then refuses MS_UNIT_UNVERIFIED, without
advancing its checkpoint as if stored. This condition applies independently of MQTT_SOIL_ENABLED after assignment
creation: turning the flag OFF does not make an OPEN channel accept unverified units. Closing the channel removes
that additional coexistence condition. IoTLab outside such a Sensor keeps baseline behavior and identity/dedup rules.
This deliberately restricts unverified units, not valid multi-source IoTLab. No automatic mapping enable/binding.
Any new writer lock integration must pass MS45/MS46/MS52/MS80 before rollout.

## D05 — Frozen acquisition basis and lifecycle

Add immutable ADMIN-declared `source_stream.data_basis` and immutable per-reading `sensor_reading.data_basis`:
UNSPECIFIED (all pre-existing rows/default), SYNTHETIC_TEST, UNVERIFIED_TELEMETRY. No VERIFIED measurement enum.
MQTT REGISTER_STREAM gains optional dataBasis; omission for newly created topic MQTT means UNVERIFIED_TELEMETRY.
For non-MQTT or node-based registration, field must be absent; default UNSPECIFIED. New chemistry requires explicit
non-UNSPECIFIED stream configuration. A Wokwi stream must be registered SYNTHETIC_TEST by ADMIN; publisher flag ignored.
Old streams stay UNSPECIFIED; do not automatically classify their history or infer from names/external IDs.
Classification is frozen from stream at each identity MQTT reading for all eight metrics on the new image, including
old three when bound; legacy fallback and IoTLab remain UNSPECIFIED. It is an administrator declaration, not verified
physical publisher identity. A falsely configured publisher cannot be detected by this protocol; ACL/auth remain external.
Changing basis needs a new stream and normal close/replace; no UPDATE relabel or receipt rewrite.

Keep identity_version=1, stream/assignment/Sensor/Farm lineage, observed_unit, receipt UUID,
time_basis SERVER_RECEIVED_TIME, identity_assurance ROUTING_ONLY. Keep legacy `source` null for MQTT;
expose separate basis/adapter metadata rather than rewriting source='MQTT'. source/external_id uniqueness untouched.
MQTT timestamp/millis is ignored for absolute time. receipt/recordAt means server metric processing, not recent soil measurement.

Retained message: reject new chemistry only (MS_RETAINED_UNSUPPORTED), do not suppress baseline handling of three old metrics.
QoS DUP/redelivery/reconnect duplicate without retained flag: accepted again with fresh receipt if route still valid.
Same bytes twice: two observations. Old payload replay after reassignment can be accepted on the new valid route;
there is no publisher event time/identity to prove age. Never label RECORDED_RECENTLY “recently measured”.
Event IDs, signed devices, event-time/replay protection and exactly-once are deferred to a separately approved contract.

### Required feature/fallback behavior

`OLD` below = the three legacy metrics; `NEW` = five chemistry metrics. Independent valid metrics continue on expected refusal.
Unexpected schema/DB exceptions abort remaining metrics (D02); flags/preflight known refusal can skip NEW and still process OLD.

| Condition | OLD behavior preserved | NEW behavior | Diagnostic / provenance / fallback |
| --- | --- | --- | --- |
| MQTT_SOIL_ENABLED OFF | existing adapter then legacy fallback | no chemistry writes | MS_DISABLED; OLD identity1 or legacy0; NEW none |
| metadata OFF | identity adapter empty → legacy0 | no write | MS_METADATA_DISABLED; NEW never fallback |
| zone-source or farm-visual OFF | existing ingestion not gated by these UI flags | no write | MS_SOURCE_CONFIG_DISABLED; NEW none |
| scoped OFF, expansion+legacy unique valid | existing identity/legacy behavior | identity1 only | default required; no scoped activation |
| scoped ON | baseline scoped behavior remains outside task | refuse/new feature startup fails | MS_SCOPED_MODE_UNREVIEWED |
| base identity schema absent | metadataOFF legacy works; metadataON identity schema error may abort | no write/startup fails when ON | MS_SCHEMA_NOT_READY; no auto-DDL |
| new expansion absent, new flag OFF | old code paths run, omit new-column SQL | no write | no new schema requirement when OFF |
| new expansion absent, new flag ON | startup fails before MQTT subscription | no runtime writes | MS_SCHEMA_NOT_READY |
| no Sensor | log+skip | log+skip | MS_SENSOR_MISSING; no creation |
| no/open route not found, assignment closed | adapter empty may legacy0 fallback | refuse | MS_ROUTE_MISSING; never fallback NEW |
| provider/stream retired | old adapter may find no route and legacy0 fallback | refuse | MS_SOURCE_RETIRED or MS_ROUTE_MISSING |
| ambiguous route | exception, no fallback, remaining aborted today | refuse, continue if expected admission code | SOURCE_MQTT_CHANNEL_AMBIGUOUS |
| wrong topic/Zone | listener rejects entire message | same | existing routing reason; no writes |
| wrong unit/type/target | old behavior unchanged | refuse affected metric | MS_UNIT_MISMATCH/MS_TARGET_MISMATCH |
| stale writer after wait | identity guard rejects, no fallback | same | SOURCE_STALE_ASSIGNMENT; no automatic retry |
| retained | old processing unchanged | refuse NEW only | MS_RETAINED_UNSUPPORTED |

When flags OFF but expansion exists, new readers may read additive basis via schema capability check; old writers omit it
and therefore default UNSPECIFIED. Identity MQTT writers copy basis only with expansion capability, never query absent columns.
No schema check per 1-second poll; readiness is startup/config change plus bounded diagnostic, no new DB polling loop.
Migration required only for basis persistence and immutable unit guard, not enum or Sensor uniqueness.

Reason: retain actual provenance and mark simulation durably; topic names and publisher assertions are insufficient.
Not chosen: global simulation mode, classifying a whole Farm, relying on strings TEST or calling UNSPECIFIED real.
Impact: two columns plus additive guards/catalog checks; no new table, role, session-pool topology or event receipt system.
Verify MS47–MS63, MS67–MS73, MS81–MS84. HUMAN approves classification semantics and explicit replay limitations.

## D06 — Consumer semantics and FE handoff

Keep latest/history source-inclusive ordering/filtering and current seven-day count/min/max/mean.
No new average or source weighting, no exclusion of old/IoTLab data. Keep existing stale/future/plausibility policy,
NO_SIGNAL/SENSOR_ERROR/NO_TARGET. No agronomic chemistry targets, nutrient Hard Alerts, fertilizer dosing or irrigation control.
Canonical units are required for the new MQTT lane; unverified old units block admission rather than changing old statistics.
Existing historical statistics may still have unknown unit provenance; add `unitAssurance` = VERIFIED_UNIFORM only if
every selected row has observed_unit matching Sensor unit, otherwise UNVERIFIED. “VERIFIED” here concerns unit agreement
in stored rows only, never sensor accuracy. Preserve existing numeric stats but label them unverified; AI cannot use
UNVERIFIED stats for cross-source quantitative conclusions. Do not conceal or silently recompute them from a subset.

Add per-reading/latest dataBasis plus provenance (stream/assignment IDs, observedUnit, timeBasis, identityAssurance)
in DTO projections when known; keep all old fields and null conventions. Add stats dataBases set (sorted) and
containsSynthetic flag computed over ALL counted rows, not just latest, plus unitAssurance.
Mixed basis yields visible “Hỗn hợp nguồn; có dữ liệu mô phỏng”, not a newly chosen source.
These fields must flow through Soil Profile, overview projection, history, AI tool/evidence and saved tool evidence.
Source-status/history add configured streamDataBasis and actual recordingEvidence.dataBasis separately;
no basis on a reading when NEVER_RECORDED. Historical ZS receipt snapshots are not backfilled.

AI tool description/output must state SYNTHETIC_TEST = demo input, not soil measured in a garden; UNSPECIFIED is unknown,
UNVERIFIED_TELEMETRY is unverified, ROUTING_ONLY does not authenticate a device. No new LLM/tool/model dispatch.
Use current ToolContext zone authorization, one registry, existing grounding and budget. No real provider tests in C0.
HardAlertRuleEngine retains technical SENSOR_FAULT policy and dedup; synthetic technical alerts must be labeled in evidence,
not called observed real nutrient faults. Do not suppress current three-metric alert behavior by this task.

Antigravity separately implements proposed Sensor selection/create, per-stream basis choice/warning, canonical unit hints,
source picker eligibility, existing assign/replace/stop receipt recovery and live reload, missing states,
Soil Profile/history/overview basis/unit labels and mobile/light/dark. No FE code or visual approval here.
Unknown new API fields are additive; old FE can ignore them but is NOT approved for synthetic acceptance because it lacks labels.

Reason: reuse calculations while displaying their actual evidential limits.
Not chosen: new chemistry threshold table, provenance-based source selection, removal of existing stats.
Impact: additive DTO/projections and tool text, FE forms/labels; no new endpoint for Soil Profile/history.
Verify MS64–MS72, MS85–MS90. HUMAN approves additive public/evidence fields and legacy FE rollout gate.

## D07 — Wokwi synthetic fixture

Use new isolated Zone TEST-WOKWI-SOIL; no data in zoneA. Board board-esp32-devkit-c-v4, DHT22 GPIO15,
soil moisture ADC1 GPIO34, pH32, EC33, N35, P36(VP), K39(VN), supplies3V3 and common ground.
Six pots represent electrical controls, NOT real pH/EC/NPK sensors. Declare analogReadResolution(12),
raw ADC a constrained to [0,4095], x=a/4095.0. Soil moisture100*(1-x); pH14*x; EC5000*x µS/cm;
N/P/K1000*x mg/kg. Round each demo output to two decimal places, half up for nonnegative values.
These ranges are demo UI scales, not calibration, plausible field ranges or agronomic targets.
Wokwi pot attribute range0..1023/position0..1 is different from the explicitly configured ESP32 analogRead12-bit range.
Verify minimum/midpoint/maximum in simulator later; do not assume ideal raw4095 from an unrun simulation.
The already prepared diagram is included as a fixture, not compiled firmware. Actual board pin aliases must pass simulator
compile/readout and no-broker capture before any live approval; pin plan/static wiring is not runtime validation.

Register all eight topic streams as SYNTHETIC_TEST, provision five Sensors then assign; prove labels on API/UI/tool.
No publisher dataBasis/simulated field is trusted. Use non-retained publish, bounded JSON buffer plus explicit MQTT
client buffer sized to serialized bytes+topic/header; current 200-byte firmware buffer is not accepted for extended payload.
Firmware must check serialize length/publish success; no truncation. Keep credentials outside packet and public Wokwi source;
no reuse of credentials ever pasted in chat; production TLS/ACL needs separate review, not espClient.setInsecure proof.
No compiled firmware, broker call, physical accuracy claim or simulator execution in C0.

Reason: transparent, independently labeled software fixture without claiming field-sensor validation.
Not chosen: random chemistry presented as real, using zoneA, trusting name or publisher flag as provenance.
Impact: firmware/diagram and separate FE fixture; API supports immutable ADMIN declaration.
Verify MS67–MS72, MS88–MS93. HUMAN approves only simulation scales and labeling proposal, not real calibration.

## D08 — Expansion, default OFF, phased delivery and rollback

One flag MQTT_SOIL_ENABLED=false (property mqtt.soil.enabled with explicit ${MQTT_SOIL_ENABLED:false} binding).
It isolates newly enabled chemistry on a shared MQTT
subscription. Existing metadata/source/farm-visual flags remain required and scoped OFF; none is automatically set.
Do not require optional cloud/provider probes. Startup ON validates expansion/units/catalog/legacy unique and all prerequisites
before MQTT callback/subscription; invalid config is fail-fast, not log-and-continue. OFF works before expansion with old SQL.
Hibernate remains ddl-auto=validate; new columns use capability-aware repository DTO queries, not new mandatory JPA mappings.
No SQL resource in auto-init, Flyway/Liquibase, Compose/deployment or CI change.

Expansion: two default UNSPECIFIED columns, immutable classification/reading checks and immutable Sensor.unit,
explicit successor schema-check/catalog support for baseline and expanded variants; never rewrite the archived base SQL
or its pinned hash. A reviewed successor migration/verifier is generated in implementation, tested on disposable PG.
SCHEMA-PROPOSAL is intentionally inert and NOT a real migration. Runtime role/owner are inventoried, not assumed;
no new privileges/role or automatic RLS/pooler changes. Readiness does not claim RLS protection for a BYPASSRLS role.

Order: backend OFF compatible with base/expanded schemas → separately approved additive expansion → backend readiness
ON in isolated local tests → ADMIN Sensor provision → stream registration/basis → assignments/unit checks → readiness
and consumer labels → firmware → controlled TEST validation → HUMAN production gate. No broad firmware-first rollout.
Source metadata OFF path stays legacy; rolling back while chemistry firmware runs silently loses chemistry on pinned baseline.
Stop chemistry publishing first, disable new flag, retain schema/history/receipts, roll back image with old three support.
Retain new columns/guards: old writes default UNSPECIFIED; unit immutability does not obstruct supported IoTLab config paths.
If old identity schema verifier rejects expanded successor, rollback uses an independently tested compatible image or leaves
metadata disabled only with explicit operational approval; never edit/delete verifier/catalog at runtime to force pass.
No destructive down migration, volume deletion, reading relabel or receipt deletion.

Stop on unit ambiguity, unexpected legacy fallback for NEW, route ambiguity, deadlock/timeout outside accepted behavior,
incorrect simulation label, legacy regression, catalog mismatch or unexpected SQL/alert/provider calls.
Preserve partial commits/evidence; do not blindly retry a live packet. Separate image/hash/role/topology/runtime approvals.
All packages A–G and matrix protocols below are NOT RUN/NOT IMPLEMENTED in this C0.

Reason: an additive OFF-first expansion with explicit rollback compatibility is safer than mandatory schema at every startup.
Not chosen: ddl-auto update, dropping legacy uniqueness/scoped activation, automatic real migration or deployment.
Impact: successor migration/catalog, property/example documentation only, local image/startup verification plan.
Verify MS73–MS84, MS94–MS100. HUMAN approves the exact packet before any implementation; runtime approval remains separate.
