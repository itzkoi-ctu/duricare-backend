# RAG-BIND-001 implementation and F1 remediation report

2026-11-04, Asia/Bangkok. Evidence **EVD-RAG-BIND-001-F1-20261104-01**.

**RAG-BIND-001 PARTIAL — NAMED GATES REMAIN**

The independent review's P2 manifest network-file URI finding is remediated in
the existing task-owned candidate. Original reviewer probes pass unchanged;
new resource-boundary regressions, focused binding and fresh broad regression
pass on the exact frozen source. Independent acceptance of this remediation
remains a HUMAN review step. Real provider/common legacy identity gates remain.

## Authority and baseline

HUMAN requested correction after independent review. Worktree remains
E:/CTU/LuanVan/duricare-worktrees/rag-bind-001-provider-binding, branch
be/RAG-BIND-001-provider-binding, base 4a5d9bf127175fa33d1f20d149778b01eaf45ac4. No new checkout/worktree or
foreign cleanup was needed. Connected GitHub MCP at entry and closure resolved
all three main revisions, retained in remote-entry.json/remote-closure.json.
The task base is unchanged; no automatic rebase/pull is performed.

Approved shared packet remains revision3903e3a3adc3e5a7dd74583012bdda32c618b995
at the GOV-P0 approved-shared-packet path. Required docs and repository SKILL/
instructions were loaded in this conversation; shared/contract input bytes were
reverified. Frozen normative nine-file aggregate remains
d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e, with the separate
D01–D06 approval, JWT401/domain403 clarification and scheduler projection approval.
No normative packet, API, DTO, permission, schema, dependency or deployment delta.

## Finding, implementation and evidence boundary

The previous guard checked only file:/classpath: prefixes. Both
file://TEST-remote.invalid/share/acceptance.json and
file:////TEST-remote.invalid/share/acceptance.json were admitted; the latter has
no URI authority but denotes UNC on Windows. The reviewer demonstrated successful
binding plus resource lookup using synthetic bytes, without a real network read.
That original 2 PASS/1 FAIL evidence is retained in the independent-review packet.

PublicationBindingPlan now validates the supported URI/path forms lexically
before ResourceLoader.getResource/getInputStream. It rejects file authorities
(including localhost), authority-less UNC, backslashes, encoded separators/drive
syntax, double-encoding, relative/opaque file URIs, dot segments, query/fragment,
control characters and malformed URIs. Classpath paths reject network-style
prefixes, colon, escapes, backslashes and dot segments. Ordinary absolute
Windows/Unix file URIs, encoded spaces/UTF-8 file names and local classpath names
remain supported. No exists, toRealPath or other filesystem probe classifies a
suspect location. Location errors retain sanitized MANIFEST_REQUIRED behavior.

PublicationManifestLocationTest has 32 refusal cases asserting the exact startup
failure and zero matching resource lookups AND stream opens, plus 8 accepted
controls asserting one lookup/open and successful construction. Those portable
location controls use an in-memory resource loader, not remote or mounted storage.
The existing local-temp-file fixture and original local-file reviewer control
exercise real local file loading. ReviewerBindingManifestBoundaryTest is copied
byte-for-byte from reviewer source; all three original assertions are unchanged.
Its remote-file-authority record now says startupRejected=true,
remoteResourceLookups=0, realNetworkCalls=0. Trailing JSON remains refused.

Size/hash/UTF-8/duplicate-key/JSON/profile/evidence validation is unchanged. The
production delta since the prior seal is confined to PublicationBindingPlan;
two new test files are added. source-delta-vs-prior-seal.json proves every other
main/test/pom input unchanged. Runbook/report/evidence are refreshed separately.
Lexical syntax does not prove physical storage locality: mounts, mapped drives,
symlinks and classpath packaging remain controlled operator inputs. Real network
file access was NOT RUN and is not needed for these negative no-I/O oracles.

## Retained implementation and bean/config matrix

The original explicit factory, bounded SDK adapter, acceptance/profile guards,
duplicate-provider checks, default-OFF aliases and contract flag correction are
preserved. The earlier implementation report, full patch, all728 artifacts and
predecessor 463-input ZIP remain immutable in E:/CTU/LuanVan/verification/rag-bind-001-2026-11-04.
entry-proof.json records the prior20-file/raw463-input binding and artifact
rehash before editing. No original worker/query/consumer assertions were removed.

