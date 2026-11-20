# FARM-VIS-001 implementation handoff

Approved contract is the immutable C0-v2 packet in c0/, normative SHA-256
`fd3d3a313f6392a9aeac90416818e42a732c02f613365678e278c3d26374c61b`.
The HUMAN approved A–E after its review. Git publication and live release are separate.

The backend adds a relative layout per Farm, exact save receipts, bounded source
inventory and explicit MQTT routing-contract discovery. ADMIN edits; OWNER reads
only their own Farm. Coordinates are integer canvas units, not GPS or measured land.
Legacy area numbers retain unknown units. Tree/Sensor/Reading identities are retained.

`FARM_VIS_ENABLED=false` by default. No new JPA entities are introduced. Expansion
is explicit, in src/main/resources/db/farm-visual-expand.sql, outside automatic init.
Feature startup reads the exact catalog and refuses missing/drifted schema. Existing
source/private/soil startup behavior is not reclassified as globally read-only.

New layout version fields are canonical decimal JSON strings. Operation lookup is
(farmId, operationId); a receipt binds actor, canonical request hash and exact saved
items. Retry the same body/UUID after an unknown outcome. A receipt is historical,
not proof that its geometry is still current. There is no lifetime save quota or
automatic eviction; retained history/indexes grow. BIGINT exhaustion rejects new
operations before increment, while existing exact replay remains available.

The current implementation report and named test results live in the task evidence
packet `E:/CTU/LuanVan/verification/farm-vis-001-implementation-2026-11-19/`.
Do not infer runtime acceptance from this handoff. Pending cases are listed in the
acceptance evidence. No live provider, broker, migration or deployment was authorized.

See c0/API-ADDENDUM.md, c0/AUTHORIZATION.md and RELEASE-AND-CONFIGURATION.md.
