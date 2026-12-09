# RAG-CANONICAL-EFFICIENCY-001 — implementation review

Status: **Implemented, tested on isolated PostgreSQL; NOT deployed or accepted live.**
Branch `codex/rag-canonical-efficiency-001`, base `df7ebbc43f86580e0b9c850a9328747319302f5b`
(main merge PR79, tree identical to reviewed predecessor f460426b).

## Problem and resulting behavior

The real care ADOPT request returned503 and independently left no plan/adoption/receipt. PostgreSQL
cancelled the governed eligibility query inside kp_receipt_valid → kp_snapshot_valid → kp_canonical.
The old string branch repeatedly sliced UTF-8 text and appended it. The optimized branch splits
characters once and uses an ordered string_agg with exactly the same escaping. Object allowlists,
field/array order, integer rejection, private-field rejection, canonical version and stored hashes
are unchanged. No eligibility cache, deadline increase, verification bypass or startup DDL.

The application authenticates either exact coherent legacy or optimized worker catalog. The explicit
apply/rollback changes canonical + verifier together, checks the full catalog/privacy/origin bindings,
supports finite reviewed PG representation aliases, and refuses mixed pairs or unrelated drift.
Historical foundation/worker/origin SQL and their expected catalog resources remain unchanged.

Production code: PublicationCatalogReadiness.java plus new PublicationCanonicalCatalog.java.
Resources: exact optimized functions/catalog, guarded apply, guarded rollback, read-only postcheck.
Do not execute the `-functions.sql` binding resource directly. Use only the reviewed guarded transport.
No API, table/column, env, model routing, source eligibility, vector identity or care business rule change.

## Exact changed files (relative to DuriCare)

- `src/main/java/ctu/project/duricare/knowledge/catalog/repository/PublicationCatalogReadiness.java`
- `src/main/java/ctu/project/duricare/knowledge/catalog/repository/PublicationCanonicalCatalog.java`
- `src/main/resources/db/knowledge-publication-canonical-apply.sql`
- `src/main/resources/db/knowledge-publication-canonical-catalog.json`
- `src/main/resources/db/knowledge-publication-canonical-functions.sql`
- `src/main/resources/db/knowledge-publication-canonical-postcheck.sql`
- `src/main/resources/db/knowledge-publication-canonical-rollback.sql`
- `src/test/java/ctu/project/duricare/knowledge/governance/PublicationCanonicalMigrationTest.java`
- `src/test/java/ctu/project/duricare/knowledge/governance/GovernedGateIntegrationTest.java`
- `src/test/java/ctu/project/duricare/knowledge/governance/PublicationWorkerIntegrationTest.java`
- `src/test/java/ctu/project/duricare/care/planning/CareCanonicalGateTestAccess.java`
- `docs/rag-canonical-efficiency-001/README.md`
- `docs/rag-canonical-efficiency-001/THESIS-PROPOSAL.md`
- `docs/rag-canonical-efficiency-001/VERIFICATION.json`
- `docs/rag-canonical-efficiency-001/ROLLOUT-AND-ROLLBACK.md`
- `docs/rag-canonical-efficiency-001/generate_canonical_migration.py`

## Verification and actual failures retained

- Maven offline test-compile: PASS with Java17, heap256MiB/SerialGC. Initial default-heap compile
  failed from Windows virtual-memory exhaustion; this is preserved in the investigation record.
- New focused scope: **20/20 PASS** on PG17.6/Java17, network none. Nineteen migration/canonical
  cases and one real care-command/governed-gate case. Within one canonical case, 42 values compared
  against Java on both PG versions (84 byte/hash comparisons); these are not 84 extra JUnit tests.
- Apply/repeat/postcheck/rollback LF and CRLF, caller search_path, unchanged rows/catalog on rollback,
  private/malformed input, Unicode/controls1–31, large UTF-8 strings, legacy/new mixed pair rejection,
  function/ACL/trigger/index/policy drift, origin expansion and reviewed compatible origin verifiers PASS.
  PostgreSQL cannot represent NUL in text; no NUL passage is claimed as a passed PG case.
- Synthetic active manifests: 3,027 / 23,915 / 26,817 bytes (1/12/11 chunks), at least the observed
  2,685 / 15,278 / 24,866 bytes. Real care services and actual governed gate use the SAME datasource
  and transaction, ten-second Spring/JDBC deadline, real PG receipts/snapshots, fake model/search only.
  First adopt 0.144s, activate 0.135s, second adopt 0.226s in focused fixture. These are local observations,
  not production latency/SLA. Five accepted gate calls include two worker validations plus three care
  commands. Source revoke blocks the next activation; task count stays 1 and operation receipts do not grow.
- Initial PG round 15/17 exposed CRLF postcheck and test catalog-context errors; fixed. Next 19/20
  exposed the fixture's incorrect GUC-timeout assumption; fixed to assert actual JDBC transaction TTL.
