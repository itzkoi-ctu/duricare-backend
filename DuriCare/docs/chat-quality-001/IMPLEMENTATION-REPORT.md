> Historical citation-only phase. The current combined candidate is described in
> [DEEPSEEK-PRIMARY-REPORT.md](DEEPSEEK-PRIMARY-REPORT.md), including the new optional
> environment selector and fresh regression results. The old exact seal remains
> in the prior verification directory; its source is retained as parent-snapshot.

# CHAT-QUALITY-001 IMPLEMENTATION READY FOR HUMAN REVIEW

Date: 2026-11-22, Asia/Bangkok. Branch: `be/CHAT-QUALITY-001`.
Worktree: `E:/CTU/LuanVan/duricare-worktrees/chat-quality-001`.
Backend baseline: `70335189c962f08426c72c588ea12f72d65a0868`; docs reference: `0675e008d694c425422ea2fd4f3474ef7825d78e`.
Task entry and final remote observations are recorded separately in ENTRY.json
and REMOTE-FINAL.json. Latest-main discovery does not approve a new contract.

## Result and compatibility

The baseline returned unsupported citation drafts in Q03/Q04/Q05/Q07/Q08/Q09/
Q13/Q24/Q26/Q30. The corrected chat path refuses those entire drafts. A retrieved
source and its tier must match as one pair; a valid name cannot borrow another
result's authority. Null/blank names use “chưa xác định nguồn” with UNKNOWN.
Malformed explicit citations are refused rather than bypassing the parser.
Supported Markdown bold, case-insensitive matching, Unicode canonical forms and
parentheses in titles remain accepted.

The Gemini and DeepSeek paths use the same current-request collector. The actual
provider tag is retained. In governed mode a failed attribution discards the
collector and returns the existing governed refusal before server citations;
the existing Gate B prevents its persistence callback. In legacy mode the
deterministic UNVERIFIED_CITATION text is returned and can be saved as a refusal
under the normal conversation contract. No automatic model repair/retry added.

The correction applies to chat `ask`. Scheduler `assess` response enforcement is
unchanged; its shared diagnostic checker now also compares pairs and its shared
prompt clarifies the same source rule. Retrieval/ranking, memory assembly,
authorization, fallback-on429, tool registry, DTOs, weather algorithms, ingestion,
database SQL, dependencies and deployment configuration were not changed.

No environment additions, flag changes or migration are required. Existing
governed/worker/activation/import/weather defaults are preserved. Do not change
runtime gates merely to deploy this correction.

## Actual verification

| Run | PASS | FAIL | ERROR | SKIP | Meaning |
| --- | ---: | ---: | ---: | ---: | --- |
| CQ-BASELINE, identical thirty probes | 20 | 10 | 0 | 0 | Reproduced defect on pinned source |
| Initial corrected thirty probes | 30 | 0 | 0 | 0 | Same source/scenarios, guard corrected |
| CQ-FOCUSED | 90 | 0 | 0 | 0 | Nine suites; before final import order/persistence regression test |
| Broad attempt inside Windows sandbox | 824 | 6 | 50 | 512 | Failed; loopback sockets/private-root ACL constrained |
| Host ImportBoundaryTest check | 13 | 0 | 0 | 0 | Same source; private-root fixture succeeds outside sandbox |
| Host broad, in-process runner | 874 | 1 | 5 | 512 | Failed: parser children inherited Maven-only java.class.path |
| Parser checks in separate test JVM | 8 | 0 | 0 | 0 | Same source; normal Surefire fork fixes child classpath |
| CQ-BROAD, final candidate | 880 | 0 | 0 | 512 | Fresh offline run, includes final added test |

Compilation: PASS during Maven test lifecycle. CQ-BROAD binds
623 pom/src files before/after execution; hashes unchanged.
Existing offline agent/conversation/authorization/knowledge/governed/weather,
IoTLab/MQTT/Hard Alert and import tests selected by the broad run are listed in
test-results.json with actual per-suite counts. Database/live cases were skipped
by their existing explicit guards, not counted as PASS. No production credentials
were forwarded; no dependency downloads, full application launch or live service
calls were requested. Local HTTP fixture tests use existing test doubles.

