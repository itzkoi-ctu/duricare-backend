# ZONE-SOURCE-002 — C0 v2, proposed decisions D01–D08

Owner CODEX_BE; frontend ANTIGRAVITY_FE. Date 2026-11-24 Asia/Bangkok.
Authority: HUMAN attachment 297d4d92-cdfc-4ea6-845f-066876453217.
Status PROPOSED, NOT APPROVED. No application/API/schema implementation.
Exact code/docs baselines are in SHARED-TASK-RECORD.json. Existing FARM-SETUP
code and FE remediation are independent. No onboarding change or dependency.

## D01 — Logical sensors and supported acquisition

Current: Zone creation provisions one representative Tree and three logical
Sensors: TEMPERATURE/C, HUMIDITY/%, SOIL_MOISTURE/%. The enum also includes
SOIL_PH, SOIL_EC, SOIL_N, SOIL_P, SOIL_K, BATTERY_VOLTAGE. Existing IoTLab
mapping can provision those additional types; this wizard must not do so.
SourceRegistry already has provider/node/stream creation, immutable identities
and server namespaces. Inventory and assignment APIs already exist [S01–S08].

Problem: a registry entry or node name does not establish a functioning adapter
or a physical device. A logical Sensor is not an external IoTLab sensor ID.

Proposal: configure existing Sensors by exact server ID, never array position.
Use existing provider inventory; no provider-credential/configRef form. Register
station/device metadata or streams through existing registry services, exposed
by the receipted command façade in D07. Node-based MQTT remains REGISTRY_ONLY;
no signature, device-key, firmware, new adapter or broker setup is included.
MQTT acquisition eligibility requires existing legacy-mqtt configuration,
nodeId=null, exact configured topic and one of the three payload metrics.
IoTLab eligibility requires legacy-iotlab configuration and exact mapping/station/
raw-stream/type/expectations, locally attested; no implicit provider lookup.
Independent provider identities can reuse external IDs but do not acquire new
clients. Within one IoTLab provider, raw stream ID remains unique across stations.

Alternative: metadata-only assignment using legacy endpoints, with manual
recovery. It supplies fewer guarantees, so the new wizard must not advertise
it as equivalent to D02/D07. Schema adds no new Sensor or device model.
Risk/acceptance: duplicate logical types in an unexpanded/legacy database stop
readiness; do not merge/delete Sensors or select an arbitrary Tree. ZS-T01–T10.
HUMAN chooses the above bounded scope; no sensor CRUD is proposed.

## D02 — Selected assignment changes, no exclusivity invention

Current: one open assignment per stream, many streams per logical Sensor.
assign(stream) closes/reopens that stream atomically; it does not close a
different stream. expectedVersion is the latest version even if closed.
disable closes without incrementing version. Existing APIs lack a multi-stream
transaction/receipt; unchanged assignment may return the same row [S09–S11].

Proposal: a new command façade reuses registry/routing/binding services and
one local PostgreSQL transaction. ASSIGN uses an unassigned/closed stream or
an identical current target; an open stream assigned elsewhere returns 409,
never silently steals it. REPLACE names exactly oldAssignmentId, oldStreamId,
oldExpectedVersion, newStreamId, newExpectedVersion, sensorId and full new
expectations. Old must be open on that exact Sensor/Zone/Farm. New must not be
open at all for REPLACE (even on the same Sensor). Equal old/new stream is invalid; use ASSIGN for same-stream
configuration replacement with exact current assignmentId/version/state.
Close the selected old row and open the new row at one database-derived
microsecond timestamp under both stream locks. No other stream is closed.
Failure rolls back close/open/projection/binding/receipt together. This is
atomic metadata/routing change, not atomic whole MQTT message delivery.

