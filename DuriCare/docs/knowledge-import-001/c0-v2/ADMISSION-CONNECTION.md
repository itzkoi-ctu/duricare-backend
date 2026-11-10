# C0-v2 — P1 admission connection contract — PROPOSED / NOT_GRANTED

This is the narrow successor to C0-v1 finding P1. It defines the connection behind
the existing session advisory lock. API/DTO/storage tables/parsers/dependencies
remain as v1. No implementation, connection, readiness probe or migration is run
by this document. Config names below are proposals, not current deployment needs.

## 1. One chosen mode: DIRECT only

The upload admission coordinator uses an explicit **direct PostgreSQL writer
endpoint**, one fresh physical pgJDBC connection for each admitted upload. No
PgBouncer/proxy session, transaction or statement pooling is supported on this
channel in this package. No Spring/Hikari/JTA pool proxy, application datasource
borrowing or logical Connection.close() return-to-pool. Close means close/abort
this owned physical connection. No reconnect, failover-host list or endpoint
fallback during an upload. Each replica uses this same authoritative PostgreSQL
database/schema and actor-key namespace, not independent databases/read replicas.

The normal application's datasource may retain its already-supported transaction
pooling configuration. It is never evidence that the admission channel is direct,
and its DB_URL/credentials are never used as implicit admission defaults.
No deployed connection, role, credentials or network routing is changed here.

Reason: PgBouncer's [official feature map](https://www.pgbouncer.org/features.html)
supports session advisory locks in session pooling and excludes them in transaction
pooling. This v2 deliberately supports direct only to keep lock ownership and
physical connection termination explicit. A dedicated JDBC handle alone does not
prove which PostgreSQL backend session serves subsequent transactions.

## 2. Explicit configuration and trusted topology proof

All admission fields default unset. OFF creates no admission connection/probe/
coordinator, and does not require these fields, a topology file or expansion.
ON requires all fields below; missing/unknown or any mode other than literal
DIRECT fails import startup readiness before body parsing/worker admission.

| Property under knowledge.import.admission | Environment | ON requirement |
| --- | --- | --- |
|connection-mode |KNOWLEDGE_IMPORT_ADMISSION_CONNECTION_MODE |DIRECT; no default |
|jdbc-url |KNOWLEDGE_IMPORT_ADMISSION_JDBC_URL |explicit single-host direct writer endpoint/database; no credentials/query string/host list |
|username |KNOWLEDGE_IMPORT_ADMISSION_USERNAME |explicit private reference; same DB runtime principal as normal application |
|password |KNOWLEDGE_IMPORT_ADMISSION_PASSWORD |explicit private reference; never logged, copied to child or put in topology file |
|topology-file |KNOWLEDGE_IMPORT_ADMISSION_TOPOLOGY_FILE |absolute local regular UTF-8 file, no UNC/URI/symlink/reparse point; <=16KiB |
|topology-sha256 |KNOWLEDGE_IMPORT_ADMISSION_TOPOLOGY_SHA256 |exact approved topology file raw SHA256; no generated default |

Proposed topology JSON has exactly these required keys:
`version`=1, `mode`=DIRECT, `clusterRef`, `database`, `schema`,
`jdbcEndpointSha256`, `databaseRoleSha256`, `verifiedAt` UTC timestamp,
`operatorReference`, `approvalReference`, `evidenceReference`, `tlsMode`.
String references are nonempty <=300 UTF-16 units; schema existing lowercase
identifier<=63; SHA fields lowercase64hex. Reject duplicate/unknown keys. No
password/token/certificate/private key or connection URL in this file. Endpoint
digest covers exact UTF-8 credential-free JDBC URL, role digest exact UTF-8
username; neither digest hashes a secret. TLS mode verify-full for non-loopback,
or loopback-fixture for synthetic disposable tests only. Driver sslmode is
verify-full for that reviewed non-loopback target, disable only for loopback-fixture.
Trust/root-certificate configuration is an explicit operator readiness prerequisite,
never downloaded from document input. Arbitrary JDBC URL query
parameters are refused so they cannot override the bounded driver properties.

HUMAN/operator verifies the actual endpoint route/control-plane or managed pooler
configuration and pins its evidence/hash before ON: direct primary, exact cluster,
database/schema/principal, TLS and connection capacity. Evidence references are
local/operator records, never fetched URLs. Same URL/port5432/vendor hostname,
stable pg_backend_pid(), successful pg_try_advisory_lock(), or a probe repeatedly
receiving the same backend are **not topology proof**. Do not infer pooling mode
from JDBC alone. No universal runtime detector of a falsely attested transparent
pooler is claimed. Operator-controlled topology evidence is a trust prerequisite;
absent/unverified/changed topology keeps import OFF. DIRECT flag alone is insufficient.

