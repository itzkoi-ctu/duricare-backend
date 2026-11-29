# RAG ORIGIN backend release procedure

The approved C0 packet is preserved in approved-c0. APPROVAL.json records the subsequent HUMAN decision. This procedure accompanies an uncommitted backend candidate for review. Real database operations and deployment require their existing separate authorization.

## Configuration and prerequisites

There is no new environment flag. Before expansion, the compatible backend retains the legacy governance workflow and rejects a non-null origin declaration with origin_schema_not_ready. After expansion, schema presence enables the companion requirements. All governance, import, review and publication writers must run the compatible backend before writes resume. Existing publication, worker, reader, activation and import flags retain their operator-managed values. The application continues to use Hibernate validate and SQL initialization never.

Origin declarations and citation snapshots use PostgreSQL. The vector collection, embedding input, existing manifest hashes, point IDs, receipt checks, tier policy and ranking are retained. No reindex is required for public attribution. Existing publications enter the frozen legacy inventory with their exact manifest hashes and unknown origin.

The application role needs its existing governance privileges plus companion table access and execution of the new invoker functions under the reviewed deployment topology. The catalog currently accepts owner-only companion ACLs, matching the existing private import catalog convention. A deployment using a distinct runtime role needs a reviewed privilege/catalog profile and disposable tests before enablement. Broad grants or owner membership must not be used as an improvised workaround.

## Proposed operator sequence after separate target approval

1. Pin the reviewed candidate artifact, SQL files, generated catalog and configured schema. Verify the target database identity, table owner, server version, backup/recovery evidence and all writer versions through the deployment's existing procedure.
2. Pause governance creation/saving/submission, import confirm, review decisions and publication creation. Stop publication workers for the cutover and account for pending jobs. Record existing public rows and legacy function/catalog hashes. This procedure changes no MQTT or operational acquisition behavior.
3. Validate the schema identifier before replacing `__SCHEMA__`. Execute `src/main/resources/db/knowledge-origin-expand.sql` with psql ON_ERROR_STOP against the approved target. The script locks the relevant base tables, captures the existing publication inventory, installs companion tables/guards/privacy and commits once.
4. Execute `src/main/resources/db/knowledge-origin-verifiers.sql` while writes remain paused. This installs independently named successor verifiers. Existing function bodies stay intact. The two scripts have separate transactions, so a failure of the second keeps the expanded schema and requires inspection while writes remain paused. Never re-run the first script blindly because its precheck rejects an existing expansion.
5. Follow the corrected [public-schema rollout procedure](../rag-origin-public-001/ROLLOUT.md) and generate the operator packet from the exact reviewed JAR. The complete catalog is checked under a short `pg_catalog` deparser context, with every function body bound to that JAR after schema substitution; raw equality against the unbound template JSON is not the runtime check. Also run the unchanged publication and governance prerequisite checks through the compatible backend. An absent guard, unexpected policy, owner/ACL drift or altered function body prevents readiness. Do not disable guards to make a check pass.
6. Start the reviewed compatible backend through the human-controlled deployment process. Verify startup with validate/never, test the versioned draft, review and publication flow on approved synthetic TEST data, then resume writes. Existing pending legacy jobs retain their inventoried unknown origin.
7. Deploy the frontend adapter and HUMAN-approved origin designs through its own review. Bind `citations` on both fresh answers and history. Model prose never supplies verified origin metadata. Check the exact scoped passage route and cross-user/farm denials before closing runtime acceptance.

No production command was executed to verify this sequence. Disposable test receipts and exact results belong in IMPLEMENTATION-REPORT.md.

## Failure and rollback

On a migration or readiness failure, keep evidence and keep origin-sensitive writes paused. Retain all new tables and immutable evidence. Do not drop companion records, rewrite old manifests, relabel legacy sources or refund/replay publication operations without their existing idempotency rules.

Frontend rollback can display plain legacy content while retaining structured snapshots in PostgreSQL. Backend rollback must use an explicitly tested compatible reader/writer. Old binaries may reject new import receipt members, and the new database guards reject missing declaration/review/publication companions. An arbitrary old binary is therefore not an approved write-capable rollback target. A real rollback artifact and restoration test remain deployment gates. The local implementation tests are evidence of preservation and fail-closed behavior for the exercised fixtures, and do not establish a zero-data-loss or zero-downtime guarantee.

## Public citation behavior

New messages retain public origin at admission. Later revisions cannot change that snapshot. V1 evidence is displayed with legacy unknown origin and exact historical identities. Null or malformed evidence yields no verified citation. Passage requests check the requesting user's own conversation, current zone/farm authorization, the saved chunk identity/hash and current publication eligibility. An ineligible source returns 410, with public historical metadata retained. Database failure returns a safe 503. Passage access uses a short transaction for share locks and makes no provider request or business write.

The UI list describes admitted contexts supplied to AI. `supportLevel` is RETRIEVED_CONTEXT and `claimLinks` is empty. Claim-to-passage semantic support is deferred under approved D07. The original PDF/DOCX remains temporary under the import contract. The passage response contains the approved knowledge chunk and its locator, with no promise of a downloadable original file or page image.
