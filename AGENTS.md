# DuriCare backend — Codex
Codex owns implementation in this repository. Maven project: DuriCare/pom.xml. Before coding, read DuriCare/AGENTS.md and DuriCare/SKILL.md unchanged.

## Shared documentation inputs

The human developer or execution environment must explicitly supply DOCS_ROOT and DOCS_REVISION through task inputs or environment variables; neither has an inferred default. DOCS_ROOT is the shared documentation location. DOCS_REVISION must identify the human-approved immutable docs commit or, while unversioned, an approved local packet revision with a hash manifest. Resolve shared-document filenames below under DOCS_ROOT; repository-local instruction and skill paths remain repository-relative. Do not assume private duricare-docs is initialized, published, cloned or accessible.

Before work that depends on shared documents, explicitly load the required files and verify the supplied revision against the checkout or approved packet/hash manifest. If either input is missing, ambiguous, inaccessible or cannot be verified, ask the human for the documentation root and approved revision and wait; do not guess paths/revisions or fetch a repository automatically. Report only the document paths actually loaded and the revision/hash checks actually completed; never claim access to unloaded or unverified documents. Both coding agents must use the same approved packet revision.

Load the approved shared packet at DOCS_ROOT: PROJECT_OVERVIEW.md, CURRENT_STATUS.md, IOT_INGESTION.md, DATABASE.md, API_CONTRACT.md, BACKEND_GUIDE.md and WORKFLOW.md. In relocated worktrees the human supplies its location/revision/hash explicitly. Do not assume it is version-controlled, published or automatically copied. Read the approved task/domain contract before edits.

Antigravity owns frontend; Gemini Web plans. Human approves architecture/API/schema changes, merges and deployment. Do not independently change a shared contract; propose/review it before implementation.

Preserve all pre-existing work. At publication base 4ac8e240565404bd6ed25078615e4539fef919e3, backend main has ADMIN/OWNER and Soil S1 support; EXPERT/governance belongs to a separate original-workspace branch or uncommitted snapshot and must not be assumed present on main. Verify the task's actual revision before using a historical shared-doc API/role description. Historical IoT SAVE-ONLY differs from later Phase 1B-lite processing; report conflicts and preserve functioning code. No MQTT, business-logic, schema, Docker or application changes during workflow setup.

No cloud ingestion, real alerts/LLM, production restart/DB writes, volume deletion, network/firewall/credential changes or agent-invoked deployment. No dependency installs or unrelated refactors. Task branches and post-review commit/push follow the policy below; worktree provisioning requires authorization. The human merge may trigger existing CI/CD unchanged.

Use separate Git worktrees for authorized parallel coding, with isolated runtime resources and the same approved shared packet. Report exact changed files and named verification results/skips; do not present historical reports as fresh tests.

## Task branches and human review
For each human-approved new feature, bug, fix or improvement: read the Issue/task and approved plan/docs; inspect Git status, staged work and worktree inventory; create a dedicated task branch only in a clean, safely isolated, task-owned workspace with a confirmed base. Standing authorization covers that task branch, never dirty-tree cleanup or ownership changes. Obtain authorization for any new worktree provisioning; do not assume a clean registered worktree is available to reuse.

Implement assigned scope, run relevant authorized tests, provide the full diff/file/test/impact/limitations report, then STOP for human review. Do not stage, commit or push until the human explicitly approves the report/exact diff and authorizes commit/push. Earlier task/plan/branch approval is insufficient; material later edits require renewed approval.

The human manually creates and merges the PR into main. Agents never create PRs (including drafts), merge, push directly to main or directly deploy. After a human merge, existing CI/CD may run under its current triggers; preserve GitHub Actions, Docker Compose and Oracle infrastructure.

Preserve all pre-existing staged/uncommitted work and respect the human's protected-workspace exclusions. Branches and detached worktrees named in historical setup reports describe the original workspace; do not assume they exist in this checkout or are available to reuse. During documentation/publication preparation, edit only the explicitly approved docs/templates and STOP before staging, commit or push. For an approved implementation task, follow the clean isolated task-branch and human-review policy above. Never reset, clean, stash or discard unrelated work to manufacture a clean workspace.

Read DOCS_ROOT/GITHUB_WORKFLOW.md and GITHUB_MCP.md. The six board statuses are Backlog, In Progress, In Review, Approved, Done, Blocked. Plan approval is separate from the post-report Approved status. MCP connection/settings/auth and remote Issue/Project changes require separate explicit authorization. PR creation and merge remain human-only.

## Graduation thesis traceability

For each significant backend feature, integration, fix, improvement, design change or technical investigation, explicitly load thesis/FEATURE_LOG.md and thesis/evidence/README.md from the same human-approved shared packet at DOCS_ROOT (or its explicitly supplied location/revision). Record requirements/motivation, initial source state, design/decisions, changed modules/API/database impact, challenges, exact test method and actual results, limitations, stable evidence IDs and real task/Issue/branch/base/commit/PR references when available. Minor changes use the concise form. Distinguish Planned, Implemented, Tested, Verified and Unresolved; record historical reports as not rerun and keep branch/working-tree scope explicit. Never invent dates, results, performance, findings or references.

Include relevant thesis records/evidence and their diff in the full human review BEFORE stage/commit/push. Gemini Web drafts from the approved sanitized packet; the human approves academic conclusions. Preserve historical SAVE-ONLY versus later IoT processing accurately; no secret/personal/sensitive raw data, extra live calls or automatic publication. Future commit/PR references are added only in separately reviewed documentation follow-ups. These duties apply when these instructions are explicitly loaded or integrated in the approved task checkout; publishing this branch does not update other existing checkouts automatically.