Startup validates file/hash/mode/target bindings first, then verifies direct session
continuity/timeout settings and same live database with the normal datasource.
Use a fresh random two-int readiness advisory key, distinct from actor bigint keys,
and observe its exact database/PID/key from normal-datasource pg_locks; compare
current_database/current_user and configured schema identity. Release/close probe
connection in finally. This catches wrong channels/targets and broken continuity;
it does not replace the operator topology proof or certify transaction pooling.
Failure of either proof or behavioral checks fails ON readiness, never auto-downgrades.
Existing GOV/PUB catalog guards and main datasource configuration remain untouched.

## 3. Admission ownership and numeric bounds

Reserve one of2 coordinator slots per JVM without waiting; each owns at most1
physical direct connection and1 child. No JDBC connection pool exists for admission.
All slots count CONNECTING/HELD/FINALIZING/CLEANUP/QUARANTINED, not just parsing.
An actor key is server-derived, single bigint from the same fixed database/schema/
task/actor namespace on both replicas; never client-selected. Hash collisions may
serialize unrelated actors, never authorize additional work. Try-lock once; a
heartbeat must inspect ownership, never reacquire a reentrant session lock.

Fixed v2 connection policy (not arbitrary operator tuning):

| Boundary | Requirement to implement/test after approval |
| --- | --- |
|slot acquisition |try only, no queue, local exhaustion429 import_busy/Retry-After5 |
|pgJDBC connection |loginTimeout3s,connectTimeout2s,socketTimeout2s,tcpKeepAlive true; supplied as driver properties, no URL overrides |
|admission statements |session statement_timeout2s, verified on connection |
|idle direct session |session idle_session_timeout5s, verified; heartbeat every1s while HELD |
|final READY transaction |idle_in_transaction_session_timeout3s; client deadline5s, statement_timeout2s; rollback/abort on breach |
|parser/cleanup |existing15s child wall +2s forced-exit wait; no permit reuse before confirmed reaping |
|unlock uncertainty |no return to reusable connection pool; close/abort physical connection and fence attempt; quarantine slot on unconfirmed child/connection termination |

