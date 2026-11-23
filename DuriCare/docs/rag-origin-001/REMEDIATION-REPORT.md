# RAG ORIGIN 001 remediation

RAG-ORIGIN-001 REMEDIATION READY FOR HUMAN REVIEW

HUMAN supplied the independent review requesting F1/F2 remediation. This successor preserves the eleven-file approved C0 packet d088baf45717aa4e2cf601028a40a8104bb7cdcba447cdbefaadb8296eb97de3, the reviewed 63-file candidate snapshot, and the prior seal 74bae22d7a7d189f219e2db910ad321e941af3c9aaca3abb7b12712d8b80f14b. The original patch hash was 6e99c73ca23c7d98cd0ae0b96fe23f6d15539c53981bd1d49e111dbe46d89283. No previous seal or evidence was overwritten. The worktree remains be/RAG-ORIGIN-001 at a2d43f2c31a767f9be8bb11f9023a401fa0da71f.

## Findings and behavior

F1 PASS: KnowledgeCitationSnapshot compares HTTP/HTTPS schemes with equalsIgnoreCase, consistent with draft validation, while preserving the exact URL string and existing hash inputs. Credentials, missing hosts and unsupported schemes remain rejected. Before the fix the frozen URL regression had 11 PASS / 3 ERROR: uppercase/mixed-case HTTP(S) cases failed. After the fix all URL unit cases pass. KnowledgeCitationUrlReadTest runs real repository validation/mapping, snapshot matching, fresh/history projection (v1 legacy and v2 declared), and exact passage lookup against synthetic authoritative row/JDBC doubles for three URL spellings and legacy/external/expert origins. No URL is fetched or immutable manifest rewritten.

The pre-existing PublicationService and frozen SQL manifest contract require literal lowercase http(s):// on new writes. That independent write restriction is unchanged. Mixed-case read-path tests use synthetic retained-row adapters and do not claim a mixed-case source can be newly published through that writer. Normal HTTP/PostgreSQL workflow tests cover the permitted lowercase URL for both declared classes, fresh/history equality, exact content/hash, revoke410 and authorization; legacy populated-inventory tests preserve its URL/hash. Altering publication write semantics would be a separate contract change, not part of F1.

F2 PASS: OriginService separates bound-declaration verification from current original-expert eligibility. Every reviewed decision still requires the locked declaration, save sequence, metadata hash and original-author conflict exclusion. Only positive approval checks current author eligibility and checkedOrigin/originHash. Submission and publication retain their strict current-author checks. Independent REJECTED/CHANGES_REQUESTED can close the assigned review after original-author suspension without creating an approval companion. Normal-entry tests create and submit, assign an independent expert, suspend the mapped author, assert approval400 rolls back, then assert each negative outcome200, completed assignment, exactly one decision, zero positive companion and publication refusal. A separate approved-then-suspended case verifies publication remains denied. Tests also cover stale bindings and self-review for all outcomes.

Both original negative-decision reproductions failed before the fix with expected200/actual400 and origin.originalExpertUserId. Before/after run records, source hashes and failed logs are retained. The URL regression method is unchanged between its before/after executions. The negative-decision test's later publication-refusal assertion was corrected as described below; its reproduced HTTP200 expectation is retained. SQL resources, schemas, catalog hashes, env/default flags, dependencies, provider routing and deployment files are unchanged by remediation.

The first post-fix focused run recorded27PASS/2FAIL, solely because the new negative-publication assertions expected409 while the existing API returns400 publication_ineligible. Negative decisions, assignment closure and rollback assertions had already passed. The assertion was corrected to the existing contract; application publication behavior was unchanged. The startup receipt records an initial pg_isready check arriving before PostgreSQL was ready; readiness was confirmed before database test execution.

## Actual verification

| Execution | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| Final PostgreSQL selection, includes unit cases | 141 | 0 | 0 | 0 |
| Final broad offline | 955 | 0 | 0 | 573 |

| Final PG-enabled suite | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| KnowledgeCitationsTest | 14 | 0 | 0 | 0 |
| GovernedConsumerIntegrationTest | 10 | 0 | 0 | 0 |
| GovernedGateIntegrationTest | 15 | 0 | 0 | 0 |
| ImportHttpIntegrationTest | 21 | 0 | 0 | 0 |
| KnowledgeCitationUrlReadTest | 9 | 0 | 0 | 0 |
| OriginConsumerIntegrationTest | 11 | 0 | 0 | 0 |
| OriginDeclarationTest | 16 | 0 | 0 | 0 |
| OriginImportIntegrationTest | 2 | 0 | 0 | 0 |
| OriginLegacyIntegrationTest | 1 | 0 | 0 | 0 |
| OriginMigrationTest | 5 | 0 | 0 | 0 |
| OriginReviewDecisionTest | 5 | 0 | 0 | 0 |
| OriginWorkflowIntegrationTest | 26 | 0 | 0 | 0 |
| PublicationStartupIntegrationTest | 6 | 0 | 0 | 0 |

