# RUNTIME-ROLE-001 — implementation candidate

2026-11-28 Asia/Bangkok. Branch be/IOTLAB-SAMPLE-RUNTIME-ROLE-001; base a75c75225595c9db3d9149a10181c8847ac9785e. Approved C0 56cadab8ff509cb6ece65ff4aad2851f2308bcaefd59c420343a5e937bc46d4d retained unchanged under approved-c0/. No publication/live changes authorized by implementation.

## Resulting behavior

SampleResources owns an independent Hikari pool and JDBC transaction manager, without exposing a DataSource or transaction-manager bean. This preserves Boot primary autoconfiguration and the existing datasource/JPA/import/RAG/FarmVisual/ZoneSource connections. OFF allocates no pool and requires no new credentials. ON validates required sample configuration and proof; missing configuration refuses instead of using primary. Shutdown closes only the owned sample pool.

SampleStore's explicitly annotated production constructor uses this wrapper. Primary/JPA injection remains only in the old explicit fixture constructor for regression comparisons; production has no fallback selector or public request switch. All source authorization, metadata/fence/row locks, queries and commits use the dedicated JdbcTemplate/manager. CurrentUserContext still decides role/Farm policy, but sample resolves Zone→Farm on its own connection before assertFarmAccess; it never calls primary JPA to resolve sample targets. Existing auth filters may independently use primary datasource.

The manual permit now binds the writer's exact DataSource identity and active transaction ConnectionHolder, not merely any active Spring transaction. The dedicated internal writer reuses existing production insertion/idempotency logic inside that same transaction. Wrong pool, absent transaction, actor/run/claim or target still denies. Ordinary public writer.write keeps its previous REQUIRES_NEW manager/enabled-mapping predicate. No shared connection/transaction is swapped globally. No new HTTP route or wire change: ITS-1 window, counts, exact-body/UUID recovery and onepage10/fourHTTP/90s caps remain.

## Readiness and privilege

Sample connection actual current_user/current_database must match configured database and independent duricare_sample_runtime role. Role must LOGIN NOINHERIT NOSUPERUSER NOBYPASSRLS NOCREATEROLE NOCREATEDB NOREPLICATION, no memberships; no schema ownership or CREATE. Actual column/table privileges are checked; unrelated table access, business-column UPDATE or old private-schema usage fails closed. PostgreSQL needs UPDATE(id) privilege for SELECT row locks; that is a real column capability, not a claim that this DB role is mathematically read-only. Application never updates those IDs.

Existing primary ZoneSourceCatalog and policy roles are not changed. Sample-only metadata adapter uses pg_catalog OIDs without USAGE/SELECT on old private receipt schemas. It fingerprints the legacy receipt structure, indexes/triggers/function bodies, policy role names and ACLs, plus source table ownership/RLS/policies/ACLs. No current_user spoofing or forced success flags. SourceSchemaCheck.requireExpanded/legacy uniqueness still run on sample JDBC. Its exact deployment snapshot is bounded and bound to a SHA256 proof file. This proof is deployment-specific and must be captured/approved after the selected role/source policies are installed; a generic dummy proof is not a deployable artifact. Drift or an extra grant fails before provider work. Private sample catalog remains separately checked with actual runtime role.

## Configuration

IOTLAB_TARGETED_SYNC_ENABLED stays false by default. Only when ON require:

- IOTLAB_SAMPLE_JDBC_URL: jdbc:postgresql://host:port/database, optional prepareThreshold=0 only; no embedded credentials/URL options overriding TLS/role/schema.
- IOTLAB_SAMPLE_USERNAME: duricare_sample_runtime, or its pooler project-qualified username; actual DB principal must be duricare_sample_runtime.
- IOTLAB_SAMPLE_PASSWORD: operator-local secret, never report/Git/command-line.
- IOTLAB_SAMPLE_SSLROOTCERT: absolute readable CA file. JDBC sets sslmode=verify-full, prepareThreshold0, connectTimeout5/socketTimeout10; never SET ROLE from a privileged login.
- IOTLAB_SAMPLE_SOURCE_PROOF and IOTLAB_SAMPLE_SOURCE_PROOF_SHA256: absolute proof path and lowercase raw UTF8 SHA256, <=128KiB, format RR-1 with schema/database/legacyRole/catalog. The schema comes from the validated existing JPA schema, no caller override.

Pool max2/min0, acquisition5000ms/validation2000ms; transaction bounds and UTC unchanged. URL and CA settings are locally validated; actual hosted Java TLS/custom-role pooler proof is a named NOT RUN deployment gate. Backend still has its old primary credentials in-process: this is least privilege of the sample data path, not isolation against arbitrary code execution in the whole process.

## SQL, operator workflow and rollback

db/iotlab-sample-role-expand.sql is explicit operator-only, refuses unknown existing role and creates a NOLOGIN limited role with only source-path grants and source RLS policies; it does not create or emit credentials. Operator must separately establish LOGIN with a strong locally retained password. Use the previously reviewed db/iotlab-sample-expand.sql only after actual role/grant/source readiness. Neither SQL is automatic startup DDL. Existing roles, primary grants, source receipt policies, table/sequence owners and existing catalog implementations are untouched.

Exact hosted role password provisioning, private environment/config mounts, source-proof capture, migration, actual role/pooler/readiness, restart, previous-image rollback and bounded source run still require an exact operator successor. Do not deploy by just substituting usernames or providing test proof JSON. Do not edit CI/CD or migrate during code review. Keep feature OFF until real checks pass.

Rollback disables the manual flag, quiesces/inspects old run receipts and closes only the sample pool; leaves readings, immutable history and volume/slot tables intact. Do not DROP role/schema, revoke primary privileges, reset checkpoint or auto-resume/retry old operations. No provider/LLM/notification/MQTT activity is authorized by this candidate. No dependency added.

## Evidence

Final named test counts, exact source/compiled resource binding, executable template tests, cases NOT RUN, failed attempts, full candidate patch and protected41 verification are in the implementation evidence report. New independent LOGIN/physical-pool tests and reused core-suite tests are distinguished from legacy broad checks. Historical reports are not claimed as new verification. Thesis proposal is included as a patch against the approved shared revision, not applied to a dirty shared checkout.
