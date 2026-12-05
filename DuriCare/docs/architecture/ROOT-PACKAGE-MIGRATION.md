# Root package migration and operational compatibility

The packaged entry point changes from `ctu.project.DuriCare.DuriCareApplication` to `ctu.project.duricare.DuriCareApplication`. Artifact/JAR name, Java release 17, REST routes, schema, environment keys and deployment workflow are unchanged. `java -jar` reads the new Start-Class automatically; code/config that explicitly names a Java class must use the successor map.

Current production/test Java, Spring scans, JPQL enum references, spring.factories and the ImportExtractorMain child-process JAR path are updated together. A clean build is required to exclude stale old-root classes. On case-insensitive Windows use a verified intermediate directory during the root rename; do not overwrite an existing sibling or alter Git settings to disguise the move.

The following **historical generators/manual probes** are retained unchanged with their original evidence. They are not launched by the application or Maven's normal test lifecycle. They describe older DTO/package cohorts, so merely lowercasing the root is insufficient to make their historical scenarios current. Do not run them against a deployed successor without a separately reviewed update/recompile and environment guard. Their presence is an explicit release limitation, not a claim they are compatible:

- `DuriCare/docs/knowledge-publication/build_integration_fixture.py`
- `DuriCare/docs/knowledge-publication/generate_entities.py`
- `DuriCare/docs/knowledge-publication-worker/build_worker_fixture.py`
- `DuriCare/docs/rag-int-001/build_consumer_fixture.py`
- `DuriCare/docs/rag-int-001/build_gate_fixture.py`
- `DuriCare/docs/zone-source-002/ZoneSourceSupplementaryProbe.java`
- `DuriCare/verification/iotlab-phase1a1-prime/IotLabOperationalProbe.java`
- `DuriCare/verification/iotlab-phase1b-lite/IotLabPhase1BFallbackProbe.java`
- `DuriCare/verification/iotlab-phase1b-lite/IotLabPhase1BLiteProbe.java`
- `DuriCare/verification/reading-display/ReadingDisplayProbe.java`
- `DuriCare/verification/soil-s1/S1LiveProbe.java`
- `DuriCare/verification/soil-s1/S1ReadbackProbe.java`

The full old/new class map is in the review evidence `COMBINED-SUCCESSOR-MAP.json`. Historical Markdown/JSON/log evidence intentionally keeps original FQCN and seals. A map records source evolution; it does not authorize any production script, DB change, ingestion or provider call.

Rollback uses the previous reviewed code/image and its original launcher; no database rollback/migration is introduced by this refactor. Deployment and live ADMIN/OWNER/EXPERT acceptance remain human-controlled follow-up work.
