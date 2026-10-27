# IOT-004-SOURCE-DEVICE-DESIGN.md

**Owner:** CODEX_BE
**Phase:** Architecture and data-contract design
**Review date:** 2026-10-22, Asia/Bangkok
**State:** Proposed design for human approval
**Delivery:** Conversation only; no file, source, documentation, test or migration was created or modified.

## A. Executive summary and recommended architecture

Recommend **four source-registry tables, versioned routing assignments, and additive acquisition references on `sensor_reading`**:

```text
Provider → Station/device, where known → Measurement stream
                                             ↓
                                  Versioned routing assignment
                                             ↓
                              Existing logical Sensor → Reading
```

The central distinctions are:

- **Provider** identifies an upstream identifier namespace and authentication context.
- **Station/device** identifies a physical source only when evidence supports that identity.
- **Source stream** identifies one measurement channel.
- **Routing assignment** records which logical Sensor received observations during a configuration interval.
- **Sensor** remains the existing logical zone/type measurement slot.
- **Reading** records the original destination and acquisition references permanently.

Recommended decisions:

1. Scope stable observation identity to **`(source_stream_id, external_observation_id)`**.
2. Keep identity independent of the destination zone and mapping revision.
3. Permit multiple streams to feed one logical Sensor.
4. Permit only one destination per stream at a time in this release.
5. Preserve the existing source-inclusive operational query and alert behavior.
6. Add source-specific diagnostic queries through a separately approved API.
7. Preserve historical unknown provenance; verified enrichment requires explicit evidence and approval.
8. Preserve the IoTLab poller’s window, pagination and checkpoint algorithms. Add provider context and coordination around those algorithms.

**Operational-source authority:** The supplied human instruction establishes IoTLab and MQTT as normal operational sources. Both remain eligible for existing dashboards, analysis, Hard Alerts, Agentic AI, assessments, soil telemetry and notifications under existing configuration.

Propose a separate ADR synchronization recording that this newer decision supersedes P-001’s pending operational-source question. The historical SAVE-ONLY phase remains historical. This task does not edit that ADR or introduce simulation modes.

Rice-field observations can exercise the software. They do not establish calibration or scientific validity for durian conditions.

## B. Exact source manifest and SHA verification

### B.1 Approved immutable inputs

All three commits exist in the local Git object databases. Repository origins match the supplied repository identities. Source conclusions below use objects at these commits, rather than working files.

| Repository | Inspected commit | Root tree |
|---|---|---|
| `itzkoi-ctu/duricare-docs` | `3903e3a3adc3e5a7dd74583012bdda32c618b995` | `da7e68854f0598b9e2b1cdcb699725490896dd49` |
| `itzkoi-ctu/duricare-backend` | `fa5c1306fdac26c85e63417c265628aec32324e7` | `8ca43a9315f2916d4a6265a22f8f3fff3d7ade92` |
| `itzkoi-ctu/duricare-frontend` | `effc58d97ade83b1979ec0d168adf2a5996a95ee` | `726e37a29393cbbd116133a11c537ccccb247315` |

Verification used read-only `git cat-file`, `git show`, `git rev-parse`, `git ls-tree` and commit metadata.

The backend commit records the IOT-003 PR #14 merge; the documentation commit records the IOT-003 evidence PR #5 merge. These are inspected Git records, not a fresh remote GitHub status check or production attestation.

### B.2 Documentation manifest

The following blob IDs identify the approved document contents accessed:

| Document | Git blob |
|---|---|
| `README.md` | `19e1d899e428ea01f0af1f5edb2c6165ee82d130` |
| `TASKS.md` | `33e100e2ae2e5e54e1ce970790f87fd5a88cfa93` |
| `CURRENT_STATUS.md` | `578607889904f8dcd2ccc60e22c73809e2fe9641` |
| `DECISIONS.md` | `2472412834db7e9ab6543c5ba2816cfffd8eb72e` |
| `IOT_INGESTION.md` | `09a1f1340c824a586271344d0206e2ec7efebd60` |
| `ARCHITECTURE.md` | `c99facacecaf3dc60e6464ef8bcc70ea780f4450` |
| `DATABASE.md` | `846e842bb95f512387325776c1dae2b42adea971` |
| `API_CONTRACT.md` | `e29e6dc930de3287bfb962803896af3aaf8604a9` |
| `API_SCHEMAS.md` | `8518eeeef634091013405c8e772788521ea8b30b` |
| `SECURITY.md` | `cd3cae96165087a6e0e54bd144a725b9e78d5429` |
| `WORKFLOW.md` | `f292755e576d6dcce210b14d3d2a9f0854d82934` |
| `thesis/FEATURE_LOG.md` | `a290fd091da04be3fbe519ebc45cf67137821300` |
| `thesis/TEST_RESULTS.md` | `b99caf4f25fec8731a3b592e970f1081329bf7e7` |
| `thesis/evidence/IOT-003/README.md` | `2d8c398cc8fb313d4b8fa4a56e3bc20c6ff629f7` |

Additional context read: approved `PROJECT_OVERVIEW.md`, `BACKEND_GUIDE.md`, thesis evidence handling, backend instructions and skill. Local `GITHUB_WORKFLOW.md` and `GITHUB_MCP.md` were read as workspace operating instructions, not substituted for the approved technical packet.

Contract SHA-256 values, calculated from exact Git blob bytes:

```text
API_CONTRACT.md
01ac0bc6fcebff09c06624709d8c3be96423427ffc281b868b2e47a5c8e0ead9

API_SCHEMAS.md
ee99d0ee58e625ba8936a20c8ccfd1e39f8db0efd13ac9ce0ac1e95b3fa8895f

IOT_INGESTION.md
85f2862f05658e1e3de54fd6e5f70ceda4e7ecf90171ff88e4f3e7906774864e
```

Pinned backend instruction blobs:

```text
AGENTS.md          1fa46f59135b869d04875e2e06704315bf13f394
DuriCare/AGENTS.md 6710b5abbcaa7d1e199600aaf5356c7b7f47f7a6
DuriCare/SKILL.md  b1c116f9ebfe630fd53bd4674f35ab67d5145bd8
```

### B.3 Workspace distinction

The original backend remains on `feature/expert-role`, with 41 pre-existing staged paths. The documentation checkout is dirty. The frontend checkout is clean on the FE-002 feature commit rather than the supplied merge commit.

Those checkouts were not used as the implementation baseline. Registered worktrees were inventoried; protected `73dc` and `ebc8` contents were not accessed or reused.

## C. Existing identity and routing model

All behavior in this section is **confirmed source behavior at the approved backend SHA**.

