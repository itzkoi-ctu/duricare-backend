# OWNER-001 — ADMIN account management

Backend implementation candidate, not a deployment record. HUMAN approved the MVP and a separate worktree on 18 November 2026. Contract: `E:/CTU/LuanVan/verification/owner-001-contract-20261118/OWNER-001-PROPOSAL.md`; frozen contract manifest SHA256 `7d50034f4cb429ee97cd6b30c76458ecf7336a63eebc38b9445214dd1cb51da2`.

Code base `76ce8bde2b39550d1f17886c3b69d70a3cbe7e87`; shared docs context `69a5db9bcf0e7e284387b12b1e3afd58a560222b`. Branch `be/OWNER-001-account-management`. No frontend, deployment, MQTT, weather, AI or existing governance verifier is changed by this package.

## API

All endpoints require a current enabled ADMIN. Filter-chain authorization precedes body parsing; controller and service also enforce ADMIN. OWNER/EXPERT receive 403, missing/invalid bearer 401. Wrong-role account IDs are 404 through this API.

| Method/path | Behavior |
| --- | --- |
| GET `/api/admin/owners` | `page=0,size=20` (size 1..100), optional positive `farmId` and Boolean `enabled`; only OWNER records, sorted createdAt DESC then id DESC. |
| POST `/api/admin/owners` | `{email,initialPassword,farmId}`; 201 response. Email stripped/lowercased with Locale.ROOT, valid/max254; initial password 12..72 Java characters and at most72 UTF-8 bytes; positive existing Farm. Role fixed OWNER, enabled true. |
| GET `/api/admin/owners/{id}` | Owner response; never exposes password/hash/refresh tokens. |
| POST `/api/admin/owners/{id}/status` | `{version,enabled,reason}`. Version required/nonnegative; enabled required Boolean; stripped reason 1..4000. Stale version 409; no automatic retry. Current-version no-op returns unchanged record without a new audit/version. |
| GET `/api/admin/owners/{id}/events` | Page 0/size 20, size 1..100; sorted occurredAt DESC then id DESC. ADMIN-only audit page. |

Owner response: `id,email,role,farmId,farmName,enabled,createdAt,version`. Pages: `content,page,size,totalElements,totalPages`. Event fields: `eventId,ownerUserId,actorUserId,action,reason,fromEnabled,toEnabled,fromVersion,version,occurredAt`. CREATE has null previous state/version; ENABLE/DISABLE capture the actual transition. Existing accounts start at epoch 0 without fabricated historical CREATE events. CREATE reason is a fixed system description.

Validation 400; missing OWNER/Farm 404; duplicate email/concurrent account conflict/stale version 409. DTO stringification redacts create credentials; validation/persistence exception handlers return safe messages. Password is BCrypt-hashed and is never returned. A successful create response is not password delivery by email.

No hard deletion, email/role/Farm transfer, public registration, password reset or additional OWNER capabilities. In particular Zone mutations remain ADMIN-only. No automatic release of a pending knowledge publication follows from account creation.

## Session and concurrency behavior

`app_user.owner_auth_version` is both the OWNER administrative version and session epoch. CREATE starts at 0. Each actual enable/disable transition increments once. The OWNER access JWT contains `ownerAuthVersion`; the existing per-request account read checks it as an exact nonnegative integer. Missing claim is accepted only at database version 0 for the pre-expansion bridge. Strings, fractions, negative/out-of-range/mismatched values are rejected. ADMIN/EXPERT token shapes are preserved.

Disable updates enabled/epoch, revokes every unrevoked refresh token for this OWNER, and appends audit in one transaction. Enable advances again; it does not resurrect old access or refresh tokens. A fresh login is required. Requests already authorized before a concurrent disable are not forcibly cancelled by this feature.

Login first resolves a scalar user ID, then locks and freshly loads that row before checking credentials/issuing a session. It rechecks the email after locking. This avoids an unlocked managed User being reused from the persistence context. Login, refresh/logout and OWNER status share the same row-lock boundary; login locking also serializes existing ADMIN/EXPERT login, without changing their role/session contract.

List queries filter/paginate in the repository and fetch the Farm relation. Farm access uses CurrentUserContext. Audit insertion failure rolls back the enabled/epoch/token changes. SQL/user locks serialize concurrent updates; expected version catches stale forms and prevents ABA state changes from being accepted under an old version. The email unique key remains the concurrent-create authority.

