# FARM-SETUP-001 — explicit expansion and recovery

Backend candidate; HUMAN review required before Git publication or any real migration/deployment. Approved contract: C0-v2 packet `1e4244c79fc8f69dbb7c34f48deb8d8bf41fd61cea8706491c5b64a387c51aa2`. Documentation reference `8a3115ee23976b13f48b54662ed18940917a8d4f`. Approval is recorded separately in the task verification directory; the normative packet is unchanged.

## Configuration and readiness

No new env flag or dependency. `ddl-auto=validate`, `spring.sql.init.mode=never` stay unchanged. FarmSetupStartupSafety rejects automatic SQL or JPA generation actions before bean creation. The receipt is JDBC-only, not a JPA entity. The catalog is checked for every keyed request inside its transaction, never repaired/cached/created at startup. Missing/drifted expansion returns503 FS_SCHEMA_NOT_READY with no business write; keyless Farm/OWNER operations remain available with their existing DTOs and no deduplication guarantee.

The application receipt schema is fixed to `duricare_setup`, non-exposed through Supabase Data API. Application tables use the existing Hibernate default schema. Do not add a role switch, use browser roles, assume auth.uid(), or change DB_URL/DB_USERNAME to install this feature. Actual service-role ownership/BYPASSRLS, exposed schema configuration, grants and transaction-pool behavior must be inventoried on the approved deployment target separately. The backend still checks enabled global ADMIN and receipt actor identity; RLS is defense in depth, not DuriCare JWT authorization.

## Operator release sequence — proposal, not execution authorization

1. Obtain separate target/migration authority, exact candidate/artifact hashes, backup and current schema/role inventory. Verify every serving writer version and preserve pending operation IDs. Do not enable the new FE flow against an older writer that silently ignores Idempotency-Key.
2. Review `src/main/resources/db/farm-setup-expand.sql`. It is an identifier template; unresolved placeholders deliberately fail before DDL. Render `__SETUP_SCHEMA__` as the application schema `duricare_setup` and `__RUNTIME_ROLE__` as the actual inventoried backend role, quoting/validating identifiers safely. No role/credential is created by production expansion. Refuse anon/authenticated/PUBLIC and any schema exposed to the browser API. The test-only catalog tool is NOT a production migration launcher.
3. Explicitly execute expansion only after approval, in a short transaction and with stop-on-error. It creates only the private receipt schema/table/PK/checks, invoker functions, mutation trigger and specific runtime grants/policies. No IF NOT EXISTS adoption of unknown objects, existing business DDL, backfill, delete, FK cascade, uniqueness switch or automatic application initialization. Reapplication intentionally fails without repair.
4. Verify exact catalog with the deployed binary, runtime SELECT/INSERT and no UPDATE/DELETE/TRUNCATE/CREATE for a nonowner role; no browser/PUBLIC grants; RLS and trigger invariants; no startup DDL. If runtime owns the schema or bypasses RLS, report that limit instead of claiming DB isolation; review that deployment explicitly.
5. Release compatible backend writers before the FE keyed flow. Run a separately approved synthetic runtime packet; check invalid input400/no mutations, create201, replay200/same snapshot, lookup and current resource reads. Do not invoke weather enrollment/providers, MQTT, IoTLab, LLM, Telegram or real alerts for onboarding acceptance.

## Receipt and transaction invariants

One `(actor_id,operation_id)` PK across FARM_CREATE/OWNER_CREATE. SHA256 of the approved canonical nonsecret request binds actor/kind/body. No password/digest in receipt/fingerprint. Existing BCrypt hash protects OWNER POST replay; GET recovers public creation without a password. Replays never reset/re-enable/reassign and never add CREATE audits. A snapshot is historical; read the current resource before offering actions.

JPA business writes/audit and JDBC receipt share the application JpaTransactionManager and DataSource, REQUIRED propagation, READ COMMITTED. Advisory lock and receipt lookup are separate statements; transaction-level locks are released at transaction end. Actor FOR SHARE prevents a concurrent disable/role change crossing the write authorization boundary; an OWNER creation holds its Farm FOR KEY SHARE against deletion. No session advisory lock, REQUIRES_NEW business bridge, HTTP/provider call or sleep inside a production transaction. BCrypt encoding happens before the keyed transaction. Lock wait2s, statement5s, transaction10s, with existing datasource connection acquisition bounds. Readiness fingerprints full metadata, constraints, function bodies, triggers and privilege/policy shape.

Every public receipt envelope is bounded to16384 UTF-8 bytes in Java. DB CHECK uses `octet_length(convert_to(resource_snapshot::text,'UTF8'))+1024<=16384`: a conservative reserve for fixed keys/version/status/kind, UUID, two bigint IDs, UTC timestamp and resourcePath. Current public DTO string limits keep all legitimate snapshots far below this bound; no creation/save quota is introduced. JSON allowlists/types/identity checks exclude arbitrary request fields and credentials. Retention is durable with no TTL/key reuse; cumulative storage grows one bounded row per successful operation. A future purge/tombstone policy needs separate approval.

## Timeout and partial failure

- Farm POST and OWNER POST are separate transactions. OWNER failure retains the created Farm. Never call DELETE for compensation.
- Network/commit uncertainty retains the exact operation key/body. GET404 only means no committed receipt visible; it can race an uncommitted create. Explicit retry uses the SAME key/body; do not guess from Farm name/email or create with a new key.
- Definite validation errors are400 FS_VALIDATION, with field errors; NUL/unpaired Unicode is rejected before strip/hash/receipt/business SQL on keyed create, keyless create and full PUT. No repaired request identity. Other representable escaped controls are not blanket-banned.
- Temporary store/commit failures are503 with safe codes and no cause/value leakage; lock timeout is FS_OPERATION_BUSY. Recover before retry. A receipt INSERT/commit error must roll back all business writes of that step.
- FE relies on status/body/local UUID and receipt JSON, not unexposed response headers. CORS origins/credentials/exposure remain unchanged. Real browser/CORS visual acceptance remains FE work.

## Rollback

Stop new onboarding submissions first; preserve keys, resources, audits and receipts. Reconcile/drain uncertain operations with a receipt-compatible writer. An older key-ignoring backend cannot safely receive pending/new keyed requests. UI may fall back to existing read/settings surfaces while create is unavailable. Retain the additive schema; do not drop it, reset accounts, reassign OWNERs, delete partial Farms, refund/reuse keys or remove a receipt to retry. Existing OWNER JWT epoch/status/refresh revocation and weather coordinate revision/history remain unchanged. No zero-loss or rollback-safety claim follows from this runbook alone; see actual named test evidence and deployment gates.
