# Feature-first layered modular monolith

Each feature owns its controller/service/repository/entity/dto layers. This is one Spring Boot application and database, not microservices and not mandatory DDD application/domain/infrastructure directories.

| Module | Responsibility |
| --- | --- |
| identity | Authentication, ADMIN/OWNER/EXPERT lifecycle, authorization and scoped actor context |
| farm | Farm/Zone/Tree, onboarding and visual layout submodules |
| telemetry | Readings, source identity, MQTT, IoTLab, sample and analytics; one threshold policy owner |
| care | Care records and scoped history |
| weather | Weather acquisition, immutable snapshots, history/evidence and backfill |
| knowledge | Governance, publication, retrieval, catalog and import/AI submodules |
| assistant | Chat routing, scope/budget/advisors, authorized tools and conversation memory/history |
| alerting | Hard alerts, grounded assessments, cleanup/query and scheduled trigger |
| notification | Telegram transport through NotificationSender |
| overview | Read projection orchestration |
| platform | Small cross-cutting exception/history/OpenAPI configuration |

Direction inside a module is controller → service/use-case or narrow read contract → repository. DTO/port contracts do not depend on controller or concrete repository result types. Persistence adapters implement contracts. Reusable request parsing does not live on a controller. Worker/client/config are optional responsibility-specific directories, not a required nesting pattern.

Important seams:
- CurrentUserContext resolves zone ownership through ZoneScopeLookup; Farm supplies the implementation.
- Overview consumes SoilProfileProjection; it does not reach into SoilProfileService internals.
- GovernedQueryPort uses GovernedKnowledgeCandidate; exact excerpt HTTP data uses GovernedPassage, independent of repository nesting.
- AI worker uses AiJobLifecycle and immutable AiJobState. Provider work remains outside database transactions; actor/UUID/epoch and replay/budget semantics are preserved.
- ADMIN evaluation and the scheduler use IAgenticAlertEvaluationService. The same service keeps synchronized evaluation; scheduler retains only the original timing annotation and delegates.
- Weather request-size/error decoding is shared through WeatherRequestBody; admin controller does not call WeatherController.

Explicit limits and retained dependencies:
- Existing cross-module JPA associations (Farm/Zone/Tree/Sensor/Alert/User) remain. Shared database transactions and lock ordering are intentional. This is not an acyclic or storage-isolated architecture claim.
- Feature services still reuse selected existing repositories from adjacent modules. Tightening all such dependencies needs a separate behavior-reviewed task; no broad automatic exclusion is used to claim it was done here.
- Assistant/alerting/knowledge interact through the existing authorized tools and evidence gates. Tool registry remains unique; ask versus scheduler evidence-loading paths remain distinct by design.
- Six ControllerAdvice imports are exact annotation bindings, not controller instance calls; see ARCHITECTURE-EXCEPTIONS.json. The checker rejects new/stale entries.
- Repository SQL helper cohorts intentionally stay together where package-private collaboration protects catalog/receipt invariants. No blanket public-field widening was used.

Migration is code/image rollback only: this refactor does not migrate schema or change env. External scripts/reflection using old FQCN must use the successor map. Archived task reports keep historical FQCN and seals; source/runtime bindings use the new root. Deployment/live-role smoke is a separate human-controlled gate.
