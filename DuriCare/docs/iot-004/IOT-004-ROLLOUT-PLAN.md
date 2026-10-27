# IOT-004 rollout and rollback review packet

This is a review procedure, not an executed deployment. Only disposable PostgreSQL fixtures were used; no development/production database, provider, broker or real credentials were used. The current candidate is an expansion image and must not activate scoped uniqueness in production.

**NOT SAFE TO MERGE until migration-first ordering is approved and secured.** Read-only inspection of `.github/workflows/duricare-backend-ci.yml` and `duricare-backend-deploy.yml` at the unchanged fa5c1306 base confirms: main push runs CI; successful same-repository main-push CI triggers deployment; the workflow transfers/builds/starts the image and auto-rolls back on failed readiness. No explicit production SQL migration stage or verified human approval hold appears in that workflow. No workflow, Compose, infrastructure, settings, secrets or production service was changed or invoked. Actual remote workflow enablement/deployed image remains unknown; treat auto-deploy as armed. CI success is not migration safety.

## Mandatory ordered stages for HUMAN

### Stage 0 — baseline, preflight and backup

Identify the exact deployed image/commit and target database/schema/owner/runtime/browser roles. Authorize the read-only procedure in IOT-004-DB-PREFLIGHT.md and capture its complete results/unknowns, current IOT-003 mapping versions/enabled/checkpoint/pending/progress/cadence, schema/function/index inventory and lock risk. Obtain a verified backup and demonstrate restore into an isolated target-shaped environment. Assign maintenance, failure and rollback owners. None of these production facts was observed in this task.

### Stage 1 — representative expansion rehearsal

Restore an approved sanitized representative backup into isolated PostgreSQL. Compare the exact script checksums with this review packet; apply only expansion, with stop-on-error and rollback/close on failure. Compare original reading IDs/six-column hashes, counts and complete mapping/progress snapshots. Verify constraints, indexes, current guard bodies, RLS and effective grants under the intended non-superuser role. Rehearse the new image with local/mock transports: legacy schema must fail without implicit DDL, expanded schema validates with metadata disabled, synthetic metadata-enabled bindings pass readiness, unsafe generation overrides/scoped startup reject. Repeat expansion and failure rollback. This task's synthetic rehearsal does not replace representative volume/restore/old-image testing.

### Stage 2 — exact expansion and ordering approval

HUMAN signs the exact SQL checksum, database/schema, operator, maintenance/lock budget, tested backup/restore, preservation criteria, rollback/forward-fix procedure and deployment timing. Resolve duplicate/orphan/invalid-ID/projection drift findings through separately reviewed actions; never guess, merge IDs or reset progress. Clear expectations only through the reviewed assignment contract. With auto-deploy active, target expansion must be separately authorized, completed and validated before merge. Alternatively HUMAN must independently approve and verify an effective deployment hold before merge; no such hold exists in this task. A plan alone does not prove expansion happened.

### Stage 3 — controlled image deployment after expansion

Only after separately authorized expansion and catalog/data acceptance, HUMAN may authorize the Git lifecycle and merge/release timing. Keep metadata and scoped writer disabled initially. Verify startup, auth and existing APIs under an approved smoke scope; permit real ingestion/alerts only within separately authorized limits. Optional metadata activation and explicit `reactivatePolling=true` each require their reviewed operational step; assignment edits alone preserve polling. If startup fails, use the approved compatible image/forward-fix decision; never enable update-mode Hibernate to make it start. Auto image rollback does not undo SQL. Rehearse the exact older image against relaxed expected_sensor_id nullability/new null values before relying on it; this task does not prove old-image rollback safety.

### Stage 4 — scoped switch remains prohibited

This task does not authorize switch. It requires complete compatible image/client/lease/checkpoint prerequisites, resolved legacy ambiguity, all consumer acceptance, coordinated writer stop, exact migration approval and dedicated recovery/rollback rehearsal. The current application deliberately rejects scoped startup. Never assert this candidate is the compatible scoped image, and never remove legacy uniqueness to bypass the gate.

## Nullable expectation contract

