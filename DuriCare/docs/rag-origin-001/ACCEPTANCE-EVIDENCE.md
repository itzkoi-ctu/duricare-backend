> Superseded verification for the current candidate: see [F1/F2 remediation](REMEDIATION-REPORT.md). The original implementation/run results below remain historical; final remediation runs and source binding are recorded separately.

# Acceptance evidence

All application evidence uses synthetic accounts/content, guarded disposable PostgreSQL and fake model/vector/embedding ports. HTTP means the locally started Spring application. Semantic support remains unevaluated under D07.

| Case | Evidence | Result and boundary |
| --- | --- | --- |
| T01/T02 | OriginImportIntegrationTest.externalImportOriginSurvivesReviewAndPublicationRegardlessOfUploader | PASS through real upload, extraction, confirm, replay, review and PENDING publication for ADMIN/EXPERT. Index/retrieval separately exercised by consumer/workflow fixtures |
| T03 | OriginWorkflowIntegrationTest.mixedSourcesShareRetrievalAndPreserveReviewedSnapshotsThroughGateB and originalExpertCannotReviewProxyContributionAndStaleHashRollsBackDecision | PASS declared specialist/proxy origin and independent review binding |
| T04 | OriginDeclarationTest, unknownAuthorPassesNormalSubmissionReviewAndPublicationWithoutInventedBibliography, OriginLegacyIntegrationTest | PASS external unknown author, legacy unknown class and named/withheld validation. FE labels NOT RUN |
| T05 | originChangesRequireFreshReviewAndOldSnapshotKeepsOldAuthor, copiedHistoricalAuthorCanBeCorrectedAfterAccountSuspension, freshAndHistoryCitationsOpenOnlyOwnedExactPassages | PASS revision immutability, copied unconfirmed mapping, fresh/history snapshot and 410 after revoke |
| T06 | OriginConsumerIntegrationTest.bothClassesTraverseTheSameToolAndPersistDistinctVerifiedGroups | PASS same actual tool/retrieval/Gate A/B route with model double, both groups open exact content, new names/classes excluded from provider tool data. Semantic claim support NOT RUN |
| T07 | Existing retrieval/consumer unit and PG regressions | PASS single-source/no-knowledge paths, unchanged ranking and no class weighting |
| T08 | OriginWorkflowIntegrationTest revoke/replacement/sourceShareLock probes and OriginConsumerIntegrationTest revoke/persistence failure probes | PASS concurrent PG lock/revalidation and atomic persistence rollback |
| T09 | KnowledgeCitationsTest.groupingKeepsAllLocatorsAndSeparatesRevisionsAndPublications | PASS server grouping and exact links. FE grouping/mobile NOT RUN |
| T10 | KnowledgeCitationsTest.malformedOrPlainModelContentCannotCreateVerifiedMetadata | PASS backend projection never parses model text. FE badge behavior NOT RUN |
| T11 | HTTP owned-passage, changed-farm, expert/anonymous/foreign-admin probes, original-author conflict and fake provider serialization | PASS exercised BE ownership/private-field projection. Actual deployments/roles and FE NOT RUN |
| T12 | Approved C0 FE-HANDOFF and synthetic fixtures | NOT RUN, Antigravity implementation and HUMAN-approved Stitch remain pending |

Final exact test names/counts and input hashes are in final-postgres-v2-reports, final-offline-v2-reports and the associated JSON records. Earlier failed attempts are retained in the evidence folder. No previous task's suite results count as fresh evidence here.
