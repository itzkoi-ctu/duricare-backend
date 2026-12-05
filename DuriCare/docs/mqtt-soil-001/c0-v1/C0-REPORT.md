# MQTT-SOIL-001 CONTRACT READY FOR HUMAN REVIEW

2026-12-05 Asia/Bangkok. C0-v1 only: source investigation, contract/API/schema proposal,implementation/acceptance plan.
No application implementation,Java/PG/browser/broker/simulator/LLM execution,migration,Git staging/publication or deployment.
No new worktree;packet is outside existing candidates. Exact aggregate is in sibling MANIFEST.json/FINAL-SEAL.json,
avoiding a self-referential hash. Normative paths are the fourteen files in packet/, including this report.

## Selected immutable baselines and drift

- Backend main d280db6445c2a87a91010b76608ebb98bdaeb9d8,post-refactor/PR63 path fix;verified through connected GitHub twice.
- FE investigated7b2c36972caa5ba4b451801ed6cf22ccab43d442;at final check main6d9e1616ff238fefada654d7107bcc2c9e37a2a6.
  Inspected complete merge file list: index.html favicon links,public/apple-touch-icon.png,favicon16/32 PNG,ico and
  removal public/favicon.svg. No source API/telemetry delta;retain chosen immutable FE binding,record drift,no checkout sync.
- Approved DOCS_ROOT E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123;
  DOCS_REVISION8a3115ee23976b13f48b54662ed18940917a8d4f,eleven blobs verified/read.
  Observed docs main86a2a867a2631f85c43d87de7caaaa4d27835b55 is not substituted or contract approval.
- Existing current code checkout da68102ba0290d086cafab257137f08c4d66cf9f is older/pre-refactor and kept unchanged.
  Pinned source copies/archives come from exact SHA bare object stores,not reused implementation worktrees.

## Proposed decision packet

| Decision | Main proposal | Review trade-off |
| --- | --- | --- |
| D01 | Five optional fields on existing MQTT topic;explicit registry externalID remains | No node/device auth/event dedup;old backend drops chemistry |
| D02 | Number tokens,explicit exact units,bounded JSON,independent metric validation | Strict envelope delta;partial commits/redelivery duplicates remain |
| D03 | ADMIN natural-key PUT for missing chemistry Sensor;common IoTLab provision lock | New endpoint;immutable unit;safe log rather than permanent receipt |
| D04 | Shared eligibility,existing channel exclusion,post-lock revalidation | Unit-unverified history blocks new lane;bound canonical IoTLab still legal |
| D05 | ADMIN-declared immutable stream/reading dataBasis | Two-column expansion;unknown history stays unknown;retained NEW refused |
| D06 | Existing stats/reads reused,add basis/unit assurance to DTO/evidence | No chemistry agronomic targets;FE label update needed before synthetic runtime |
| D07 | Six-pot Wokwi synthetic Zone,explicit ADC/demo scales | Not real soil sensor/calibration/accuracy validation |
| D08 | One new OFF flag,explicit successor expansion/catalog;image rollback | No auto-DDL/role/scoped activation;runtime approval separate |

No D01–D08 is granted yet. Choices are concrete proposals for HUMAN,not unresolved implementation options.
Approval must include API/read DTO/schema/unit coexistence/synthetic labels/strict-input compatibility scope.

## Deliverables and changed files

CONTRACT.md;SOURCE-TRACE.md;API-DTO-DELTA.md;SCHEMA-PROPOSAL.sql;
CONFIGURATION-INGESTION-SEQUENCE.md;FE-FIRMWARE-BINDING.md;fixtures.json;wokwi-diagram.json;
ACCEPTANCE.md;IMPLEMENTATION-PLAN.md;ROLLOUT-ROLLBACK.md;THESIS-DOCS-PROPOSAL.md;
SHARED-TASK-RECORD.json;C0-REPORT.md. No repository application/frontend/shared docs changed by this task.
candidate.patch proposes these fourteen files under DuriCare/docs/mqtt-soil-001/c0-v1/ for later human use;
they are not written into the dirty/current repository. CHANGED-FILES.json includes untracked packet files explicitly.
Source/artifact/hash snapshots,sealing scripts,verification/protection results are separate evidence,not normative approval files.

## Actual verification and limitations

PASS is reserved for actual static checks recorded in VERIFICATION.json:fixture structure/negative syntax,wiring,
matrix IDs/statuses,document requirements,exact source/doc bytes,patch apply/reverse/reconstruction and preservation.
Java/PostgreSQL trigger/transaction/concurrency/authorization/image/build/regression/browser/Wokwi simulator/broker/
provider/LLM/runtime migration:NOT RUN. All100 MS protocol statuses NOT RUN. No runtime PASS/FAIL/SKIP claimed.
No source defect was fixed;static inspection of code/bytecode is not a reproduction/application test.
Any static verification failure blocks final seal;see JSON evidence instead of inferring readiness from this status line.

Protected original41 staged paths and exact cached binary diff compared before/after;current workspace source/docs/
instruction/test artifacts and its empty index/status/worktree inventory compared. Canonical docs checkout not edited.
Hash of cached original staged diff9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb.

Input preparation encountered Windows long-path/command-length failures while copying Git archives,retained as
preparation limitations;selected source archives/manifests are the verified inputs used here. Raw full backend archive,
partial irrelevant .codex-tmp backup copies,bare object databases and protected-entry.patch are excluded from the
review packet/distribution. Do not upload those raw inputs;no database fixture data was used as C0 evidence.

Implementation packages A–G remain planned. HUMAN exact packet approval first,then separate clean-worktree authority;
backend/FE testing and migration/enablement/provider/publication gates remain separate. No credentials needed for C0.
