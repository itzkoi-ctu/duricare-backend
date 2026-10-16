# IntelliJ startup: explicit PostgreSQL schema

Verified on 2026-10-11. The supplied IntelliJ log failed with `no schema has been selected to create in`, followed by `relation "agent_conversation" does not exist`.

## Cause and fix

A read-only JDBC probe through the configured transaction pool returned `current_schema() = NULL`, with `search_path` naming a removed `test_iotlab_...` schema. Both `public.sensor_reading` and `public.agent_conversation` exist; the database account has USAGE and CREATE on public. Earlier test attempts left session state in the pool. The repair makes application SQL independent of that session state; it does not modify global database/pool configuration.

Files changed in this follow-up (earlier working-tree changes are preserved):

- `src/main/resources/application.yml`: Hibernate default schema `${DB_SCHEMA:public}`; DDL, JPA, and existing `{h-schema}` native aggregates qualify their tables.
- `.env.example`: document `DB_SCHEMA=public`.
- `src/main/java/ctu/project/DuriCare/agent/conversation/ConversationDatabasePrivacy.java`: validate/quote the configured Hibernate schema and qualify both conversation tables in the existing atomic RLS/revoke statement. Startup still fails if privacy initialization fails.
- `src/test/java/ctu/project/DuriCare/device/iotlab/IotLabDatabaseIntegrationTest.java`: remove the mocked conversation privacy initializer; exercise the real initializer at startup and under an empty search path. The new test uses SET LOCAL inside a transaction and rolls back, so it cannot leave search_path in the pool.
- `docs/IOTLAB_PHASE1A.md`: IntelliJ Run configuration instructions.
- This report and copied verification evidence.

Ignored diagnostic artifacts: `target/StartupSchemaProbe.java`, `target/intellij-schema-tests.log`, `target/intellij-schema-cleanup.log`, and `target/supabase-changelog-startup.md`.

## Important changes

```diff
 spring.jpa.properties.hibernate:
+  default_schema: ${DB_SCHEMA:public}
```

```diff
- public ConversationDatabasePrivacy(EntityManagerFactory initializedSchema, JdbcTemplate jdbc) { this.jdbc = jdbc; }
+ public ConversationDatabasePrivacy(EntityManagerFactory initializedSchema, JdbcTemplate jdbc) {
+     this.jdbc = jdbc;
+     Object defaultSchema = initializedSchema.getProperties().get("hibernate.default_schema");
+     String configured = defaultSchema == null ? "public" : defaultSchema.toString();
+     if (!configured.matches("[A-Za-z_][A-Za-z0-9_]*")) {
+         throw new IllegalArgumentException("DATABASE_SCHEMA_INVALID");
+     }
+     this.schemaName = "\"" + configured + "\"";
+ }
- jdbc.execute(existingAtomicPrivacySql);
+ jdbc.execute(existingAtomicPrivacySql
+     .replace("agent_conversation", schemaName + ".agent_conversation")
+     .replace("agent_message", schemaName + ".agent_message"));
```

## Automated tests

Command, with existing DB environment configuration loaded and `IOTLAB_DB_TEST=true`:

```powershell
$env:JAVA_TOOL_OPTIONS='-Dfile.encoding=UTF-8 -Djdk.net.unixdomain.tmpdir=E:/CTU/LuanVan/duricare-backend/DuriCare/target'
mvn -o '-Dtest=IotLabDatabaseIntegrationTest,AgentConversationServiceTest,ConversationApiTest' test
```

**14 passed; 0 failures, 0 errors, 0 skipped.**

