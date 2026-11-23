> Superseded verification for the current candidate: see [F1/F2 remediation](REMEDIATION-REPORT.md). The original implementation/run results below remain historical; final remediation runs and source binding are recorded separately.

# RAG ORIGIN 001 backend implementation

RAG-ORIGIN-001 BACKEND IMPLEMENTATION READY FOR HUMAN REVIEW

Backend candidate is uncommitted on be/RAG-ORIGIN-001 at baseline a2d43f2c31a767f9be8bb11f9023a401fa0da71f. HUMAN approved D01–D08 of exact packet d088baf45717aa4e2cf601028a40a8104bb7cdcba447cdbefaadb8296eb97de3 and separately authorized this isolated worktree. The eleven approved normative files remain byte-identical. Approval and task baseline are separate records.

## Implemented behavior

Manual/import drafts accept independent origin declarations with strict validation, NFC normalization, display permission and private authorship evidence. Missing and explicit-null draft origin have distinct semantics. Import replay fingerprints include non-null origin while preserving old request vectors and reading historical receipts. Existing contributor ownership, expert verification, version and source/revision locks remain enforced. Unknown author can submit with a known class and explicit evidence. New revisions copy an unconfirmed declaration, permitting correction of historical mappings after account suspension before renewed confirmation.

Assigned expert decisions bind checkedOrigin and the locked public origin hash. Original mapped expert is excluded from reviewer assignment and decision. PENDING publication creation atomically copies the public snapshot outside the existing canonical manifest. Four private companion/inventory tables, deferred requirements, append-only guards and TRUNCATE rejection enforce the expansion. Existing verifier bodies remain unchanged. Generated successor verifiers and exact catalog checks recognize the reviewed new guards and reject drift. No vector payload, embedding input, collection, ranking, tier or point identity changes are introduced.

PG-authoritative snapshots remain private to trusted request objects. Gate B compares the selected origin snapshot and current exact publication before committing evidence v2. The new structured citation envelope appears on fresh and historical responses. A deterministic group ID identifies source/revision/publication and retains every chunk/locator. Passage requests enforce personal conversation ownership and current zone/farm access, then verify exact saved identities/hash and current publication eligibility. Revoked sources yield 410 while historical public metadata persists. Store failures yield a safe 503. The passage transaction uses short share locks, no business writes and no provider call.

Public origin is omitted from KnowledgeHit JSON, model tool messages and memory projection. KnowledgeHit textual diagnostics also exclude the new snapshot. Only approved pre-existing content/title/URL/locator fields continue to providers. Semantic support remains unevaluated. The UI list is admitted context supplied to AI, supportLevel RETRIEVED_CONTEXT and claimLinks empty.

## Verification

Final PostgreSQL execution 113 PASS, 0 FAIL, 0 ERROR, 0 SKIP. Offline execution 931 PASS, 0 FAIL, 0 ERROR, 571 SKIP. Totals are separate overlapping executions, not a unique coverage sum. Final input hashes remain bound to the candidate source.

The PostgreSQL-enabled selection contains 93 database integration/migration cases and 20 unit cases. The separate offline run does not configure PostgreSQL/Qdrant; its skipped cases are listed by XML reason in test-results.json. Only the named PostgreSQL selection was rerun with the disposable database; unselected database suites are not claimed PASS.

| PostgreSQL suite | PASS | FAIL | ERROR | SKIP |
| --- | --- | --- | --- | --- |
| KnowledgeCitationsTest | 4 | 0 | 0 | 0 |
| GovernedConsumerIntegrationTest | 10 | 0 | 0 | 0 |
| GovernedGateIntegrationTest | 15 | 0 | 0 | 0 |
| ImportHttpIntegrationTest | 21 | 0 | 0 | 0 |
| OriginConsumerIntegrationTest | 11 | 0 | 0 | 0 |
| OriginDeclarationTest | 16 | 0 | 0 | 0 |
| OriginImportIntegrationTest | 2 | 0 | 0 | 0 |
| OriginLegacyIntegrationTest | 1 | 0 | 0 | 0 |
| OriginMigrationTest | 5 | 0 | 0 | 0 |
| OriginWorkflowIntegrationTest | 22 | 0 | 0 | 0 |
| PublicationStartupIntegrationTest | 6 | 0 | 0 | 0 |

