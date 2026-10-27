# IOT-004 database preflight — operator review only

**Production/development inspection NOT RUN and not authorized by this task. No actual production precondition is marked PASS.** This procedure and `src/main/resources/db/iot-004-preflight.sql` were rehearsed only against guarded disposable PostgreSQL. A successful diagnostic execution is not migration, startup or release approval.

## Safe execution boundary

The future HUMAN-authorized operator must identify an approved connection, target database/schema, role, statement budget and evidence destination. Never copy connection strings, passwords, env files, provider payloads or reading values into the report. Use the operator's separately approved authentication mechanism; this packet contains no connection credentials and makes no connection itself.

On that approved connection, bind the target schema as a parameter:

```sql
SELECT set_config('duricare.preflight_schema', $1, false);
```

For a reviewed psql session, the equivalent is `SELECT set_config('duricare.preflight_schema', :'target_schema', false);` with an explicitly supplied `target_schema` variable, followed by the exact reviewed preflight file. Do not interpolate a schema into SQL text. Only an existing lower-case identifier is supported. Each dynamic relation name in the script uses `format('%I',...)`; other predicates are fixed. The script opens a READ ONLY transaction, applies local 5-second statement/1-second lock budgets, and ends with ROLLBACK. On any error, the operator must immediately ROLLBACK or close the connection before proceeding.

Result limits bound returned catalogs (500 columns, 150 constraints/indexes, 100 table/privilege rows, 50 triggers/locks/sequences, 25 active transactions). Duplicate/orphan counts may still scan tables: timeout, missing permission, truncation or incomplete execution means UNKNOWN/NO-GO, not zero. Raising budgets requires a separate reviewed operational decision. Never add unbounded observation exports or pg_stat_activity query text.

## Privileges and evidence to obtain

Diagnostics require CONNECT, schema USAGE, catalog visibility and SELECT on the referenced application tables. Checking other sessions may require an approved pg_read_all_stats-equivalent role; missing visibility is explicitly UNKNOWN. Diagnostics do not need CREATE/ALTER/DROP or permission to change grants. Do not grant privileges as part of this procedure. Future migration requires its separately approved table-owner/DDL role and maintenance window. Runtime/JWT scoping and browser Data API roles are different boundaries; backend table owners can bypass RLS, so application farm/zone authorization remains essential.

Record actual operator-approved database/schema identity, PostgreSQL version, execution role, script SHA-256, statement budget, start/end time, complete notices/result status, missing privileges and each unresolved check. Minimize any identifying runtime metadata before sharing. Session role names/PIDs are operational evidence, not credentials, but need human retention review.

## Diagnostic interpretation and GO/NO-GO

