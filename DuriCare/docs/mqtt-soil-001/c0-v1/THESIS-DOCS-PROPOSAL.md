# Proposed shared/thesis update — canonical docs NOT edited

Approved input root E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123;
revision8a3115ee23976b13f48b54662ed18940917a8d4f verified via eleven immutable Git blobs.
Current newer docs main is observation only, not approval. No Issue/PR/new commit invented.

## FEATURE_LOG entry proposal

F-MQTT-SOIL-001 (2026-12-05), state Planned / Investigated. Motivation: current MQTT records three metrics;
Soil S1/IoTLab and raw chemistry UI already exist, but MQTT chemistry eligibility/provisioning and trustworthy
Wokwi labeling are missing. Selected backend d280db6445c2a87a91010b76608ebb98bdaeb9d8 after architecture/path fix;
frontend7b2c36972caa5ba4b451801ed6cf22ccab43d442. Evidence work is outside existing code worktree; no task branch created.
Design: optional strict-unit chemistry fields, no new fallback, shared Sensor provisioning/concurrency,
per-stream/per-reading immutable administrative basis, partial-commit/duplicate semantics and separate TEST Zone.
Impact proposed: telemetry parser/source/writer/query/provisioning;existing IoTLab unit coexistence;SoilProfile/
overview/alerts/AI evidence;one endpoint/additive DTO and two columns/guards. No new agronomic rule or sensor calibration.
Challenge: unknown unit history, stale-route writes, lack of event identity and older code/package/docs drift.
Static document/fixture/hash checks are performed at C0; all application/PG/browser/simulator/broker/model protocols NOT RUN.
Unresolved: HUMAN approval D01–08, implementation and disposable semantics,FE visuals,image/catalog rollback and later live gates.
No claim of field measurement accuracy, nutrient diagnosis, validated agronomic benefit or exactly-once ingestion.

## Stable evidence catalogue proposal

| ID | Artifact | State / claim boundary |
| --- | --- | --- |
| EVD-MS-C0-01 | ENTRY.json + pinned source/doc manifests | revision binding/preservation, not runtime behavior |
| EVD-MS-C0-02 | SOURCE-TRACE.md | static source and exact dependency/bytecode inspection |
| EVD-MS-C0-03 | CONTRACT/API/SQL/sequence | proposed decisions; no implementation approval |
| EVD-MS-C0-04 | fixtures.json + wokwi-diagram.json | synthetic definitions/static wiring, not sensor/simulator proof |
| EVD-MS-C0-05 | ACCEPTANCE.md |100 protocols planned,all NOT RUN; no coverage/performance claim |
| EVD-MS-C0-06 | candidate.patch + manifests + VERIFICATION.json | document reconstruction/byte hashes and preservation |

## Shared doc deltas after approval/implementation, separately reviewed

PROJECT_OVERVIEW/CURRENT_STATUS: distinguish C0 approval,implemented,local tested,controlled runtime,field unverified.
IOT_INGESTION/API_CONTRACT:optional payload/units,partial writes,receipt recovery,new Sensor endpoint,basis DTO.
DATABASE:two-column successor,immutableunit/basis,catalog variants,explicit expansion/OFF/no-DDL.
BACKEND_GUIDE:telemetry root/layers,source eligibility/locks,new OFF flag,unit admission,diagnostics.
thesis/evidence/README:add stable IDs above and exact source/test artifacts;later runtime results separate with actual bounds.
Historical SAVE-ONLY remains historical: current Phase1B-lite/S1 consumers include IoTLab;don't restore old filters.
Historical root ctu.project.DuriCare/old ddl-auto/model preferences are not current code. Keep archived references as-is.
GITHUB workflow/status/docs changes only with separate authority; no canonical docs edits here.
