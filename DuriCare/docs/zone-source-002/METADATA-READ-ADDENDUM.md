# ZONE-SOURCE-002 narrow read addendum for HUMAN review

25 November 2026. Existing approved C0-v2 remains immutable. This proposal adds
no endpoint, write field, schema, privilege, provider request or runtime gate.

## Initial IoTLab binding

GET /api/admin/iotlab/mappings currently supplies id/raw streamId/stationId/zoneId/
sensorType/expectedSensorId/expectedUnit/enabled and pending/BLOCKED metadata,
but omits mapping.version, providerId and sourceStreamId. A client cannot obtain
the required exact expectedMappingVersion or distinguish bound/unbound reliably.

Proposed backward-compatible addition to the existing ADMIN-only MappingResponse:
`version` (existing JPA long optimistic version), `providerId` (nullable numeric
registry ID), `sourceStreamId` (nullable numeric registry ID). Keep legacy raw
`streamId` unchanged. Use returned mapping id/version/target identity to build
the existing ASSIGN body; never derive version from time/claim count or use zero
unless actually returned. No inventory response is activation/probe evidence.
Re-read after409, require explicit review rather than silent retry/reactivation.
These fields are only inventory; writer still revalidates under transaction locks.

## Exact closed assignment using existing approved APIs

No new field is required. ADMIN first reads existing stream detail:
`latestAssignmentVersion` is authoritative; currentAssignment=null with version>0
does not mean NONE. Fetch the approved source-assignments history for the selected
Zone/Sensor using its server cursor until the exact (streamId,version) row is
found; use that row's assignmentId and effectiveTo to choose CLOSED. Do not use
last item, maximum assignment ID, version-as-ID, a receipt from an older operation
or invent version0. If the selected Zone/Sensor history lacks that exact tuple,
do not submit: inspect the known historical target/legacy ADMIN diagnostic,
or flag HANDOFF_REVIEW_REQUIRED. Stream detail and history are LIVE_OPERATIONAL;
concurrent changes may still cause409 and must be re-read/reviewed.

Acceptance: actual ADMIN mapping inventory exposes current JPA version and null
binding before bind, then actual provider/source binding and advanced version;
OWNER/EXPERT cannot inspect it; zero calls to IoTLab. Initial bind entirely from
read responses succeeds, stale inventory version fails409 with no receipt/effects.
Closed lookup traverses multiple pages and identifies exact stream/version,
with unrelated rows both before and after it. Reopen uses exact CLOSED tokens;
old historical tokens or another target cannot silently reopen/handoff.

This addendum requires explicit HUMAN approval before application DTO changes.
Independent protocol/image tests may continue while that approval is pending.
