# GOV-002 K01–K46 evidence

Definitive fresh run: final-offline-03. Exact suite/case names and counts are in target/gov-002/test-results.json. PASS means the declared synthetic backend scope; frontend and production are not inferred.

| ID | Result | Fresh named evidence |
|---|---|---|
| K01 | PASS (backend scope) | KnowledgeDraftIntegrationTest.K01_adminAndVerifiedCreateAtomicDraftsWithRealRowsAndAudit |
| K02 | PASS (backend scope) | KnowledgeDraftIntegrationTest.K02_unauthorizedStatusesCannotWriteButSuspendedOwnerCanReadExistingDraft |
| K03 | PASS (backend scope) | KnowledgeDraftIntegrationTest.K03_otherExpertCannotReadWriteHistoryOrCountPrivateDraft |
| K04 | PASS (backend scope) | KnowledgeDraftIntegrationTest.K04_adminCanReadButCannotEditAnotherContributorsDraft |
| K05 | PASS (backend scope) | KnowledgeDraftIntegrationTest.K05_validationRejectsEnumsLimitsDuplicateAndForeignChunkIdsWithoutPartialSave |
| K06 | PASS (backend scope) | KnowledgeDraftIntegrationTest.K06_lateChunkFailureRollsBackSourceRevisionAndAudit |
| K07 | PASS (backend scope) | KnowledgeDraftIntegrationTest.K07_twoConcurrentPutsSameVersionHaveOneWinnerAndOneAudit |
| K08 | PASS (backend scope) | KnowledgeDraftIntegrationTest.K08_serverManagedFieldsRejectedAtRootMetadataAndChunkLevel |
| K09 | PASS (backend scope) | KnowledgeDraftIntegrationTest.K09_paginationFiltersAndBoundsUseRepositoryScope |
| K10 | PASS (backend scope) | KnowledgeSubmissionIntegrationTest.K10_incompleteDraftSavesButSubmissionReturnsFieldErrorsWithoutMutation |
| K11 | PASS (backend scope) | KnowledgeSubmissionIntegrationTest.K11_submissionPinsSnapshotActorClockAndPolicy |
| K12 | PASS (backend scope) | KnowledgeSubmissionIntegrationTest.K12_submittedContentImmutableThroughHttpAndSql |
| K13 | PASS (backend scope) | KnowledgeSubmissionIntegrationTest.K13_withdrawRetainsSnapshotAndAtomicAudit |
| K14 | PASS (backend scope) | KnowledgeSubmissionIntegrationTest.K14_clonePreservesLogicalChunksAndHistory |
| K15 | PASS (backend scope) | KnowledgeSubmissionIntegrationTest.K15_concurrentClonesOneWinsAndOneConflicts |
| K16 | PASS (backend scope) | KnowledgeSubmissionIntegrationTest.K16_repeatedOrStaleSubmissionDoesNotDuplicateAudit |
| K17 | PASS (backend scope) | KnowledgeReviewIntegrationTest.K17_assignmentAndAdminQueueCommitAtomically |
| K18 | PASS (backend scope) | KnowledgeReviewIntegrationTest.K18_invalidCandidatesHaveSameGenericErrorAndNoAssignment |
| K19 | PASS (backend scope) | KnowledgeReviewIntegrationTest.K19_assignedSnapshotDoesNotExposeSourceHistoryOrLatestPointer |
| K20 | PASS (backend scope) | KnowledgeReviewIntegrationTest.K20_unassignedReviewerHasEmptyQueueAndPrivateNotFound |
| K21 | PASS (backend scope) | KnowledgeReviewIntegrationTest.K21_reassignmentRevokesOldAccessAndPreservesHistory |
| K22 | PASS (backend scope) | KnowledgeReviewIntegrationTest.K22_competingAssignmentsOneSuccessOneConflict; KnowledgeReviewIntegrationTest.K22_competingReassignmentsOneWinsAndAdvancesExactlyOneVersion |
| K23 | PASS (backend scope) | KnowledgeReviewIntegrationTest.K23_withdrawInReviewCancelsAssignmentAndRevokesAccess |
| K24 | PASS (backend scope) | KnowledgeReviewIntegrationTest.K24_suspendedReviewerBlockedWhileAdminCanReassign |
| K25 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K25_approvalIsAtomicAndBoundToExactSnapshotAndPolicy |
| K26 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K26_invalidApprovalDoesNotPartiallyDecide(String)[1]; KnowledgeDecisionIntegrationTest.K26_invalidApprovalDoesNotPartiallyDecide(String)[2]; KnowledgeDecisionIntegrationTest.K26_invalidApprovalDoesNotPartiallyDecide(String)[3]; KnowledgeDecisionIntegrationTest.K26_invalidApprovalDoesNotPartiallyDecide(String)[4]; KnowledgeDecisionIntegrationTest.K26_invalidApprovalDoesNotPartiallyDecide(String)[5]; KnowledgeDecisionIntegrationTest.K26_invalidApprovalDoesNotPartiallyDecide(String)[6] |
| K27 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K27_changesRequestedCloneResubmitAndApprovePreservesV1 |
| K28 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K28_rejectionRetainsReasonAndAllowsSubsequentRevision |
| K29 | PASS (backend scope) | GovernanceWorkflowAccessTest.K29_systemInvocationCannotGainGovernanceAuthorityOrReachPersistence(Role)[1]; GovernanceWorkflowAccessTest.K29_systemInvocationCannotGainGovernanceAuthorityOrReachPersistence(Role)[2]; KnowledgeDecisionIntegrationTest.K29_onlyCurrentVerifiedReviewerCanDecide |
| K30 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K30_committedLossOfEligibilityBlocksDecision(String)[1]; KnowledgeDecisionIntegrationTest.K30_committedLossOfEligibilityBlocksDecision(String)[2] |
| K31 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K31_accountDisableCommittingFirstBlocksPreviouslyAuthenticatedDecision; KnowledgeDecisionIntegrationTest.K31_decisionLockingFirstCompletesBeforeConcurrentAccountDisable; KnowledgeDecisionIntegrationTest.K31_profileFirstSuspensionSerializesWithoutCachedAuthorizationOrDeadlock |
| K32 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K32_competingMutationsHaveOneWinnerAndCoherentAudit(String)[1]; KnowledgeDecisionIntegrationTest.K32_competingMutationsHaveOneWinnerAndCoherentAudit(String)[2]; KnowledgeDecisionIntegrationTest.K32_competingMutationsHaveOneWinnerAndCoherentAudit(String)[3] |
| K33 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K33_decisionsAndAuditRejectSqlUpdateDeleteAndTruncate |
| K34 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K34_completedReviewerReadsOnlyDecidedSnapshotAfterNewDraftExists |
| K35 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K35_invalidChunkCommentsAreRejected(String)[1]; KnowledgeDecisionIntegrationTest.K35_invalidChunkCommentsAreRejected(String)[2]; KnowledgeDecisionIntegrationTest.K35_invalidChunkCommentsAreRejected(String)[3] |
| K36 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K36_declaredConflictRequestsReassignmentWithoutDecision |
| K37 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K37_privateLookupValidationAndVersionErrorsDoNotRevealAccounts |
| K38 | PASS (backend scope) | KnowledgeDecisionIntegrationTest.K38_workflowNeverCallsEmbeddingVectorOrLlmProviders |
| K39 | NOT RUN — frontend/browser responsibility | Antigravity/integration evidence required |
| K40 | NOT RUN — frontend/browser responsibility | Antigravity/integration evidence required |
| K41 | NOT RUN — frontend/browser responsibility | Antigravity/integration evidence required |
| K42 | NOT RUN — frontend/browser responsibility | Antigravity/integration evidence required |
| K43 | NOT RUN — frontend/browser responsibility | Antigravity/integration evidence required |
| K44 | NOT RUN — frontend/browser responsibility | Antigravity/integration evidence required |
| K45 | PASS (backend scope) | Exact existing regression/migration/startup names in test-results.json and acceptance-evidence.json |
| K46 | PASS (backend scope) | Exact existing regression/migration/startup names in test-results.json and acceptance-evidence.json |

K29 includes system identity rejection before persistence. K31 uses controlled account/profile locks and real HTTP decisions, including both account-disable orderings. K32 asserts one successful transition and coherent audit in actual competing requests; a request begun after revocation retains private 404 behavior. K38 checks zero embedding/chat/vector/Qdrant/notification interactions after every decision case. K46 includes first/repeated and populated-review migration preservation, drift/atomic failure, inherited/SET-only/MAINTAIN privileges, read-only preflight and full-model startup. Seven opt-in live/browser skips remain SKIP, not PASS.