Both versions and exact current assignment IDs/states are compared. Disable
does not bump version, so version equality alone is insufficient. Latest closed
version is retained on UI refresh. Overflow has named 409, never wraparound.
reason is required. Null expectations mean explicitly absent, not keep-old.
Unit is exact existing logical Sensor unit; no conversion. Transport fields
must match adapter. Unspecified mappings stay enabled/disabled as before;
reactivatePolling defaults false, and true is explicit IoTLab-only consent.

Legacy MQTT cannot distinguish multiple eligible routes for the same topic +
Sensor, even across legacy-configured providers. Reject such a *channel*
ambiguity, not all multiple-stream targets. When the new feature is ON, BOTH
new commands and legacy routing mutations use one common admission primitive:
lock every affected logical Sensor row FOR NO KEY UPDATE, in ascending ID order,
and hold it until commit/rollback. FOR SHARE is insufficient and is not used as
the Sensor admission lock. This is a per-Sensor serialization resource shared
across streams, providers, ADMINs and operation UUIDs; the actual conflict test
remains exact eligible MQTT topic + Sensor, not one-source-per-Sensor uniqueness.
Actor/UUID receipt locks and per-stream locks do not substitute for this lock.
The complete ordering and post-wait reads are normative in D07.

All potentially admitting paths participate: new ASSIGN (including identical
no-op and same-stream configuration replacement), new REPLACE and legacy POST
assignment/reassignment/no-op under ON. New DISABLE and legacy DELETE-current
under ON also take the same Sensor lock. Closing only removes eligibility, but
using the common order makes close/reconfigure/replace outcomes consistent and
avoids a separate lock-upgrade path. Stream locks/reading guards remain the
ingestion fence; this does not add a Sensor lock to the ingestion pipeline.

After all Sensor locks are acquired, re-read latest assignments, exact current
ID/version/state and eligible competing routes in NEW, SEPARATE READ COMMITTED
SQL statements. Do not use a pre-lock selector/ORM cache or combine the waiting
lock and membership check into one statement/CTE. The second contender must see
the first contender's committed route before deciding admission. REPLACE closes
only its explicitly selected old row, then checks the new candidate against all
remaining eligible routes in a further fresh statement; it sees its own close.
An identical current candidate excludes itself, not other eligible rows. Existing
ambiguity is a conflict, not repaired by closing an unselected source.

If a distinct eligible route remains for the same exact topic/Sensor, new
commands return409 ZS_MQTT_CHANNEL_AMBIGUOUS; legacy API returns409
SOURCE_MQTT_CHANNEL_AMBIGUOUS using its existing error envelope. Roll back all
losing close/open/projection/receipt effects. Lock/deadlock/timeout uncertainty
uses the existing bounded error/recovery rules, never an automatic retry with
a new operation key. Legacy remains without an exact receipt. Same-Sensor
legitimate multi-source inputs remain allowed (e.g. IoTLab + one MQTT channel,
or multiple independently mapped IoTLab streams); their metadata mutations may
serialize briefly but are not rejected solely for sharing a Sensor.

This is a proposed shared service helper/application transaction change, not
an existing guarantee or a new database UNIQUE(sensor_id) rule. No DDL is added
for P1; nonparticipating old/manual writers remain excluded by the rollout gate.
Two-connection acceptance ZS-T21a–ZS-T21h is mandatory before any claim that
concurrent admission works; all of it is NOT RUN at C0.

For initial IoTLab adoption, command may explicitly name a disabled, unbound
mappingId + expectedMappingVersion to bind in this same transaction after opening
the assignment, using existing binding checks. Mapping already bound to another
stream is rejected; identity is immutable. No new mapping or Sensor is created.
Assignment/mapping target and expected external sensor/unit must agree exactly.
An unbound *enabled* mapping is refused until separately paused; do not race an
unfenced legacy worker. No HTTP metadata validation is hidden in the command.

Alternative: two visible requests disable-A then assign-B, with a recoverable
gap. Not selected for the new replace UI. API/schema impact: API-PROPOSAL and
one receipt table, no change to reading uniqueness or cardinality.
Risks: deadlocks, clock ties, rollback and old writers require real tests;
ZS-T11–T22. HUMAN approves façade and channel-specific ambiguity protection.

