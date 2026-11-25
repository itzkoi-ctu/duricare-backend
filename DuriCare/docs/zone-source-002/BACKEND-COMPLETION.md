# ZONE-SOURCE-002 backend completion — 25 November 2026

Continuation baseline: de95340c6cddc449cf9b5d2a2e5fde2d333b06c9, the
previously sealed46-file candidate now committed by HUMAN. Observed main
d24ba09232adc2b91b301d551d7f465adc25c8a0 merged that candidate. No rebase/pull.
Approved C0-v2 a426efbef55602d8420b1eb3dc60c2e001912426f13bc15fd5afd2f96689c885
and its eleven normative files remain unchanged. The separate three-field read
addendum was approved at SHA256
00d37528825faad5e1028032e4fe22134a9ca8036fd6b6ed015af6ecd0e83515.

## API completion

Existing ADMIN MappingResponse adds version, providerId, sourceStreamId, directly
from the actual JPA mapping. Raw streamId retains its provider meaning. No new
endpoint/schema/privilege. Nullable/unavailable version is not fabricated as0;
clients must refuse incomplete or unsafe numeric tokens. The same existing DTO
is used in mapping/status/write responses. Actual persisted inventory values
were exercised through security/PG tests and a full disposable Linux image.

Initial binding selects the exact disabled/unbound mapping and its read version,
then submits the existing ASSIGN contract. Disabled is not synonymous with
unbound. Polling reactivation remains explicitly false unless requested;
pending/BLOCKED data is not reset. Stale/mismatched mappings produce conflict.

For a closed stream, currentAssignment=null and latestAssignmentVersion>0 does
not mean NONE. Follow source-assignments pagination and find the exact selected
(streamId,version), then use that row's assignmentId and effectiveTo. Never use
the last item, version-as-ID or an old receipt as current-state authority. A
missing selected history row requires historical-target/handoff review, not an
invented zero. These live reads can still race; writes revalidate under locks.

## Log protection and tests

An actual duplicate command emitted Hibernate SQL diagnostics. A narrow
thread-local scope now suppresses only the two Hibernate JDBC diagnostic loggers
while executing a receipted source command. Exception classification is retained.
Nested scope restoration, unrelated loggers and other threads remain intact.
No global SQL log-level change, new dependency or runtime flag was introduced.
Actual PostgreSQL and the elevated disposable image verified409 without raw
metadata or SQL causes in that command's logs.

The final stable748-input cohorts have754 PASS,0 FAIL/ERROR/SKIP:297 focused
ZoneSource/FarmSetup and457 relevant source/MQTT/IoTLab/security/consumer
regressions. This includes43 new JUnit cases relative to the previous candidate.
Standalone PG assertions and image/HTTP protocols have separate denominators.
The historical broad suite1623 PASS/16 FAIL/14 SKIP and its same16 baseline
failures were NOT RUN again; the targeted cohort is not labeled a green broad run.

Covered additions include exact initial inventory/CLOSED reopen, new/legacy
admission races and positive controls, real HTTP IoTLab dispatch followed by
close, stale MQTT lookup barrier, unsigned multi-metric straddle, legacy fallback,
historical privacy, current-role/private receipt recovery, field/kind boundaries,
retired-parent closure, ACL/guard drift, registry-only recording and no arbitrary
Tree selection. Full named XML and raw trace/hash binding are in the external
completion report, not implied by this short note.

## Image, migration and rollback

Built immutable local old/current Linux images using cached Temurin17 with
network disabled during build. Runtime app/broker/PG fixtures use an owned
internal Docker network; no real provider/broker/Telegram/LLM service is used.
The actual rendered expansion and projection/legacy-unique/data checks are
recorded for the disposable schema only. No application/schema SQL changed in
this continuation, and no real migration was executed.

OFF without new receipts starts; ON with missing receipts refuses without repair;
the current expanded image ON starts. Two actual JVM/container HTTP replicas
serialize same actor+UUID correctly, including different-body conflict. Actual
HTTP inventory → initial bind → disable → exact CLOSED lookup → reopen passes.
Image OFF/old-image rollback preserves nonempty rows, assignments, receipts,
pending/checkpoint and BLOCKED state. No SQL undo, unclose or history deletion.

The image fixture uses the approved owner-compatibility boundary: old startup
privacy initializers require table ownership. Limited-role source-module tests
pass, but full limited-role application startup is not claimed. All bootstrap
corrections/failed attempts are preserved. Canonical Hikari CLI property names
were required in rehearsal; ambiguous underscore aliases caused early pool
binding failure. Actual deployment configuration must be inventoried separately.

Statement pooling remains explicitly unsupported by unchanged D07. Supported
local transaction fault cases pass; actual PgBouncer/hosted pooling was NOT RUN.
The old keyless image was shown to bypass new channel admission. Operational
enablement must refuse old/unknown writers until drained/compatible and inventory
at most one IoTLab poller. Local rehearsal configured zero pollers; it does not
approve a production inventory or silently activate one.

## Release status

HUMAN selected backend completion first, UI acceptance separately. The composite
matrix retains UI portions of T26/T62 as NOT RUN rather than inventing desktop/
mobile/design/runtime evidence. FE worktree/candidate is untouched. No frontend
layout, MQTT protocol, firmware/credentials, CI/Compose, deployed env or canonical
shared documentation changed.

Keep ZONE_SOURCE_ENABLED=false and scoped writer false on real environments.
There are no new environment flags. Real role/schema/Data API/fleet/pooler
inventory, exact migration/config/operator approval and FE UI01–15 remain release
gates. Original41 staged entries and task index0 must remain intact. No stage,
commit, push, merge, PR or deploy is authorized by these local results.
