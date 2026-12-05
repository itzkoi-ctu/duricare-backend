# Thesis traceability proposal — ARCH-CLEANUP-ALL

Date: 2026-12-05 (Asia/Bangkok). Status: IMPLEMENTED / TESTED IN ISOLATED FIXTURES / HUMAN CODE REVIEW PENDING. Not deployed or live-accepted.

## Motivation and approved design

The human selected feature-first layered organization: module/controller/service/repository/entity/dto, with client/worker/config/port/exception only where justified. The approved full sequence continues on the same task worktree by explicit human instruction. This improves ownership and reviewability; no quantitative performance or universal SOLID claim is made.

Baseline commit: 0436e1bb9d951bebacb726966c72f46e99330613. Task branch: codex/arch-cleanup-p1-care-notification. Existing C1 entity identity work is composed; P1–P8 are kept as evidence checkpoints without fabricated intermediate commits/merges. No new PR/commit reference exists yet.

Initial production source: 462 Java files. Candidate: 478 production and 293 test/helper Java files, root ctu.project.duricare, eleven feature/platform modules. Every original production class has a verified successor. Representative boundaries: ZoneScopeLookup/farm adapter; pure SoilProfileProjection; governed candidate/passage DTOs; AiJobLifecycle and immutable AiJobState; application alert evaluation service separate from timing; bounded request decoder separate from controllers.

## Preserved interfaces and scope

REST paths/methods/status/JSON fields, role/actor/Farm/Zone authorization, JWT/CSRF/cookie/epoch, transaction/lock order, source receipt/recovery, canonical/prompt/tool policy and configured provider budget are preserved by characterization tests. Schema, environment, Maven dependencies and deployment workflows are unchanged. JPQL enum/root names, startup factory and subprocess class bindings change with the Java packages. Generated OpenAPI component/type names and historical external Java probes require separate compatibility review; no full OpenAPI snapshot claim is made.

## Verification evidence

- ARCH-ALL-P8-OFFLINE: final clean compilation/offline suite, P8-verified-final.json (1,429 PASS; guarded DB invocations skipped here and executed separately).
- ARCH-ALL-P8-RUNTIME: FINAL-TEST-SUMMARY.json and FINAL-TEST-CASES.json, 2953 unique PASS / 9 FAIL / 0 ERROR / 3 SKIP across 240 suites. Dedup uses actual executed suites, not repeated invocation totals. All 133 mandatory suite names covered.
- ARCH-ALL-BASELINE-CONSUMER: BASELINE-CONSUMER-RESULTS.json, BASELINE-CONSUMER-COMPARISON.json and FINAL-BOOT-CONSUMER-COMPARISON.json reproduce exactly nine failing cases on immutable baseline with the same provider mocks. Broad is not fully green; mocks do not produce the newly required scope-classification label. Assertions were not weakened.
- ARCH-ALL-PUB-101: PublicationWorkerIntegrationTest 72 PASS on a fresh isolated database, including 101 namespaces; baseline single heavy case also PASS. An earlier 600-second wrapper timeout is retained, not misreported as a functional PASS.
- ARCH-ALL-PRIVATE-PUBLIC: PostgreSQL catalog/governance/origin, OWNER/EXPERT, Farm/setup/layout, history, weather, MQTT/source/IoTLab/sample fixtures; Qdrant native fixture 8 PASS. Provider transports are loopback/stubbed; no real model or broker call.
- ARCH-ALL-JAR-LINUX: PACKAGE-AND-LINUX-EXTRACTION.json validates lower-case Start-Class, absence of old-root classes, packaged TXT/PDF/DOCX, non-breaking DOCX range, forced child-process termination/reaping and private scratch cleanup. Linux container network is none; this is not application deployment.
- ARCH-ALL-CONVENTIONS: Java-style AST/literal preservation, 12 positive/negative architecture-check fixtures, literal/resource compatibility, all original class successors and exact advice exception list. AST/static checks are not runtime or semantic AI proof.
- ARCH-ALL-PROTECTION: 41 protected staged paths/diff hash unchanged; task index zero; 108 pre-existing shared-doc hashes preserved; previous C1/plan/prompt/P1 seals preserved. Fixtures stopped, volumes retained.

## Challenges and limitations

Package-private test cohorts needed relocation or test-only bridges; production mutable fields were not broadly made public. A UTF-8 EC-unit authoring drift was caught, restored to the original µS/cm bytes and covered by two additional tests. Missing roles, wrong fixture databases, DB CREATE privileges, inherited-browser membership, test_* role requirement and a Docker working-directory mismatch were corrected only in owned fixtures. Failed helper evidence is retained.

Three final SKIP cases are opt-in real-account browser evidence, pristine-catalog capture and restored-backend startup capture. Three dump/restore protocols and additional opt-in/live helpers remain NOT RUN. No deployment, FE/mobile acceptance, real provider/Telegram/MQTT/IoTLab request, AI semantic score, load benchmark or production DB migration occurred. Existing cross-module JPA associations, selected cross-feature repository reuse and optional weather configuration callbacks remain documented exceptions.

## Documentation workflow

This proposal is task-local and included in the full review diff. It does not edit the dirty shared FEATURE_LOG.md or evidence index. DOCS_ROOT=E:\CTU\LuanVan\duricare-worktrees\docs-rag-origin-chat-quality-20261123; approved DOCS_REVISION=8a3115ee23976b13f48b54662ed18940917a8d4f; the eleven required shared files were loaded/verified and all 108 pre-existing working-file hashes remain unchanged. Stable evidence files live in the ARCH-CLEANUP-ALL review packet. The human approves academic conclusions and any later shared-doc publication.