| Area | Confirmed behavior | Source |
|---|---|---|
| IoTLab mapping | Stores external stream, station, destination zone/type, expected external sensor/unit and checkpoint fields. `streamId` is globally unique in the mapping table. | [IotLabStreamMapping.java, lines 13–46](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabStreamMapping.java#L13) |
| Provider authentication | One injected properties object and client hold one token cache/authentication context. Observation requests contain stream IDs, without station context. | [IotLabClient.java, lines 16–41 and 120–140](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabClient.java#L16) |
| IoTLab persistence | Saves `source="IOTLAB"`, external ID, result value and provider result time. Each insert uses `REQUIRES_NEW`. | [IotLabReadingWriter.java, lines 19–27](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabReadingWriter.java#L19) |
| Observation deduplication | Batch deduplication and existence checks use the external ID; database uniqueness is `(source, external_id)`. Provider-wide uniqueness is assumed, not demonstrated by the connector. | [IotLabIngestService.java, lines 72–110](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabIngestService.java#L72), [SensorReading.java, lines 10–32](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/entity/SensorReading.java#L10) |
| Mapping change | Changing stream/station/zone/type/unit/expected external sensor clears checkpoint/pending state and deletes mapping progress. Existing reading rows remain. | [IotLabMappingService.java, lines 100–121](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabMappingService.java#L100) |
| Metadata validation | Explicit validation checks station membership and expected external sensor ID. Saving a mapping does not itself perform that external validation. Neither operation proves crop suitability or calibration. | [IotLabMappingService.java, lines 198–218](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabMappingService.java#L198) |
| Checkpoints | Each mapping has durable pending bounds, result checkpoint and mapping-keyed failure/blocking/cadence state. Retrieval remains per stream. | [IotLabPoller.java, lines 92–124 and 174–227](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabPoller.java#L92) |
| Coordination | The execution gate is JVM-local. Mapping/progress optimistic versions do not constitute distributed ownership of a polling run. | [IotLabExecutionGate.java](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabExecutionGate.java) |
| MQTT routing | IOT-003 validates exactly three topic levels, configured filter membership and exact topic/payload-zone equality before ingestion. | [MqttRoutingValidator.java, lines 14–43](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/mqtt/MqttRoutingValidator.java#L14) |
| MQTT acquisition | Three original metrics are persisted individually using server `Instant.now()`. `source` and `externalId` remain null. No durable device/message identity is supplied. | [SensorIngestService.java, lines 35–65](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/service/SensorIngestService.java#L35) |
| MQTT authentication evidence | The callback receives topic and message. Matching topic/payload values do not establish publisher ownership. | [MqttMessageListener.java, lines 30–51](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/mqtt/MqttMessageListener.java#L30) |
| Logical Sensor | Ingestion looks up zone code/type. The entity declares no `UNIQUE(zone_id,type)`, despite the single-result lookup convention. | [SensorRepository.java, lines 14–18](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/repository/SensorRepository.java#L14), [Sensor.java](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/entity/Sensor.java) |
| Latest/history | Latest uses descending observation time, then reading ID. REST history uses ascending time/ID and BE-002 database limits. Sources are included together. | [SensorReadingRepository.java, lines 16–30 and 68–76](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/repository/SensorReadingRepository.java#L16) |
| Hourly trend | Arithmetic average of every matching reading, grouped by zone/hour. Faster sources contribute more rows and therefore more weight. | [SensorReadingRepository.java, lines 78–99](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/repository/SensorReadingRepository.java#L78) |
| Hard Alerts | Recent-N queries use one logical Sensor without source filtering. Creation/recovery is serialized by a zone lock; deduplication is zone/HARD/alert-type. Recovery does not require N normal readings. | [HardAlertRuleEngine.java, lines 42–62 and 125–161](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/alert/HardAlertRuleEngine.java#L42) |
| AI acquisition provenance | Latest sensor values retain per-metric times in `SensorSnapshot`, but lose reading ID, source/provider/stream and routing identity. | [SensorDataTool.java, lines 35–42](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/agent/tool/SensorDataTool.java#L35), [SensorSnapshot.java](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/agent/tool/SensorSnapshot.java) |

Additional confirmed distinctions:

- `expectedSensorId` in IoTLab mapping is an **external metadata sensor ID**, not the internal `sensor.id`.
- Null historical `source` does not prove MQTT origin.
- IoTLab’s direct alert hook is conditional on configuration, mapping completion and reading age. Normal shared queries can still expose saved rows to downstream AI independently of that hook. [IotLabAlertService.java, lines 19–31](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabAlertService.java#L19)

## D. Multi-provider/station/device data-flow diagrams

The following diagrams describe the **proposal**.

```mermaid
flowchart LR
  PA["Provider A credentials"] --> AA["IoTLab adapter A"]
  PB["Provider B credentials"] --> AB["IoTLab adapter B"]
  AA --> SA["A / station 101 / stream 1001"]
  AB --> SB["B / station 101 / stream 1001"]
  SA --> IA["Identity and routing service"]
  SB --> IA
  IA --> WA["Idempotent reading writer"]
  WA --> PG[("Existing readings plus acquisition references")]
  PG --> Q["Shared latest/history/analysis"]
  Q --> HA["Existing Hard Alerts"]
  Q --> AI["Authorized AI evidence"]
```

```mermaid
flowchart LR
  DA["Device A"] --> ACL["Broker authentication and topic ACLs"]
  DB["Device B"] --> ACL
  ACL --> MV["Existing topic grammar validation"]
  MV --> EV["Device signature verification where configured"]
  EV --> RR["Trusted registry and assignment resolution"]
  RR --> ID["Stream-scoped event identity"]
  ID --> WR["Idempotent writer"]
  WR --> ZA["ZONE-A logical Sensor"]
  WR --> ZB["ZONE-B logical Sensor"]
```

Provider collision fixture:

```text
Provider A internal ID 11
  Station internal ID 21, external ID "101"
  Stream internal ID 31, external ID "1001"
  Observation key = (31, "90001")

Provider B internal ID 12
  Station internal ID 22, external ID "101"
  Stream internal ID 32, external ID "1001"
  Observation key = (32, "90001")
```

The external strings can match. Internal stream identity separates them.

Routing change:

```text
Stream 31
  Assignment 71 → FARM-A / ZONE-A / Sensor 501, then closed
  Assignment 72 → FARM-B / ZONE-B / Sensor 601, current

Previously accepted observation:
  Reading 8001 → stream 31 / assignment 71 / Sensor 501

Replay of that observation:
  Returns duplicate Reading 8001; never becomes a ZONE-B reading.
```

## E. Failure modes and current limitations

| Failure mode | Consequence | Proposed treatment |
|---|---|---|
| Same external observation ID in different streams | Current global key can suppress legitimate data. | Stream-scoped uniqueness. |
| Independent provider reuses station/stream IDs | Current connector has no provider namespace. | Stable provider and stream IDs; isolated clients/tokens. |
| Duplicate logical Sensors for zone/type | Single-result lookup can fail; overview can choose one arbitrarily. | Validate existing data before adding uniqueness; never auto-merge Sensors. |
| Mapping edited during an in-flight fetch | A stale worker could use obsolete routing. | Assignment validation plus fenced worker ownership at insert/checkpoint time. |
| Historical row lacks stream identity | Current mapping cannot prove its historical source. | Keep unknown; require evidence before enrichment. |
| MQTT publisher changes both topic and payload zone | Topic consistency validation can still pass. | Broker ACLs and authenticated device contract. |
| Two devices publish to the same topic | Topic alone cannot distinguish them. | Verified device envelope for device attribution. |
| MQTT duplicate delivery without stable event ID | No reliable deduplication key. | Preserve reception semantics; explicitly report the identity limitation. |
| Mixed-source sampling frequencies | Shared averages are dominated by row count. | Preserve current behavior; expose source counts and optional separate series. |
| Delayed readings trigger alerts | Event being checked and chronological recent-N set can differ. | Characterize and preserve compatibility; any monotonic-evaluation change requires separate approval. |
| Generic `SENSOR_FAULT` recovery | A plausible reading of another type can resolve the zone’s generic fault. | Record existing behavior; do not silently redesign fault scope. |
| Multi-instance execution | Uniqueness protects rows, not all cursor/scheduler/notification behavior. | Fenced IoTLab work; explicitly qualify remaining scheduler/delivery limits. |
| Global Telegram destination | Zone labels do not prove recipient isolation by farm. | Require human confirmation of destination scope before multi-farm notification acceptance. |

The current Telegram sender has one configured `chatId`. This design does not claim farm-specific delivery isolation. [TelegramNotificationSender.java, lines 14–33](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/notification/TelegramNotificationSender.java#L14)

## F. Schema alternatives and selected design

| Alternative | Structure | Benefits | Costs |
|---|---|---|---|
| **1. Direct acquisition references — recommended** | Four registry/routing tables; nullable acquisition columns on existing readings. | Straightforward constraints and source/time indexes; no separate observation-to-reading lifecycle; preserves reading IDs. | Widens `sensor_reading`; requires coordinated replacement of old uniqueness. |
| **2. Acquisition sidecar** | Same registry plus one acquisition table keyed by reading ID. | Keeps the legacy reading entity smaller; optional historical enrichment is clearly separate. | Atomic two-table writes; deduplication and legacy-key compatibility span tables; extra join and more complex invariant enforcement. |
| 3. Full observation/fan-out framework | Provider observations, deliveries, transformations and per-destination reading tables. | Supports fan-out and elaborate processing chains. | More entities, lifecycle states and reconciliation than the required scenarios justify. |

Select **Alternative 1**.

Identity rules:

- Database IDs are internal, generated and stable.
- External IDs remain opaque strings, compared exactly unless a provider contract explicitly defines normalization.
- Credential rotation does not create a new provider.
- A different upstream identifier authority/account namespace does create a different provider.
- Destination changes create assignments; they do not create a new observation namespace.
- Physical node association, stream measurement type and identifier scope are immutable once used.
- Labels and credential-binding references may change without changing identity.
- One stream feeds one destination at a time.
- Multiple streams may feed the same logical Sensor.
- MQTT need not have a station. Device identity can also remain unavailable.
- A known topic/channel with unknown physical device is represented as such; it must not acquire an invented device record.

## G. Detailed entity, constraint and index proposal

Everything in this section is **candidate schema**, not executed SQL.

Notation: `?` means nullable; other fields are required. All new registry primary keys are `bigint GENERATED ... AS IDENTITY`. All timestamps are `timestamptz`.

### G.1 `source_provider`

Purpose: immutable upstream identity namespace and adapter/configuration binding.

```text
id                  bigint PK
code                varchar(64) UNIQUE
adapter_kind        varchar(24)
config_ref          varchar(128)
display_name        varchar(200)?
created_at          timestamptz
retired_at          timestamptz?
```

Contract:

- `adapter_kind`: initially `IOTLAB_HTTP` or `MQTT`.
- `config_ref` is an opaque backend configuration reference, never credentials.
- Immutable: ID, namespace code and adapter kind.
- Config-reference changes require ADMIN authorization and must preserve upstream namespace identity.
- No hard delete after nodes, streams or run logs reference the provider.
- No farm ownership is inferred from a provider; one provider may supply several farms.
- Provider-wide configuration remains ADMIN-only.

### G.2 `source_node`

Purpose: an evidenced station or physical device.

```text
id                      bigint PK
provider_id             bigint FK → source_provider
kind                    varchar(16)
external_id             varchar(255)
display_name            varchar(200)?
credential_binding_ref  varchar(128)?
created_at              timestamptz
retired_at              timestamptz?
```

Constraints/indexes:

- `kind IN ('STATION','DEVICE')`.
- `UNIQUE(provider_id, kind, external_id)`.
- `UNIQUE(id, provider_id)` supports same-provider composite FKs.
- The unique index supports provider-prefix lookups.
- Credential references contain no private key, password or token.
- Immutable: ID, provider, kind and external identifier.
- Referenced nodes cannot be deleted or reassigned to another provider.

A null node on a stream means physical identity is unavailable. It does not mean a generic “unknown device” has been authenticated.

### G.3 `source_stream`

Purpose: stable identity of one acquisition channel.

```text
id                  bigint PK
provider_id         bigint FK → source_provider
node_id             bigint?
external_namespace  varchar(1024)
external_id         varchar(255)
sensor_type         varchar(32)
created_at          timestamptz
retired_at          timestamptz?
```

Constraints:

- Composite FK `(node_id, provider_id)` → `source_node(id, provider_id)`.
- `UNIQUE(provider_id, external_namespace, external_id)`.
- `UNIQUE(id, provider_id)`.
- `UNIQUE(id, sensor_type)`.
- Sensor type constrained to the existing nine values.
- Nonblank bounded external identifiers; reject control characters.
- Index `node_id` for node-reference checks.

Namespace construction is server-controlled:

```text
Known station/device: NODE:<internal-node-id>
Unsigned legacy MQTT: TOPIC:<exact-registered-topic>
```

For known MQTT devices, `external_id` can identify the metric channel, such as `SOIL_MOISTURE`. For IoTLab, it retains the provider stream ID string.

The namespace must agree with `node_id`; enforce this in registry validation and a database guard.

**IoTLab addressing restriction:** The current API addresses streams without a station parameter. Until its contract proves otherwise, two mappings in the same provider may not reuse the same numeric stream ID. Schema scoping cannot repair an upstream API that cannot distinguish those requests.

Immutable after use: provider, node, namespace, external ID and sensor type. A genuinely different channel gets a new stream; relabeling an existing stream must not evade deduplication.

### G.4 `source_assignment`

Purpose: immutable historical destination and interpretation configuration.

```text
id                           bigint PK
source_stream_id             bigint FK → source_stream
version                      bigint
sensor_id                    bigint
zone_id                      bigint
farm_id                      bigint
sensor_type                  varchar(32)
effective_from               timestamptz
effective_to                 timestamptz?
expected_unit                varchar(64)?
expected_external_sensor_id   varchar(255)?
mqtt_topic                   varchar(1024)?
created_by                   bigint FK → app_user
reason                       varchar(1000)
supersedes_id                 bigint?
```

Constraints:

- `UNIQUE(source_stream_id, version)`.
- `UNIQUE(id, source_stream_id, sensor_id)` for reading-reference consistency.
- Composite FK `(source_stream_id, sensor_type)` → stream.
- Composite FK `(sensor_id, zone_id, sensor_type)` → Sensor.
- Composite FK `(zone_id, farm_id)` → Zone.
- Same-stream FK for `supersedes_id`.
- `effective_to IS NULL OR effective_to > effective_from`.
- Unique current assignment per stream where `effective_to IS NULL`.
- No overlapping assignment intervals.
- MQTT topics are exact topics without wildcards.
- IoTLab-specific expected sensor identity is external metadata.

Indexes:

```text
(source_stream_id, effective_from DESC)
(sensor_id, effective_from DESC)
(zone_id, effective_from DESC)
(farm_id, zone_id)
(created_by, effective_from)
(supersedes_id)
```

The current-assignment unique index can replace an otherwise redundant stream-prefix index after query-plan validation.

All destination/configuration fields are immutable. Closing `effective_to` is a one-time operation. Reassignment closes the old row and appends a new row under a stream-row lock.

Use a database guard that locks the parent stream and enforces monotonic, nonoverlapping assignments. This avoids requiring a new extension solely for range exclusion.

### G.5 Existing `sensor` and `zone`

Candidate structural constraints:

```text
sensor:
  UNIQUE(zone_id, type)
  UNIQUE(id, zone_id, type)

zone:
  UNIQUE(id, farm_id)
```

Preconditions:

- Inventory duplicate/null zone/type Sensors before enforcing uniqueness.
- Preserve every existing Sensor and reading ID.
- Conflicts stop migration; they do not trigger automatic merging or deletion.

Proposed historical-security restriction:

- A Sensor with readings/assignments cannot change zone or type.
- A Zone with readings/assignments cannot change farm through ordinary CRUD.
- Referenced farms/zones/Sensors cannot be cascade-deleted through these new relationships.

This restriction needs explicit approval because current `ZoneService` permits changing a zone’s farm. Without it, historical routing snapshots could disagree with authorization derived from the current zone relationship. [ZoneService.java, lines 82–110](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/service/ZoneService.java#L82)

### G.6 Existing `sensor_reading`

Preserve existing:

```text
id, sensor_id, value, record_at, source, external_id
```

Add:

```text
identity_version        smallint NOT NULL DEFAULT 0
source_stream_id        bigint?
source_assignment_id    bigint?
received_at             timestamptz?
accepted_at             timestamptz?
receipt_id              uuid?
time_basis              varchar(24)?
identity_assurance      varchar(24)?
signature_key_id        varchar(128)?
observed_unit           varchar(64)?
identity_evidence_ref   varchar(512)?
```

Meanings:

- `record_at`: existing observation-time semantics.
- `received_at`: server received this delivery.
- `accepted_at`: server made the persisted routing decision.
- `receipt_id`: server receipt correlation; it is not a fabricated provider event ID.
- `time_basis`: `PROVIDER_RESULT_TIME` or `SERVER_RECEIVED_TIME`.
- `identity_assurance`: `PROVIDER_AUTH`, `DEVICE_SIGNATURE` or `ROUTING_ONLY`.
- `observed_unit`: actual received unit where available.
- `identity_evidence_ref`: immutable evidence reference for separately approved legacy enrichment.

Versions:

| Version | Meaning | Required acquisition fields |
|---|---|---|
| `0` | Original unscoped record | New fields remain null. |
| `1` | New scoped acquisition | Stream, assignment, receipt, received/accepted times, time basis and assurance. |
| `2` | Explicitly verified historical identity enrichment | Stream, external ID and evidence reference; historical times/assignment remain nullable unless proved. |

Foreign keys:

- `source_stream_id` → stream.
- `(source_assignment_id, source_stream_id, sensor_id)` → matching assignment tuple.
- All use restrictive deletion.

Canonical uniqueness:

```text
UNIQUE(source_stream_id, external_id)
  WHERE source_stream_id IS NOT NULL AND external_id IS NOT NULL

UNIQUE(source_stream_id, receipt_id)
  WHERE source_stream_id IS NOT NULL AND receipt_id IS NOT NULL
```

Legacy compatibility guard:

```text
UNIQUE(source, external_id)
  WHERE source_stream_id IS NULL
```

Null-source/null-external-ID history remains permitted.

Indexes:

```text
(sensor_id, record_at DESC, id DESC)
(source_stream_id, record_at DESC, id DESC)
(source_assignment_id)
(source, external_id) WHERE source_stream_id IS NULL
```

The first index supports existing shared history/latest/recent-N operations. The second supports source diagnostics.

Original row identity, value, time and destination remain immutable. Version-0 → version-2 enrichment is a separately authorized, evidence-backed operation; it does not rewrite the original six fields.

### G.7 Existing IoTLab state tables

| Table | Proposed change | Preservation rule |
|---|---|---|
| `iotlab_stream_mapping` | Add nullable `provider_id` and `source_stream_id` during expansion; verify/backfill, then require them for scoped mappings. Add same-provider composite FK and unique stream reference. Replace global stream-ID uniqueness with `UNIQUE(provider_id, stream_id)` at activation. | Preserve mapping IDs, all checkpoint/pending values and existing versions. |
| `iotlab_mapping_progress` | Add FK `mapping_id` → mapping; add `lease_owner uuid?`, `lease_until timestamptz?`, `fence bigint NOT NULL DEFAULT 0`. | Preserve failures, BLOCKED state, restart point, cadence and diagnostics. |
| `iotlab_health_notification_state` | Add restrictive mapping FK after orphan validation. | Preserve all notification-transition records. |
| `iotlab_run_log` | Add `provider_id bigint?` FK and `stats_version smallint NOT NULL DEFAULT 1`. Index `(provider_id, started_at DESC)`. | Existing logs remain provider-unknown unless independently verified; old JSON is unchanged. |

`enabled` remains the existing polling control. Do not add duplicate enabled/state flags across registry tables.

In scoped mode, old mapping destination/unit fields are compatibility projections validated against the assignment. They are not a second routing authority.

A routing-only change must not automatically discard pending acquisition work. A separately requested reset retains its explicit meaning and existing bounds.

### G.8 Alerts and stored AI evidence

Propose nullable `acquisition_evidence jsonb` on:

- `alert`
- `agent_message`

No backfill of historical alert/conversation evidence.

The JSON contains a versioned, bounded snapshot of selected reading IDs, assignment references, known/unknown provenance, selection semantics, timestamps and deterministic-analysis inputs. It must contain no credentials or transport payload dump.

No JSON index is proposed initially because existing APIs do not filter on this field.

Reading history must remain immutable/retained for these references to remain useful. Existing user-authorized conversation deletion remains compatible.

### G.9 Representative SQL sketches

These illustrate the contract; they are not a migration script.

```sql
CREATE UNIQUE INDEX uq_source_assignment_current
    ON source_assignment (source_stream_id)
    WHERE effective_to IS NULL;

CREATE UNIQUE INDEX uq_reading_stream_external
    ON sensor_reading (source_stream_id, external_id)
    WHERE source_stream_id IS NOT NULL
      AND external_id IS NOT NULL;

CREATE UNIQUE INDEX uq_reading_stream_receipt
    ON sensor_reading (source_stream_id, receipt_id)
    WHERE source_stream_id IS NOT NULL
      AND receipt_id IS NOT NULL;

CREATE UNIQUE INDEX uq_reading_legacy_external
    ON sensor_reading (source, external_id)
    WHERE source_stream_id IS NULL;

CREATE INDEX ix_reading_sensor_time
    ON sensor_reading (sensor_id, record_at DESC, id DESC);

CREATE INDEX ix_reading_stream_time
    ON sensor_reading (source_stream_id, record_at DESC, id DESC);
```

Writer shape:

```sql
INSERT INTO sensor_reading (
    sensor_id, value, record_at, source, external_id,
    identity_version, source_stream_id, source_assignment_id,
    received_at, accepted_at, receipt_id,
    time_basis, identity_assurance, observed_unit
)
VALUES (
    :sensor_id, :value, :record_at, :source, :external_id,
    1, :stream_id, :assignment_id,
    :received_at, :accepted_at, :receipt_id,
    :time_basis, :assurance, :observed_unit
)
ON CONFLICT (source_stream_id, external_id)
WHERE source_stream_id IS NOT NULL AND external_id IS NOT NULL
DO NOTHING
RETURNING id;
```

If no row is returned, perform a fresh statement to retrieve and compare the existing observation. A conflict is never permission to update its value, timestamp or destination.

The proposal uses PostgreSQL’s documented partial unique indexes and conflict-target predicates. Referential constraints and partial predicates require explicit validation; a cross-table invariant cannot be implemented as an ordinary row `CHECK`. [PostgreSQL constraints](https://www.postgresql.org/docs/17/ddl-constraints.html), [partial indexes](https://www.postgresql.org/docs/17/indexes-partial.html), [INSERT](https://www.postgresql.org/docs/17/sql-insert.html)

## H. MQTT and IoTLab adaptation contracts

### H.1 Cohesive application responsibilities

| Component | Responsibility |
|---|---|
| Provider adapter/client registry | Resolve approved provider configuration; isolate HTTP credentials/token caches and broker context. |
| Source registry service | ADMIN-managed provider/node/stream registration, identity validation and retirement. |
| Routing service | Resolve assignment, authorize changes, serialize reassignment and preserve historical targets. |
| Ingestion identity service | Construct canonical keys, handle legacy ambiguity, compare duplicate content and return acquisition outcomes. |
| Idempotent reading writer | Atomically validate assignment/worker fence and persist one reading. |
| Existing query services | Preserve shared queries; add approved source-specific diagnostic methods. |
| Existing alert engine | Keep central thresholds, zone locking and current behavior; attach evidence. |
| Evidence assembly | Collect authorized exact-zone readings and provenance, then prepare bounded AI evidence. |

Keep provider parsing separate from registry and database concerns. Avoid a generic plugin framework or parallel threshold/query implementations.

### H.2 IoTLab adapter

For every fetch/ingest operation, trusted server context supplies:

```text
providerId
sourceStreamId
mappingId
assignmentId
workerFence
```

The provider response supplies only external observation content.

Rules:

- Never take provider identity or destination from an observation body.
- Retain exact millisecond formatting, floor/ceil behavior and inclusive replay.
- Preserve per-stream retrieval, page budgets, split windows and completion conditions.
- Scope existence checks and saved-row alert lookup to the internal stream.
- Use internal stream IDs, or provider-qualified keys, in statistics. Numeric external IDs alone cannot key multi-provider maps.
- Validate metadata separately per provider/station.
- Expected external sensor membership is not calibration evidence.
- New mappings with ambiguous upstream stream addressing are rejected.

`IotLabTimeWindow` and `ObservationResultParser` can remain unchanged. `IotLabClient` keeps its protocol behavior, with one isolated client/token context per provider.

The poller needs limited changes at context, client selection, ownership and statistics boundaries; its recovery algorithm does not need replacement.

### H.3 MQTT compatibility path

Preserve:

```text
literal-namespace / zone-or-+ / literal-message-kind
```

The supplied default remains `durian/+/sensors`.

Unsigned legacy messages retain:

- Exact topic/payload consistency checks.
- Existing three metric names.
- Server-reception measurement time.
- Normal downstream processing.
- Physical device identity marked unavailable.
- No claim of stable observation deduplication.

An explicitly registered topic/metric stream can identify the acquisition channel without identifying a physical device.

For compatibility, existing `source` values remain as currently exposed. In particular, this design does not silently change historical or legacy MQTT null provenance to `"MQTT"`. Rich transport identity is available through the proposed provenance contract.

### H.4 Authenticated device contract

For registered devices, recommend per-device broker credentials/ACLs **plus a signed payload extension**. The latter allows the backend subscriber to verify device identity even when multiple devices publish to the same zone topic.

Proposed additive envelope fields:

```text
schemaVersion = 2
deviceId
eventId
keyId
signature
```

The existing zone and measurement fields remain.

Contract:

- `eventId` is generated once per device event and reused on retries.
- Each metric maps to its own source stream.
- Device identity and key binding come from the trusted registry.
- Signature covers topic, zone, event ID and all measurement fields.
- Changing topic/zone invalidates the signature.
- Reject duplicate JSON property names, malformed signatures and unknown signed-envelope fields.
- Key rotation preserves device and stream identity.
- Device signature timestamps, if later introduced, do not replace server-reception measurement time.

A concrete candidate signature input is:

```text
UTF8("DURICARE-MQTT-V2\n" + exactTopic + "\n"
     + JCS(payloadWithoutSignature))
```

JCS provides a defined canonical representation; it is not equivalent to sorting JSON keys manually. A future implementation must use a reviewed compatible implementation and shared firmware/backend test vectors. No dependency is authorized now. [RFC 8785](https://www.rfc-editor.org/rfc/rfc8785)

For scenario B, acceptance requires demonstrated device credential/ACL and signature behavior. Topic consistency alone cannot satisfy the no-impersonation requirement.

### H.5 Idempotency and content conflicts

For a stable external event ID:

```text
same stream + same ID + same observation content → DUPLICATE
same stream + same ID + conflicting content     → IDENTITY_CONTENT_CONFLICT
different stream + same ID                      → independent observation
```

A duplicate preserves the original assignment even if current routing changed.

Without a stable event ID:

- Receipt IDs distinguish server receptions.
- Retrying the same internal receipt can be idempotent.
- Independent broker redeliveries cannot reliably be recognized as one event.
- Value/time fingerprints are not a safe replacement.

### H.6 Reassignment and delayed observations

Recommend **first-acceptance routing**, preserving the existing “new observations follow current mapping” direction.

- Previously accepted observations retain their original assignment.
- An unseen observation received after reassignment uses the assignment current at acceptance.
- Its provider measurement time remains unchanged, even if older than the assignment activation.
- Assignment effective time therefore describes routing decisions, not where a device physically measured in the past.
- No automatic replay into both zones.
- Event-time routing would be a different contract requiring historical deployment/location evidence.

On reassignment, close the old assignment and append the new one atomically. Preserve acquisition checkpoints and pending windows. Explicit progress reset remains separately requested.

### H.7 Multi-instance coordination

Add mapping leases with fencing:

1. Claim/renew work in a short transaction and obtain an incremented fence.
2. Fetch HTTP data outside that transaction.
3. Before inserting, lock/validate the mapping ownership and assignment.
4. Reject stale fences.
5. Advance checkpoints only under the same current fence.
6. Mapping edits use the same coordination rules.

Use database time for lease decisions. A worker that loses ownership cannot continue committing rows or progress.

This addresses IoTLab ingestion ownership. It does not make existing Agentic scheduling or Telegram delivery exactly once across replicas. Those retain a single-active-worker operational restriction until separately verified coordination exists.

## I. Source-selection and mixed-source semantics

### I.1 Recommended compatibility policy

Keep **`SHARED_V1`** as the operational interpretation for this task. The name is a documented semantic identifier, not a new zone mode.

| Consumer | Existing/shared behavior to preserve | Source-specific alternative | Explicit merge alternative |
|---|---|---|---|
| Latest | Maximum `(record_at,id)` across the logical Sensor’s readings. | Same ordering within selected stream. | Defined aggregation across selected streams; result carries all contributors. |
| Raw history | Every matching row in ascending time/ID, with BE-002 bounds. | Filter by stream and original authorized destination. | Raw history remains raw; merged series is a distinct response. |
| Hourly average | Arithmetic mean of all rows in the hour. | Mean within one stream. | Example: average each stream’s mean equally; requires an explicit rule. |
| Consecutive N | Last N readings of the logical Sensor, regardless of source. | Last N of the selected stream. | Requires a defined sequence of merged samples; raw rows cannot silently stand in for it. |
| Alert creation | Current event/rule behavior and zone/HARD/type deduplication. | Requires an explicitly selected operational stream policy. | Requires complete evaluation and recovery semantics. |
| Recovery | Current qualifying normal reading can resolve the relevant open alert without N normal readings. | Recovery must use the same selected source policy. | Recovery must use the same merge rule as creation. |
| Deterministic analysis | Existing shared series and Java quality gates. | Analyze selected source’s series. | Analyze an explicitly constructed series with documented alignment/missing-data rules. |
| AI evidence | Shared selected values, now with contributor provenance and unknowns. | Explain selected stream and selection basis. | Explain merge algorithm and contributors; never present an aggregate as one device’s raw reading. |

No transport receives automatic priority.

Source-specific diagnostic endpoints do not change operational selection for alerts or AI. Any later selected-source/merge policy must activate coherently for latest, trends, alerts, deterministic analysis and evidence.

### I.2 Synthetic overlapping-source example

Use synthetic test thresholds `min=30`, `max=70`, solely as fixtures:

```text
10:00 IoTLab: 20
10:10 MQTT:   50
10:20 IoTLab: 25
```

Expected:

| Interpretation | Result |
|---|---|
| Shared latest | `25` from IoTLab at 10:20. |
| Shared hourly mean | `(20+50+25)/3 = 31.666…`. |
| IoTLab-only mean | `22.5`. |
| Equal weighting of per-source means | `(22.5+50)/2 = 36.25`. |
| Shared dry alert, N=2 | No creation: last two readings are `50,25`. |
| IoTLab-only dry alert, N=2 | Would qualify from `20,25`, if that separate policy were approved. |

For N=1, the dry reading can create the alert under current behavior. A later qualifying normal MQTT reading can recover it.

This example shows why source filtering and merging are behavior changes, not merely provenance fields.

### I.3 Important compatibility qualifications

- Current N=1 uses the supplied reading; N>1 loads the chronological recent-N set. Delayed observations can therefore produce event/set differences.
- IoTLab evaluates a newest saved row after its qualifying completed window, rather than calling alerts for every historical row.
- Duplicate-only replay can reach the existing guarded IoTLab alert hook.
- `SENSOR_FAULT` is currently zone/type-of-alert scoped, not device scoped.
- New identity metadata must not silently change any of these behaviors.

Record them in regression tests. Changes belong in a separately approved alert-policy revision.

### I.4 AI evidence contract

For each selected metric, include:

```text
requestedZoneId / zoneCode / farmId
sensorType / sensorId
readingId / value / observedUnit
recordAt / timeBasis
providerId / nodeId / streamId / assignmentId, where known
identityAssurance
selectionSemantics
unknownProvenanceCount / mixedSourceIndicator
```

For derived results, retain the bounded list of contributing reading IDs, range, source counts and algorithm/threshold-policy identifiers in stored evidence. Send a concise aggregate to the model.

Collect database evidence in a consistent read snapshot. Finish that transaction before weather, embeddings or LLM calls.

Exact-zone matching is an invariant in addition to farm authorization: another zone in the same farm is not interchangeable evidence.

## J. API/DTO and FE-004 impact

### J.1 Existing API compatibility

Preserve existing responses and field names:

- `SensorReadingResponse(id,sensorId,value,recordAt,source)`.
- Overview metric `recordedAt`.
- Nullable provenance.
- Existing nine sensor types and Soil S1 statuses.
- Optional `soilProfile` and cadence.
- BE-002 successful arrays, database `cap+1`, whole-request overflow rejection and authorization.
- Existing conversation APIs and Governance/FE-003 contracts.

Do not add mandatory fields to existing responses.

### J.2 Proposed new DTOs

| DTO | Main fields |
|---|---|
| `SourceProviderResponse` | Internal ID, code, adapter kind, display name, retirement state. |
| `SourceNodeResponse` | ID, provider ID, station/device kind, external ID, display name. |
| `MeasurementSourceResponse` | Stream ID, provider/node identity, external channel identity, SensorType. |
| `SourceAssignmentResponse` | Assignment/version, stream, Sensor, zone/farm, effective interval, expected unit/topic. |
| `ReadingProvenanceResponse` | Known identities, assignment, reception/measurement basis, assurance and explicit unknown fields. |
| `SourceHealthResponse` | Server time, last reception/observation, age, mapping errors/blocking and observed cadence. |
| `SourceReadingResponse` | Existing reading values plus nested provenance. |

Health is derived from acquisition/progress evidence. Do not duplicate persisted `stale`, `healthy`, `running` and enabled flags across registry records.

### J.3 Proposed endpoint surface

Subject to separate API approval:

| Endpoint family | Authorization |
|---|---|
| `/api/v2/admin/source-providers` | ADMIN registry operations. |
| `/api/v2/admin/source-nodes` | ADMIN registry operations. |
| `/api/v2/admin/source-streams` | ADMIN registry operations. |
| `/api/v2/admin/source-streams/{id}/assignments` | ADMIN; both old and new destinations validated. |
| `/api/v2/zones/{zoneCode}/sources` | ADMIN/OWNER, exact zone and farm scope. |
| `/api/v2/zones/{zoneCode}/sensors/{type}/readings` | Scoped richer history, optional stream filter, existing bounded-history rules. |
| `/api/v2/zones/{zoneCode}/sensors/{type}/latest` | Scoped richer latest, optional stream filter. |

New administrative lists should be paginated and bounded. New validation errors should use a documented safe module envelope; do not redefine existing global errors.

Legacy IoTLab admin routes remain bound to the original provider namespace. Other providers use the new contract, avoiding ambiguous interpretation of an old request containing only numeric station/stream IDs.

Retirement replaces destructive deletion of identity-bearing configuration. The precise legacy DELETE compatibility behavior requires approval.

### J.4 FE-004

Antigravity would need:

- Optional nested provenance types and source labels.
- Provider/station/device/stream distinctions.
- Explicit unknown and routing-only identity states.
- Source assignment/history presentation.
- Per-source health and optional diagnostic series.
- ADMIN mapping/version-conflict flows.
- Clear indication when an operational value is shared or mixed-source.

Existing FE-002 components remain usable with existing APIs. They already accept nullable source and Soil S1 `NO_TARGET`; null must not become MQTT.

Confirmed frontend references: [sensor types, lines 25–42](https://github.com/itzkoi-ctu/duricare-frontend/blob/effc58d97ade83b1979ec0d168adf2a5996a95ee/src/types/sensor.ts#L25), [overview types, lines 3–63](https://github.com/itzkoi-ctu/duricare-frontend/blob/effc58d97ade83b1979ec0d168adf2a5996a95ee/src/types/overview.ts#L3), [provenance formatting, lines 221–247](https://github.com/itzkoi-ctu/duricare-frontend/blob/effc58d97ade83b1979ec0d168adf2a5996a95ee/src/utils/metricLabels.ts#L221)

No dashboard redesign or frontend implementation is included.

## K. Security and tenancy boundaries

| Boundary | Required design |
|---|---|
| MQTT broker | Independent device credentials, TLS and explicit publish ACLs. Backend subscribes with its own permissions. No shared-device credential assumption. |
| Device attribution | Verify signed device identity against registry binding; payload `deviceId` alone is untrusted. |
| IoTLab credentials | Isolated per-provider clients and token caches; server-managed configuration references. |
| Destination | Trusted assignment selects internal Sensor/zone. Payload/topic/external metadata cannot create or choose an arbitrary farm destination. |
| ADMIN mapping | Validate old/new zones, Sensor type/unit and provider membership; require expected assignment version and reason. |
| OWNER reads | Repository-level filtering through reading destination/authorized assignment. Never list all history of a stream that previously served another farm. |
| EXPERT | Deny operational registry, sensor and AI data access consistently with current restrictions. |
| Cross-zone AI | Every evidence item must match the exact requested zone, even within one farm. |
| External identifiers | Bound length, reject controls, compare opaque IDs exactly and parameterize SQL. |
| Provider endpoints | Server-managed allowlisted endpoints; no arbitrary client-supplied URLs or redirected credential forwarding. |
| Logging | IDs and safe error codes; no credentials, signatures, payload dumps or provider response bodies. |
| Database privacy | Backend-only access to registry/state/evidence. Verify effective grants/RLS under the actual runtime role; do not infer user scoping from RLS alone. |
| Notifications | Derive zone attribution from persisted destination. Recipient authorization requires a separate verified delivery contract. |

Existing authorization already distinguishes operational ADMIN/OWNER from EXPERT and creates farm-scoped scheduler identity. Preserve it. [CurrentUserContext.java, lines 48–109](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/auth/CurrentUserContext.java#L48)

No credentials, real environment files, deployment configuration or broker settings were inspected or changed.

## L. Zero-data-loss migration and rollback plan

“Zero data loss” here means preserving existing persisted data and acquisition progress. It does not assert that previously suppressed provider observations can be recovered without provider retention/evidence.

### L.1 Expand

After implementation and migration approval:

- Add nullable acquisition/configuration fields and new tables.
- Keep the original global `(source,external_id)` constraint.
- Keep the original mapping stream-ID uniqueness.
- Do not activate additional provider namespaces or colliding observations.
- Release a bridge application capable of understanding both schema generations.
- Ensure its JPA metadata will not recreate the obsolete full unique constraint after the later switch.

Existing startup code explicitly demands the full unique constraint. That checker must be revised before switching. An index-only replacement is insufficient for the old image. [IotLabDatabaseSafety.java, lines 24–31](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabDatabaseSafety.java#L24)

### L.2 Backfill only verified configuration

Prepare a human-reviewable mapping manifest:

```text
existing mapping ID
provider namespace
station/stream external identifiers
new internal node/stream IDs
current destination
new assignment ID
original checkpoint/progress values
```

Create current assignments from the verified configuration at cutover time. They do not establish historical deployment intervals.

Preserve byte/value equality of:

- Every original reading field.
- Existing Sensor IDs.
- Mapping IDs and checkpoint/pending values.
- Progress failure/blocking/restart state.
- Alerts and conversations.

Default historical reading backfill: **none**.

### L.3 Legacy replay ambiguity

Before accepting a scoped IoTLab observation, examine any unresolved legacy row with the same legacy source/external ID.

- If independent retained evidence proves its stream identity, a separately approved enrichment can bind that original row to the stream.
- Matching the current Sensor, timestamp or present mapping is insufficient by itself.
- Without proof, report `LEGACY_IDENTITY_AMBIGUOUS`.
- Preserve pending work and do not mark that window successfully consumed.
- Do not silently treat the candidate as either a duplicate or a new observation.

This is an information limit: an unscoped historical ID cannot be safely disambiguated by schema alone.

Once a verified legacy row is bound, legitimate same-ID observations in other streams can be inserted independently.

### L.4 Validate

Using approved isolated fixtures first, then separately authorized target checks:

- Counts and original-column checksums match.
- No duplicate logical Sensors or orphan state rows.
- Same-provider FKs and destination tuples agree.
- Every scoped new row has a valid assignment.
- New unique indexes are valid.
- Pending work resumes from its existing bounds.
- Unknown legacy provenance remains unknown.
- Old REST contract fixtures remain identical.

### L.5 Switch

Requires a coordinated write-stop window and explicit human approval:

1. Stop/fence legacy writers.
2. Validate bridge compatibility and target schema.
3. Install scoped and legacy partial uniqueness.
4. Remove obsolete global constraints.
5. Enable scoped writers only when all required adapters/consumers are ready.
6. Resume preserved pending work.
7. Validate fixture-derived acceptance checks under the separately approved release scope.

Do not run old and scoped writers concurrently after global uniqueness is removed.

### L.6 Contract and rollback

| State | Rollback limit |
|---|---|
| Additive expansion, legacy writes only | Old image may remain compatible, subject to tested startup/JPA behavior. |
| Scoped constraints installed | Original image fails its uniqueness checker or may attempt incompatible DDL. Use the tested bridge image. |
| Legitimate duplicate legacy pairs now exist across streams | Restoring the old full unique constraint is impossible without conflicting with valid data. |
| New assignments/evidence exist | Retain them on rollback; do not delete metadata or rewrite readings. |

After scoped activation, prefer a compatible bridge/forward fix. Full database restoration is a human-operated recovery action that must account for all observations received since backup.

No automatic down migration is proposed.

## M. Deterministic PostgreSQL/unit/integration test matrix

**Every test below is proposed and NOT RUN in this phase.**

Use fixed clocks, synthetic data, mocked transports/providers and guarded disposable PostgreSQL. Never load the development/production environment to run these tests.

| ID | Synthetic case | Acceptance assertion |
|---|---|---|
| T01 | Scenario A: provider A, two stations/four streams/two farms | Exact Sensor/zone/farm destinations and independent checkpoints. |
| T02 | Two independently authenticated providers | Separate client/token state; one provider’s 401 cannot invalidate the other. |
| T03 | Providers reuse station/stream/observation IDs | Both observations persist once under different internal stream IDs. |
| T04 | Distinct streams reuse an observation ID | Both persist; replay remains idempotent per stream. |
| T05 | Same-provider duplicate raw stream ID with current API | Reject ambiguous addressing before acquisition. |
| T06 | MQTT devices A/B/C and three zone topics | Each metric reaches only its authorized assignment. |
| T07 | Topic and payload disagree | Reject before lookup, persistence or alerts. |
| T08 | Device A signs/publishes as zone B | ACL fixture denies publish or signature/assignment verification rejects. |
| T09 | Payload claims device B using device A’s key | Reject; zero writes and alerts. |
| T10 | Two signed devices share zone/type/topic | Distinct streams, one logical Sensor, preserved device attribution. |
| T11 | Unsigned legacy MQTT | Normal receive-time processing; routing-only provenance; no invented device/event ID. |
| T12 | Repeated stable MQTT event ID | One row per metric stream; no duplicate per-reading alert invocation. |
| T13 | Two unsigned identical deliveries | Remain separate receptions; no false exactly-once assertion. |
| T14 | Concurrent duplicate submissions | Barrier-synchronized transactions commit exactly one canonical observation. |
| T15 | First transaction aborts | Retrying inserts successfully; no poisoned transaction/checkpoint. |
| T16 | Crash after reading commit, before checkpoint | Replay inserts no duplicate and resumes pending work. |
| T17 | Same key, changed value/time | Conflict outcome; original row unchanged. |
| T18 | Delayed observation | Preserved measurement time; shared latest remains newer by time/ID. |
| T19 | Reassignment A→B, then old-ID replay | Original row remains A; unseen ID follows approved first-acceptance routing. |
| T20 | In-flight reassignment race | Stale assignment/fence cannot commit a new row. |
| T21 | Disable/re-enable mapping | No acquisition while disabled; history preserved; progress resumes without implicit reset. |
| T22 | Lease expires; second worker takes ownership | Stale worker cannot insert or advance progress. |
| T23 | Null-source history | Original fields unchanged; no MQTT/device inference. |
| T24 | Ambiguous legacy external ID | Explicit blocked/partial outcome; no checkpoint success or speculative insert. |
| T25 | Verified legacy enrichment | Original reading ID/value/time/destination unchanged; replay resolves to it. |
| T26 | N=1 mixed-source dry/normal sequence | Existing creation and immediate recovery behavior preserved. |
| T27 | N=2 sequence `20,50,25` | Shared dry alert not created; source-only diagnostic result distinguished. |
| T28 | Equal observation timestamps | Latest uses ID tie-break; REST history ascending time/ID. |
| T29 | Hourly average example | Shared `31.666…`, source-only `22.5`, proposed equal-source merge `36.25`. |
| T30 | Delayed Hard Alert event | Characterize N=1 and N>1 event/set behavior separately; no silent policy change. |
| T31 | Exact-zone AI within same farm | Every reading/evidence reference matches the requested zone. |
| T32 | Cross-farm AI/source history | Denial before data retrieval; no provider-wide history leakage. |
| T33 | ADMIN/OWNER/EXPERT/anonymous | Authorized success and exact denial/ownership behavior for every new route. |
| T34 | Database mismatch tuples | Reject wrong provider/node, stream/type, assignment/Sensor and zone/farm combinations. |
| T35 | Duplicate logical Sensor fixture | Migration stops atomically; no merge, deletion or reassignment. |
| T36 | State-table orphan fixture | FK validation fails safely; existing rows preserved. |
| T37 | Query plans on representative dense/skewed fixtures | Database limits and ordering verified; indexes assessed with `EXPLAIN`; no load-all/slice. |
| T38 | BE-002 boundary/overflow cases | Inclusive bounds, exact cap, cap+1 rejection and existing safe errors preserved. |
| T39 | Mixed-version expansion | Old writer plus bridge in legacy mode remain compatible. |
| T40 | Original image after scoped switch | Explicitly reject unsafe rollback; verify bridge recovery. |
| T41 | Partial migration/schema drift | Fail closed and roll back migration transaction. |
| T42 | Original data preservation | Counts and original-column checksums identical before/after migration. |
| T43 | Evidence persistence | Stored IDs match selected rows; old alerts/messages remain unchanged. |
| T44 | Notification attribution | Mock notification uses persisted zone; global recipient limitation is explicit. |
| T45 | IOT-003 regressions | Existing validator/listener, two-station, disabled/reassigned mapping and history tests retained. |
| T46 | IoTLab recovery regressions | Exact milliseconds, inclusive replay, partial pages, dense timestamps and BLOCKED/reset behavior preserved. |

Concurrency tests must exercise the real transactional writer proxy. The historical IOT-003 JPA harness explicitly shares fixture transactions and does not prove `REQUIRES_NEW` races. [IotLabRoutingRepositoryIntegrationTest.java, lines 25–31](https://github.com/itzkoi-ctu/duricare-backend/blob/fa5c1306fdac26c85e63417c265628aec32324e7/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabRoutingRepositoryIntegrationTest.java#L25)

Future execution must report unit/mock, PostgreSQL, skipped and live cases separately. Missing disposable DB configuration is a skip, not a pass.

## N. Implementation work packets and dependency ordering

All packets remain **proposed**. Each requires approved scope/base/workspace, implementation review and separate commit/push authorization.

Path prefixes below identify exact proposed file locations:

```text
M = E:/CTU/LuanVan/duricare-backend/DuriCare
J = M/src/main/java/ctu/project/DuriCare
T = M/src/test/java/ctu/project/DuriCare
```

### IOT-004A — Additive domain and compatibility bridge

**Dependencies:** Human schema decisions; approved isolated workspace.

Proposed new files:

```text
J/device/source/SourceProvider.java
J/device/source/SourceNode.java
J/device/source/SourceStream.java
J/device/source/SourceAssignment.java
J/device/source/SourceProviderRepository.java
J/device/source/SourceNodeRepository.java
J/device/source/SourceStreamRepository.java
J/device/source/SourceAssignmentRepository.java
J/device/source/ISourceRegistryService.java
J/device/source/SourceRegistryService.java
J/device/source/ISourceRoutingService.java
J/device/source/SourceRoutingService.java
J/device/source/SourceSchemaCheck.java
J/device/source/SourceIdentityProperties.java
M/src/main/resources/db/iot-004-expand.sql
T/device/source/SourceSchemaMigrationTest.java
T/device/source/SourceRoutingServiceTest.java
```

Existing files affected:

```text
J/device/entity/Sensor.java
J/device/entity/Zone.java
J/device/entity/SensorReading.java
J/device/entity/Alert.java
J/agent/conversation/AgentMessage.java
J/device/service/ZoneService.java
J/device/iotlab/IotLabDatabaseSafety.java
J/device/iotlab/IotLabStreamMapping.java
J/device/iotlab/IotLabMappingProgress.java
J/device/iotlab/IotLabHealthNotificationState.java
J/device/iotlab/IotLabRunLog.java
```

Acceptance: T23, T34–T36, T39, T41–T42. Original constraints remain active. No scoped acquisition or operational selection change.

**Human gate:** Exact schema, immutability/CRUD restrictions and bridge compatibility.

### IOT-004B — IoTLab provider and observation identity

**Dependencies:** A; approved provider namespace and legacy-ambiguity policy.

New files:

```text
J/device/source/IIngestionIdentityService.java
J/device/source/IngestionIdentityService.java
J/device/source/IdempotentReadingWriter.java
J/device/iotlab/IotLabClientRegistry.java
T/device/source/IngestionIdentityServiceTest.java
T/device/source/SourceReadingConcurrencyTest.java
T/device/iotlab/IotLabProviderIsolationTest.java
```

Existing files affected:

```text
J/device/iotlab/IotLabClient.java
J/device/iotlab/IotLabConfig.java
J/device/iotlab/IotLabIngestService.java
J/device/iotlab/IotLabReadingWriter.java
J/device/iotlab/IotLabPoller.java
J/device/iotlab/IotLabMappingService.java
J/device/iotlab/IotLabStreamMappingRepository.java
J/device/iotlab/IotLabMappingProgressRepository.java
J/device/iotlab/IotLabAlertService.java
J/device/iotlab/IotLabStats.java
J/device/iotlab/IotLabRunLogService.java
J/device/iotlab/IotLabHealthService.java
```

Acceptance: T01–T05, T14–T25, T45–T46.

Compatibility: Preserve poller recovery algorithms and legacy-provider API. Scoped activation remains off until E.

**Human gate:** Provider addressing evidence, reassignment semantics, lease/fence behavior and checkpoint-preservation proof.

### IOT-004C — MQTT device identity and trusted routing

**Dependencies:** A/B shared identity writer; approved firmware/broker envelope contract.

New files:

```text
J/device/mqtt/MqttIdentityAdapter.java
J/device/mqtt/MqttEnvelopeVerifier.java
T/device/mqtt/MqttIdentityAdapterTest.java
T/device/mqtt/MqttEnvelopeVerifierTest.java
```

Existing files affected:

```text
J/device/dto/SensorRequest.java
J/device/mqtt/MqttMessageListener.java
J/device/service/ISensorIngestService.java
J/device/service/SensorIngestService.java
T/device/mqtt/MqttMessageListenerTest.java
T/device/mqtt/MqttRoutingValidatorTest.java
```

`MqttRoutingValidator.java` should remain unchanged unless an approved test demonstrates a required adaptation. `MqttConfig.java` needs changes only if approved reception/acknowledgment behavior requires them.

Acceptance: T06–T17, T20, T23, T45.

Compatibility: Existing topic grammar and unsigned legacy operation remain explicit. No broker/firmware deployment is included.

**Human gate:** Device signatures, event-ID generation, key rotation, ACL test vectors and legacy cutover policy.

### IOT-004D — Provenance queries, alerts, AI and API

**Dependencies:** A–C contracts; approved API and evidence schema.

New files:

```text
J/device/source/SourceDtos.java
J/device/source/SourceAdminController.java
J/device/source/ZoneSourceController.java
J/device/source/SourceReadingQueryService.java
J/device/source/SourceEvidenceAssembler.java
T/device/source/SourceApiAuthorizationTest.java
T/device/source/SourceSelectionCompatibilityTest.java
T/agent/service/SourceEvidenceIsolationTest.java
```

Existing files affected:

```text
J/device/repository/SensorReadingRepository.java
J/device/service/SensorReadingQueryService.java
J/device/service/OverviewService.java
J/device/service/SoilProfileService.java
J/device/analytics/MoistureTrendService.java
J/device/alert/HardAlertRuleEngine.java
J/agent/tool/SensorDataTool.java
J/agent/tool/SensorSnapshot.java
J/agent/service/AssessmentEvidenceService.java
J/agent/service/AgentChatService.java
J/agent/conversation/AgentConversationService.java
J/agent/scheduler/AgenticAlertScheduler.java
```

Acceptance: T26–T33, T37–T38, T43–T44.

Compatibility: `SHARED_V1` stays operational. Source-specific reads are diagnostic. No new merge or priority policy activates.

Threshold policy, deterministic analyzer mathematics and the single tool registry can remain unchanged.

**Human gate:** DTOs/endpoints, evidence retention, exact-zone checks and named alert-compatibility results. FE-004 remains Antigravity-owned.

### IOT-004E — Migration rehearsal and activation readiness

**Dependencies:** A–D accepted; no partial consumer activation.

Proposed files:

```text
M/src/main/resources/db/iot-004-switch.sql
T/device/source/SourceIdentityRolloutIntegrationTest.java
T/device/source/SourceIdentityRollbackTest.java
M/docs/iot-004/IOT-004-IMPLEMENTATION-REPORT.md
M/docs/iot-004/IOT-004-ROLLOUT-PLAN.md
```

Also produce the separately reviewed shared-doc/thesis delta; do not edit it incidentally during another packet.

Acceptance: Complete T01–T46 matrix, actual regression totals, migration preservation, mixed-version and rollback rehearsal.

**Human gates:** Exact implementation diff; commit/push; human-created PR/merge; then separately approved target migration/release procedure.

No packet changes Actions, Compose or Oracle infrastructure. Existing automatic CI/CD triggers remain unchanged.

## O. Human decision questions and unresolved evidence

The design is complete enough for review. These decisions gate implementation:

| Decision | Recommendation |
|---|---|
| Domain/schema alternative | Four registry/routing tables with direct nullable reading acquisition references. |
| Canonical observation identity | Stream-scoped external ID; no mapping/zone component. |
| Stream fan-out | One destination at a time for IOT-004. |
| Reassignment timing | First-acceptance routing; preserve acquisition progress; never move an existing observation. |
| Operational source semantics | Preserve `SHARED_V1`; introduce no transport priority or implicit merge. |
| Historical unknown IDs | Keep unknown; block ambiguous replay pending evidence. |
| MQTT device assurance | Broker ACLs plus signed envelope for authenticated attribution; explicit unsigned legacy path. |
| Zone/Sensor reassignment | Restrict changes that would reinterpret existing history or tenancy. |
| API | Add v2 provenance/source routes; preserve old response bodies. |
| Notification scope | Confirm whether the existing shared Telegram recipient is acceptable; otherwise authorize a separate delivery-isolation contract. |
| ADR synchronization | Record the newer normal-operational-source decision separately, preserving historical SAVE-ONLY records. |

Unresolved evidence:

- Provider guarantees for external ID uniqueness/reuse/corrections.
- Ability to address station-local duplicate stream IDs through any future provider protocol.
- Historical observation-to-stream/routing manifests.
- Actual duplicate Sensor rows, constraints, indexes and state-table orphans.
- Real device credentials, firmware event-ID persistence, signature support and broker ACLs.
- Production database version, grants, schema state and restore evidence.
- Multi-instance Agentic scheduling and notification delivery guarantees.
- Crop/calibration validity, which is outside this software identity design.

None of these unknowns was filled with production probes or inferred identity.

## P. Verification state and inspection limitations

| Check | Result |
|---|---|
| Approved commit objects and tree identities | **PASS — local Git verification.** |
| Repository-origin identity | **PASS — configured origins match supplied repositories.** |
| Approved documentation and contract blob/hash identification | **PASS.** |
| Relevant backend/frontend immutable source inspection | **Completed.** |
| Existing Git status/index/worktree inventory | **Inspected read-only; existing work retained.** |
| Application files changed by this task | **None.** |
| Documentation/test/migration files created | **None.** |
| Unit/integration/PostgreSQL tests | **NOT RUN — design-only scope.** |
| SQL execution/application startup | **NOT RUN.** |
| IoTLab/MQTT/Telegram/LLM/weather calls | **NOT RUN.** |
| Production inspection/deployment | **NOT RUN.** |
| Branch/worktree/stage/commit/push/PR/Project changes | **None.** |

Initial Git status calls emitted fsmonitor daemon warnings; subsequent read-only status checks disabled fsmonitor and succeeded. No cleanup or repair was performed.

Historical IOT-003 evidence reports 156 distinct focused passes after reconciling its PostgreSQL rerun. Those results were read as historical evidence, not rerun or claimed as IOT-004 verification. They do not prove concurrent writer races, live ACLs or production readiness.

The PostgreSQL design review used the [supabase-postgres-best-practices skill](C:/Users/default.LAPTOP-9T9UMS3I/.codex/plugins/cache/openai-curated-remote/supabase/1.0.0/skills/supabase-postgres-best-practices/SKILL.md) and primary PostgreSQL documentation. No Supabase service connection was made.

**IOT-004 DESIGN COMPLETE — HUMAN SCHEMA/API DECISION REQUIRED**
