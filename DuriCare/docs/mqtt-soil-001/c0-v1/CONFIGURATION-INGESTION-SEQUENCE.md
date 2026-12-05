# Proposed configuration and ingestion sequences

## ADMIN provisioning and source setup

1. HUMAN approves exact C0; separately authorizes clean isolated implementation workspace. No provisioning done here.
2. Local implementation proves OFF-before-expansion, disposable migration and ON-after-expansion, then reviews image.
3. Later operator inventories target identity/roles/catalog and obtains separate migration/enablement approval.
4. New isolated TEST-WOKWI-SOIL Zone via existing ADMIN flow; existing Zone creation makes only three old Sensors.
5. New PUT for each chemistry type/unit/reason. Natural key retry; GET Sensors after an uncertain response.
6. Register topic streams under active legacy-mqtt provider, all eight types if sending eight metrics.
   Explicit external IDs e.g. WOKWI-SOIL-PH-1; dataBasis SYNTHETIC_TEST; topic from actual routing-contract,
   e.g. durian/TEST-WOKWI-SOIL/sensors only when default filter is configured. No node stream creation.
7. Read latest stream/assignment versions. ASSIGN each Sensor with exact unit/topic and existing actor-private
   operationId/reason. No reactivatePolling for MQTT. Same UUID/body retry;404 receipt is uncertain, not failure.
8. If REGISTER_STREAM succeeded but ASSIGN failed, stream remains; recover/reuse it, do not register a duplicate.
9. Fresh source-status must show correct support, basis and OPEN target. NEVER_RECORDED is expected pre-publish.
10. Check bounded firmware serialization/non-retained intent and all units/labels before separate broker approval.

```mermaid
sequenceDiagram
  participant A as ADMIN client
  participant S as Provisioning service
  participant D as PostgreSQL
  A->>S: PUT chemistry Sensor + unit/reason
  S->>D: BEGIN READ COMMITTED; current ADMIN check
  S->>D: transaction advisory lock on Zone/type
  S->>D: fresh statement: Zone SHARE; Sensor SELECT
  alt absent
    S->>D: INSERT Sensor; commit
    S-->>A: 201 actual Sensor ID
  else exact compatible exists
    S->>D: commit, no resource mutation
    S-->>A: 200 existing ID
  else conflicting unit or duplicate catalog
    S->>D: rollback
    S-->>A: 409 unit / 503 invalid catalog
  end
```

IoTLab uses the same transaction advisory key before any mapping/stream locks and retains caller transaction rollback.
No session-level advisory lock: this is transaction-pool compatible in principle, subject to disposable tests.
No provider or MQTT calls occur in Sensor PUT or stream registration.

## Runtime, per message

raw cap → strict bounded JSON envelope → legacy conversion → exact topic/Zone routing → independent new-field validation
→ lookup existing Zone/Sensors → OLD writer/alerts as today → eligible NEW per metric → stream/provider/Zone/Sensor locks
→ fresh route/unit/history gates → source writer INSERT + guard → commit → technical hard-alert policy.
NEW never invokes legacy fallback. Reading carries actual assignment ID, receipt and stream basis snapshot.
No LLM call from listener; normal downstream consumers may later read saved data under existing access rules.

## Close/replace racing with ingestion

If coordinator owns stream first: writer waits, refreshes, rejects closed route; no old target/new target replay.
If writer owns stream first: it commits before coordinator can close; historical reading remains valid under old assignment.
For separate competing streams, Sensor NO KEY UPDATE serializes configuration. Writer Sensor SHARE sees the winner's
committed eligibility after waiting. Sorting IDs prevents crossed replace deadlocks; timeout yields failure, not success.
Retirement uses provider locks. Mapping unit/binding recheck occurs after Sensor lock then mapping lock.

## Recovery and stop

Provision recovery uses type/unit natural identity. ZS recovery retains existing UUID/body hashes and immutable receipts.
Get stream detail plus live source-status after a historical receipt; historical applied does not prove current OPEN.
No rollback deletion. Retry may duplicate already accepted telemetry; no event identity exists.
On unexpected database failure preserve partial commits, stop further work for that message and report code.
