# Explicit expansion and enablement proposal

Review artifact only. No real database migration, broker connection, configuration/restart or deployment was performed.

1. Pin reviewed source/JAR/image and inspect effective configuration, owner/runtime role, schema,
   existing IOT-004 and ZONE-SOURCE-002 readiness, exact legacy uniqueness and current source assignments.
   Keep MQTT_SOIL_ENABLED=false. Do not infer role names from this disposable fixture.
2. Back up and inventory rows, receipts, function hashes, constraints, grants and RLS. No new role/grant is needed
   by this additive expansion; existing runtime privileges must already support the approved source APIs.
3. A separately approved operator sets search_path to the inventoried application schema and
   `duricare.mqtt_soil_expansion='EXPLICITLY_APPROVED'`, then executes the exact reviewed
   `src/main/resources/db/mqtt-soil-expand.sql` as one script. This is deliberately not rerunnable DDL.
   It requires canonical Sensor and reading uniqueness plus approved IOT/ZoneSource function bodies.
   Lock timeout is 2s and statement timeout 30s. Any error requires rollback/evidence inspection, not partial continuation.
4. Verify both varchar(32) NOT NULL defaults/checks, all three exact trigger bodies/targets/events/search_paths,
   and that existing rows still have UNSPECIFIED without relabeling. Recheck archived catalog hashes/grants.
5. Restart the new reviewed backend with the new flag OFF so its cached capability reflects the expansion.
   Verify old three metrics and current source/receipt behavior. Enable only after exact runtime approval.
6. New chemistry requires metadata=true, source configuration=true, farm visual=true, scoped writer=false,
   intact legacy uniqueness, expanded catalog and an active topic MQTT provider with configRef legacy-mqtt.
   Existing property/env names are in approved API-DTO-DELTA; do not add guessed SOURCE_IDENTITY_ENABLED aliases.
7. ADMIN provisions canonical Sensor, registers a stream with honest immutable dataBasis, then assigns it
   with matching units/topic/actual Zone. History with unknown/mixed units blocks admission. No data repair is automatic.
8. Verify readiness/discovery/status agree before firmware sends. Wokwi requires isolated TEST-WOKWI-SOIL,
   all eight streams SYNTHETIC_TEST, non-retained publishing and no shared/public broker credentials.

On error stop new chemistry publishing and set the new flag OFF through separately approved operator commands.
Retain columns, rows, receipts and volumes. No destructive down migration or retroactive basis/unit change.
The IoTLab unknown-unit barrier remains while a chemistry MQTT assignment is OPEN even with new flag OFF.
Close/replace through reviewed APIs when intended; do not edit assignment history in SQL.
An older image can ignore new payload fields, but a specific old-image/schema/receipt rollback is still an
external acceptance gate. Do not claim eight-metric service after returning to a three-metric image.
Never hotfix historical SQL or verifier hashes to force readiness.

Proven locally: explicit approval/precheck refusal, atomic expansion rollback on lock timeout,
exact trigger/catalog checks, limited-role JPA/JDBC flow, OFF lifecycle before/after expansion,
ON refusal before dependent test transport when schema absent. These are not real deployment receipts.
