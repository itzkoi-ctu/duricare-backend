# Storage, retention and deployment proposal — C0 NOT_GRANTED

## Data lifetime and access

Original upload bytes: generated import UUID directory, generated opaque basename,
private local root; no raw name in path, response or log. Admission requires an
absolute local path outside application/static roots; reject UNC, URI authorities,
symlinks/reparse points and parent traversal. Exclusive process lock owns one root;
replicas use different roots. POSIX0700 directories/0600 files, or verified Windows
ACL restricted to runtime identity/explicit operator identities. A same-OS-user or
privileged operator is outside this privacy boundary. No OS sandbox claim.

Delete original and parser scratch files after child exit, on success/failure/
timeout/disconnect. Cleanup failure =>503, no READY insertion; refuse further
admission until bounded recovery succeeds. Never return a filesystem path. A
startup sweep handles only generated, ownership-marked directories under the
verified root, never follows links, before admission. Recurring janitor60s,
batch100 rows and100 owned orphan directories; no queue or external service.
No arbitrary recursive removal, volume deletion or root directory deletion.

READY session holds normalized preview for30minutes from PG clock creation.
GET does not extend it. READY expiry scrubs preview text and proposals; CANCELLED
also scrubs immediately; CONSUMED transfers extraction to durable provenance and
scrubs session preview in the same PG transaction. Terminal rows retain file
summary, actor, timestamps, identifiers and frozen receipt if consumed for30days
from transition; then bounded DELETE removes the session row. A failed confirm
leaves the prior READY row unchanged, except a separately committed expiry scrub.
Own EXPIRED get/confirm/cancel =>410, including when detected lazily; list may
show the EXPIRED summary. EXPIRED is absent from successful PreviewSession schema;
foreign/absent =>404 before state checks.
No physical expiry guarantee while app is stopped: run startup sweep before
accepting requests, and treat backups as separately governed retention.

Confirmed document retains full normalized extraction, segments, warnings,
display filename, file SHA, media/parser/normalization metadata. Revision snapshots
are append-only, linked to actual saved content hashes and existing audit IDs.
No original binary, original download URL, user machine path or signed URL is
retained. This private history persists with its governance source, without an
automatic time-based purge. There is no new public/browser-DB grant or DELETE API.
Any later legal/data-erasure policy needs separate HUMAN review of existing audit,
source and backup retention; this packet does not promise reversible erasure.

Document/snapshot tables use RLS and no PUBLIC/anon/authenticated table/function
grants; application SQL explicitly authorizes caller on every access. Existing
runtime-role ownership/bypass behavior must be inventoried in disposable tests;
RLS is not presented as per-user authorization for a table-owning backend role.
Never introduce a session GUC claimed to authenticate an arbitrary browser user.

## Configuration proposal (not yet present in application.yml)

| Property | Environment | Default / ON requirement |
| --- | --- | --- |
|knowledge.import.enabled |KNOWLEDGE_IMPORT_ENABLED |false |
|knowledge.import.private-root |KNOWLEDGE_IMPORT_PRIVATE_ROOT |unset; absolute verified private root required only ON |

Extraction limits in PARSER-LIMITS stay fixed v1 policy; direct admission bounds are fixed C0-v2 policy in ADMISSION-CONNECTION.md, not arbitrary environment knobs.

ON also requires six explicit KNOWLEDGE_IMPORT_ADMISSION_* settings: CONNECTION_MODE=DIRECT, JDBC_URL, USERNAME, PASSWORD, TOPOLOGY_FILE and TOPOLOGY_SHA256. No fallback to DB_URL/main pool; no credential value in URLs, proof, child or logs. The approved topology proof is secret-free and direct-only; proof schema/config contract are in ADMISSION-CONFIG-SCHEMA.json and ADMISSION-CONNECTION.md. Missing/mismatched/unverified proof or any pooled/unknown mode fails readiness before upload. Stable PID/5432/probe success do not establish a direct route. These proposals do not add current production env requirements.
OFF creates no parser process, multipart customizer, janitor, root directories, direct connection or topology probe;
seven new endpoints except capabilities return503 import_disabled. OFF does not
query import tables or require expansion. Existing governance validate/readiness
checks still apply. No real env file is copied or edited.

ON conditionally installs import admission guard, lazy multipart resolution and
container configuration: maxFile5MiB, maxRequest6MiB, one part, part headers8192,
disk threshold0 into verified root. Unknown-length body copy is independently
bounded. Confirm has2MiB limit before deserialization. Connector upload30s is an
inactivity timeout, not a15s upload wall deadline. Parser15s starts at child spawn
after bounded upload reception. A slow upload can last longer; per-actor lock and
JVM permits bound simultaneous work. No blanket slow-client resistance claim.
The effective Boot4.1/Tomcat behavior (lazy resolver, maxParts/header settings,
timeouts and error mapping) is a release gate, not assumed from property names.
Refuse ON readiness if the exact policy cannot be installed/verified; do not
silently fall back to a larger global upload limit. No CI/Compose/server change
is made at C0, or automatically when a human later deploys an old image.

