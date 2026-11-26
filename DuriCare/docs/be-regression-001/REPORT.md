# BE-REGRESSION-001 — historical RAG-origin regression repair

Date: 2026-11-26, Asia/Bangkok. READY FOR HUMAN REVIEW. No stage/commit/push, PR, merge or deploy.

The same 16 failures were reproduced on BE main 3ee78ba002cbe999f14c08b08aa37d2ad07cf73f, then eliminated by correcting two test fixtures. Application code, APIs, validators, SQL resources, dependencies, CI/Compose and runtime configuration are unchanged.

## Cause and change

- OriginLegacyIntegrationTest shared one schema/context across all methods. Its cutover case explicitly expanded origin storage, leaving later pre-cutover cases subject to new mandatory declarations. Those 15 failures occurred before their intended evidence-gate assertions. The cutover case now dirties its context; the next context creates a fresh unique pre-expansion schema. Every legacy case asserts that precondition. All owned schemas are tracked for fixture cleanup.
- The legacy inventory assertion no longer assumes it is the first test to create a publication. It captures all exact publication ID/manifest-hash pairs before expansion and compares the entire frozen inventory afterwards, retaining the byte-equivalent publication snapshot and SQL missing-origin rejection assertions.
- OriginImportIntegrationTest's next-revision success path omitted required origin declaration after expanding origin storage. It now supplies synthetic original-author/display-permission evidence through the normal draft API; a copied revision still has declarationConfirmed=false. Import lineage and zero-chunk checks remain.

No validator was loosened, no feature gate was disabled to turn the success cases green, and no failure was converted to SKIP. The original pre-cutover/grandfather semantics remain exercised rather than relabeling all legacy fixtures as post-cutover sources.

## Actual verification

| Run | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| Before fix, two integration suites | 23 | 16 | 0 | 0 |
| After fix, same two suites | 39 | 0 | 0 | 0 |
| Cutover between earlier/later cases, explicit name order | 3 | 0 | 0 | 0 |
| Fresh historical-equivalent broad, first run | 1638 | 1 | 0 | 14 |
| Targeted configuration-suite recheck | 5 | 0 | 0 | 0 |
| Final status of broad case set, latest result per suite | 1639 | 0 | 0 | 14 |

The pure unit control ran 27 PASS before editing. It overlaps the broad run and is not added to it. The 39 focused cases also overlap broad. There is no combined inflated total. All runs record exact commands, input hashes and actual XML. The 16 failing case keys match the historical baseline report at d21a3d102996c511a56b0d39069da990b3c14d21.

The broad first run contains one harness-induced failure in PublicationBindingConfigTest.defaultYamlKeepsGatesOffDdlSafeAndDocumentsBaselineInitializerRisk: the offline runner globally sets QDRANT_INITIALIZE_SCHEMA=false, while this isolated YAML test intentionally verifies the true default. The entire configuration suite was rerun without that environment variable, with synthetic credentials, blocked loopback endpoints and no application auto-configuration beans. Application/test assertions were not changed for this recheck. The final case-set row replaces only that suite's cases and is not a second all-broad execution. Raw failed XML/logs remain retained and visible. Counts overlap and must not be added.

Broad retains the historical exclusions: DuriCareApplicationTests, *Capture, ZoneSource*, FarmSetup*, ImportMigrationIntegrationTest and Weather*IntegrationTest. Named opt-in skips are in BROAD-SKIPS.json. These excluded cohorts, live providers, real startup/DB/role/pooler/fleet acceptance and semantic answer support are not certified by this run.

The explicit order probe selects batchEligibilityKeepsExactStageOrNullAndExactTopic, expansionPinsPopulatedLegacyInventoryAndV1EvidenceNeverInventsOrigin, then pgAuthorityAcceptsOnlyExactActiveRunPayloadAndReference. Its XML verifies the chosen order. It exercises populated inventory before cutover and a normal legacy case after the context reset; it does not force migration to be the last test.

## Method, boundaries and evidence

Windows Java 17 with cached Maven dependencies; mvn -o, local HTTP application fixtures with mocked providers, and task-owned loopback PostgreSQL 17. The disposable image is pinned in FIXTURE.json. Real credentials were stripped/replaced with synthetic placeholders and live opt-ins disabled. TestDatabaseGuard rejects the configured blocked dev URL as an alternative datasource. No main application process against shared DB was started.

The helper creates a private cluster/roles/databases and retains its volume. No network/firewall/credentials on VPS changed. The initial internal-network publish attempt could not expose a loopback port; the owned fixture was stopped and its prepared volume reused in a task-owned bridge container. Windows sandbox Git failures, unavailable engine and compile-path delay are tooling history, not extra test failures/passes; see TOOLING-ATTEMPTS.md.

Before/after XML and Maven logs are immutable separate directories under runs/. target/rag-origin output is build scratch, not the per-run authority; available completed-after output was copied with mtime/hash provenance. No raw token/HTTP response or SQL data is proposed for shared docs publication. NAMED-TEST-RESULTS.csv, TEST-SUMMARY.json and source/patch manifests provide sanitized traceability. Exact final Git file list, whitespace/apply/reverse/raw reconstruction and protected workspace checks are handed over with the external seal. Branch has no commit/PR reference yet.

## Documentation and limits

This repository report and shared-docs.patch record motivation, initial state, fix, test method, evidence IDs and unresolved scopes. The shared patch targets the approved docs revision 8a3115ee23976b13f48b54662ed18940917a8d4f; canonical/dirty docs were not edited or published. Source and report remain for post-report human review.

This repairs test-fixture correctness. It does not measure RAG semantic quality or agronomic effectiveness. Live ZONE-SOURCE onboarding, device-unit interpretation and FE successor integration remain separate. No production migration or flag change is required by these test/doc changes. Existing human merge may trigger CI/CD under unchanged policy, but no agent deploy is authorized.
