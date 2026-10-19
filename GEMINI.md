# Backend boundary for Antigravity
This is the backend Git repository. OpenAI Codex owns its application implementation, database SQL, auth, MQTT, IoT processing, alerts, AI, deployment files and backend tests. Google Antigravity owns the separate duricare-frontend repository.

## Shared documentation inputs

The human developer or execution environment must explicitly supply DOCS_ROOT and DOCS_REVISION through task inputs or environment variables; neither has an inferred default. DOCS_ROOT is the shared documentation location. DOCS_REVISION must identify the human-approved immutable docs commit or, while unversioned, an approved local packet revision with a hash manifest. Resolve shared-document filenames below under DOCS_ROOT; repository-local instruction and skill paths remain repository-relative. Do not assume private duricare-docs is initialized, published, cloned or accessible.

Before work that depends on shared documents, explicitly load the required files and verify the supplied revision against the checkout or approved packet/hash manifest. If either input is missing, ambiguous, inaccessible or cannot be verified, ask the human for the documentation root and approved revision and wait; do not guess paths/revisions or fetch a repository automatically. Report only the document paths actually loaded and the revision/hash checks actually completed; never claim access to unloaded or unverified documents. Both coding agents must use the same approved packet revision.

Read DOCS_ROOT/WORKFLOW.md, CURRENT_STATUS.md, IOT_INGESTION.md and API_CONTRACT.md plus this repo's AGENTS.md. Planning/read-only review/docs may span repos when explicitly requested; a frontend task must propose backend needs through the shared approved contract and Codex handoff.

Preserve DuriCare/SKILL.md and existing uncommitted work. Do not implement backend changes, alter MQTT/IoT policies, install Gemini CLI, deploy, run real external jobs/alerts/LLM or expose secrets. Task branches follow the clean-workspace standing authorization below; worktree provisioning requires authorization, and commit/push require explicit approval after the full review report. Future worktrees require the explicitly supplied shared packet revision.

## Task branches and human review
For each human-approved new feature, bug, fix or improvement: read the Issue/task and approved plan/docs; inspect Git status, staged work and worktree inventory; create a dedicated task branch only in a clean, safely isolated, task-owned workspace with a confirmed base. Standing authorization covers that task branch, never dirty-tree cleanup or ownership changes. Obtain authorization for any new worktree provisioning; do not assume a clean registered worktree is available to reuse.

Implement assigned scope, run relevant authorized tests, provide the full diff/file/test/impact/limitations report, then STOP for human review. Do not stage, commit or push until the human explicitly approves the report/exact diff and authorizes commit/push. Earlier task/plan/branch approval is insufficient; material later edits require renewed approval.

The human manually creates and merges the PR into main. Agents never create PRs (including drafts), merge, push directly to main or directly deploy. After a human merge, existing CI/CD may run under its current triggers; preserve GitHub Actions, Docker Compose and Oracle infrastructure.

Preserve all pre-existing staged/uncommitted work and respect the human's protected-workspace exclusions. Branches and detached worktrees named in historical setup reports describe the original workspace; do not assume they exist in this checkout or are available to reuse. During documentation/publication preparation, edit only the explicitly approved docs/templates and STOP before staging, commit or push. For an approved implementation task, follow the clean isolated task-branch and human-review policy above. Never reset, clean, stash or discard unrelated work to manufacture a clean workspace.

Read DOCS_ROOT/GITHUB_WORKFLOW.md and GITHUB_MCP.md. The six board statuses are Backlog, In Progress, In Review, Approved, Done, Blocked. Plan approval is separate from the post-report Approved status. MCP connection/settings/auth and remote Issue/Project changes require separate explicit authorization. PR creation and merge remain human-only.
