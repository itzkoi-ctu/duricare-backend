# FE handoff — F2/F3

Use the existing optional fields already introduced in FE MQTT-SOIL live remediation. This backend candidate is not deployed yet; live F2/F3 acceptance remains pending human merge/deploy and UI smoke.

1. Bind metric lineage from the same MetricResponse/SoilMetricResponse as value/time; do not overwrite it with a current source-status assignment after replacement. Public providerLabel/streamLabel may be null even when stored IDs exist. Null labels mean unresolved display identity, not a new reading or proof of an active source.
2. Preserve raw source IDs as identifiers. These fields follow the approved Long/number additive contract; a system-wide safe-integer wire migration is outside this task.
3. Keep SYNTHETIC_TEST warnings on cards and charts. ROUTING_ONLY means routing identity, not verified physical sensor calibration. Never infer real field measurement from a provider label or plausible numeric range.
4. Alert dataBasis is historical trigger basis. Render typed acquisitionEvidence in the existing collapsed source-details area. Null/omitted fields must keep the unknown state. Do not fetch a current reading and present it as the alert trigger.
5. Hide raw technical IDs in the normal reading flow; details can show them. Never fabricate topic/provider values from numeric IDs.
6. Before declaring live F2/F3 complete, verify ADMIN and same-Farm OWNER, stale/legacy data, closed-assignment replacement, the synthetic warning on existing Wokwi alerts, and mobile/desktop display. Preserve existing source recovery/permission behavior. No broker publish is needed for read-only follow-up; new-ingest proof is a different test.

`fixtures.json` contains six synthetic examples, checked against DTO serialization by ApiFixtureCompatibilityTest. They are not captures from Oracle/VPS or calibration evidence.
