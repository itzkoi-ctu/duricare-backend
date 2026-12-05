# Thesis and shared-doc follow-up proposal — MQTT-SOIL-001

Evidence ID MS-IMPL-20261205. Working-tree scope only; no commit/PR/deployment reference exists.
Approved shared docs root/revision: E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123,
8a3115ee23976b13f48b54662ed18940917a8d4f. FEATURE_LOG.md and thesis/evidence/README.md were read at that
immutable revision. Canonical docs and parallel FE workspaces remain unchanged; these are reviewable proposals.

Motivation: extend the existing three MQTT metrics to optional soil pH/EC/N/P/K, preserving unit/provenance
and source ownership rather than presenting Wokwi values as real biochemical measurements.
Initial state: base d280db6445c2a87a91010b76608ebb98bdaeb9d8 has Soil S1 consumers and IoTLab chemistry,
but MQTT supports three legacy metrics; no general chemistry Sensor provisioning or immutable data basis.

Implemented: bounded strict parser and independent metric validation, canonical ADMIN natural-key Sensor PUT,
shared IoTLab creation lock, source assignment exclusion, fail-closed MQTT acquisition, additive explicit migration,
immutable stream/reading basis, source-inclusive consumer metadata, synthetic warnings and OFF-by-default readiness.
No agricultural threshold, source priority, source count/mean or authenticated-device claim was introduced.

Challenges and resolution: full restricted-role fixture exposed an overly narrow migration precheck that
recognized only original IOT assignment guard. Successor now recognizes only the exact approved ZoneSource
variant as well; archived functions/resources remain untouched. Replay assertion needed JSON structural comparison
between fresh Map and historical JsonNode. Harness mistakes (Spring minimal wiring, stale PG activity snapshot,
Jackson namespace/type inference, development/test URL collision) remain in attempt logs, not hidden as passes.
Auth clarification was approved separately: ADMIN row enabled/global scope, existing OWNER epoch, no new JWT claim.

Test method/results: see implementation report, named JUnit XML and acceptance evidence successor.
Direct PG tests, actual transaction proxies and limited-role JPA/JDBC prove different boundaries;
mocked HTTP auth does not substitute for live deployment or browser acceptance.
MS01–MS100 full-protocol statuses distinguish PASS, PARTIAL and NOT RUN; JUnit totals are not protocol totals.

Unresolved/external: specific image rollback, full firmware/Wokwi execution, FE visual/interaction acceptance,
real MQTT ACL/device identity and controlled runtime/production rollout. No physical sensor accuracy conclusion.
Historical IoTLab SAVE-ONLY and later shared consumer processing remain distinct; no ingestion activation here.

Proposed shared updates after review: API_CONTRACT new PUT and additive DTO fields; DATABASE additive
basis/guards and explicit migration; IOT_INGESTION optional fields/units/time/retained/duplicates;
BACKEND_GUIDE new OFF flag and readiness; CURRENT_STATUS implemented/tested boundaries;
thesis/FEATURE_LOG entry and evidence index pointing to sealed report/patch/XML. Human approves academic conclusions.