Exact suites, XML assertions and input hashes are in final-postgres.json/reports and final-offline.json/reports. All pom/src input hashes match the final candidate. Offline database/Qdrant/live guarded cases remain SKIP with exact reasons in test-results.json. Counts are separate overlapping executions. Prior 277PASS/1SKIP governance aggregation is historical and NOT RERUN for remediation. New PostgreSQL runs use synthetic accounts, content and local guarded databases; model/vector/embedding/notification ports are fake. No production credentials or provider environment is forwarded. F1 authoritative-row tests are unit adapters; F2 is normal local HTTP/PostgreSQL execution. The reused task-owned container is stopped afterward, volumes retained; receipts include exact target ID/labels/port, readiness, roles and stop.

## Source authority and preservation

Remote main is freshly observed as ff16dca206d164adbd8e780160a5a9b101b01084 (CHAT-QUALITY-002 merge), with frontend 2499b250151b14203d3a686baa66527b3ddf146e and docs b7d4812ee485d818b40e0a2c7d9e53c2a2ec4b24. Chosen backend baseline remains a2d43f2c31a767f9be8bb11f9023a401fa0da71f. Reviewed remote changed paths are recorded in REMOTE-ENTRY.json; no remediation source overlaps them, but merged-main integration is NOT RUN. No automatic rebase/merge/pull occurred. Latest docs main is not contract approval.

The pending CHAT-QUALITY checkout changed between the original delivery and this remediation entry following its HUMAN-approved publication. Preservation is compared with the fresh remediation entry; this task makes no writes there. Original backend feature/expert-role still has41 staged entries and staged diff SHA256 9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb. Task index0, canonical docs/frontend unchanged. No stage/commit/push/PR/merge/deploy, real migration or real provider operation.

Full candidate.patch, remediation.patch (delta against the reviewed candidate), MANIFEST.json, PATCH-VERIFICATION.json and FINAL-SEAL.json bind the final files. Strict apply/reverse/reconstruction and git diff --check are required before sealing. The original entry snapshot is retained so the human can distinguish F1/F2 corrections from the complete candidate.

## Remaining gates

No new environment variable or automatic migration. Existing validate/SQL-init-never configuration is retained. Original RUNBOOK.md remains the rollout/rollback proposal. Real runtime role/topology profile, target backup/migration/rollback validation, deployment, runtime acceptance, FE/Stitch/mobile, and merged-main integration require their separate review. No zero-loss or arbitrary old-binary writer rollback claim. D07 remains RETRIEVED_CONTEXT with empty claimLinks: chưa đánh giá mức hỗ trợ của trích dẫn.

Suggested human commit unit: F1/F2 application corrections plus regressions and this successor evidence, reviewed with the complete origin candidate. Do not publish the prior patch hash as the corrected candidate.

## Files changed relative to reviewed candidate

Production:
- DuriCare/src/main/java/ctu/project/DuriCare/agent/knowledge/KnowledgeCitationSnapshot.java
- DuriCare/src/main/java/ctu/project/DuriCare/knowledge/governance/OriginService.java

Regression:
- DuriCare/src/test/java/ctu/project/DuriCare/agent/knowledge/KnowledgeCitationsTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/OriginWorkflowIntegrationTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/OriginLegacyIntegrationTest.java
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeCitationUrlReadTest.java (new)
- DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/OriginReviewDecisionTest.java (new)

Task documentation:
- DuriCare/docs/rag-origin-001/REMEDIATION-REPORT.md (new)
- DuriCare/docs/rag-origin-001/IMPLEMENTATION-REPORT.md (historical-result/successor notice)
- DuriCare/docs/rag-origin-001/ACCEPTANCE-EVIDENCE.md (successor evidence for T05/T06/T11)
- DuriCare/docs/rag-origin-001/THESIS-NOTE.md (review correction traceability)
- DuriCare/docs/rag-origin-001/test-results.json (current results plus labeled historical submission)

All other original candidate files remain unchanged, including the exact approved packet and migration resources. Full candidate files and raw hashes are in MANIFEST.json.
