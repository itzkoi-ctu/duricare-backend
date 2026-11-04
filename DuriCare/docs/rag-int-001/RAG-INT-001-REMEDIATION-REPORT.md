# RAG-INT-001 remediation report — 2026-11-03

**RAG-INT-001 PARTIALLY IMPLEMENTED — NAMED GATES REMAIN**

F1 and F2 are remediated and tested, ready for HUMAN code review. This status
retains the separate provider/migration/live release gates; it does not leave the
two reviewed defects classified as external-only work. No Git publication occurred.

## Source, authority and preservation

Existing worktree `E:/CTU/LuanVan/duricare-worktrees/rag-int-001-governed-retrieval`,
branch be/RAG-INT-001-governed-retrieval; baseline b1902f1cd7fbd6691434d204f0fc3af347233d52 retained. Connected GitHub
MCP freshly resolved backend/main b1902f1cd7fbd6691434d204f0fc3af347233d52,
frontend/main fda252e27b0ce8b97369d10ebbc7004e5c53925e and docs/main
c7981df9ac6fe054d11449f7402141e7e9af2b0e; no drift or automatic rebase.

The supplied prior patch78b83ab38a89f52f3faa3822eb5044baffa797f84ce39db2cf7ce186426d0352
and all52 raw candidate hashes were verified before edits. Full entry snapshot,
tracked diff, logical status/index inventory and original reviewer probe sources
were retained separately. Existing unrelated status entries were preserved;
no cleanup/restoration was inferred from status alone. Original backend41 staged
entries and binary diff SHA2569b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb
remain unchanged. Task index remains empty. See protected-workspace-verification.json
for exact foreign/worktree checks;73dc/ebc8 contents and real env were excluded.

Observed exception: docs/ai has an untracked filename/encoding difference (two
entry/final path keys), while HEAD/branch/staged diff stay unchanged. Exact
paths/hashes are retained in the protection JSON. No cause/actor is inferred;
this task did not rename or restore that foreign file. Other inspected foreign
workspaces match entry.

Frozen normative aggregate remains
d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e.
Approved shared packet3903e3a… and existing401 authentication/403 domain
clarification remain authority. Workspace/repository/backend skill rules were
loaded; newer docs main is a reference, not replacement contract approval.

## F1 — scheduler output/citation budget

The review correctly reproduced880 model characters plus258 citation characters
being rejected by the1000 validation. Frozen §10 did not define an alert-specific
abbreviation for metadata that could itself exceed1000. HUMAN explicitly approved
the exact separately hashed F1-CONTRACT-QUESTION.md proposal. Approval is recorded
in F1-HUMAN-APPROVAL.json and copied verbatim under docs/rag-int-001/remediation;
the nine normative files were not rewritten.

AgentChatService.assess now returns the original structured model assessment
after preliminary B admission, without appending full chat citation text to its
explanation. Severity/needsAlert/grounding/dedup/threshold decisions and raw model
validation are unchanged. Chat still uses the unchanged full PG citation renderer.

GovernedAlertDisplay reserves the exact model/Java forecast prefix plus the
notification zone header, bounds both message and notification to1000 UTF-16
units, and reserves at most300 for the approved source footer. The footer shows
PG-selected source title (at most80 display units), exact revision/reviewed tier,
explicit ellipsis and an omitted-reference count. It does not guess a title/URL,
split surrogate pairs or claim to display all admitted identities. Model text may
also be explicitly shortened to fit. Impossibly oversized existing prefixes fail
closed, rather than silently corrupting forecast numbers or dropping provenance.

Full collector references, locator/hash/IDs remain in unchanged knowledge_evidence;
no public DTO/bundle field or private resource link is added. Final Gate B remains
at actual alert persistence, saves bundle atomically, and only then notifies.
The reader-OFF branch preserves prior rendering/notification behavior.

Tests include the unchanged original reviewer probe, valid880-character text,
deterministic64-reference/Unicode pure formatting and actual PG persistence with
one/three references, title300/locator500/URL2048. Stored message<=1000, notice<=1000,
footer<=300, complete stored refs/locators/hashes, one notification after commit
and existing revoke/B rejection suppression all pass. Real delivery NOT RUN.

## F2 — native page exhaustion, inspection and refill

GovernedQueryPort adds a raw Page/Point envelope with one slot per provider result.
The native adapter preserves numeric/malformed/missing-ID slots independently
from parseable candidates; its existing candidate-list method remains available.
The compatibility default only suits adapters retaining every raw slot; filtering
adapters must override governedPage before any separately approved runtime binding.

Raw page size drives exhaustion. Raw identity keys deduplicate inspection across
rounds; missing IDs conservatively charge each occurrence rather than inventing an
authoritative identity. Candidate UUID must also match its raw identity key before
PG validation. Numeric/malformed IDs never become PG-eligible candidates.

