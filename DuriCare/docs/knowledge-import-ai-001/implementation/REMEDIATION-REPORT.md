# KNOWLEDGE-IMPORT-AI-001 — F1–F3 remediation review

Date3December2026, Asia/Bangkok. BACKEND REMEDIATION READY FOR HUMAN REVIEW;
not whole-feature acceptance or permission to publish. Keep import AI OFF.

Approved immutable C0-v3:2ac9c532864538d6ef13373157fb8110be574601487feef6f69cc0891303c062.
Base/main observed at implementation02ee0a5643c98e5d7860164d22be621b4b114f93;
branch codex/knowledge-import-ai-001, same authorized worktree. Current taskHEAD
remains this base. No remote modification performed. Shared docs retained at
8a3115ee23976b13f48b54662ed18940917a8d4f with eleven immutable blobs reverified.
Before edits all75 reviewed files and504 prior artifacts matched. Old packet,
review report and seal remain unchanged; this successor is separately sealed.

## Corrections

F1 P1: current actor from the committed authorized cancellation is carried through
BiConsumer<Long,UUID>. Worker registrations use actor/UUID/provider epoch and exact
conditional removal. Actor B's legitimate same-UUID job cannot set A's local cancel
flag. Actual installed SDK loopback tests hold A in-flight, cancel B, observe A still
RUNNING/nonquarantined, then allow A to finish normally. A's own cancellation still
interrupts its local wait and retains unknown quarantine; it never promises remote
cancellation or zero cost. Durable actor-scoped keys and API shape remain unchanged.

F2 P2: generator now allows OUTCOME_UNKNOWN -> STALE, matching epoch-fenced late
definitive completion. Expansion and function catalog regenerated from a fresh
owned PostgreSQL schema; seven table definitions unchanged. Actual SQL tests cover
expired/consumed preview or disabled actor, wrong epoch denial, committed STALE,
scrub, freed actor/provider gates and no redispatch. The real66second orphan sweep
first proves expiry/another UNKNOWN still holds quarantine, then a same-epoch
definitive reply commits and releases it. No real migration/DDL was run.

F3 P2: immutable key replay precedes new preview version/map/65second admission
checks and budget/gate writes. Hash uses stored original policy with actor, kind,
import and complete original body. Body changes conflict. New keys still fail
near expiry. Current private GET authority/map/expiry fences returned content.
Actual controller -> service -> PostgreSQL replay at64seconds returns200, same job
and unchanged attempts/budget, even after preview metadata version advancement.
Expired exact replay is metadata only; cross-actor replay denied; no TTL extension.

## Fresh evidence and historical limits

| Group | PASS | FAIL/ERROR | SKIP |
| --- | ---: | ---: | ---: |
| All six new AI suites rerun |90|0|0|
| Included AiPgIntegrationTest |32|0|0|
| Included actual SDK wire suite |8|0|0|
| Manual import/admission/HTTP/DeepSeek routing regression |147|0|0|
| Catalog + existing import migration regression |24|0|0|
| Adapted original reviewer probes, separate |3|0|0|

Named tests, exact Maven selections, XML, logs and788-input hashes are retained
under runs/focused-01, runs/relevant-regression and runs/catalog-migration-regression.
The probe copy documents signature/registration adaptation and fixed expected
outcomes; original reviewer source is unchanged. Probe F2 remains method/predicate
scope; fresh PG tests independently prove the actual trigger. No model/provider
service or business database was used. HTTP is loopback only with synthetic data.
The seven added PG cases are32total, not separate from90. No overlapping totals.
All runs report changedDuringRun empty. No application source edits after tests.

Prior83 new tests and2276PASS/20SKIP broad case set are historical, NOT RERUN as a
whole in this remediation and not represented as fresh final-tree broad PASS.
Scope-specific regression above is fresh. Full acceptance remains6PASS/55NOT RUN;
passing components in a NOT RUN protocol do not close the protocol. FE/browser
CAS, TypeScript vectors,60second held-HTTP pool protocol, exhaustive budget/crash
variants, log audit, full-image/real migration/rollback, provider pilot and human
quality evaluation remain gates. No semantic accuracy or savings claim.

## Delivery and release gates

Source modifications are confined to AiWorker/AiSuggestionService/AiStore,
AiPgIntegrationTest, SQL generator/expansion/catalog and task implementation docs.
No dependency, existing import implementation, chat model, approved normative
packet, roles, Compose, CI, credentials or production flag is changed.

Evidence directory:
C:/Users/default.LAPTOP-9T9UMS3I/.codex/visualizations/2026/10/22/01a161fe-6ad6-7e22-8369-3dee5722fe65/knowledge-import-ai-001-remediation-20261203

CANDIDATE-MANIFEST.json: exact full file/path/hash list; REMEDIATION-DELTA.json and
remediation.patch: delta against the reviewed75-file source ZIP. candidate.patch
and candidate-raw-bytes.patch: complete current candidate against immutableHEAD.
Strict apply/reverse/reconstruction results and final test binding are separately
recorded. FINAL-SEAL.json binds this successor only, preserving old seal/history.
Offline package receipt verifies JAR resource bytes; image startup NOT RUN.

Task index remains0. Original backend41 staged entries, binary diff and raw index
are checked unchanged. Three legacy verification files have content exactlyHEAD;
porcelain may still show their preexisting stale index stat entries. They are not
candidate changes, were not rewritten by this remediation and index was not refreshed.
No reset/stash/clean or unrelated worktree changes. Owned PG fixture is stopped
after tests; all volumes/history retained. See STOP-EVIDENCE.json.

Future real target needs inventoried role/topology/evidence and separately approved
explicit expansion; old expanded AI schemas intentionally fail new function hash.
No automatic repair/upgrade. Review exact successor before any Git authorization;
no stage/commit/push/PR/merge, real migration, activation or deployment performed.
Proposed HUMAN commit separation: F1 actor/epoch cancellation + regressions; F2
generator/SQL/catalog + PG regressions; F3 replay ordering + regressions; review/docs.
Keep dependencies and guard/catalog together. Shared docs/thesis are proposal only.
