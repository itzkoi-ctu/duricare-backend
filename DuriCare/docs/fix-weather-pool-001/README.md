# FIX-WEATHER-POOL-001

Implementation on `be/FIX-WEATHER-POOL-001`, base
`ea5ef81fd9ef35776b7f8f47e3953abcd39ebd8d`, 2026-11-13 Asia/Bangkok.
HUMAN review pending. No Git publication/deployment/production migration permission.

## Behavior and transaction boundary

The incident's five blocked Open-Meteo TLS calls held Overview transactions and
all five JDBC connections. The exact network reason remains unverified.
Overview now rejects an active outer transaction (`NEVER`, plus direct-call
guard), separates an unused OSIV request session from its read, then invokes the
separate transactional `OverviewDatabaseReader` proxy. That reader performs the
same farm authorization, batched queries and complete DTO assembly. Its own
session is closed at transaction exit before optional weather I/O or coalesced
waiting. The unused request session is restored in finally, including failures.
No managed entity crosses the boundary; weather receives immutable scalar
farm/latitude/longitude values. Controller, REST endpoint/DTO and authorization
are unchanged.

An already connected/synchronized caller session is rejected before read/weather;
it is not hidden across network I/O. Standard controller flow has JWT account
lookup before OSIV, then the unused OSIV session. Java callers must call Overview
outside transactions, before using an OSIV session for other queries. No existing
production caller opening an outer Overview transaction was found. Hibernate's
exact pinned SessionImplementor SPI is inspected only for connection ownership;
revalidate that check when upgrading Hibernate. No global Hibernate release-mode,
OSIV, sensor repeatable-read, pool or acquisition-timeout setting was changed.

## HTTP and concurrency bounds

Production default SimpleClientHttpRequestFactory uses fixed connect3000ms and
read5000ms. Values are positive constants; no new env/property or .env edit.
Read timeout bounds socket inactivity, including the locally tested stalled TLS
handshake path. These are per-stage controls, NOT a hard total deadline for DNS,
redirects, a slow trickling body or every possible network failure. No worker
Future is abandoned to leave an unbounded background network task.

Per service instance, one owner fetch per farm; matching concurrent callers wait
at most2000ms then receive the existing stale value or null. At most8 cross-farm
owner fetches; excess requests degrade immediately. No executor/queue is added;
different farms do not share a blocking lock. Flight and permit state are
released in finally on success/failure. No application retry or fallback provider.
TLS certificate/hostname verification, HTTPS provider URL/query and IPv6 remain
unchanged; no global JVM network flags. Local HTTP stall/TLS probes each observed
one request/connection; this is not proof for every internal JDK reconnect path.

Ten-minute TTL, original fetch-start timestamp and stale/null fallback remain.
Failures never refresh stale fetchedAt/expiry. A cache record is also bound to its
copied coordinates: an edit cannot reuse old-location data or its in-flight
result; while an old-location flight finishes, an edited-location caller gets
matching stale/null and can retry on a later request. Invalid all-field responses
and nonnumeric rain arrays now degrade to stale/null, not invented zero rain.
Cache clear retains its existing best-effort semantics; completed flights may
populate it. Cache is in memory per replica; no distributed coalescing claim.

## Fresh tests and evidence

Focused: 44 PASS /0FAIL/ERROR/SKIP. Includes four real PostgreSQL/JPA/Hikari
tests and two real local-socket tests. Broad offline:
1250 PASS /2 SKIP /0FAIL/ERROR; import subset 128 PASS.
Focused overlaps broad and is not added to it. No real provider/cloud DB/alerts.
Broad uses two disjoint passing Maven selections: non-import suites with the
CREATEROLE fixture needed by ACL probes, then import with NOCREATEROLE. Initial
combined/retry failures are retained, not relabeled PASS. Checkout CRLF in14 SQL
resources caused an embedded-verifier hash mismatch; only this new task checkout
was restored to exact LF Git blobs, no SQL logical diff. All final selections
were rerun against the same canonical bytes; other worktrees were untouched.

The two-connection fixture keeps six Overview calls blocked at weather, half with
OSIV emulation and half without; asserts0 active/2idle, independent SELECT works,
then releases the latch and checks full DTOs. Foreign-farm/EXPERT, outer tx and
already-connected-session refusal, session restoration and detached serialization
pass. Transport probe accepts an actual TLS ClientHello and withholds handshake
data; observed client stack contains SSLSocketImpl handshake and returns a
SocketTimeoutException. Delayed HTTP fixture tests fallback and recovery.

For reproducible Windows builds, ensure SQL resource bytes equal pinned Git LF
blobs. CANONICAL-RESOURCE-BYTES.json and the final JAR pin those exact bytes. This
does not add a SQL migration or edit deployment/CI configuration.

Full report, exact diff/manifest, per-suite XML/hashes, protection and stop records:
`E:/CTU/LuanVan/verification/fix-weather-pool-001-2026-11-13/`.
The first compile attempt failed on an ambiguous test import; next pool test
reproduced OSIV retaining connections. Both are retained as FAIL, then corrected
and rerun. Their counts are not mixed with final PASS. Fixture preparation had a
transient empty-port-list failure; same new container was retained, awaited and
initialized without recreation. See report for SKIP/NOT RUN details.

## Review-only rollout / rollback

No migration, new dependency or env setting. HUMAN reviews exact candidate/tests,
then separately authorizes commit/push and production release. A later approved
release should retain current Compose/env, import readiness/bindings/mounts,
IPv6 and RAG gates, verify actual image/source and monitor weather latency,
Hikari active/idle/waiters, auth/refresh and Overview degradation. A restart is
only temporary recovery; none was executed here. Production network cause and
real-provider behavior remain NOT RUN/unverified.

Rollback proposal: HUMAN-controlled return to a separately approved image/config,
no schema/data reversal. Reverting code restores the unbounded-weather risk and
is not a cure for the incident. No restart/recreate/deploy command is authorized
by this record. Existing import/publication migration/activation gates remain.
