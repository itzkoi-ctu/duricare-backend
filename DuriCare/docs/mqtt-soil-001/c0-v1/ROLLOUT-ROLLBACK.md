# Proposed rollout/rollback — not executable approval

## Inventory and local release prerequisites

Pin backend/image/JAR/helpers/fixtures/packet hashes; current role/schema/version/constraints/triggers/units catalog.
Need exact Sensor(zone,type) uniqueness and no pre-existing duplicates; do not repair if found.
Check all requested Sensors have canonical unit, all historical identity units proven or no rows, all IoTLab mappings
canonical and bound if coexisting. Verify source provider/configRef/topic filter and current flags, not stale docs.
New classification defaults unknown for old rows. No migration/newrole/direct browser data path inferred from owner name.
ddl-auto remains validate; no new mandatory JPA columns, startup OFF must work before expansion.
ON startup must reject absent expansion/prereq/scopedON before MQTT subscription; record zero outgoing external calls.
No polling loop added for readiness. Preserve current weather/knowledge/IoTLab flags and unrelated workloads.

## Local/disposable sequence (after implementation authority)

1. Fresh schema from exact reviewed baseline; OFF startup and regression.
2. Render explicit successor migration for disposable identity; review SQL bodies/catalog, execute disposable only.
3. Read-only postcheck; compare no changes to legacy reading/source identity keys,role/RLS/grants or row values.
4. OFF startup expanded;ON invalid prerequisites fails;ON valid prereqs starts with stub broker/provider and no real network.
5. Configure isolated test Zone/Sensors/streams/assignments via API;capture actual UUID/IDs, versions and receipts.
6. Fixture injection tests record partial commits,errors,reconnect/retained and allowed duplicates; no actual broker in C0.
7. Compare history/profile/overview/tool output against actual DB rows; reject false real/sensor accuracy claims.
8. Run all current relevant regression plus broad offline; independently bind source,generated SQL,JAR and test results.
9. Roll back image on expanded schema with new firmware fixture present; prove three old metrics processed and chemistry
   discarded on pinned old image, known catalog compatibility or explicit metadata-OFF gate. Leave histories/receipts intact.

## Later operator-owned environment gate

C0 approval does not authorize real SQL, config,restart,publish,LLM/Telegram or rollout.
Create a separate bounded execution proposal only after implementation review, specifying exact target IDs/image,
SQL/catalog hashes/runtime inventory, API/publish budget,synthetic fixture zone,stop/rollback commands and approval window.
No hidden provider call or credential request. Do not copy a production database into disposable evidence.
Old FE lacking synthetic labels is not usable for acceptance. Upgrade labels before introducing Wokwi data.
All eight Wokwi streams must be synthetic; no zoneA acquisition and no public firmware secrets.

## Rollback

Stop chemistry publisher;capture current state;turn new feature OFF via separately approved config change;
retain expansion;roll back compatible image only. Old parser discards unknown fields on selected version, which is
data loss of new chemistry, not successful eight-metric collection. New three-metric fallback behavior remains baseline.
Do not roll back by dropping tables/columns,changing old hashes,reenabling scoped writer,unit conversion,receipt rewrite,
deleting volumes/rows or overwriting unrelated env. No unit mutation even if Sensor initially empty.
New image reenable after any old writer period must repeat history-unit admission; unknown legacy rows may require
a fresh Sensor/Zone or a separately reviewed migration. Never fabricate historical unit/basis.

Stop rather than auto-retry on wrong Farm/Zone,unit unknown/mismatch,routing ambiguity,stale target acceptance,
unexpected DB pool/query load,deadlocks,OFF schema dependence,broken rollback or missing synthetic label.
Preserve failed attempts and exact partial state. TEST fixtures/volumes kept until separately approved cleanup.
