# Local thesis handoff — IOT-004 focused remediation

Local task ID: IOT-004-REM-20261026. Type: backend pre-merge fixes. Owner: CODEX_BE; human reviewer/acceptance pending. Recorded 2026-10-26, Asia/Bangkok. No remote Issue, implementation commit, PR or release reference exists for this uncommitted candidate.

Motivation: verified review found implicit Hibernate update-mode DDL despite disabled identity, polling reactivation on reassignment, ambiguous provider/station stream addressing under concurrency, and hard-coded registry topics inconsistent with the supported MQTT filter. Authority is the human's focused remediation request in this chat, against reviewed IOT-004 design/current candidate and shared packet `3903e3a3adc3e5a7dd74583012bdda32c618b995` at `E:/CTU/LuanVan/docs/ai`.

Initial state: backend baseline fa5c1306fdac26c85e63417c265628aec32324e7; branch be/IOT-004-source-device-identity; existing uncommitted 64-file candidate. It was partly implemented/tested, not merged or deployed. Its exact starting patch/files are preserved in the remediation evidence root. Original feature/expert-role staged work and the dirty docs checkout are excluded from edits.

Implemented decisions: read-only schema validation by default plus pre-factory rejection of schema-generation overrides; no production bypass flag; explicit optional ADMIN polling reactivation; provider/raw-stream uniqueness enforced by a SQL-derived nullable key without restricting independent providers or MQTT metric channels; reuse of the configured IOT-003 routing validator. No threshold, averaging, source-priority, signed-device or poller redesign.

Impacts: application startup now requires separately approved expansion even with metadata disabled; expansion SQL adds a derived stream address key/constraint and fails atomically on ambiguous existing registry data. Assignment JSON optionally accepts reactivatePolling=true; omitted/false preserves current polling. Existing request bodies/response DTOs and unsigned MQTT remain compatible. No frontend, CI/CD, Compose, credentials or production change.

Tested: fresh broad offline run 629 selected / 622 PASS / 0 FAIL / 0 ERROR / 7 SKIP, including 191 disposable PostgreSQL passes. Focused unit run 25 PASS; corrected startup/concurrent-registration run 10 PASS. First PostgreSQL attempt's fixture sequence and assertion-format errors are retained as FAIL evidence; no failure is erased or counted as a pass. Full entity model before/after startup is tested without provider/broker/model services. NOT RUN: unisolated application smoke, all live service/production operations, target migration/backup/restore/deployment. Exact command, case names and artifacts are in the implementation report and machine ledger.

Verified claims, with stable local evidence IDs (not a published shared-doc registration):

| ID | Artifact at E:/CTU/LuanVan/verification/iot-004/remediation-2026-10-26 | Supported claim |
|---|---|---|
| EVD-IOT004-REM-20261026-01 | broad-offline/, test-results.json | Fresh named offline/PostgreSQL outcomes and skips; no live or field inference. |
| EVD-IOT004-REM-20261026-02 | complete-candidate.patch, remediation-only.patch, complete-files.json, remediation-files.json, candidate-validation.json | Exact reviewed candidate and focused delta, file/hash/patch checks; no commit or publication. |
| EVD-IOT004-REM-20261026-03 | protected-before.json, protected-after.json | Preserved original backend/index/41 staged entries and baselined files; inherited unbaselined Unicode docs filename limitation remains explicit. |

Challenges: isolated historical tests intentionally use Hibernate DDL to construct fixtures, so their exception is test-only and guarded, while new startup tests exercise the real production safety policy. Concurrent addressing tests explicitly cover READ COMMITTED and REPEATABLE READ, avoiding reliance on a stale snapshot's application precheck. This verifies software invariants under synthetic conditions; it establishes no sensor calibration, crop suitability, production reliability or zero-data-loss conclusion.

States: requirements approved for remediation; fixes Implemented; named checks Tested; the declared local software invariants Verified within fixture scope. Human acceptance/commit/push/manual PR/merge, independent provider clients, worker lease/checkpoint fencing, verified MQTT signatures, full analysis provenance and production/scoped release remain Unresolved. This local record is supplied for later separately reviewed shared-thesis integration; no dirty shared document was edited or published.

## IOT-004-FINAL-20261026 — nullable projection and migration-first review

Focused continuation authorized by the final human remediation prompt on 2026-10-26, Asia/Bangkok. Same branch/base and approved shared revision; starting 76-file candidate retained inside the worktree's final-review folder. Issue/commit/PR/release references remain unavailable, not fabricated.

Verified initial defect: nullable assignment expectation was conditionally projected into a non-null legacy mapping field, retaining stale values; null attestation and disabled-mapping checks were incomplete. Implemented complete-replacement null clearing, pre-write positive-bigint validation, no-op version preservation, consistent binding/acquisition checks, nullable schema expansion and current projection-body readiness. Existing unit projection was already unconditional and is now covered by PostgreSQL null-clearing tests. No internal Sensor ID is substituted for provider metadata, and no history/progress reset is introduced.

Tested final run: 654 selected / 647 PASS / 0 FAIL / 0 ERROR / 7 intentional SKIP; 212 PostgreSQL-backed and 435 unit/mock/HTTP passes, including 25 new regression cases. Focused runs overlap and are not summed. Final three-case read-only preflight recheck after normalized-hash formatting also passes. Initial fixture-account case errors are retained as failed attempts; authorization was not weakened. Synthetic/non-superuser fixture results support scoped software invariants, not production safety or agronomic claims.

Migration/preflight delivery: bounded READ ONLY diagnostics, real legacy/expanded fixture checksums, schema/function/privilege inventory, and stage 0–4 runbook. Read-only source inspection identifies automatic main-push CI → Oracle deployment without explicit SQL migration stage. Therefore code review may proceed but merge is NOT SAFE until HUMAN approves/secures migration-first ordering and verifies expansion or a deployment hold. Production version/schema/image/grants/backup/restore/locks remain UNKNOWN; no production inspection or remote release action occurred. Existing workflow/Compose/source-policy files are unchanged.

Stable local evidence IDs: EVD-IOT004-FINAL-20261026-01 = final-review/test-results.json and broad-offline logs/XML; -02 = complete-candidate.patch, final-remediation-only.patch, candidate-files.json, final-remediation-files.json, candidate-validation.json and deliverable-hashes.json; -03 = protected-entry.json/protected-final.json. Root is `E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/target/iot-004/final-review`. These are ignored, local-only artifacts requiring approved durable retention before future cleaning; earlier verification artifacts and shared thesis records are unchanged. No commit/push/PR/merge/deploy is authorized or performed.

States: Implemented and Tested; declared fixture/patch/preservation claims Verified locally. Human code acceptance and all merge/release gates remain Unresolved. Provider-client, lease/fencing, signed-device and full analysis-provenance work remains separately scoped.
