# Design decisions and actual patterns

This remains a feature-first layered modular monolith. Package movement makes ownership visible; it does not by itself establish SOLID, eliminate all cycles or improve latency.

| Technique | Concrete implementation | Status |
| --- | --- | --- |
| Repository / data mapper | Spring Data JPA repositories and explicitly grouped JDBC catalog/receipt stores | Existing behavior retained; moved under feature repository layers |
| Adapter and dependency inversion | identity ZoneScopeLookup implemented by farm FarmZoneScopeLookupAdapter; governed query ports; read-only FarmExistenceLookup, TreeZoneLookup and CareLogZoneLookup | Narrow boundary extracted; exact old queries/order retained |
| Application service | IAgenticAlertEvaluationService / AgenticAlertEvaluationService shared by ADMIN and scheduled trigger | Business evaluation extracted from scheduler; synchronized service boundary retained |
| Port for job lifecycle | AiJobLifecycle and immutable AiJobState | Worker no longer reaches through service fields to a concrete mutable store; transactions and actor/UUID/epoch remain |
| Strategy / provider ports | PublicationEmbeddingPort / PublicationVectorPort and configured implementations | Existing provider-selection behavior retained, not redesigned |
| Advisor chain | ChatScopeIsolationAdvisor, ChatRoundBudgetAdvisor, CurrentKnowledgeRequiredAdvisor and governed dispatch | Existing ordered Spring AI advisor chain; budget/scope/current-evidence gates retained |
| Facade / registry | Single DuriCareToolRegistry shared by ask and scheduler | Existing authorized tool registry remains unique |
| Pure read projection | SoilProfileProjection | Shared deterministic calculation extracted from a concrete service; no new query/cache/transaction |
| Typed transport/value data | GovernedKnowledgeCandidate, GovernedPassage, AiJobState, existing DTO/record responses | Avoid concrete repository nested results leaking through controller/port contracts; JSON shape retained |
| Identity-safe inheritance | AbstractJpaEntity for Farm/Zone only | C1's proxy/ID/hash policy composed; other entities not silently forced into the hierarchy |
| Factory / builder configuration | Existing Spring bean factories and client builders | Versions, qualifiers and provider budgets retained |

The scheduler is a timing adapter, not a controller dependency. Worker/provider calls remain outside long-lived database transactions as before. No event bus, distributed services, CQRS/event-sourcing architecture, new model abstraction library or blanket interface-per-class pattern was introduced.

Catalog helpers and locking cohorts deliberately remain together where package-private collaboration protects atomic receipt/head, authorization order and deferred SQL consistency. Visibility changes are restricted to actual cross-layer use cases or read-only adapters; mutable ObjectMapper/store fields are not a general public API. Existing legacy exceptions are listed in MODULE-BOUNDARIES.md and the review report.

No agronomic recommendation, irrigation actuation, new schedule capability, AI semantic claim or performance improvement is part of this refactor. Those product proposals remain paused.