## D03 — Disable means exactly the stated effect

Current: disable assignment sets effectiveTo; bound IoTLab mapping.enabled=false.
MQTT no-match falls back to legacy save. MQTT subscription/physical senders do
not change. Source assignment closure never deletes history [S12–S16].

Proposal DISABLE requires exact open assignment ID/version and reason, records
the effect in an immutable receipt. UI action is “Ngừng gán nguồn”, never
“Ngắt thiết bị” or “Ngừng nhận hoàn toàn”. For legacy MQTT show mandatory warning:
“Ngừng gán không ngăn dữ liệu gửi theo mã khu vực. Dữ liệu vẫn có thể được lưu
nhưng không gắn nguồn này.” For bound IoTLab: stop future scheduled selection
and reject stale metadata writes; an already sent HTTP request may complete,
and rows committed before the close remain. No broker/publisher stop promise.
No global Sensor-ingest OFF, no scoped writer, no changed subscription/filter.

Retired source closure: current API refuses a retired stream; new DISABLE must
permit closing an existing open assignment on a retired provider/node/stream
under the same invariants, without resurrection or new assignment. Existing SQL
source_assignment_guard refuses retired stream, so a narrowly scoped guard
amendment is required (SCHEMA-PROPOSAL). ASSIGN/REPLACE never open a retired source.
Existing legacy disable may reuse this close-only rule after expansion; exact
response status remains 204 and no receipt is invented for keyless calls.

Alternative full ingest kill-switch is deferred: it would change active MQTT
semantics and require separate contract/operational approval. ZS-T23–T28,
ZS-T54. HUMAN accepts this limited stop meaning and retired close-only amendment.

## D04 — Acceptance-time routing and immutable history

Current: accepted observations keep reading ID/Sensor/source/external ID/value/
recordAt and provenance. IoTLab metadata writes resolve current assignment at
acceptance and preserve provider resultTime even if older than effectiveFrom;
stream dedup returns prior destination on exact replay. Guard rejects closed
assignment for new insert. Legacy null provenance stays unknown [S16–S21].

Proposal retains this model, including SHARED_V1 latest/history/hourly/Hard Alert/
AI behavior and existing external-ID uniqueness. No migration of old observations.
No automatic replay into a second target, no event-time relocation inference.
The new wizard does not move an IoTLab stream to another Sensor if its latest
assignment targets another Sensor (including a closed latest assignment);
return ZS_HANDOFF_REVIEW_REQUIRED. This avoids interpreting retained pending
windows as deployment history. An explicit cross-target handoff remains an
advanced, separately reviewed operation; existing legacy routing behavior is
documented, not silently rewritten by this wizard.

Same-target disable/reactivation/replace preserve every mapping checkpoint,
pending bound, progress/BLOCKED/restart/cadence/failure field. Polling resumes
pending work before new work, even if reactivatePolling=true; true never clears
BLOCKED. Old metadata worker must fail its mapping version/assignment check
without falling back to legacy. Non-metadata workers are not fenced by this
mechanism: all relevant writers must satisfy D08 before adoption/enablement.

MQTT before route selection can see post-switch state or no eligible route;
already-selected old route either commits before close or is rejected by the
stream lock/reading guard. A stale-provenance error is dropped/logged safely,
not retried through legacy fallback. A legitimate no-match still uses legacy.
Metrics remain separate transactions; a single message can straddle a switch.
No zero-loss/exactly-once claim. ZS-T29–T36. HUMAN confirms no history backfill,
same-target IoTLab boundary and retained recovery semantics.

## D05 — Evidence states, no inferred online status

Current: compatibility DTO is static capability; latest diagnostics order by
recordAt, while receivedAt/acceptedAt exist on identity-v1 rows. IoTLab stamps
receivedAt inside per-row processing, not at HTTP receipt. source=null does not
prove MQTT; node registration does not prove hardware [S06,S14,S17,S22].

