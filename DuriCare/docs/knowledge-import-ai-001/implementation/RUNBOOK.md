# KNOWLEDGE-IMPORT-AI-001 backend implementation — review runbook

Approved C0-v3: `2ac9c532864538d6ef13373157fb8110be574601487feef6f69cc0891303c062`.
This file describes a future separately approved release. No production commands
have been executed. No provider pilot, flag enablement or database cutover is granted.

## Configuration

| Environment variable | Default | Meaning |
| --- | --- | --- |
| KNOWLEDGE_IMPORT_AI_ENABLED | false | New suggestion admission/dispatch; independent from chat/publication/embedding |
| KNOWLEDGE_IMPORT_AI_DATABASE_ROLE_PROFILE | UNVERIFIED | Explicit PRIVILEGED_COMPAT_V1 required for this MVP |
| KNOWLEDGE_IMPORT_AI_DATABASE_ROLE_EVIDENCE_FILE | empty | Operator-approved local absolute file; no UNC/URI/symlink fallback |
| KNOWLEDGE_IMPORT_AI_DATABASE_ROLE_EVIDENCE_SHA256 | empty | Exact lowercase SHA256 of that file |

Reuse the existing server-side DEEPSEEK_API_KEY; never put it in role evidence,
browser storage, a fixture or chat. Model stays deepseek-flash, thinking disabled,
temperature0, max_tokens4096, no fallback/tools/streaming/advisors. These settings
do not change the application's chat model or embedding provider.

OFF+UNVERIFIED starts without AI schema queries, DDL or provider initialization.
ON requires existing Import ON/ready, Hibernate validate and SQL initialization
never, explicit role evidence and exact new catalog. New classes are JDBC-only.
Background work starts only after ApplicationReadyEvent, not bean initialization.
OFF after a pilot must retain the approved profile/file and new schema: the
privacy janitor still runs, fences queued work and scrubs transient content.
Removing evidence or breaking DB connectivity cannot guarantee physical purge;
read access is fenced, cleanup health fails and dispatch stops. Resolve cleanup
before release/rollback; manual import remains independent.

## Explicit migration review

1. Inventory actual image/JAR, database, primary role, app schema and topology;
   verify backups and existing import/catalog readiness. No default live target.
2. Render `tools/render_import_ai_migration.py` with inventoried `--app-schema`,
   `--ai-schema`, `--owner` and a NEW `--output` review path. Production AI schema
   is duricare_import_ai; alternatives are for isolated test fixtures only.
3. Review exact rendered SQL/hash, owner/current session identity and seven new
   tables. Explicit precheck refuses existing target schema and unverified identity.
   Human/operator execution needs separate exact approval. Never source it through
   Spring SQL init/JPA/Flyway. No ALTER ROLE/new login/credential/main-pool change.
4. Verify actual catalog against `knowledge-import-ai-catalog.json`, all seven
   RLS flags, zero policies/non-owner grants/column grants/function grants, expected
   owner, indexes, constraints and four trigger-function bodies. Verify no data or
   catalog change in the existing app schema. Expansion is one transaction;
   a failed expansion rolls back. An existing target schema is never overwritten.
5. Browser-role inheritance, unsafe default grants and known pgrst.db_schemas
   exposure fail readiness. External gateway/Data API configuration also requires
   operator evidence: database SQL cannot prove an external gateway's configuration.

The renderer generates SQL text only. It does not connect or execute anything.
Startup catalog drift causes refusal, not schema repair. Regenerate SQL from the
approved source; do not formatter-edit function bodies while keeping old catalog hashes.

## Role evidence file shape

Strict JSON, at most65536 bytes. Required exact top-level keys:
schemaVersion KIA-ROLE-EVIDENCE-1, profile PRIVILEGED_COMPAT_V1, approvalReference,
database, schema, sessionUser, currentUser, roleAttributes, memberships,
objectOwners, dataApiExcluded. No credential/JDBC URL/free-form diagnostic fields.

roleAttributes: exact booleans login/superuser/bypassRls/createDb/createRole.
This MVP requires login=true, superuser=false, bypassRls=true; createDb/createRole
and memberships must match the separately approved inventory. sessionUser and
currentUser must be the same inventoried primary role. No SET ROLE or tenant GUC.
memberships is the sorted effective pg_auth_members list of member/role/inside
inherit/set/admin options. objectOwners contains schema owner, table-name/owner
map and function-name/owner map, using the exact AiRoleProfile queries in source.
dataApiExcluded=true is an explicit operator-reviewed configuration attestation.
Hash the approved file bytes; store no API key or account/password in it.

Backend BYPASSRLS technically permits cross-actor SQL. HTTP ownership and SQL
predicates are the tenant boundary; ENABLE/FORCE RLS does not constrain bypass.
Compromised backend credentials remain privileged. This feature does not pretend
to harden/change the backend's global role. Dedicated least-privilege cutover is
a separate task. OFF does not make the existing role least-privileged.

## Safe disable, uncertain outcome and rollback

Stop new admission/dispatch through a separately approved flag change; retain
profile/schema/cleanup. Queued work is fenced. Cancellation may stop the local
HTTP wait but never certifies remote cancellation or refunds costs.
RESERVED/unknown provider outcomes keep actor/provider gates occupied. A replica
or restart cannot resend merely because65seconds passed: overdue reservations
become OUTCOME_UNKNOWN/quarantined. A matching late definitive response can settle
its exact attempt+epoch; older callbacks cannot release another job's flight.

There is no reset/recovery bypass endpoint. Operator reconciliation must pin
the exact job/attempt/epoch, process/fleet inventory, provider disposition and
measured/unknown costs. Separate reviewed SQL/authority is required to abandon
an uncertain flight. Never clear the slot, refund budgets or change UUID just
to resume requests. No reconciliation SQL is automatically issued by this runbook.

Rollback retains additive tables and immutable operation keys. Never DROP private
schema or delete confirmed DRAFT/history as compensation. A pre-feature image
cannot run this janitor: dispose all flights and verify an independent cleanup
plan before binary rollback. Keep original preview expiry and import retention.

## Human pilot and consumer gates

Before any real model call: review the exact synthetic/approved document scope,
privacy consent, target/image/fleet and role evidence, current pricing/model/key
ownership and finite spending exposure. No inference of Free Tier from old proofs.
The planning reservation0.025/attempt,0.075/job is not an external billing hard cap.
No unknown usage is called zero. No automatic Gemini/chat fallback.

Stitch design and Antigravity FE remain separate. Browser persisted CAS, two-tab
race tests, source comparison/mobile/accessibility and same-actor auth-refresh UX
must pass their own exact design/API acceptance before end-user release.
No unsupervised submit/approve/publish/embed/activate action is introduced.

## F1–F3 remediation

Generated expansion/catalog now permit OUTCOME_UNKNOWN -> STALE for a matching
late definitive completion when preview/actor/deadline invalidates content. Java
still locks actor/import/job/slot and checks actor+UUID+epoch before settlement.
UNKNOWN responses or expiry alone retain quarantine; stale epochs do not release
another flight. Actual disposable trigger/transaction tests verify this correction.

Catalog changes are intentional and source-bound; regenerate SQL from the generator
and capture the exact function catalog from a fresh disposable schema. Do not edit
the old approved packet or old sealed candidate. Existing pre-remediation AI schemas
fail the successor catalog check. There is no automatic upgrade/repair or grant to
change a real schema. If one was manually expanded, inventory it and approve a
separate exact upgrade before enablement; fresh full expansion still refuses an
existing target. Keep the feature OFF throughout this remediation review.