The versioned assignment is a complete replacement of its nullable configuration. Omitted and JSON-null expectedExternalSensorId both mean absent, because the approved record DTO has no separate omission marker. Legacy unbound mapping creation/update retains its required positive-ID request rule. Versioned assignment projection explicitly writes null to mapping.expectedSensorId, with schema nullability relaxed by reviewed expansion. IDs must be canonical positive signed-bigint strings or null; no zero/default/internal Sensor ID is substituted. Identical routing/unit/expectation/topic plus expected version returns the current assignment without another version, but may repair its projection or honor explicit polling reactivation. Binding requires exact null-aware attestation; ingestion refuses mismatched unit/ID projections.

The new mapping guard validates active projections even when polling is disabled; a mapping with no active assignment can be disabled. Closing historical assignments preserves their configuration; existing readings remain immutable. Full field/state/concurrency tests are recorded in the final report. Older installed projection functions do not satisfy current readiness even if trigger names exist.

## Current release boundary

- `source-identity.metadata-enabled=false` by default. Existing IoTLab/MQTT writers keep their legacy behavior.
- `source-identity.scoped-writer-enabled=false` by default. Setting it true deliberately fails application startup, including when metadata is enabled.
- Application defaults are now `spring.jpa.hibernate.ddl-auto=validate` and `spring.sql.init.mode=never`. The pre-EntityManagerFactory safety customizer rejects automatic Hibernate/JPA database or script generation. Metadata-disabled startup also fails validation on an unexpanded schema, without creating source tables or columns. Do not deploy this image before a separately approved explicit expansion.
- The original SensorReading JPA unique annotation and `IotLabDatabaseSafety` requirement remain intact. This remediated image does not recreate uniqueness automatically; its legacy checker still requires the original full constraint. An older `ddl-auto=update` image could recreate it and must not be run after a scoped switch. Merely installing the new partial indexes does not make either image suitable for scoped operation.
- Multiple namespace identities and duplicate external observation IDs after switching are proven only in disposable PostgreSQL writer fixtures. No multi-provider production capability is claimed.

## Expand and compatibility bridge

1. HUMAN reviews the exact candidate diff, immutable schema/assignment restrictions, API additions and incomplete matrix entries. Commit/push/PR/release remain separate human actions.
2. Before any separately authorized target work, identify the target schema, PostgreSQL version, table owner/runtime role, browser role inheritance, effective grants, backup/restore procedure and all running writer images. Do not use production credentials in fixture runners.
3. Inventory duplicate/null logical Sensors, unscoped Zones, orphan mapping state, full legacy constraints, existing triggers and schema drift. Resolve conflicts through an independently reviewed data procedure; this migration never merges or deletes conflicting rows.
   Also inventory same-provider IoTLab raw stream IDs registered against different stations. The remediated expansion fails atomically if they exist. Its SQL-owned derived `iotlab_raw_stream_id` and `UNIQUE(provider_id,iotlab_raw_stream_id)` enforce addressability under concurrent transactions while leaving MQTT metric names and independent providers unrestricted.
4. Review lock durations and table sizes. Expansion creates and validates constraints/indexes transactionally, with blocking DDL. It is not an online/zero-downtime migration and has no production lock-time benchmark. Use an approved maintenance window and operator-selected timeouts.
5. Execute only the reviewed `src/main/resources/db/iot-004-expand.sql` with a validated schema substitution, stop-on-error and guaranteed rollback/connection close on error. No startup migration exists.
6. Verify original six-column reading hashes/counts, Sensor IDs, mapping IDs/versions/checkpoints/pending bounds, BLOCKED progress and historical null provenance. Verify the new guards/FKs/index definitions/RLS/grants and retained full `(source,external_id)` and raw mapping stream uniqueness.
7. Keep both identity flags false until a dedicated metadata-enabled application integration rehearsal is accepted. The current fixture/JPA/unit evidence does not replace that target rehearsal.
8. In an approved metadata rollout, explicitly register only evidenced providers/stations/channels and assignments. `legacy-iotlab` and `legacy-mqtt` are backend adapter bindings, not credentials. Bind existing mappings with their expected mapping version. No automatic history or checkpoint backfill occurs.
9. Expansion metadata mode still uses legacy uniqueness. Cross-stream collisions produce `LEGACY_SCOPE_COLLISION`; unresolved historical collisions produce `LEGACY_IDENTITY_AMBIGUOUS` at the writer. Failed ingestion does not count as successful window completion. Preserve pending recovery and investigate; never discard it to make migration appear complete.

