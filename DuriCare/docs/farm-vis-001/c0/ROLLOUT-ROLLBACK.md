# FARM-VIS-001 rollout / rollback proposal

PROPOSED C0-v2; no migration or application startup was performed for C0.

## Local sequence after exact C0 approval

1. Pin this packet digest plus backend 0b9aefe and shared docs 0675e008; recheck remote
   drift without moving the approved worktree base. Split A layout/JDBC/startup,
   B discovery and C compatibility, then D regression and E evidence. No framework,
   dependency, CI/CD or deployment rewrite. Re-read inherited baseline/UI policies.
2. Generate actual guarded expansion, immutable validator/receipt guards and exact
   catalog manifest from this schema proposal. Keep it outside automatic init. Test
   deterministic expansion/reapply checks and wrong-shape refusal, not CREATE IF NOT
   EXISTS silently accepting another schema. Capture table/function/constraint/ACL hashes.
3. Disposable PostgreSQL fixtures only; synthetic TEST-FV names, no real credentials.
   Offline pure/unit first, then PG transitions and two-connection tests, then broad
   offline regression. Include saves beyond the former 1,000-operation threshold,
   decimal-string round trips above 2^53 and BIGINT exhaustion/replay; seed consistent
   large-version test fixtures without claiming that billions of saves were executed.
   Full application contexts must stub/exclude MQTT/IoTLab/LLM/
   embedding/Telegram/Qdrant initialization and scheduled external work. Starting the
   normal app merely to check a flag is prohibited. Source-registry fixtures mirror
   existing reviewed expansion and preserve function-body hashes.
4. Publish the actual file manifest/full patch/input hashes/named XML results locally
   for review. No stage/commit/push until HUMAN approves that candidate separately.

## Startup matrix to prove with fixtures

| Image / schema / flags | Required result |
| --- | --- |
| Baseline image / baseline schema | Known baseline startup with existing expansions; historical fixture reference |
| New image / baseline schema / FV OFF | Startup compatible; no FV table lookup/create/alter; protected new routes 503 after auth |
| New image / expanded / FV OFF | Compatible, no FV auto-write; existing source and consumer behavior unchanged |
| New image / baseline or malformed FV schema / FV ON | Deterministic FARM_VIS_SCHEMA_NOT_READY; no ready feature endpoints |
| New image / exact expansion / FV ON / source metadata OFF | Layout works; source selector 503 SOURCE_METADATA_DISABLED; don't silently enable it |
| New image / expansion / FV ON / source metadata ON | Both ready after SourceSchemaCheck; source scoped writer remains OFF |
| Any FV flag / Hibernate update/create or schema-generation action | Existing global SourceSchemaGenerationSafety rejects before ORM DDL |
| SQL init always or a wired automatic FV runner | Refuse feature startup before automatic feature schema work; test initialization order |
| Baseline image / expanded schema with saved layout | Old CRUD/read/consumer fixtures work subject to existing FK/source invariants; FV rows retained |

“No FV DDL” is not “all startup read-only”: existing IoT/privacy/soil initializers
still run their historical SQL. Do not refactor them in this feature. Assert no
new-object mutations and unchanged old catalogs, and report baseline initializers
separately. JDBC avoids new JPA validation requirements when FV OFF. A customizer
added after SQL init has already run is not a sufficient early protection.

## Separate HUMAN/operator live gates (NOT GRANTED)

Exact application/image and SQL/canonical function/catalog hashes; correct target,
owner and effective runtime ACLs; backup and tested restore; bounded migration locks;
capacity planning for growing immutable receipt/index history (no total-size guarantee);
reviewed write-stop/version order; no old Zone writer while code/farm guard is promised;
operator-controlled feature enablement; current OWNER auth writer coordination.
No firmware/broker/credential/topology changes derive from this proposal.

Proposed gate is FARM_VIS_ENABLED=false by default. Turning it ON makes the new
APIs and the explicitly reviewed old Zone PUT code/farm guard effective. Do not
equate SOURCE_IDENTITY_ENABLED (informal label) with the actual source-identity
properties in code. Never activate scoped uniqueness or remove (source,external_id).

FE remains separately owned: no UI implementation authorization, visual approval or
frontend workspace edits follow from BE C0. Reference HTML/PNG is still PROPOSED.
Obtain layout/form approval and resolve area label/locked-code deviations before FE.

## Rollback distinctions

- Feature OFF: new endpoints unavailable, old Zone PUT returns to its earlier
  behavior; layout/receipts remain. Coordinate writers so this does not silently
  reenable unreviewed routing edits during a pending UI operation.
- Image rollback: retain tables/receipts and current source/owner expansion. Old
  image ignores FV data; stale/moved references remain render-filtered on reenable.
  Prior UI requests may have committed: resolve known UUIDs after restored service;
  never reuse a new ID as a rollback mechanism. Existing OWNER/RAG schema/image
  rollback constraints are not weakened by this feature.
- Schema rollback: not drop-on-disable. Back up and retain FV tables, receipt
  history, constraints and all base entities. Destructive removal or receipt
  archival needs a new reviewed operator procedure; NOT TESTED/NOT AUTHORIZED here.
- Ordinary existing Farm deletion, if successful, removes its FV data under the
  proposed cascading FK; no receipt recovery for a deleted Farm. State this in UI.

No rollback safety/zero-loss claim before A–E tests and operator rehearsal. Lock/
deadlock timeouts are recoverable unknown outcomes using exact operation readback;
never hold a transaction/connection across HTTP requests. No session advisory locks,
so this proposal introduces no session-pool requirement for FV operations.

PostgreSQL design references (primary docs; tests still required):
[row lock modes](https://www.postgresql.org/docs/17/explicit-locking.html) and
[application consistency](https://www.postgresql.org/docs/17/applevel-consistency.html).
Those sources explain locking primitives; the specific service/FK ordering above
is this packet's proposal, not proof that the unimplemented code is race-free.