The existing governance/publication/import PostgreSQL regression has the following final results per named suite on identical source: 277 PASS, 0 FAIL, 0 ERROR, 1 SKIP. This is the latest complete result of each suite across the three runs below, not one execution or a sum of duplicate executions. No counts are added to the other selections as unique coverage.

The original additional run recorded {'tests': 273, 'failures': 4, 'errors': 18, 'skipped': 1, 'passed': 250}. It exposed fixture prerequisites: migration cases require non-superuser/non-BYPASSRLS owner accounts and local anon/authenticated test roles; the import privacy case additionally requires NOCREATEROLE and a synthetic browser account. The original PostgreSQL image initialization account was a superuser and those roles were absent. The bare-Hibernate fixture also omitted required MQTT placeholders although its client is mocked. Owned disposable roles and explicit synthetic placeholders corrected the fixture only; application code and assertions were not weakened. The failed suites were rerun completely with the appropriate profiles. Migration-role rerun: {'tests': 130, 'failures': 0, 'errors': 0, 'skipped': 1, 'passed': 129}. Narrow import-role run: {'tests': 3, 'failures': 0, 'errors': 0, 'skipped': 0, 'passed': 3}. Source hashes match all runs. Role definitions and flags are retained in FIXTURE-ROLE-SETUP.json and are not production-role evidence. The long 101-namespace worker cleanup test is retained from the original run when PASS.

| Existing PostgreSQL regression suite | PASS | FAIL | ERROR | SKIP | Exact run |
| --- | --- | --- | --- | --- | --- |
| GovernanceIdentityIntegrationTest | 14 | 0 | 0 | 0 | governance-regression-postgres |
| GovernanceMigrationTest | 66 | 0 | 0 | 0 | governance-role-rerun |
| GovernanceStartupIntegrationTest | 3 | 0 | 0 | 0 | governance-regression-postgres |
| GovernanceWorkflowMigrationTest | 19 | 0 | 0 | 0 | governance-role-rerun |
| GovernedEvidenceMigrationTest | 5 | 0 | 0 | 0 | governance-role-rerun |
| ImportMigrationIntegrationTest | 3 | 0 | 0 | 0 | import-privilege-postgres |
| ImportStartupIntegrationTest | 4 | 0 | 0 | 0 | governance-regression-postgres |
| KnowledgeDecisionIntegrationTest | 28 | 0 | 0 | 0 | governance-regression-postgres |
| KnowledgeDraftIntegrationTest | 20 | 0 | 0 | 0 | governance-regression-postgres |
| KnowledgeHibernateMigrationTest | 1 | 0 | 0 | 0 | governance-role-rerun |
| KnowledgeReviewIntegrationTest | 9 | 0 | 0 | 0 | governance-regression-postgres |
| KnowledgeSubmissionIntegrationTest | 7 | 0 | 0 | 0 | governance-regression-postgres |
| PublicationCatalogContextIntegrationTest | 9 | 0 | 0 | 0 | governance-regression-postgres |
| PublicationIntegrationTest | 16 | 0 | 0 | 0 | governance-regression-postgres |
| PublicationMigrationTest | 23 | 0 | 0 | 1 | governance-role-rerun |
| PublicationWorkerIntegrationTest | 31 | 0 | 0 | 0 | governance-regression-postgres |
| PublicationWorkerMigrationTest | 10 | 0 | 0 | 0 | governance-role-rerun |
| PublicationWorkerStartupTest | 4 | 0 | 0 | 0 | governance-regression-postgres |
| OriginMigrationTest | 5 | 0 | 0 | 0 | governance-role-rerun |

Local Spring HTTP tests used real controllers, authorization, JPA/JDBC, workflow, indexing engine and Gate A/B. Consumer tests used real ChatClient/tool execution with model doubles. Import tests used the actual parser child and dedicated local admission connection. Gemini-primary is explicitly pinned in the legacy consumer regression fixture because its scripts exercise that provider order. Application chat default remains DeepSeek, with both provider orders/429/503 covered by existing offline regressions. Notification delivery and vector/embedding/model ports are fake. No real provider was called.