Proposal exposes orthogonal registryState, assignmentState, acquisitionSupport,
pollingState and recordingEvidence in bounded zone-scoped reads. Do not collapse
these into CONNECTED/ONLINE. recordingEvidence selects only identity-v1 rows
matching exact Sensor + stream + assignment ID in the authorized Zone. Return
the persisted row with greatest receivedAt/id, its recordAt and acceptedAt and
receiptTimestampBasis: MQTT=SERVER_METRIC_PROCESSING; IoTLab=INGEST_ROW_PROCESSING.
These are existing application timestamps, not broker/HTTP/commit timestamps.
Also return latestMeasurementAt via max(recordAt) for that tuple; no value
borrowing from legacy rows, previous assignment, other sensor or other farm.

Display algorithm ZS-AGE-1: no row => NEVER_RECORDED; nonfuture receivedAt with
age <=7200s => RECORDED_RECENTLY, otherwise RECORDED_OLD. Future timestamps =>
TIME_INCONSISTENT, not recent. This is a proposed display age policy, independent
of existing IoTLab measurement-age health, alerts/AI and actual connectivity.
Return observedAt, thresholdSeconds=7200, ageSeconds, receiptTimestampBasis so
FE can explain it. Registry-only or disabled/retired flags remain visible even
if historical rows exist. Failure to read is UNAVAILABLE, never NEVER_RECORDED.
Do not derive “last successful HTTP call” from this data; that metric is absent.

Alternative: display raw ages without buckets. Proposed buckets require HUMAN
approval, not inferred from operational freshness. ZS-T37–T42.

## D06 — Exact scope and redaction

Current CurrentUserContext/JWT filter enforce enabled accounts, OWNER epoch,
ADMIN mutations, own-Farm OWNER reads, no operational EXPERT [S23–S25].
Proposal preserves them. New status/history are ADMIN or own-Zone OWNER only;
authorize before feature/schema/resource details. OWNER queries scope in SQL
using the authorized Zone ID/Farm ID, not post-filter global results. Global
registry/nodes/detail/operations remain ADMIN-only. Current enabled ADMIN is
rechecked in the short write transaction, and before receipt disclosure; a
disabled JWT receives existing HTTP401. Domain role denial remains403.

OWNER DTOs include only local assignments and public labels for their own
historical/current rows. No foreign current destination, global latest version,
other-zone counts, operation/actor IDs, free-text administrative reason,
external sensor ID, topic, namespace or configRef. ADMIN gets operational fields
needed for configuration but never configRef, URLs/credential bindings, keys,
tokens, raw payloads or exception bodies. configRef remains server-owned adapter
lookup, not a browser form field. No MQTT client in browser. Topic validation
does not authenticate publisher. ZS-T01–T04,ZS-T43–T47. HUMAN approves no EXPERT
extension and these bounded OWNER read fields.

## D07 — Short transaction and exact recovery

Current optimistic assignment versions do not identify a request; disable has
neither close reason/actor nor durable receipt. Registration unique conflicts
cannot prove a lost response belonged to this actor [S09,S12,S26].
Proposal one command POST plus actor-private operation GET, with one immutable
JDBC-owned operation table (not FARM-SETUP reuse). UUIDv4 operationId supplied
in body; primary key(actor_id,operation_id) shared across all five command kinds.
Store canonical SHA256 binding, bounded public before/after snapshot, actual
actor, reason and appliedAt. Receipt is also the new command audit, not a second
duplicated event stream. No receipt for failed/rolled-back/legacy calls. Retain
indefinitely, no TTL/key reuse; storage grows and needs monitored capacity.
No arbitrary per-actor write quota. One command has a bounded 16KiB body and
32KiB receipt; never silently truncate. More history uses keyset reads.