| Class | Test | Result |
|---|---|---|
| IotLabDatabaseIntegrationTest | runningBackendAdminSyncTwiceStatusValidationAndAuthorizationGiveSanitizedEvidence | PASS |
| IotLabDatabaseIntegrationTest | allBusinessQueriesAndAiSensorToolExcludeIoTDataButRetainMqttRows | PASS |
| IotLabDatabaseIntegrationTest | conversationPrivacyWorksWithoutAnyUsableSearchPath | PASS |
| IotLabDatabaseIntegrationTest | actualDdlUpdateCreatesNullableColumnsUniqueConstraintAndAcceptsLegacyNullRows | PASS |
| IotLabDatabaseIntegrationTest | concurrentDuplicateInsertsUseDatabaseProtectionWithoutPoisoningTransactions | PASS |
| IotLabDatabaseIntegrationTest | realPersistenceIsIdempotentPreservesSourceTimeAndOrdering | PASS |
| IotLabDatabaseIntegrationTest | durableBackfillCursorSurvivesReloadAndCompletesOlderObservationsAtPageLimit | PASS |
| AgentConversationServiceTest | unauthorizedHintIsRejectedBeforeCreationOrLlmAndListingIsRepositoryScoped | PASS |
| AgentConversationServiceTest | existingHistoryAndNewZoneHintArePassedWithoutReusingOldZoneAsAnAuthorizationBypass | PASS |
| AgentConversationServiceTest | foreignConversationCannotBeReadDeletedOrContinuedEvenByAdmin | PASS |
| AgentConversationServiceTest | newChatSavesCompletedPairWithTraceAndReturnsCompatibleFields | PASS |
| ConversationApiTest | allConversationEndpointsAreAuthenticated | PASS |
| ConversationApiTest | ownerOtherFarmHintReturns403AndQuestionValidationReturns400 | PASS |
| ConversationApiTest | otherUsersConversationReadDeleteAndContinueReturn404 | PASS |

The new regression test confirms `current_schema()` is NULL while the real privacy initializer succeeds against schema-qualified tables; RLS is enabled and PUBLIC/anon/authenticated have no table grants on either conversation table. Normal integration startup also runs that real initializer, rather than mocking it.

## Running backend and HTTP evidence

The test started a real Spring Boot HTTP server on localhost port **50075**, backed by real PostgreSQL schema `test_iotlab_b3b333ebdb0c48febafc90567a52eb36`. MQTT, notifications, LLM, and remote IoT Lab responses were mocked; PostgreSQL/JPA, privacy initialization, security filters, controllers and HTTP requests were real.

Concrete requests made by the test (ADMIN bearer token generated in memory, never recorded):

```http
PUT http://127.0.0.1:50075/api/admin/iotlab/mappings
Content-Type: application/json

{"streamId":104,"stationId":22,"zoneId":2,"sensorType":"TEMPERATURE","expectedSensorId":1,"expectedUnit":"°C","enabled":true}

POST http://127.0.0.1:50075/api/admin/iotlab/sync?days=3
POST http://127.0.0.1:50075/api/admin/iotlab/sync?days=3
GET http://127.0.0.1:50075/api/admin/iotlab/status
POST http://127.0.0.1:50075/api/admin/iotlab/mappings/validate
```

Mapping PUT, both syncs, ADMIN status and validation returned 200. First sync: COMPLETED, inserted 2, errors 0. Second sync: COMPLETED, inserted 0, duplicates 2, errors 0. Database count: 2 rows with the exact two supplied source timestamps. OWNER status returned 403; anonymous status returned 401. Full sanitized responses and database comparison: [HTTP evidence](database-http-evidence.json).

`git diff --check` passed for changed tracked configuration/privacy files. Cleanup read-only inspection confirmed **0 remaining test_iotlab schemas** and **0 IoT Lab test zones in public**; see [cleanup evidence](cleanup.txt). No commits were made.

## Chưa verify / limits

- IntelliJ itself has not been operated; verification used Maven to compile the same source and run the backend in a temporary schema.
- Real IoT Lab credentials, live metadata and live observations were not exercised by this follow-up.
- The public schema extension is applied by Hibernate on the user's next normal startup; this verification used temporary schemas.
- Existing pooled session search_path is still stale. Qualified application SQL works without relying on it. No global role/database settings or pool sessions were reset.
- Unrelated integrations were mocked in the startup test; it does not establish their availability on a normal run.

References checked: [PostgreSQL schema/search-path rules](https://www.postgresql.org/docs/current/ddl-schemas.html), [Supabase connection/pool modes](https://supabase.com/docs/guides/database/connecting-to-postgres), and the current Supabase changelog (no relevant schema-resolution breaking change identified).