Earlier evidence records include the inherited-fixture duplicate schema, a missing synthetic DB_URL sentinel, a missing test import, an invalid shared-trigger field reference, an import topology database-name mismatch and a replay-status assertion error. The trigger, parser compatibility and fixture problems were corrected and tested. Each attempt remains separately recorded. Final results supersede those attempts for the final source and do not erase them.

The first broad offline execution recorded 912 PASS / 19 ERROR / 571 SKIP. It exposed required citation-reader injection in reduced legacy contexts, unnecessary dereferencing of a message's conversation during history projection and a new snapshot check on legacy evidence in the offline evaluation double. The compatibility fixes keep the reader optional like the existing weather adapter, use the already-authorized conversation ID for history, and apply snapshot comparison only when new snapshots exist (the repository already returned true for empty legacy snapshots). The next focused run had 42 PASS / 1 FAIL because the history JSON assertion still expected seven fields; it now checks the eighth additive citations field and NONE for absent evidence. Final reruns below bind all these corrections.

The fixture cluster is Docker postgres:17, with task-owned container name duricare-rag-origin-001-pg-20261122, local port 55489 and databases duricare_rag_origin_test / knowledge_import_test. No real application credentials were forwarded. Target identity, stop and retained-volume evidence are in the external verification folder. Startup before/after expansion, catalog drift, old-writer rejection and populated legacy preservation were exercised on disposable PostgreSQL. An arbitrary old deployed binary is not a supported write-capable rollback artifact.

## API, database and deployment gates

New API members and endpoint follow approved-c0/API-DELTA.md. SQL resources are explicit only, with no JPA entity expansion or startup migration. There is no new origin environment flag. Compatible code retains legacy behavior before schema expansion, and expanded-schema writer requirements apply after the reviewed migration. RUNBOOK.md records ordered expansion, successor verifier installation, catalog checks, writer cutover and retention-first rollback.

A distinct non-owner runtime-role catalog/grant profile, real target topology/privacy/backup checks, actual migration, deploy and runtime acceptance require separate review. No executable real-database rollback or old-binary compatibility is claimed. Retain companions and evidence, pause incompatible writes and use a tested compatible artifact. No zero-loss or zero-downtime claim follows from these disposable fixtures.

Frontend code, Stitch screens/screenshots, real TEST runtime, live providers, semantic citation-support evaluation and performance/load testing are NOT RUN. Antigravity uses the same approved packet and fixtures after its design review. T12 remains open. D07 deliberately defers claim-to-passage mapping. Full acceptance therefore includes these later gates even though backend code is ready for human review.

## Preservation and exact diff

The original backend feature/expert-role retains 41 staged paths and exact staged diff SHA-256 9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb. Pending CHAT-QUALITY-002, dirty canonical docs and frontend are unchanged against entry HEAD/status/dirty-file hashes. Task index is empty. No stage, commit, push, merge, deployment, real DB mutation or canonical docs edit occurred.

The existing KnowledgeDraftIntegrationTest generated two receipts directly under DuriCare/verification/knowledge-phase1b1. These task-run outputs were preserved byte-for-byte outside the candidate in delivery-attempt-01; its tracked cleanup.txt was restored to pinned baseline bytes and the newly generated untracked HTTP receipt was relocated. GENERATED-OUTPUTS-RECEIPT.json records the hashes and actions. No implementation source changed and no unrelated checkout was cleaned. The initial unsealed report attempt is retained separately.

Candidate.patch, MANIFEST.json and FINAL-SEAL.json in E:/CTU/LuanVan/verification/rag-origin-001-implementation-2026-11-22 provide the complete diff and byte hashes, including untracked files. Strict patch apply/reverse, byte reconstruction, unchanged baseline files and git diff --check must pass before this report is sealed. The shared docs diff is prepared against the approved reference revision and needs reconciliation with canonical docs in its own review.

## Suggested human commit decomposition