## Explicit database expansion and startup

Resource: `src/main/resources/db/owner-expand.sql`. It is an operator-reviewed template: replace `__SCHEMA__` only with the validated target schema identifier; never interpolate arbitrary user input. Execute as the existing app_user owner in a separately approved migration window. This implementation task executes it only in its disposable PostgreSQL fixtures.

Expansion adds:

- `app_user.owner_auth_version BIGINT NOT NULL DEFAULT 0`, nonnegative check. Existing IDs/emails/password hashes/roles/farms/enabled/createdAt are preserved; no historical account normalization is performed. Non-normalized/duplicate legacy emails cause preflight refusal.
- `owner_account_audit` with identity ID, account/actor FKs without cascade deletion, constrained CREATE/ENABLE/DISABLE transitions, version/state/reason/time and `(owner_user_id,occurred_at DESC,id DESC)` index.
- RLS on audit; PUBLIC/anon/authenticated table/sequence grants revoked; no browser policies. Postchecks/startup additionally reject column grants and inherited browser access. Runtime JDBC must have the intended table/sequence privileges and owner/RLS access; no Supabase `auth.uid()` assumption is introduced.
- A module-specific immutable trigger function; update/delete and truncate of audit fail. Existing governance/source functions and canonical catalog files are untouched.

The migration is transactional, serialized by a schema/module advisory lock and uses bounded lock_timeout. Reapplication validates prerequisites/shape instead of deleting data. Postchecks fail before COMMIT on unexpected column/default/FK/RLS/privilege/trigger shape. `OwnerSchemaCheck` independently checks readiness, including the audit CHECK definition and immutable body with CRLF/outer-whitespace normalization. PostgreSQL default timestamp precision and explicit 6 are treated as the same microsecond storage; lower precisions are rejected.

Default Hibernate `validate` and SQL initialization `never` are unchanged. Existing early environment/customizer safety rejects update/create/create-drop and alternate JPA schema actions before automatic DDL, even when feature flags are off. Missing OWNER expansion fails startup under validate; read-only OWNER readiness also runs with Hibernate none. Do not change ddl-auto to update to work around the refusal.

## Rollout / rollback gates

1. Review exact candidate and tests; approve Git publication separately. No stage/commit/push is performed during implementation.
2. Rehearse expansion on a restored separate DB, verify existing data/catalog guards, normalized email prerequisites, privileges and the actual runtime role. Review the SQL for that schema/version. Production migration is NOT RUN by this task.
3. Coordinate all auth writers/readers. An old login/refresh writer must not keep serving OWNER sessions during the new status transitions unless separately proven compatible. Expand before the new image. Validate startup and bounded ADMIN/OWNER negative tests on the chosen target. No schema generation fallback.
4. Legacy INSERT/UPDATE statements that omit the new column retain default 0/preserve the epoch. This is SQL compatibility only.
5. **An old auth image ignores the epoch. Downgrading it after OWNER transitions can revive old access tokens after re-enable.** Do not claim an automatic security-safe image rollback. Keep the epoch-aware authentication path, or separately review a quiesced rollback with token/session invalidation and the full access-token lifetime considered. Actual-image/release rollback rehearsal remains a release gate.
6. Retain the additive column/audit on rollback. Do not drop the column/table or rewrite epochs to0 to bypass readiness. No zero-data-loss or production rollout-safety claim follows from fixture success.

## Evidence and follow-up

Actual named test results, failed attempts, full patch, hashes and protected-workspace checks are in the OWNER-001 implementation report under workspace verification. OWNER-focused PostgreSQL 17.11 uses a separate NOSUPERUSER/NOCREATEROLE/NOBYPASSRLS role. Historical broad migration/ACL suites use a separate NOSUPERUSER/NOBYPASSRLS migration fixture role with CREATEROLE; they do not establish least-privilege runtime acceptance. Import uses its required separate database with the restricted runtime role. Weather uses its own fixture container and pre-existing test role model; its deliberately elevated legacy-postgres role is confined there. Live/provider tests are excluded. Chromium/FE and live account acceptance are NOT RUN.

Next farm-visualization proposal is Farm → Zone layout → logical channels and MQTT route configuration. It needs its own approved geometry/API/role contract. Moving a visual zone/renaming it must not silently change zone routing, physical-device identity or historical readings. This package does not implement that proposal.
