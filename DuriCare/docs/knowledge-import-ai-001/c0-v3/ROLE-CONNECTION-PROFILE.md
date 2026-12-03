# KIA-ROLE-1 — explicit privileged compatibility, existing primary DataSource

F3 resolution is a proposed deployment choice requiring HUMAN approval, not
hardening of the whole backend. Historical independent cutover evidence reports
login postgres, superuser=false, BYPASSRLS=true, CREATEDB=true, CREATEROLE=true.
Source hash/pointer in HISTORICAL-ROLE-EVIDENCE.json; no live role query here.
RLS ENABLE or FORCE does not constrain BYPASSRLS. Therefore this packet MUST NOT
claim runtime database-enforced tenant isolation or no-DDL capability for that role.

## Chosen connection/role, not an unresolved menu
Use the application's existing PRIMARY DataSource and primary transaction manager
for every new AI admission/read/claim/completion/janitor transaction. No dedicated
credentials/pool, no SET ROLE or SET LOCAL ROLE, no actor identity role switching,
no SECURITY DEFINER shim and no alternate connection fallback in MVP. Pool size/
main DB_URL/DB_USERNAME/DB_PASSWORD and existing module initialization unchanged.
All new JDBC work participates in the same primary physical transaction used for
existing actor/profile/import row locks; implementation must prove rollback/PID
binding rather than mixing an independently committed second pool.
Provider HTTP occurs AFTER primary transaction/connection release. Upload parser's
separate DIRECT admission connection/session advisory lock is untouched and is
never borrowed by AI dispatch. Connection topology is inherited/pinned, not guessed
from port. Statement pooling unsupported for the multi-statement transactions.

New property knowledge.import.ai.database-role-profile (env
KNOWLEDGE_IMPORT_AI_DATABASE_ROLE_PROFILE) defaults UNVERIFIED. Only explicitly
approved PRIVILEGED_COMPAT_V1 supported in this MVP. AI ON+UNVERIFIED fails feature
readiness, not an automatic role repair. Separate operator role evidence file,
knowledge.import.ai.database-role-evidence-file / -sha256 (env
KNOWLEDGE_IMPORT_AI_DATABASE_ROLE_EVIDENCE_FILE / _SHA256), is mandatory for ON:
local absolute regular file≤65536UTF8bytes, no network/URI/symlink fallback; strict
JSON with schemaVersion, profile, approvalReference, database/schema, sessionUser,
currentUser, expected role attributes/memberships/object owners, no credentials,
no raw JDBC URL. Actual inventory captured at release, never fabricated from C0.
Primary endpoint can be compared by an opaque canonical hash of sanitized host/
port/database/transport if needed; do not store password-bearing connection text.

Startup verifier using the actual primary pool compares current_database(),
session_user,current_user,role attributes/effective membership, schema owners,
browser grants/default privileges/Data API exclusion and full expected module
catalog to that file. This profile requires session_user=current_user=the reviewed
existing role (historical expected postgres), LOGIN=true, SUPERUSER=false,
BYPASSRLS=true and exact reviewed CREATEDB/CREATEROLE values/memberships. It does
NOT require flipping true attributes to false. Different profile/role change is
readiness refusal, requires a reviewed successor; never automatic capability
escalation/downgrade. Recheck current_user/session_user+attributes on every new
module short transaction so a leaked SET ROLE/pool contaminant cannot silently
change the lane. No session GUC authorization context or tenant role to leak/reset.
Feature code never sets persistent connection session settings. Existing initSQL
that changes role is incompatible with this profile unless separately inventoried.

AI OFF + absent schema performs no feature DDL, model initialization or cleanup.
If schema/content exists, cleanup remains required even with dispatch OFF; the
same reviewed role profile and evidence govern this cleanup lane. Missing/drifted
evidence refuses private cleanup/dispatch, reports cleanup unavailable and requires
operator resolution before a release that could strand transient text. It never
switches connection or changes roles to recover. OFF is not a cleanup exemption.

## Authority matrix
| Principal | Role/profile | Effective operations | Actual RLS meaning |
| --- | --- | --- | --- |
| Existing backend API runtime | inventoried postgres PRIVILEGED_COMPAT_V1, non-superuser, bypass=true; existing createdb/createrole may be true | may technically read/write other actors and DDL as owner/privileged role; app restricts HTTP paths/SQL ownership; feature emits no role/schema DDL | bypasses new-table RLS; no DB tenant boundary promised |
| Background AI worker/janitor | SAME primary DataSource/role | cross-actor queue/attempt cleanup intentionally permitted internally, no HTTP bypass endpoint; validates each selected job's actor/import and fixed bounds before content/dispatch | same bypass; actor_id predicates/state CAS are application invariants |
| Migration/owner operator | exact existing inventoried owner, may be SAME postgres | explicit approved expansion only, grants/guard installation, backup validation | owner/privilege behavior recorded, not falsely called separate runtime principal |
| PUBLIC/anon/authenticated/browser-facing roles | no new grants/memberships; normal non-bypass/no-owner roles if present | no private schema usage or table/column/function access, including inherited/default grants | ACL denial first; RLS enabled with zero browser allow policies adds default-deny if test-only grant bypasses ACL |
| DuriCare ADMIN/EXPERT browser | application JWT, no DB login | own import/job only; ADMIN does not gain other actor preview access | app authorization; not Supabase auth.uid() |

New private tables RLS ENABLED with NO runtime-tenant policies; backend bypass
works by the explicitly approved profile, not by USING(true) grants to browser.
No new privileges to PUBLIC/anon/authenticated, effective access via memberships
must be denied, schema not exposed through Data API. If these roles are absent on
self-hosted DB, record absence and test representative disposable browser roles;
do not create production browser roles solely for this feature. Schema owner and
objects must match pinned migration evidence; owner can disable/drop protections.
No force-RLS/no-bypass promise: SQL injection, compromised backend credentials,
owner-role access or application bug may expose all AI documents/jobs. Parameterized
SQL, actor-private queries, auth-before-status, no DB credentials in browser and
logging/privacy tests are essential; they do not eliminate privileged-role risk.

## Explicit non-actions and release conditions
No ALTER ROLE postgres, role creation, GRANT membership, REASSIGN OWNED, main role
migration, main datasource replacement or weakening existing catalog guards.
C0 changes neither live grants nor primary settings. The successor expansion may
create/revoke ACLs ONLY for new duricare_import_ai objects after exact approval;
it cannot revoke other modules' existing privileges to make this profile pass.
Application promise 'feature does not issue DDL' differs from 'role cannot DDL'.
Least-privilege dedicated-role deployment remains a SEPARATE future task with
cross-schema locks/grants/privacy initializer impact analysis, not a fallback here.

Disposable acceptance: profile role NONSUPERUSER+BYPASSRLS+same reviewed attributes;
two actors through real API remain private despite direct SQL capable cross-actor
read; worker cross-actor bounded access works. Browser direct SELECT/INSERT/UPDATE/
DELETE/schema usage denied; isolated test-only ACL grants prove RLS default-deny
for non-bypass role, and a direct bypass test demonstrates ENABLE/FORCE cannot
isolate the privileged backend. Verify wrong user/SET ROLE, attrs/membership drift,
schema owner/default grant drift all fail readiness with no repair; no primary
credential/pool/other-module ACL change. All runtime SQL/PG tests NOT RUN at C0.
Reference: PostgreSQL17 https://www.postgresql.org/docs/17/ddl-rowsecurity.html .
