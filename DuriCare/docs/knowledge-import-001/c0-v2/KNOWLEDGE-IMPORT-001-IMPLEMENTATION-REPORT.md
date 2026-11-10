# KNOWLEDGE-IMPORT-001 — C0-v2 P1 remediation report

**KNOWLEDGE-IMPORT-001 CONTRACT READY FOR HUMAN REVIEW — P1 successor**

Only C0 finding P1 addressed, pending independent review. HUMAN has not approved
A-E. No runtime implementation/connection test/migration/dependency install.

## Exact packets and scope

Predecessor36 normative files /176 sealed artifacts remain byte-for-byte unchanged:
`e9b3e83f1a0ab14d0b958b26ba6d7ffc47b2bd970197cbf1917c4c65a9b08ac0`. Their record/report/approval/evidence are not rewritten. Current worktree
keeps original40 candidate files and adds a separate c0-v2 successor folder.

Successor revision C0-v2-P1-2026-11-09: **38 normative files**, aggregate
`f7f91ddbedd2dcf24dc31de3712c6ef951fa5442b3a71bbb25973ec075a3f6a8`. SHARED-TASK-RECORD.json binds every raw hash; record/report excluded
from their own aggregate. Six normative deltas:4 modifications(CONTRACT,limits,
retention/runbook,acceptance) and2 additions(ADMISSION-CONNECTION,config schema).
Remaining32 normative files, including API/OpenAPI/DTO/examples/schema SQL/parser
dependency inventory and23 synthetic file assets, are byte-identical to v1.

## P1 correction

- One chosen admission channel: explicit direct writer endpoint, new unpooled
  physical pgJDBC connection per upload. No Spring/Hikari/main datasource fallback;
  session/transaction/statement/unknown modes refused on admission. The normal
  application datasource may retain its existing pooling mode.
- Six explicit proposed admission settings with no defaults; secret-free local
  topology proof plus exact raw hash required ON. Stable PID,5432 or a lock probe
  does not prove direct topology. Operator validates actual route/config evidence;
  no claim of universal pooler detection if trusted configuration itself is false.
- Same physical admission session performs short actor/count/READY finalization;
  no check-on-one/write-through-another race. Lost session cannot reconnect/write
  through main pool. COMMIT acknowledgement loss is UNKNOWN, recovered via own list.
- Explicit finally paths for success/parser error/timeout/client disconnect and
  DB loss: reap/clean, rollback if needed, matching unlock exactly once, physical
  close; uncertain termination fences/quarantines instead of pooling/reusing.
- Two coordinator slots/direct connections per JVM, bounded login/socket/query/
  heartbeat/idle behavior; pool exhaustion has bounded safe429/503 behavior.
  I66-I74 add two-replica contention, loss/half-open, pool limits and target proof.

Fault-model clarification is part of review: one authorized actor-lock holder on
a healthy primary; an old parser may briefly overlap cancellation after its DB
session is lost, with no replacement-connection stale READY write. Zero CPU overlap,
instant remote release and a release wall bound while PostgreSQL is unavailable
are not claimed. Effective timeouts/driver close/process kill remain release tests.

The official PgBouncer feature map excludes session advisory locks from transaction
pooling: https://www.pgbouncer.org/features.html . Postgres session locks persist
until matching unlock/session end; rollback alone is insufficient. Official source
links and exact proposed operational rules are in ADMISSION-CONNECTION.md.

## Configuration, readiness and deployment

Existing KNOWLEDGE_IMPORT_ENABLED=false/private root proposals unchanged. New
KNOWLEDGE_IMPORT_ADMISSION_CONNECTION_MODE/JDBC_URL/USERNAME/PASSWORD/TOPOLOGY_FILE/
TOPOLOGY_SHA256 are contract proposals only, not implemented or current env duties.
OFF starts before expansion with no proof, credential, new connection or probe.
ON requires exact direct topology, matching authoritative target, effective session
bounds and original schema/storage/parser gates. Actual topology proof NOT AVAILABLE;
no real endpoint/credential has been inspected or changed. No direct connection or
provider/probe is authorized by this document. No backend startup/deployment run.

## Evidence and test classifications

PASS required: old36/176 hashes, source entry468 tracked files and old40 candidate
bytes, allowed six-file normative delta, static schema/example/contract consistency,
full candidate binary diff/raw archive/apply/reverse/reconstruction, protected23
repositories and original41 staged hashes. Named final results in evidence root.
These are artifact checks, not application startup/PG lock test results.

**NOT RUN:** all74 implementation acceptance cases;9 new P1 cases I66-I74 included.
No Java/parser/HTTP/process/PG/startup/broad suite is executed before C0 approval.
No old PASS total reused. Final FAIL/SKIP recorded explicitly in TEST-SUMMARY.json;
read final proof, do not interpret planned oracles as executed behavior.

Source base remains bacbff3d09136f4a0ee600a8ac23d0989ff9601b; fresh remote backend
bf370f176926eb400e66b792396692780986fd26, FE fda252e27b0ce8b97369d10ebbc7004e5c53925e,
docs f2a9da19b699b7133e461cab4dee11f24249690c unchanged since prior final. No rebase.
Approved docs3903/frozen publicationd8d3 unchanged. No application Java/tests/pom/
runtime SQL/catalog/config, instruction, FE, CI/Compose or canonical docs edits.

## Review delivery

Evidence root E:/CTU/LuanVan/verification/knowledge-import-001-c0-p1-remediation-2026-11-09/.
normative-delta.patch/json: exact six-file P1 review delta, both aggregate hashes.
candidate.patch/changed-files.json/candidate-raw.zip: full current80-file candidate,
old40 plus new40 successor files; source-binding.json includes all548 inputs.
shared-docs: task-only thesis/docs successor proposals with cumulative/delta proof,
no canonical edit or academic approval. FINAL-SEAL/FINAL-VERIFICATION are final.

No stage/commit/push/merge/PR/deploy or A-E implementation. Original41 staged and
task index0 preserved. Await independent review of the new hash, not approval of
the old packet. Actual direct topology/PG/replica/loss/exhaustion tests remain
post-C0 gates; no zero-data-loss/rollback/deployment claim is made.