An assignment change preserves the mapping's polling enabled/disabled state. Optional `reactivatePolling: true` is an explicit ADMIN action; omission or false does not reactivate it. Routing/version checks remain mandatory, and checkpoints/pending recovery are retained. Registry and assignment topics use the same configured IOT-003 MQTT filter validator as the listener: literal namespace / zone-or-+ / literal message kind, exact destination zone, no unsupported wildcard layouts.

Before/after startup and complete production-entity-model validation have been rehearsed in disposable PostgreSQL with catalog checksums. Historical schema-building regression fixtures explicitly mock the startup DDL guard in test scope; no production profile or configuration flag bypass exists. Existing legacy privacy initializers still perform their separately existing RLS/grant checks/DDL after successful JPA initialization; this remediation specifically prevents implicit entity-driven IOT-004 schema creation. It does not claim to remove all historical startup SQL.

## Validate before any scoped switch

The following work remains necessary, beyond external release approval:

- Implement/test independent provider client/token registries and provider-qualified poller/statistics/alert lookup.
- Implement/test database-time leases/fences for both reading commits and checkpoint advances. The added lease columns are currently reserved only. Keep single-active IoTLab scheduling.
- Implement a SQL-owned-uniqueness image and compatible startup/JPA safety checks. Test mixed images and actual application rollback, rather than bypassing startup in a writer fixture.
- Complete unresolved T01-T46 acceptance cases and all required consumer provenance, including full contributing sets where claimed.
- Obtain signed-envelope/firmware canonicalization, key rotation and broker ACL test vectors before implementing verified-device MQTT. Unsigned MQTT remains supported independently.
- Rehearse real target-shaped schema/grants, realistic data volume, backup/restore and write-stop sequencing in an authorized isolated copy.

## Coordinated switch: review only

`iot-004-switch.sql` requires both session markers `duricare.iot004_switch_approved=approved` and `duricare.iot004_compatible_image=explicit-sql-identity-v1`. These strings are operator assertions, not proof that a compatible image exists.

After separate HUMAN authorization and completion of the preceding gates: stop/fence all writers, validate expanded schema/indexes and bound active mappings, lock reading/mapping tables, install scoped and unresolved-legacy uniqueness, remove the obsolete full/global constraints, and enable only the proven compatible image. Resume preserved pending bounds and compare counts/checkpoints. Never allow an old writer after this switch.

Only disposable fixture schemas executed this SQL in this task. The current application refuses scoped startup. Do not remove that gate as a configuration workaround.

## Rollback limits

| State | Permitted review approach | Evidence/limit |
|---|---|---|
| Expansion, metadata disabled | Roll back application behavior while retaining additive tables/columns and original uniqueness | Existing Hibernate/application regressions pass; no production old-binary rehearsal performed. |
| Expansion, metadata enabled | Disable metadata using an otherwise compatible image; retain provenance/assignments and immutable history | Original six fields are never rewritten. Target image/DDL compatibility still needs rehearsal. |
| Scoped switch, no conflicting legacy pairs | Review `iot-004-rollback.sql`, stop writers, assert `duricare.iot004_rollback_approved=approved`, restore full constraints and remove the scoped insert guard | Disposable writer fixture passes and retains metadata. This does not prove production image rollback. |
| Scoped switch, legitimate duplicate `(source,external_id)` or raw stream IDs exist | Abort legacy rollback; preserve all data and use a compatible forward fix/bridge | SQL deliberately raises `IOT004_ROLLBACK_UNREPRESENTABLE_NO_DATA_CHANGED`. No deletion/deduplication workaround. |

There is no destructive down migration. Restoring a backup is a separate human recovery decision accounting for observations received since the backup. No zero-data-loss, unrestricted rollback, exactly-once delivery or production-readiness claim is made.
