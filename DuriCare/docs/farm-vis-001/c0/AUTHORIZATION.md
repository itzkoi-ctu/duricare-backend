# Proposed authorization matrix

D06; PROPOSED, application tests NOT RUN. Authentication uses current enabled
account and OWNER-001 epoch. Both role checks AND resource scoping are mandatory;
no client-controlled farm override, system bypass or Supabase auth.uid policy.

| Operation | ADMIN | own OWNER | foreign OWNER | EXPERT | anonymous / disabled / stale OWNER JWT |
| --- | --- | --- | --- | --- | --- |
| GET layout (including absent layout) | 200 existing Farm | 200 own Farm | 403 | 403 | 401 |
| PUT layout | 200 valid request | 403 | 403 | 403 | 401 |
| GET exact operation receipt | 200 or 404 | 403 | 403 | 403 | 401 |
| New provider/stream list/detail | 200 or 404 | 403 | 403 | 403 | 401 |
| New routing contract | 200 | 403 | 403 | 403 | 401 |
| Existing own-Zone sources/readings | existing scoped result | existing scoped result | 403 known foreign | 403 | 401 |
| Existing registry/assignment/binding mutation | existing service/locks | 403 | 403 | 403 | 401 |
| Existing Farm CRUD | existing ADMIN | 403 | 403 | 403 | 401 |
| Existing Zone create/edit/delete | existing ADMIN; new enabled-mode code/farm guard | 403 | 403 | 403 | 401 |

Ordering: authentication → role → requested Farm scoping → gate/schema → resource
and payload validation. New Farm URLs check foreign OWNER denial before Farm
existence/schema detail. ADMIN missing Farm 404; own OWNER orphan Farm 404; malformed
path conversion 400 only after the applicable HTTP role layer. Disabled ADMIN also
gets 401, not permission 403. Domain ForbiddenException remains 403 for an enabled
authenticated forbidden caller; don't change OWNER-001 semantics to satisfy tests.

GET layout repository queries constrain `zone.farm_id=:authorizedFarm` in SQL.
OWNER never receives global registry/config, receipt actor history or moved-Zone
metadata. Stored layout references are rendered through a current-Farm join in the
same read snapshot. An omitted-reference COUNT cannot reveal its destination.

ADMIN controls every Farm but placement zoneId still MUST belong to Farm in URL.
Missing/foreign/mixed IDs 409 atomically, no foreign names or source fields in error.
No nested farmId or actorId accepted in a placement; unknown fields 400. Old source
mutation does not accept a caller farmId: resolve logical sensor→Zone→Farm and use
CurrentUserContext for both previous/new assignments. Global source inventory is
ADMIN-only; listing a stream is not authorization to expose its other-Farm data to OWNER.

Current assignment DTOs shown to OWNER come ONLY from their existing authorized
Zone sources endpoint. Expired assignments are history, not active control. A stream
previously assigned elsewhere does not grant OWNER global stream detail. No extra
provider/node secret or credential-ref fields are added to that endpoint.

Fixtures: two Farms, ADMIN A/B, current OWNER of each Farm, enabled EXPERT, disabled
ADMIN/OWNER and pre-lock/pre-unlock OWNER JWTs. For every new route test 401/403 and
direct-ID guessing. Test source metadata gate OFF versus authorization order without
leaking whether source expansion exists. Reuse OWNER-001 lock/unlock/session tests.
