# Shared documentation/thesis follow-up — proposal only

Approved shared docs root/revision remain SHARED-TASK-RECORD. Latest observed
docs main is not approval. Canonical docs and thesis files are not edited.
This task does not rewrite any previous task's candidate/report or evidence.

| Target after review | Proposed delta |
| --- | --- |
| API_CONTRACT.md / API_SCHEMAS.md | ZS-1 five new routes, reuse table, ADMIN-only mutation, scoped OWNER DTO redaction, strict request/canonicalization and error/recovery semantics |
| DATABASE.md | One private JDBC receipt table/append-only guard and narrow close-retired amendment; explicit migration, runtime-owner limitation, retained legacy uniqueness |
| IOT_INGESTION.md | Reconcile old MQTT no-topic-check/SAVE-ONLY snapshots with immutable current code and IOT-004 decisions; metadata assignment closure is not MQTT ingest stop; per-row IoTLab processing timestamp |
| CURRENT_STATUS.md / PROJECT_OVERVIEW.md | C0 proposal only, no physical connected-device/implementation/production acceptance; actual named evidence only |
| BACKEND_GUIDE.md | New default OFF gate, exact schema/catalog/recovery requirements, one active IoTLab poller, no live probe from inventory |
| thesis/FEATURE_LOG.md | F-ZONE-SOURCE-002: investigated reuse vs gap, first-acceptance/legacy-stop limitations, small receipt tradeoff; status Designed, not Implemented |
| thesis/TEST_RESULTS.md | C0 static checks separated from planned ZS-T01–ZS-T62 all NOT RUN; no historical count repurposed as current execution |
| thesis/evidence/README.md | EVD-ZS002-C0-01 baseline/source, EVD-ZS002-C0-02 normative packet + patch, EVD-ZS002-C0-03 artifact/preservation checks; code/PR/live refs unavailable |

Suggested thesis paragraph: “The source-configuration proposal distinguishes
logical measurement slots, acquisition channels and temporal routing. Existing
ingestion was traced before proposing changes. Closing a legacy MQTT assignment
was found not to disable all incoming writes. The design therefore exposes
limited effects and evidence timestamps explicitly, preserving unknown legacy
provenance. Concurrent recovery and atomic replacement remain test obligations;
artifact verification is not runtime validation.”

No calibration, agricultural efficacy, authenticated physical device, exactly-once,
zero-data-loss, distributed ingestion or semantic AI evaluation is established.
Future BE/FE implementation reports supply actual test names and failures before
any docs claim changes from Designed to Implemented/Verified.

## C0-v2 review delta, not implemented behavior

F1 P1 identified nonexclusive Sensor FOR SHARE in the proposal. Amend API,
backend implementation checklist and future thesis design/evidence register to
require the common FOR NO KEY UPDATE helper/order/fresh reads on new and legacy
ON routing mutations. Keep the62 base acceptance IDs; append ZS-T21a–h as NOT RUN.
No source/SQL execution or successful concurrency result is claimed. Retain C0-v1
11 files/622 sealed artifacts and its historical external FE equality failure.
No reset/repair of the concurrent FE-FARM-SETUP candidate is part of this fix.
