# Module boundaries and migration sequence

Status: C0-v1 target map for review. The only production classes changed by C1 are Farm, Zone and their unmapped AbstractJpaEntity method policy. No package is moved or renamed in this candidate.

## Target ownership

Keep one deployed Spring Boot application with logical modules organized by business capability. Use small public module contracts; keep persistence/provider details internal. Add internal layers only where the responsibility exists.

| Target group under ctu.project.duricare | Owned responsibilities | Boundary to clarify before moving |
|---|---|---|
| identity | Authentication, session/user identity and administrative account lifecycle | Operational farm authorization consumes a narrow farm-access contract rather than arbitrary farm repositories. Owner/expert profile versus knowledge-review permissions remain distinct. |
| farm | Farm, Zone, representative Tree, layout and onboarding | Existing endpoints, IDs, area semantics and OWNER binding remain unchanged. Farm setup coordinates identity/farm through use-case contracts. |
| telemetry | Sensors, readings, provenance, source registry/routing, MQTT and IoTLab | Source assignment, progress, writer gates and receipts retain their exact semantics. Raw ingestion does not depend on assistant orchestration. |
| care | Existing care-log records | Planned schedules and simulation remain deferred proposals; this cleanup does not implement them. |
| weather | Weather acquisition, snapshots and historical/forecast evidence | Public immutable evidence contract; provider/JDBC details stay internal. Weather is not proof of irrigation or permission to control equipment. |
| knowledge | Source/revision/origin, review, publication, import and governed retrieval | Split source/review/publication/importing responsibilities as warranted. Shared query results belong to a public value contract, not a concrete repository's nested type. |
| assistant | Chat/conversations, tool orchestration, provider routing and answer policies | Uses authorized telemetry/farm/care/weather/knowledge contracts. Explicit dispatch order and budgets remain testable. |
| alerting | Existing hard/agentic alert use cases and records | Define the use-case boundary between Java rules, assistant assessment and delivery; avoid controller-to-scheduler coupling across module internals. |
| notification | Telegram/delivery adapters | Receives bounded delivery requests; does not decide agronomic thresholds or data access. |
| platform | Narrow shared HTTP/startup infrastructure only when needed | No catch-all common package; shared types must have an identified owner and reason for reuse. Application bootstrap remains at the root. |

The package map describes ownership, not completed decoupling. Existing bidirectional imports do not by themselves prove runtime Spring bean cycles. Breaking source dependencies may require moving a value type into an owner contract or introducing a narrow port; it must not change authorization order or data visibility.

## Existing coupling that needs an exact class map

- agent.knowledge and knowledge.governance share types in both directions. First extract query/result contracts, including Candidate currently nested in GovernedKnowledgeRepository, before moving implementations.
- auth.CurrentUserContext and auth.User currently refer to device farm/zone persistence. Decide how farm access is represented before claiming identity and farm are independent modules.
- device.alert.AlertAdminController depends directly on agent.scheduler. Expose an application use case instead of reaching into a scheduler implementation.
- FarmController reuses FarmSetupController.applied. Extract response adaptation while preserving normal/replay status and headers.
- AiWorker reaches through AiSuggestionService to store/readiness; AiAdvice builds HTTP errors via a service map helper. Refactor job orchestration and error mapping without changing cancellation epochs, exact replay or transaction boundaries.

## Incremental delivery

1. C0/C1, this candidate: convention/ownership record plus the reproduced Farm/Zone object-method fix and unit/JPA evidence.
2. C2: assistant pilot refactor. Produce an exact old/new class map for classifier, routing and answer verification before moving code. Keep HTTP DTOs, modelUsed conventions, tool names, eight-dispatch cap and scheduler separation.
3. C3: knowledge value/port boundaries and focused controller/worker cleanup in separate diffs. Preserve snapshots, schema fingerprints, receipt/recovery semantics and DB/provider separation.
4. C4: package/root-case migration in a dedicated branch. Inventory all source/tests, Spring scans, entities/repositories, entry points, resource selectors, reflection/serialized FQCN strings and Linux paths. No behavior/API/schema changes mixed into that move.
5. C5: enforce the approved convention/dependency rules with separately reviewed tooling. A check for newly touched code may be introduced earlier without silently treating all legacy code as compliant.

Before C2–C4 implementation, replace this responsibility-level map with the exact changed-class list for that delivery. This candidate deliberately does not claim that all462 classes have already been assigned a final destination or that module cycles are fixed.

## C1 acceptance contract

- Farm and Zone retain entity/table/field/relationship annotations, bean properties, builders and constructors.
- Distinct transient instances compare unequal; same concrete entity type with equal non-null Long IDs compares equal; different types or different IDs compare unequal.
- Hash membership stays stable through database ID assignment and ordinary field changes. Identity methods never traverse relations.
- equals/hashCode/toString work with detached Hibernate proxies without initialization or SQL, including JPA proxy compliance mode.
- The shared method-policy class is not an entity or mapped superclass, adds no persistent field and requires no migration.
- Existing entity methods in other classes, DTOs, endpoints, SQL, role/farm authorization, provider/MQTT behavior and runtime configuration are outside C1's production diff.