Transaction protocol: READ COMMITTED, one managed transaction/connection;
pg_advisory_xact_lock on a domain-separated hash of actor/operation, then a
SEPARATE SELECT for receipt, before business version checks. Hash collisions
only serialize; exact composite PK/hash decide identity. No session locks or
connection held across HTTP calls; transaction pooling may pin a connection
for this one transaction, statement pooling is unsupported. Use SET LOCAL
lock_timeout=2s, statement_timeout=5s; transaction deadline10s; pool acquisition
<=5s. No provider/broker/LLM or BCrypt work inside it. Success published only
after commit. Commit/network uncertainty returns safe retryable503 and retains
same operation/body. GET404 is nonterminal; never choose a new UUID automatically.

After receipt miss, every participating routing mutation follows this order
(within each class, distinct numeric IDs ascending, never caller/body order):

Both new and legacy ON paths require READ COMMITTED on the same PostgreSQL
primary transaction/connection for these locks, membership reads and writes.
Do not assume the server/session default or join an unverified higher-isolation
transaction; refuse before mutation if the required isolation cannot be ensured.
No read replica, independent transaction or cached membership result may decide
admission. A new statement after waiting must actually obtain a fresh snapshot.

1. Enabled actor FOR SHARE after the actor/UUID advisory lock and receipt SELECT
   on new commands. Exact receipt replay does no route mutation and returns
   before channel locks. Legacy has no invented actor/UUID receipt lock; it
   validates enabled ADMIN and joins the same routing lock helper below.
2. Complete selected source_stream set FOR UPDATE: one stream for ASSIGN or
   DISABLE, both selected old/new streams for REPLACE. Read latest rows only
   to discover/authorize the complete previous + requested target set while
   those stream locks are held; this is not the admission decision yet.
3. Referenced source_provider rows FOR SHARE, then source_node rows FOR SHARE.
   Recheck retirement/identity; close-only retired behavior remains D03.
4. All affected Zone rows FOR SHARE, then all affected Sensor rows
   FOR NO KEY UPDATE. Include previous and requested targets and both selected
   streams' relevant latest targets, deduplicated/sorted. Lock by known IDs,
   revalidate membership/type/units under the locks; no later target discovery
   may acquire an out-of-order row. If target set/identity changed, abort409.
   Take FOR NO KEY UPDATE directly; no initial Sensor FOR SHARE then upgrade.
5. Bound/selected IoTLab mapping rows FOR UPDATE, ascending IDs. Recheck exact
   mapping version/identity/state. Preserve pending/BLOCKED/progress unchanged.
6. Once ALL waiting locks are held, issue separate fresh SQL reads of latest
   assignment ID/version/open-or-closed state and eligible channel membership.
   No CTE or cached JPA instance may reuse a snapshot obtained before waiting.
   Fresh database projections or explicit refresh are required. Validate the
   exact eligible route predicate used by findLegacyMqttRoute, across providers;
   apply D02 self/selected-close exclusions only. Recheck expected config, scope
   and retirements before writes. REPLACE's preliminary check may exclude only
   the exact selected old assignment it will close; no unselected route is hidden.
7. REPLACE closes its selected old row, then issues another separate fresh
   membership SELECT against the actual remaining open routes before opening
   the new row. Any failure rolls the close back. Apply selected assignment,
   projection/binding and immutable receipt; hold all locks
   through the shared transaction's final commit/rollback, including deferred
   failure. Reentrant trigger locks on already held stream rows are permitted;
   calling an unadapted nested service that takes new earlier-class locks is not.

Both new command and legacy assign/reconfigure/no-op/disable ON paths must use
this helper/order, not wrap the old node-before-provider method unchanged.
IoTLab initial binding in a command uses the already-acquired stream/mapping
locks; standalone binding must follow the same order for the affected rows under
ON before mutation. Registry create only takes its parent SHARE locks and never
a Sensor/stream mutation lock later, so it cannot invert this routing order.
No read-only inventory, receipt GET or ingestion query is changed into a Sensor
locking query by this proposal. Existing metadata stream fences remain intact.