- Initial expanded run 402 cases: 314 PASS/87 FAIL/1 SKIP. Seventy-two failures shared the old worker
  fixture's missing IWeatherHistoryService bean; added one explicit MockitoBean, matching the gate
  fixture. Fifteen care failures came from using a runtime owner to insert operator-only test rules.
  Retests use separate role profiles. The initial run also exposed a Windows UTF-8 result-reader bug;
  subsequent harness reads explicitly as UTF-8. The next worker run passed 72 cases, but its AfterAll
  evidence write hit the read-only output mount. The final harness mounts only that owned output
  writable and the worker fixture explicitly applies the optimized migration.
  An intermediate container startup also refused the nested output mount until the owned ignored
  target directory was created. It ran no JUnit cases; the successful worker-verified round supersedes it.
  The large 101-namespace legacy test completed without a successfully dispatched cancellation; diagnostic/cancel attempts
  and the artifact-write failure remain historical, not a passed lifecycle. All logs are retained.
- **Latest disjoint class results: 401 PASS / 1 SKIP / 0 FAIL.** This is the latest result
  per class across the initial unaffected classes and the two corrected retests, not one clean full
  run and not an additive total of overlapping rounds. See VERIFICATION.json and named result evidence.
- Offline package/JAR binding PASS: both production classes match the tested frozen bytecode and
  all five packaged resources match reviewed bytes. No dependency installation or external provider.
- Java architecture/convention checker PASS on 930 source/test files; its 12 self-test fixtures PASS.
  Its reported limits remain syntactic imports/style, not a proof against every runtime dependency cycle.

| Class | Latest actual result |
| --- | --- |
| CareAiAdmissionSettingsTest | 9 PASS |
| CareAiEvidenceBindingTest | 18 PASS |
| CareAiHttpTest | 4 PASS |
| CareAiPostgresTest | 80 PASS |
| CareAiValidatorTest | 37 PASS |
| CarePlanCodecTest | 2 PASS |
| CarePlanHttpTest | 5 PASS |
| CarePlanPostgresTest | 20 PASS |
| CarePlanValueTest | 19 PASS |
| CareAiTransactionDiagnosticsTest | 4 PASS |
| CatalogFunctionBodiesTest | 4 PASS |
| PostgresCatalogRepresentationsTest | 2 PASS |
| CatalogFunctionBodiesIntegrationTest | 13 PASS |
| GovernedGateIntegrationTest | 18 PASS |
| PostgresCatalogCompatibilityTest | 31 PASS |
| PublicationCanonicalMigrationTest | 19 PASS |
| PublicationCatalogContextIntegrationTest | 9 PASS |
| PublicationCatalogContextTest | 2 PASS |
| PublicationMigrationTest | 23 PASS |
| PublicationWorkerIntegrationTest | 72 PASS |
| PublicationWorkerMigrationTest | 10 PASS |

The retained skip is PublicationMigrationTest.capturePristineDisposableCatalogOnlyWhenExplicitlyRequested
(publication.capture-catalog was not enabled; it writes a baseline capture, not a correctness test).
Care operator-seed tests are not proof
of runtime role permissions; the new exact migration and actual governed-care case passed separately
under an owner without SUPERUSER/BYPASSRLS. Existing Docker container/volume inventories were preserved;
each owned tmpfs-only fixture was removed. Broad repository-wide tests and remote CI were NOT RUN.

## Impact, rollout and remaining acceptance

See [ROLLOUT-AND-ROLLBACK.md](ROLLOUT-AND-ROLLBACK.md). Deploy compatible application first, then obtain
separate approval for exact production target/image/schema/owner/backup/writer pause and SQL hashes.
Old application rollback requires restoring the historical DB function/verifier pair first. Never
weaken the checker to make a migration pass. Apply/rollback use 5s lock and 60s statement timeouts;
postcheck uses a read-only transaction. No production SQL, restart, cloud/model call or live browser
test was performed in implementation. Historical failed proposals/operations/hashes/expiry stay intact.
The earlier live successor expires independently; do not extend it or blindly replay adoption.

No numeric fertilizer envelope, agronomic dose accuracy, physical watering, reminders or completed-work
acceptance is established. This addresses canonical verification cost before a new bounded live pilot.

Shared packet: E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123 at
8a3115ee23976b13f48b54662ed18940917a8d4f. Required blobs were verified/read in scoped sections;
large historical files were not claimed as fully reread. Canonical dirty docs and protected workspaces
remain untouched. The original backend index was observed with 41 staged entries. No staging, commit,
push, PR creation, merge or deployment by this task. Fetch had a missing-object error; exact base/main
objects and identical predecessor tree were independently verified before creating the task branch.

Human review is required before commit/push under AGENTS.md. Full candidate patch and source/JAR/test
bindings are in the task review packet; future commit/PR references are intentionally absent.
