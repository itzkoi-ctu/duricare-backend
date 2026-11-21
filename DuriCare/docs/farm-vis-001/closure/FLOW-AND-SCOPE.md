# FARM-VIS-001 flow and closure boundaries

```mermaid
flowchart LR
  F[Farm / authorization boundary] --> Z[Zone / stable numeric ID and exact code]
  Z --> L[Relative layout placement]
  Z --> S[Logical Sensor / type and unit]
  P[Provider namespace] --> N[Optional station/device metadata node]
  P --> T[Source stream / acquisition channel]
  N --> T
  T --> A[Versioned assignment]
  A --> S
  A --> R[Reading provenance when acquisition bridge applies]
  S --> R
```

Layout save is a full geometry snapshot with an exact UUID/request-hash receipt.
New layout version/expectedVersion/appliedVersion are decimal STRINGS; source
assignment versions remain JSON numbers. A layout receipt confirms its applied
snapshot, not the current head after another write. A timeout does not prove
rollback. Reuse the same UUID/body; never reset history to simulate recovery.

Zone creation/edit is a separate existing API. Creation provisions its representative
Tree and three logical Sensors; it remains unplaced until a layout write. FARM_VIS
does not infer physical area units from rectangles, update firmware, create physical
device identities or implement a cross-Farm/code rename workflow. Growth-stage and
normal sensor/alert/AI semantics remain existing contracts.

Source assignment identifies where one acquisition stream routes. More than one
stream may target one logical Sensor. A successful assign does not imply an atomic
exclusive swap, online telemetry, publisher authentication, adapter connectivity or
physical sensor installation. REGISTRY_ONLY is an acquisition-support result, not
an adapterKind; actual ProviderRequest accepts MQTT/IOTLAB_HTTP. Topic validation
uses the configured three-level exact-zone contract and does not authenticate senders.

ADMIN operates layout/registry/assignments. OWNER reads own Farm layout and permitted
Zone/sensor/history routes. OWNER cannot read foreign Farm layout, operation receipts,
global registry or submit layout/Zone/assignment mutations. HTTP401/403 must be
captured directly; UI redirects/guards alone are a separate UI acceptance result.
Disabled/stale OWNER sessions retain OWNER-001 behavior; no new auth policy here.

Metadata OFF currently explains SOURCE_METADATA_DISABLED. Metadata ON also enables
MqttIdentityAdapter and bound IotLabAcquisitionBridge, registration/routing/binding
and readiness checks; it affects more than UI discovery. Existing snapshot has zero
registry records, zero bound mappings and IOTLAB_ENABLED=false. Fresh preflight must
recheck this before enablement. Existing unbound mappings retain legacy acquisition;
synthetic provider uses a nonlegacy configRef and no mapping. Its fixture must stay
REGISTRY_ONLY, with zero readings and closed assignment at completion.

Source scoped writer stays false; never run iot-004-switch.sql or remove the legacy
unique(source,external_id). FARM_VIS flag, RAG/import gates, TLS/topology, network,
mounts and current image remain unchanged. Tests with fake transports/disposable PG
do not certify telemetry or an actual deployed-image rollback.

Closure classifications proposed for one HUMAN review: direct HTTP auth, live exact
replay/receipt and metadata-only assignment are required in this phase. Controlled
lost-response and in-flight404 are local harness/PG evidence; LIVE NOT RUN unless
separately approved. Actual-image rollback and real MQTT/IoTLab/physical-device
lifecycle remain release/FARM-VIS-002 gates. No change of a pending gate to PASS.

Final runtime proposal is metadata ON persistently, scoped writer OFF, synthetic
fixture retained/unassigned. This state is NOT GRANTED yet. If HUMAN accepts only
temporary enablement with final OFF, amend the execution record before execution
and keep normal source-management enablement pending. No silent final-state choice.