FOR NO KEY UPDATE conflicts with another FOR NO KEY UPDATE on the same row,
while ordinary reads and FOR KEY SHARE can coexist. The admission helper is
coarser than a topic lock (it serializes short same-Sensor mutations) but its
decision predicate does not reject legitimate multiple streams. No session-
level advisory lock, global process mutex, SKIP LOCKED admission or global
unique Sensor assignment is substituted. Different Sensor IDs use different
serialization resources. Actor/UUID hashing remains solely receipt identity.

Deadlock/timeout rolls back with bounded recovery; no automatic business retry.
The order governs participating source mutations, not every unrelated application
transaction. Retained modules can still cause bounded lock failure; do not claim
universal deadlock freedom. Foreign source state is not returned in an error.
Preserve explicit timestamp precision and receipt/current-state separation.
PostgreSQL mechanism references (not runtime evidence):
[row-lock conflict matrix](https://www.postgresql.org/docs/17/explicit-locking.html#LOCKING-ROWS),
[fresh READ COMMITTED statement snapshots](https://www.postgresql.org/docs/17/transaction-iso.html#XACT-READ-COMMITTED).

Existing receipt with same canonical body returns200 original historical result,
even if assignment is now closed. Different kind/body/target =>409
ZS_OPERATION_BODY_CONFLICT. Fresh command returns201. GET returns200 historic
receipt,404 only no committed visible receipt, never proof of rollback. Refresh
current status separately; receipts never impersonate current state. Keyed
lookup/replay require current permissions; receipt belongs to actor only.

Risk: implementation must map deferred SQL/commit failures outside transaction,
coordinate shared JPA/JDBC manager, bound locks and prove two physical connections.
Official PostgreSQL READ COMMITTED and xact advisory-lock behavior inform this
proposal; application/PG probes remain NOT RUN. ZS-T48–T56.
HUMAN approves this small durable table/cost and exact-recovery façade.

## D08 — Explicit expansion and gated rollout

New proposal property zone-source.enabled / env ZONE_SOURCE_ENABLED defaults
false. ON requires source-identity.metadata-enabled=true, scoped-writer=false,
FARM_VIS_ENABLED=true for existing discovery, exact new catalog/ACL/guard check
and compatible source expansion. ON with missing/drifted schema fails closed;
OFF never queries/creates the new receipt table. All new endpoints return503
ZS_DISABLED after auth when OFF. Existing APIs retain their feature gates.

DDL remains validate/none, SQL init never. New SQL is explicit, never startup-
executed; no new JPA entity. Existing app has unrelated historical privacy/soil
DDL initializers, so do not claim full startup is read-only [S27–S29]. Keep legacy
UNIQUE(source,external_id), source-scoped index alone does not authorize switch.
SourceIdentityStartup refuses scoped writer in this image; do not weaken it.

Before ON, drain old source mutation writers and all metadata-OFF/old IoTLab
workers for affected mappings; retain single-active IoTLab poller because JVM
gate is not a distributed lease. Deploy all new compatible source-writer images,
prove OFF/ON/old-image expansion compatibility in disposable PostgreSQL and
then seek separate operator enablement. No live flag change follows C0 approval.
An old source mutator may still bypass the new MQTT ambiguity check and leave
unreceipted effects; concurrent mixed-version *mutation* is not approved.

Rollback: stop submissions, resolve in-flight operation uncertainty, turn new
flag OFF, preserve table/receipts/closed rows/readings/mapping progress. Do not
reopen assignments, re-enable polling, drop table/guards or restore old writer
automatically. New retired-close guard must be rehearsed with old image and its
current schema checks; expanded tables/compatible guard remain. If incompatible,
no enablement until a separately reviewed compatible image exists. No zero-loss,
availability, rollback safety or live acceptance claim. ZS-T57–T62.
HUMAN approves proposal only; application/local tests require next implementation
instruction and task worktree permission. Stitch/HUMAN visuals precede FE code.
