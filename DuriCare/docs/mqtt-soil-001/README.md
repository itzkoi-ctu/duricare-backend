# MQTT-SOIL-001 backend review candidate

Base `d280db6445c2a87a91010b76608ebb98bdaeb9d8`, branch `codex/mqtt-soil-001`.
The fourteen `c0-v1/` files are byte-preserved copies of approved packet
`46c0cdbd3aed7454e21815ca92877d0f15aa21159c12df4cf973a6c137116751`.
Their original PROPOSED/NOT RUN labels are historical; successor HUMAN records establish implementation authority.
The auth clarification preserves ADMIN enabled/global-scope checks and OWNER epoch, with no new auth migration.

Backend A/B/C/D/E/G are implemented in this uncommitted candidate. F is an FE/firmware handoff;
the application UI, Wokwi firmware execution and real MQTT acceptance have not been performed here.
`IMPLEMENTATION-REPORT.md` and `ACCEPTANCE-EVIDENCE.json` record actual tests and remaining gaps.
The evidence directory contains named XML, complete patch, file/input hashes and reconstruction checks.
Nothing in this candidate authorizes production execution or Git publication.

The only new environment variable is `MQTT_SOIL_ENABLED=false`, mapped to `mqtt.soil.enabled`.
No startup migration: the two new columns are accessed via explicit JDBC capability checks, not JPA mappings.
`SensorReading.dataBasis` is transient. Preserve the existing `ddl-auto=validate` startup policy.