| Check/output | Required interpretation |
|---|---|
| version/database/target schema/read-only flag | Database and schema must match the explicitly approved target; transaction_read_only must be on. PostgreSQL 17.11 was the fixture engine, not an observed production version. Other versions require compatibility review. Ambient search_path is reported; it does not select the target. |
| migration ledger presence | This application has no Flyway/Liquibase migration runner or authoritative IOT-004 version table. Optional ledger presence is reported, not invented as evidence of IOT-004 installation. Use approved artifact checksums, catalog comparison and operator release records. |
| required tables | Baseline tables must exist and match the approved backend. Source tables may be absent before expansion; they must all exist before this image can validate/start. Missing legacy tables are NO-GO. Full JPA model compatibility exceeds the abbreviated prerequisite list; compare the full rehearsal. |
| critical column matches and full column inventory | Before expansion, missing new columns are expected and mean NOT READY TO DEPLOY. After expansion, every critical match must be true. expected_sensor_id must be nullable bigint; no fabricated numeric default. Inspect lengths, defaults, enum checks and the complete model inventory. Truncation is NO-GO until resolved. |
| unique/index catalog | The validated full UNIQUE(source,external_id) and original mapping stream uniqueness must remain. Confirm valid scoped external/receipt indexes, current-assignment uniqueness, provider/node/stream identities, SQL-derived same-provider IoTLab address uniqueness and ordered history indexes against the reviewed SQL. An index name alone is insufficient. |
| duplicate_sensor_groups/unscoped counts | All must be zero; no automatic merge/delete/reassignment. A conflict blocks expansion and requires a separately reviewed data decision. |
| progress/health orphans and orphan_mapping_zones | All must be zero. Confirm restrictive validated FKs, same-provider node tuples and assignment/Sensor/zone/farm tuples. Do not delete state to satisfy constraints. |
| ambiguous_iotlab_address_groups | Must be zero. Independent provider namespaces may reuse IDs; same-provider raw stream IDs must not refer to different stations. |
| active_projection_drift | Must be zero before metadata activation. Null expectedExternalSensorId means absent; mapping.expectedSensorId must also be null. Compare unit, zone and type. Do not infer an expectation from DuriCare sensor.id. Existing drift requires explicit reviewed reconciliation through the versioned ADMIN path; preflight never repairs it. |
| active_invalid_iotlab_expected_ids | Must be zero before activation. Non-null active expectations must be canonical positive signed-bigint strings. Preserve historical strings; correct current configuration only through reviewed versioned requests, never fabricate or bulk-normalize IDs. |
| pending-window consistency | Must be zero unexplained inconsistent windows. Independently preserve mapping IDs, version, enabled state, checkpoint, pending bounds and all progress/BLOCKED/failure/cadence fields. A fresh reset is a different operator request. |
| FKs and intervals | Relevant constraints must be validated, reference the correct schema/columns and be restrictive. Check current assignment/version/supersession/nonoverlap guards and reading/assignment tuples. An unknown extra restrictive/unique rule requires review, not replacement. |
| RLS/effective privileges | Registry RLS enabled; no PUBLIC/browser role DML/SELECT/sequence grants, including inherited privileges. Check runtime SELECT/INSERT/UPDATE/sequence rights and ownership separately. Do not use backend RLS as a substitute for JWT ownership checks. |
| guards/functions | All expected guards enabled; invoker security, correct search path, owner and approved bodies. Compare normalized function-body hashes to the exact schema-substituted reviewed SQL in rehearsal. Readiness now also checks the current mapping projection guard body, not only its name. An older projection function is NOT READY even if columns exist. |
| estimated rows/table bytes | Planning inputs only. No production-duration/zero-downtime conclusion. Large tables require a realistic isolated restore/rehearsal and reviewed lock/index build budget. |
| long transactions/locks | Investigate old transactions, blockers and ungranted locks before DDL. Do not kill sessions here. Missing visibility or unresolved blockers are NO-GO for the maintenance window. |
| startup assumptions | Defaults remain Hibernate validate / SQL init never; unsafe generation overrides rejected and both source flags default false. Before expansion startup fails without implicit IOT-004 DDL. Full entity model after expansion validated only in fixtures. Existing unrelated legacy privacy initializers retain their RLS/grant SQL. |

The diagnostic script deliberately does not output reading values, payloads, provider configuration references, keys or credentials. It does not execute migrations, call providers, start the application or change schema/grants. It is not an automatic all-green migration certificate.

## Migration dependencies and deployment gate

Exact dependencies: approved backend base fa5c1306; current uncommitted IOT-004 candidate and script hashes; actual existing app_user/EXPERT/governance/IoTLab schema; full model-compatible base tables; correct owner/runtime/browser roles; validated legacy uniqueness; duplicate/orphan/namespace/routing inventory; tested representative restore; maintenance/write-stop responsibility; rollback/forward-fix decision owner. The expansion relaxes expected_sensor_id nullability and installs current projection guards without rewriting reading history or checkpoint state. Newly inserted IoTLab expectation strings must be canonical positive signed-bigint values or null.

**NOT SAFE TO MERGE while migration-first deployment is unapproved/unverified.** Source inspection confirms CI runs on main push and successful main-push CI triggers the Oracle deployment workflow. That workflow transfers/builds/starts the image and may auto-rollback; it has no explicit production SQL migration stage or verified human release hold. Workflow enablement/secrets/actual deployed image were not inspected. Treat automatic deployment as armed until HUMAN proves a safe hold or verifies expansion before merge. CI success alone cannot establish safe migration ordering.

Before production expansion: HUMAN approves the exact checksum, target, operator, maintenance/locking budget, backup, demonstrated restore, rollout timing and failure decision procedure. Before merge with auto-deploy active: confirm the separately authorized expansion has actually completed and passed target catalog/data validation, or HUMAN has independently approved and verified a deployment hold. No hold was created by this task. The detailed stage 0–4 sequence is in IOT-004-ROLLOUT-PLAN.md.

Current scoped switch is NO-GO: the application deliberately refuses scoped startup; provider/lease/client/image prerequisites remain incomplete. Never set compatible-image assertions for this candidate. Legacy uniqueness must remain. Conditional rollback SQL never deletes readings; legitimate cross-stream collisions make restoration of global uniqueness unrepresentable. Old-image behavior after nullable expectations is not a demonstrated production rollback path: older mapping models expect non-null IDs and may use update-mode DDL. Keep metadata disabled initially and rehearse the exact old image separately before relying on automatic image rollback.

## Known production unknowns

No observed production version, deployed SHA/image, database identity, catalogs, migration version, effective role inheritance, table size, live lock state, schema drift, backup/restore, checkpoint inventory or operator acceptance exists in this task. All remain UNKNOWN until a separately authorized operator run. Fixture passes and source-configured workflow behavior do not fill these gaps.