The same top C/2C/4C/8C, four-search-call and64-inspection-unit caps remain; exact
filters, embedding reuse, PG authority, scoring and fallback behavior are unchanged.
The original probe now observes limits8,16 with the valid result and diagnostic
EXHAUSTED/distinct9/rejected8. All-foreign full pages observe8,16,32,64 and
BUDGET_EXHAUSTED/64/64. Repeated invalid IDs and missing IDs have explicit tests.
No real Qdrant/provider acceptance is claimed.

## Fresh verification

| Run | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| Both unchanged reviewer probes | 2 | 0 | 0 | 0 |
| Focused consumer/PG/raw-page/display/compatibility | 79 | 0 | 0 | 0 |
| Broad offline regression (916 cases) | 914 | 0 | 0 | 2 |

Runs overlap; do not sum as unique coverage. Raw XML, every named method/result,
commands, synthetic environment and before/after hashes are retained in runs/,
final-regression-results.json and focused-results.json. Both original probe file
hashes/assertions remain identical. All final source inputs were unchanged during
execution and match the task worktree after LF/CRLF normalization.

```powershell
powershell.exe -NoProfile -File E:/CTU/LuanVan/verification/rag-int-001-remediation-2026-11-03/Run-Tests.ps1 -Suite Probes
powershell.exe -NoProfile -File E:/CTU/LuanVan/verification/rag-int-001-remediation-2026-11-03/Run-Tests.ps1 -Suite ConsumerPg
powershell.exe -NoProfile -File E:/CTU/LuanVan/verification/rag-int-001-remediation-2026-11-03/Run-Tests.ps1 -Suite Regression
```

Java17/Maven offline; all model/vector/MQTT/notification/weather/IoT ports mocked
or synthetic local fixtures. PG17 disposable container ID
8a7f5850a004322b08ff8ef9b28ece51503a2db9a023ba89c10e39642601bf7a,
127.0.0.1:55450/duricare_rag_int_001_test, gov001_owner non-superuser/non-BYPASSRLS.
Entry data hashes for96 retained tables/four schemas match closure; only this
owned container was returned to exited state, volume retained. This is not a
production zero-data-loss or operational rollback guarantee.

Four deterministic generators reproduce their tested resources/fixtures exactly.
Initial new test compile used the wrong SDK PointId type; local javap1.18 confirmed
Common.PointId. A new Mockito setup also nested a mock call while stubbing and
caused four ERRORs; setup was corrected without weakening assertions. Those logs,
the first compile/no-test result and12PASS/4ERROR run are retained in run-history.
They are not final application PASS claims.

SKIP cases:
- `ctu.project.DuriCare.expert.ExpertPhase1AIntegrationTest#browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled`
- `ctu.project.DuriCare.knowledge.governance.PublicationMigrationTest#capturePristineDisposableCatalogOnlyWhenExplicitlyRequested`

Real-env DuriCareApplicationTests and opt-in *LiveTest are excluded/NOT RUN, as are
real providers, Telegram, production migration, actual-image rollout/backup/rollback
and UI/live RAG acceptance. Prior905-case implementation and reviewer60-case runs
remain historical, distinct from the fresh runs above. No scientific validity was
evaluated.

## Candidate, impact and remaining gates

Candidate.patch is the complete baseline-relative task candidate, including new
untracked task files; remediation.patch is the delta against the exact reviewed
52-file candidate. changed-files.json/CHANGED-FILES.md contain exact scope/hashes,
candidate-diff-check.json records whitespace/apply/reverse/reconstruction checks.
Unrelated existing worktree status entries are excluded from these task patches
and separately preserved, rather than cleaned or silently adopted. The actual
worktree git diff --check result is retained separately.

No SQL migration, entity/API/public DTO, env setting, default flag, actual adapter
binding, dependency, CI/Compose/frontend/FE-003 or deployment change is introduced
by remediation. Prior evidence expansion remains necessary before candidate startup
even with reader OFF; ddl-auto remains validate. Worker/activation/reader defaults
stay OFF. Existing startup privacy RLS/REVOKE initializers remain their separate
baseline behavior. Read RELEASE-AND-CONFIGURATION.md and unchanged-contract-schema-config.json.

Separate shared-docs.patch updates the eight requested registers with sanitized
remediation evidence against verified observed c7981df9…; canonical dirty docs are
not edited. Approved scheduler exception and frontend handoff are explicit; no new
frontend implementation or public detail route is implied.

Remaining gates: HUMAN exact-diff/Git review; explicit verified real provider/worker/
reader bean bindings and shared immutable fingerprint/isolated collection; live
publication mutation/receipt/retry/revoke and indexing/recovery acceptance; explicit
target migration authorization, effective privilege/startup review, actual-image
rollout and operational backup/rollback rehearsal; separate activation/consumer/
delivery acceptance. None is inferred from declared metadata or fixture PASS.

Prefer code rollback with nullable evidence columns retained; no destructive
rollback SQL is added/executed. Old source-built compatibility proof is historical,
not an actual deployed-image test. No stage/commit/push/PR/merge or production
action occurred. Suggested HUMAN commits: F2 raw page+tests, F1 approved display+
consumer/PG tests, then evidence/docs. Keep dependencies together for review.
