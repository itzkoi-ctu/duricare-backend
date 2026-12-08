# CARE-WEATHER-TRANSACTION-001

## Motivation and verified starting state

R5 generated a VALIDATED_DRAFT. A subsequent ADOPT_AI_PROPOSAL call returned CCP_STORE_UNAVAILABLE.
A read-only production check found PostgreSQL CCP_OPERATION_CONTEXT_REQUIRED at ccp_stamp_operation,
zero operation receipts for the attempted command, zero adopted plans and zero scheduled tasks for its plan ID.
R5 later expired.

An isolated component probe reproduced early commit when a JpaTransactionManager caller entered
WeatherDatabase's independently constructed JdbcTransactionManager on the same DataSource.
The PostgreSQL connection stayed the same, but transaction identity and transaction-local actor/operation changed.
A synthetic row written before the weather read survived the caller's requested rollback.

## Implementation

WeatherConfiguration now supplies the application's PlatformTransactionManager to WeatherDatabase.
WeatherDatabase uses that manager in its existing REQUIRED TransactionTemplate, allowing weather reads to
participate in JPA transactions. Independent weather transactions keep the 15-second transaction timeout,
2-second SQL/lock timeouts and scoped search path. The existing two-argument constructor continues to support
standalone JDBC callers.

API, schema, migration resources, operation receipts, authorization, proposal expiry and evidence admission
rules retain their existing contracts.

## Regression coverage

CareAiPostgresTest adds JPA-backed PostgreSQL cases for successful nonnumeric adoption/activation, a failed
adoption insert, a failed second task insert during activation, and a changed weather snapshot.
The cases assert transaction identity and operation context around participating weather reads, immutable
receipt replay, persisted job/plan/task states, atomic rollback and provider-call count. Independent weather
reads are exercised during proposal generation and an explicit timeout-setting read.

Knowledge/model inputs in these tests are synthetic ports. The tests do not establish agronomic quality.
The production pilot must be repeated with an unexpired proposal after the reviewed fix is deployed.