| Effective request | New binding capabilities, when opt-in/config are accepted |
| --- | --- |
| All OFF / API only | No plan, new ports, manifest read or new-module provider RPC |
| API + worker | One DOCUMENT embedding port and one native vector port |
| API + reader | One governed query port with QUERY embedding; accepted common legacy identity required |
| API + worker + reader + activation | All three ports; existing schema/privacy/fingerprint/receipt gates still apply |
| Invalid flags, missing/duplicate provider, wrong/UNKNOWN manifest | Fail closed |

Three runtime gates and binding opt-in default OFF. Baseline Qdrant schema-init
default is still true, so controlled image acceptance requires effective
QDRANT_INITIALIZE_SCHEMA=false. ddl-auto=validate and SQL init never remain.
All-OFF module spy results do not certify unrelated baseline initializers.
Exact properties, bean names, operator acceptance trust boundary, provider draft
UNKNOWN fields and05B preparation remain in CONFIGURATION-AND-05B-RUNBOOK.md,
PROVIDER-IDENTITY.draft.json and SDK-AND-IDENTITY-EVIDENCE.md. No provider is called
at startup to auto-promote acceptance; no collection is provisioned by this module.

## Actual verification on final source

| Check | Result | Scope |
| --- | --- | --- |
| Dedicated manifest/probe run | 43 total: 43 PASS / 0 FAIL / 0 ERROR / 0 SKIP | Fresh targeted execution |
| Dedicated binding run | 122 total: 122 PASS / 0 FAIL / 0 ERROR / 0 SKIP | Fresh focused run including PG |
| Dedicated corrected Qdrant run | 6 total: 6 PASS / 0 FAIL / 0 ERROR / 0 SKIP | Fresh six-case native fixture retest; source/guard unchanged |
| runs/20261104-205038-Regression | 1033 total: 1031 PASS / 0 FAIL / 0 ERROR / 2 SKIP | Fresh broad offline/disposable run |
| Binding subset of final broad | 122 total: 122 PASS / 0 FAIL / 0 ERROR / 0 SKIP | Overlapping subset, not another execution |
| Original reviewer probes subset | 3 total: 3 PASS / 0 FAIL / 0 ERROR / 0 SKIP | All three original methods unchanged |
| New manifest-boundary subset | 40 total: 40 PASS / 0 FAIL / 0 ERROR / 0 SKIP |32 refusal +8 accepted synthetic resource controls |
| Binding PostgreSQL subset | 8 total: 8 PASS / 0 FAIL / 0 ERROR / 0 SKIP | Actual isolated PG startup/schema/privacy |
| Native Qdrant subset | 6 total: 6 PASS / 0 FAIL / 0 ERROR / 0 SKIP | Local native protocol/namespace/isolation/shape checks |
| Full-context startup before/after expansion |2 PASS | Expected missing-column refusal before; starts after, catalog preserved, providers mocked |
| SQL/catalog/generators | PASS |17 resources unchanged; five SQL generators reproduce seven resources; consumer fixture tokens match |

Named cases and status/XML paths are in final-regression-results.json,
reviewer-probe-results.json, manifest-boundary-results.json and acceptance-matrix.json.
Overlapping results are not summed as unique coverage. The final source has465
raw main/test/pom inputs; targeted/broad/probe before-and-after hashes match the
frozen ZIP and current files. candidate.patch/full manifest includes new tests.

Reproduce with Run-Tests.ps1 -Suite Manifest / Binding / Regression, then
run_startup_probe.py, using the isolated fixture setup in fixtures.py. Maven is
offline and uses the already cached Byte Buddy startup agent to avoid dynamic
attach infrastructure; no dependency is installed or project pom changed.
Only fake credentials, mocked providers, localhost SDK HTTP and disposable
PostgreSQL/Qdrant are used. Synthetic vectors prove protocol, not semantic quality.

Fresh final SKIPs:

- ctu.project.DuriCare.expert.ExpertPhase1AIntegrationTest#browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled
- ctu.project.DuriCare.knowledge.governance.PublicationMigrationTest#capturePristineDisposableCatalogOnlyWhenExplicitlyRequested