Child uses fixed entrypoint from the exact built app/JAR, not client-supplied class,
shell command, executable or URL. Minimal allowlisted environment excludes DB,
JWT, provider/cloud credentials and dotenv loading. Only owned scratch files,
read-only JDK/application libraries and trusted OS font resources may be accessed;
document references never select an OS file or URL. This is bounded-process
isolation, not an OS network/filesystem sandbox. Prove no document-triggered
HTTP/file lookup with test sentinels, and force-kill/reap on Windows and Linux
before ON eligibility. Unreaped child quarantines permit/root, fails readiness,
never authorizes continued admission or claims cleanup success.

## Expansion and startup matrix (all runtime tests NOT RUN at C0)

New JDBC tables do not participate in Hibernate entity validation. Keep
spring.jpa.hibernate.ddl-auto=validate and spring.sql.init.mode=never. No JPA
entity, Flyway/Liquibase or startup migration is added. Existing trusted catalog
function bodies/expected hashes remain byte unchanged. The import-specific
read-only catalog verifier is a separate implementation after C0, covering exact
columns/constraints/indexes/owners/RLS/grants/trigger bodies; no bypass of GOV/PUB
checks. Review SCHEMA-PROPOSAL.sql as shape/guard proposal, not executable release
migration: tested catalog and pre/postcheck must be delivered after approval.

| Backend / schema | Expected startup |
| --- | --- |
|new backend OFF / before expansion |PASS, import unavailable; old endpoints unchanged |
|new backend ON / before expansion |FAIL readiness before serving import |
|new backend OFF / after expansion |PASS, preserves tables/data without import reads |
|new backend ON / correct expansion/root/worker/limits/direct-mode+proof+target/session checks |PASS only after full suite/explicit operator enablement |
|new backend ON / drifted catalog or grants/bad root/kill unsupported/missing or pooled admission mode/proof mismatch/target mismatch |FAIL closed |
|old backend / after expansion |PASS existing guards, no import table access; prove disposable |

Operator procedure proposed for later review: stop import admission/wait for
children, verify backup and exact schema/runtime role/old guard hashes; validate
schema identifier/owner/PG17 prerequisites and no conflicting partial import
objects; apply additive expansion in one explicit stop-on-error transaction with
lock/statement deadlines on a separately approved target; verify exact import
catalog and unchanged old catalog/data hashes; deploy approved artifact OFF;
perform the before/after matrix on disposable targets first; human separately
approves real migration/enablement. None of these real operations are authorized
or performed now. No scoped provider or publication flags are changed.

Rollback: turn import OFF, stop admission, reap children and sweep owned scratch;
retain all three tables, confirmed drafts, audit and provenance. Old backend can
continue manual edits: new provenance GET must compare live sequence/content
hashes and return STALE_SNAPSHOT on later upgrade, never attest old mappings as
current. Snapshot histories remain historical. No schema drop/down-migration of
populated durable tables. Before any fixture-only DROP, retain evidence and prove
target identity. No zero-data-loss, production-backup or restore guarantee until
the corresponding tests/operational evidence actually exist.

## C0-v2 P1 operator gate and rollback supplement

Read ADMISSION-CONNECTION.md sections2-6 before any future enablement. Operator
proves actual direct writer route and pins exact secret-free topology-file hash,
matching endpoint/cluster/database/schema/principal/TLS; no URL/PID heuristic.
App config/readiness rejects absent/unknown/session/transaction/statement modes;
the main datasource may remain transaction-pooled and is not used for actor locks.
Connection settings are session-only, not ALTER ROLE/SYSTEM/network/credentials.
Budget2 direct physical connections per replica, including startup probe within
those slots; preserve independent main-pool capacity. Test two replicas same actor,
wrong target/mode/proof, loss/half-open and exhaustion I66-I74 before ON.
After cleanup, same physical connection atomically rechecks actor/count/inserts
READY; lost connection never reconnects or writes through main pool. COMMIT reply
loss can leave a complete READY: outcome UNKNOWN, own list/get recovery, no INSERT
retry. Child may briefly overlap cancellation after DB session loss, with no valid
stale-write path; do not promise physical zero-overlap or immediate remote unlock.
Shutdown/OFF closes admission, cancels/reaps, unlocks/physically closes every owned
session, retaining quarantine evidence if termination is unconfirmed. No pool
return of a potentially locked session and no cross-session unlock/terminate.
Topology changes invalidate proof/ON readiness; operator must re-verify, even when
URL is unchanged. No direct/provider/production probe or config change run at C0.
