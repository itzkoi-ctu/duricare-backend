# CROP CARE PLAN 001 Backend candidate

Implements the approved C0 packet SHA-256 0d0fe8687f19c4c566b03a0b1c3ef8e82a7d4cac461753740cf282d11fe33d05.
Base82695160f1c5ef016703652b7e0f89fc2249da3e, branchcodex/crop-care-plan-001.
Approved docs root E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123,
revision8a3115ee23976b13f48b54662ed18940917a8d4f; dirty shared docs not edited.

## Implemented boundaries

- Feature-first care.planning controller/dto/service/repository/config/worker; Java17 and existing dependencies.
- Strict CCP-1 command union and CCP-CANON-1 UTF8/SHA256, decimal-string IDs/versions, exact BigDecimal math.
- Explicit cohort profile and shared nutrition cycle, immutable drafts and exact human draft acceptance.
- Atomic schedule/reservations, skip/reschedule/cancel/supersede, factual completion and append-only correction.
- Immutable actor/UUID receipt and audit with deferred new-receipt/effect binding in the same transaction.
- Existing knowledge eligibility reused via read-only adapter, no new embeddings/LLM calls/tool registry.
- Optional legacy CareLog/Tree/Zone coordinator uses current transaction and consistent actor/Zone/cycle locks.
- Managed CareLogs are projections of immutable executions and cannot be edited/deleted through legacy paths.
- Separate care reminder subscription/outbox, current private binding recheck, fence/dedup and UNKNOWN on uncertain send.
- Default CROP_CARE_PLAN_ENABLED=false and CROP_CARE_REMINDERS_ENABLED=false.

No JPA entities were added for new tables, preventing Hibernate auto-expansion: JdbcTemplate repositories
are explicit persistence adapters, consistent with existing source/notification cohorts. New JSON DTOs
are typed command/response trees with strict decoding; controllers never return persistence entities.
The existing I<Name>Service boundary is retained. No broad package renaming/dependency/CI/Compose change.

## Important restrictions

No real agronomic rule is seeded. APPROVED status in disposable tests is an explicitly labeled
technical fixture using a fake knowledge port, not a human expert decision. Production numeric mode
requires separately reviewed immutable recipes with real review reference, current citations,
product-label fractions, species/variety/stage/age applicability and event windows. Required rule
artifact fields include applicationRoute=SOIL_GRANULAR, nutritionBasis=N-P2O5-K2O,
ageConvention=COMPLETED_YEARS, ceilingPerTree, events, sourceReferences and simulationOnly.

Daily eligibility deliberately returns REVIEW_REQUIRED when no reviewed field-condition adapter can
supply every required fresh/calibrated fact. It never emits a false NO_BLOCKING_RULE_FOUND. No raw
Wokwi NPK/pH/EC is converted into dosage. Telegram reminders say to inspect the due care plan; they
do not confirm the work was performed and do not include an autonomous dose or device command.

The worker has bounded in-memory last-state/recent-run status in capabilities. This is operational
visibility, not durable delivery or exactly-once proof. Authorization is rechecked immediately before
HTTP; no DB transaction spans network I/O, so a remote send and a concurrent disconnect cannot be
made globally atomic. Uncertain delivery is retained UNKNOWN and never blindly retried.

## Wire notes

Namespace /api/v2/care; all operations authenticated ADMIN/OWNER and scoped by persisted account/Farm/Zone.
Per-plan and per-task GET can resolve Zone from authorized Farm when zoneId is omitted. List cursors
are opaque base64url tokens tied to kind/Farm/Zone; independent authorization applies on every page.
Response stored-row projections retain snake_case keys for explicit column identity; command payload
and receipt envelope use approved camelCase keys. The exact final response fixture/schema is required
for frontend binding; C0 prose was not an exhaustive JSON response schema.

Receipts preserve exact JSON values/snapshots, not HTTP object-key byte order; PostgreSQL jsonb can
reorder keys. The command's canonical bytes/hash are exact. GET receipt404 while original is pending
does not prove rollback. Replay does not imply current head state. Same actor/UUID/body only for retry.

## Migration and rollback

src/main/resources/db/crop-care-plan-001.sql is explicit only; never an init script. It refuses unless
the operator sets duricare.care_plan_migration=CCP-EXPAND-1 and an existing approved runtime role.
It creates11 tables, indexes and immutable/version/scope/legacy-history/deferred-receipt guards.
Trigger functions have pinned search_path and invoker rights; public/browser grants revoked.
Function-body hashes and trigger/table/function/event/deferred bindings verified read-only at startup.
When feature ON, ddl-auto must be validate/none and SQL init never; catalog must be ready.

Before first managed data, old-image compatibility still needs its explicit acceptance. After managed
execution/log writes, turning flags OFF stops scheduling/reminders but guards/history remain necessary.
Do not drop the schema or restore an old image assuming its mutable log API understands new invariants.
Use a reviewed compatible image or forward fix. No production migration/activation/deploy is performed here.

## Pending acceptance

Stitch design, FE implementation/mobile, full deployed-image acceptance, real runtime role/PgBouncer,
real private Telegram pilot, professional recipe validation and field efficacy remain separate gates.
The protocol matrix records partial/unrun coverage rather than equating individual JUnit methods to
complete multi-scenario protocol acceptance. Source/hash/architecture checks are not runtime tests.