DuriCareApplicationTests and *LiveTest remain excluded / NOT RUN. Actual Google
provider/served revision/long-input acceptance, historical legacy common space,
real network-file reads,05B/05C, real migration, image rollout/backup/rollback,
activation and live delivery are UNKNOWN/NOT RUN. Old broad988 PASS/2 SKIP and
reviewer focused71 PASS are historical observations, not substituted for this run.

Initial remediation failure evidence is retained:

- runs/20261104-193908-Manifest: ERROR_COMPILE_OR_EXECUTION; 0 total: 0 PASS / 0 FAIL / 0 ERROR / 0 SKIP
- runs/20261104-194606-Regression: FAIL; 1033 total: 1025 PASS / 6 FAIL / 0 ERROR / 2 SKIP

The first compile failed because the new ByteArrayResource override omitted the
declared IOException. Only the fixture signature was corrected; assertions were
retained and the focused/broad runs followed. Docker was initially unavailable;
no fixture was created on that failed attempt. Once the engine became available,
only new labeled remediation containers were created. The agent did not start
the engine or restart existing containers.

The first broad run had1025 PASS/6 FAIL/2 SKIP: the remediation fixture runner
selected56336 while the unchanged Qdrant safety fixture pins56334 and constructs
its client with that port. All six failed at the explicit port guard before any
vector RPC. A third new owned disposable Qdrant container was provisioned at
56334; the runner was corrected, with no application/test/guard/assertion change.
The six-case native fixture was retested before the final full broad rerun on
the same465 frozen inputs. Original failed XML/logs and generated fixture outputs
remain retained. qdrant-fixture-correction.json binds the extra container identity.

## Exact diff, preservation and release gates

Full candidate: candidate.patch, changed-files.json and CHANGED-FILES.md.
Incremental changes from the prior20-file candidate: remediation.patch and
remediation-changed-files.json. Strict whitespace/apply/reverse/reconstruction,
actual worktree git diff --check and exact raw source/artifact rehash are recorded
in candidate-diff-check.json, FINAL-SEAL.json and independent-rehash.json. Any later
source change needs renewed binding/review; this does not authorize Git publication.

All prior sealed artifacts, frozen contract/instruction files and17 SQL/catalog
resources remain unchanged. Owned new containers
duricare-rag-bind-001-remediation-pg, duricare-rag-bind-001-remediation-qdrant and
duricare-rag-bind-001-remediation-qdrant-guarded
were stopped after tests; fixture data/volumes retained. Existing containers and
real services were not used or changed. The PG fixture role is non-superuser/
non-BYPASSRLS, with fixture-only role administration for existing adversarial tests.
Only task-written synthetic evidence outputs were captured outside the candidate;
the tracked reading-display output was restored to exact entry bytes. No foreign
reset/restore/clean/stash was performed. Original feature/expert-role retains41
staged entries and staged diff SHA256
9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb.
Foreign exceptions since remediation entry: 1; see the exact
protected-workspace report.73dc/ebc8 contents and real env were excluded. No
stage/commit/push/PR/merge/Project/CI/Compose/credential/production/deployment action.

Real provider acceptance and legacy identity remain UNKNOWN; supplied identity
draft cannot make worker/reader ready. Before flags-OFF image integration, HUMAN
reviews this exact candidate and separately authorizes Git/deployment; verify
actual image/source, effective flags OFF, schema/privacy/evidence prerequisites,
validate/never, Qdrant init=false and baseline initializer privileges. This task
adds no SQL/migration. Existing evidence expansion remains a mapped-entity startup
prerequisite; do not rerun already-installed bridge/expansion just to test it.
Actual image backup/rollback is separately unverified. Local URI restriction can
reject older ambiguous config intentionally; move the record to a supported
operator-controlled location and pin its exact digest rather than weaken the guard.

05B requires separately approved exact provider execution, isolated queue/schema
and matched licensed/synthetic legacy/governed corpus. Collection-only isolation
is insufficient; old TEST/D pending fixture remains enqueue-only and immutable
fingerprints must not be edited to bypass readiness.05C is not executed.

shared-docs.patch is a task-only eight-register canonical docs/thesis proposal
against immutable observed docs f2a9da19b699b7133e461cab4dee11f24249690c; exact Git
blob hashes and patch reconstruction are verified. Dirty docs is not overwritten
or claimed synchronized. Recommended future commits remain binding/transport/
config, tests, then evidence/docs; this P2 correction should accompany the binding
change. HUMAN creates/merges any future PR. No commit/PR identifier is invented.