1. Origin declaration/companion schema, generated verifier/catalog bridge and governance/import/review/publication integration with tests.
2. PG snapshot enrichment, structured fresh/history citations, scoped passage endpoint and privacy/consumer regression tests.
3. Approved contract reference, implementation evidence, rollout/rollback, shared docs and thesis proposal.

No commits or PRs were created by this task.

## Exact candidate file list

- DuriCare/docs/rag-origin-001/ACCEPTANCE-EVIDENCE.md
- DuriCare/docs/rag-origin-001/APPROVAL.json
- DuriCare/docs/rag-origin-001/approved-c0/ACCEPTANCE.md
- DuriCare/docs/rag-origin-001/approved-c0/API-DELTA.md
- DuriCare/docs/rag-origin-001/approved-c0/CONTRACT.md
- DuriCare/docs/rag-origin-001/approved-c0/DOCS-THESIS-DELTA.md
- DuriCare/docs/rag-origin-001/approved-c0/FE-HANDOFF.md
- DuriCare/docs/rag-origin-001/approved-c0/fixtures.json
- DuriCare/docs/rag-origin-001/approved-c0/ROLLOUT-ROLLBACK.md
- DuriCare/docs/rag-origin-001/approved-c0/SCHEMA-PROPOSAL.md
- DuriCare/docs/rag-origin-001/approved-c0/SHARED-DOCS.patch
- DuriCare/docs/rag-origin-001/approved-c0/SHARED-TASK-RECORD.json
- DuriCare/docs/rag-origin-001/approved-c0/SOURCE-TRACE.md
- DuriCare/docs/rag-origin-001/generate_bridge.py
- DuriCare/docs/rag-origin-001/IMPLEMENTATION-REPORT.md
- DuriCare/docs/rag-origin-001/RUNBOOK.md
- DuriCare/docs/rag-origin-001/SHARED-DOCS-IMPLEMENTATION.patch
- DuriCare/docs/rag-origin-001/TASK-BASELINE.json
- DuriCare/docs/rag-origin-001/test-results.json
- DuriCare/docs/rag-origin-001/THESIS-NOTE.md
- DuriCare/src/main/java/ctu/project/DuriCare/agent/controller/AgentTestController.java
- DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/AgentConversationService.java
- DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/IAgentConversationService.java
- DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/MessageResponse.java
- DuriCare/src/main/java/ctu/project/DuriCare/agent/dto/AgentAskResponse.java
- DuriCare/src/main/java/ctu/project/DuriCare/agent/knowledge/GovernedEvidence.java
- DuriCare/src/main/java/ctu/project/DuriCare/agent/knowledge/GovernedRetrievalService.java
- DuriCare/src/main/java/ctu/project/DuriCare/agent/knowledge/KnowledgeCitations.java
- DuriCare/src/main/java/ctu/project/DuriCare/agent/knowledge/KnowledgeCitationSnapshot.java
- DuriCare/src/main/java/ctu/project/DuriCare/agent/knowledge/KnowledgeHit.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceDtos.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceSchemaCheck.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceValidation.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernanceWorkflowSchema.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernedGateService.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/GovernedKnowledgeRepository.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/ImportGovernanceAccess.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeCitationAdvice.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeCitationReader.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeDraftService.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/KnowledgeReviewService.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/OriginCatalogBridge.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/OriginDeclaration.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/OriginSchema.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/OriginService.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationCatalogReadiness.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/PublicationService.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/importing/ImportDtos.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/importing/ImportJson.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/importing/ImportService.java
- DuriCare/src/main/resources/db/knowledge-origin-catalog-readonly.sql
- DuriCare/src/main/resources/db/knowledge-origin-catalog.json
- DuriCare/src/main/resources/db/knowledge-origin-expand.sql
- DuriCare/src/main/resources/db/knowledge-origin-verifiers.sql
- DuriCare/src/test/java/ctu/project/DuriCare/agent/knowledge/KnowledgeCitationsTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/config/ApiHistoryApiTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernedConsumerIntegrationTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/OriginConsumerIntegrationTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/OriginDeclarationTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/OriginImportIntegrationTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/OriginLegacyIntegrationTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/OriginMigrationTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/OriginWorkflowIntegrationTest.java