Driver setting semantics come from [pgJDBC](https://jdbc.postgresql.org/documentation/use/);
effective connection/handshake/socket cancellation bounds must be tested with the
existing pinned driver before ON. A timed-out Future is not proof a connection
attempt stopped. An unconfirmed connecting thread/socket consumes its slot and
blocks readiness until terminated; never spawn unlimited replacement connections.
Session settings apply only to these new owned connections, not ALTER ROLE/SYSTEM
or global PostgreSQL/production configuration. No operator credential changes.

One coordinator serializes all JDBC operations on its connection. Heartbeat checks
unchanged backend PID and that the exact actor lock is still owned. No concurrent
JDBC use from request and heartbeat threads. Body copy/child can run separately;
heartbeat stops being separately scheduled during the bounded final transaction.
No account/source row transaction remains open while receiving/parsing. At most
one currently authorized lock holder exists per actor on a healthy single primary.

## 4. READY finalization and connection-loss fencing

After full extraction and successful child/temp cleanup, finalize READY on the
**same owned physical admission connection**, in one short transaction: recheck
current actor/profile/write permission with appropriate account locks, confirm
session lock/PID and target, expire old previews, enforce max3 READY, insert READY,
commit. Existing eligibility rules are reused; no new role bypass. This is the
upload's preview insertion only. Confirm-to-DRAFT still uses the original approved
outer transaction/existing create proxy and its atomic provenance receipt policy.

Never insert READY through the normal datasource after checking an advisory lock
on another connection: a check-then-write gap would allow lock loss before commit.
No reconnect/retry/fallback connection for a failed upload. On heartbeat/connection
loss fence the attempt immediately: stop receiving, cancel/reap child, clean owned
scratch, and prohibit any future READY write. A new upload may acquire a new
session's lock only after PostgreSQL releases the old holder. If final COMMIT's
acknowledgement was lost, outcome is UNKNOWN: do not replay INSERT on another
connection; own list/get can recover a READY row committed before the loss.

Fault model is explicit: after session loss a residual old parser may physically
overlap a new replica's work until cancellation/reaping. It has no valid database
write path. No claim of zero overlapping CPU under partitions or instantaneous
failure detection. Per-JVM2 slots/child bounds and fencing remain mandatory; failed
old work never creates a later stale READY on a replacement connection. This is
one authorized session-lock holder, not an impossible partition-free CPU guarantee.

PostgreSQL releases session locks on explicit matching unlock or session end;
ROLLBACK alone does not release them. On a healthy fixture, idle_session_timeout5s
bounds a silent abandoned session after its last completed heartbeat; acceptance
allows7s including fixture scheduling tolerance. No unconditional wall guarantee
while PostgreSQL/server scheduling itself is unavailable. No reconnect merely
because a lock appears stuck, no cross-session unlock-all/terminate-other-user
commands, and no claim that closing a Java handle proves remote release instantly.
See [PostgreSQL advisory locks](https://www.postgresql.org/docs/17/explicit-locking.html#ADVISORY-LOCKS)
and [session timeout semantics](https://www.postgresql.org/docs/17/runtime-config-client.html).

## 5. Finally cleanup matrix and error mapping

| Outcome | Order and observable obligation |
| --- | --- |
|success |child exited/temp removed ->same-session READY commit ->exact actor unlock returns true ->verify no owned actor lock ->physical close ->release slot ->201 |
|validation/parser failure |no session/draft ->cancel/reap child if any ->temp cleanup ->rollback pending tx if any ->matching unlock ->physical close ->release slot; return existing safe error |
|parser timeout |force kill/reap within existing deadline ->temp cleanup ->rollback if any ->unlock ->physical close ->release slot;422 extraction_timeout |
|observable HTTP disconnect |cancel body/child, same cleanup/unlock/close; no late READY unless already committed before disconnect; no response required |
|unobserved client loss |existing30s body inactivity/15s parser bound applies, not a new total-upload guarantee; retain lock until termination path |
|DB/heartbeat loss |fence permanently; cancel/reap/clean; no new DB write/reconnect; rollback/unlock only if same connection usable, otherwise abort physical connection; record remote release UNKNOWN until observed/session expiry |
|process crash |PG session closure/verified idle timeout eventually releases lock; startup owned-temp sweep handles filesystem; no fictitious graceful finally claim |

Release in finally exactly once. Only unlock a lock this attempt acquired; false
unlock result/changed PID is unhealthy, not success. Never use pg_advisory_unlock_all
or return a possibly locked physical session to any pool. Unreaped child/unconfirmed
connection termination quarantines its slot and closes admission readiness503.
After successful READY commit, an unlock/close acknowledgement failure may return
503 with committed preview recoverable by own list/get; never falsely promise no
row for a post-commit transport/cleanup error or try deleting the committed row.

Capacity denial(local slots or same-actor lock)429 import_busy. Direct DB login/
connection limit/socket/health failure503 import_worker_unavailable; no raw SQLstate,
endpoint, user, credentials or document in response/log. No new public error code.
Normal application pool exhaustion must not borrow/consume admission slots or
fallback through its transaction pool; recovery reads may independently fail with
their existing safe availability behavior. No automatic retry storm or pool growth.

## 6. Operator readiness, shutdown and rollback

Before a future ON enablement: verify direct endpoint topology/proof fingerprint,
same authoritative target, main2-replica actor namespace, TLS, max_connections
headroom of2 physical connections per replica plus existing app capacity. Reserve
one temporary probe within these2 slots, not an unbounded extra pool. Test direct
same-session checks, wrong-target refusal, transaction/statement/unknown mode
refusal, actor contention across two replicas, connection/half-open loss, and
exhaustion. I66–I74 specify oracles; all are NOT RUN at C0-v2.

Topology/pooler/endpoint/principal/schema change invalidates proof and ON readiness;
operator stops admission and supplies a newly reviewed exact topology artifact.
Do not infer same URL means unchanged route. This is a future deployment gate,
not authorization to provision direct connections, change a network/credential,
install PgBouncer, or perform a production probe now. No live proof exists here.

Shutdown/rollback: close admission first, cancel/reap active children and settle
or rollback final transactions, unlock/physically close every owned direct session;
retain quarantine evidence for uncertain termination. Stop heartbeat only while
closing the same session, not while returning it for another borrower. Retain
existing preview/draft/provenance tables/history, no DROP/reset. Import OFF must
start before expansion without any direct credential, proof, lock or probe.
