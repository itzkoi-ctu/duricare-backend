# MQTT-SOIL-001 acceptance matrix — proposed protocols

All **100 protocols MS01–MS100 are NOT RUN** at C0. No Java/PostgreSQL/browser/broker/simulator/model test was executed.
Fixture parsing/hash/wiring/document checks are reported separately and are not results for these protocols.
Each row inherits an isolated disposable/stub environment after implementation authority; no live target assumed.
Where two connections are required, capture connection IDs, barriers, transaction order, errors and postcommit rows.
No total can be claimed PASS merely from a source read. A protocol's subcases must all pass to close it.

| ID | Decision | Preconditions | Input / action | Expected status, data and side effects | Layer / required evidence | Actual |
| --- | --- | --- | --- | --- | --- | --- |
| MS01 | D01 | Baseline three Sensors,small old payload | Deliver FX01 once | Same three values/time semantics;no chemistry/auto resources | JUnit+isolated app:DTO and DB rows | NOT RUN |
| MS02 | D01 D02 | All eight canonical routes open | Deliver FX02 | Eight actual metrics,identity1 assigned paths,synthetic labels | JUnit+PG:raw input and eight row projections | NOT RUN |
| MS03 | D02 | Five canonical routes | Deliver each FX03–07 individually | One zero row each;no inferred other metrics | JUnit+PG:five zero rows | NOT RUN |
| MS04 | D01 D02 | Known Zone and no chemistry keys | Deliver missing fields then FX08 | No chemistry rows;no default zero | JUnit+PG:before/after row counts | NOT RUN |
| MS05 | D02 | Valid old and new routes | FX09 numeric-string pH + valid temperature/EC | pH refused;two valid readings saved | JUnit+PG:refusal code and rows | NOT RUN |
| MS06 | D02 | Canonical fixture | FX10 boolean/object/array values | All affected metrics refused;no coerced values | JUnit:typed outcomes | NOT RUN |
| MS07 | D02 | Before business query | FX11 and FX35 NaN/Infinity | Whole message invalid JSON;zero queries/writes | JUnit:repository interaction probe | NOT RUN |
| MS08 | D02 | Canonical N route | FX12 1e309 | MS_VALUE_INVALID,not Infinity persisted | JUnit+PG:finite-value assertion | NOT RUN |
| MS09 | D02 | Canonical N route | FX13 nonzero underflow | MS_VALUE_INVALID;no false zero | JUnit:token/Double comparison | NOT RUN |
| MS10 | D02 | Old+new fixture routes | FX14 missing soil_units | OLD saved;NEW refused unit | JUnit+PG:partial outcome | NOT RUN |
| MS11 | D02 | Canonical chemistry route | FX15–19 alternate EC units/ppm | No conversion;unit mismatch per metric | JUnit+PG:zero affected rows | NOT RUN |
| MS12 | D02 D06 | Policy defaults pinned | FX20 pH15 and FX21 negative N | Actual values saved;SENSOR_ERROR/technical policy,no fertilizer alert | JUnit+PG:rows and HardAlert output | NOT RUN |
| MS13 | D02 | Canonical N route | Send ±1e9 then FX22 | Bounds accepted;larger refused,not clamped | JUnit:boundary vectors | NOT RUN |
| MS14 | D02 | No prior SQL | FX23 and FX24 duplicate keys | Whole message rejected;zero SQL | JUnit:strict duplicate parser spy | NOT RUN |
| MS15 | D02 | No prior SQL | FX25 malformed/trailing JSON/root array | Whole message rejected;no resources/alerts | JUnit:parser failures | NOT RUN |
| MS16 | D02 | No prior SQL | FX32 raw >16384bytes | Rejected before parse/business query | JUnit:raw-byte-cap spy | NOT RUN |
| MS17 | D02 | 16KiB exact envelope available | Send 16384-byte valid body then16385;depth8/9 | Exactcap accepted if tokens valid;oversize/deep refused | JUnit:byte vs character boundary | NOT RUN |
| MS18 | D02 | No business SQL | Invalid UTF8,FX33,FX34;string1024/1025;number128/129 | Envelope limit rejection correctly scoped;no lossy decoding | JUnit:raw-byte/token fixtures | NOT RUN |
| MS19 | D01 D02 D05 | Configured OLD route and stream basis | FX26 unknown/simulated=false | Old accepted;basis from ADMIN stream,no spoof | JUnit+PG:stored basis | NOT RUN |
| MS20 | D02 | OLD invalid typed field and valid NEW | temperature object +soil_ph7 | Legacy conversion rejects whole message as pinned baseline | JUnit:zero writes | NOT RUN |
| MS21 | D01 D08 | Pinned old image in disconnected fixture | FX29 extended firmware payload | Only three OLD processed;chemistry ignored,not eight-metric success | Isolated old JAR:parser and DB projections | NOT RUN |
| MS22 | D02 | OLD and two NEW valid | FX36 wrong soil_units type | OLD temperature saved;all NEW refused | JUnit+PG:row counts | NOT RUN |
| MS23 | D02 | N route and integer zero tokens | 0,-0,0.0 and missing/null | Three zeros on separate deliveries;missing/null no row | JUnit+PG:value assertions | NOT RUN |
| MS24 | D03 | ADMIN current epoch,Zone exists,no N Sensor | PUT N/mgkg +reason | 201 one Sensor;zero mapping/reading/Zone auto creation | MockMvc+PG:HTTP and inventory | NOT RUN |
| MS25 | D03 | Sensor from MS24 | Repeat PUT same type/unit then GET Sensors | 200 same ID,created=false;no resource mutation | MockMvc+PG:ID/catalog | NOT RUN |
| MS26 | D03 | Existing Sensor unitmS/cm | PUT EC/µS/cm with zero then nonzero history | 409 both;unit/history unchanged | MockMvc+PG:immutable bytes | NOT RUN |
| MS27 | D03 | Two ADMIN connections,Sensor absent | Barrier two PUT sameZone/type | One201,one200,same ID;unique authority | PG:two-connection timeline/rows | NOT RUN |
| MS28 | D03 | IoTLab create-if-missing vs PUT,absentSensor | Barrier both creators same type/canonicalunit | One Sensor,both use actual ID;no fake mapping | PG+API:connections and mappings | NOT RUN |
| MS29 | D03 | Competing IoTLab unit vs PUT | Create sameZone/type differentunit | Winner retained;loser409;no reinterpretation | PG+API:unit and rollback | NOT RUN |
| MS30 | D03 | Zone missing | PUT canonical N to unknown Zone | 404 MS_ZONE_NOT_FOUND;zero Sensor/mapping/audit success | MockMvc+PG:counts | NOT RUN |
| MS31 | D03 | Four auth fixtures | Anonymous/OWNER/EXPERT/disabled ADMIN PUT | 401/403 as existing auth;zero mutations | MockMvc+PG:negative identities | NOT RUN |
| MS32 | D03 D06 | OWNER FarmA and FarmB | Read own then foreign Sensor/Soil Profile/history | Own allowed,current farm scope;foreign403;no leak | API+PG:scoped rows/redacted errors | NOT RUN |
| MS33 | D03 | ADMIN epoch invalidated before commit | Race account disable or epoch bump with PUT | No authorized stale commit;global auth behavior preserved | PG+auth:two transactions | NOT RUN |
| MS34 | D03 | Synthetic duplicateSensor schema fixture | GET/PUT with two sameZone/type rows | 503 MS_SENSOR_CATALOG_INVALID;no pick/repair | Disposable altered-schema fixture:inventory and response | NOT RUN |
| MS35 | D03 | PUT commit but response dropped | GET exact Zone/type then retry same PUT | Recover same actual SensorID;no second row | API failure-injection:receipts/row counts | NOT RUN |
| MS36 | D03 | Held provisioning advisory/DB unavailable | Timeout before creation then GET | 503 retryable;no claimed success;safe retry after release | PG:lock timeout and fresh transaction | NOT RUN |
| MS37 | D04 | Canonical Sensor+active legacyMQTT provider | Register five separate streams then assign | Discovery/source-status/runtime agree;five distinct IDs | API+PG:source inventory | NOT RUN |
| MS38 | D04 | Default filter/topic Zone vs payload mismatch | FX30 +wrong namespace and # wildcard | Whole runtime rejection;unsupported filterstartup failure | JUnit+isolated startup:reason codes | NOT RUN |
| MS39 | D04 | Custom farm/+/data then exactZonefilter | FX31 +exact-zone mismatch | Exact matching works;unsupported patterns denied | JUnit+API:contract and topic matrix | NOT RUN |
| MS40 | D04 | MQTTnode stream or different configRef | Discover/assign attempt new chemistry | REGISTRY_ONLY;no runtime routing or fake authentication | API+PG:eligibility denial | NOT RUN |
| MS41 | D04 D05 | NEW Sensor but missing/closed assignment | Deliver chemistry | No row,MS_ROUTE_MISSING,no legacy fallback | PG:identity0/1 before/after | NOT RUN |
| MS42 | D04 | Provider then stream retired | Deliver with old snapshot;race retire while writer waits | No post-retire acquisition;no stale provider DTO trust | PG:lock barriers and rows | NOT RUN |
| MS43 | D04 | Corrupt duplicate channel fixture | Deliver with two routes same(topic,Sensor) | No arbitrary first route or legacy fallback | PG fixture+JUnit:safe ambiguity code | NOT RUN |
| MS44 | D04 | Two new streams same(topic,Sensor) | Two ADMIN assign concurrently | One succeeds,other409;one OPEN route | PG+API:ordered locks and commits | NOT RUN |
| MS45 | D04 | One new receipt path vs legacy assign endpoint | Barrier same channel two streams | Same exclusion;one OPEN route | PG+API:new–legacy timeline | NOT RUN |
| MS46 | D04 | SameSensor two topics and boundIoTLab canonical | Assign each and deliver | All legitimate routes allowed;no source priority introduced | PG+API:three routes and IDs | NOT RUN |
| MS47 | D04 | Close owns stream first | Hold close;queue ingestion;commit close | Writer rereads/refuses;no closed assignment row | PG:trigger SQLSTATE and target proof | NOT RUN |
| MS48 | D04 | Writer owns stream first | Commit writer then allow close | One valid old-assignment row;history retained | PG:commit order and row provenance | NOT RUN |
| MS49 | D04 | Replace to different target while writer waits | Commit replacement;release ingestion barrier | No stale target or automatic retarget/retry | PG:row Sensor/assignment/time assertions | NOT RUN |
| MS50 | D04 D03 | Two crossed replacements/provision/config | Acquire sorted IDs under concurrent commands | No lock-order cycle;conflict/timeout safe,no half replacement | PG:locks/timeouts/rollback snapshot | NOT RUN |
| MS51 | D04 | Wrong SensorType/target/unit/externalID forroute | Attempt assign then forged stale runtime DTO | Refused;no values mapped by externalID alone | API+PG:negative bindings | NOT RUN |
| MS52 | D04 | Two streams target same Sensor,typeunit valid | Competing legacy/new operations across providers | One same-topic admission;differenttopic allowed | PG:cross-provider exclusion | NOT RUN |
| MS53 | D02 D04 | Valid three OLD followedby NEW | Inject DB failure on metric2 | Metric1 committed;metric2 rolled back;remaining not attempted | PG failure injection:ordered invocation trace | NOT RUN |
| MS54 | D02 | Seven valid metrics and oneNEW type error | Deliver mixed valid +invalid field | Only invalidNEW skipped;validOLD+NEW continue | JUnit+PG:permetric outcomes | NOT RUN |
| MS55 | D02 | Partial committed message from MS53 | Redeliver same bytes | Earlier committed metrics may duplicate;no exactly-once claim | PG:receipt UUIDs/counts | NOT RUN |
| MS56 | D05 | Retained extended delivery | FX27 +subscribe/reconnect retained flag | NEW refused;OLD follows baseline path | Paho callback fixture:retained flag+DB | NOT RUN |
| MS57 | D05 | DUP true/QoSredelivery stable route | FX28 twice incl DUPflag | Distinct receipts/rows permitted;no UUID event dedup | Paho callback fixture+PG | NOT RUN |
| MS58 | D05 | Disconnected client reconnect non-retained duplicates | Deliver identical payload again | Accepted according to current route;server time honest | Callback fixture+Clock+PG | NOT RUN |
| MS59 | D05 | Old bytes then new assignment | Replay old bytes without retained flag | May save to new valid route;not called recent physicalmeasurement | PG+DTO:timeBasis and disclaimer | NOT RUN |
| MS60 | D02 | Reading commit succeeds,hardalert throws | Deliver multimetric fixture | Committed row retained;remaining aborted;safe callback | JUnit+PG:postcommit exception | NOT RUN |
| MS61 | D04 D05 | All prerequisite flags matrix | Toggle metadata/source/visual/new separately in fixture | Required behavior table;NEW neveridentity0;OLD baseline | JUnit+PG:all flag combinations and row provenance | NOT RUN |
| MS62 | D04 D08 | Scopedwritertrue vs false/legacyunique removed | Start newfeature ON | Reject unsupported scoped/missinglegacy constraint;noactivation | Isolated startup+PG:catalog check | NOT RUN |
| MS63 | D05 | Canonical OLD/NEW matched route | Deliver uptime timestamp then wrongclocktimestamp | Server processingtime only;receiptUUID;exactassignment/sourceunit | Clock+PG:timestamp lineage | NOT RUN |
| MS64 | D06 | Fresh/stale/future/implausible chemistry fixture | Read SoilProfile/latest/overview | NO_TARGET/NO_SIGNAL/SENSOR_ERROR per existing policy | JUnit+API:policy projection golden | NOT RUN |
| MS65 | D06 | Multiple allowedsources includingIoTLab | Query latest/history/7daystats | Same source-inclusive count/min/max/mean andordering | PG+API:recomputed selected rows | NOT RUN |
| MS66 | D04 D06 | Existing readings null/mixed observedunit | Assign new chemistry MQTT | 409 MS_UNIT_HISTORY_UNVERIFIED;history unchanged | PG+API:all-history gate and zero mutations | NOT RUN |
| MS67 | D05 D07 | Syntheticstream ADMindeclared;publisher simulated=false | Deliver/read | Reading basisSYNTHETIC_TEST from stream;no name/payload inference | PG+API:immutable snapshot | NOT RUN |
| MS68 | D05 | Legacy historicalrow/stream UNSPECIFIED | Applyexpansion thenreadhistory | StillUNSPECIFIED;no backfill or false real badge | PG:pre/post row JSON | NOT RUN |
| MS69 | D06 | Synthetic +unknown +unverifiedrows in7days | Readstats with latest nonsynthetic | SorteddataBases,containsSynthetictrue;counts/mean unchanged | PG+API:all-counted-row aggregate | NOT RUN |
| MS70 | D05 | AttemptUPDATEstreambasis/readingbasis/Sensorunit | Direct disposable DML under permitted fixture role | Guards reject;old rows/catalogs preserved | PG:actual trigger execution | NOT RUN |
| MS71 | D06 D07 | Syntheticchemistry eligibletoolcontext | Invoke existing SoilProfileTool offline fake model | Correctvalues/basis;no realmeasurement/nutrientprescription claim | JUnit+stubchat:saved tool evidence | NOT RUN |
| MS72 | D06 | Unauth/foreignToolContext plusownedcontext | Calltool/history/overview | Scope enforced;no extra registry/model dispatch | JUnit+MockMvc:auth andtool budget | NOT RUN |
| MS73 | D01 D08 | Pinned oldimage+extendedpayload | Rollbackfixture after stopchemistry intent | Oldthree preserved,newchemignored;not successful8metricrollout | Isolated image+PG:before/after counters | NOT RUN |
| MS74 | D08 | Base schema,newflagOFF | Startnewimage with all externalcalls disabled | Starts without queryingnewcolumns orDDL | Subprocess+PG DDL audit | NOT RUN |
| MS75 | D08 | Base schema,newflagON | Startnewimage | Fails beforeMQTTconnect withMS_SCHEMA_NOT_READY;zeroDDL/calls | Subprocess+stubbudget | NOT RUN |
| MS76 | D08 | Expanded schema,newflagOFF | Startreadexistinghistory/writeoldmetrics | CompatibleUNSPECIFIEDdefaults;no newchem writes | Subprocess+PG | NOT RUN |
| MS77 | D08 | Expanded schema,validprereqsON | Startnewimage isolatedtransport | Readiness pass;newflag defaultfalse in freshconfig | Subprocess:effectiveconfig sanitized | NOT RUN |
| MS78 | D03 | IoTLabmappingfailafterSensorcreation | CreateabsentSensor thenforcevalidatingmappingfailure | Same callertransactionrollback,noorphanSensor/mapping | PG:savepoint/commit transcript | NOT RUN |
| MS79 | D04 | WrongIoTLabmappingexpectedunit vsactiveMQTT | Attemptmappingchange concurrently withassignment | Canonicalwinner or409;no mixedunit stored | PG:Sensor locks/revalidation | NOT RUN |
| MS80 | D04 | UnboundIoTLablegacywrite vsnewMQTTassignment | Overlap writerSensorSHARE/admissionNOKEYUPDATE | Writerbeforeadmissionblocksunknownhistory;afteradmissionunboundrefused | PG:bothorders;no falsecheckpoint | NOT RUN |
| MS81 | D08 | Wrongcatalogbody/constraint variant | Run readiness andexplicit migrationprecheck | Failclosed;noDDL orbodyhash overwrite | PG disposable:catalogdeliberate drift | NOT RUN |
| MS82 | D08 | Owner/runtime/browserroles inventoried | Try authorizedreads/inserts andunauthorizedDDL/delete | No newgrants/role/RLSbypass;currenttarget limitations explicit | PG roles:privilege matrix | NOT RUN |
| MS83 | D08 | Holdtablelock duringdisposable expansion | Run successorwith2slock/30sstatement budget | Rollbackwholemigration;oldrows/constraintsunchanged | PG:timeout+pre/postcatalog | NOT RUN |
| MS84 | D08 | Expandedfixture withhistoricalreceipts | Rollbackimage thenreplayoldZSrequest | Bytes/hashes/semantics preserved or explicitblockedimagegate;no cataloghotfix | Image+PG:receipt bytecomparison | NOT RUN |
| MS85 | D06 | MissingchemistrySensor/route/reading | Open source/status/profile views | Distinct empty states,no false0;no extraautoprovision | FE fakeAPI+API fixture:screens/DOM | NOT RUN |
| MS86 | D06 | Mixedbasis/unitunverifiedstats | Read dashboard/history/SoilProfile | Existing stats preserved withwarnings;no false sourceverifiedlabel | FE+API:DTO binding assertions | NOT RUN |
| MS87 | D06 | ValidimplausiblepH/N sample | Run HardAlerttechnicalpolicy offline | SENSOR_FAULT only as existingpolicy,no nutrientdeficiency alert/LLMcall | JUnit+PG:dedup/alert effects | NOT RUN |
| MS88 | D06 D07 | All8 Wokwistreams synthetic | Render latest/history/chat saved evidence | Synthetic on8metrics;oldAPI missingfield unknown;no physicalaccuracyclaim | FE fakeAPI+JUnit:label/snapshot | NOT RUN |
| MS89 | D07 | Pinned diagram boardandpots | Compile no-brokerfirmware;min/mid/max eachpot | Correctpins12bitmapping/units;no realNPKsensorclaim | Wokwi offline capture:serialraw/mapped | NOT RUN |
| MS90 | D06 | ADMINFarmA context;switchZone/back/reload | Open form/changeZone/delayoldresponse | Never apply/assign to wrongactualfarmID;OWNERwritehidden/denied | FE browser+API:race andscope | NOT RUN |
| MS91 | D07 | OutputJSON1024buffer andclientbuffer | Serializefullpayload/topiclength,boundary/failure | No truncation;explicitpublishfailure;credentialsabsent | Firmware unit/serial fixture | NOT RUN |
| MS92 | D07 | TEST-WOKWI-SOIL config vszoneA | Preflight actualtopic/stream/assignment | Only isolatedtestZone targets;no hiddenprovider/broker activation | Local fixture:targetmanifest | NOT RUN |
| MS93 | D06 D07 | Mobile375/desktop1440,light/dark | Provision/register/assign/stop/profile/history | Readablewarnings,focus/recovery;separatevisualapproval | FE screenshots/accessibilityprotocol | NOT RUN |
| MS94 | D08 | Fresh baselineplusgeneratedsuccessor | BuildWindows/LinuxJAR/image;fullstaticarchitectureguard | Newroot/layers/nopublichelperwidening;exactSQL/catalogbinding | Build/architecture+artifacthashes | NOT RUN |
| MS95 | D08 | Sameexactcandidateafterfocusedprotocols | Run broadoffline regressions once stable | Reportnamedfresh totals/fail/skip;baselineseparate;nosyntheticPASSsubstitution | JUnit XML+source seal | NOT RUN |
| MS96 | D08 | Base andexpanded schemas | Check diff/DDL startup/no provider budgets | No startup migration/CI/Compose/dependency/net changes | Subprocess query/call ledger+diff | NOT RUN |
| MS97 | D08 | Rollbackwithnewfirmwarefixture stillsending | Restore compatibleoldimage,keepvolumes/receipts | ThreeOLDworks;NEWdiscarded;expansion retained,no destructiveSQL | Image+PG comparison | NOT RUN |
| MS98 | D08 | StoppedfeatureafteroldIoTLablegacywrites | Attemptreenableassign | Unknownhistoryblocks;no retrospectiveunit/basisfabrication | PG+API:readmission refusal | NOT RUN |
| MS99 | D08 | Newpacket/operator gate absent | Attemptrealmigration/broker/provider/LLM acceptance | NOTAUTHORIZED;no execution;concreteproposalneeded | Human review record,no calls | NOT RUN |
| MS100 | D01 D08 | Finalcandidate andallapprovedinputs | Verifyfullsource/packet/artifact/indexbinding | Exactdiff/hash;41stagedpreserved;noGitpublication | Manifest/reconstruction/preservation logs | NOT RUN |
