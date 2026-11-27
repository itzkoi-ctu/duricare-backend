# Thesis review proposal — BE-ZS-ASSIGN-LATENCY-001

- Evidence ID: EVD-ZS-ASSIGN-LATENCY-001-20261127.
- State: Implemented and Tested locally; live cause/rollout/acceptance Unresolved. Academic conclusions remain HUMAN-reviewed proposals.
- Motivation: reduce initial TEST IoTLab ASSIGN failures under database round-trip pressure, without weakening admission or extending the approved transaction deadline.
- Initial source: main c6770df85c8eb19dc8f7de941ee8d5a80dcd3fd7; dedicated branch be/ZS-ASSIGN-LATENCY-001. No implementation commit/PR exists yet.
- Local mechanism Verified: unchanged code fails at 125 ms injected per SQL execute, returns ZS_STORE_UNAVAILABLE and leaves business state unchanged. This is not proof of the exact historical VPS exception.
- Decisions: batch metadata and receipt reads; transaction-bound reuse of actual locks; reference plus explicit refresh; unchanged 10/2/5-second deadlines; allowlisted diagnostics. No new API/schema/env/dependency.
- Modules: SourceSchemaCheck, ZoneSourceDatabase, ZoneSourceRoutingCoordinator, SourceRoutingService, IotLabSourceBindingService, ZoneSourceService, ZoneSourceSqlDiagnostics; five test/helper files, including the configured-username ownership check in the recovery fixture.
- Final local regression: 548 PASS / 0 FAIL / 0 ERROR / 4 SKIP. Counts use the last result per suite, not a sum of overlapping attempts. Exact names, skips and logs are retained.
- Initial ASSIGN statement/commit events: 135 to 63. Final 125 ms case 8731 ms; 145 ms case 9905 ms, both PASS. These are local test observations, not network benchmarks, SLAs or agricultural outcomes.
- Challenges: metadata batching alone insufficient; 145 ms initially failed until duplicate fetches were removed; broad runner initially missed Boot placeholders, retained and corrected only for the affected suite.
- Planned: human code review, separate publication/merge/deployment, fresh operator readback and approved live successor. The old operation is not automatically retried. Complete phase acceptance remains open.
- Shared-doc input: DOCS_ROOT E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123; immutable DOCS_REVISION 8a3115ee23976b13f48b54662ed18940917a8d4f. Canonical docs remain unchanged.
- Evidence: zs-assign-latency-001-20261127/ (REPORT, TEST-RESULTS, LATENCY-RESULTS, candidate.patch, CANDIDATE-MANIFEST, FINAL-SEAL), with prior incident evidence kept separately. No secret or private local DB credential belongs in the public packet.