PostgreSQL disposable tests, live providers/LLM, runtime acceptance, JAR deployment,
UI screenshots and expert semantic evaluation: NOT RUN for this application-only
offline correction. No schema/SQL changed. An initial Windows Mockito self-attach
attempt (`baseline-citation-probe`) was ABORTED before valid test results; its
wrapper's exit0 is not a PASS. Subsequent runs used the already cached Mockito
5.23.0 startup agent with Maven offline mode, without changing pom/dependencies.

Reproduction on this Windows checkout uses the sealed `run_maven.py` helper;
choose a new evidence name to preserve older logs, for example:

```powershell
python -B 'E:/CTU/LuanVan/verification/chat-quality-001-implementation-2026-11-22/run_maven.py' review-offline '*Test,*Tests'
```

It builds a private process environment, sets the cached Mockito startup agent
and invokes Maven `-o -B --no-transfer-progress -DforkCount=1 -Dtest=... test`.
Loopback/socket and NTFS owner ACL fixtures require an execution context that
permits those local operations. No real provider or production DB variables are
forwarded. The full application is not started. Database integration remains
guarded and skipped unless separately configured for an owned disposable fixture.

### Skipped suites in the broad run

No test database URL/live opt-in was supplied. The exact XML skips are:

| Suite | SKIP |
| --- | ---: |
| ctu.project.DuriCare.agent.config.AgentToolDiagnosticsLiveTest | 1 |
| ctu.project.DuriCare.config.HistoryRepositoryIntegrationTest | 4 |
| ctu.project.DuriCare.device.alert.HardAlertRuleEngineLiveTest | 1 |
| ctu.project.DuriCare.device.farmvisual.FarmVisualIntegrationTest | 41 |
| ctu.project.DuriCare.device.iotlab.IotLabDatabaseIntegrationTest | 18 |
| ctu.project.DuriCare.device.iotlab.IotLabLiveTest | 1 |
| ctu.project.DuriCare.device.iotlab.IotLabRecoveryLiveTest | 1 |
| ctu.project.DuriCare.device.iotlab.IotLabRoutingRepositoryIntegrationTest | 5 |
| ctu.project.DuriCare.device.iotlab.IotLabTimeWindowDiagnosticLiveTest | 2 |
| ctu.project.DuriCare.device.service.OverviewWeatherPoolIntegrationTest | 4 |
| ctu.project.DuriCare.device.source.SourceAcquisitionIntegrationTest | 14 |
| ctu.project.DuriCare.device.source.SourceAddressingIntegrationTest | 4 |
| ctu.project.DuriCare.device.source.SourceDiscoveryIntegrationTest | 9 |
| ctu.project.DuriCare.device.source.SourcePreflightIntegrationTest | 2 |
| ctu.project.DuriCare.device.source.SourceProjectionIntegrationTest | 8 |
| ctu.project.DuriCare.device.source.SourceQueryJpaTest | 5 |
| ctu.project.DuriCare.device.source.SourceSchemaMigrationTest | 19 |
| ctu.project.DuriCare.device.source.SourceSchemaStartupIntegrationTest | 5 |
| ctu.project.DuriCare.device.weather.WeatherArchiveIntegrationTest | 1 |
| ctu.project.DuriCare.device.weather.WeatherBatchWriteIntegrationTest | 2 |
| ctu.project.DuriCare.device.weather.WeatherConsumerIntegrationTest | 3 |
| ctu.project.DuriCare.device.weather.WeatherEvidenceIntegrationTest | 3 |
| ctu.project.DuriCare.device.weather.WeatherFoundationIntegrationTest | 5 |
| ctu.project.DuriCare.device.weather.WeatherHttpPoolIntegrationTest | 1 |
| ctu.project.DuriCare.device.weather.WeatherLegacyRoleIntegrationTest | 5 |
| ctu.project.DuriCare.device.weather.WeatherLimitsIntegrationTest | 5 |
| ctu.project.DuriCare.device.weather.WeatherQueryIntegrationTest | 9 |
| ctu.project.DuriCare.device.weather.WeatherReadinessIntegrationTest | 4 |
| ctu.project.DuriCare.device.weather.WeatherSchedulerIntegrationTest | 5 |
| ctu.project.DuriCare.device.weather.WeatherSnapshotConcurrencyIntegrationTest | 5 |
| ctu.project.DuriCare.device.weather.WeatherWorkerIntegrationTest | 9 |
| ctu.project.DuriCare.DuriCareApplicationTests | 1 |
| ctu.project.DuriCare.expert.ExpertHibernateMigrationTest | 1 |
| ctu.project.DuriCare.expert.ExpertMigrationTest | 11 |
| ctu.project.DuriCare.expert.ExpertPhase1AIntegrationTest | 16 |
| ctu.project.DuriCare.knowledge.governance.GovernanceIdentityIntegrationTest | 8 |
| ctu.project.DuriCare.knowledge.governance.GovernanceMigrationTest | 29 |
| ctu.project.DuriCare.knowledge.governance.GovernanceStartupIntegrationTest | 3 |
| ctu.project.DuriCare.knowledge.governance.GovernanceWorkflowMigrationTest | 6 |
| ctu.project.DuriCare.knowledge.governance.GovernedCompatibilityTest | 2 |
| ctu.project.DuriCare.knowledge.governance.GovernedConsumerIntegrationTest | 9 |
| ctu.project.DuriCare.knowledge.governance.GovernedEvidenceMigrationTest | 4 |
| ctu.project.DuriCare.knowledge.governance.GovernedGateIntegrationTest | 7 |
| ctu.project.DuriCare.knowledge.governance.ImportHttpIntegrationTest | 21 |
| ctu.project.DuriCare.knowledge.governance.ImportMigrationIntegrationTest | 3 |
| ctu.project.DuriCare.knowledge.governance.ImportStartupIntegrationTest | 4 |
| ctu.project.DuriCare.knowledge.governance.KnowledgeDecisionIntegrationTest | 18 |
| ctu.project.DuriCare.knowledge.governance.KnowledgeDraftIntegrationTest | 18 |
| ctu.project.DuriCare.knowledge.governance.KnowledgeHibernateMigrationTest | 1 |
| ctu.project.DuriCare.knowledge.governance.KnowledgeReviewIntegrationTest | 9 |
| ctu.project.DuriCare.knowledge.governance.KnowledgeSubmissionIntegrationTest | 7 |
| ctu.project.DuriCare.knowledge.governance.PublicationBindingPgTest | 6 |
| ctu.project.DuriCare.knowledge.governance.PublicationCatalogContextIntegrationTest | 8 |
| ctu.project.DuriCare.knowledge.governance.PublicationDisposableQdrantTest | 6 |
| ctu.project.DuriCare.knowledge.governance.PublicationIntegrationTest | 16 |
| ctu.project.DuriCare.knowledge.governance.PublicationMigrationTest | 9 |
| ctu.project.DuriCare.knowledge.governance.PublicationStartupIntegrationTest | 5 |
| ctu.project.DuriCare.knowledge.governance.PublicationWorkerIntegrationTest | 23 |
| ctu.project.DuriCare.knowledge.governance.PublicationWorkerMigrationTest | 4 |
| ctu.project.DuriCare.knowledge.governance.PublicationWorkerStartupTest | 4 |
| ctu.project.DuriCare.knowledge.importing.ImportAdmissionPgTest | 15 |
| ctu.project.DuriCare.owner.OwnerHttpSmokeTest | 1 |
| ctu.project.DuriCare.owner.OwnerIntegrationTest | 24 |
| ctu.project.DuriCare.owner.OwnerMigrationTest | 12 |

