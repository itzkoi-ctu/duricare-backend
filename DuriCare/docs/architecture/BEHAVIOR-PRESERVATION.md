# Behavior preservation and review boundaries

Baseline: `0436e1bb9d951bebacb726966c72f46e99330613` (remote main verified read-only on 2026-12-05). Existing task branch `codex/arch-cleanup-p1-care-notification` continues sequentially by explicit human instruction; no intermediate commit/merge was fabricated.

The review packet contains the complete base-to-candidate patch, not just the last phase. `COMBINED-SUCCESSOR-MAP.json` and `BASE-CLASS-COVERAGE.json` identify all 462 original production class successors. The final Java root is lowercase; archive reports keep the previous root. Name/ownership moves and actual responsibility extractions are distinguished below.

| Cohort | Actual change | Behavior held fixed / evidence |
| --- | --- | --- |
| Farm/Zone identity | Compose C1 AbstractJpaEntity + Getter/Setter policy | ID/proxy equality, stable hash, cycle-safe toString; real Hibernate fixture remains required |
| Farm/setup/layout/overview | Feature layers; FarmSetupResponses; SoilProfileProjection | HTTP response/header/status, lock/version/UUID receipt policy, source labels and measurement units |
| Identity | ZoneScopeLookup + farm adapter | Same two repository queries and authorization/refusal order; JWT/CSRF/cookie/epoch policy unchanged |
| Weather | Layered transport/store/service/worker; Forecast transport record | Query SQL/cursors/window/units and provider-budget behavior; WeatherRequestBody preserves byte cap/error mapping |
| Telemetry/source/MQTT/IoTLab/sample | Layered cohorts; typed stats access; sample collision query owned by SampleStore | MQTT topic/payload semantics, routing/multi-source, source locks/receipts, actor/UUID binding, polling/handoff behavior |
| Knowledge/governance/publication/retrieval | Layered cohorts; repository result moved to transport DTO; catalog helpers retain package-private cohort | Public JSON fields, source/current-head checks, hashes/manifest/receipt/privacy, publication lease/recovery |
| Import/AI | AiJobLifecycle and AiJobState; expiration SQL stays in ImportStore | Source binding/range/canonical bytes, actor+UUID+epoch cancellation, budget/replay and provider-outside-transaction semantics |
| Assistant | Existing scope/routing/budget/advisor/conversation cohorts moved | One tool registry, eight-call budget including provider switch, current retrieval gates, modelUsed, history ownership and lack-of-data behavior |
| Alerting | Evaluation service extracted; scheduled trigger delegates | Same scheduled property strings; synchronized service entrypoints; hard-alert dedup and grounding; no real notification/LLM in tests |

No schema/migration/environment/dependency/CI/Docker Compose change belongs to this refactor. The sole production resource edit is `META-INF/spring.factories` pointing to the relocated startup environment processor. JPQL enum FQCN and packaged subprocess entry bindings are explicit metadata changes, not changes to stored enum or SQL values.

The original UTF-8 EC fallback `µS/cm` is restored after an authoring-encoding error was caught by the final AST literal inventory. Two additional characterization cases assert exact bytes and service/batch behavior; no fabricated measurement is introduced. This correction is part of preserving baseline behavior, not a new unit conversion feature.

Review limitations are explicit: Java FQCNs and generated type names can change when internal DTOs move; REST JSON field/value/status behavior is the preserved wire contract. Full generated OpenAPI snapshots and external Java/manual-probe compatibility are not claimed. Historical executable probes require review/recompile before use (ROOT-PACKAGE-MIGRATION.md). No live deployment, semantic AI scoring or performance benchmark is authorized by this packet.

Known consumer test failures must be reproduced on immutable baseline with the same fixture. They may not be hidden by changing assertions or inventing a PASS. Final counts and superseded fixture/timeout failures are in the review report and named test evidence; a historical phase PASS does not certify a later source state.
