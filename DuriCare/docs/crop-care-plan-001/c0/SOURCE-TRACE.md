# Source trace and baseline conflicts

Verified BE main via GitHub MCP get_commit(main): 82695160f1c5ef016703652b7e0f89fc2249da3e, merge PR65. Local object exists; all referenced source bytes copied with SHA-256 in BASELINE.json, no fetch/pull/rebase/merge. Current execution checkout 5cb7e067... is historical and NOT the proposed implementation base. Read-only reference checkout HEAD e58f38df... differs from observed main; immutable git show of 82695160... was used, not mutable working files.

FE main af1eac648038b963def702d5e0715b61517abe34 (PR37) verified via MCP. src/routes/AppRoutes.tsx read at that exact SHA: /zones/:zoneCode, /agent and /settings/notifications exist; no /care route. This does not imply all FE files or deployment were audited. Parallel MQTT remediation belongs to Antigravity; not accessed for edits.

Shared approved DOCS_ROOT E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123; DOCS_REVISION8a3115ee23976b13f48b54662ed18940917a8d4f retained from human approval in this chat. Observed docs main86a2a867a2631f85c43d87de7caaaa4d27835b55 is not substituted. Eleven immutable required docs loaded into inputs/docs and hashed; relevant care/authorization/IoT/workflow/thesis sections reviewed. Long historical result registers are not fresh tests. Loaded local parent instructions, DuriCare/AGENTS.md and SKILL.md, baseline policy E:/CTU/LuanVan/DURICARE-BASELINE-POLICY.md. Architecture conventions/boundaries read at BE pinned revision.

| Source at BE main under DuriCare/src/main/java/ctu/project/duricare/ | Finding | Contract implication |
|---|---|---|
| care/controller/CareLogController.java | ADMIN/OWNER /api/care-logs CRUD | Preserve wire; no future schedule endpoint today |
| care/dto/CareLogRequest.java | zoneId/treeId/actionType/note/performBy/performedAt only | No structured dose/count/completion ledger |
| care/service/CareLogService.java | performedAt defaults to now; text free form; update/delete supported | Do not use future tasks as actual logs; coordinate edits/history epoch and managed protections |
| care/entity/CareLog.java | Existing mutable record, legacy Data annotation | No unrelated entity-style cleanup; new entities use approved conventions |
| farm/entity/Tree.java + Zone.java | variety/plantingDate/stage; no actual cohort count; area unspecified unit | Explicit real count; do not infer density or hectares |
| farm/enums/GrowthStage.java | KIEN_THIET_CO_BAN and six reproductive/harvest stages | Numeric MVP supports only explicitly reviewed rule stages, not every enum automatically |
| identity/security/CurrentUserContext.java | assertFarm/Zone access, requireOperationalUser, systemFarm | Reuse scoped authorization, no LLM-supplied bypass |
| notification/controller/NotificationController.java | preference only hardAlerts/agenticAlerts, existing private binding | Care consent new independent contract |
| notification/service/NotificationRouter.java | active transaction, alertId, HARD/AGENTIC required | Cannot send care reminder by fabricating an alert |
| assistant/config/DuriCareToolRegistry.java | Authorized common registry | No second tool registry; no writable autonomous scheduling tool |
| docs/architecture/JAVA-CONVENTIONS.md + MODULE-BOUNDARIES.md | lowercase feature-first layered successor | Use current ctu.project.duricare packages, not old historical root |

Approved shared SKILL/docs describe older provider priorities, Supabase, package root and Sensor CRUD limitations; current main has lowercase root, provisioning and later source identity. Preserve exact current implementation; C0 changes no provider order/DB host/legacy enums. No runtime/DB role/pooler inventory was performed in this planning task. Earlier Wokwi evidence proves synthetic ingestion only, not calibrated agronomic inputs.

External source reading: WASI PDF full text accessed via web and selected pp20–23; UF/IFAS direct page returned tool error, search summary only; no externally hosted instruction authorizes code or operations. Do not turn these reads into a scientifically approved rule seed.
