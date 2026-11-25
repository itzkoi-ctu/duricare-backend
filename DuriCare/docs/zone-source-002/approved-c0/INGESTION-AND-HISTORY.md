# Acquisition authority and before/after flows

All “current” claims bind backend d21a3d102996c511a56b0d39069da990b3c14d21,
not a deployed image. Proposed behavior is not implemented or runtime verified.

## MQTT current and retained

```mermaid
flowchart TD
 T[Configured topic + unsigned payload] --> V[Three levels, filter and exact payload Zone]
 V --> Z[Resolve existing Zone.code then Sensor type]
 Z --> M{Metadata ON and exactly one eligible legacy MQTT assignment?}
 M -->|Yes| W[Stream lock + assignment guard + provenance insert]
 M -->|None or metadata OFF| L[Legacy save with unknown provenance]
 M -->|Ambiguous or stale error| E[Reject/log safely; no legacy retry]
 W --> H[Hard Alert then shared consumers]
 L --> H
```

Eligible query includes provider configRef=legacy-mqtt, nonretired provider and
stream, nodeId=null, exact topic, Sensor, open assignment. It does not identify a
publisher. Subscription remains configured filter, default validator fallback
durian/+/sensors; application.yml itself requires MQTT_TOPIC_FILTER.
Device timestamp is ignored, server metric-processing time used. Three metrics
are independent writes. No MQTT event ID, signed envelope or dedup guarantee.
New proposal only adds command-time ambiguity serialization; no ingest kill
switch, topic expansion, unsigned break or writer activation.

## IoTLab current and retained

```mermaid
flowchart TD
 A[Enabled mappings + not BLOCKED] --> B[Resume pending window before new window]
 B --> C[Per-stream HTTP fetch outside write transaction]
 C --> D[Parse ID, result, unit, provider result time]
 D --> E{Metadata ON and mapping explicitly bound?}
 E -->|No| L[Legacy IOTLAB source/external-ID writer]
 E -->|Yes| P[Verify provider legacy-iotlab + station + stream + assignment]
 P --> W[Lock stream then mapping; version/enabled/assignment guard]
 W --> R[Idempotent per-observation write or previous reading]
 L --> Q[Existing complete-window checkpoint/progress policy]
 R --> Q
 Q --> H[Existing optional Hard Alert hook; shared queries/AI unchanged]
```

One global injected IoTLab client/token context remains. Provider-qualified
registry does not add independent acquisition clients. Mapping streamId is
still globally unique in legacy mapping; provider namespaces do not remove
that limitation. Distributed ownership/fence columns are not an implemented
lease. Only metadata writes check current mapping version in the writer.
Disabled mapping suppresses future poller selection; a network request already
dispatched is not cancelled. Old legacy writer may still commit if in flight;
do not bind/adopt it without a stopped/drained worker.

Bound mapping identity cannot change through the old PUT/DELETE. New command
can bind an exact existing disabled mapping atomically with initial assignment;
it cannot create a mapping, reset progress, clear BLOCKED, change station/raw ID
or move an IoTLab stream across targets. New and old route API adoption differs:
old API can reassign target under first-acceptance semantics; new wizard returns
ZS_HANDOFF_REVIEW_REQUIRED for a different historical target. UI does not invoke
the old API to evade this boundary.

## Transition table

| Event relative to switch | Retained/proposed result |
| --- | --- |
| Exact previously accepted IoTLab external ID | Compare content and return original reading/destination; no reparenting |
| Unseen old measurement accepted under same-target new assignment | Original resultTime, current acceptance assignment; no invented event-time location |
| Selected old MQTT route writer races close | Stream lock linearizes; either pre-close commit or stale-assignment rejection |
| MQTT route lookup sees no open route | Legacy save remains possible; cannot call this “stop receiving” |
| Metadata IoTLab worker with old mapping version | Reject stale; do not advance a failed/incomplete checkpoint |
| Pending/BLOCKED when reactivating | Retained; explicit true only changes enabled, not progress |
| Metadata-OFF/old image bound worker | Not proven safe; drain before enablement |
| Disabled/retired assignment has historic readings | Readable within original scope; not evidence new/current assignment receives data |
| Legacy unknown row latest in Sensor | Still participates SHARED_V1; cannot prove a named stream received it |

Closing is half-open routing interval, not a physical measurement deployment.
Database precision is microseconds; establish one switch timestamp strictly
after old effectiveFrom, otherwise409 ZS_ASSIGNMENT_TIME without writes. No
synthetic future timestamp to force it. Clock ties/rollback are tested later.

## Consumers

No source priority, automatic source filtering, simulation mode, new averaging,
threshold or alert recovery rule. Preserve latest across sources, inclusive
history behavior, hourly aggregation, consecutive-N/Hard recovery, deterministic
analysis and Agentic processing. New evidence is diagnostic only. Retained
operational source model supersedes historical SAVE-ONLY description in older
shared snapshot sections; historical rice-field data is not calibration or
durian agronomy proof. No automatic policy reversal or external probe.