## Scope limits and release review

This is an explicit attribution guard, not an entailment checker. A supported
name/tier can still accompany an irrelevant or incorrect claim. Advice without
the contract's `Căn cứ:` marker is not classified by this guard. Alternative
citation prose without that marker is not validated. No guarantee of agricultural
correctness, full prompt-injection resistance or real-model tool choice follows.
Quoted historical citations or a model's malformed/multiline citation can cause
a conservative refusal; retrieve current evidence and use the existing one-line
format rather than trusting an earlier assistant turn. No long-lived evidence
cache or cross-turn source reuse was introduced.
Matching display labels does not identify a unique chunk/publication when
different results share a name and tier. Existing governed identity/revocation
checks remain responsible for provenance admission; they were not redesigned.

Before any claim of real-model quality improvement: review a human/expert-labeled
question/reference corpus, then approve the target/provider/budget and execution
separately. That approval has not been requested as a prerequisite to finishing
this authorized offline increment. Production rollout remains HUMAN-controlled.

Rollback: restore the previous application artifact through the normal release
process. No data transformation/schema rollback needed; no rollback was executed.
Recommended commit decomposition after exact-diff approval: (1) attribution guard
and paired prompt rules with regression tests; (2) scenario/evidence/thesis docs.
No stage, commit, push, PR, merge or deployment performed for this task.

