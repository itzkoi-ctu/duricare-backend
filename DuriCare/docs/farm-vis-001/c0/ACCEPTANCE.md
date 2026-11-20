# FARM-VIS-001 proposed acceptance matrix

Status: all application/unit/HTTP/PostgreSQL rows below **NOT RUN** at C0.
IDs are stable FV-T01–FV-T64; C0-v2 revises FV-T19 for the HUMAN-directed D02
remediation and adds FV-T19a–FV-T19f. Base IDs remain; suffixes extend coverage.
All new FARM-VIS version values below mean canonical decimal JSON strings.
Mocked providers/brokers/LLM/notifications; disposable PostgreSQL only. Two-connection
means genuinely concurrent database transactions, not sequential mock invocations.
Use finite waits, barriers, assertions on durable head/receipt/source rows and final
rollback/connection release. A skip is reported SKIP with reason, not a passed DB test.
Large-version fixtures are synthetic boundary states, not proof of billions of saves.
In disposable tests only, construct a matching head/receipt pair before installing
mutation guards, then install and verify the complete guards/catalog before the
tested action. Do not ship a bypass, relaxation, session GUC or fixture seeder in
runtime/migration APIs. Report fixture setup separately from guarded save assertions.

| ID | Decision | Suggested named test | Fixture / action | Required result | C0 state |
| --- | --- | --- | --- | --- | --- |
| FV-T01 | D01 | `neverSavedRead` | Farm with 2 Zones, no FV row | 200 exists=false/version 0, both unplaced; table/row hashes unchanged | NOT RUN |
| FV-T02 | D01 | `savedEmpty` | Empty items PUT then GET | exists=true/version 1, current Zones unplaced; one receipt | NOT RUN |
| FV-T03 | D01 | `geometryRoundTrip` | 2 Zones, integer grid positions | Exact numeric geometry/IDs/layers on readback | NOT RUN |
| FV-T04 | D01 | `geometryBounds` | x/y negative or sum exceeds10000; width/height0 | 400, no head/receipt change | NOT RUN |
| FV-T05 | D01 | `nonFiniteAndPrecision` | NaN/Infinity/null/string/fraction coordinates | 400, no rounding, bounded parse | NOT RUN |
| FV-T06 | D01 | `duplicateZone` | Repeated numeric zoneId in items | 400 FV_ZONE_DUPLICATE, atomic | NOT RUN |
| FV-T07 | D02 | `unknownZone` | ID absent from DB | 409 FV_ZONE_NOT_FOUND, no write | NOT RUN |
| FV-T08 | D06 | `mixedFarmBody` | One own and one foreign Zone ID | 409 FV_ZONE_OUTSIDE_FARM, no foreign metadata or partial write | NOT RUN |
| FV-T09 | D01 | `farmCapacity` | Farm 201 Zones or 201 items | 422 Farm overflow /400 request items, never partial diagram | NOT RUN |
| FV-T10 | D01 | `requestBytes` | UTF-8 body 65537 bytes, compressed input | 413 /415 before materialization; boundary 65536 obeyed | NOT RUN |
| FV-T11 | D02 | `twoAdminsFirstSave` | Two PG connections, expectedVersion0 | Exactly one version 1 receipt; other 409; no duplicate head | NOT RUN |
| FV-T12 | D02 | `twoAdminsUpdate` | Same existing version across 2 connections | One new version, other 409; items never interleaved | NOT RUN |
| FV-T13 | D02 | `sameOperationRetry` | Same actor/key/canonical body, reordered JSON | Original 200 receipt unchanged, no version/time/cap increment | NOT RUN |
| FV-T14 | D02 | `keyContentReuse` | Same operation UUID changed geometry/version/catalog | 409 FV_OPERATION_REUSED; previous receipt intact | NOT RUN |
| FV-T15 | D02 | `keyActorReuse` | Second ADMIN reuses another actor UUID/body | 409, does not inherit actor authority or new receipt | NOT RUN |
| FV-T16 | D02 | `timeoutAfterCommit` | Response dropped after DB commit | Exact GET operation proves request hash/version/items; later head may differ | NOT RUN |
| FV-T17 | D02 | `timeoutBeforeCommit` | Original tx paused, GET receipt 404 | 404 not failure proof; same PUT serializes/replays; no new ID | NOT RUN |
| FV-T18 | D02 | `atomicRollback` | Inject receipt insert or deferred consistency failure | Head/receipt rollback together; original rows unchanged | NOT RUN |
| FV-T19 | D02 | `savesBeyondFormerCap` | Version "999"→"1000"→"1001", replay earlier operations | Both new saves succeed, old receipts retained; replay changes no version/time/row count | NOT RUN |
| FV-T19a | D02 | `largeVersionWireRoundTrip` | Seed consistent head/receipt fixture, save "9007199254740992"→"9007199254740993" | Exact JSON strings and canonical request hash survive parser/DB/DTO/FE handoff; no Number rounding | NOT RUN |
| FV-T19b | D02 | `strictVersionStrings` | JSON number, "00", "01", signs, whitespace, fractional/exponent text, Unicode digits, null/boolean, 20-digit or >BIGINT_MAX text | 400 FV_VERSION_INVALID, no coercion/write/receipt; valid "0"/"1"/max boundary accepted as input tokens | NOT RUN |
| FV-T19c | D02 | `bigintExhaustion` | Consistent fixture at max-1, new save reaches "9223372036854775807", next new op and old replay | Last save succeeds; new op 409 FV_VERSION_EXHAUSTED before arithmetic/write, old exact replay still succeeds; no reset/wrap/prune | NOT RUN |
| FV-T19d | D02 | `concurrentBeyondFormerCap` | Two real PG connections with distinct UUIDs both expect "1000" | One successor "1001", other 409 version conflict, atomic head/receipt pair | NOT RUN |
| FV-T19e | D02 | `historyNeverEvictedOnSave` | Seed consistent history including early receipt; append beyond former cap | Early receipt bytes/hash/version retained/readable/replayable; no deletion/TTL/archival/reset | NOT RUN |
| FV-T19f | D02 | `storageFailureRetainsHistory` | Inject storage/receipt-write failure, then exact operation readback | Atomic rollback or verified committed receipt; no pruning/false success/new UUID; preserved prior history | NOT RUN |
| FV-T20 | D03 | `zoneCreatedDuringEdit` | Old CRUD adds Zone after catalog read | New Zone unplaced; old catalog save 409; no invented position | NOT RUN |
| FV-T21 | D03 | `zoneDeletedDuringEdit` | Old CRUD successful delete, stale saved reference | GET omits/counts reference without DB repair; stale save 409 | NOT RUN |
| FV-T22 | D03 | `zoneMovedByOldWriter` | Unreferenced eligible Zone transferred by baseline writer | GET scopes current membership; no leaked foreign ID/name; stale catalog 409 | NOT RUN |
| FV-T23 | D02 | `crudLocksBothOrders` | Connections create/delete/transfer versus locked layout save | Serializable ordering or bounded 503 rollback, no committed invalid inclusion | NOT RUN |
| FV-T24 | D03 | `metadataEdit` | Name/area/soil/variety update same Farm/code | Coordinates/version unchanged; Tree/Sensor IDs/history/growthStage preserved | NOT RUN |
| FV-T25 | D03 | `createDefaults` | Existing Zone create null plantingDate | Same server-date default, representative Tree+3 Sensors, unplaced | NOT RUN |
| FV-T26 | D03 | `updateDateNull` | Existing metadata update plantingDate=null | Keeps existing representative date; no accidental clear | NOT RUN |
| FV-T27 | D03 | `legacyAreaUnit` | Historical Double areas with unknown unit | Numbers unchanged, areaUnit=null, never ha/m² guessed | NOT RUN |
| FV-T28 | D05 | `enabledCodeRename` | ADMIN changes code or Farm while FV ON | 409 coordination error before writes; same-code/farm metadata allowed | NOT RUN |
| FV-T29 | D05 | `disabledLegacyCrud` | FV OFF baseline Zone update/delete fixtures | Historical behavior/guards preserved; no FV table access | NOT RUN |
| FV-T30 | D06 | `ownerOwnRead` | Current OWNER farm 1 GET farm 1 layout | 200, SQL restricted own Farm; no global provider data | NOT RUN |
| FV-T31 | D06 | `ownerForeignRead` | OWNER farm 1 target farm 2, known and guessed IDs | 403 before existence/gate/schema data | NOT RUN |
| FV-T32 | D06 | `ownerMutations` | OWNER PUT layout and new registry/receipt routes | 403 across every ADMIN route, no writes | NOT RUN |
| FV-T33 | D06 | `expertDenied` | Enabled EXPERT direct IDs/new routes | 403, no farm operation granted by expert verification | NOT RUN |
| FV-T34 | D06 | `anonymousDisabled` | No JWT, disabled ADMIN and OWNER | 401 all protected routes; no rejected JWT echoed | NOT RUN |
| FV-T35 | D06 | `staleOwnerEpoch` | Lock/unlock OWNER, pre-lock/pre-unlock tokens | Remain 401 per OWNER-001; fresh authorized token only | NOT RUN |
| FV-T36 | D06 | `urlBodyMismatch` | Nested farmId/actorId or mixed payload | Unknown fields 400; valid foreign IDs 409; all atomic | NOT RUN |
| FV-T37 | D04 | `providerPagination` | Multiple providers, afterId/limit/filter/retired | Deterministic live keyset, limit1..100, no configRef/credentials | NOT RUN |
| FV-T38 | D04 | `streamPagination` | Independent namespaces, nodes and retired parents; node retirement racing assignment | Bounded joins/filter/detail; no N+1; retired node rechecked and rejected 409; registry-only status honest | NOT RUN |
| FV-T39 | D04 | `closedAssignmentVersion` | Stream last version 7 closed | latestAssignmentVersion7,current=null; no guessed0 | NOT RUN |
| FV-T40 | D04 | `sourceOwnerScope` | OWNER own/foreign zone sources and global selector | Own scoped existing DTO; foreign/global 403; no credentialBindingRef | NOT RUN |
| FV-T41 | D05 | `staleAssignmentVersion` | Selected route changes before POST | Existing SOURCE_ASSIGNMENT_VERSION 409, no replacement | NOT RUN |
| FV-T42 | D05 | `wrongSensorTypeUnit` | Stream mismatches logical Sensor type/unit | SOURCE_TARGET_MISMATCH /SOURCE_UNIT_MISMATCH; no new Sensor | NOT RUN |
| FV-T43 | D05 | `concurrentStreamAssign` | 2 connections same stream/currentVersion | One effective successor only, loser 409; history immutable | NOT RUN |
| FV-T44 | D05 | `disabledMapping` | Reassign with reactivatePolling omitted/false | Disabled remains disabled, checkpoint/pending/BLOCKED retained | NOT RUN |
| FV-T45 | D05 | `explicitReactivation` | Explicit true on IoTLab versus MQTT | Existing IoTLab enable only explicit; MQTT transport rejection | NOT RUN |
| FV-T46 | D05 | `defaultCustomTopic` | durian/+/sensors; orchard/+/metrics; exact-Zone filter | Validator/subscription/discovery agree; exact topic/payload match | NOT RUN |
| FV-T47 | D05 | `unsupportedTopic` | Namespace+/#, >3 levels or wildcard kind | Existing MQTT_ROUTING_CONTRACT_UNSUPPORTED before connecting | NOT RUN |
| FV-T48 | D05 | `caseSensitiveZone` | ZoneA vs zonea plus whitespace variants | No trim/folding; mismatched routes rejected | NOT RUN |
| FV-T49 | D05 | `historicalReassignment` | Old and new Sensor destinations with saved readings | IDs/times/values/provenance preserved; source history scoped | NOT RUN |
| FV-T50 | D05 | `staleWorker` | Old assignment/mapping acquisition after reassignment | Existing stream/mapping fence rejects stale write; no checkpoint advance | NOT RUN |
| FV-T51 | D05 | `legacyNullMetadata` | MQTT no matching assignment + historical null provenance | Legacy unsigned acquisition still allowed; no fabricated physical identity | NOT RUN |
| FV-T52 | D05 | `sharedConsumers` | Mixed-source latest/history/hourly/consecutive HARD/AI | Existing SHARED_V1/recovery/grounding semantics unchanged; no real side effects | NOT RUN |
| FV-T53 | D07 | `offBeforeExpansion` | New image with baseline DB fixture and FV OFF | Startup compatible; no FV catalog/write/DDL request | NOT RUN |
| FV-T54 | D07 | `offAfterExpansion` | New image expanded fixture FV OFF | No FV automatic changes; feature 503 after auth | NOT RUN |
| FV-T55 | D07 | `onMissingMalformed` | FV ON missing table/constraint/trigger/function/ACL | Deterministic startup not-ready; no false readiness | NOT RUN |
| FV-T56 | D07 | `onExpandedSourceOff` | FV ON exact expansion source metadata OFF | Layout works; discovery 503; no implicit metadata activation | NOT RUN |
| FV-T57 | D07 | `automaticDdlRejected` | Hibernate update/create and SQL init always actions | Early refusal before any FV DDL; verify ordering | NOT RUN |
| FV-T58 | D07 | `oldImageExpanded` | Baseline classpath/app slices + expansion + saved layout | Existing CRUD/consumers compatible; FV ignored/retained; no deploy | NOT RUN |
| FV-T59 | D07 | `catalogDrift` | LF body/canonical constraint/index/trigger/privacy drift | Readiness refuses semantic drift; no repair at startup | NOT RUN |
| FV-T60 | D07 | `migrationPreservation` | Synthetic historical tables+rows before/after expansion | IDs/values/timestamps/legacy unique unchanged; new guards only FV | NOT RUN |
| FV-T61 | D07 | `receiptGuards` | Direct SQL altered receipt/head-reset/forged bypass | Reject; deferred consistency enforced; ordinary Farm-delete semantics tested | NOT RUN |
| FV-T62 | D07 | `privacy` | PUBLIC/anon/authenticated table/column/function grants/inheritance | New backend-only surface inaccessible; readiness rejects exposed fixture | NOT RUN |
| FV-T63 | D08 | `broadRegression` | Safe offline suite incl OWNER-001/IOT-003/IOT-004/consumers | Named PASS/FAIL/ERROR/SKIP; overlapping runs not summed; no real services | NOT RUN |
| FV-T64 | D08 | `sourceSealAndHandoff` | Actual final code/SQL/tests/docs/input hashes and FE map | Full patch includes untracked; reconstruction/hash/diffcheck/protection PASS; remaining live/UI gates explicit | NOT RUN |

Regression subset selection must inspect actual test prerequisites before Maven:
do not start DuriCareApplicationTests with real env. Existing source metadata
readiness, independent provider station-ID restriction, cross-Farm provenance and
source uniqueness tests remain relevant. No SOURCE_SCOPED_WRITER activation.
Separate Java pure tests, JDBC/PostgreSQL, HTTP auth/slices and broad offline runs;
report actual XML case counts and rejected/excluded/live cases by name.