## Exact changed/new file manifest

- `DuriCare/src/main/java/ctu/project/DuriCare/agent/config/AgentSystemPrompt.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/knowledge/CitationEvidence.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/service/AgentChatService.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/knowledge/CitationAttributionTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/ChatQualityScenariosTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/service/GovernedAgentConsumerTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/agent/tool/WeatherChatBoundaryTest.java`
- `DuriCare/docs/chat-quality-001/README.md`
- `DuriCare/docs/chat-quality-001/SCENARIOS.md`
- `DuriCare/docs/chat-quality-001/THESIS-NOTE.md`
- `DuriCare/docs/chat-quality-001/IMPLEMENTATION-REPORT.md`
- `DuriCare/docs/chat-quality-001/test-results.json`

## Evidence and binding

Evidence root: `E:/CTU/LuanVan/verification/chat-quality-001-implementation-2026-11-22`.

- CQ-BASELINE: BASELINE-INPUTS.json, BASELINE-RESULTS.json,
  baseline-citation-agent.log and baseline-reports/ XML.
- Failed infrastructure/fixture attempts are retained in baseline-citation-probe
  and broad-offline logs/JSON/XML. import-storage-host-check records the13/13
  same-source probe outside sandbox. No failed attempt is counted as PASS.
- broad-offline-host retains the failed in-process host attempt; parser-classpath-check
  records8/8 PASS with the normal Surefire fork. The final broad uses that fork;
  no Import production code or test assertion was changed to resolve harness faults.
- CQ-FOCUSED: focused-extended.json, log, inputs and reports/ XML.
- CQ-BROAD: broad-offline-final.json, log, inputs and reports/ XML.
- CQ-BINDING: FINAL-SEAL.json, MANIFEST.json, candidate.patch,
  PATCH-VERIFICATION.json, PRESERVATION-FINAL.json, REMOTE-FINAL.json.

The seal is generated after these docs and covers the exact full candidate;
its hash is delivered separately to avoid a circular self-hash. Patch creation
includes untracked files without staging. Reconstruction/apply/whitespace and
protected-workspace results are reported in PATCH-VERIFICATION/PRESERVATION.
Human review must bind to that seal, not an earlier log or moving worktree.

Preservation checks compare entry/final HEAD, full porcelain status and exact
staged-diff bytes for the original backend, dirty canonical docs and completed
FARM-VIS closure worktree. The original backend retains41 staged paths and hash
`9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb`;
its pre-existing untracked .vite files remain. Task index:0. These checks do not
provide byte snapshots of every pre-existing unstaged/untracked file; no task
writes were issued to those protected roots. Untouched task-worktree tracked
files are additionally compared against the pinned archive after LF normalization.
